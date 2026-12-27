package com.krikbuzz.live.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.Instant;
import java.util.List;

public final class FeatureDtos {

    private FeatureDtos() {}

    public record PredictionRequest(
            @NotNull(message = "innings is required")
            @Min(value = 1, message = "innings must be 1 or 2")
            @Max(value = 2, message = "innings must be 1 or 2")
            Integer innings,

            @NotNull(message = "over is required")
            @Min(value = 1, message = "over must be at least 1")
            @Max(value = 50, message = "over exceeds supported limit")
            Integer over,

            @NotBlank(message = "bucket is required")
            @Pattern(regexp = "0-5|6-10|11\\+", message = "bucket must be one of: 0-5, 6-10, 11+")
            String bucket
    ) {}

    public record PredictionDto(
            Long id,
            String matchId,
            int cycleNumber,
            Long userId,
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

    public record LeaderboardEntryDto(
            int rank,
            Long userId,
            String name,
            int totalPoints,
            int totalPredictions,
            int exactHits,
            int closeHits,
            double accuracy,
            int currentStreak,
            int bestStreak
    ) {}

    public record ChatRequest(
            @NotBlank(message = "Message text is required")
            String text
    ) {}

    public record ChatMessageDto(
            String type,
            Long id,
            String matchId,
            Long userId,
            String userName,
            String userRole,
            String text,
            String moderationStatus,
            String moderationProvider,
            Instant createdAt
    ) {}

    public record AskRequest(
            @NotBlank(message = "Question is required")
            String question
    ) {}

    public record AskResponse(
            String answer,
            String provider,
            List<String> factsUsed
    ) {}

    public record SimulateRequest(
            Integer balls
    ) {}

    public record InningsSummaryDto(
            String type,
            Long id,
            String matchId,
            int cycleNumber,
            int innings,
            String battingTeam,
            String bowlingTeam,
            int scoreRuns,
            int scoreWickets,
            String overs,
            double runRate,
            String headline,
            List<String> highlights,
            String provider,
            Instant createdAt
    ) {}
}
