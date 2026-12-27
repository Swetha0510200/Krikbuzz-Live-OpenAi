# KRIKBUZZ LIVE

**Every Ball. Every Insight. Every Fan.**

A real-time cricket match centre engineered with **React + Vite + Tailwind CSS**, **Java 21 + Spring Boot 3.4**, **MySQL 8.4 (Flyway)**, **plain RFC 6455 WebSockets with race-safe reconnect replay**, and **modular AI integration (Groq / Gemini with deterministic fallback)**.

---

## Key Features

- **Always-Running Demo Match (`demo`)** — Backend-driven T20 simulator (`Mumbai Mavericks vs Bengaluru Blazers`) producing a delivery every `2.5s` (≤ 3s requirement) indefinitely with cycle rollover and strictly increasing `seq`.
- **Cricket Scoring Engine** — Dedicated `CricketScoringEngine` handling runs, fours, sixes, wickets, wides, no-balls, byes, leg-byes, strike rotation, bowler changes, innings transitions, and match results.
- **Reliable WebSocket Replay-to-Live** — Plain `/ws?matchId=<id>&since=<seq>` stream with transactional persist-before-broadcast, per-session replay buffer, duplicate suppression, gap backfill, and visible connection states (`Connected`, `Synchronizing`, `Reconnecting`, `Offline`).
- **Authentication & RBAC** — BCrypt password hashing, stateless JWT Bearer tokens, `fan` / `admin` roles enforced server-side (`POST /api/matches/:id/simulate` strictly admin-only).
- **Predictions & Leaderboard** — Over-run bucket predictions (`0-5`, `6-10`, `11+`), one per fan per over, locked when the over begins, scored `10` (exact) / `3` (next closest) / `0` (other), persisted streaks & accuracy rankings.
- **Live Fan Zone Chat** — Authenticated persistent chat, sliding-window rate limit (`5 msgs / 10s` → HTTP `429`), and isolated moderation service (`HTTP 422` on abuse, fail-safe rule/leetspeak fallback).
- **KRIK AI** — Asynchronous non-blocking 1-line ball commentary, grounded `Ask the Match` Q&A backed by deterministic SQL calculations + numeric hallucination validation (refuses missing topics like weather/umpire), isolated chat moderation, and **Bonus G2: 3-highlight AI innings summaries** (`GET /api/matches/:id/summaries`).
- **Optional Redis Pub/Sub Scaling (Bonus G1)** — `MatchEventPublisher` + `RedisPubSubConfig` enable multi-instance WebSocket fan-out when `REDIS_ENABLED=true`, degrading cleanly to local delivery when disabled or unavailable.
- **PWA, Offline Snapshot & Voice Ask** — Installable `manifest.webmanifest` + `icon-192.png` / `icon-512.png` / `icon.svg` + service worker (`sw.js`), cached offline scorecard fallback, optional browser wicket alerts, and Web Speech API voice input in Ask the Match.
- **Secure Admin Account & Admin Dashboard** — Idempotent env-driven admin initialization (`ADMIN_EMAIL` / `ADMIN_PASSWORD`, BCrypt-hashed, never hardcoded), strict server-side `ROLE_ADMIN` protection on `/api/admin/**` and `/api/matches/:id/simulate`, plus a full 6-section Admin Console (Overview & System Health, Match CRUD & Pause/Resume/Innings/Simulation controls, Users & Role management, Predictions/Leaderboard monitor, Chat moderation delete with live WS `chat_deleted`, and AI status/summaries).
- **Premium Sports-Tech UI** — Deep navy & charcoal canvas, electric lime & violet accents, mobile-first layout, 7 fan views + Admin Console, Recharts runs-per-over momentum graph, tie-aware leaderboard (`TIE` badge), prediction lock countdown & cycle badges, scorecards, and accessible keyboard/ARIA controls.

---

## Technology Stack

