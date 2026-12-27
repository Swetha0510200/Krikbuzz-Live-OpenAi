package com.krikbuzz.live.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.krikbuzz.live.entity.MatchEventEntity;
import com.krikbuzz.live.repository.MatchEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MatchEventService {

    private final MatchEventRepository matchEventRepository;
    private final ObjectMapper objectMapper;

    public MatchEventService(MatchEventRepository matchEventRepository, ObjectMapper objectMapper) {
        this.matchEventRepository = matchEventRepository;
        this.objectMapper = objectMapper;
    }

    public String persistEvent(String matchId, long seq, String eventType, Object payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            MatchEventEntity entity = new MatchEventEntity();
            entity.setMatchId(matchId);
            entity.setSeq(seq);
            entity.setEventType(eventType);
            entity.setPayloadJson(json);
            matchEventRepository.save(entity);
            return json;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to persist match event " + eventType + " seq=" + seq, ex);
        }
    }

    /**
     * Synchronizes async AI-generated commentary back into the persisted replay event payload
     * so reconnecting clients receive the enriched commentary instead of the initial fallback line.
     */
    @Transactional
    public void updateBallCommentaryInEvent(
            String matchId, long seq, String commentary, String aiCommentaryStatus) {
        matchEventRepository.findByMatchIdAndSeqAndEventType(matchId, seq, "ball")
                .ifPresent(event -> {
                    try {
                        ObjectNode node = (ObjectNode) objectMapper.readTree(event.getPayloadJson());
                        node.put("commentary", commentary);
                        node.put("aiCommentaryStatus", aiCommentaryStatus);
                        event.setPayloadJson(objectMapper.writeValueAsString(node));
                        matchEventRepository.save(event);
                    } catch (Exception ignored) {
                        // Preserve existing event payload if JSON mutation fails.
                    }
                });
    }
}
