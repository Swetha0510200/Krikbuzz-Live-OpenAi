package com.krikbuzz.live.service;

import com.krikbuzz.live.ai.ModerationService;
import com.krikbuzz.live.dto.FeatureDtos.ChatMessageDto;
import com.krikbuzz.live.entity.ChatMessageEntity;
import com.krikbuzz.live.exception.ApiException;
import com.krikbuzz.live.repository.ChatMessageRepository;
import com.krikbuzz.live.repository.MatchRepository;
import com.krikbuzz.live.security.AuthenticatedUser;
import com.krikbuzz.live.websocket.MatchEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Service
public class ChatService {

    private final MatchRepository matchRepository;
    private final ChatMessageRepository chatRepository;
    private final ChatRateLimiter rateLimiter;
    private final ModerationService moderationService;
    private final MatchEventPublisher eventPublisher;

    public ChatService(
            MatchRepository matchRepository,
            ChatMessageRepository chatRepository,
            ChatRateLimiter rateLimiter,
            ModerationService moderationService,
            MatchEventPublisher eventPublisher) {
        this.matchRepository = matchRepository;
        this.chatRepository = chatRepository;
        this.rateLimiter = rateLimiter;
        this.moderationService = moderationService;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public ChatMessageDto postMessage(String matchId, AuthenticatedUser user, String rawText) {
        if (!matchRepository.existsById(matchId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "MATCH_NOT_FOUND", "Match not found");
        }
        String text = rawText == null ? "" : rawText.trim();
        if (text.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EMPTY_MESSAGE", "Message text cannot be empty");
        }
        if (text.length() > 500) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MESSAGE_TOO_LONG",
                    "Message must be 500 characters or fewer");
        }

        // 1. Fast deterministic moderation check (zero LLM cost, blocks obvious abuse immediately).
        var ruleBlock = moderationService.quickRuleCheck(text);
        if (ruleBlock.isPresent()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "MESSAGE_BLOCKED",
                    ruleBlock.get().reason());
        }

        // 2. Enforce 5 messages per 10 seconds per user before making any external LLM call.
        if (!rateLimiter.allowMessage(user.id())) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMIT_EXCEEDED",
                    "Rate limit exceeded: maximum 5 messages per 10 seconds.");
        }

        // 3. Dedicated contextual AI moderation with fail-safe rule-based fallback.
        ModerationService.ModerationDecision decision = moderationService.moderateWithLlmIfConfigured(text);
        if (!decision.allowed()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "MESSAGE_BLOCKED",
                    decision.reason() != null ? decision.reason() : "Message blocked by moderation");
        }

        ChatMessageEntity entity = new ChatMessageEntity();
        entity.setMatchId(matchId);
        entity.setUserId(user.id());
        entity.setUserName(user.name());
        entity.setUserRole(user.role());
        entity.setText(text);
        entity.setModerationStatus("APPROVED");
        entity.setModerationProvider(decision.provider());
        entity = chatRepository.save(entity);

        ChatMessageDto dto = toDto(entity);
        eventPublisher.publishObject(matchId, "chat", dto);
        return dto;
    }

    @Transactional(readOnly = true)
    public List<ChatMessageDto> getRecentMessages(String matchId) {
        List<ChatMessageEntity> desc = chatRepository.findTop100ByMatchIdOrderByCreatedAtDesc(matchId);
        List<ChatMessageDto> asc = new ArrayList<>(desc.size());
        for (ChatMessageEntity entity : desc) {
            asc.add(toDto(entity));
        }
        Collections.reverse(asc);
        return asc;
    }

    private ChatMessageDto toDto(ChatMessageEntity e) {
        return new ChatMessageDto(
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
        );
    }
}
