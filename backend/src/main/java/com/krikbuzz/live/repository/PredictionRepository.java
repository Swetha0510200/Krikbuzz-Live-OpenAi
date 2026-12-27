package com.krikbuzz.live.repository;

import com.krikbuzz.live.entity.PredictionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PredictionRepository extends JpaRepository<PredictionEntity, Long> {
    Optional<PredictionEntity> findByMatchIdAndCycleNumberAndUserIdAndInningsNumberAndOverNumber(
            String matchId, int cycleNumber, Long userId, int inningsNumber, int overNumber);

    List<PredictionEntity> findByMatchIdAndCycleNumberAndInningsNumberAndOverNumberAndStatus(
            String matchId, int cycleNumber, int inningsNumber, int overNumber, String status);

    List<PredictionEntity> findByMatchIdAndUserIdOrderByCreatedAtDesc(String matchId, Long userId);

    List<PredictionEntity> findByUserIdOrderByCreatedAtDesc(Long userId);

    List<PredictionEntity> findTop100ByMatchIdOrderByCreatedAtDesc(String matchId);

    long countByUserId(Long userId);

    long countByStatus(String status);
}
