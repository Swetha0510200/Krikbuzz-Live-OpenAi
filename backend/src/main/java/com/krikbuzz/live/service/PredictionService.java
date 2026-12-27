package com.krikbuzz.live.service;

import com.krikbuzz.live.cricket.CricketScoringEngine;
import com.krikbuzz.live.dto.FeatureDtos.LeaderboardEntryDto;
import com.krikbuzz.live.dto.FeatureDtos.PredictionDto;
import com.krikbuzz.live.dto.FeatureDtos.PredictionRequest;
import com.krikbuzz.live.entity.BallEntity;
import com.krikbuzz.live.entity.InningsEntity;
import com.krikbuzz.live.entity.MatchEntity;
import com.krikbuzz.live.entity.PredictionEntity;
import com.krikbuzz.live.entity.PredictionResultEntity;
import com.krikbuzz.live.entity.UserEntity;
import com.krikbuzz.live.exception.ApiException;
import com.krikbuzz.live.repository.BallRepository;
import com.krikbuzz.live.repository.InningsRepository;
import com.krikbuzz.live.repository.MatchRepository;
import com.krikbuzz.live.repository.PredictionRepository;
import com.krikbuzz.live.repository.PredictionResultRepository;
import com.krikbuzz.live.repository.UserRepository;
import com.krikbuzz.live.websocket.MatchEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class PredictionService {

    private final MatchRepository matchRepository;
    private final InningsRepository inningsRepository;
    private final BallRepository ballRepository;
    private final PredictionRepository predictionRepository;
    private final PredictionResultRepository resultRepository;
    private final UserRepository userRepository;
    private final MatchEventPublisher eventPublisher;

    public PredictionService(
            MatchRepository matchRepository,
            InningsRepository inningsRepository,
            BallRepository ballRepository,
            PredictionRepository predictionRepository,
            PredictionResultRepository resultRepository,
            UserRepository userRepository,
            MatchEventPublisher eventPublisher) {
        this.matchRepository = matchRepository;
        this.inningsRepository = inningsRepository;
        this.ballRepository = ballRepository;
        this.predictionRepository = predictionRepository;
        this.resultRepository = resultRepository;
        this.userRepository = userRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public PredictionDto submitPrediction(String matchId, Long userId, PredictionRequest req) {
        // Lock match row so concurrent over-start ticks cannot race with submission validation.
        MatchEntity match = matchRepository.findByIdForUpdate(matchId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MATCH_NOT_FOUND", "Match not found"));

        if ("COMPLETED".equals(match.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "MATCH_COMPLETED",
                    "Cannot submit predictions while the match is completed");
        }
        if (req.over() > match.getTotalOvers()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_OVER",
                    "Over must be between 1 and " + match.getTotalOvers());
        }
        if (req.innings() < match.getCurrentInnings()) {
            throw new ApiException(HttpStatus.CONFLICT, "INNINGS_PASSED",
                    "Predictions cannot be made for a completed innings");
        }

        if (req.innings() == match.getCurrentInnings()) {
            InningsEntity active = inningsRepository
                    .findByMatchIdAndCycleNumberAndInningsNumber(
                            matchId, match.getCycleNumber(), match.getCurrentInnings())
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "INNINGS_NOT_FOUND", "Innings not found"));
            int currentOver = active.getCurrentOverNumber();
            if (req.over() < currentOver) {
                throw new ApiException(HttpStatus.CONFLICT, "OVER_COMPLETED",
                        "Over " + req.over() + " has already been completed");
            }
            if (req.over() == currentOver) {
                long existingBalls = ballRepository.countByMatchIdAndCycleNumberAndInningsNumberAndOverNumber(
                        matchId, match.getCycleNumber(), req.innings(), req.over());
                if (existingBalls > 0) {
                    throw new ApiException(HttpStatus.CONFLICT, "OVER_LOCKED",
                            "Predictions for over " + req.over() + " are locked because the over has already started");
                }
            }
        }

        // Prevent duplicate prediction per user per over.
        boolean exists = predictionRepository
                .findByMatchIdAndCycleNumberAndUserIdAndInningsNumberAndOverNumber(
                        matchId, match.getCycleNumber(), userId, req.innings(), req.over())
                .isPresent();
        if (exists) {
            throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_PREDICTION",
                    "You have already submitted a prediction for innings " + req.innings() + ", over " + req.over());
        }

        PredictionEntity entity = new PredictionEntity();
        entity.setMatchId(matchId);
        entity.setCycleNumber(match.getCycleNumber());
        entity.setUserId(userId);
        entity.setInningsNumber(req.innings());
        entity.setOverNumber(req.over());
        entity.setBucket(req.bucket());
        entity.setStatus("OPEN");

        try {
            entity = predictionRepository.saveAndFlush(entity);
        } catch (DataIntegrityViolationException ex) {
            throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_PREDICTION",
                    "You have already submitted a prediction for this over");
        }

        return toDto(entity, null);
    }

    /**
     * Called transactionally when the first delivery of an over is persisted.
     */
    @Transactional
    public int lockPredictionsForOver(String matchId, int cycleNumber, int inningsNumber, int overNumber) {
        List<PredictionEntity> open = predictionRepository
                .findByMatchIdAndCycleNumberAndInningsNumberAndOverNumberAndStatus(
                        matchId, cycleNumber, inningsNumber, overNumber, "OPEN");
        Instant now = Instant.now();
        for (PredictionEntity p : open) {
            p.setStatus("LOCKED");
            p.setLockedAt(now);
        }
        if (!open.isEmpty()) {
            predictionRepository.saveAll(open);
        }
        return open.size();
    }

    /**
     * Called transactionally when an over finishes (or innings ends early due to all-out/target chase).
     */
    @Transactional
    public List<PredictionResultEntity> evaluateOverPredictions(
            String matchId, int cycleNumber, int inningsNumber, int overNumber) {

        List<BallEntity> overBalls = ballRepository
                .findByMatchIdAndCycleNumberAndInningsNumberAndOverNumberOrderBySeqAsc(
                        matchId, cycleNumber, inningsNumber, overNumber);
        if (overBalls.isEmpty()) {
            return List.of();
        }
        int actualRuns = overBalls.stream().mapToInt(BallEntity::getRunsTotal).sum();
        String actualBucket = CricketScoringEngine.bucketForRuns(actualRuns);

        List<PredictionEntity> candidates = new ArrayList<>();
        candidates.addAll(predictionRepository
                .findByMatchIdAndCycleNumberAndInningsNumberAndOverNumberAndStatus(
                        matchId, cycleNumber, inningsNumber, overNumber, "LOCKED"));
        candidates.addAll(predictionRepository
                .findByMatchIdAndCycleNumberAndInningsNumberAndOverNumberAndStatus(
                        matchId, cycleNumber, inningsNumber, overNumber, "OPEN"));

        List<PredictionResultEntity> savedResults = new ArrayList<>();
        for (PredictionEntity p : candidates) {
            if (resultRepository.findByPredictionId(p.getId()).isPresent()) {
                continue;
            }
            int points = CricketScoringEngine.calculatePredictionPoints(p.getBucket(), actualBucket);
            boolean exact = points == 10;

            p.setStatus("EVALUATED");
            if (p.getLockedAt() == null) {
                p.setLockedAt(Instant.now());
            }
            predictionRepository.save(p);

            PredictionResultEntity res = new PredictionResultEntity();
            res.setPredictionId(p.getId());
            res.setMatchId(matchId);
            res.setCycleNumber(cycleNumber);
            res.setUserId(p.getUserId());
            res.setInningsNumber(inningsNumber);
            res.setOverNumber(overNumber);
            res.setPredictedBucket(p.getBucket());
            res.setActualRuns(actualRuns);
            res.setActualBucket(actualBucket);
            res.setPointsAwarded(points);
            res.setExactHit(exact);
            savedResults.add(resultRepository.save(res));
        }

        if (!savedResults.isEmpty()) {
            Map<String, Object> event = new LinkedHashMap<>();
            event.put("type", "prediction_evaluated");
            event.put("matchId", matchId);
            event.put("innings", inningsNumber);
            event.put("over", overNumber);
            event.put("actualRuns", actualRuns);
            event.put("actualBucket", actualBucket);
            event.put("evaluatedCount", savedResults.size());
            event.put("timestamp", Instant.now().toString());
            eventPublisher.publishObject(matchId, "prediction_evaluated", event);
        }

        return savedResults;
    }

    @Transactional(readOnly = true)
    public List<PredictionDto> getUserPredictions(String matchId, Long userId) {
        List<PredictionEntity> preds = predictionRepository.findByMatchIdAndUserIdOrderByCreatedAtDesc(matchId, userId);
        Map<Long, PredictionResultEntity> resultsByPredId = resultRepository
                .findByMatchIdAndUserIdOrderByEvaluatedAtDesc(matchId, userId)
                .stream()
                .collect(Collectors.toMap(PredictionResultEntity::getPredictionId, Function.identity(), (a, b) -> a));
        return preds.stream()
                .map(p -> toDto(p, resultsByPredId.get(p.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<LeaderboardEntryDto> getLeaderboard(String matchId) {
        List<PredictionResultEntity> results = resultRepository.findByMatchIdOrderByEvaluatedAtAsc(matchId);
        if (results.isEmpty()) {
            return List.of();
        }

        Map<Long, List<PredictionResultEntity>> byUser = results.stream()
                .collect(Collectors.groupingBy(PredictionResultEntity::getUserId));
        Map<Long, UserEntity> usersById = userRepository.findAllById(byUser.keySet())
                .stream()
                .collect(Collectors.toMap(UserEntity::getId, Function.identity()));

        List<LeaderboardEntryDto> unsorted = new ArrayList<>();
        for (Map.Entry<Long, List<PredictionResultEntity>> entry : byUser.entrySet()) {
            Long uid = entry.getKey();
            List<PredictionResultEntity> list = entry.getValue();
            int totalPts = 0;
            int exactHits = 0;
            int closeHits = 0;
            int currentStreak = 0;
            int bestStreak = 0;
            for (PredictionResultEntity r : list) {
                totalPts += r.getPointsAwarded();
                if (r.isExactHit()) {
                    exactHits++;
                    currentStreak++;
                    bestStreak = Math.max(bestStreak, currentStreak);
                } else {
                    if (r.getPointsAwarded() == 3) {
                        closeHits++;
                    }
                    currentStreak = 0;
                }
            }
            int total = list.size();
            double accuracy = total == 0 ? 0.0 : Math.round(((double) exactHits * 100.0 / total) * 10.0) / 10.0;
            UserEntity u = usersById.get(uid);
            String name = u != null ? u.getName() : ("Fan #" + uid);

            unsorted.add(new LeaderboardEntryDto(
                    0, uid, name, totalPts, total, exactHits, closeHits, accuracy, currentStreak, bestStreak));
        }

        unsorted.sort(Comparator.comparingInt(LeaderboardEntryDto::totalPoints).reversed()
                .thenComparingInt(LeaderboardEntryDto::exactHits).reversed()
                .thenComparingDouble(LeaderboardEntryDto::accuracy).reversed()
                .thenComparing(LeaderboardEntryDto::name));

        List<LeaderboardEntryDto> ranked = new ArrayList<>(unsorted.size());
        int currentRank = 1;
        for (int i = 0; i < unsorted.size(); i++) {
            LeaderboardEntryDto e = unsorted.get(i);
            if (i > 0) {
                LeaderboardEntryDto prev = unsorted.get(i - 1);
                boolean tied = prev.totalPoints() == e.totalPoints()
                        && prev.exactHits() == e.exactHits()
                        && Double.compare(prev.accuracy(), e.accuracy()) == 0;
                if (!tied) {
                    currentRank = i + 1;
                }
            }
            ranked.add(new LeaderboardEntryDto(
                    currentRank,
                    e.userId(),
                    e.name(),
                    e.totalPoints(),
                    e.totalPredictions(),
                    e.exactHits(),
                    e.closeHits(),
                    e.accuracy(),
                    e.currentStreak(),
                    e.bestStreak()));
        }
        return ranked;
    }

    private PredictionDto toDto(PredictionEntity p, PredictionResultEntity r) {
        return new PredictionDto(
                p.getId(),
                p.getMatchId(),
                p.getCycleNumber(),
                p.getUserId(),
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
    }
}
