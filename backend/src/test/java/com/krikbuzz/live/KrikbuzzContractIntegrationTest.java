package com.krikbuzz.live;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.cricket.CricketScoringEngine.DeliveryOutcome;
import com.krikbuzz.live.service.ChatRateLimiter;
import com.krikbuzz.live.service.MatchSimulatorService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class KrikbuzzContractIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MatchSimulatorService simulatorService;

    @Autowired
    private ChatRateLimiter chatRateLimiter;

    private String baseUrl() {
        return "http://localhost:" + port;
    }

    @BeforeEach
    void resetRateLimit() {
        chatRateLimiter.reset();
    }

    @Test
    @Order(1)
    void healthEndpointReturnsExactContract() throws Exception {
        ResponseEntity<String> res = rest.getForEntity(baseUrl() + "/api/health", String.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        JsonNode json = objectMapper.readTree(res.getBody());
        assertEquals("ok", json.path("status").asText());
    }

    @Test
    @Order(2)
    void authSignupLoginRbacAndDemoMatchContract() throws Exception {
        // Public signup always assigns fan role.
        Map<String, String> signupReq = Map.of(
                "email", "priya@example.com",
                "password", "secure-password-1",
                "name", "Priya Fan"
        );
        ResponseEntity<String> signupRes = rest.postForEntity(baseUrl() + "/api/auth/signup", signupReq, String.class);
        assertEquals(HttpStatus.CREATED, signupRes.getStatusCode());
        JsonNode signupJson = objectMapper.readTree(signupRes.getBody());
        String fanToken = signupJson.path("token").asText();
        assertFalse(fanToken.isBlank());
        assertEquals("fan", signupJson.path("user").path("role").asText());

        // Duplicate signup -> 409 Conflict
        ResponseEntity<String> dupRes = rest.postForEntity(baseUrl() + "/api/auth/signup", signupReq, String.class);
        assertEquals(HttpStatus.CONFLICT, dupRes.getStatusCode());

        // Invalid login -> 401
        ResponseEntity<String> badLogin = rest.postForEntity(
                baseUrl() + "/api/auth/login",
                Map.of("email", "priya@example.com", "password", "wrong"),
                String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, badLogin.getStatusCode());

        // Valid login
        ResponseEntity<String> loginRes = rest.postForEntity(
                baseUrl() + "/api/auth/login",
                Map.of("email", "priya@example.com", "password", "secure-password-1"),
                String.class);
        assertEquals(HttpStatus.OK, loginRes.getStatusCode());

        // Admin login (seeded from application-test.yml)
        ResponseEntity<String> adminLogin = rest.postForEntity(
                baseUrl() + "/api/auth/login",
                Map.of("email", "admin@test.krikbuzz.live", "password", "AdminTestPassword!1"),
                String.class);
        assertEquals(HttpStatus.OK, adminLogin.getStatusCode());
        String adminToken = objectMapper.readTree(adminLogin.getBody()).path("token").asText();

        // Simulate endpoint RBAC: unauth=401, fan=403, admin=200
        assertEquals(HttpStatus.UNAUTHORIZED,
                rest.postForEntity(baseUrl() + "/api/matches/demo/simulate", null, String.class).getStatusCode());

        assertEquals(HttpStatus.FORBIDDEN,
                rest.exchange(baseUrl() + "/api/matches/demo/simulate", HttpMethod.POST,
                        authEntity(null, fanToken), String.class).getStatusCode());

        ResponseEntity<String> adminSim = rest.exchange(
                baseUrl() + "/api/matches/demo/simulate", HttpMethod.POST,
                authEntity(Map.of("balls", 2), adminToken), String.class);
        assertEquals(HttpStatus.OK, adminSim.getStatusCode());

        // Matches endpoint includes demo
        ResponseEntity<String> matchesRes = rest.getForEntity(baseUrl() + "/api/matches", String.class);
        assertEquals(HttpStatus.OK, matchesRes.getStatusCode());
        JsonNode matchesJson = objectMapper.readTree(matchesRes.getBody());
        assertTrue(matchesJson.isArray());
        boolean hasDemo = false;
        for (JsonNode m : matchesJson) {
            if ("demo".equals(m.path("id").asText())) hasDemo = true;
        }
        assertTrue(hasDemo, "GET /api/matches must include match ID 'demo'");

        // Balls since seq returns strictly greater ascending balls
        ResponseEntity<String> ballsRes = rest.getForEntity(baseUrl() + "/api/matches/demo/balls?since=1", String.class);
        assertEquals(HttpStatus.OK, ballsRes.getStatusCode());
        JsonNode balls = objectMapper.readTree(ballsRes.getBody()).path("balls");
        assertTrue(balls.isArray() && balls.size() >= 1);
        long prev = 1;
        for (JsonNode b : balls) {
            long seq = b.path("seq").asLong();
            assertTrue(seq > prev, "seq must be strictly ascending after since=1");
            prev = seq;
        }
    }

    @Test
    @Order(3)
    void predictionLifecycleScoringAndLeaderboard() throws Exception {
        String token = signupAndToken("pred1@example.com", "Predictor One");
        String token2 = signupAndToken("pred2@example.com", "Predictor Two");

        // Invalid bucket rejected -> 400
        ResponseEntity<String> badBucket = rest.exchange(
                baseUrl() + "/api/matches/demo/predictions", HttpMethod.POST,
                authEntity(Map.of("innings", 1, "over", 3, "bucket", "99+"), token), String.class);
        assertEquals(HttpStatus.BAD_REQUEST, badBucket.getStatusCode());

        // Over 1 already started from Order(2) -> 409 locked
        ResponseEntity<String> locked = rest.exchange(
                baseUrl() + "/api/matches/demo/predictions", HttpMethod.POST,
                authEntity(Map.of("innings", 1, "over", 1, "bucket", "0-5"), token), String.class);
        assertEquals(HttpStatus.CONFLICT, locked.getStatusCode());

        // Advance to finish over 1 cleanly (predict over 2 before it begins!)
        ResponseEntity<String> ok1 = rest.exchange(
                baseUrl() + "/api/matches/demo/predictions", HttpMethod.POST,
                authEntity(Map.of("innings", 1, "over", 2, "bucket", "6-10"), token), String.class);
        assertEquals(HttpStatus.CREATED, ok1.getStatusCode());

        ResponseEntity<String> ok2 = rest.exchange(
                baseUrl() + "/api/matches/demo/predictions", HttpMethod.POST,
                authEntity(Map.of("innings", 1, "over", 2, "bucket", "11+"), token2), String.class);
        assertEquals(HttpStatus.CREATED, ok2.getStatusCode());

        // Duplicate submission -> 409
        ResponseEntity<String> dupPred = rest.exchange(
                baseUrl() + "/api/matches/demo/predictions", HttpMethod.POST,
                authEntity(Map.of("innings", 1, "over", 2, "bucket", "0-5"), token), String.class);
        assertEquals(HttpStatus.CONFLICT, dupPred.getStatusCode());

        // Complete over 1 (deliver 4 more legal dots if needed)
        for (int i = 0; i < 6; i++) {
            JsonNode match = objectMapper.readTree(rest.getForEntity(baseUrl() + "/api/matches/demo", String.class).getBody());
            if (match.path("currentOver").asInt() >= 2) break;
            simulatorService.simulateSingleBall("demo", new DeliveryOutcome(1, 0, "NONE", true, false, null));
        }

        // Bowl over 2 for EXACTLY 8 runs (6-10 bucket): 1,1,1,1,4,0
        int[] runs = {1, 1, 1, 1, 4, 0};
        for (int r : runs) {
            simulatorService.simulateSingleBall("demo", new DeliveryOutcome(r, 0, "NONE", true, false, null));
        }

        // Verify leaderboard: Predictor One exact hit (10 pts), Predictor Two adjacent hit (3 pts)
        ResponseEntity<String> lbRes = rest.getForEntity(baseUrl() + "/api/matches/demo/leaderboard", String.class);
        assertEquals(HttpStatus.OK, lbRes.getStatusCode());
        JsonNode lb = objectMapper.readTree(lbRes.getBody());
        assertEquals(2, lb.size());
        assertEquals("Predictor One", lb.get(0).path("name").asText());
        assertEquals(10, lb.get(0).path("totalPoints").asInt());
        assertEquals("Predictor Two", lb.get(1).path("name").asText());
        assertEquals(3, lb.get(1).path("totalPoints").asInt());
    }

    @Test
    @Order(4)
    void chatPersistenceModeration422AndRateLimit429() throws Exception {
        String token = signupAndToken("chatter@example.com", "Chat Fan");

        // Unauth -> 401
        assertEquals(HttpStatus.UNAUTHORIZED,
                rest.postForEntity(baseUrl() + "/api/matches/demo/chat",
                        Map.of("text", "Hello!"), String.class).getStatusCode());

        // Abusive message -> 422
        ResponseEntity<String> abusive = rest.exchange(
                baseUrl() + "/api/matches/demo/chat", HttpMethod.POST,
                authEntity(Map.of("text", "You are such an idiot loser!"), token), String.class);
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, abusive.getStatusCode());

        // 5 clean messages pass, 6th returns 429
        for (int i = 1; i <= 5; i++) {
            ResponseEntity<String> ok = rest.exchange(
                    baseUrl() + "/api/matches/demo/chat", HttpMethod.POST,
                    authEntity(Map.of("text", "What a great shot #" + i), token), String.class);
            assertEquals(HttpStatus.CREATED, ok.getStatusCode());
        }
        ResponseEntity<String> rateLimited = rest.exchange(
                baseUrl() + "/api/matches/demo/chat", HttpMethod.POST,
                authEntity(Map.of("text", "One too fast!"), token), String.class);
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, rateLimited.getStatusCode());
    }

    @Test
    @Order(5)
    void askTheMatchGroundedAnswersAndRefusal() throws Exception {
        ResponseEntity<String> topScorer = rest.postForEntity(
                baseUrl() + "/api/matches/demo/ask",
                Map.of("question", "Who is the top scorer?"), String.class);
        assertEquals(HttpStatus.OK, topScorer.getStatusCode());
        String answer = objectMapper.readTree(topScorer.getBody()).path("answer").asText();
        assertFalse(answer.isBlank());
        assertTrue(answer.contains("runs") || answer.contains("top scorer"));

        ResponseEntity<String> unavailable = rest.postForEntity(
                baseUrl() + "/api/matches/demo/ask",
                Map.of("question", "What is the weather and umpire name?"), String.class);
        assertEquals(HttpStatus.OK, unavailable.getStatusCode());
        String refusal = objectMapper.readTree(unavailable.getBody()).path("answer").asText().toLowerCase();
        assertTrue(refusal.contains("unavailable") || refusal.contains("cannot"));
    }

    @Test
    @Order(6)
    void webSocketReplaysMissedBallsAndStreamsLiveWithoutDuplicates() throws Exception {
        // Ensure at least 3 balls exist, then reconnect with since=2.
        JsonNode before = objectMapper.readTree(rest.getForEntity(baseUrl() + "/api/matches/demo", String.class).getBody());
        long lastBefore = before.path("lastSeq").asLong();
        long since = Math.max(0L, lastBefore - 2);

        List<Long> receivedSeqs = new CopyOnWriteArrayList<>();
        CountDownLatch liveLatch = new CountDownLatch((int) (lastBefore - since) + 1);

        HttpClient client = HttpClient.newHttpClient();
        String wsUrl = "ws://localhost:" + port + "/ws?matchId=demo&since=" + since;
        WebSocket ws = client.newWebSocketBuilder()
                .buildAsync(URI.create(wsUrl), new WebSocket.Listener() {
                    private final StringBuilder buf = new StringBuilder();

                    @Override
                    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                        buf.append(data);
                        if (last) {
                            String msg = buf.toString();
                            buf.setLength(0);
                            try {
                                JsonNode node = objectMapper.readTree(msg);
                                if ("ball".equals(node.path("type").asText())) {
                                    receivedSeqs.add(node.path("seq").asLong());
                                    liveLatch.countDown();
                                }
                            } catch (Exception ignored) {}
                        }
                        webSocket.request(1);
                        return CompletableFuture.completedFuture(null);
                    }
                })
                .get(5, TimeUnit.SECONDS);

        // Give replay a moment, then push 1 live ball
        Thread.sleep(250);
        var liveBall = simulatorService.simulateSingleBall("demo", new DeliveryOutcome(6, 0, "NONE", true, false, null));
        assertNotNull(liveBall);

        assertTrue(liveLatch.await(5, TimeUnit.SECONDS), "Expected replayed balls + live ball via WebSocket");
        ws.sendClose(WebSocket.NORMAL_CLOSURE, "done");

        // Verify strictly increasing order and zero duplicates
        Set<Long> unique = new HashSet<>(receivedSeqs);
        assertEquals(receivedSeqs.size(), unique.size(), "Duplicate ball sequence received on WS");
        for (int i = 1; i < receivedSeqs.size(); i++) {
            assertTrue(receivedSeqs.get(i) > receivedSeqs.get(i - 1), "WS events out of order: " + receivedSeqs);
        }
        assertTrue(receivedSeqs.contains(liveBall.seq()), "Live ball missing from WS stream");
        assertTrue(receivedSeqs.get(0) > since, "Replay must start strictly after since=" + since);
    }

    private String signupAndToken(String email, String name) throws Exception {
        ResponseEntity<String> res = rest.postForEntity(
                baseUrl() + "/api/auth/signup",
                Map.of("email", email, "password", "pass12345", "name", name),
                String.class);
        assertEquals(HttpStatus.CREATED, res.getStatusCode());
        return objectMapper.readTree(res.getBody()).path("token").asText();
    }

    private HttpEntity<Object> authEntity(Object body, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        return new HttpEntity<>(body, headers);
    }
}
