package com.krikbuzz.live.config;

import com.krikbuzz.live.websocket.MatchWebSocketHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * Registers the native RFC 6455 WebSocket endpoint at /ws?matchId=<id>&since=<seq>.
 *
 * Security note: Raw WebSocket clients (automated competition test harnesses, Node/Python clients)
 * often omit the Origin header, while REST endpoints strictly enforce CORS_ALLOWED_ORIGINS.
 * Authenticated mutations (predictions, chat, simulate) remain protected via JWT Bearer headers on REST.
 * Set krikbuzz.ws.allow-any-origin=false in strict browser-only deployments to restrict to CORS_ALLOWED_ORIGINS.
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final MatchWebSocketHandler matchWebSocketHandler;
    private final boolean allowAnyOrigin;
    private final String[] allowedOrigins;

    public WebSocketConfig(
            MatchWebSocketHandler matchWebSocketHandler,
            @Value("${krikbuzz.ws.allow-any-origin:true}") boolean allowAnyOrigin,
            @Value("${krikbuzz.cors.allowed-origins:*}") String allowedOriginsCsv) {
        this.matchWebSocketHandler = matchWebSocketHandler;
        this.allowAnyOrigin = allowAnyOrigin;
        this.allowedOrigins = java.util.Arrays.stream(allowedOriginsCsv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toArray(String[]::new);
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        var registration = registry.addHandler(matchWebSocketHandler, "/ws");
        if (allowAnyOrigin || allowedOrigins.length == 0) {
            registration.setAllowedOriginPatterns("*");
        } else {
            registration.setAllowedOriginPatterns(allowedOrigins);
        }
    }
}
