# KRIKBUZZ LIVE — Testing & Verification Report

All results below were actually executed and verified on **2026-12-27** on Windows (`OpenJDK 21.0.12`, `Apache Maven 3.9.16`, `Node v26.2.0`, `Python 3.12.3`).

## 1. Backend Unit, Integration, Security, Admin Dashboard & Load Suite (`mvn clean package`)
**Result:** `BUILD SUCCESS` — **25 tests run, 0 failures, 0 errors, 0 skipped.**

| Test Class | Passed | Key Assertions Verified |
|---|---|---|
| `CricketScoringEngineTest` | 5/5 | Wides/no-balls don't advance legal balls, strike/bowler rotation, wickets & innings transition, target chase margin, `0-5`/`6-10`/`11+` buckets & `10`/`3`/`0` scoring |
| `AdminDashboardIntegrationTest` | 2/2 | Unauth `401`, fan `403` on all `/api/admin/**` routes, overview/AI status zero secret leaks, match CRUD + duplicate `409` + update + simulate + pause/resume match & auto-sim + advance innings 1→2 (target + G2 summary) + complete match, users list hides `passwordHash`, role promotion, self-demotion blocked `400`, predictions monitor, chat moderation delete |
| `KrikbuzzAuditFixesTest` | 6/6 | `JwtService` rejects blank/placeholder/short secrets; async AI commentary syncs into `match_events`; `/balls?limit=2` pagination; `RUN_OUT` omits bowler credit; AI decimal normalization (`12.0` == `12`); standard competition tie ranking (`1, 1, 3`); mocked Redis failure resilience & self-loop suppression |
| `KrikbuzzContractIntegrationTest` | 6/6 | Exact `/api/health`, signup/login/RBAC (`/simulate`: 401/403/200), `/matches` includes `demo`, `/balls?since=1` ascending, predictions lock/dup/score/leaderboard, chat 422/429, Ask Match grounded + refusal, WS replay-to-live |
| `KrikbuzzExpandedQaTest` | 5/5 | Role escalation blocked (`fan`), invalid JWT `401`, 5-thread concurrent duplicate prediction (`1×201`, `4×409`), XSS chat blocked `422`, AI player lookup & number rejection, Bonus G2 3-highlight innings summary + `/ws-stats` |
| `WebSocket50ClientLoadTest` | 1/1 | 50 simultaneous RFC 6455 clients (40 live + 10 `since=0` replay), 10 balls, **500/500 latency samples** |

### JUnit 50-Client WebSocket Benchmark Output (Local Embedded Tomcat + H2 Loopback)
```text
WS_50_LOAD_RESULT clients=50 balls=10 samples=500 connectFailures=0 missing=0 duplicates=0 outOfOrder=0 p50=23.67ms p95=36.35ms p99=43.75ms max=44.19ms
```

### Previously Executed Live Executable JAR & Standalone Node Load Check (Prior Run)
- Missing `JWT_SECRET` refused to boot with `IllegalStateException`.
- Standalone Node (`node load-test/ws_load_test.mjs --url ws://localhost:18081 --matchId demo --clients 50 --duration 10 --reconnect 10`): `50` clients (`10` reconnected), `0` errors, `0` duplicates, `0` out-of-order, live fan-out spread `p50=6ms` (exit code `0`).

---

## 2. Frontend Unit Tests & Production Build
- **`npm test` (`node --test tests/*.test.mjs`):** **3/3 passed, 0 failed** (`241 ms`) — verifies `getBallShortLabel`, `getBallChipStyle`, and all 4 `getConnectionBadgeMeta` states.
- **`npm run build` (`vite build`):** **`✓ 2069 modules transformed`** — succeeded in **`10.47s`** with zero warnings:
  - `dist/index.html` — `1.36 kB` (`gzip: 0.64 kB`)
  - `dist/assets/index-*.css` — `29.08 kB` (`gzip: 6.05 kB`)
  - `dist/assets/icons-*.js` — `18.39 kB` (`gzip: 3.99 kB`)
  - `dist/assets/react-*.js` — `148.13 kB` (`gzip: 47.98 kB`)
  - `dist/assets/index-*.js` — `169.29 kB` (`gzip: 47.48 kB`)
  - `dist/assets/charts-*.js` — `395.85 kB` (`gzip: 108.85 kB`)
