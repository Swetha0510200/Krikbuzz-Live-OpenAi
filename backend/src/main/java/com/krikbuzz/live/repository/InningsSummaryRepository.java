package com.krikbuzz.live.repository;

import com.krikbuzz.live.entity.InningsSummaryEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface InningsSummaryRepository extends JpaRepository<InningsSummaryEntity, Long> {
    Optional<InningsSummaryEntity> findByMatchIdAndCycleNumberAndInningsNumber(
            String matchId, int cycleNumber, int inningsNumber);

    List<InningsSummaryEntity> findByMatchIdOrderByCycleNumberDescInningsNumberDesc(String matchId);
}
