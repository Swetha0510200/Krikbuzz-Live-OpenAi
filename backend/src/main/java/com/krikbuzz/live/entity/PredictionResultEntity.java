package com.krikbuzz.live.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "prediction_results",
       uniqueConstraints = @UniqueConstraint(name = "uk_prediction_results_pred", columnNames = "prediction_id"))
public class PredictionResultEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "prediction_id", nullable = false)
    private Long predictionId;

    @Column(name = "match_id", nullable = false, length = 64)
    private String matchId;

    @Column(name = "cycle_number", nullable = false)
    private int cycleNumber = 1;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "innings_number", nullable = false)
    private int inningsNumber;

    @Column(name = "over_number", nullable = false)
    private int overNumber;

    @Column(name = "predicted_bucket", nullable = false, length = 16)
    private String predictedBucket;

    @Column(name = "actual_runs", nullable = false)
    private int actualRuns;

    @Column(name = "actual_bucket", nullable = false, length = 16)
    private String actualBucket;

    @Column(name = "points_awarded", nullable = false)
    private int pointsAwarded;

    @Column(name = "exact_hit", nullable = false)
    private boolean exactHit = false;

    @Column(name = "evaluated_at", nullable = false, updatable = false)
    private Instant evaluatedAt;

    @PrePersist
    protected void onCreate() {
        this.evaluatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getPredictionId() { return predictionId; }
    public void setPredictionId(Long predictionId) { this.predictionId = predictionId; }

    public String getMatchId() { return matchId; }
    public void setMatchId(String matchId) { this.matchId = matchId; }

    public int getCycleNumber() { return cycleNumber; }
    public void setCycleNumber(int cycleNumber) { this.cycleNumber = cycleNumber; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public int getInningsNumber() { return inningsNumber; }
    public void setInningsNumber(int inningsNumber) { this.inningsNumber = inningsNumber; }

    public int getOverNumber() { return overNumber; }
    public void setOverNumber(int overNumber) { this.overNumber = overNumber; }

    public String getPredictedBucket() { return predictedBucket; }
    public void setPredictedBucket(String predictedBucket) { this.predictedBucket = predictedBucket; }

    public int getActualRuns() { return actualRuns; }
    public void setActualRuns(int actualRuns) { this.actualRuns = actualRuns; }

    public String getActualBucket() { return actualBucket; }
    public void setActualBucket(String actualBucket) { this.actualBucket = actualBucket; }

    public int getPointsAwarded() { return pointsAwarded; }
    public void setPointsAwarded(int pointsAwarded) { this.pointsAwarded = pointsAwarded; }

    public boolean isExactHit() { return exactHit; }
    public void setExactHit(boolean exactHit) { this.exactHit = exactHit; }

    public Instant getEvaluatedAt() { return evaluatedAt; }
    public void setEvaluatedAt(Instant evaluatedAt) { this.evaluatedAt = evaluatedAt; }
}
