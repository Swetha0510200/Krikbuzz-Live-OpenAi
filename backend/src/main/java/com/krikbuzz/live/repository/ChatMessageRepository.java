package com.krikbuzz.live.repository;

import com.krikbuzz.live.entity.ChatMessageEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessageEntity, Long> {
    List<ChatMessageEntity> findTop100ByMatchIdOrderByCreatedAtDesc(String matchId);

    List<ChatMessageEntity> findTop100ByOrderByCreatedAtDesc();

    long countByUserId(Long userId);
}
