package com.krikbuzz.live.repository;

import com.krikbuzz.live.entity.InningsEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface InningsRepository extends JpaRepository<InningsEntity, Long> {
    Optional<InningsEntity> findByMatchIdAndCycleNumberAndInningsNumber(
            String matchId, int cycleNumber, int inningsNumber);

    List<InningsEntity> findByMatchIdAndCycleNumberOrderByInningsNumberAsc(
            String matchId, int cycleNumber);

    List<InningsEntity> findByMatchIdAndCycleNumberIn(
            String matchId, Collection<Integer> cycleNumbers);
}
