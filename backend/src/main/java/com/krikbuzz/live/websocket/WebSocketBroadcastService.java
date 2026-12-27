package com.krikbuzz.live.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.repository.MatchEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * Race-safe WebSocket room manager supporting replay-to-live transition.
 *
 * Replay guarantee:
 * 1. Register client in REPLAYING mode with a per-client buffer BEFORE querying DB.
 * 2. Stream persisted historical ball events where seq > since in ascending order.
 * 3. Under the client's monitor lock, flush buffered live events with seq > lastSentSeq
 *    and flip the client to LIVE mode so zero events are dropped or duplicated.
 */
@Service
public class WebSocketBroadcastService {

    private static final Logger log = LoggerFactory.getLogger(WebSocketBroadcastService.class);
    private static final int SEND_TIME_LIMIT_MS = 5000;
    private static final int BUFFER_SIZE_LIMIT_BYTES = 256 * 1024;
    private static final int REPLAY_PAGE_SIZE = 500;
    private static final int MAX_REPLAY_TOTAL = 2000;

    private final Map<String, Set<ClientConnection>> rooms = new ConcurrentHashMap<>();
    private final Map<String, ClientConnection> bySessionId = new ConcurrentHashMap<>();
    private final MatchEventRepository matchEventRepository;
    private final ObjectMapper objectMapper;

    public WebSocketBroadcastService(
            MatchEventRepository matchEventRepository,
            ObjectMapper objectMapper) {
        this.matchEventRepository = matchEventRepository;
        this.objectMapper = objectMapper;
    }

    private record QueuedEvent(String eventType, long seq, String payload) {}

    private static final class ClientConnection {
        final String matchId;
        final WebSocketSession session;
        final Object lock = new Object();
        boolean replaying = true;
        long lastSentSeq;
        final Deque<QueuedEvent> buffer = new ArrayDeque<>();

        ClientConnection(String matchId, WebSocketSession session, long since) {
            this.matchId = matchId;
            this.session = session;
            this.lastSentSeq = since;
        }
    }

    public void registerAndReplay(WebSocketSession rawSession, String matchId, long since) {
        WebSocketSession safeSession = new ConcurrentWebSocketSessionDecorator(
                rawSession, SEND_TIME_LIMIT_MS, BUFFER_SIZE_LIMIT_BYTES);
        long safeSince = Math.max(0L, since);
        ClientConnection client = new ClientConnection(matchId, safeSession, safeSince);

        rooms.computeIfAbsent(matchId, k -> new CopyOnWriteArraySet<>()).add(client);
        bySessionId.put(rawSession.getId(), client);

        try {
            long missedCount = matchEventRepository.countByMatchIdAndEventTypeAndSeqGreaterThan(
                    matchId, "ball", safeSince);

            if (missedCount > MAX_REPLAY_TOTAL) {
                // Client is significantly behind: replay the MOST RECENT tail instead of stale Cycle 1 events
                // and emit a resync_required frame so the UI cleanly jumps to the live window.
                List<com.krikbuzz.live.entity.MatchEventEntity> descTail =
                        matchEventRepository.findByMatchIdAndEventTypeAndSeqGreaterThanOrderBySeqDesc(
                                matchId, "ball", safeSince, PageRequest.of(0, MAX_REPLAY_TOTAL));
                List<com.krikbuzz.live.entity.MatchEventEntity> ascTail = new ArrayList<>(descTail);
                Collections.reverse(ascTail);

                if (!ascTail.isEmpty()) {
                    long firstSeq = ascTail.get(0).getSeq();
                    long latestSeq = ascTail.get(ascTail.size() - 1).getSeq();
                    Map<String, Object> resync = new LinkedHashMap<>();
                    resync.put("type", "resync_required");
                    resync.put("matchId", matchId);
                    resync.put("requestedSince", safeSince);
                    resync.put("replayingFromSeq", firstSeq);
                    resync.put("latestSeq", latestSeq);
                    resync.put("missedCount", missedCount);
                    resync.put("truncated", true);
                    String resyncJson = objectMapper.writeValueAsString(resync);
                    synchronized (client.lock) {
                        sendRaw(client, resyncJson);
                    }
                    log.warn("Client {} significantly behind ({} missed > {} cap) on match {}; serving latest tail {}..{}",
                            rawSession.getId(), missedCount, MAX_REPLAY_TOTAL, matchId, firstSeq, latestSeq);

                    for (var event : ascTail) {
                        if (!safeSession.isOpen()) {
                            unregister(rawSession.getId());
                            return;
                        }
                        synchronized (client.lock) {
                            if (event.getSeq() > client.lastSentSeq) {
                                sendRaw(client, event.getPayloadJson());
                                client.lastSentSeq = event.getSeq();
                            }
                        }
                    }
                }
            } else {
                // Normal replay path: query ALL missed persisted ball events strictly after `since` in ascending pages.
                long cursor = safeSince;
                while (true) {
                    List<com.krikbuzz.live.entity.MatchEventEntity> history =
                            matchEventRepository.findByMatchIdAndEventTypeAndSeqGreaterThanOrderBySeqAsc(
                                    matchId, "ball", cursor, PageRequest.of(0, REPLAY_PAGE_SIZE));
                    if (history.isEmpty()) {
                        break;
                    }
                    for (var event : history) {
                        if (!safeSession.isOpen()) {
                            unregister(rawSession.getId());
                            return;
                        }
                        synchronized (client.lock) {
                            if (event.getSeq() > client.lastSentSeq) {
                                sendRaw(client, event.getPayloadJson());
                                client.lastSentSeq = event.getSeq();
                            }
                        }
                        cursor = event.getSeq();
                    }
                    if (history.size() < REPLAY_PAGE_SIZE) {
                        break;
                    }
                }
            }

            // Atomically drain buffered live events and transition REPLAYING -> LIVE.
            synchronized (client.lock) {
                while (!client.buffer.isEmpty()) {
                    QueuedEvent queued = client.buffer.pollFirst();
                    if ("ball".equals(queued.eventType())) {
                        if (queued.seq() > client.lastSentSeq) {
                            sendRaw(client, queued.payload());
                            client.lastSentSeq = queued.seq();
                        }
                    } else {
                        sendRaw(client, queued.payload());
                    }
                }
                client.replaying = false;
            }
        } catch (Exception ex) {
            log.warn("Replay failed for session {} on match {}: {}",
                    rawSession.getId(), matchId, ex.getMessage());
            unregister(rawSession.getId());
        }
    }