- PWA assets verified: `icon-192.png`, `icon-512.png`, `icon.svg`, `manifest.webmanifest`, `sw.js`.

---

## 3. Environment-Dependent / External Items NOT Verified Live
- **Live MySQL 8.4 Flyway migrations (`V1` + `V2`):** Both `MySQL80` and `MySQL84` services are running locally, but no `.env` or `DB_PASSWORD` is configured in this shell (unauthenticated `root` access is denied). Set `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, and `JWT_SECRET` locally to run against MySQL 8.4.
- **Live Redis server (Bonus G1):** `redis-server` is not installed locally. Verified via mocked Redis failure resilience & self-loop suppression tests.
- **Live external LLM API calls (Groq / Gemini):** No `AI_API_KEY` set locally. Deterministic grounded mode, refusal, numeric normalization, and hallucination rejection were verified.
- **Interactive browser QA (M7 + Bonuses):** Admin Dashboard interactive click-through, Voice Ask Match (`SpeechRecognition`), desktop wicket alerts (`Notification`), PWA install prompt, and mobile viewport screenshots require an interactive browser session over `http://localhost:5173` (or deployed HTTPS).
- **Cloud deployment & GitHub repository:** Not yet initialized/pushed/deployed (pending user cloud account authorization).

## Cycle Consistency & >500-Ball Replay Regression Pass (2026-12-27)
- **Root cause resolved:** Scoreboard vs. commentary mismatch (e.g., Cycle 21 `118/4` vs. stale `#4500` `101/6`) caused by bootstrapping from oldest `since=0` (`LIMIT 500`), unfiltered `CommentaryView`, single-page `backfillGap()`, historical balls inheriting current-cycle match metadata, and capped replay returning oldest 2,000 events instead of latest tail.
- **Backend (`mvn clean package`):** **`BUILD SUCCESS` — 28 tests run, 0 failures, 0 errors, 0 skipped.**
  - `CycleConsistencyRegressionTest`: **2/2 passed** (560 multi-cycle balls verifying `/balls?since=0` contract preserved, `/balls/latest?cycleOnly=true` matches live scoreboard, historical Cycle 1/2 balls exclude Cycle 3 `targetScore`/`winner`/`winMargin`/`LIVE`, paginated backfill page 2, and >2,000-ball WS reconnect sending `resync_required` + latest tail `51..2050`).
  - `WebSocket50ClientLoadTest`: **1/1 passed** — `clients=50 balls=10 samples=500 connectFailures=0 missing=0 duplicates=0 outOfOrder=0 p50=19.92ms p95=28.99ms p99=30.04ms max=30.40ms`.
- **Frontend (`npm test`):** **6/6 passed, 0 failed** (`tests/formatters.test.mjs` + `tests/cycleFilter.test.mjs`).
- **Frontend Build (`npm run build`):** **`✓ 2069 modules transformed`** — built in **`11.99s`**, zero warnings.
- **MySQL data preservation:** Zero destructive SQL, migrations, or resets executed.

---

## Final Simulator Lifecycle & Live Acceptance Pass (2026-12-27)
- **Live bugs discovered & fixed:**
  1. `DataInitializer` left a persisted `PAUSED` `demo` match paused across backend restarts even when `SIMULATOR_ENABLED=true`. Added `krikbuzz.simulator.auto-resume-on-startup` (`SIMULATOR_AUTO_RESUME_ON_STARTUP=true` default) to auto-resume `demo` to `LIVE` on startup while preserving `cycleNumber`, `currentInnings`, scores, `lastSeq`, and all ball history.
  2. `AdminService.setSimulatorPaused(false)` (**Resume Auto-Sim**) cleared `autoPaused` in memory but left `matches.status = PAUSED` in the DB, keeping `scheduledTick()` permanently skipped while showing `RUNNING`. Updated `setSimulatorPaused` (now `@Transactional`) to sync `demo` status (`LIVE` ↔ `PAUSED`) and broadcast `match_status`, and added `matchStatus` to `SimulatorStatusDto` so `running` reports the true effective state.
  3. `LiveMatchView.jsx` displayed a pulsing lime **`Live`** badge even when `match.status === 'PAUSED'`. Added `getMatchStatusBadgeMeta()` showing an amber static **`Paused`** badge + banner when paused, **`Result`** when completed, and pulsing **`Live`** only when live.
  4. `LiveMatchView.jsx` and `AiAnalystView.jsx` now label deterministic/fallback responses explicitly (`Fallback · deterministic-sql`) via `getAiProviderMeta()`.
  5. `useLiveMatch.js` now updates `match.status` immediately on `match_status` WebSocket events and refreshes summaries on `INNINGS_CHANGED` / `COMPLETED` / `NEW_CYCLE`.
