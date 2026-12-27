# KRIKBUZZ LIVE — Development Log

## Project Root
- Primary build root: `C:\Users\ELCOT\.gemini\antigravity\scratch\Krikbuzz-Live`
- Mirrored Desktop folder: `C:\Users\ELCOT\Desktop\Round2-OpenAI\Krikbuzz-Live`
- Pre-audit backup: `C:\Users\ELCOT\.gemini\antigravity\scratch\Krikbuzz-Live-backup-pre-audit`

## Completed Phases
1. **Audit & Backup:** Inspected both Desktop and scratch directories, confirmed zero unique source edits lost, created clean pre-audit backup.
2. **Database & Migrations (MySQL 8.4 + Flyway):**
   - `V1__init_schema.sql`: `users`, `matches`, `innings`, `balls`, `match_events`, `predictions`, `prediction_results`, `chat_messages`.
   - `V2__innings_summaries.sql`: `innings_summaries` table for Bonus G2 (3-highlight innings summaries).
   - Standalone `database/schema.sql` synced to V1 + V2.
3. **Security & Auth (M1):** BCrypt, JJWT 0.12.6, forced `fan` on signup, `UserDetailsServiceAutoConfiguration` excluded, security headers (`X-Content-Type-Options`, `X-Frame-Options: DENY`), admin-only `/simulate`, JSON `401`/`403` errors.
4. **Live Engine & Scoring (M2):** Pure `CricketScoringEngine`, continuous single-flight `MatchSimulatorService`, pessimistic row lock on `matches`, monotonic `seq` across cycles, restart recovery.
5. **WebSocket Replay & Scaling (M3 + G1):** Native RFC 6455 `/ws?matchId=<id>&since=<seq>`, race-safe `REPLAYING -> buffer -> LIVE` transition, 25s heartbeat & stale-session pruning, optional Redis Pub/Sub (`MatchEventPublisher` + `RedisPubSubConfig`).
6. **Predictions & Leaderboard (M4):** `0-5`, `6-10`, `11+` buckets, lock on over start, `10`/`3`/`0` scoring, DB unique constraint preventing concurrent duplicates, standard competition tie ranking (`1, 1, 3`).
7. **Fan Chat & Moderation (M5):** Persistent chat, `5 msgs / 10s` sliding-window rate limit (`429`), isolated deterministic + XSS + leetspeak + optional LLM moderation (`422`).
8. **AI Features (M6 + G2):** Async 1-line commentary, Ask the Match with player lookups, numeric hallucination guardrail (`containsOnlyAllowedNumbers`), explicit missing-data refusal, and 3-highlight AI innings summary persisted via `/summaries`.
9. **Frontend UX, PWA & A11y (M7 + Bonuses):** Dark navy/charcoal + electric lime + violet responsive UI, 7 working tabs, chunk-split Vite build, `manifest.webmanifest`, `icon.svg`, `sw.js`, cached offline scorecard snapshot, optional browser wicket notifications, voice Ask Match (`SpeechRecognition`), skip link, `aria-current`, `aria-pressed`, `aria-live`, and `Escape`-key modal dismissal.
10. **QA & Load Testing:** 17/17 JUnit tests passing including concurrency race test, XSS chat block test, AI guardrail test, G2 summary test, and 500/500-sample 50-client WebSocket load test (`load-test/ws_load_test.mjs` also provided).
11. **Docs & Packaging:** Updated `README.md`, `ARCHITECTURE.md`, `API.md`, `WALKTHROUGH.md`, `TESTING_LOG.md`, `SUBMISSION_CHECKLIST.md`, and verified clean secret-free `Krikbuzz-Live-Final.zip`.

## Admin Dashboard & Final Verification Pass (2026-12-27)
- Added `AdminDtos.java`, `AdminService.java`, `AdminController.java` (`/api/admin/**`, strictly `ROLE_ADMIN`).
- Added simulator pause/resume controls (`autoPaused` flag + match `PAUSED` check) in `MatchSimulatorService.java`.
- Fixed custom-match squad hashing in `RosterProvider.java` so newly created teams get distinct rosters.
- Added safe AI metadata getters (`getConfiguredProvider`, `getModel`, `getTimeoutMs`) in `LlmClient.java` (never exposing `apiKey`).
- Added `chat_deleted` live WebSocket handling in `useLiveMatch.js` and real-time match switching from Admin Dashboard.
- Built full 6-section `AdminDashboardView.jsx` (Overview, Matches & Sim, Users & Roles, Predictions, Chat Moderation, AI & Summaries) and wired into `App.jsx` & `ProfileView.jsx`.
- Added `AdminDashboardIntegrationTest.java` (2/2 passed) and `frontend/tests/formatters.test.mjs` (3/3 passed).
- Total verified backend tests: **25/25 passing**. Total frontend unit tests: **3/3 passing**.
