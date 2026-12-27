-- =====================================================================
-- KRIKBUZZ LIVE - Seed Notes
-- Note: On backend startup, DataInitializer automatically and idempotently
-- initializes the live `demo` match (Mumbai Mavericks vs Bengaluru Blazers),
-- its first innings, and optional admin/fan accounts from environment variables.
-- No hard-coded passwords are stored in this file.
-- =====================================================================

-- Inspect initialized data after starting the backend:
SELECT id, title, status, cycle_number, current_innings, last_seq FROM matches;
SELECT id, name, email, role, created_at FROM users;
