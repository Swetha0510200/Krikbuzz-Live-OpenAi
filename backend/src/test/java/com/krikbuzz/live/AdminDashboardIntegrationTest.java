package com.krikbuzz.live;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.test.context.TestPropertySource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:krikbuzz_admin_qa;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
class AdminDashboardIntegrationTest {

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

    @Autowired
    private com.krikbuzz.live.config.DataInitializer dataInitializer;

    @Autowired
    private com.krikbuzz.live.repository.UserRepository userRepository;

    private String baseUrl() {
        return "http://localhost:" + port;
    }

    @BeforeEach
    void reset() {
        chatRateLimiter.reset();
    }

    @Test
    void adminEndpointsRejectUnauthenticatedAndFanAccounts() throws Exception {
        // Unauthenticated -> 401
        assertEquals(HttpStatus.UNAUTHORIZED,
                rest.getForEntity(baseUrl() + "/api/admin/overview", String.class).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED,
                rest.postForEntity(baseUrl() + "/api/admin/simulator/pause", null, String.class).getStatusCode());

        // Fan token -> 403 on every admin route
        String fanToken = signupAndToken("normalfan@example.com", "Normal Fan");
        assertEquals(HttpStatus.FORBIDDEN,
                rest.exchange(baseUrl() + "/api/admin/overview", HttpMethod.GET,
                        authEntity(null, fanToken), String.class).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN,
                rest.exchange(baseUrl() + "/api/admin/users", HttpMethod.GET,
                        authEntity(null, fanToken), String.class).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN,
                rest.exchange(baseUrl() + "/api/admin/matches", HttpMethod.POST,
                        authEntity(validMatchPayload("unauth-match"), fanToken), String.class).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN,
                rest.exchange(baseUrl() + "/api/admin/simulator/pause", HttpMethod.POST,
                        authEntity(null, fanToken), String.class).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN,
                rest.exchange(baseUrl() + "/api/admin/chat/1", HttpMethod.DELETE,
                        authEntity(null, fanToken), String.class).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN,
                rest.exchange(baseUrl() + "/api/admin/users/1/role", HttpMethod.PATCH,
                        authEntity(Map.of("role", "admin"), fanToken), String.class).getStatusCode());
    }

