package com.krikbuzz.live.repository;

import com.krikbuzz.live.entity.BallEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BallRepository extends JpaRepository<BallEntity, Long> {
    List<BallEntity> findByMatchIdAndSeqGreaterThanOrderBySeqAsc(String matchId, long since);

    List<BallEntity> findByMatchIdAndSeqGreaterThanOrderBySeqAsc(String matchId, long since, Pageable pageable);

    List<BallEntity> findByMatchIdAndCycleNumberOrderBySeqDesc(String matchId, int cycleNumber, Pageable pageable);

    List<BallEntity> findByMatchIdOrderBySeqDesc(String matchId, Pageable pageable);

    List<BallEntity> findByMatchIdAndCycleNumberOrderBySeqAsc(String matchId, int cycleNumber);

    List<BallEntity> findByMatchIdAndCycleNumberAndInningsNumberOrderBySeqAsc(
            String matchId, int cycleNumber, int inningsNumber);

    List<BallEntity> findByMatchIdAndCycleNumberAndInningsNumberAndOverNumberOrderBySeqAsc(
            String matchId, int cycleNumber, int inningsNumber, int overNumber);

    long countByMatchIdAndCycleNumberAndInningsNumberAndOverNumber(
            String matchId, int cycleNumber, int inningsNumber, int overNumber);

    Optional<BallEntity> findTopByMatchIdOrderBySeqDesc(String matchId);

    long countByAiCommentaryStatus(String aiCommentaryStatus);
}
