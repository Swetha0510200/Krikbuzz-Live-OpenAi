package com.krikbuzz.live.repository;

import com.krikbuzz.live.entity.PredictionResultEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PredictionResultRepository extends JpaRepository<PredictionResultEntity, Long> {
    Optional<PredictionResultEntity> findByPredictionId(Long predictionId);

    List<PredictionResultEntity> findByMatchIdOrderByEvaluatedAtAsc(String matchId);

    List<PredictionResultEntity> findByMatchIdAndUserIdOrderByEvaluatedAtDesc(String matchId, Long userId);

    List<PredictionResultEntity> findByUserIdOrderByEvaluatedAtDesc(Long userId);
}
