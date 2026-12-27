package com.krikbuzz.live.dto;

import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.List;

public final class AdminDtos {

    private AdminDtos() {}

    public record SimulatorStatusDto(
            boolean enabled,
            boolean paused,
            boolean running,
            long intervalMs,
            String demoMatchId,
            String matchStatus
    ) {}

    public record AiStatusDto(
            boolean configured,
            String activeProvider,
            String configuredProvider,
            String model,
            int timeoutMs,
            boolean fallbackActive,
            long totalAiCommentaries,
            long totalFallbackCommentaries,
            long totalInningsSummaries
    ) {}

    public record WebSocketStatusDto(
            boolean redisPubSubActive,
            String instanceId,
            int totalConnectedClients
    ) {}

    public record SystemHealthDto(
            String status,
            String javaVersion,
            long uptimeSeconds,
            long memoryUsedMb,
            long memoryMaxMb
    ) {}

    public record AdminOverviewDto(
            long totalUsers,
            long fanCount,
            long adminCount,
            long totalMatches,
            long liveMatches,
            long pausedMatches,
            long completedMatches,
            long totalBalls,
            long totalPredictions,
            long openPredictions,
            long lockedPredictions,
            long evaluatedPredictions,
            long totalChatMessages,
            long totalInningsSummaries,
            SimulatorStatusDto simulator,
            AiStatusDto ai,
            WebSocketStatusDto websocket,
            SystemHealthDto system
    ) {}

    public record CreateMatchRequest(
            @NotBlank(message = "Match ID is required")
            @Pattern(regexp = "[a-zA-Z0-9_-]{2,64}",
                     message = "Match ID must be 2-64 characters (letters, numbers, hyphen, underscore)")
            String id,

            @NotBlank(message = "Title is required")
            @Size(max = 160)
            String title,

            @NotBlank(message = "Team A name is required")
            @Size(max = 100)
            String teamA,

            @NotBlank(message = "Team A short code is required")
            @Size(min = 2, max = 12)
            String teamAShort,

            @NotBlank(message = "Team B name is required")
            @Size(max = 100)
            String teamB,

            @NotBlank(message = "Team B short code is required")
            @Size(min = 2, max = 12)
            String teamBShort,

            @NotBlank(message = "Venue is required")
            @Size(max = 160)
            String venue,

            @Size(max = 20)
            String format,

            @Min(value = 1, message = "Total overs must be at least 1")
            @Max(value = 50, message = "Total overs cannot exceed 50")
            int totalOvers,

            @Size(max = 200)
            String tossInfo,

            String battingFirst
    ) {}

    public record UpdateMatchRequest(
            @Size(max = 160)
            String title,

            @Size(max = 160)
            String venue,

            @Min(value = 1)
            @Max(value = 50)
            Integer totalOvers,

            @Size(max = 200)
            String tossInfo
    ) {}

    public record MatchStatusUpdateRequest(
            @NotBlank(message = "Status is required")
            @Pattern(regexp = "LIVE|PAUSED|COMPLETED",
                     message = "Status must be LIVE, PAUSED, or COMPLETED")
            String status,

            @Size(max = 100)
            String winner,

            @Size(max = 120)
            String winMargin
    ) {}

    public record UpdateUserRoleRequest(
            @NotBlank(message = "Role is required")
            @Pattern(regexp = "fan|admin", message = "Role must be 'fan' or 'admin'")
            String role
    ) {}

    public record AdminUserDto(
            Long id,
            String name,
            String email,
            String role,
            long predictionCount,
            int totalPoints,
            long chatMessageCount,
            Instant createdAt
    ) {}

    public record AdminPredictionDto(
            Long id,
            String matchId,
            int cycleNumber,
            Long userId,
            String userName,
            int innings,
            int over,
            String bucket,
            String status,
            Integer actualRuns,
            String actualBucket,
            Integer pointsAwarded,
            Boolean exactHit,
            Instant lockedAt,
            Instant createdAt,
            Instant evaluatedAt
    ) {}

    public record AdminChatDeleteResponse(
            String status,
            Long deletedId,
            String matchId
    ) {}
}
