package com.krikbuzz.live.service;

import com.krikbuzz.live.ai.KrikAiService;
import com.krikbuzz.live.cricket.CricketScoringEngine;
import com.krikbuzz.live.cricket.CricketScoringEngine.DeliveryOutcome;
import com.krikbuzz.live.cricket.CricketScoringEngine.ScoringResult;
import com.krikbuzz.live.cricket.RosterProvider;
import com.krikbuzz.live.dto.MatchDtos.BallDto;
import com.krikbuzz.live.entity.BallEntity;
import com.krikbuzz.live.entity.InningsEntity;
import com.krikbuzz.live.entity.MatchEntity;
import com.krikbuzz.live.exception.ApiException;
import com.krikbuzz.live.repository.BallRepository;
import com.krikbuzz.live.repository.InningsRepository;
import com.krikbuzz.live.repository.MatchRepository;
import com.krikbuzz.live.websocket.MatchEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Backend-driven continuous cricket simulator.
 * Guarantees:
 * - Single-flight execution (no overlapping ticks or duplicate simulator instances).
 * - Transactional persist-before-broadcast (DB commits ball + event seq before WS pushes).
 * - Indefinite operation across match cycles while keeping `seq` strictly monotonic.
 * - Automatic restart recovery from the last persisted match/innings/seq in MySQL.
 */
@Service
public class MatchSimulatorService {

    private static final Logger log = LoggerFactory.getLogger(MatchSimulatorService.class);

    private final boolean simulatorEnabled;
    private final long intervalMs;
    private final String demoMatchId;
    private final int cooldownTicks;

    private final MatchRepository matchRepository;
    private final InningsRepository inningsRepository;
    private final BallRepository ballRepository;
    private final MatchService matchService;
    private final MatchMapper matchMapper;
    private final CricketScoringEngine scoringEngine;
    private final MatchEventService matchEventService;
    private final PredictionService predictionService;
    private final MatchEventPublisher eventPublisher;
    private final KrikAiService krikAiService;
    private final TransactionTemplate transactionTemplate;

    private final AtomicBoolean tickInProgress = new AtomicBoolean(false);
    private final AtomicBoolean autoPaused = new AtomicBoolean(false);
    private final Random random = new Random();

    public MatchSimulatorService(
            @Value("${krikbuzz.simulator.enabled:true}") boolean simulatorEnabled,
            @Value("${krikbuzz.simulator.interval-ms:2500}") long intervalMs,
            @Value("${krikbuzz.simulator.demo-match-id:demo}") String demoMatchId,
            @Value("${krikbuzz.simulator.cooldown-ticks:3}") int cooldownTicks,
            MatchRepository matchRepository,
            InningsRepository inningsRepository,
            BallRepository ballRepository,
            MatchService matchService,
            MatchMapper matchMapper,
            CricketScoringEngine scoringEngine,
            MatchEventService matchEventService,
            PredictionService predictionService,
            MatchEventPublisher eventPublisher,
            KrikAiService krikAiService,
            TransactionTemplate transactionTemplate) {
        this.simulatorEnabled = simulatorEnabled;
        this.intervalMs = intervalMs;
        this.demoMatchId = demoMatchId;
        this.cooldownTicks = Math.max(1, cooldownTicks);
        this.matchRepository = matchRepository;
        this.inningsRepository = inningsRepository;
        this.ballRepository = ballRepository;
        this.matchService = matchService;
        this.matchMapper = matchMapper;
        this.scoringEngine = scoringEngine;
        this.matchEventService = matchEventService;
        this.predictionService = predictionService;
        this.eventPublisher = eventPublisher;
        this.krikAiService = krikAiService;
        this.transactionTemplate = transactionTemplate;
    }

    private record CommitOutcome(
            BallEntity ballEntity,
            BallDto ballDto,
            String eventJson,
            boolean cycleReset,
            int newCycleNumber,
            boolean inningsEnded,
            int endedInningsNumber,
            int endedCycleNumber
    ) {}

    public boolean isAutoEnabled() {
        return simulatorEnabled;
    }

    public boolean isAutoPaused() {
        return autoPaused.get();
    }

    public void setAutoPaused(boolean paused) {
        this.autoPaused.set(paused);
        log.info("Demo auto-simulator {}", paused ? "PAUSED by admin" : "RESUMED by admin");
    }

    public long getIntervalMs() {
        return intervalMs;
    }

    public String getDemoMatchId() {
        return demoMatchId;
    }

    @Scheduled(fixedDelayString = "${krikbuzz.simulator.interval-ms:2500}", initialDelay = 1500)
    public void scheduledTick() {
        if (!simulatorEnabled || autoPaused.get()) {
            return;
        }
        if (!tickInProgress.compareAndSet(false, true)) {
            return;
        }
        try {
            var opt = matchRepository.findById(demoMatchId);
            if (opt.isPresent() && "PAUSED".equals(opt.get().getStatus())) {
                return;
            }
            simulateSingleBall(demoMatchId, null);
        } catch (Exception ex) {
            log.warn("Simulator tick failed for match {}: {}", demoMatchId, ex.getMessage());
        } finally {
            tickInProgress.set(false);
        }
    }

