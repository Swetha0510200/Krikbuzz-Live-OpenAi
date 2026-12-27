package com.krikbuzz.live.cricket;

import com.krikbuzz.live.entity.BallEntity;
import com.krikbuzz.live.entity.InningsEntity;
import com.krikbuzz.live.entity.MatchEntity;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Random;

/**
 * Pure deterministic cricket scoring engine.
 * Separates cricket rules (legal balls, extras, strike rotation, overs, innings, results)
 * from persistence, controllers, and WebSocket transport.
 */
@Component
public class CricketScoringEngine {

    private static final String[] WICKET_TYPES = {"CAUGHT", "BOWLED", "LBW", "CAUGHT", "RUN_OUT", "STUMPED"};

    public record DeliveryOutcome(
            int runsBatter,
            int runsExtras,
            String extraType,
            boolean legalDelivery,
            boolean wicket,
            String wicketType
    ) {
        public int totalRuns() {
            return runsBatter + runsExtras;
        }
    }

    public record ScoringResult(
            BallEntity ball,
            boolean overStarted,
            boolean overCompleted,
            int affectedOverNumber,
            int affectedInningsNumber,
            boolean inningsEnded,
            boolean matchEnded,
            int completedOverRuns
    ) {}

    public DeliveryOutcome generateRandomOutcome(Random random, int inningsNumber, int overNumber) {
        int roll = random.nextInt(100);
        // Slightly livelier scoring in powerplay/death overs for engaging live demos
        boolean highIntensity = overNumber <= 6 || overNumber >= 16 || inningsNumber == 2;

        if (roll < 26) {
            return new DeliveryOutcome(0, 0, "NONE", true, false, null);
        } else if (roll < 56) {
            return new DeliveryOutcome(1, 0, "NONE", true, false, null);
        } else if (roll < 68) {
            return new DeliveryOutcome(2, 0, "NONE", true, false, null);
        } else if (roll < 70) {
            return new DeliveryOutcome(3, 0, "NONE", true, false, null);
        } else if (roll < (highIntensity ? 82 : 80)) {
            return new DeliveryOutcome(4, 0, "NONE", true, false, null);
        } else if (roll < (highIntensity ? 89 : 86)) {
            return new DeliveryOutcome(6, 0, "NONE", true, false, null);
        } else if (roll < 93) {
            // Wicket
            String wt = WICKET_TYPES[random.nextInt(WICKET_TYPES.length)];
            return new DeliveryOutcome(0, 0, "NONE", true, true, wt);
        } else if (roll < 96) {
            // Wide (not legal delivery)
            return new DeliveryOutcome(0, 1, "WIDE", false, false, null);
        } else if (roll < 98) {
            // No-ball (not legal delivery, optional batter run)
            int batRuns = random.nextInt(10) < 4 ? (random.nextBoolean() ? 1 : 4) : 0;
            return new DeliveryOutcome(batRuns, 1, "NO_BALL", false, false, null);
        } else if (roll == 98) {
            return new DeliveryOutcome(0, 1, "BYE", true, false, null);
        } else {
            return new DeliveryOutcome(0, 1, "LEG_BYE", true, false, null);
        }
    }