| Layer | Technology |
|---|---|
| Frontend | React 18, Vite 6, Tailwind CSS 3, Axios, Lucide React, Recharts |
| Backend | Java 21, Spring Boot 3.4.5, Maven, Spring Security, JJWT 0.12.6, Spring Data JPA, Spring WebSocket, Bean Validation |
| Database | MySQL 8.4 + Flyway Migrations (H2 MySQL-mode for automated JUnit tests) |
| AI | Modular HTTP client (`groq` / `gemini` / OpenAI-compatible) with deterministic fail-safe fallback |
| Deployment | Docker (`backend/Dockerfile`), Render (`render.yaml`), Vercel (`frontend/vercel.json`) |

---

## Official Competition API Contract

| Method | Path | Auth | Notes |
|---|---|---|---|
| `GET` | `/api/health` | Public | Returns `{ "status": "ok" }` |
| `POST` | `/api/auth/signup` | Public | `{ email, password, name }` → `{ token, user }` (role forced to `fan`) |
| `POST` | `/api/auth/login` | Public | `{ email, password }` → `{ token, user }` |
| `GET` | `/api/matches` | Public | Returns matches list including exact ID `demo` |
| `GET` | `/api/matches/:id/balls?since=<seq>` | Public | Returns `{ "balls": [...] }` (`seq > since`, ascending) |
| `WS` | `/ws?matchId=<id>&since=<seq>` | Public | Plain JSON WebSocket emitting `{ "type": "ball", "seq": N, ... }` |
| `POST` | `/api/matches/:id/predictions` | Bearer | `{ innings, over, bucket }` (`0-5`, `6-10`, `11+`) |
| `GET` | `/api/matches/:id/leaderboard` | Public | Persisted prediction rankings, accuracy & streaks |
| `POST` | `/api/matches/:id/chat` | Bearer | `{ text }` — persistent, `5/10s` (`429`), moderated (`422`) |
| `POST` | `/api/matches/:id/ask` | Public | `{ question }` → `{ answer, provider, factsUsed }` |
| `POST` | `/api/matches/:id/simulate` | Bearer (`admin`) | `401` unauth / `403` fan / `200` admin triggers controlled ball(s) |

Supporting endpoints: `GET /api/auth/me`, `GET /api/matches/:id`, `GET /api/matches/:id/predictions/me`, `GET /api/matches/:id/chat`, `GET /api/matches/:id/analytics`, `GET /api/matches/:id/summaries` (Bonus G2), `GET /api/matches/:id/ws-stats`.

### Standalone 50-Client WebSocket Load Utility
```bash
node load-test/ws_load_test.mjs --url ws://localhost:8080 --matchId demo --clients 50 --duration 15 --reconnect 10
```

---

## Local Setup & Run Instructions

### 1. Database (MySQL 8.4)
Ensure MySQL 8.4 is running (port `3306` or `3307`). Flyway automatically creates all 8 tables on backend startup (`createDatabaseIfNotExist=true` is enabled in `.env.example`). Optionally inspect or run manually:
```bash
mysql -u root -p < database/schema.sql
```

### 2. Environment Configuration
Copy `.env.example` to `.env` and fill in your local values (**never commit `.env`**):
```powershell
Copy-Item .env.example .env
```

Key variables:
- `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` — MySQL 8.4 connection
- `JWT_SECRET` — **Required** strong secret (≥ 32 characters; app refuses to boot if missing or placeholder)
- `ADMIN_EMAIL`, `ADMIN_PASSWORD` — Optional seeded admin account (for testing `/simulate`)
- `WS_ALLOW_ANY_ORIGIN` — Defaults to `true` for raw WS test harnesses omitting `Origin`; set `false` to restrict to `CORS_ALLOWED_ORIGINS`.
- `AI_PROVIDER` (`groq` | `gemini` | `fallback`), `AI_API_KEY`, `AI_MODEL` — Leave `AI_API_KEY` blank to run safely in deterministic fallback mode.
- `SIMULATOR_INTERVAL_MS` — Default `2500` (2.5s per ball, meeting ≥ 1 ball every 3s)
- `SIMULATOR_AUTO_RESUME_ON_STARTUP` — Default `true`; automatically resumes the persistent `demo` match from `PAUSED` to `LIVE` on backend startup while preserving its cycle, innings, score, and `lastSeq` (set `false` to keep `PAUSED` across restarts).