- **Backend (`mvn clean package`):** **`BUILD SUCCESS` — 30/30 tests run, 0 failures, 0 errors, 0 skipped.**
  - `AdminDashboardIntegrationTest`: **3/3**
  - `CricketScoringEngineTest`: **5/5**
  - `CycleConsistencyRegressionTest`: **2/2**
  - `KrikbuzzAuditFixesTest`: **6/6**
  - `KrikbuzzContractIntegrationTest`: **6/6**
  - `KrikbuzzExpandedQaTest`: **5/5**
  - `SimulatorLifecycleRegressionTest`: **2/2** (startup `PAUSED → LIVE` preserves `cycle=21`, `118/4 (12.2 ov)`, `lastSeq=4742`; pause stops ticks and resume flips DB back to `LIVE`)
  - `WebSocket50ClientLoadTest`: **1/1** (`clients=50 balls=10 samples=500 connectFailures=0 missing=0 duplicates=0 outOfOrder=0 p50=15.67ms p95=24.87ms p99=25.10ms max=25.41ms`)
- **Frontend (`npm test`):** **8/8 passed, 0 failed** (`tests/formatters.test.mjs`, `tests/cycleFilter.test.mjs`).
- **Frontend Build (`npm run build`):** **`✓ 2069 modules transformed`** — built in **`11.56s`**.
- **Live End-to-End Acceptance Run (repackaged `krikbuzz-live-backend-1.0.0.jar`, port `18085`, H2 MySQL-mode, zero impact on user MySQL):**
  - `HEALTH`: `{"status":"ok"}`
  - `INITIAL`: `status=LIVE cycle=1 score=0/0 overs=0.0 lastSeq=0`
  - `AFTER_4.5S_AUTO`: `status=LIVE score=4/0 overs=0.4 lastSeq=4 wsBalls=4` (monotonic live WebSocket delivery)
  - `LATEST_BALL_SYNC`: `seq=4 cycle=1 score=4/0 overs=0.4` (exact match with scoreboard)
  - `AUTH_RBAC`: admin login `200`, signup forced `role=fan`, fan `403` on `/api/admin/overview` & `/api/matches/demo/simulate`
  - `PAUSED_CHECK`: `startSeq=5 (5/0 0.5)` → 3.5s later `endSeq=5 (5/0 0.5) status=PAUSED`
  - `RESUMED_CHECK`: `pausedSeq=5` → 3.5s later `resumedSeq=8 (11/0 1.1) status=LIVE`
  - `PREDICTIONS`: over `4` create `201`, duplicate `409`, invalid bucket `400`
  - `CHAT_MOD_RATE`: abuse `422`, `5×` valid `201`, `6th` message `429`, admin delete `200`
  - `ASK_MATCH`: `provider=deterministic-sql` (`"The current run rate for Mumbai Mavericks is 9.75 (13/0 in 1.2 overs)."`) + explicit refusal for unavailable weather question
  - `SUMMARY_G2`: `count=1 provider=deterministic-sql highlights=3`
- **Read-only check on user's currently running local backend (`localhost:8080`, PID `3380` started prior to this rebuild):** Confirmed `GET /api/health` → `{"status":"ok"}`, `GET /api/matches/demo` → `cycleNumber=21, 118/4 (12.2 ov), lastSeq=4742, status="PAUSED"` (last ball `2026-12-27T10:30:22Z`). Restarting that process with the newly built backend JAR and user's configured MySQL credentials will auto-resume `demo` to `LIVE` while preserving all existing MySQL data.
