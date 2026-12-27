package com.krikbuzz.live.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "balls",
       uniqueConstraints = @UniqueConstraint(name = "uk_balls_match_seq", columnNames = {"match_id", "seq"}))
public class BallEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "match_id", nullable = false, length = 64)
    private String matchId;

    @Column(name = "cycle_number", nullable = false)
    private int cycleNumber = 1;

    @Column(nullable = false)
    private long seq;

    @Column(name = "innings_number", nullable = false)
    private int inningsNumber;

    @Column(name = "over_number", nullable = false)
    private int overNumber;

    @Column(name = "ball_in_over", nullable = false)
    private int ballInOver;

    @Column(nullable = false, length = 100)
    private String batter;

    @Column(name = "non_striker", nullable = false, length = 100)
    private String nonStriker;

    @Column(nullable = false, length = 100)
    private String bowler;

    @Column(name = "runs_batter", nullable = false)
    private int runsBatter;

    @Column(name = "runs_extras", nullable = false)
    private int runsExtras;

    @Column(name = "runs_total", nullable = false)
    private int runsTotal;

    @Column(name = "extra_type", nullable = false, length = 20)
    private String extraType = "NONE";

    @Column(name = "legal_delivery", nullable = false)
    private boolean legalDelivery = true;

    @Column(nullable = false)
    private boolean wicket = false;

    @Column(name = "wicket_type", length = 40)
    private String wicketType;

    @Column(name = "dismissed_batter", length = 100)
    private String dismissedBatter;

    @Column(name = "boundary_type", nullable = false, length = 10)
    private String boundaryType = "NONE";

    @Column(nullable = false, columnDefinition = "TEXT")
    private String commentary;

    @Column(name = "ai_commentary_status", nullable = false, length = 20)
    private String aiCommentaryStatus = "FALLBACK";

    @Column(name = "score_runs", nullable = false)
    private int scoreRuns;

    @Column(name = "score_wickets", nullable = false)
    private int scoreWickets;

    @Column(name = "score_overs", nullable = false, length = 16)
    private String scoreOvers;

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

    public long getSeq() { return seq; }
    public void setSeq(long seq) { this.seq = seq; }

    public int getInningsNumber() { return inningsNumber; }
    public void setInningsNumber(int inningsNumber) { this.inningsNumber = inningsNumber; }

    public int getOverNumber() { return overNumber; }
    public void setOverNumber(int overNumber) { this.overNumber = overNumber; }

    public int getBallInOver() { return ballInOver; }
    public void setBallInOver(int ballInOver) { this.ballInOver = ballInOver; }

    public String getBatter() { return batter; }
    public void setBatter(String batter) { this.batter = batter; }

    public String getNonStriker() { return nonStriker; }
    public void setNonStriker(String nonStriker) { this.nonStriker = nonStriker; }

    public String getBowler() { return bowler; }
    public void setBowler(String bowler) { this.bowler = bowler; }

    public int getRunsBatter() { return runsBatter; }
    public void setRunsBatter(int runsBatter) { this.runsBatter = runsBatter; }

    public int getRunsExtras() { return runsExtras; }
    public void setRunsExtras(int runsExtras) { this.runsExtras = runsExtras; }

    public int getRunsTotal() { return runsTotal; }
    public void setRunsTotal(int runsTotal) { this.runsTotal = runsTotal; }

    public String getExtraType() { return extraType; }
    public void setExtraType(String extraType) { this.extraType = extraType; }

    public boolean isLegalDelivery() { return legalDelivery; }
    public void setLegalDelivery(boolean legalDelivery) { this.legalDelivery = legalDelivery; }

    public boolean isWicket() { return wicket; }
    public void setWicket(boolean wicket) { this.wicket = wicket; }

    public String getWicketType() { return wicketType; }
    public void setWicketType(String wicketType) { this.wicketType = wicketType; }

    public String getDismissedBatter() { return dismissedBatter; }
    public void setDismissedBatter(String dismissedBatter) { this.dismissedBatter = dismissedBatter; }

    public String getBoundaryType() { return boundaryType; }
    public void setBoundaryType(String boundaryType) { this.boundaryType = boundaryType; }

    public String getCommentary() { return commentary; }
    public void setCommentary(String commentary) { this.commentary = commentary; }

    public String getAiCommentaryStatus() { return aiCommentaryStatus; }
    public void setAiCommentaryStatus(String aiCommentaryStatus) { this.aiCommentaryStatus = aiCommentaryStatus; }

    public int getScoreRuns() { return scoreRuns; }
    public void setScoreRuns(int scoreRuns) { this.scoreRuns = scoreRuns; }

    public int getScoreWickets() { return scoreWickets; }
    public void setScoreWickets(int scoreWickets) { this.scoreWickets = scoreWickets; }

    public String getScoreOvers() { return scoreOvers; }
    public void setScoreOvers(String scoreOvers) { this.scoreOvers = scoreOvers; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
