package com.krikbuzz.live.repository;

import com.krikbuzz.live.entity.MatchEventEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MatchEventRepository extends JpaRepository<MatchEventEntity, Long> {
    List<MatchEventEntity> findByMatchIdAndEventTypeAndSeqGreaterThanOrderBySeqAsc(
            String matchId, String eventType, long since);

    List<MatchEventEntity> findByMatchIdAndEventTypeAndSeqGreaterThanOrderBySeqAsc(
            String matchId, String eventType, long since, Pageable pageable);

    List<MatchEventEntity> findByMatchIdAndEventTypeAndSeqGreaterThanOrderBySeqDesc(
            String matchId, String eventType, long since, Pageable pageable);

    long countByMatchIdAndEventTypeAndSeqGreaterThan(
            String matchId, String eventType, long since);

    Optional<MatchEventEntity> findByMatchIdAndSeqAndEventType(
            String matchId, long seq, String eventType);

    List<MatchEventEntity> findByMatchIdAndSeqGreaterThanOrderBySeqAsc(String matchId, long since);
}