    public ScoringResult applyDelivery(
            MatchEntity match,
            InningsEntity innings,
            DeliveryOutcome outcome,
            long nextSeq,
            int existingBallsInCurrentOver) {

        int overNumber = (innings.getLegalBalls() / 6) + 1;
        boolean overStarted = (existingBallsInCurrentOver == 0);
        int ballInOver = (innings.getLegalBalls() % 6) + 1;

        String striker = innings.getCurrentStriker();
        String nonStriker = innings.getCurrentNonStriker();
        String bowler = innings.getCurrentBowler();

        int runsTotal = outcome.totalRuns();
        innings.setRuns(innings.getRuns() + runsTotal);
        innings.setExtras(innings.getExtras() + outcome.runsExtras());

        switch (outcome.extraType()) {
            case "WIDE" -> innings.setWides(innings.getWides() + outcome.runsExtras());
            case "NO_BALL" -> innings.setNoBalls(innings.getNoBalls() + outcome.runsExtras());
            case "BYE" -> innings.setByes(innings.getByes() + outcome.runsExtras());
            case "LEG_BYE" -> innings.setLegByes(innings.getLegByes() + outcome.runsExtras());
            default -> {}
        }

        String boundaryType = "NONE";
        if (outcome.runsBatter() == 4) {
            innings.setFours(innings.getFours() + 1);
            boundaryType = "FOUR";
        } else if (outcome.runsBatter() == 6) {
            innings.setSixes(innings.getSixes() + 1);
            boundaryType = "SIX";
        }

        if (outcome.legalDelivery()) {
            innings.setLegalBalls(innings.getLegalBalls() + 1);
        }

        String dismissedBatter = null;
        if (outcome.wicket()) {
            innings.setWickets(innings.getWickets() + 1);
            dismissedBatter = striker;
        }

        String formattedOvers = innings.getFormattedOvers();

        BallEntity ball = new BallEntity();
        ball.setMatchId(match.getId());
        ball.setCycleNumber(match.getCycleNumber());
        ball.setSeq(nextSeq);
        ball.setInningsNumber(innings.getInningsNumber());
        ball.setOverNumber(overNumber);
        ball.setBallInOver(ballInOver);
        ball.setBatter(striker);
        ball.setNonStriker(nonStriker);
        ball.setBowler(bowler);
        ball.setRunsBatter(outcome.runsBatter());
        ball.setRunsExtras(outcome.runsExtras());
        ball.setRunsTotal(runsTotal);
        ball.setExtraType(outcome.extraType());
        ball.setLegalDelivery(outcome.legalDelivery());
        ball.setWicket(outcome.wicket());
        ball.setWicketType(outcome.wicketType());
        ball.setDismissedBatter(dismissedBatter);
        ball.setBoundaryType(boundaryType);
        ball.setScoreRuns(innings.getRuns());
        ball.setScoreWickets(innings.getWickets());
        ball.setScoreOvers(formattedOvers);
        ball.setCommentary(buildFallbackCommentary(ball));
        ball.setAiCommentaryStatus("FALLBACK");

        // Update crease for next delivery
        List<String> batters = RosterProvider.getBatters(innings.getBattingTeam());
        if (outcome.wicket() && innings.getWickets() < 10) {
            int nextIdx = innings.getNextBatterIndex();
            String incoming = nextIdx < batters.size()
                    ? batters.get(nextIdx)
                    : "Tailender " + nextIdx;
            innings.setCurrentStriker(incoming);
            innings.setNextBatterIndex(nextIdx + 1);
        }

        // Rotate strike on odd running runs (batter runs or bye/leg-bye)
        int rotatingRuns = outcome.runsBatter()
                + (("BYE".equals(outcome.extraType()) || "LEG_BYE".equals(outcome.extraType()))
                        ? outcome.runsExtras() : 0);
        if (!outcome.wicket() && rotatingRuns % 2 == 1) {
            swapStrike(innings);
        }

        boolean overCompleted = outcome.legalDelivery() && (innings.getLegalBalls() % 6 == 0);
        if (overCompleted) {
            swapStrike(innings);
            int nextOver = (innings.getLegalBalls() / 6) + 1;
            innings.setCurrentBowler(RosterProvider.pickNextBowler(innings.getBowlingTeam(), nextOver));
        }

        // Check innings / match completion
        int maxLegalBalls = match.getTotalOvers() * 6;
        boolean allOut = innings.getWickets() >= 10;
        boolean oversExhausted = innings.getLegalBalls() >= maxLegalBalls;
        boolean targetChased = innings.getInningsNumber() == 2
                && match.getTargetScore() != null
                && innings.getRuns() >= match.getTargetScore();

        boolean inningsEnded = allOut || oversExhausted || targetChased;
        boolean matchEnded = false;

        match.setLastSeq(nextSeq);

        if (inningsEnded) {
            innings.setStatus("COMPLETED");
            if (innings.getInningsNumber() == 1) {
                match.setTargetScore(innings.getRuns() + 1);
                match.setCurrentInnings(2);
                match.setBattingTeam(innings.getBowlingTeam());
                match.setBowlingTeam(innings.getBattingTeam());
                match.setStatus("LIVE");
            } else {
                matchEnded = true;
                match.setStatus("COMPLETED");
                if (targetChased) {
                    int wicketsLeft = Math.max(0, 10 - innings.getWickets());
                    match.setWinner(innings.getBattingTeam());
                    match.setWinMargin(wicketsLeft + (wicketsLeft == 1 ? " wicket" : " wickets"));
                } else if (match.getTargetScore() != null) {
                    int firstInningsRuns = match.getTargetScore() - 1;
                    if (innings.getRuns() == firstInningsRuns) {
                        match.setWinner("Match Tied");
                        match.setWinMargin("Scores level at " + innings.getRuns());
                    } else {
                        int margin = firstInningsRuns - innings.getRuns();
                        match.setWinner(innings.getBowlingTeam());
                        match.setWinMargin(margin + (margin == 1 ? " run" : " runs"));
                    }
                }
            }
        }

        return new ScoringResult(
                ball,
                overStarted,
                overCompleted || inningsEnded,
                overNumber,
                innings.getInningsNumber(),
                inningsEnded,
                matchEnded,
                0
        );
    }

