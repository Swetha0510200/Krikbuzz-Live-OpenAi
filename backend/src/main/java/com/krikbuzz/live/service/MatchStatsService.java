package com.krikbuzz.live.service;

import com.krikbuzz.live.cricket.CricketScoringEngine;
import com.krikbuzz.live.dto.MatchDtos.BatterStatDto;
import com.krikbuzz.live.dto.MatchDtos.BowlerStatDto;
import com.krikbuzz.live.dto.MatchDtos.MatchAnalyticsDto;
import com.krikbuzz.live.dto.MatchDtos.OverSummaryDto;
import com.krikbuzz.live.entity.BallEntity;
import com.krikbuzz.live.entity.InningsEntity;
import com.krikbuzz.live.entity.MatchEntity;
import com.krikbuzz.live.exception.ApiException;
import com.krikbuzz.live.repository.BallRepository;
import com.krikbuzz.live.repository.InningsRepository;
import com.krikbuzz.live.repository.MatchRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Computes deterministic cricket statistics directly from persisted balls & innings.
 * Never fabricates numbers; used by both the Analytics API and Ask the Match AI grounding.
 */
@Service
public class MatchStatsService {

    private final MatchRepository matchRepository;
    private final InningsRepository inningsRepository;
    private final BallRepository ballRepository;

    public MatchStatsService(
            MatchRepository matchRepository,
            InningsRepository inningsRepository,
            BallRepository ballRepository) {
        this.matchRepository = matchRepository;
        this.inningsRepository = inningsRepository;
        this.ballRepository = ballRepository;
    }

    private static final class BatterAcc {
        final String name;
        final String team;
        int runs = 0;
        int balls = 0;
        int fours = 0;
        int sixes = 0;
        boolean out = false;
        String dismissal = "not out";

        BatterAcc(String name, String team) {
            this.name = name;
            this.team = team;
        }
    }

    private static final class BowlerAcc {
        final String name;
        final String team;
        int legalBalls = 0;
        int runsConceded = 0;
        int wickets = 0;
        int wides = 0;
        int noBalls = 0;

        BowlerAcc(String name, String team) {
            this.name = name;
            this.team = team;
        }
    }

