package com.krikbuzz.live.service;

import com.krikbuzz.live.dto.MatchDtos.BallDto;
import com.krikbuzz.live.entity.BallEntity;
import com.krikbuzz.live.entity.InningsEntity;
import com.krikbuzz.live.entity.MatchEntity;
import com.krikbuzz.live.repository.BallRepository;
import com.krikbuzz.live.repository.InningsRepository;
import com.krikbuzz.live.repository.MatchRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class BallService {

    public static final int DEFAULT_HISTORY_LIMIT = 500;
    public static final int DEFAULT_LATEST_LIMIT = 300;
    public static final int MAX_HISTORY_LIMIT = 1000;

    private final BallRepository ballRepository;
    private final MatchRepository matchRepository;
    private final InningsRepository inningsRepository;
    private final MatchMapper matchMapper;

    public BallService(
            BallRepository ballRepository,
            MatchRepository matchRepository,
            InningsRepository inningsRepository,
            MatchMapper matchMapper) {
        this.ballRepository = ballRepository;
        this.matchRepository = matchRepository;
        this.inningsRepository = inningsRepository;
        this.matchMapper = matchMapper;
    }

    public BallEntity save(BallEntity ball) {
        return ballRepository.save(ball);
    }

    @Transactional(readOnly = true)
    public List<BallDto> getBallsSince(String matchId, long since) {
        return getBallsSince(matchId, since, DEFAULT_HISTORY_LIMIT);
    }

    @Transactional(readOnly = true)
    public List<BallDto> getBallsSince(String matchId, long since, int limit) {
        long safeSince = Math.max(0L, since);
        int safeLimit = Math.max(1, Math.min(MAX_HISTORY_LIMIT, limit));
        MatchEntity match = matchRepository.findById(matchId).orElse(null);
        List<BallEntity> balls = ballRepository
                .findByMatchIdAndSeqGreaterThanOrderBySeqAsc(matchId, safeSince, PageRequest.of(0, safeLimit));
        return mapWithInningsMetadata(matchId, match, balls);
    }

    /**
     * Returns the most recent deliveries (current cycle only by default, or across all cycles)
     * in ascending sequence order so the live UI boots straight at the live edge.
     */
    @Transactional(readOnly = true)
    public List<BallDto> getLatestBalls(String matchId, boolean cycleOnly, int limit) {
        int safeLimit = Math.max(1, Math.min(MAX_HISTORY_LIMIT, limit));
        MatchEntity match = matchRepository.findById(matchId).orElse(null);
        List<BallEntity> desc;
        if (cycleOnly && match != null) {
            desc = ballRepository.findByMatchIdAndCycleNumberOrderBySeqDesc(
                    matchId, match.getCycleNumber(), PageRequest.of(0, safeLimit));
        } else {
            desc = ballRepository.findByMatchIdOrderBySeqDesc(matchId, PageRequest.of(0, safeLimit));
        }
        List<BallEntity> asc = new ArrayList<>(desc);
        Collections.reverse(asc);
        return mapWithInningsMetadata(matchId, match, asc);
    }

    private List<BallDto> mapWithInningsMetadata(String matchId, MatchEntity match, List<BallEntity> balls) {
        if (balls.isEmpty()) {
            return List.of();
        }
        Set<Integer> cycles = balls.stream()
                .map(BallEntity::getCycleNumber)
                .collect(Collectors.toSet());
        Map<String, InningsEntity> inningsMap = new HashMap<>();
        for (InningsEntity inn : inningsRepository.findByMatchIdAndCycleNumberIn(matchId, cycles)) {
            inningsMap.put(inn.getCycleNumber() + ":" + inn.getInningsNumber(), inn);
        }
        return balls.stream()
                .map(b -> matchMapper.toBallDto(
                        b,
                        match,
                        inningsMap.get(b.getCycleNumber() + ":" + b.getInningsNumber())))
                .toList();
    }

    @Transactional
    public void updateCommentary(Long ballId, String commentary, String status) {
        ballRepository.findById(ballId).ifPresent(ball -> {
            ball.setCommentary(commentary);
            ball.setAiCommentaryStatus(status);
            ballRepository.save(ball);
        });
    }
}
