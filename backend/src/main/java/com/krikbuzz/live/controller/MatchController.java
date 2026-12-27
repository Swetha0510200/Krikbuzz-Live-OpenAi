package com.krikbuzz.live.controller;

import com.krikbuzz.live.ai.KrikAiService;
import com.krikbuzz.live.dto.FeatureDtos.AskRequest;
import com.krikbuzz.live.dto.FeatureDtos.AskResponse;
import com.krikbuzz.live.dto.FeatureDtos.ChatMessageDto;
import com.krikbuzz.live.dto.FeatureDtos.ChatRequest;
import com.krikbuzz.live.dto.FeatureDtos.InningsSummaryDto;
import com.krikbuzz.live.dto.FeatureDtos.LeaderboardEntryDto;
import com.krikbuzz.live.dto.FeatureDtos.PredictionDto;
import com.krikbuzz.live.dto.FeatureDtos.PredictionRequest;
import com.krikbuzz.live.dto.FeatureDtos.SimulateRequest;
import com.krikbuzz.live.dto.MatchDtos.BallDto;
import com.krikbuzz.live.dto.MatchDtos.BallsResponse;
import com.krikbuzz.live.dto.MatchDtos.MatchAnalyticsDto;
import com.krikbuzz.live.dto.MatchDtos.MatchSummaryDto;
import com.krikbuzz.live.security.AuthenticatedUser;
import com.krikbuzz.live.service.BallService;
import com.krikbuzz.live.service.ChatService;
import com.krikbuzz.live.service.MatchService;
import com.krikbuzz.live.service.MatchSimulatorService;
import com.krikbuzz.live.service.MatchStatsService;
import com.krikbuzz.live.service.PredictionService;
import com.krikbuzz.live.websocket.MatchEventPublisher;
import com.krikbuzz.live.websocket.WebSocketBroadcastService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Official Krikbuzz Live API Controller.
 * Preserves every mandatory competition contract endpoint verbatim.
 */
@RestController
@RequestMapping("/api/matches")
public class MatchController {

    private final MatchService matchService;
    private final BallService ballService;
    private final PredictionService predictionService;
    private final ChatService chatService;
    private final KrikAiService krikAiService;
    private final MatchStatsService matchStatsService;
    private final MatchSimulatorService simulatorService;
    private final WebSocketBroadcastService wsBroadcastService;
    private final MatchEventPublisher eventPublisher;

    public MatchController(
            MatchService matchService,
            BallService ballService,
            PredictionService predictionService,
            ChatService chatService,
            KrikAiService krikAiService,
            MatchStatsService matchStatsService,
            MatchSimulatorService simulatorService,
            WebSocketBroadcastService wsBroadcastService,
            MatchEventPublisher eventPublisher) {
        this.matchService = matchService;
        this.ballService = ballService;
        this.predictionService = predictionService;
        this.chatService = chatService;
        this.krikAiService = krikAiService;
        this.matchStatsService = matchStatsService;
        this.simulatorService = simulatorService;
        this.wsBroadcastService = wsBroadcastService;
        this.eventPublisher = eventPublisher;
    }

    @GetMapping
    public ResponseEntity<List<MatchSummaryDto>> listMatches() {
        return ResponseEntity.ok(matchService.getAllMatches());
    }

    @GetMapping("/{id}")
    public ResponseEntity<MatchSummaryDto> getMatch(@PathVariable String id) {
        return ResponseEntity.ok(matchService.getMatch(id));
    }

    @GetMapping("/{id}/balls")
    public ResponseEntity<BallsResponse> getBallsSince(
            @PathVariable String id,
            @RequestParam(name = "since", defaultValue = "0") long since,
            @RequestParam(name = "limit", defaultValue = "500") int limit) {
        // Ensure match exists before returning balls list.
        matchService.getMatch(id);
        return ResponseEntity.ok(new BallsResponse(ballService.getBallsSince(id, since, limit)));
    }

    @GetMapping("/{id}/balls/latest")
    public ResponseEntity<BallsResponse> getLatestBalls(
            @PathVariable String id,
            @RequestParam(name = "cycleOnly", defaultValue = "true") boolean cycleOnly,
            @RequestParam(name = "limit", defaultValue = "300") int limit) {
        matchService.getMatch(id);
        return ResponseEntity.ok(new BallsResponse(ballService.getLatestBalls(id, cycleOnly, limit)));
    }

    @PostMapping("/{id}/predictions")
    public ResponseEntity<PredictionDto> submitPrediction(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody PredictionRequest request) {
        PredictionDto created = predictionService.submitPrediction(id, user.id(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/{id}/predictions/me")
    public ResponseEntity<List<PredictionDto>> getMyPredictions(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return ResponseEntity.ok(predictionService.getUserPredictions(id, user.id()));
    }

    @GetMapping("/{id}/leaderboard")
    public ResponseEntity<List<LeaderboardEntryDto>> getLeaderboard(@PathVariable String id) {
        matchService.getMatch(id);
        return ResponseEntity.ok(predictionService.getLeaderboard(id));
    }

    @GetMapping("/{id}/chat")
    public ResponseEntity<List<ChatMessageDto>> getChat(@PathVariable String id) {
        matchService.getMatch(id);
        return ResponseEntity.ok(chatService.getRecentMessages(id));
    }

    @PostMapping("/{id}/chat")
    public ResponseEntity<ChatMessageDto> postChat(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody ChatRequest request) {
        ChatMessageDto created = chatService.postMessage(id, user, request.text());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping("/{id}/ask")
    public ResponseEntity<AskResponse> askMatch(
            @PathVariable String id,
            @Valid @RequestBody AskRequest request) {
        return ResponseEntity.ok(krikAiService.askMatch(id, request.question()));
    }

    @GetMapping("/{id}/analytics")
    public ResponseEntity<MatchAnalyticsDto> getAnalytics(@PathVariable String id) {
        return ResponseEntity.ok(matchStatsService.getAnalytics(id));
    }

    @GetMapping("/{id}/summaries")
    public ResponseEntity<List<InningsSummaryDto>> getInningsSummaries(@PathVariable String id) {
        matchService.getMatch(id);
        return ResponseEntity.ok(krikAiService.getSummaries(id));
    }

    @GetMapping("/{id}/ws-stats")
    public ResponseEntity<Map<String, Object>> getWsStats(@PathVariable String id) {
        matchService.getMatch(id);
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("matchId", id);
        stats.put("connectedClients", wsBroadcastService.getConnectedClientCount(id));
        stats.put("redisPubSubActive", eventPublisher.isRedisActive());
        stats.put("instanceId", eventPublisher.getInstanceId());
        return ResponseEntity.ok(stats);
    }

    @PostMapping("/{id}/simulate")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> simulate(
            @PathVariable String id,
            @RequestBody(required = false) SimulateRequest request) {
        int count = (request != null && request.balls() != null)
                ? Math.max(1, Math.min(20, request.balls()))
                : 1;
        List<BallDto> generated = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            BallDto b = simulatorService.forceDemoTick(id);
            if (b != null) {
                generated.add(b);
            }
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "ok");
        body.put("matchId", id);
        body.put("simulatedCount", generated.size());
        body.put("balls", generated);
        return ResponseEntity.ok(body);
    }
}
