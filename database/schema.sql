-- =====================================================================
-- KRIKBUZZ LIVE - Standalone MySQL 8.4 Schema Reference
-- Matches backend/src/main/resources/db/migration/V1__init_schema.sql
-- Usage: mysql -u root -p krikbuzz_live < database/schema.sql
-- =====================================================================

CREATE DATABASE IF NOT EXISTS krikbuzz_live
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE krikbuzz_live;

CREATE TABLE IF NOT EXISTS users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    email VARCHAR(190) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL DEFAULT 'fan',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_email (email),
    INDEX idx_users_role (role)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS matches (
    id VARCHAR(64) NOT NULL,
    title VARCHAR(160) NOT NULL,
    team_a VARCHAR(100) NOT NULL,
    team_a_short VARCHAR(12) NOT NULL,
    team_b VARCHAR(100) NOT NULL,
    team_b_short VARCHAR(12) NOT NULL,
    venue VARCHAR(160) NOT NULL,
    format VARCHAR(20) NOT NULL DEFAULT 'T20',
    total_overs INT NOT NULL DEFAULT 20,
    toss_info VARCHAR(200) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'LIVE',
    cycle_number INT NOT NULL DEFAULT 1,
    current_innings INT NOT NULL DEFAULT 1,
    batting_team VARCHAR(100) NOT NULL,
    bowling_team VARCHAR(100) NOT NULL,
    target_score INT NULL,
    winner VARCHAR(100) NULL,
    win_margin VARCHAR(120) NULL,
    last_seq BIGINT NOT NULL DEFAULT 0,
    cooldown_ticks INT NOT NULL DEFAULT 0,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    INDEX idx_matches_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS innings (
    id BIGINT NOT NULL AUTO_INCREMENT,
    match_id VARCHAR(64) NOT NULL,
    cycle_number INT NOT NULL DEFAULT 1,
    innings_number INT NOT NULL,
    batting_team VARCHAR(100) NOT NULL,
    bowling_team VARCHAR(100) NOT NULL,
    runs INT NOT NULL DEFAULT 0,
    wickets INT NOT NULL DEFAULT 0,
    legal_balls INT NOT NULL DEFAULT 0,
    extras INT NOT NULL DEFAULT 0,
    wides INT NOT NULL DEFAULT 0,
    no_balls INT NOT NULL DEFAULT 0,
    byes INT NOT NULL DEFAULT 0,
    leg_byes INT NOT NULL DEFAULT 0,
    fours INT NOT NULL DEFAULT 0,
    sixes INT NOT NULL DEFAULT 0,
    current_striker VARCHAR(100) NULL,
    current_non_striker VARCHAR(100) NULL,
    current_bowler VARCHAR(100) NULL,
    next_batter_index INT NOT NULL DEFAULT 2,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_innings_match_cycle_num (match_id, cycle_number, innings_number),
    CONSTRAINT fk_innings_match FOREIGN KEY (match_id) REFERENCES matches (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS balls (
    id BIGINT NOT NULL AUTO_INCREMENT,
    match_id VARCHAR(64) NOT NULL,
    cycle_number INT NOT NULL DEFAULT 1,
    seq BIGINT NOT NULL,
    innings_number INT NOT NULL,
    over_number INT NOT NULL,
    ball_in_over INT NOT NULL,
    batter VARCHAR(100) NOT NULL,
    non_striker VARCHAR(100) NOT NULL,
    bowler VARCHAR(100) NOT NULL,
    runs_batter INT NOT NULL DEFAULT 0,
    runs_extras INT NOT NULL DEFAULT 0,
    runs_total INT NOT NULL DEFAULT 0,
    extra_type VARCHAR(20) NOT NULL DEFAULT 'NONE',
    legal_delivery BOOLEAN NOT NULL DEFAULT TRUE,
    wicket BOOLEAN NOT NULL DEFAULT FALSE,
    wicket_type VARCHAR(40) NULL,
    dismissed_batter VARCHAR(100) NULL,
    boundary_type VARCHAR(10) NOT NULL DEFAULT 'NONE',
    commentary TEXT NOT NULL,
    ai_commentary_status VARCHAR(20) NOT NULL DEFAULT 'FALLBACK',
    score_runs INT NOT NULL,
    score_wickets INT NOT NULL,
    score_overs VARCHAR(16) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_balls_match_seq (match_id, seq),
    INDEX idx_balls_match_cycle_innings_over (match_id, cycle_number, innings_number, over_number),
    INDEX idx_balls_match_created (match_id, created_at),
    CONSTRAINT fk_balls_match FOREIGN KEY (match_id) REFERENCES matches (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS match_events (
    id BIGINT NOT NULL AUTO_INCREMENT,
    match_id VARCHAR(64) NOT NULL,
    seq BIGINT NOT NULL,
    event_type VARCHAR(32) NOT NULL,
    payload_json TEXT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_match_events_match_seq_type (match_id, seq, event_type),
    INDEX idx_match_events_match_seq (match_id, seq),
    CONSTRAINT fk_match_events_match FOREIGN KEY (match_id) REFERENCES matches (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS predictions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    match_id VARCHAR(64) NOT NULL,
    cycle_number INT NOT NULL DEFAULT 1,
    user_id BIGINT NOT NULL,
    innings_number INT NOT NULL,
    over_number INT NOT NULL,
    bucket VARCHAR(16) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    locked_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_predictions_user_over (match_id, cycle_number, user_id, innings_number, over_number),
    INDEX idx_predictions_lookup (match_id, cycle_number, innings_number, over_number, status),
    INDEX idx_predictions_user (user_id, created_at),
    CONSTRAINT fk_predictions_match FOREIGN KEY (match_id) REFERENCES matches (id) ON DELETE CASCADE,
    CONSTRAINT fk_predictions_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS prediction_results (
    id BIGINT NOT NULL AUTO_INCREMENT,
    prediction_id BIGINT NOT NULL,
    match_id VARCHAR(64) NOT NULL,
    cycle_number INT NOT NULL DEFAULT 1,
    user_id BIGINT NOT NULL,
    innings_number INT NOT NULL,
    over_number INT NOT NULL,
    predicted_bucket VARCHAR(16) NOT NULL,
    actual_runs INT NOT NULL,
    actual_bucket VARCHAR(16) NOT NULL,
    points_awarded INT NOT NULL,
    exact_hit BOOLEAN NOT NULL DEFAULT FALSE,
    evaluated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_prediction_results_pred (prediction_id),
    INDEX idx_prediction_results_match_user (match_id, user_id),
    CONSTRAINT fk_pred_results_prediction FOREIGN KEY (prediction_id) REFERENCES predictions (id) ON DELETE CASCADE,
    CONSTRAINT fk_pred_results_match FOREIGN KEY (match_id) REFERENCES matches (id) ON DELETE CASCADE,
    CONSTRAINT fk_pred_results_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS chat_messages (
    id BIGINT NOT NULL AUTO_INCREMENT,
    match_id VARCHAR(64) NOT NULL,
    user_id BIGINT NOT NULL,
    user_name VARCHAR(100) NOT NULL,
    user_role VARCHAR(20) NOT NULL,
    text VARCHAR(500) NOT NULL,
    moderation_status VARCHAR(20) NOT NULL DEFAULT 'APPROVED',
    moderation_provider VARCHAR(40) NOT NULL DEFAULT 'rule-based',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    INDEX idx_chat_match_created (match_id, created_at),
    CONSTRAINT fk_chat_match FOREIGN KEY (match_id) REFERENCES matches (id) ON DELETE CASCADE,
    CONSTRAINT fk_chat_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
-- Append V2 table to standalone schema.sql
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
