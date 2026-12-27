package com.krikbuzz.live.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "innings",
       uniqueConstraints = @UniqueConstraint(name = "uk_innings_match_cycle_num",
               columnNames = {"match_id", "cycle_number", "innings_number"}))
public class InningsEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "match_id", nullable = false, length = 64)
    private String matchId;

    @Column(name = "cycle_number", nullable = false)
    private int cycleNumber = 1;

    @Column(name = "innings_number", nullable = false)
    private int inningsNumber;

    @Column(name = "batting_team", nullable = false, length = 100)
    private String battingTeam;

    @Column(name = "bowling_team", nullable = false, length = 100)
    private String bowlingTeam;

    @Column(nullable = false)
    private int runs = 0;

    @Column(nullable = false)
    private int wickets = 0;

    @Column(name = "legal_balls", nullable = false)
    private int legalBalls = 0;

    @Column(nullable = false)
    private int extras = 0;

    @Column(nullable = false)
    private int wides = 0;

    @Column(name = "no_balls", nullable = false)
    private int noBalls = 0;

    @Column(nullable = false)
    private int byes = 0;

    @Column(name = "leg_byes", nullable = false)
    private int legByes = 0;

    @Column(nullable = false)
    private int fours = 0;

    @Column(nullable = false)
    private int sixes = 0;

    @Column(name = "current_striker", length = 100)
    private String currentStriker;

    @Column(name = "current_non_striker", length = 100)
    private String currentNonStriker;

    @Column(name = "current_bowler", length = 100)
    private String currentBowler;

    @Column(name = "next_batter_index", nullable = false)
    private int nextBatterIndex = 2;

    @Column(nullable = false, length = 20)
    private String status = "ACTIVE";

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public String getFormattedOvers() {
        return (legalBalls / 6) + "." + (legalBalls % 6);
    }

    public int getCurrentOverNumber() {
        return (legalBalls / 6) + 1;
    }

    public double getRunRate() {
        if (legalBalls == 0) {
            return 0.0;
        }
        return Math.round(((double) runs * 6.0 / legalBalls) * 100.0) / 100.0;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getMatchId() { return matchId; }
    public void setMatchId(String matchId) { this.matchId = matchId; }

    public int getCycleNumber() { return cycleNumber; }
    public void setCycleNumber(int cycleNumber) { this.cycleNumber = cycleNumber; }

    public int getInningsNumber() { return inningsNumber; }
    public void setInningsNumber(int inningsNumber) { this.inningsNumber = inningsNumber; }

    public String getBattingTeam() { return battingTeam; }
    public void setBattingTeam(String battingTeam) { this.battingTeam = battingTeam; }

    public String getBowlingTeam() { return bowlingTeam; }
    public void setBowlingTeam(String bowlingTeam) { this.bowlingTeam = bowlingTeam; }

    public int getRuns() { return runs; }
    public void setRuns(int runs) { this.runs = runs; }

    public int getWickets() { return wickets; }
    public void setWickets(int wickets) { this.wickets = wickets; }

    public int getLegalBalls() { return legalBalls; }
    public void setLegalBalls(int legalBalls) { this.legalBalls = legalBalls; }

    public int getExtras() { return extras; }
    public void setExtras(int extras) { this.extras = extras; }

    public int getWides() { return wides; }
    public void setWides(int wides) { this.wides = wides; }

    public int getNoBalls() { return noBalls; }
    public void setNoBalls(int noBalls) { this.noBalls = noBalls; }

    public int getByes() { return byes; }
    public void setByes(int byes) { this.byes = byes; }

    public int getLegByes() { return legByes; }
    public void setLegByes(int legByes) { this.legByes = legByes; }

    public int getFours() { return fours; }
    public void setFours(int fours) { this.fours = fours; }

    public int getSixes() { return sixes; }
    public void setSixes(int sixes) { this.sixes = sixes; }

    public String getCurrentStriker() { return currentStriker; }
    public void setCurrentStriker(String currentStriker) { this.currentStriker = currentStriker; }

    public String getCurrentNonStriker() { return currentNonStriker; }
    public void setCurrentNonStriker(String currentNonStriker) { this.currentNonStriker = currentNonStriker; }

    public String getCurrentBowler() { return currentBowler; }
    public void setCurrentBowler(String currentBowler) { this.currentBowler = currentBowler; }

    public int getNextBatterIndex() { return nextBatterIndex; }
    public void setNextBatterIndex(int nextBatterIndex) { this.nextBatterIndex = nextBatterIndex; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
