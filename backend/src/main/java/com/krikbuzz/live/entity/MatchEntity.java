package com.krikbuzz.live.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "matches")
public class MatchEntity {

    @Id
    @Column(length = 64)
    private String id;

    @Column(nullable = false, length = 160)
    private String title;

    @Column(name = "team_a", nullable = false, length = 100)
    private String teamA;

    @Column(name = "team_a_short", nullable = false, length = 12)
    private String teamAShort;

    @Column(name = "team_b", nullable = false, length = 100)
    private String teamB;

    @Column(name = "team_b_short", nullable = false, length = 12)
    private String teamBShort;

    @Column(nullable = false, length = 160)
    private String venue;

    @Column(nullable = false, length = 20)
    private String format = "T20";

    @Column(name = "total_overs", nullable = false)
    private int totalOvers = 20;

    @Column(name = "toss_info", nullable = false, length = 200)
    private String tossInfo;

    @Column(nullable = false, length = 30)
    private String status = "LIVE";

    @Column(name = "cycle_number", nullable = false)
    private int cycleNumber = 1;

    @Column(name = "current_innings", nullable = false)
    private int currentInnings = 1;

    @Column(name = "batting_team", nullable = false, length = 100)
    private String battingTeam;

    @Column(name = "bowling_team", nullable = false, length = 100)
    private String bowlingTeam;

    @Column(name = "target_score")
    private Integer targetScore;

    @Column(length = 100)
    private String winner;

    @Column(name = "win_margin", length = 120)
    private String winMargin;

    @Column(name = "last_seq", nullable = false)
    private long lastSeq = 0L;

    @Column(name = "cooldown_ticks", nullable = false)
    private int cooldownTicks = 0;

    @Version
    @Column(nullable = false)
    private long version = 0L;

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

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getTeamA() { return teamA; }
    public void setTeamA(String teamA) { this.teamA = teamA; }

    public String getTeamAShort() { return teamAShort; }
    public void setTeamAShort(String teamAShort) { this.teamAShort = teamAShort; }

    public String getTeamB() { return teamB; }
    public void setTeamB(String teamB) { this.teamB = teamB; }

    public String getTeamBShort() { return teamBShort; }
    public void setTeamBShort(String teamBShort) { this.teamBShort = teamBShort; }

    public String getVenue() { return venue; }
    public void setVenue(String venue) { this.venue = venue; }

    public String getFormat() { return format; }
    public void setFormat(String format) { this.format = format; }

    public int getTotalOvers() { return totalOvers; }
    public void setTotalOvers(int totalOvers) { this.totalOvers = totalOvers; }

    public String getTossInfo() { return tossInfo; }
    public void setTossInfo(String tossInfo) { this.tossInfo = tossInfo; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public int getCycleNumber() { return cycleNumber; }
    public void setCycleNumber(int cycleNumber) { this.cycleNumber = cycleNumber; }

    public int getCurrentInnings() { return currentInnings; }
    public void setCurrentInnings(int currentInnings) { this.currentInnings = currentInnings; }

    public String getBattingTeam() { return battingTeam; }
    public void setBattingTeam(String battingTeam) { this.battingTeam = battingTeam; }

    public String getBowlingTeam() { return bowlingTeam; }
    public void setBowlingTeam(String bowlingTeam) { this.bowlingTeam = bowlingTeam; }

    public Integer getTargetScore() { return targetScore; }
    public void setTargetScore(Integer targetScore) { this.targetScore = targetScore; }

    public String getWinner() { return winner; }
    public void setWinner(String winner) { this.winner = winner; }

    public String getWinMargin() { return winMargin; }
    public void setWinMargin(String winMargin) { this.winMargin = winMargin; }

    public long getLastSeq() { return lastSeq; }
    public void setLastSeq(long lastSeq) { this.lastSeq = lastSeq; }

    public int getCooldownTicks() { return cooldownTicks; }
    public void setCooldownTicks(int cooldownTicks) { this.cooldownTicks = cooldownTicks; }

    public long getVersion() { return version; }
    public void setVersion(long version) { this.version = version; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
