package com.krikbuzz.live;

import com.krikbuzz.live.cricket.CricketScoringEngine;
import com.krikbuzz.live.cricket.CricketScoringEngine.DeliveryOutcome;
import com.krikbuzz.live.cricket.CricketScoringEngine.ScoringResult;
import com.krikbuzz.live.cricket.RosterProvider;
import com.krikbuzz.live.entity.InningsEntity;
import com.krikbuzz.live.entity.MatchEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CricketScoringEngineTest {

    private CricketScoringEngine engine;
    private MatchEntity match;
    private InningsEntity innings;

    @BeforeEach
    void setUp() {
        engine = new CricketScoringEngine();
        match = new MatchEntity();
        match.setId("demo");
        match.setTeamA(RosterProvider.TEAM_A);
        match.setTeamB(RosterProvider.TEAM_B);
        match.setTotalOvers(2);
        match.setCycleNumber(1);
        match.setCurrentInnings(1);
        match.setBattingTeam(RosterProvider.TEAM_A);
        match.setBowlingTeam(RosterProvider.TEAM_B);
        match.setStatus("LIVE");

        innings = new InningsEntity();
        innings.setMatchId("demo");
        innings.setCycleNumber(1);
        innings.setInningsNumber(1);
        innings.setBattingTeam(RosterProvider.TEAM_A);
        innings.setBowlingTeam(RosterProvider.TEAM_B);
        innings.setCurrentStriker("Aarav Mehta");
        innings.setCurrentNonStriker("Rohan Kulkarni");
        innings.setCurrentBowler("Omkar Sawant");
        innings.setNextBatterIndex(2);
    }

    @Test
    void wideAndNoBallDoNotIncrementLegalBalls() {
        ScoringResult wide = engine.applyDelivery(
                match, innings, new DeliveryOutcome(0, 1, "WIDE", false, false, null), 1, 0);
        assertTrue(wide.overStarted());
        assertFalse(wide.overCompleted());
        assertEquals(1, innings.getRuns());
        assertEquals(1, innings.getWides());
        assertEquals(0, innings.getLegalBalls());
        assertEquals("0.0", innings.getFormattedOvers());

        ScoringResult nb = engine.applyDelivery(
                match, innings, new DeliveryOutcome(4, 1, "NO_BALL", false, false, null), 2, 1);
        assertFalse(nb.overStarted());
        assertEquals(6, innings.getRuns());
        assertEquals(1, innings.getNoBalls());
        assertEquals(1, innings.getFours());
        assertEquals(0, innings.getLegalBalls());
    }

    @Test
    void strikeRotatesOnOddRunsAndEndOfOver() {
        engine.applyDelivery(match, innings, new DeliveryOutcome(1, 0, "NONE", true, false, null), 1, 0);
        assertEquals("Rohan Kulkarni", innings.getCurrentStriker());

        for (int i = 2; i <= 5; i++) {
            engine.applyDelivery(match, innings, new DeliveryOutcome(0, 0, "NONE", true, false, null), i, i - 1);
        }
        ScoringResult sixth = engine.applyDelivery(
                match, innings, new DeliveryOutcome(2, 0, "NONE", true, false, null), 6, 5);
        assertTrue(sixth.overCompleted());
        assertEquals("1.0", innings.getFormattedOvers());
        // End-of-over swap returns Aarav Mehta to strike.
        assertEquals("Aarav Mehta", innings.getCurrentStriker());
        assertNotEquals("Omkar Sawant", innings.getCurrentBowler());
    }

    @Test
    void wicketBringsInNextBatterAndAdvancesInningsOnAllOut() {
        ScoringResult w = engine.applyDelivery(
                match, innings, new DeliveryOutcome(0, 0, "NONE", true, true, "BOWLED"), 1, 0);
        assertEquals(1, innings.getWickets());
        assertEquals("Aarav Mehta", w.ball().getDismissedBatter());
        assertEquals("Kabir Sharma", innings.getCurrentStriker());

        for (int i = 2; i <= 10; i++) {
            w = engine.applyDelivery(match, innings, new DeliveryOutcome(0, 0, "NONE", true, true, "CAUGHT"), i, i - 1);
        }
        assertTrue(w.inningsEnded());
        assertEquals(2, match.getCurrentInnings());
        assertEquals(1, match.getTargetScore());
        assertEquals(RosterProvider.TEAM_B, match.getBattingTeam());
    }

    @Test
    void targetChaseCompletesMatchWithCorrectMargin() {
        match.setCurrentInnings(2);
        match.setTargetScore(10);
        innings.setInningsNumber(2);
        innings.setBattingTeam(RosterProvider.TEAM_B);
        innings.setBowlingTeam(RosterProvider.TEAM_A);

        engine.applyDelivery(match, innings, new DeliveryOutcome(6, 0, "NONE", true, false, null), 1, 0);
        ScoringResult winning = engine.applyDelivery(
                match, innings, new DeliveryOutcome(4, 0, "NONE", true, false, null), 2, 1);

        assertTrue(winning.matchEnded());
        assertEquals("COMPLETED", match.getStatus());
        assertEquals(RosterProvider.TEAM_B, match.getWinner());
        assertEquals("10 wickets", match.getWinMargin());
    }

    @Test
    void predictionBucketAndPointScoringRules() {
        assertEquals("0-5", CricketScoringEngine.bucketForRuns(0));
        assertEquals("0-5", CricketScoringEngine.bucketForRuns(5));
        assertEquals("6-10", CricketScoringEngine.bucketForRuns(6));
        assertEquals("6-10", CricketScoringEngine.bucketForRuns(10));
        assertEquals("11+", CricketScoringEngine.bucketForRuns(11));
        assertEquals("11+", CricketScoringEngine.bucketForRuns(24));

        assertEquals(10, CricketScoringEngine.calculatePredictionPoints("0-5", "0-5"));
        assertEquals(10, CricketScoringEngine.calculatePredictionPoints("6-10", "6-10"));
        assertEquals(10, CricketScoringEngine.calculatePredictionPoints("11+", "11+"));
        assertEquals(3, CricketScoringEngine.calculatePredictionPoints("0-5", "6-10"));
        assertEquals(3, CricketScoringEngine.calculatePredictionPoints("6-10", "11+"));
        assertEquals(3, CricketScoringEngine.calculatePredictionPoints("11+", "6-10"));
        assertEquals(0, CricketScoringEngine.calculatePredictionPoints("0-5", "11+"));
        assertEquals(0, CricketScoringEngine.calculatePredictionPoints("11+", "0-5"));
    }
}
