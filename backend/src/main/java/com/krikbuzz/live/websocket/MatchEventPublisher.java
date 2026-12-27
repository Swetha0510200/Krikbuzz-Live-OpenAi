package com.krikbuzz.live.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Abstraction for broadcasting committed match events across one or many backend instances.
 * - When Redis Pub/Sub is disabled (default) or temporarily unavailable, delivers directly
 *   to local WebSocket sessions via WebSocketBroadcastService.
 * - When Redis Pub/Sub is enabled, delivers locally AND publishes an envelope to Redis so
 *   peer backend instances forward the same event to their own connected fans without loops.
 */
@Service
public class MatchEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(MatchEventPublisher.class);

    private final String instanceId = UUID.randomUUID().toString();
    private final WebSocketBroadcastService localBroadcast;
    private final ObjectMapper objectMapper;
    private final String channel;
    private final StringRedisTemplate redisTemplate;

    public MatchEventPublisher(
            WebSocketBroadcastService localBroadcast,
            ObjectMapper objectMapper,
            @Value("${krikbuzz.redis.channel:krikbuzz:match:events}") String channel,
            @Autowired(required = false) StringRedisTemplate redisTemplate) {
        this.localBroadcast = localBroadcast;
        this.objectMapper = objectMapper;
        this.channel = channel;
        this.redisTemplate = redisTemplate;
    }

    public String getInstanceId() {
        return instanceId;
    }

    public boolean isRedisActive() {
        return redisTemplate != null;
    }

    public void publishBall(String matchId, long seq, String payloadJson) {
        localBroadcast.broadcastBall(matchId, seq, payloadJson);
        publishToRedis(matchId, "ball", seq, payloadJson);
    }

    public void publishObject(String matchId, String eventType, Object payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            localBroadcast.broadcastRawEvent(matchId, eventType, -1L, json);
            publishToRedis(matchId, eventType, -1L, json);
        } catch (Exception ex) {
            log.warn("Failed to serialize {} event for match {}: {}", eventType, matchId, ex.getMessage());
        }
    }

    private void publishToRedis(String matchId, String eventType, long seq, String payloadJson) {
        if (redisTemplate == null) {
            return;
        }
        try {
            Map<String, Object> envelope = new LinkedHashMap<>();
            envelope.put("sourceInstance", instanceId);
            envelope.put("matchId", matchId);
            envelope.put("eventType", eventType);
            envelope.put("seq", seq);
            envelope.put("payloadJson", payloadJson);
            redisTemplate.convertAndSend(channel, objectMapper.writeValueAsString(envelope));
        } catch (Exception ex) {
            // Graceful degradation: local clients already received the committed event.
            log.warn("Redis Pub/Sub publish failed (continuing with local delivery): {}", ex.getMessage());
        }
    }
}
