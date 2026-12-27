package com.krikbuzz.live;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.ai.KrikAiService;
import com.krikbuzz.live.config.RedisPubSubConfig;
import com.krikbuzz.live.cricket.CricketScoringEngine.DeliveryOutcome;
import com.krikbuzz.live.entity.PredictionEntity;
import com.krikbuzz.live.entity.PredictionResultEntity;
import com.krikbuzz.live.entity.UserEntity;
import com.krikbuzz.live.repository.MatchEventRepository;
import com.krikbuzz.live.repository.PredictionRepository;
import com.krikbuzz.live.repository.PredictionResultRepository;
import com.krikbuzz.live.repository.UserRepository;
import com.krikbuzz.live.security.JwtService;
import com.krikbuzz.live.service.BallService;
import com.krikbuzz.live.service.MatchEventService;
import com.krikbuzz.live.service.MatchSimulatorService;
import com.krikbuzz.live.service.MatchStatsService;
import com.krikbuzz.live.service.PredictionService;
import com.krikbuzz.live.websocket.MatchEventPublisher;
import com.krikbuzz.live.websocket.WebSocketBroadcastService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.connection.DefaultMessage;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:krikbuzz_audit_fixes;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
class KrikbuzzAuditFixesTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MatchSimulatorService simulatorService;

    @Autowired
    private MatchEventService matchEventService;

    @Autowired
    private MatchEventRepository matchEventRepository;

    @Autowired
    private BallService ballService;

    @Autowired
    private MatchStatsService matchStatsService;

    @Autowired
    private KrikAiService krikAiService;

    @Autowired
    private PredictionService predictionService;

    @Autowired
    private PredictionRepository predictionRepository;

    @Autowired
    private PredictionResultRepository predictionResultRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    void jwtServiceRejectsMissingPlaceholderAndShortSecrets() {
        assertThrows(IllegalStateException.class, () -> new JwtService("", 3600000));
        assertThrows(IllegalStateException.class, () -> new JwtService("   ", 3600000));
        assertThrows(IllegalStateException.class, () -> new JwtService("short-secret", 3600000));
        assertThrows(IllegalStateException.class,
                () -> new JwtService("replace_with_a_strong_64_char_random_secret_key_for_production_jwt", 3600000));

        // Valid 32+ byte secret succeeds
        JwtService valid = new JwtService("a-very-strong-random-jwt-secret-key-at-least-32-bytes", 3600000);
        String tok = valid.generateToken(1L, "t@example.com", "T User", "fan");
        assertEquals("t@example.com", valid.parseToken(tok).email());
    }

    @Test
    void asyncCommentarySyncUpdatesReplayEventAndBallsLimitWorks() throws Exception {
        var b1 = simulatorService.simulateSingleBall("demo", new DeliveryOutcome(4, 0, "NONE", true, false, null));
        var b2 = simulatorService.simulateSingleBall("demo", new DeliveryOutcome(1, 0, "NONE", true, false, null));
        simulatorService.simulateSingleBall("demo", new DeliveryOutcome(2, 0, "NONE", true, false, null));
        assertNotNull(b1);
        assertNotNull(b2);

        // Sync enriched AI commentary into persisted replay event payload
        String aiLine = "AI enriched: Driven cleanly through cover for four!";
        matchEventService.updateBallCommentaryInEvent("demo", b1.seq(), aiLine, "AI");

        var event = matchEventRepository.findByMatchIdAndSeqAndEventType("demo", b1.seq(), "ball").orElseThrow();
        JsonNode node = objectMapper.readTree(event.getPayloadJson());
        assertEquals(aiLine, node.path("commentary").asText());
        assertEquals("AI", node.path("aiCommentaryStatus").asText());

        // Pagination limit strictly caps returned ball count
        ResponseEntity<String> res = rest.getForEntity(
                "http://localhost:" + port + "/api/matches/demo/balls?since=" + (b1.seq() - 1) + "&limit=2",
                String.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        JsonNode balls = objectMapper.readTree(res.getBody()).path("balls");
        assertEquals(2, balls.size());
        assertEquals(b1.seq(), balls.get(0).path("seq").asLong());
        assertEquals(b2.seq(), balls.get(1).path("seq").asLong());
        assertEquals(2, ballService.getBallsSince("demo", b1.seq() - 1, 2).size());
    }

    @Test
    void runOutDismissalOmitsBowlerCredit() {
        simulatorService.simulateSingleBall("demo", new DeliveryOutcome(0, 0, "NONE", true, true, "RUN_OUT"));
        var analytics = matchStatsService.getAnalytics("demo");
        boolean foundRunOut = analytics.batters().stream()
                .anyMatch(b -> b.out() && "run out".equals(b.dismissal()));
        assertTrue(foundRunOut, "RUN_OUT dismissal must display 'run out' without 'b <bowler>'");
    }

    @Test
    void aiNumericValidationHandlesDecimalNormalizationAndRejectsHallucinations() {
        String facts = "Score: 12/1 in 2.0 overs. SR 150.00. Bowler took 1 wicket.";
        assertTrue(krikAiService.containsOnlyAllowedNumbers("The team is on 12.0/1 after 2 overs (SR 150).", facts));
        assertTrue(krikAiService.containsOnlyAllowedNumbers("Bowler claimed 1 wicket with 12 runs scored.", facts));
        assertFalse(krikAiService.containsOnlyAllowedNumbers("Bowler hit 148 km/h and took 3 wickets.", facts));
        assertFalse(krikAiService.containsOnlyAllowedNumbers("Team scored 13 runs.", facts));
    }

    @Test
    void leaderboardUsesStandardCompetitionTieRanking() {
        String matchId = "demo";
        UserEntity u1 = saveUser("tie1@example.com", "Alpha Fan");
        UserEntity u2 = saveUser("tie2@example.com", "Beta Fan");
        UserEntity u3 = saveUser("tie3@example.com", "Gamma Fan");

        var r1 = saveResult(matchId, u1.getId(), 101, 10, true);
        var r2 = saveResult(matchId, u2.getId(), 102, 10, true);
        var r3 = saveResult(matchId, u3.getId(), 103, 3, false);

        try {
            var lb = predictionService.getLeaderboard(matchId);
            var e1 = lb.stream().filter(e -> e.userId().equals(u1.getId())).findFirst().orElseThrow();
            var e2 = lb.stream().filter(e -> e.userId().equals(u2.getId())).findFirst().orElseThrow();
            var e3 = lb.stream().filter(e -> e.userId().equals(u3.getId())).findFirst().orElseThrow();

            assertEquals(e1.rank(), e2.rank(), "Tied users must share the same rank");
            assertEquals(e1.rank() + 2, e3.rank(), "Next rank after a 2-way tie must skip by 2 (1, 1, 3)");
        } finally {
            // Keep shared H2 DB clean for contract integration tests running in the same JVM.
            predictionResultRepository.deleteAllById(List.of(r1.getId(), r2.getId(), r3.getId()));
            predictionRepository.deleteAllById(List.of(r1.getPredictionId(), r2.getPredictionId(), r3.getPredictionId()));
        }
    }

    @Test
    void redisPublisherHandlesFailureGracefullyAndRelaysOnlyRemoteEvents() throws Exception {
        WebSocketBroadcastService localWs = mock(WebSocketBroadcastService.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        MatchEventPublisher publisher = new MatchEventPublisher(localWs, objectMapper, "krikbuzz:test", redis);

        assertTrue(publisher.isRedisActive());
        // Simulate Redis outage during publish — local WS must STILL receive the event!
        when(redis.convertAndSend(anyString(), anyString())).thenThrow(new RuntimeException("Redis down"));
        assertDoesNotThrow(() -> publisher.publishBall("demo", 42L, "{\"type\":\"ball\",\"seq\":42}"));
        verify(localWs).broadcastBall("demo", 42L, "{\"type\":\"ball\",\"seq\":42}");

        // Verify listener suppresses self-originated events and relays peer events
        RedisPubSubConfig cfg = new RedisPubSubConfig();
        LettuceConnectionFactory dummyFactory = mock(LettuceConnectionFactory.class);
        RedisMessageListenerContainer container = cfg.redisMessageListenerContainer(
                dummyFactory, "krikbuzz:test", localWs, publisher, objectMapper);
        assertNotNull(container);

        var topicField = RedisMessageListenerContainer.class.getDeclaredField("channelMapping");
        topicField.setAccessible(true);
        @SuppressWarnings("unchecked")
        var channelMap = (Map<?, java.util.Collection<org.springframework.data.redis.connection.MessageListener>>) topicField.get(container);
        var listener = channelMap.values().iterator().next().iterator().next();

        String selfMsg = objectMapper.writeValueAsString(Map.of(
                "sourceInstance", publisher.getInstanceId(),
                "matchId", "demo",
                "eventType", "ball",
                "seq", 43,
                "payloadJson", "{\"type\":\"ball\",\"seq\":43}"
        ));
        listener.onMessage(new DefaultMessage("krikbuzz:test".getBytes(StandardCharsets.UTF_8),
                selfMsg.getBytes(StandardCharsets.UTF_8)), null);
        verify(localWs, never()).broadcastRawEvent(eq("demo"), eq("ball"), eq(43L), anyString());

        String remoteMsg = objectMapper.writeValueAsString(Map.of(
                "sourceInstance", "remote-instance-xyz",
                "matchId", "demo",
                "eventType", "ball",
                "seq", 44,
                "payloadJson", "{\"type\":\"ball\",\"seq\":44}"
        ));
        listener.onMessage(new DefaultMessage("krikbuzz:test".getBytes(StandardCharsets.UTF_8),
                remoteMsg.getBytes(StandardCharsets.UTF_8)), null);
        verify(localWs).broadcastRawEvent("demo", "ball", 44L, "{\"type\":\"ball\",\"seq\":44}");
    }

    private UserEntity saveUser(String email, String name) {
        UserEntity u = new UserEntity();
        u.setEmail(email);
        u.setName(name);
        u.setPasswordHash("hashed");
        u.setRole("fan");
        return userRepository.save(u);
    }

    private PredictionResultEntity saveResult(String matchId, Long userId, int over, int points, boolean exact) {
        PredictionEntity p = new PredictionEntity();
        p.setMatchId(matchId);
        p.setCycleNumber(99);
        p.setUserId(userId);
        p.setInningsNumber(1);
        p.setOverNumber(over);
        p.setBucket("6-10");
        p.setStatus("EVALUATED");
        p = predictionRepository.save(p);

        PredictionResultEntity r = new PredictionResultEntity();
        r.setPredictionId(p.getId());
        r.setMatchId(matchId);
        r.setCycleNumber(99);
        r.setUserId(userId);
        r.setInningsNumber(1);
        r.setOverNumber(over);
        r.setPredictedBucket("6-10");
        r.setActualRuns(exact ? 8 : 12);
        r.setActualBucket(exact ? "6-10" : "11+");
        r.setPointsAwarded(points);
        r.setExactHit(exact);
        return predictionResultRepository.save(r);
    }
}
