-- =====================================================================
-- KRIKBUZZ LIVE - V2 Migration: AI Innings Summaries (Bonus G2)
-- & Additional Query Optimization Indexes
-- =====================================================================

CREATE TABLE IF NOT EXISTS innings_summaries (
    id BIGINT NOT NULL AUTO_INCREMENT,
    match_id VARCHAR(64) NOT NULL,
    cycle_number INT NOT NULL DEFAULT 1,
    innings_number INT NOT NULL,
    batting_team VARCHAR(100) NOT NULL,
    bowling_team VARCHAR(100) NOT NULL,
    score_runs INT NOT NULL,
    score_wickets INT NOT NULL,
    overs VARCHAR(16) NOT NULL,
    run_rate DOUBLE NOT NULL,
    headline VARCHAR(240) NOT NULL,
    highlight_1 VARCHAR(320) NOT NULL,
    highlight_2 VARCHAR(320) NOT NULL,
    highlight_3 VARCHAR(320) NOT NULL,
    provider VARCHAR(40) NOT NULL DEFAULT 'deterministic-sql',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_innings_summary_unique (match_id, cycle_number, innings_number),
    INDEX idx_innings_summary_match (match_id, created_at),
    CONSTRAINT fk_innings_summary_match FOREIGN KEY (match_id) REFERENCES matches (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