### 3. Run Backend (Spring Boot)
```powershell
cd backend
# Set your DB & JWT env vars in this terminal (or load from .env)
$env:DB_URL="jdbc:mysql://localhost:3306/krikbuzz_live?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&createDatabaseIfNotExist=true"
$env:DB_USERNAME="root"
$env:DB_PASSWORD="<your-mysql-password>"
$env:JWT_SECRET="<your-strong-secret-min-32-chars>"
mvn spring-boot:run
```
Backend starts on `http://localhost:8080` (`GET http://localhost:8080/api/health`).

*(For a zero-MySQL quick demo tryout, you can also run with `-Dspring-boot.run.profiles=test`.)*

### 4. Run Frontend (React + Vite)
```powershell
cd frontend
npm install
npm run dev
```
Open `http://localhost:5173`. Vite proxies `/api` and `/ws` directly to `http://localhost:8080`.

---

### 5. Admin Account Initialization & Login Guide
1. **Never hardcode admin passwords or register admins via public signup** (public `POST /api/auth/signup` always creates `role: "fan"`).
2. Set `ADMIN_EMAIL`, `ADMIN_NAME` (optional), and `ADMIN_PASSWORD` in your environment before starting the backend:
   ```powershell
   $env:ADMIN_EMAIL="admin@krikbuzz.live"
   $env:ADMIN_NAME="Krikbuzz Admin"
   $env:ADMIN_PASSWORD="<choose-a-strong-admin-password>"
   ```
   On startup, `DataInitializer` idempotently creates the account with a BCrypt hash if that email does not yet exist.
3. **Log in as ADMIN:** Open `http://localhost:5173`, click **Sign In**, enter your `ADMIN_EMAIL` and `ADMIN_PASSWORD`. The **Admin** tab appears in navigation and unlocks `/api/admin/**` and `POST /api/matches/:id/simulate`.
4. **Log in as FAN:** Click **Sign In → Sign Up**, register any email/password/name. You receive `role: "fan"` and can predict, chat, view leaderboards, and ask KRIK AI (`Admin` routes return HTTP `403`).
5. **Test match simulation:** As ADMIN, open **Admin → Matches & Sim** and click **Simulate +1 Ball**, **Simulate +6 Balls**, **Pause Auto-Sim**, **Resume Auto-Sim**, **Start Innings 2**, or **Create Match**.

### 6. Optional Redis Pub/Sub (Bonus G1)
```powershell
$env:REDIS_ENABLED="true"
$env:REDIS_HOST="localhost"
$env:REDIS_PORT="6379"
# Start replica 1 with SIMULATOR_ENABLED=true and replica 2 with SIMULATOR_ENABLED=false
```

## Running Automated Tests

Backend (unit, contract, security, Admin Dashboard, audit fixes, mocked Redis, 50-client WS load):
```powershell
cd backend
mvn clean package
```

Frontend (Node built-in unit tests + Vite production build):
```powershell
cd frontend
npm test
npm run build
```

---

### Actual Verified Results (Summary)
- **Backend (`mvn clean package`):** `30/30` tests passing (`0` failures, `0` errors, `0` skipped) — includes unit, REST contract, Admin Dashboard (`3/3`), security/JWT fail-fast, concurrency race, XSS chat block, AI guardrail, G2 innings summary, mocked Redis relay/loop suppression, cycle-consistency regression (`2/2`), simulator startup auto-resume & pause/resume lifecycle (`2/2`), and `RUN_OUT` dismissal checks.
- **Live End-to-End Acceptance Run (repackaged JAR on temp port `18085`, H2 MySQL-mode):** Verified automatic score progression (`0/0 0.0` → `4/0 0.4`, `lastSeq 0→4`, `4/4` live WS balls), `balls/latest?cycleOnly=true` sync, RBAC (`signup` forced `fan`, fan `403` on admin/simulate), admin pause freezes score/seq (`5/0 0.5 seq=5` unchanged for 3.5s), admin resume flips DB to `LIVE` and resumes scoring (`11/0 1.1 seq=8`), predictions (`201`/`409`/`400`), chat (`422` abuse / `5×201` / `429` rate limit / admin delete `200`), grounded Ask Match + refusal (`deterministic-sql`), and Bonus G2 3-highlight innings summary.
- **50-Client WebSocket Benchmarks (local loopback):**
  - JUnit (`WebSocket50ClientLoadTest`): `50/50` connected, `500/500` samples, `0` missing, `0` duplicates, `0` out-of-order, `p50=15.67ms`, `p95=24.87ms`, `p99=25.10ms`, `max=25.41ms`.
  - Standalone Node (`load-test/ws_load_test.mjs`, prior run): `50` clients (`10` reconnected), `0` errors, `0` duplicates, `0` out-of-order, live fan-out spread `p50=6ms`.
