package com.krikbuzz.live.websocket;

import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;

/**
 * Plain RFC 6455 WebSocket handler matching the official contract:
 *   /ws?matchId=<id>&since=<seq>
 */
@Component
public class MatchWebSocketHandler extends TextWebSocketHandler {

    private final WebSocketBroadcastService broadcastService;

    public MatchWebSocketHandler(WebSocketBroadcastService broadcastService) {
        this.broadcastService = broadcastService;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String matchId = extractQueryParam(session.getUri(), "matchId", "demo");
        long since = parseLong(extractQueryParam(session.getUri(), "since", "0"), 0L);
        broadcastService.registerAndReplay(session, matchId, since);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        String payload = message.getPayload();
        if ("ping".equalsIgnoreCase(payload.trim())) {
            session.sendMessage(new TextMessage("{\"type\":\"pong\"}"));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        broadcastService.unregister(session.getId());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        broadcastService.unregister(session.getId());
    }

    private String extractQueryParam(URI uri, String key, String defaultValue) {
        if (uri == null) {
            return defaultValue;
        }
        String value = UriComponentsBuilder.fromUri(uri).build().getQueryParams().getFirst(key);
        return (value == null || value.isBlank()) ? defaultValue : value.trim();
    }

    private long parseLong(String value, long defaultValue) {
        try {
            long parsed = Long.parseLong(value);
            return Math.max(0L, parsed);
        } catch (NumberFormatException ex) {
            return defaultValue;
        }
    }
}