    @Test
    void fullAdminDashboardLifecycleWorksEndToEndWithoutLeakingSecrets() throws Exception {
        String adminToken = loginAdmin();
        JsonNode fanAuth = signupJson("managefan@example.com", "Manage Fan");
        String fanToken = fanAuth.path("token").asText();
        long fanId = fanAuth.path("user").path("id").asLong();

        // 1. Overview & AI status never leak secrets/passwords/apiKey
        ResponseEntity<String> ovRes = rest.exchange(
                baseUrl() + "/api/admin/overview", HttpMethod.GET, authEntity(null, adminToken), String.class);
        assertEquals(HttpStatus.OK, ovRes.getStatusCode());
        String ovBody = ovRes.getBody();
        assertFalse(ovBody.toLowerCase().contains("password"));
        assertFalse(ovBody.toLowerCase().contains("apikey"));
        assertFalse(ovBody.toLowerCase().contains("secret"));
        JsonNode ov = objectMapper.readTree(ovBody);
        assertEquals("ok", ov.path("system").path("status").asText());
        assertTrue(ov.path("totalUsers").asLong() >= 2);

        ResponseEntity<String> aiRes = rest.exchange(
                baseUrl() + "/api/admin/ai/status", HttpMethod.GET, authEntity(null, adminToken), String.class);
        assertEquals(HttpStatus.OK, aiRes.getStatusCode());
        assertTrue(objectMapper.readTree(aiRes.getBody()).path("fallbackActive").asBoolean());

        // 2. Create match, reject duplicate, update details, simulate, pause/resume, advance innings, complete
        ResponseEntity<String> createRes = rest.exchange(
                baseUrl() + "/api/admin/matches", HttpMethod.POST,
                authEntity(validMatchPayload("finals-2026"), adminToken), String.class);
        assertEquals(HttpStatus.CREATED, createRes.getStatusCode());

        assertEquals(HttpStatus.CONFLICT,
                rest.exchange(baseUrl() + "/api/admin/matches", HttpMethod.POST,
                        authEntity(validMatchPayload("finals-2026"), adminToken), String.class).getStatusCode());

        ResponseEntity<String> patchRes = rest.exchange(
                baseUrl() + "/api/admin/matches/finals-2026", HttpMethod.PATCH,
                authEntity(Map.of("venue", "Eden Legends Stadium", "totalOvers", 10), adminToken), String.class);
        assertEquals(HttpStatus.OK, patchRes.getStatusCode());
        assertEquals("Eden Legends Stadium", objectMapper.readTree(patchRes.getBody()).path("venue").asText());

        // Simulate 2 balls on new match
        simulatorService.simulateSingleBall("finals-2026", new DeliveryOutcome(6, 0, "NONE", true, false, null));
        simulatorService.simulateSingleBall("finals-2026", new DeliveryOutcome(4, 0, "NONE", true, false, null));

        // Pause & resume simulator
        ResponseEntity<String> pauseSim = rest.exchange(
                baseUrl() + "/api/admin/simulator/pause", HttpMethod.POST,
                authEntity(null, adminToken), String.class);
        assertEquals(HttpStatus.OK, pauseSim.getStatusCode());
        assertTrue(objectMapper.readTree(pauseSim.getBody()).path("paused").asBoolean());

        ResponseEntity<String> resumeSim = rest.exchange(
                baseUrl() + "/api/admin/simulator/resume", HttpMethod.POST,
                authEntity(null, adminToken), String.class);
        assertEquals(HttpStatus.OK, resumeSim.getStatusCode());
        assertFalse(objectMapper.readTree(resumeSim.getBody()).path("paused").asBoolean());

        // Pause & resume match status
        ResponseEntity<String> pauseMatch = rest.exchange(
                baseUrl() + "/api/admin/matches/finals-2026/status", HttpMethod.POST,
                authEntity(Map.of("status", "PAUSED"), adminToken), String.class);
        assertEquals(HttpStatus.OK, pauseMatch.getStatusCode());
        assertEquals("PAUSED", objectMapper.readTree(pauseMatch.getBody()).path("status").asText());

        ResponseEntity<String> resumeMatch = rest.exchange(
                baseUrl() + "/api/admin/matches/finals-2026/status", HttpMethod.POST,
                authEntity(Map.of("status", "LIVE"), adminToken), String.class);
        assertEquals(HttpStatus.OK, resumeMatch.getStatusCode());
        assertEquals("LIVE", objectMapper.readTree(resumeMatch.getBody()).path("status").asText());

        // Advance innings 1 -> 2 (target should be 10 + 1 = 11)
        ResponseEntity<String> advRes = rest.exchange(
                baseUrl() + "/api/admin/matches/finals-2026/innings/advance", HttpMethod.POST,
                authEntity(null, adminToken), String.class);
        assertEquals(HttpStatus.OK, advRes.getStatusCode());
        JsonNode adv = objectMapper.readTree(advRes.getBody());
        assertEquals(2, adv.path("currentInnings").asInt());
        assertEquals(11, adv.path("targetScore").asInt());

        // Complete match
        ResponseEntity<String> compRes = rest.exchange(
                baseUrl() + "/api/admin/matches/finals-2026/status", HttpMethod.POST,
                authEntity(Map.of("status", "COMPLETED", "winner", "Chennai Kings", "winMargin", "11 runs"), adminToken),
                String.class);
        assertEquals(HttpStatus.OK, compRes.getStatusCode());
        assertEquals("COMPLETED", objectMapper.readTree(compRes.getBody()).path("status").asText());

        // 3. Users list never exposes passwordHash; role promotion & self-demotion guard work
        ResponseEntity<String> usersRes = rest.exchange(
                baseUrl() + "/api/admin/users", HttpMethod.GET, authEntity(null, adminToken), String.class);
        assertEquals(HttpStatus.OK, usersRes.getStatusCode());
        assertFalse(usersRes.getBody().toLowerCase().contains("passwordhash"));

        ResponseEntity<String> promoteRes = rest.exchange(
                baseUrl() + "/api/admin/users/" + fanId + "/role", HttpMethod.PATCH,
                authEntity(Map.of("role", "admin"), adminToken), String.class);
        assertEquals(HttpStatus.OK, promoteRes.getStatusCode());
        assertEquals("admin", objectMapper.readTree(promoteRes.getBody()).path("role").asText());

        // Admin cannot demote themselves
        JsonNode adminMe = objectMapper.readTree(rest.exchange(
                baseUrl() + "/api/auth/me", HttpMethod.GET, authEntity(null, adminToken), String.class).getBody());
        long adminId = adminMe.path("id").asLong();
        assertEquals(HttpStatus.BAD_REQUEST,
                rest.exchange(baseUrl() + "/api/admin/users/" + adminId + "/role", HttpMethod.PATCH,
                        authEntity(Map.of("role", "fan"), adminToken), String.class).getStatusCode());

        // 4. Predictions monitoring & chat moderation delete
        ResponseEntity<String> predsRes = rest.exchange(
                baseUrl() + "/api/admin/matches/finals-2026/predictions", HttpMethod.GET,
                authEntity(null, adminToken), String.class);
        assertEquals(HttpStatus.OK, predsRes.getStatusCode());

        ResponseEntity<String> postChat = rest.exchange(
                baseUrl() + "/api/matches/finals-2026/chat", HttpMethod.POST,
                authEntity(Map.of("text", "Exciting final match!"), fanToken), String.class);
        assertEquals(HttpStatus.CREATED, postChat.getStatusCode());
        long msgId = objectMapper.readTree(postChat.getBody()).path("id").asLong();

        ResponseEntity<String> delRes = rest.exchange(
                baseUrl() + "/api/admin/chat/" + msgId, HttpMethod.DELETE,
                authEntity(null, adminToken), String.class);
        assertEquals(HttpStatus.OK, delRes.getStatusCode());

        ResponseEntity<String> chatAfter = rest.getForEntity(baseUrl() + "/api/matches/finals-2026/chat", String.class);
        assertEquals(0, objectMapper.readTree(chatAfter.getBody()).size());
    }

