package com.krikbuzz.live.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "innings_summaries",
       uniqueConstraints = @UniqueConstraint(name = "uk_innings_summary_unique",
               columnNames = {"match_id", "cycle_number", "innings_number"}))
public class InningsSummaryEntity {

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

    @Column(name = "score_runs", nullable = false)
    private int scoreRuns;

    @Column(name = "score_wickets", nullable = false)
    private int scoreWickets;

    @Column(nullable = false, length = 16)
    private String overs;

    @Column(name = "run_rate", nullable = false)
    private double runRate;

    @Column(nullable = false, length = 240)
    private String headline;

    @Column(name = "highlight_1", nullable = false, length = 320)
    private String highlight1;

    @Column(name = "highlight_2", nullable = false, length = 320)
    private String highlight2;

    @Column(name = "highlight_3", nullable = false, length = 320)
    private String highlight3;

    @Column(nullable = false, length = 40)
    private String provider = "deterministic-sql";

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = Instant.now();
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

    public int getScoreRuns() { return scoreRuns; }
    public void setScoreRuns(int scoreRuns) { this.scoreRuns = scoreRuns; }

    public int getScoreWickets() { return scoreWickets; }
    public void setScoreWickets(int scoreWickets) { this.scoreWickets = scoreWickets; }

    public String getOvers() { return overs; }
    public void setOvers(String overs) { this.overs = overs; }

    public double getRunRate() { return runRate; }
    public void setRunRate(double runRate) { this.runRate = runRate; }

    public String getHeadline() { return headline; }
    public void setHeadline(String headline) { this.headline = headline; }

    public String getHighlight1() { return highlight1; }
    public void setHighlight1(String highlight1) { this.highlight1 = highlight1; }

    public String getHighlight2() { return highlight2; }
    public void setHighlight2(String highlight2) { this.highlight2 = highlight2; }

    public String getHighlight3() { return highlight3; }
    public void setHighlight3(String highlight3) { this.highlight3 = highlight3; }

    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
