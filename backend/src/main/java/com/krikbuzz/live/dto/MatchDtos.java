package com.krikbuzz.live.dto;

import java.time.Instant;
import java.util.List;

public final class MatchDtos {

    private MatchDtos() {}

    public record InningsDto(
            int inningsNumber,
            String battingTeam,
            String bowlingTeam,
            int runs,
            int wickets,
            int legalBalls,
            String overs,
            double runRate,
            int extras,
            int wides,
            int noBalls,
            int byes,
            int legByes,
            int fours,
            int sixes,
            String currentStriker,
            String currentNonStriker,
            String currentBowler,
            String status
    ) {}

    public record MatchSummaryDto(
            String id,
            String title,
            String teamA,
            String teamAShort,
            String teamB,
            String teamBShort,
            String venue,
            String format,
            int totalOvers,
            String tossInfo,
            String status,
            int cycleNumber,
            int currentInnings,
            int currentOver,
            int nextPredictableOver,
            String battingTeam,
            String bowlingTeam,
            Integer targetScore,
            String winner,
            String winMargin,
            long lastSeq,
            int runs,
            int wickets,
            String overs,
            double runRate,
            Double requiredRunRate,
            Integer runsRequired,
            Integer ballsRemaining,
            String currentStriker,
            String currentNonStriker,
            String currentBowler,
            List<InningsDto> innings,
            Instant updatedAt
    ) {}

    public record BallDto(
            String type,
            long seq,
            String matchId,
            int cycleNumber,
            int innings,
            int over,
            int ballInOver,
            String ballLabel,
            String batter,
            String nonStriker,
            String bowler,
            int runsBatter,
            int runsExtras,
            int runsTotal,
            String extraType,
            boolean legalDelivery,
            boolean wicket,
            String wicketType,
            String dismissedBatter,
            String boundaryType,
            String commentary,
            String aiCommentaryStatus,
            int scoreRuns,
            int scoreWickets,
            String scoreOvers,
            String matchStatus,
            String battingTeam,
            String bowlingTeam,
            Integer targetScore,
            String winner,
            String winMargin,
            Instant createdAt
    ) {}

    public record BallsResponse(List<BallDto> balls) {}

    public record BatterStatDto(
            String name,
            String team,
            int runs,
            int balls,
            int fours,
            int sixes,
            double strikeRate,
            boolean out,
            String dismissal
    ) {}

    public record BowlerStatDto(
            String name,
            String team,
            int legalBalls,
            String overs,
            int runsConceded,
            int wickets,
            int wides,
            int noBalls,
            double economy
    ) {}

    public record OverSummaryDto(
            int innings,
            int over,
            int runs,
            int wickets,
            int extras,
            String bucket,
            double runRate,
            String bowler,
            List<String> symbols
    ) {}

    public record MatchAnalyticsDto(
            String matchId,
            int cycleNumber,
            int currentInnings,
            List<BatterStatDto> batters,
            List<BowlerStatDto> bowlers,
            List<OverSummaryDto> overs,
            BatterStatDto topScorer,
            BowlerStatDto topBowler,
            String momentumTeam,
            String momentumSummary,
            String recap
    ) {}
}
