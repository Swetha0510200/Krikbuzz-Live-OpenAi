package com.krikbuzz.live.service;

import com.krikbuzz.live.ai.KrikAiService;
import com.krikbuzz.live.ai.LlmClient;
import com.krikbuzz.live.dto.AdminDtos.*;
import com.krikbuzz.live.dto.FeatureDtos.ChatMessageDto;
import com.krikbuzz.live.dto.MatchDtos.MatchSummaryDto;
import com.krikbuzz.live.entity.*;
import com.krikbuzz.live.exception.ApiException;
import com.krikbuzz.live.repository.*;
import com.krikbuzz.live.websocket.MatchEventPublisher;
import com.krikbuzz.live.websocket.WebSocketBroadcastService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.lang.management.ManagementFactory;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class AdminService {

    private final UserRepository userRepository;
    private final MatchRepository matchRepository;
    private final InningsRepository inningsRepository;
    private final BallRepository ballRepository;
    private final PredictionRepository predictionRepository;
    private final PredictionResultRepository predictionResultRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final InningsSummaryRepository inningsSummaryRepository;
    private final MatchService matchService;
    private final MatchSimulatorService simulatorService;
    private final PredictionService predictionService;
    private final KrikAiService krikAiService;
    private final LlmClient llmClient;
    private final WebSocketBroadcastService wsBroadcastService;
    private final MatchEventPublisher eventPublisher;

    public AdminService(
            UserRepository userRepository,
            MatchRepository matchRepository,
            InningsRepository inningsRepository,
            BallRepository ballRepository,
            PredictionRepository predictionRepository,
            PredictionResultRepository predictionResultRepository,
            ChatMessageRepository chatMessageRepository,
            InningsSummaryRepository inningsSummaryRepository,
            MatchService matchService,
            MatchSimulatorService simulatorService,
            PredictionService predictionService,
            KrikAiService krikAiService,
            LlmClient llmClient,
            WebSocketBroadcastService wsBroadcastService,
            MatchEventPublisher eventPublisher) {
        this.userRepository = userRepository;
        this.matchRepository = matchRepository;
        this.inningsRepository = inningsRepository;
        this.ballRepository = ballRepository;
        this.predictionRepository = predictionRepository;
        this.predictionResultRepository = predictionResultRepository;
        this.chatMessageRepository = chatMessageRepository;
        this.inningsSummaryRepository = inningsSummaryRepository;
        this.matchService = matchService;
        this.simulatorService = simulatorService;
        this.predictionService = predictionService;
        this.krikAiService = krikAiService;
        this.llmClient = llmClient;
        this.wsBroadcastService = wsBroadcastService;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(readOnly = true)
    public AdminOverviewDto getOverview() {
        List<MatchEntity> matches = matchRepository.findAll();
        long live = matches.stream().filter(m -> "LIVE".equals(m.getStatus())).count();
        long paused = matches.stream().filter(m -> "PAUSED".equals(m.getStatus())).count();
        long completed = matches.stream().filter(m -> "COMPLETED".equals(m.getStatus())).count();

        SimulatorStatusDto sim = getSimulatorStatus();
        AiStatusDto ai = getAiStatus();
        WebSocketStatusDto ws = new WebSocketStatusDto(
                eventPublisher.isRedisActive(),
                eventPublisher.getInstanceId(),
                wsBroadcastService.getTotalConnectedClientCount()
        );
        Runtime rt = Runtime.getRuntime();
        long usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
        long maxMb = rt.maxMemory() / (1024 * 1024);
        long uptimeSec = ManagementFactory.getRuntimeMXBean().getUptime() / 1000;
        SystemHealthDto sys = new SystemHealthDto(
                "ok",
                System.getProperty("java.version"),
                uptimeSec,
                usedMb,
                maxMb
        );

        return new AdminOverviewDto(
                userRepository.count(),
                userRepository.countByRole("fan"),
                userRepository.countByRole("admin"),
                matches.size(),
                live,
                paused,
                completed,
                ballRepository.count(),
                predictionRepository.count(),
                predictionRepository.countByStatus("OPEN"),
                predictionRepository.countByStatus("LOCKED"),
                predictionRepository.countByStatus("EVALUATED"),
                chatMessageRepository.count(),
                inningsSummaryRepository.count(),
                sim,
                ai,
                ws,
                sys
        );
    }

    public SimulatorStatusDto getSimulatorStatus() {
        boolean enabled = simulatorService.isAutoEnabled();
        boolean autoPaused = simulatorService.isAutoPaused();
        String demoMatchId = simulatorService.getDemoMatchId();
        String matchStatus = matchRepository.findById(demoMatchId)
                .map(MatchEntity::getStatus)
                .orElse("UNKNOWN");
        boolean effectivelyPaused = autoPaused || "PAUSED".equalsIgnoreCase(matchStatus);
        return new SimulatorStatusDto(
                enabled,
                effectivelyPaused,
                enabled && !effectivelyPaused,
                simulatorService.getIntervalMs(),
                demoMatchId,
                matchStatus
        );
    }

    @Transactional
    public SimulatorStatusDto setSimulatorPaused(boolean paused) {
        simulatorService.setAutoPaused(paused);
        String demoMatchId = simulatorService.getDemoMatchId();
        matchRepository.findByIdForUpdate(demoMatchId).ifPresent(match -> {
            if (!paused && "PAUSED".equalsIgnoreCase(match.getStatus())) {
                match.setStatus("LIVE");
                matchRepository.save(match);
                broadcastMatchStatus(match, "LIVE", "Demo match resumed by admin.");
            } else if (paused && "LIVE".equalsIgnoreCase(match.getStatus())) {
                match.setStatus("PAUSED");
                matchRepository.save(match);
                broadcastMatchStatus(match, "PAUSED", "Demo match paused by admin.");
            }
        });
        return getSimulatorStatus();
    }

    @Transactional(readOnly = true)
    public AiStatusDto getAiStatus() {
        boolean configured = llmClient.isConfigured();
        return new AiStatusDto(
                configured,
                llmClient.getActiveProviderName(),
                llmClient.getConfiguredProvider(),
                llmClient.getModel(),
                llmClient.getTimeoutMs(),
                !configured,
                ballRepository.countByAiCommentaryStatus("AI"),
                ballRepository.countByAiCommentaryStatus("FALLBACK"),
                inningsSummaryRepository.count()
        );
    }

    @Transactional
    public MatchSummaryDto createMatch(CreateMatchRequest req) {
        String id = req.id().trim();
        if (matchRepository.existsById(id)) {
            throw new ApiException(HttpStatus.CONFLICT, "MATCH_EXISTS",
                    "A match with ID '" + id + "' already exists");
        }
        String teamA = req.teamA().trim();
        String teamB = req.teamB().trim();
        if (teamA.equalsIgnoreCase(teamB)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TEAMS",
                    "Team A and Team B must be different");
        }
        boolean teamBBatsFirst = req.battingFirst() != null
                && req.battingFirst().trim().equalsIgnoreCase(teamB);
        String battingTeam = teamBBatsFirst ? teamB : teamA;
        String bowlingTeam = teamBBatsFirst ? teamA : teamB;

        MatchEntity m = new MatchEntity();
        m.setId(id);
        m.setTitle(req.title().trim());
        m.setTeamA(teamA);
        m.setTeamAShort(req.teamAShort().trim().toUpperCase(Locale.ROOT));
        m.setTeamB(teamB);
        m.setTeamBShort(req.teamBShort().trim().toUpperCase(Locale.ROOT));
        m.setVenue(req.venue().trim());
        m.setFormat(req.format() == null || req.format().isBlank()
                ? "T20" : req.format().trim().toUpperCase(Locale.ROOT));
        m.setTotalOvers(req.totalOvers());
        m.setTossInfo(req.tossInfo() == null || req.tossInfo().isBlank()
                ? battingTeam + " won the toss and elected to bat first"
                : req.tossInfo().trim());
        m.setStatus("LIVE");
        m.setCycleNumber(1);
        m.setCurrentInnings(1);
        m.setBattingTeam(battingTeam);
        m.setBowlingTeam(bowlingTeam);
        m.setLastSeq(0L);
        m.setCooldownTicks(0);
        m = matchRepository.save(m);

        matchService.createInitialInnings(m.getId(), 1, 1, battingTeam, bowlingTeam);
        broadcastMatchStatus(m, "MATCH_CREATED", "Match created and ready for live scoring.");
        return matchService.getMatch(m.getId());
    }

    @Transactional
    public MatchSummaryDto updateMatch(String matchId, UpdateMatchRequest req) {
        MatchEntity match = matchRepository.findByIdForUpdate(matchId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MATCH_NOT_FOUND",
                        "Match not found: " + matchId));

        if (req.title() != null && !req.title().isBlank()) {
            match.setTitle(req.title().trim());
        }
        if (req.venue() != null && !req.venue().isBlank()) {
            match.setVenue(req.venue().trim());
        }
        if (req.totalOvers() != null) {
            match.setTotalOvers(req.totalOvers());
        }
        if (req.tossInfo() != null && !req.tossInfo().isBlank()) {
            match.setTossInfo(req.tossInfo().trim());
        }
        matchRepository.save(match);
        broadcastMatchStatus(match, "MATCH_UPDATED", "Match details updated by admin.");
        return matchService.getMatch(matchId);
    }

    @Transactional
    public MatchSummaryDto updateMatchStatus(String matchId, MatchStatusUpdateRequest req) {
        MatchEntity match = matchRepository.findByIdForUpdate(matchId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MATCH_NOT_FOUND",
                        "Match not found: " + matchId));

        String nextStatus = req.status().trim().toUpperCase(Locale.ROOT);
        match.setStatus(nextStatus);
        if ("COMPLETED".equals(nextStatus)) {
            if (req.winner() != null && !req.winner().isBlank()) {
                match.setWinner(req.winner().trim());
            }
            if (req.winMargin() != null && !req.winMargin().isBlank()) {
                match.setWinMargin(req.winMargin().trim());
            }
            if (match.getWinner() == null || match.getWinner().isBlank()) {
                match.setWinner("Declared Complete");
                match.setWinMargin("Closed by admin");
            }
            match.setCooldownTicks(0);
        } else if ("LIVE".equals(nextStatus)) {
            // If resuming from completed, keep scores intact unless new cycle is triggered by simulator.
            if (match.getWinner() != null && match.getCurrentInnings() == 1) {
                match.setWinner(null);
                match.setWinMargin(null);
            }
        }
        matchRepository.save(match);

        if (simulatorService.getDemoMatchId().equals(matchId)) {
            if ("PAUSED".equals(nextStatus)) {
                simulatorService.setAutoPaused(true);
            } else if ("LIVE".equals(nextStatus)) {
                simulatorService.setAutoPaused(false);
            }
        }

        broadcastMatchStatus(match, nextStatus, "Match status changed to " + nextStatus + " by admin.");
        return matchService.getMatch(matchId);
    }

    @Transactional
    public MatchSummaryDto advanceToSecondInnings(String matchId) {
        MatchEntity match = matchRepository.findByIdForUpdate(matchId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MATCH_NOT_FOUND",
                        "Match not found: " + matchId));

        if (match.getCurrentInnings() >= 2) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_INNINGS_2",
                    "Match is already in innings 2");
        }
        if ("COMPLETED".equals(match.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "MATCH_COMPLETED",
                    "Cannot advance innings on a completed match");
        }

        InningsEntity inn1 = inningsRepository
                .findByMatchIdAndCycleNumberAndInningsNumber(matchId, match.getCycleNumber(), 1)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "INNINGS_NOT_FOUND",
                        "Innings 1 not found"));

        int currentOver = inn1.getCurrentOverNumber();
        inn1.setStatus("COMPLETED");
        inningsRepository.save(inn1);

        // Evaluate any open/locked predictions for the active over before moving on.
        predictionService.evaluateOverPredictions(matchId, match.getCycleNumber(), 1, currentOver);

        match.setTargetScore(inn1.getRuns() + 1);
        match.setCurrentInnings(2);
        match.setBattingTeam(inn1.getBowlingTeam());
        match.setBowlingTeam(inn1.getBattingTeam());
        match.setStatus("LIVE");
        matchRepository.save(match);

        matchService.createInitialInnings(
                matchId, match.getCycleNumber(), 2,
                match.getBattingTeam(), match.getBowlingTeam());

        // Generate & persist Bonus G2 summary for Innings 1.
        krikAiService.generateInningsSummaryAsync(matchId, match.getCycleNumber(), 1);

        broadcastMatchStatus(match, "INNINGS_CHANGED",
                "Innings 2 started! Target is " + match.getTargetScore() + " runs.");
        return matchService.getMatch(matchId);
    }

    @Transactional(readOnly = true)
    public List<AdminUserDto> listUsers() {
        List<UserEntity> users = userRepository.findAll();
        Map<Long, Integer> pointsByUser = new HashMap<>();
        for (PredictionResultEntity r : predictionResultRepository.findAll()) {
            pointsByUser.merge(r.getUserId(), r.getPointsAwarded(), Integer::sum);
        }
        return users.stream()
                .sorted(Comparator.comparing(UserEntity::getCreatedAt).reversed())
                .map(u -> new AdminUserDto(
                        u.getId(),
                        u.getName(),
                        u.getEmail(),
                        u.getRole(),
                        predictionRepository.countByUserId(u.getId()),
                        pointsByUser.getOrDefault(u.getId(), 0),
                        chatMessageRepository.countByUserId(u.getId()),
                        u.getCreatedAt()
                ))
                .toList();
    }

    @Transactional
    public AdminUserDto updateUserRole(Long targetUserId, String newRole, Long actorUserId) {
        String normalizedRole = newRole.trim().toLowerCase(Locale.ROOT);
        if (targetUserId.equals(actorUserId) && !"admin".equals(normalizedRole)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CANNOT_DEMOTE_SELF",
                    "Admins cannot remove their own admin role");
        }
        UserEntity user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND",
                        "User not found"));
        user.setRole(normalizedRole);
        user = userRepository.save(user);
        int pts = predictionResultRepository.findByUserIdOrderByEvaluatedAtDesc(user.getId())
                .stream().mapToInt(PredictionResultEntity::getPointsAwarded).sum();
        return new AdminUserDto(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole(),
                predictionRepository.countByUserId(user.getId()),
                pts,
                chatMessageRepository.countByUserId(user.getId()),
                user.getCreatedAt()
        );
    }

    @Transactional(readOnly = true)
    public List<AdminPredictionDto> getMatchPredictions(String matchId) {
        if (!matchRepository.existsById(matchId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "MATCH_NOT_FOUND",
                    "Match not found: " + matchId);
        }
        List<PredictionEntity> preds = predictionRepository.findTop100ByMatchIdOrderByCreatedAtDesc(matchId);
        Set<Long> userIds = preds.stream().map(PredictionEntity::getUserId).collect(Collectors.toSet());
        Map<Long, String> userNames = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(UserEntity::getId, UserEntity::getName));
        Map<Long, PredictionResultEntity> resultsByPredId = predictionResultRepository
                .findByMatchIdOrderByEvaluatedAtAsc(matchId)
                .stream()
                .collect(Collectors.toMap(PredictionResultEntity::getPredictionId, Function.identity(), (a, b) -> b));

        return preds.stream().map(p -> {
            PredictionResultEntity r = resultsByPredId.get(p.getId());
            return new AdminPredictionDto(
                    p.getId(),
                    p.getMatchId(),
                    p.getCycleNumber(),
                    p.getUserId(),
                    userNames.getOrDefault(p.getUserId(), "Fan #" + p.getUserId()),
                    p.getInningsNumber(),
                    p.getOverNumber(),
                    p.getBucket(),
                    p.getStatus(),
                    r != null ? r.getActualRuns() : null,
                    r != null ? r.getActualBucket() : null,
                    r != null ? r.getPointsAwarded() : null,
                    r != null ? r.isExactHit() : null,
                    p.getLockedAt(),
                    p.getCreatedAt(),
                    r != null ? r.getEvaluatedAt() : null
            );
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<ChatMessageDto> listRecentChat(String matchId) {
        List<ChatMessageEntity> desc = (matchId != null && !matchId.isBlank())
                ? chatMessageRepository.findTop100ByMatchIdOrderByCreatedAtDesc(matchId.trim())
                : chatMessageRepository.findTop100ByOrderByCreatedAtDesc();
        return desc.stream().map(e -> new ChatMessageDto(
                "chat",
                e.getId(),
                e.getMatchId(),
                e.getUserId(),
                e.getUserName(),
                e.getUserRole(),
                e.getText(),
                e.getModerationStatus(),
                e.getModerationProvider(),
                e.getCreatedAt()
        )).toList();
    }

    @Transactional
    public AdminChatDeleteResponse deleteChatMessage(Long messageId) {
        ChatMessageEntity entity = chatMessageRepository.findById(messageId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MESSAGE_NOT_FOUND",
                        "Chat message not found"));
        String matchId = entity.getMatchId();
        chatMessageRepository.delete(entity);

        Map<String, Object> event = new LinkedHashMap<>();
        event.put("type", "chat_deleted");
        event.put("matchId", matchId);
        event.put("id", messageId);
        event.put("timestamp", Instant.now().toString());
        eventPublisher.publishObject(matchId, "chat_deleted", event);

        return new AdminChatDeleteResponse("deleted", messageId, matchId);
    }

    private void broadcastMatchStatus(MatchEntity m, String status, String message) {
        Map<String, Object> evt = new LinkedHashMap<>();
        evt.put("type", "match_status");
        evt.put("matchId", m.getId());
        evt.put("status", status);
        evt.put("cycleNumber", m.getCycleNumber());
        evt.put("currentInnings", m.getCurrentInnings());
        evt.put("message", message);
        evt.put("timestamp", Instant.now().toString());
        eventPublisher.publishObject(m.getId(), "match_status", evt);
    }
}
