package com.krikbuzz.live.controller;

import com.krikbuzz.live.dto.AdminDtos.*;
import com.krikbuzz.live.dto.FeatureDtos.ChatMessageDto;
import com.krikbuzz.live.dto.MatchDtos.MatchSummaryDto;
import com.krikbuzz.live.security.AuthenticatedUser;
import com.krikbuzz.live.service.AdminService;
import com.krikbuzz.live.service.MatchService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Strictly ADMIN-only management endpoints powering the Krikbuzz Live Admin Dashboard.
 * Protected both by SecurityConfig (.requestMatchers("/api/admin/**").hasRole("ADMIN"))
 * and @PreAuthorize("hasRole('ADMIN')").
 */
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    private final AdminService adminService;
    private final MatchService matchService;

    public AdminController(AdminService adminService, MatchService matchService) {
        this.adminService = adminService;
        this.matchService = matchService;
    }

    @GetMapping("/overview")
    public ResponseEntity<AdminOverviewDto> overview() {
        return ResponseEntity.ok(adminService.getOverview());
    }

    @GetMapping("/matches")
    public ResponseEntity<List<MatchSummaryDto>> listMatches() {
        return ResponseEntity.ok(matchService.getAllMatches());
    }

    @PostMapping("/matches")
    public ResponseEntity<MatchSummaryDto> createMatch(@Valid @RequestBody CreateMatchRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.createMatch(request));
    }

    @PatchMapping("/matches/{id}")
    public ResponseEntity<MatchSummaryDto> updateMatch(
            @PathVariable String id,
            @Valid @RequestBody UpdateMatchRequest request) {
        return ResponseEntity.ok(adminService.updateMatch(id, request));
    }

    @PostMapping("/matches/{id}/status")
    public ResponseEntity<MatchSummaryDto> updateMatchStatus(
            @PathVariable String id,
            @Valid @RequestBody MatchStatusUpdateRequest request) {
        return ResponseEntity.ok(adminService.updateMatchStatus(id, request));
    }

    @PostMapping("/matches/{id}/innings/advance")
    public ResponseEntity<MatchSummaryDto> advanceInnings(@PathVariable String id) {
        return ResponseEntity.ok(adminService.advanceToSecondInnings(id));
    }

    @PostMapping("/simulator/pause")
    public ResponseEntity<SimulatorStatusDto> pauseSimulator() {
        return ResponseEntity.ok(adminService.setSimulatorPaused(true));
    }

    @PostMapping("/simulator/resume")
    public ResponseEntity<SimulatorStatusDto> resumeSimulator() {
        return ResponseEntity.ok(adminService.setSimulatorPaused(false));
    }

    @GetMapping("/users")
    public ResponseEntity<List<AdminUserDto>> listUsers() {
        return ResponseEntity.ok(adminService.listUsers());
    }

    @PatchMapping("/users/{id}/role")
    public ResponseEntity<AdminUserDto> updateUserRole(
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserRoleRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return ResponseEntity.ok(adminService.updateUserRole(id, request.role(), actor.id()));
    }

    @GetMapping("/matches/{id}/predictions")
    public ResponseEntity<List<AdminPredictionDto>> getMatchPredictions(@PathVariable String id) {
        return ResponseEntity.ok(adminService.getMatchPredictions(id));
    }

    @GetMapping("/chat")
    public ResponseEntity<List<ChatMessageDto>> listChat(
            @RequestParam(name = "matchId", required = false) String matchId) {
        return ResponseEntity.ok(adminService.listRecentChat(matchId));
    }

    @DeleteMapping("/chat/{messageId}")
    public ResponseEntity<AdminChatDeleteResponse> deleteChatMessage(@PathVariable Long messageId) {
        return ResponseEntity.ok(adminService.deleteChatMessage(messageId));
    }

    @GetMapping("/ai/status")
    public ResponseEntity<AiStatusDto> aiStatus() {
        return ResponseEntity.ok(adminService.getAiStatus());
    }
}