    @Test
    void syncAdminFromEnvUpdatesInPlaceWithoutDuplicatesAndUsesBcrypt() throws Exception {
        long adminsBefore = userRepository.countByRole("admin");
        assertTrue(adminsBefore >= 1);

        // First reset any extra promoted admin from previous test so single-admin in-place sync path executes
        var admins = userRepository.findByRoleIgnoreCase("admin");
        for (var a : admins) {
            if (!"admin@test.krikbuzz.live".equalsIgnoreCase(a.getEmail())) {
                a.setRole("fan");
                userRepository.save(a);
            }
        }
        assertEquals(1, userRepository.countByRole("admin"));

        // Update existing admin via env sync method (using non-production dummy test value)
        String updatedEmail = "updated-admin@example.test";
        String updatedPass = "TestSyncPass#99";
        try {
            dataInitializer.syncAdminFromEnv(updatedEmail, "Updated Admin", updatedPass);

            // Verify zero duplicate admins created & password is BCrypt-hashed (not plaintext)
            assertEquals(1, userRepository.countByRole("admin"));
            var saved = userRepository.findByEmailIgnoreCase(updatedEmail).orElseThrow();
            assertEquals("Updated Admin", saved.getName());
            assertEquals("admin", saved.getRole());
            assertNotEquals(updatedPass, saved.getPasswordHash());
            assertTrue(saved.getPasswordHash().startsWith("$2"));

            // Verify login succeeds with updated credentials
            ResponseEntity<String> loginOk = rest.postForEntity(
                    baseUrl() + "/api/auth/login",
                    Map.of("email", updatedEmail, "password", updatedPass),
                    String.class);
            assertEquals(HttpStatus.OK, loginOk.getStatusCode());
            String newToken = objectMapper.readTree(loginOk.getBody()).path("token").asText();

            // Updated admin can access protected admin endpoint
            assertEquals(HttpStatus.OK,
                    rest.exchange(baseUrl() + "/api/admin/overview", HttpMethod.GET,
                            authEntity(null, newToken), String.class).getStatusCode());

            // Public signup still forces fan role and cannot access admin endpoint
            String fanToken = signupAndToken("stillfan@example.test", "Still Fan");
            assertEquals(HttpStatus.FORBIDDEN,
                    rest.exchange(baseUrl() + "/api/admin/overview", HttpMethod.GET,
                            authEntity(null, fanToken), String.class).getStatusCode());

            // Re-running sync is idempotent (no duplicate)
            dataInitializer.syncAdminFromEnv(updatedEmail, "Updated Admin", updatedPass);
            assertEquals(1, userRepository.countByRole("admin"));
        } finally {
            // Restore seeded test admin so test execution order never breaks sibling tests
            dataInitializer.syncAdminFromEnv("admin@test.krikbuzz.live", "Test Admin", "AdminTestPassword!1");
        }
    }

    private Map<String, Object> validMatchPayload(String id) {
        return Map.of(
                "id", id,
                "title", "Chennai Kings vs Kolkata Knights",
                "teamA", "Chennai Kings",
                "teamAShort", "CHK",
                "teamB", "Kolkata Knights",
                "teamBShort", "KKN",
                "venue", "Chepauk Arena",
                "format", "T20",
                "totalOvers", 20
        );
    }

    private String loginAdmin() throws Exception {
        ResponseEntity<String> res = rest.postForEntity(
                baseUrl() + "/api/auth/login",
                Map.of("email", "admin@test.krikbuzz.live", "password", "AdminTestPassword!1"),
                String.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        return objectMapper.readTree(res.getBody()).path("token").asText();
    }

    private JsonNode signupJson(String email, String name) throws Exception {
        ResponseEntity<String> res = rest.postForEntity(
                baseUrl() + "/api/auth/signup",
                Map.of("email", email, "password", "pass12345", "name", name),
                String.class);
        assertEquals(HttpStatus.CREATED, res.getStatusCode());
        return objectMapper.readTree(res.getBody());
    }

    private String signupAndToken(String email, String name) throws Exception {
        return signupJson(email, name).path("token").asText();
    }

    private HttpEntity<Object> authEntity(Object body, String token) {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        h.setBearerAuth(token);
        return new HttpEntity<>(body, h);
    }
}
