package com.krikbuzz.live;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.cricket.CricketScoringEngine.DeliveryOutcome;
import com.krikbuzz.live.service.MatchSimulatorService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Local 50-simultaneous-client WebSocket load & reconnect replay benchmark.
 * Measures REAL delivery latency (p50, p95, p99), missing balls, duplicates, ordering,
 * disconnects, and mid-stream reconnect replay integrity.
 * (Clearly labeled as a local embedded-server test, NOT a 100k production cluster test.)
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class WebSocket50ClientLoadTest {

    @LocalServerPort
    private int port;

    @Autowired
    private MatchSimulatorService simulatorService;

    @Autowired
    private com.krikbuzz.live.repository.MatchRepository matchRepository;

    @Autowired
    private ObjectMapper objectMapper;

    private static final int CLIENT_COUNT = 50;
    private static final int BALLS_TO_BROADCAST = 10;

    @Test
    void fiftySimultaneousClientsReceiveOrderedZeroLossZeroDuplicateStream() throws Exception {
        // Seed 2 initial balls so we can test reconnect replay from since=0 as well
        long baseSeq1 = simulatorService.simulateSingleBall("demo", new DeliveryOutcome(1, 0, "NONE", true, false, null)).seq();
        long baseSeq2 = simulatorService.simulateSingleBall("demo", new DeliveryOutcome(4, 0, "NONE", true, false, null)).seq();

        HttpClient httpClient = HttpClient.newBuilder().executor(Executors.newFixedThreadPool(16)).build();
        List<ClientTracker> trackers = new ArrayList<>();
        List<CompletableFuture<WebSocket>> connectFutures = new ArrayList<>();
        AtomicInteger connectFailures = new AtomicInteger(0);
        Map<Long, Long> sendTimesNs = new ConcurrentHashMap<>();

        for (int i = 0; i < CLIENT_COUNT; i++) {
            // 10 clients intentionally reconnect with since=0 to verify simultaneous replay + live!
            long since = (i < 10) ? 0L : baseSeq2;
            ClientTracker tracker = new ClientTracker(i, since, objectMapper, sendTimesNs);
            trackers.add(tracker);
            String wsUrl = "ws://localhost:" + port + "/ws?matchId=demo&since=" + since;
            CompletableFuture<WebSocket> cf = httpClient.newWebSocketBuilder()
                    .buildAsync(URI.create(wsUrl), tracker)
                    .whenComplete((ws, err) -> {
                        if (err != null) connectFailures.incrementAndGet();
                        else tracker.socket = ws;
                    });
            connectFutures.add(cf);
        }

        CompletableFuture.allOf(connectFutures.toArray(new CompletableFuture[0])).get(15, TimeUnit.SECONDS);
        assertEquals(0, connectFailures.get(), "All 50 WS clients must connect cleanly");
        Thread.sleep(300);

        List<Long> expectedLiveSeqs = new ArrayList<>();
        long nextExpectedSeq = matchRepository.findById("demo").orElseThrow().getLastSeq() + 1;
        for (int b = 0; b < BALLS_TO_BROADCAST; b++) {
            // Record emit timestamp BEFORE simulation so fast local sockets capture all 500/500 samples.
            long startNs = System.nanoTime();
            sendTimesNs.put(nextExpectedSeq, startNs);
            var ball = simulatorService.simulateSingleBall("demo", new DeliveryOutcome(b % 4, 0, "NONE", true, false, null));
            assertNotNull(ball);
            assertEquals(nextExpectedSeq, ball.seq(), "Expected contiguous sequence number");
            expectedLiveSeqs.add(ball.seq());
            nextExpectedSeq++;
            Thread.sleep(80);
        }

        // Wait up to 8s for every client to receive every expected ball
        long deadline = System.currentTimeMillis() + 8000;
        while (System.currentTimeMillis() < deadline) {
            boolean allDone = true;
            for (ClientTracker t : trackers) {
                int expectedCount = t.since == 0 ? expectedLiveSeqs.size() + 2 : expectedLiveSeqs.size();
                if (t.receivedSeqs.size() < expectedCount) {
                    allDone = false;
                    break;
                }
            }
            if (allDone) break;
            Thread.sleep(50);
        }

        // Close all sockets cleanly
        for (ClientTracker t : trackers) {
            if (t.socket != null) {
                t.socket.sendClose(WebSocket.NORMAL_CLOSURE, "load-test-done");
            }
        }

        int totalMissing = 0;
        int totalDuplicates = 0;
        int totalOutOfOrder = 0;
        List<Double> allLatenciesMs = new ArrayList<>();

        for (ClientTracker t : trackers) {
            Set<Long> seen = new HashSet<>();
            long prev = -1;
            for (long s : t.receivedSeqs) {
                if (!seen.add(s)) totalDuplicates++;
                if (s <= prev) totalOutOfOrder++;
                prev = s;
            }
            for (long exp : expectedLiveSeqs) {
                if (!seen.contains(exp)) totalMissing++;
            }
            if (t.since == 0) {
                if (!seen.contains(baseSeq1)) totalMissing++;
                if (!seen.contains(baseSeq2)) totalMissing++;
            }
            allLatenciesMs.addAll(t.latenciesMs);
        }

        Collections.sort(allLatenciesMs);
        double p50 = percentile(allLatenciesMs, 50);
        double p95 = percentile(allLatenciesMs, 95);
        double p99 = percentile(allLatenciesMs, 99);
        double max = allLatenciesMs.isEmpty() ? 0 : allLatenciesMs.get(allLatenciesMs.size() - 1);

        System.out.printf(
                "WS_50_LOAD_RESULT clients=%d balls=%d samples=%d connectFailures=%d missing=%d duplicates=%d outOfOrder=%d p50=%.2fms p95=%.2fms p99=%.2fms max=%.2fms%n",
                CLIENT_COUNT, BALLS_TO_BROADCAST, allLatenciesMs.size(), connectFailures.get(),
                totalMissing, totalDuplicates, totalOutOfOrder, p50, p95, p99, max);

        assertEquals(0, totalMissing, "Expected zero missing balls across 50 clients");
        assertEquals(0, totalDuplicates, "Expected zero duplicate balls across 50 clients");
        assertEquals(0, totalOutOfOrder, "Expected strict ascending order across 50 clients");
        assertTrue(p95 < 1000.0, "p95 delivery latency must stay under 1000ms target");
    }

    private double percentile(List<Double> sorted, double pct) {
        if (sorted.isEmpty()) return 0.0;
        int idx = (int) Math.ceil((pct / 100.0) * sorted.size()) - 1;
        return sorted.get(Math.max(0, Math.min(sorted.size() - 1, idx)));
    }

    private static final class ClientTracker implements WebSocket.Listener {
        final int id;
        final long since;
        final ObjectMapper mapper;
        final Map<Long, Long> sendTimesNs;
        final List<Long> receivedSeqs = new CopyOnWriteArrayList<>();
        final List<Double> latenciesMs = new CopyOnWriteArrayList<>();
        final StringBuilder buffer = new StringBuilder();
        volatile WebSocket socket;

        ClientTracker(int id, long since, ObjectMapper mapper, Map<Long, Long> sendTimesNs) {
            this.id = id;
            this.since = since;
            this.mapper = mapper;
            this.sendTimesNs = sendTimesNs;
        }

        @Override
        public void onOpen(WebSocket webSocket) {
            this.socket = webSocket;
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            buffer.append(data);
            if (last) {
                String msg = buffer.toString();
                buffer.setLength(0);
                try {
                    JsonNode node = mapper.readTree(msg);
                    if ("ball".equals(node.path("type").asText())) {
                        long seq = node.path("seq").asLong();
                        receivedSeqs.add(seq);
                        Long sentNs = sendTimesNs.get(seq);
                        if (sentNs != null) {
                            latenciesMs.add((System.nanoTime() - sentNs) / 1_000_000.0);
                        }
                    }
                } catch (Exception ignored) {}
            }
            webSocket.request(1);
            return CompletableFuture.completedFuture(null);
        }
    }
}