    @Transactional(readOnly = true)
    public MatchAnalyticsDto getAnalytics(String matchId) {
        MatchEntity match = matchRepository.findById(matchId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MATCH_NOT_FOUND", "Match not found"));

        List<InningsEntity> inningsList = inningsRepository
                .findByMatchIdAndCycleNumberOrderByInningsNumberAsc(matchId, match.getCycleNumber());
        Map<Integer, InningsEntity> inningsByNum = new LinkedHashMap<>();
        for (InningsEntity i : inningsList) {
            inningsByNum.put(i.getInningsNumber(), i);
        }

        List<BallEntity> balls = ballRepository
                .findByMatchIdAndCycleNumberOrderBySeqAsc(matchId, match.getCycleNumber());

        Map<String, BatterAcc> batterMap = new LinkedHashMap<>();
        Map<String, BowlerAcc> bowlerMap = new LinkedHashMap<>();
        Map<String, List<BallEntity>> overMap = new LinkedHashMap<>();

        for (BallEntity b : balls) {
            InningsEntity inn = inningsByNum.get(b.getInningsNumber());
            String batTeam = inn != null ? inn.getBattingTeam() : match.getBattingTeam();
            String bowlTeam = inn != null ? inn.getBowlingTeam() : match.getBowlingTeam();

            BatterAcc bat = batterMap.computeIfAbsent(
                    b.getInningsNumber() + "|" + b.getBatter(),
                    k -> new BatterAcc(b.getBatter(), batTeam));
            if (!"WIDE".equals(b.getExtraType())) {
                bat.balls++;
            }
            bat.runs += b.getRunsBatter();
            if ("FOUR".equals(b.getBoundaryType())) {
                bat.fours++;
            } else if ("SIX".equals(b.getBoundaryType())) {
                bat.sixes++;
            }
            if (b.isWicket()) {
                bat.out = true;
                if ("RUN_OUT".equals(b.getWicketType())) {
                    bat.dismissal = "run out";
                } else if (b.getWicketType() != null) {
                    bat.dismissal = b.getWicketType().toLowerCase().replace('_', ' ') + " b " + b.getBowler();
                } else {
                    bat.dismissal = "out";
                }
            }

            BowlerAcc bowl = bowlerMap.computeIfAbsent(
                    b.getInningsNumber() + "|" + b.getBowler(),
                    k -> new BowlerAcc(b.getBowler(), bowlTeam));
            if (b.isLegalDelivery()) {
                bowl.legalBalls++;
            }
            // Byes and leg-byes are not charged against the bowler.
            if (!"BYE".equals(b.getExtraType()) && !"LEG_BYE".equals(b.getExtraType())) {
                bowl.runsConceded += b.getRunsTotal();
            }
            if ("WIDE".equals(b.getExtraType())) {
                bowl.wides += b.getRunsExtras();
            } else if ("NO_BALL".equals(b.getExtraType())) {
                bowl.noBalls += b.getRunsExtras();
            }
            if (b.isWicket() && !"RUN_OUT".equals(b.getWicketType())) {
                bowl.wickets++;
            }

            String overKey = b.getInningsNumber() + "-" + b.getOverNumber();
            overMap.computeIfAbsent(overKey, k -> new ArrayList<>()).add(b);
        }

        List<BatterStatDto> batters = batterMap.values().stream()
                .map(a -> new BatterStatDto(
                        a.name,
                        a.team,
                        a.runs,
                        a.balls,
                        a.fours,
                        a.sixes,
                        a.balls == 0 ? 0.0 : round2((double) a.runs * 100.0 / a.balls),
                        a.out,
                        a.dismissal))
                .sorted(Comparator.comparingInt(BatterStatDto::runs).reversed()
                        .thenComparingInt(BatterStatDto::balls))
                .toList();

        List<BowlerStatDto> bowlers = bowlerMap.values().stream()
                .map(a -> new BowlerStatDto(
                        a.name,
                        a.team,
                        a.legalBalls,
                        (a.legalBalls / 6) + "." + (a.legalBalls % 6),
                        a.runsConceded,
                        a.wickets,
                        a.wides,
                        a.noBalls,
                        a.legalBalls == 0 ? 0.0 : round2((double) a.runsConceded * 6.0 / a.legalBalls)))
                .sorted(Comparator.comparingInt(BowlerStatDto::wickets).reversed()
                        .thenComparingDouble(BowlerStatDto::economy))
                .toList();

        List<OverSummaryDto> overs = new ArrayList<>();
        for (Map.Entry<String, List<BallEntity>> entry : overMap.entrySet()) {
            List<BallEntity> ob = entry.getValue();
            if (ob.isEmpty()) continue;
            BallEntity first = ob.get(0);
            int runs = ob.stream().mapToInt(BallEntity::getRunsTotal).sum();
            int wkts = (int) ob.stream().filter(BallEntity::isWicket).count();
            int extras = ob.stream().mapToInt(BallEntity::getRunsExtras).sum();
            int legal = (int) ob.stream().filter(BallEntity::isLegalDelivery).count();
            List<String> symbols = ob.stream().map(this::ballSymbol).toList();
            overs.add(new OverSummaryDto(
                    first.getInningsNumber(),
                    first.getOverNumber(),
                    runs,
                    wkts,
                    extras,
                    CricketScoringEngine.bucketForRuns(runs),
                    legal == 0 ? 0.0 : round2((double) runs * 6.0 / legal),
                    first.getBowler(),
                    symbols));
        }

        BatterStatDto topScorer = batters.isEmpty() ? null : batters.get(0);
        BowlerStatDto topBowler = bowlers.isEmpty() ? null : bowlers.get(0);

        // Determine momentum from last 3 overs of current innings.
        List<OverSummaryDto> recentOvers = overs.stream()
                .filter(o -> o.innings() == match.getCurrentInnings())
                .toList();
        int windowStart = Math.max(0, recentOvers.size() - 3);
        List<OverSummaryDto> lastThree = recentOvers.subList(windowStart, recentOvers.size());
        int recentRuns = lastThree.stream().mapToInt(OverSummaryDto::runs).sum();
        int recentWkts = lastThree.stream().mapToInt(OverSummaryDto::wickets).sum();

        String momentumTeam = match.getBattingTeam();
        String momentumSummary;
        if (balls.isEmpty()) {
            momentumTeam = "Even";
            momentumSummary = "Match is just getting underway — no deliveries recorded in the current cycle yet.";
        } else if (recentWkts >= 2) {
            momentumTeam = match.getBowlingTeam();
            momentumSummary = match.getBowlingTeam() + " hold momentum after taking " + recentWkts
                    + " wicket(s) while conceding " + recentRuns + " runs across the last " + lastThree.size() + " over(s).";
        } else if (!lastThree.isEmpty() && (double) recentRuns / lastThree.size() >= 9.0) {
            momentumTeam = match.getBattingTeam();
            momentumSummary = match.getBattingTeam() + " are surging with " + recentRuns
                    + " runs in the last " + lastThree.size() + " over(s) (" + recentWkts + " wicket(s)).";
        } else {
            momentumTeam = "Balanced";
            momentumSummary = "Tightly contested phase: " + recentRuns + " runs and " + recentWkts
                    + " wicket(s) in the last " + Math.max(1, lastThree.size()) + " over(s).";
        }

        String recap = buildRecap(match, inningsList, topScorer, topBowler, balls.size());

        return new MatchAnalyticsDto(
                match.getId(),
                match.getCycleNumber(),
                match.getCurrentInnings(),
                batters,
                bowlers,
                overs,
                topScorer,
                topBowler,
                momentumTeam,
                momentumSummary,
                recap
        );
    }

    private String buildRecap(
            MatchEntity match,
            List<InningsEntity> inningsList,
            BatterStatDto topScorer,
            BowlerStatDto topBowler,
            int ballCount) {
        if (ballCount == 0) {
            return match.getTitle() + " is live at " + match.getVenue() + ". Awaiting the opening delivery.";
        }
        StringBuilder sb = new StringBuilder();
        InningsEntity latest = inningsList.stream()
                .filter(i -> i.getInningsNumber() == match.getCurrentInnings())
                .findFirst()
                .orElse(null);
        if (latest != null) {
            sb.append(latest.getBattingTeam()).append(" are ")
              .append(latest.getRuns()).append("/").append(latest.getWickets())
              .append(" after ").append(latest.getFormattedOvers()).append(" overs")
              .append(" (RR ").append(latest.getRunRate()).append("). ");
        }
        if (match.getCurrentInnings() == 2 && match.getTargetScore() != null && latest != null) {
            int need = Math.max(0, match.getTargetScore() - latest.getRuns());
            int rem = Math.max(0, match.getTotalOvers() * 6 - latest.getLegalBalls());
            sb.append("Target is ").append(match.getTargetScore())
              .append("; need ").append(need).append(" off ").append(rem).append(" balls. ");
        }
        if (topScorer != null) {
            sb.append("Top scorer: ").append(topScorer.name()).append(" (")
              .append(topScorer.runs()).append(" off ").append(topScorer.balls()).append("). ");
        }
        if (topBowler != null && topBowler.wickets() > 0) {
            sb.append("Leading bowler: ").append(topBowler.name()).append(" (")
              .append(topBowler.wickets()).append("/").append(topBowler.runsConceded()).append(").");
        }
        if ("COMPLETED".equals(match.getStatus()) && match.getWinner() != null) {
            sb.append(" Result: ").append(match.getWinner()).append(" won by ").append(match.getWinMargin()).append(".");
        }
        return sb.toString().trim();
    }

    private String ballSymbol(BallEntity b) {
        if (b.isWicket()) return "W";
        return switch (b.getExtraType()) {
            case "WIDE" -> b.getRunsExtras() > 1 ? b.getRunsExtras() + "wd" : "wd";
            case "NO_BALL" -> b.getRunsBatter() > 0 ? (b.getRunsBatter() + "nb") : "nb";
            case "BYE" -> b.getRunsExtras() + "b";
            case "LEG_BYE" -> b.getRunsExtras() + "lb";
            default -> String.valueOf(b.getRunsBatter());
        };
    }

    private double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