    public void unregister(String sessionId) {
        ClientConnection client = bySessionId.remove(sessionId);
        if (client != null) {
            Set<ClientConnection> set = rooms.get(client.matchId);
            if (set != null) {
                set.remove(client);
                if (set.isEmpty()) {
                    rooms.remove(client.matchId);
                }
            }
        }
    }

    public void broadcastBall(String matchId, long seq, String payloadJson) {
        broadcast(matchId, "ball", seq, payloadJson);
    }

    public void broadcastRawEvent(String matchId, String eventType, long seq, String payloadJson) {
        broadcast(matchId, eventType, seq, payloadJson);
    }

    public void broadcastObject(String matchId, String eventType, Object payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            broadcast(matchId, eventType, -1L, json);
        } catch (Exception ex) {
            log.warn("Failed to serialize {} event for match {}: {}",
                    eventType, matchId, ex.getMessage());
        }
    }

    /**
     * Periodic WebSocket heartbeat ping & stale-session cleanup.
     */
    @Scheduled(fixedDelay = 25000, initialDelay = 25000)
    public void sendHeartbeatsAndPrune() {
        for (Set<ClientConnection> room : rooms.values()) {
            for (ClientConnection client : room) {
                if (!client.session.isOpen()) {
                    unregister(client.session.getId());
                    continue;
                }
                try {
                    client.session.sendMessage(new PingMessage());
                } catch (IOException | RuntimeException ex) {
                    log.debug("Pruning stale WebSocket session {}: {}",
                            client.session.getId(), ex.getMessage());
                    unregister(client.session.getId());
                }
            }
        }
    }

    private void broadcast(String matchId, String eventType, long seq, String payloadJson) {
        Set<ClientConnection> room = rooms.get(matchId);
        if (room == null || room.isEmpty()) {
            return;
        }
        for (ClientConnection client : room) {
            if (!client.session.isOpen()) {
                unregister(client.session.getId());
                continue;
            }
            synchronized (client.lock) {
                if (client.replaying) {
                    client.buffer.addLast(new QueuedEvent(eventType, seq, payloadJson));
                } else if ("ball".equals(eventType)) {
                    if (seq > client.lastSentSeq) {
                        sendRaw(client, payloadJson);
                        client.lastSentSeq = seq;
                    }
                } else {
                    sendRaw(client, payloadJson);
                }
            }
        }
    }

    private void sendRaw(ClientConnection client, String json) {
        try {
            if (client.session.isOpen()) {
                client.session.sendMessage(new TextMessage(json));
            }
        } catch (IOException | RuntimeException ex) {
            log.debug("Closing dead WebSocket session {}: {}", client.session.getId(), ex.getMessage());
            unregister(client.session.getId());
        }
    }

    public int getConnectedClientCount(String matchId) {
        Set<ClientConnection> set = rooms.get(matchId);
        return set == null ? 0 : set.size();
    }

    public int getTotalConnectedClientCount() {
        int total = 0;
        for (Set<ClientConnection> set : rooms.values()) {
            total += set.size();
        }
        return total;
    }
}
