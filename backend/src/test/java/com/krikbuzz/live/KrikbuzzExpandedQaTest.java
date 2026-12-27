package com.krikbuzz.live;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.ai.KrikAiService;
import com.krikbuzz.live.cricket.CricketScoringEngine.DeliveryOutcome;
import com.krikbuzz.live.service.ChatRateLimiter;
import com.krikbuzz.live.service.MatchSimulatorService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class KrikbuzzExpandedQaTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MatchSimulatorService simulatorService;

    @Autowired
    private KrikAiService krikAiService;

    @Autowired
    private ChatRateLimiter chatRateLimiter;

    private String baseUrl() {
        return "http://localhost:" + port;
    }

    @BeforeEach
    void reset() {
        chatRateLimiter.reset();
    }

    @Test
    void signupIgnoresInjectedAdminRoleAndInvalidTokenReturns401() throws Exception {
        // Attempt role escalation during public signup
        Map<String, Object> evilSignup = Map.of(
                "email", "escalate@example.com",
                "password", "strong-pass-9",
                "name", "Role Tester",
                "role", "admin"
        );
        ResponseEntity<String> res = rest.postForEntity(baseUrl() + "/api/auth/signup", evilSignup, String.class);
        assertEquals(HttpStatus.CREATED, res.getStatusCode());
        JsonNode json = objectMapper.readTree(res.getBody());
        assertEquals("fan", json.path("user").path("role").asText(), "Public signup must never grant admin");

        // Invalid JWT token -> 401
        HttpHeaders badHeaders = new HttpHeaders();
        badHeaders.setBearerAuth("not.a.valid.jwt.token");
        ResponseEntity<String> unauth = rest.exchange(
                baseUrl() + "/api/auth/me", HttpMethod.GET, new HttpEntity<>(badHeaders), String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, unauth.getStatusCode());
    }

    @Test
    void concurrentDuplicatePredictionsAllowExactlyOneSuccess() throws Exception {
        String token = signupAndToken("racefan@example.com", "Race Fan");
        ExecutorService pool = Executors.newFixedThreadPool(5);
        CountDownLatch startGate = new CountDownLatch(1);
        AtomicInteger created = new AtomicInteger(0);
        AtomicInteger conflicts = new AtomicInteger(0);

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            futures.add(pool.submit(() -> {
                try {
                    startGate.await();
                    ResponseEntity<String> r = rest.exchange(
                            baseUrl() + "/api/matches/demo/predictions",
                            HttpMethod.POST,
                            authEntity(Map.of("innings", 2, "over", 10, "bucket", "6-10"), token),
                            String.class);
                    if (r.getStatusCode() == HttpStatus.CREATED) created.incrementAndGet();
                    else if (r.getStatusCode() == HttpStatus.CONFLICT) conflicts.incrementAndGet();
                } catch (InterruptedException ignored) {}
            }));
        }
        startGate.countDown();
        for (Future<?> f : futures) f.get(10, TimeUnit.SECONDS);
        pool.shutdown();

        assertEquals(1, created.get(), "Exactly 1 concurrent prediction must succeed");
        assertEquals(4, conflicts.get(), "Remaining 4 concurrent duplicates must return 409 Conflict");
    }

    @Test
    void xssPayloadInChatIsBlockedWith422() throws Exception {
        String token = signupAndToken("xsstest@example.com", "XSS Tester");
        ResponseEntity<String> res = rest.exchange(
                baseUrl() + "/api/matches/demo/chat",
                HttpMethod.POST,
                authEntity(Map.of("text", "<script>alert('xss')</script>"), token),
                String.class);
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, res.getStatusCode());
    }

    @Test
    void aiNumberValidationBlocksHallucinatedStatsAndPlayerLookupWorks() throws Exception {
        // Guardrail check
        assertTrue(krikAiService.containsOnlyAllowedNumbers(
                "Aarav scored 42 runs off 25 balls (SR 168.00).",
                "Batter Aarav Mehta: 42 runs off 25 balls, SR 168.00"));
        assertFalse(krikAiService.containsOnlyAllowedNumbers(
                "Aarav smashed 99 runs with a 152 km/h ball.",
                "Batter Aarav Mehta: 42 runs off 25 balls, SR 168.00"));

        // Ensure at least one ball with known batter exists
        simulatorService.simulateSingleBall("demo", new DeliveryOutcome(4, 0, "NONE", true, false, null));

        ResponseEntity<String> bowlerAns = rest.postForEntity(
                baseUrl() + "/api/matches/demo/ask",
                Map.of("question", "Who is bowling right now?"),
                String.class);
        assertEquals(HttpStatus.OK, bowlerAns.getStatusCode());
        assertTrue(objectMapper.readTree(bowlerAns.getBody()).path("answer").asText().contains("bowling"));

        ResponseEntity<String> playerAns = rest.postForEntity(
                baseUrl() + "/api/matches/demo/ask",
                Map.of("question", "How many runs did Aarav Mehta score?"),
                String.class);
        assertEquals(HttpStatus.OK, playerAns.getStatusCode());
        String pText = objectMapper.readTree(playerAns.getBody()).path("answer").asText();
        assertTrue(pText.contains("Aarav Mehta"), "Should return grounded stats for Aarav Mehta");
    }

    @Test
    void inningsSummaryBonusGeneratesExactlyThreeHighlights() throws Exception {
        // Generate summary deterministically for current innings 1
        var summary = krikAiService.generateAndPersistInningsSummary("demo", 1, 1);
        assertNotNull(summary);
        assertEquals(3, summary.highlights().size(), "Innings summary must have exactly 3 highlights");

        ResponseEntity<String> res = rest.getForEntity(baseUrl() + "/api/matches/demo/summaries", String.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        JsonNode arr = objectMapper.readTree(res.getBody());
        assertTrue(arr.isArray() && arr.size() >= 1);
        assertEquals(3, arr.get(0).path("highlights").size());

        // WS stats endpoint works
        ResponseEntity<String> wsStats = rest.getForEntity(baseUrl() + "/api/matches/demo/ws-stats", String.class);
        assertEquals(HttpStatus.OK, wsStats.getStatusCode());
        assertEquals("demo", objectMapper.readTree(wsStats.getBody()).path("matchId").asText());
        assertFalse(objectMapper.readTree(wsStats.getBody()).path("redisPubSubActive").asBoolean());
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
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        h.setBearerAuth(token);
        return new HttpEntity<>(body, h);
    }
}
