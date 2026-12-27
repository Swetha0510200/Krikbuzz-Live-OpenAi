package com.krikbuzz.live.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.websocket.MatchEventPublisher;
import com.krikbuzz.live.websocket.WebSocketBroadcastService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisPassword;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/**
 * Optional Bonus G1: Redis Pub/Sub wiring for horizontal multi-instance WebSocket scaling.
 * Activated ONLY when krikbuzz.redis.enabled=true (REDIS_ENABLED=true).
 */
@Configuration
@ConditionalOnProperty(name = "krikbuzz.redis.enabled", havingValue = "true")
public class RedisPubSubConfig {

    private static final Logger log = LoggerFactory.getLogger(RedisPubSubConfig.class);

    @Bean
    public LettuceConnectionFactory redisConnectionFactory(
            @Value("${krikbuzz.redis.host:localhost}") String host,
            @Value("${krikbuzz.redis.port:6379}") int port,
            @Value("${krikbuzz.redis.password:}") String password) {
        RedisStandaloneConfiguration cfg = new RedisStandaloneConfiguration(host, port);
        if (password != null && !password.isBlank()) {
            cfg.setPassword(RedisPassword.of(password));
        }
        return new LettuceConnectionFactory(cfg);
    }

    @Bean
    public StringRedisTemplate stringRedisTemplate(LettuceConnectionFactory factory) {
        return new StringRedisTemplate(factory);
    }

    @Bean
    public RedisMessageListenerContainer redisMessageListenerContainer(
            LettuceConnectionFactory factory,
            @Value("${krikbuzz.redis.channel:krikbuzz:match:events}") String channel,
            WebSocketBroadcastService localBroadcast,
            MatchEventPublisher publisher,
            ObjectMapper objectMapper) {

        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(factory);
        container.addMessageListener((message, pattern) -> {
            try {
                JsonNode envelope = objectMapper.readTree(message.getBody());
                String source = envelope.path("sourceInstance").asText("");
                // Ignore events originated by this JVM (already delivered locally).
                if (publisher.getInstanceId().equals(source)) {
                    return;
                }
                String matchId = envelope.path("matchId").asText("");
                String eventType = envelope.path("eventType").asText("");
                long seq = envelope.path("seq").asLong(-1L);
                String payloadJson = envelope.path("payloadJson").asText("");
                if (!matchId.isEmpty() && !payloadJson.isEmpty()) {
                    localBroadcast.broadcastRawEvent(matchId, eventType, seq, payloadJson);
                }
            } catch (Exception ex) {
                log.warn("Failed to relay Redis Pub/Sub event: {}", ex.getMessage());
            }
        }, new ChannelTopic(channel));
        log.info("Redis Pub/Sub scaling enabled on channel '{}'", channel);
        return container;
    }
}