- **Frontend (`npm test` & `npm run build`):** `8/8` unit tests passing (`formatters.test.mjs`, `cycleFilter.test.mjs`); Vite production build transformed `2069` modules in `11.56s` with zero warnings.
- See [documentation/TESTING_LOG.md](documentation/TESTING_LOG.md) for full details and what still requires external credentials (live MySQL password, Redis server, LLM API key, cloud deploy).

## Screenshots
*Add live application screenshots (Live Match Centre, Momentum/AI Analyst, Predictions, Leaderboard, Fan Zone) before final submission after capturing from your running browser session.*

## Feature Completion Status

| Feature | Status |
|---|---|
| M1 Auth & Roles (`signup`, `login`, BCrypt, JWT, RBAC) | Complete & Tested |
| M2 Live Feed & Data Model (`demo` ≤ 3s/ball, Flyway V1+V2, restart recovery) | Complete & Tested |
| M3 Realtime WebSocket (`/ws?matchId=&since=`, replay-to-live, 50-client bench) | Complete & Tested (local) |
| M4 Predictions (`0-5`, `6-10`, `11+`, lock, `10`/`3`/`0`, race test) + Tie-Aware Leaderboard | Complete & Tested |
| M5 Fan Chat (`5/10s` `429`, moderation + XSS `422` + fail-safe fallback) | Complete & Tested |
| M6 AI Commentary, Grounded Ask Match + Numeric Guardrail + Refusal | Complete & Tested (fallback mode) |
| M7 Responsive 7-Section UI, Accessibility, Momentum Graph | Complete & Build-Verified |
| G1 Redis Pub/Sub Multi-Instance Scaling | Implemented (graceful off when Redis absent) |
| G2 AI Innings Summary (3 factual highlights) | Complete & Tested |
| Bonuses: PWA Manifest/SW, Offline Snapshot, Wicket Alerts, Voice Ask | Implemented (live browser test pending) |
| Cloud Deployment (Vercel + Render + Managed MySQL) | Configs Ready (needs cloud credentials) |

---

## AI Usage Log

- **Development assistance:** Used AI coding assistant to scaffold modular Spring Boot/React code, review edge cases (WebSocket replay-to-live locking, moderation order vs. rate limit), and draft documentation.
- **Runtime AI features:** Modular `LlmClient` supports Groq (`llama-3.3-70b-versatile`) and Gemini (`gemini-2.5-flash`) with strict grounding rules and deterministic fallbacks when API keys are absent.

---

## Documentation Index

- [ARCHITECTURE.md](ARCHITECTURE.md) — System design, ER diagram, WS replay protocol, prediction lifecycle, scaling to 100k fans.
- [documentation/API.md](documentation/API.md) — Complete REST & WebSocket contract reference.
- [documentation/DEVELOPMENT_LOG.md](documentation/DEVELOPMENT_LOG.md) — Build chronology & key fixes.
- [documentation/TESTING_LOG.md](documentation/TESTING_LOG.md) — Actual executed test & 50-client WS load results.
- [documentation/WALKTHROUGH.md](documentation/WALKTHROUGH.md) — 20-minute technical walkthrough & 3 official Q&A answers.
- [documentation/SUBMISSION_CHECKLIST.md](documentation/SUBMISSION_CHECKLIST.md) — 3-line description (≤ 600 chars), submission checklist & Redis runbook.
