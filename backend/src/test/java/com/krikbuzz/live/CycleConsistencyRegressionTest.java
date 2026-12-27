package com.krikbuzz.live;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.cricket.RosterProvider;
import com.krikbuzz.live.entity.BallEntity;
import com.krikbuzz.live.entity.InningsEntity;
import com.krikbuzz.live.entity.MatchEntity;
import com.krikbuzz.live.entity.MatchEventEntity;
import com.krikbuzz.live.repository.BallRepository;
import com.krikbuzz.live.repository.InningsRepository;
import com.krikbuzz.live.repository.MatchEventRepository;
import com.krikbuzz.live.repository.MatchRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Regression tests for the scoreboard/commentary cycle mismatch & >500-ball replay lag bug.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:krikbuzz_cycle_regression;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
class CycleConsistencyRegressionTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MatchRepository matchRepository;

    @Autowired
    private InningsRepository inningsRepository;

    @Autowired
    private BallRepository ballRepository;

    @Autowired
    private MatchEventRepository matchEventRepository;

    private String baseUrl() {
        return "http://localhost:" + port;
    }

    @Test
    void multiCycleOver500BallsPreservesContractLatestEdgeAndHistoricalMetadata() throws Exception {
        String matchId = "cycle-test";

        MatchEntity match = new MatchEntity();
        match.setId(matchId);
        match.setTitle("Mumbai Mavericks vs Bengaluru Blazers");
        match.setTeamA(RosterProvider.TEAM_A);
        match.setTeamAShort(RosterProvider.TEAM_A_SHORT);
        match.setTeamB(RosterProvider.TEAM_B);
        match.setTeamBShort(RosterProvider.TEAM_B_SHORT);
        match.setVenue(RosterProvider.VENUE);
        match.setFormat("T20");
        match.setTotalOvers(20);
        match.setTossInfo("Mumbai Mavericks won the toss and elected to bat first");
        match.setStatus("LIVE");
        match.setCycleNumber(3);
        match.setCurrentInnings(1);
        match.setBattingTeam(RosterProvider.TEAM_A);
        match.setBowlingTeam(RosterProvider.TEAM_B);
        match.setTargetScore(175); // Cycle 3 target must NOT leak onto Cycle 1/2 balls
        match.setWinner("Cycle3 Winner");
        match.setWinMargin("5 runs");
        match.setLastSeq(560);
        matchRepository.save(match);

        // Cycle 1 (Bengaluru Blazers batting, completed)
        InningsEntity c1Inn = buildInnings(matchId, 1, 1, RosterProvider.TEAM_B, RosterProvider.TEAM_A, 140, 8, 120, "COMPLETED");
        // Cycle 2 (Mumbai Mavericks batting, completed, 101/6 at 11.4 ov)
        InningsEntity c2Inn = buildInnings(matchId, 2, 1, RosterProvider.TEAM_A, RosterProvider.TEAM_B, 101, 6, 70, "COMPLETED");
        // Cycle 3 (Mumbai Mavericks batting, active, 118/4 at 12.2 ov)
        InningsEntity c3Inn = buildInnings(matchId, 3, 1, RosterProvider.TEAM_A, RosterProvider.TEAM_B, 118, 4, 74, "ACTIVE");
        inningsRepository.saveAll(List.of(c1Inn, c2Inn, c3Inn));

        List<BallEntity> balls = new ArrayList<>(560);
        for (int seq = 1; seq <= 560; seq++) {
            int cycle;
            int scoreRuns;
            int scoreWickets;
            String overs;
            if (seq <= 260) {
                cycle = 1;
                scoreRuns = seq % 140;
                scoreWickets = 3;
                overs = "10.0";
            } else if (seq <= 520) {
                cycle = 2;
                scoreRuns = (seq == 520) ? 101 : 95;
                scoreWickets = 6;
                overs = (seq == 520) ? "11.4" : "11.0";
            } else {
                cycle = 3;
                scoreRuns = (seq == 560) ? 118 : 110;
                scoreWickets = 4;
                overs = (seq == 560) ? "12.2" : "12.0";
            }
            balls.add(buildBall(matchId, cycle, seq, 1, scoreRuns, scoreWickets, overs));
        }
        ballRepository.saveAll(balls);

        // 1. Official contract GET /balls?since=0 still returns ascending seq > 0 (capped at 500)
        ResponseEntity<String> contractRes = rest.getForEntity(
                baseUrl() + "/api/matches/" + matchId + "/balls?since=0", String.class);
        assertEquals(HttpStatus.OK, contractRes.getStatusCode());
        JsonNode contractBalls = objectMapper.readTree(contractRes.getBody()).path("balls");
        assertEquals(500, contractBalls.size());
        assertEquals(1, contractBalls.get(0).path("seq").asLong());
        assertEquals(500, contractBalls.get(499).path("seq").asLong());

        // Historical Cycle 1 & 2 balls MUST NOT inherit Cycle 3's targetScore, winner, winMargin, or LIVE status
        JsonNode c1Ball = contractBalls.get(0);
        assertEquals(1, c1Ball.path("cycleNumber").asInt());
        assertEquals("COMPLETED", c1Ball.path("matchStatus").asText());
        assertEquals(RosterProvider.TEAM_B, c1Ball.path("battingTeam").asText());
        assertEquals(RosterProvider.TEAM_A, c1Ball.path("bowlingTeam").asText());
        assertTrue(c1Ball.path("targetScore").isNull(), "Historical ball must not get current cycle targetScore");
        assertTrue(c1Ball.path("winner").isNull(), "Historical ball must not get current cycle winner");
        assertTrue(c1Ball.path("winMargin").isNull(), "Historical ball must not get current cycle winMargin");

        // 2. UI bootstrap endpoint GET /balls/latest?cycleOnly=true&limit=300 returns ONLY Cycle 3 (521..560)
        ResponseEntity<String> latestRes = rest.getForEntity(
                baseUrl() + "/api/matches/" + matchId + "/balls/latest?cycleOnly=true&limit=300", String.class);
        assertEquals(HttpStatus.OK, latestRes.getStatusCode());
        JsonNode latestBalls = objectMapper.readTree(latestRes.getBody()).path("balls");
        assertEquals(40, latestBalls.size());
        assertEquals(521, latestBalls.get(0).path("seq").asLong());
        JsonNode lastBall = latestBalls.get(39);
        assertEquals(560, lastBall.path("seq").asLong());
        assertEquals(3, lastBall.path("cycleNumber").asInt());
        assertEquals(118, lastBall.path("scoreRuns").asInt());
        assertEquals(4, lastBall.path("scoreWickets").asInt());
        assertEquals("12.2", lastBall.path("scoreOvers").asText());

        // Matches scoreboard summary exactly
        JsonNode matchJson = objectMapper.readTree(
                rest.getForEntity(baseUrl() + "/api/matches/" + matchId, String.class).getBody());
        assertEquals(lastBall.path("scoreRuns").asInt(), matchJson.path("runs").asInt());
        assertEquals(lastBall.path("scoreWickets").asInt(), matchJson.path("wickets").asInt());
        assertEquals(lastBall.path("scoreOvers").asText(), matchJson.path("overs").asText());

        // 3. All Cycles history endpoint returns latest mixed cycles in ascending order
        ResponseEntity<String> histRes = rest.getForEntity(
                baseUrl() + "/api/matches/" + matchId + "/balls/latest?cycleOnly=false&limit=100", String.class);
        assertEquals(HttpStatus.OK, histRes.getStatusCode());
        JsonNode histBalls = objectMapper.readTree(histRes.getBody()).path("balls");
        assertEquals(100, histBalls.size());
        assertEquals(461, histBalls.get(0).path("seq").asLong());
        assertEquals(2, histBalls.get(0).path("cycleNumber").asInt());
        assertEquals(560, histBalls.get(99).path("seq").asLong());
        assertEquals(3, histBalls.get(99).path("cycleNumber").asInt());

        // 4. Paginated backfill using GET /balls?since=0&limit=500 -> page 2 since=500 returns 501..560
        JsonNode page2 = objectMapper.readTree(rest.getForEntity(
                baseUrl() + "/api/matches/" + matchId + "/balls?since=500&limit=500", String.class).getBody())
                .path("balls");
        assertEquals(60, page2.size());
        assertEquals(501, page2.get(0).path("seq").asLong());
        assertEquals(560, page2.get(59).path("seq").asLong());
    }

    @Test
    void webSocketSendsResyncRequiredAndLatestTailWhenClientIsMoreThan2000BallsBehind() throws Exception {
        String matchId = "ws-tail-test";
        List<MatchEventEntity> events = new ArrayList<>(2050);
        for (int seq = 1; seq <= 2050; seq++) {
            MatchEventEntity e = new MatchEventEntity();
            e.setMatchId(matchId);
            e.setSeq(seq);
            e.setEventType("ball");
            e.setPayloadJson("{\"type\":\"ball\",\"seq\":" + seq + ",\"cycleNumber\":" + (seq <= 2000 ? 1 : 2) + "}");
            events.add(e);
        }
        // Note: FK on match_events requires match row to exist
        MatchEntity match = new MatchEntity();
        match.setId(matchId);
        match.setTitle("Tail Replay Fixture");
        match.setTeamA(RosterProvider.TEAM_A);
        match.setTeamAShort("MMV");
        match.setTeamB(RosterProvider.TEAM_B);
        match.setTeamBShort("BLZ");
        match.setVenue(RosterProvider.VENUE);
        match.setFormat("T20");
        match.setTotalOvers(20);
        match.setTossInfo("Toss");
        match.setStatus("LIVE");
        match.setCycleNumber(2);
        match.setCurrentInnings(1);
        match.setBattingTeam(RosterProvider.TEAM_A);
        match.setBowlingTeam(RosterProvider.TEAM_B);
        match.setLastSeq(2050);
        matchRepository.save(match);
        matchEventRepository.saveAll(events);

        List<Long> receivedSeqs = new CopyOnWriteArrayList<>();
        CompletableFuture<JsonNode> resyncFuture = new CompletableFuture<>();
        CountDownLatch allTailLatch = new CountDownLatch(2000);

        HttpClient client = HttpClient.newHttpClient();
        WebSocket ws = client.newWebSocketBuilder()
                .buildAsync(URI.create("ws://localhost:" + port + "/ws?matchId=" + matchId + "&since=0"),
                        new WebSocket.Listener() {
                            private final StringBuilder buf = new StringBuilder();

                            @Override
                            public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                                buf.append(data);
                                if (last) {
                                    String text = buf.toString();
                                    buf.setLength(0);
                                    try {
                                        JsonNode node = objectMapper.readTree(text);
                                        String type = node.path("type").asText();
                                        if ("resync_required".equals(type)) {
                                            resyncFuture.complete(node);
                                        } else if ("ball".equals(type)) {
                                            receivedSeqs.add(node.path("seq").asLong());
                                            allTailLatch.countDown();
                                        }
                                    } catch (Exception ignored) {}
                                }
                                webSocket.request(1);
                                return CompletableFuture.completedFuture(null);
                            }
                        })
                .get(5, TimeUnit.SECONDS);

        JsonNode resync = resyncFuture.get(5, TimeUnit.SECONDS);
        assertTrue(resync.path("truncated").asBoolean());
        assertEquals(2050, resync.path("missedCount").asLong());
        assertEquals(51, resync.path("replayingFromSeq").asLong());
        assertEquals(2050, resync.path("latestSeq").asLong());

        assertTrue(allTailLatch.await(10, TimeUnit.SECONDS), "Expected latest 2000 tail balls");
        ws.sendClose(WebSocket.NORMAL_CLOSURE, "done");

        assertEquals(2000, receivedSeqs.size());
        assertEquals(51L, receivedSeqs.get(0));
        assertEquals(2050L, receivedSeqs.get(1999));
        for (int i = 1; i < receivedSeqs.size(); i++) {
            assertTrue(receivedSeqs.get(i) > receivedSeqs.get(i - 1));
        }
    }

    private InningsEntity buildInnings(
            String matchId, int cycle, int innings, String bat, String bowl,
            int runs, int wickets, int legalBalls, String status) {
        InningsEntity i = new InningsEntity();
        i.setMatchId(matchId);
        i.setCycleNumber(cycle);
        i.setInningsNumber(innings);
        i.setBattingTeam(bat);
        i.setBowlingTeam(bowl);
        i.setRuns(runs);
        i.setWickets(wickets);
        i.setLegalBalls(legalBalls);
        i.setStatus(status);
        return i;
    }

    private BallEntity buildBall(
            String matchId, int cycle, long seq, int innings,
            int scoreRuns, int scoreWickets, String scoreOvers) {
        BallEntity b = new BallEntity();
        b.setMatchId(matchId);
        b.setCycleNumber(cycle);
        b.setSeq(seq);
        b.setInningsNumber(innings);
        b.setOverNumber(1);
        b.setBallInOver(1);
        b.setBatter("Aarav Mehta");
        b.setNonStriker("Rohan Kulkarni");
        b.setBowler("Omkar Sawant");
        b.setRunsBatter(1);
        b.setRunsExtras(0);
        b.setRunsTotal(1);
        b.setExtraType("NONE");
        b.setLegalDelivery(true);
        b.setWicket(false);
        b.setBoundaryType("NONE");
        b.setCommentary("Cycle " + cycle + " delivery #" + seq);
        b.setAiCommentaryStatus("FALLBACK");
        b.setScoreRuns(scoreRuns);
        b.setScoreWickets(scoreWickets);
        b.setScoreOvers(scoreOvers);
        return b;
    }
}