    private void swapStrike(InningsEntity innings) {
        String s = innings.getCurrentStriker();
        innings.setCurrentStriker(innings.getCurrentNonStriker());
        innings.setCurrentNonStriker(s);
    }

    public static String bucketForRuns(int overRuns) {
        if (overRuns <= 5) {
            return "0-5";
        } else if (overRuns <= 10) {
            return "6-10";
        }
        return "11+";
    }

    /**
     * Prediction scoring rule:
     * - Exact bucket match: 10 points
     * - Adjacent ("next closest") bucket along ordered scale [0-5, 6-10, 11+]: 3 points
     * - Otherwise: 0 points
     */
    public static int calculatePredictionPoints(String predictedBucket, String actualBucket) {
        int predIdx = bucketIndex(predictedBucket);
        int actualIdx = bucketIndex(actualBucket);
        if (predIdx < 0 || actualIdx < 0) {
            return 0;
        }
        int distance = Math.abs(predIdx - actualIdx);
        if (distance == 0) {
            return 10;
        } else if (distance == 1) {
            return 3;
        }
        return 0;
    }

    private static int bucketIndex(String bucket) {
        return switch (bucket) {
            case "0-5" -> 0;
            case "6-10" -> 1;
            case "11+" -> 2;
            default -> -1;
        };
    }

    public static String buildFallbackCommentary(BallEntity b) {
        String prefix = b.getOverNumber() - 1 + "." + b.getBallInOver() + " " + b.getBowler() + " to " + b.getBatter() + ": ";
        if (b.isWicket()) {
            return prefix + "OUT! " + b.getWicketType() + "! " + b.getDismissedBatter()
                    + " departs. Score moves to " + b.getScoreRuns() + "/" + b.getScoreWickets() + ".";
        }
        return switch (b.getExtraType()) {
            case "WIDE" -> prefix + "Wide ball down the leg side, " + b.getRunsExtras() + " extra run added.";
            case "NO_BALL" -> prefix + "No ball! Overstepped the crease"
                    + (b.getRunsBatter() > 0 ? " and hammered for " + b.getRunsBatter() + " off the bat." : ", free hit coming up.");
            case "BYE" -> prefix + "Beats the batter and keeper, they sneak " + b.getRunsExtras() + " bye.";
            case "LEG_BYE" -> prefix + "Off the pads, " + b.getRunsExtras() + " leg bye taken.";
            default -> switch (b.getRunsBatter()) {
                case 0 -> prefix + "Dot ball. Tight line and disciplined length from " + b.getBowler() + ".";
                case 1 -> prefix + "Guided into the gap for a calm single.";
                case 2 -> prefix + "Crisp placement through the outfield, pushed hard for two.";
                case 3 -> prefix + "Deep in the outfield, great running between the wickets for three!";
                case 4 -> prefix + "FOUR! " + b.getBatter() + " cracks it past the infield to the rope.";
                case 6 -> prefix + "SIX! Towering strike by " + b.getBatter() + ", sails cleanly over the boundary!";
                default -> prefix + b.getRunsBatter() + " run(s) added.";
            };
        };
    }
}
