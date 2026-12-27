package com.krikbuzz.live.service;

import com.krikbuzz.live.dto.MatchDtos.BallDto;
import com.krikbuzz.live.dto.MatchDtos.InningsDto;
import com.krikbuzz.live.dto.MatchDtos.MatchSummaryDto;
import com.krikbuzz.live.entity.BallEntity;
import com.krikbuzz.live.entity.InningsEntity;
import com.krikbuzz.live.entity.MatchEntity;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class MatchMapper {

    public BallDto toBallDto(BallEntity b, MatchEntity m) {
        return toBallDto(b, m, null);
    }

    /**
     * Maps a BallEntity to BallDto without stamping historical-cycle deliveries
     * with the current cycle's live target, winner, winMargin, or team metadata.
     */
    public BallDto toBallDto(BallEntity b, MatchEntity m, InningsEntity ballInnings) {
        String ballLabel = (b.getOverNumber() - 1) + "." + b.getBallInOver()
                + (b.isLegalDelivery() ? "" : " " + shortExtra(b.getExtraType()));

        boolean isCurrentCycle = m != null && b.getCycleNumber() == m.getCycleNumber();
        String matchStatus = isCurrentCycle ? m.getStatus() : (m != null ? "COMPLETED" : "LIVE");
        String battingTeam = ballInnings != null
                ? ballInnings.getBattingTeam()
                : (isCurrentCycle ? m.getBattingTeam() : null);
        String bowlingTeam = ballInnings != null
                ? ballInnings.getBowlingTeam()
                : (isCurrentCycle ? m.getBowlingTeam() : null);
        Integer targetScore = isCurrentCycle ? m.getTargetScore() : null;
        String winner = isCurrentCycle ? m.getWinner() : null;
        String winMargin = isCurrentCycle ? m.getWinMargin() : null;

        return new BallDto(
                "ball",
                b.getSeq(),
                b.getMatchId(),
                b.getCycleNumber(),
                b.getInningsNumber(),
                b.getOverNumber(),
                b.getBallInOver(),
                ballLabel,
                b.getBatter(),
                b.getNonStriker(),
                b.getBowler(),
                b.getRunsBatter(),
                b.getRunsExtras(),
                b.getRunsTotal(),
                b.getExtraType(),
                b.isLegalDelivery(),
                b.isWicket(),
                b.getWicketType(),
                b.getDismissedBatter(),
                b.getBoundaryType(),
                b.getCommentary(),
                b.getAiCommentaryStatus(),
                b.getScoreRuns(),
                b.getScoreWickets(),
                b.getScoreOvers(),
                matchStatus,
                battingTeam,
                bowlingTeam,
                targetScore,
                winner,
                winMargin,
                b.getCreatedAt()
        );
    }

    public InningsDto toInningsDto(InningsEntity i) {
        return new InningsDto(
                i.getInningsNumber(),
                i.getBattingTeam(),
                i.getBowlingTeam(),
                i.getRuns(),
                i.getWickets(),
                i.getLegalBalls(),
                i.getFormattedOvers(),
                i.getRunRate(),
                i.getExtras(),
                i.getWides(),
                i.getNoBalls(),
                i.getByes(),
                i.getLegByes(),
                i.getFours(),
                i.getSixes(),
                i.getCurrentStriker(),
                i.getCurrentNonStriker(),
                i.getCurrentBowler(),
                i.getStatus()
        );
    }

    public MatchSummaryDto toMatchSummary(
            MatchEntity m,
            List<InningsEntity> inningsList,
            long ballsInCurrentOver) {

        InningsEntity active = inningsList.stream()
                .filter(i -> i.getInningsNumber() == m.getCurrentInnings())
                .findFirst()
                .orElse(inningsList.isEmpty() ? null : inningsList.get(inningsList.size() - 1));

        int runs = active != null ? active.getRuns() : 0;
        int wickets = active != null ? active.getWickets() : 0;
        int legalBalls = active != null ? active.getLegalBalls() : 0;
        String overs = active != null ? active.getFormattedOvers() : "0.0";
        double rr = active != null ? active.getRunRate() : 0.0;
        int currentOver = active != null ? active.getCurrentOverNumber() : 1;
        // An over is predictable only before its first delivery is bowled.
        int nextPredictableOver = ballsInCurrentOver == 0 ? currentOver : currentOver + 1;
        if (nextPredictableOver > m.getTotalOvers()) {
            nextPredictableOver = m.getTotalOvers();
        }

        Double reqRr = null;
        Integer runsReq = null;
        Integer ballsRem = null;
        if (m.getCurrentInnings() == 2 && m.getTargetScore() != null) {
            runsReq = Math.max(0, m.getTargetScore() - runs);
            ballsRem = Math.max(0, m.getTotalOvers() * 6 - legalBalls);
            if (ballsRem > 0) {
                reqRr = Math.round(((double) runsReq * 6.0 / ballsRem) * 100.0) / 100.0;
            }
        }

        List<InningsDto> innDtos = inningsList.stream().map(this::toInningsDto).toList();

        return new MatchSummaryDto(
                m.getId(),
                m.getTitle(),
                m.getTeamA(),
                m.getTeamAShort(),
                m.getTeamB(),
                m.getTeamBShort(),
                m.getVenue(),
                m.getFormat(),
                m.getTotalOvers(),
                m.getTossInfo(),
                m.getStatus(),
                m.getCycleNumber(),
                m.getCurrentInnings(),
                currentOver,
                nextPredictableOver,
                m.getBattingTeam(),
                m.getBowlingTeam(),
                m.getTargetScore(),
                m.getWinner(),
                m.getWinMargin(),
                m.getLastSeq(),
                runs,
                wickets,
                overs,
                rr,
                reqRr,
                runsReq,
                ballsRem,
                active != null ? active.getCurrentStriker() : null,
                active != null ? active.getCurrentNonStriker() : null,
                active != null ? active.getCurrentBowler() : null,
                innDtos,
                m.getUpdatedAt()
        );
    }

    private String shortExtra(String extraType) {
        return switch (extraType) {
            case "WIDE" -> "WD";
            case "NO_BALL" -> "NB";
            case "BYE" -> "B";
            case "LEG_BYE" -> "LB";
            default -> "";
        };
    }
}