    /**
     * Generates, persists, and broadcasts a single delivery (or advances cooldown into a fresh cycle).
     * When `forcedOutcome` is null, a realistic T20 delivery is sampled randomly.
     */
    public BallDto simulateSingleBall(String matchId, DeliveryOutcome forcedOutcome) {
        CommitOutcome outcome = transactionTemplate.execute(status -> {
            MatchEntity match = matchRepository.findByIdForUpdate(matchId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MATCH_NOT_FOUND",
                            "Match not found: " + matchId));

            // If match completed, hold briefly so fans see the result, then start next cycle
            // while preserving strictly increasing seq and full historical ball records.
            if ("COMPLETED".equals(match.getStatus())) {
                if (match.getCooldownTicks() < cooldownTicks) {
                    match.setCooldownTicks(match.getCooldownTicks() + 1);
                    matchRepository.save(match);
                    return new CommitOutcome(null, null, null, false, match.getCycleNumber(), false, 0, match.getCycleNumber());
                }
                int nextCycle = match.getCycleNumber() + 1;
                boolean swapFirstBat = (nextCycle % 2 == 0);
                String firstBat = swapFirstBat ? match.getTeamB() : match.getTeamA();
                String firstBowl = swapFirstBat ? match.getTeamA() : match.getTeamB();
                match.setCycleNumber(nextCycle);
                match.setCurrentInnings(1);
                match.setBattingTeam(firstBat);
                match.setBowlingTeam(firstBowl);
                match.setTargetScore(null);
                match.setWinner(null);
                match.setWinMargin(null);
                match.setTossInfo(firstBat + " won the toss and elected to bat first");
                match.setStatus("LIVE");
                match.setCooldownTicks(0);
                matchRepository.save(match);

                matchService.createInitialInnings(matchId, nextCycle, 1, firstBat, firstBowl);
                return new CommitOutcome(null, null, null, true, nextCycle, false, 0, nextCycle);
            }

            InningsEntity innings = inningsRepository
                    .findByMatchIdAndCycleNumberAndInningsNumber(
                            matchId, match.getCycleNumber(), match.getCurrentInnings())
                    .orElseGet(() -> matchService.createInitialInnings(
                            matchId, match.getCycleNumber(), match.getCurrentInnings(),
                            match.getBattingTeam(), match.getBowlingTeam()));

            int currentOver = innings.getCurrentOverNumber();
            long existingBallsInOver = ballRepository
                    .countByMatchIdAndCycleNumberAndInningsNumberAndOverNumber(
                            matchId, match.getCycleNumber(), innings.getInningsNumber(), currentOver);

            long nextSeq = match.getLastSeq() + 1;
            DeliveryOutcome delivery = forcedOutcome != null
                    ? forcedOutcome
                    : scoringEngine.generateRandomOutcome(random, innings.getInningsNumber(), currentOver);

            ScoringResult res = scoringEngine.applyDelivery(
                    match, innings, delivery, nextSeq, (int) existingBallsInOver);

            // Lock OPEN predictions the moment the first delivery of this over lands.
            if (res.overStarted()) {
                predictionService.lockPredictionsForOver(
                        matchId, match.getCycleNumber(), res.affectedInningsNumber(), res.affectedOverNumber());
            }

            BallEntity savedBall = ballRepository.save(res.ball());
            inningsRepository.save(innings);
            matchRepository.save(match);

            // If innings 1 just ended, create innings 2 so next tick continues smoothly.
            if (res.inningsEnded() && res.affectedInningsNumber() == 1) {
                matchService.createInitialInnings(
                        matchId, match.getCycleNumber(), 2,
                        match.getBattingTeam(), match.getBowlingTeam());
            }

            BallDto ballDto = matchMapper.toBallDto(savedBall, match);
            String eventJson = matchEventService.persistEvent(matchId, nextSeq, "ball", ballDto);

            // Evaluate predictions after the over completes (or innings terminates early).
            if (res.overCompleted()) {
                predictionService.evaluateOverPredictions(
                        matchId, match.getCycleNumber(), res.affectedInningsNumber(), res.affectedOverNumber());
            }

            return new CommitOutcome(savedBall, ballDto, eventJson, false, match.getCycleNumber(),
                    res.inningsEnded(), res.affectedInningsNumber(), match.getCycleNumber());
        });

        if (outcome == null) {
            return null;
        }

        if (outcome.cycleReset()) {
            Map<String, Object> statusEvt = new LinkedHashMap<>();
            statusEvt.put("type", "match_status");
            statusEvt.put("matchId", matchId);
            statusEvt.put("status", "NEW_CYCLE");
            statusEvt.put("cycleNumber", outcome.newCycleNumber());
            statusEvt.put("message", "New match cycle started! Live scoring continues.");
            statusEvt.put("timestamp", Instant.now().toString());
            eventPublisher.publishObject(matchId, "match_status", statusEvt);
            return null;
        }

        if (outcome.ballDto() != null) {
            // Broadcast strictly AFTER DB commit so replay queries never miss a broadcast ball.
            eventPublisher.publishBall(matchId, outcome.ballDto().seq(), outcome.eventJson());
            // Fire-and-forget async AI commentary enrichment (never blocks live feed).
            krikAiService.generateCommentaryAsync(outcome.ballEntity());
            // Bonus G2: Generate 3-highlight AI innings summary when an innings completes.
            if (outcome.inningsEnded()) {
                krikAiService.generateInningsSummaryAsync(
                        matchId, outcome.endedCycleNumber(), outcome.endedInningsNumber());
            }
            return outcome.ballDto();
        }
        return null;
    }

    public BallDto forceDemoTick(String matchId) {
        if (!matchRepository.existsById(matchId)) {
            if (RosterProvider.DEMO_MATCH_ID.equals(matchId)) {
                matchService.ensureDemoMatchExists(matchId);
            } else {
                throw new ApiException(HttpStatus.NOT_FOUND, "MATCH_NOT_FOUND", "Match not found: " + matchId);
            }
        }
        return simulateSingleBall(matchId, null);
    }
}
