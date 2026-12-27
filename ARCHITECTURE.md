# KRIKBUZZ LIVE — System Architecture

> Tagline: **Every Ball. Every Insight. Every Fan.**

## 1. High-Level Architecture

```mermaid
flowchart LR
    subgraph Client["React 18 + Vite 6 + Tailwind PWA"]
        UI["7-Section Match Centre UI\n(Live, Commentary, Predictions, Leaderboard,\nFan Zone, AI Analyst, Profile)"]
        Hook["useLiveMatch Hook\n(seq dedupe + gap backfill + throttled meta)"]
        PWA["manifest.webmanifest + PNG/SVG icons\n+ sw.js + offline snapshot"]
    end

    subgraph Backend["Spring Boot 3.4.5 (Java 21)"]
        SEC["SecurityFilterChain\n(BCrypt + strict JWT + RBAC + headers)"]
        CTRL["REST Controllers\n(/api/health, /auth, /matches/*)"]
        SIM["MatchSimulatorService\n(single-flight @Scheduled + row lock)"]
        ENG["CricketScoringEngine\n(pure domain rules)"]
        PRED["PredictionService\n(lock + evaluate + tie ranking)"]
        CHAT["ChatService\n(5/10s limiter + Moderation)"]
        AI["KrikAiService\n(async commentary + grounded /ask\n+ 3-highlight innings summaries)"]
        PUB["MatchEventPublisher\n(local WS + optional Redis Pub/Sub)"]
        WS["WebSocketBroadcastService\n(plain /ws replay-to-live + 25s ping)"]
    end

    subgraph DB["MySQL 8.4 (Flyway V1 + V2)"]
        T1[("matches / innings")]
        T2[("balls / match_events")]
        T3[("users / predictions / prediction_results")]
        T4[("chat_messages / innings_summaries")]
    end

    REDIS[("Redis Pub/Sub\n(optional G1)")]
    LLM["External LLM API\n(Groq / Gemini / fallback)"]

    UI --> Hook
    UI --> PWA
    Hook -- "REST + Bearer JWT" --> SEC --> CTRL
    Hook <-- "RFC 6455 /ws?matchId=demo&since=seq" --> WS
    SIM --> ENG --> DB
    SIM --> PRED --> DB
    SIM -- "after DB commit" --> PUB
    PUB --> WS
    PUB -. "REDIS_ENABLED=true" .-> REDIS -. "peer nodes" .-> WS
    SIM -. "@Async" .-> AI -.-> LLM
    AI -. "sync balls + match_events\n+ WS commentary/summary" .-> PUB
    CTRL --> PRED
    CTRL --> CHAT --> DB
    CHAT -.-> LLM
    CTRL --> AI
```

---

## 2. Database ER Diagram (MySQL 8.4 — Flyway V1 + V2)

All 9 relational tables are managed via versioned Flyway migrations (`V1__init_schema.sql` and `V2__innings_summaries.sql`, mirrored in `database/schema.sql`):

```mermaid
erDiagram
    USERS ||--o{ PREDICTIONS : submits
    USERS ||--o{ PREDICTION_RESULTS : earns
    USERS ||--o{ CHAT_MESSAGES : posts
    MATCHES ||--o{ INNINGS : contains
    MATCHES ||--o{ INNINGS_SUMMARIES : summarizes
    MATCHES ||--o{ BALLS : records
    MATCHES ||--o{ MATCH_EVENTS : logs
    MATCHES ||--o{ PREDICTIONS : hosts
    MATCHES ||--o{ CHAT_MESSAGES : hosts
    PREDICTIONS ||--o| PREDICTION_RESULTS : evaluates_to

    USERS { bigint id PK; varchar name; varchar email UK; varchar password_hash; varchar role }
    MATCHES { varchar id PK; varchar status; int cycle_number; int current_innings; bigint last_seq; int target_score; varchar winner }
    INNINGS { bigint id PK; varchar match_id FK; int cycle_number; int innings_number; int runs; int wickets; int legal_balls }
    INNINGS_SUMMARIES { bigint id PK; varchar match_id FK; int cycle_number; int innings_number; varchar headline; varchar highlight_1; varchar highlight_2; varchar highlight_3; varchar provider }
    BALLS { bigint id PK; varchar match_id FK; bigint seq UK; int cycle_number; int innings_number; int over_number; int runs_total; boolean legal_delivery; boolean wicket; text commentary; varchar ai_commentary_status }
    MATCH_EVENTS { bigint id PK; varchar match_id FK; bigint seq UK; varchar event_type; text payload_json }
    PREDICTIONS { bigint id PK; varchar match_id FK; int cycle_number; bigint user_id FK; int innings_number; int over_number; varchar bucket; varchar status }
    PREDICTION_RESULTS { bigint id PK; bigint prediction_id UK; bigint user_id FK; int actual_runs; varchar actual_bucket; int points_awarded; boolean exact_hit }
    CHAT_MESSAGES { bigint id PK; varchar match_id FK; bigint user_id FK; varchar text; varchar moderation_status; varchar moderation_provider }
```

Key constraints:
- `UNIQUE(match_id, seq)` on `balls` guarantees monotonic, duplicate-free delivery IDs across continuous match cycles.
- `UNIQUE(match_id, seq, event_type)` on `match_events` guarantees replay integrity.
- `UNIQUE(match_id, cycle_number, user_id, innings_number, over_number)` on `predictions` enforces **one prediction per fan per over** at the database level.
- `UNIQUE(match_id, cycle_number, innings_number)` on `innings_summaries` prevents duplicate Bonus G2 summaries.

---

## 3. Continuous Demo Simulator & Restart Recovery

- `MatchSimulatorService` runs via `@Scheduled(fixedDelayString = "${krikbuzz.simulator.interval-ms:2500}")` (always ≥ 1 ball every 3s, independent of open browsers).
- `AtomicBoolean tickInProgress` prevents overlapping ticks in the same JVM.
- `matchRepository.findByIdForUpdate(matchId)` acquires a pessimistic write lock (`SELECT ... FOR UPDATE`) before mutating `last_seq`, innings score, or predictions.
- Every delivery runs in one `TransactionTemplate` block: generate delivery → lock `OPEN` predictions on over start → save `balls`, `innings`, `matches`, and `match_events` → evaluate predictions on over end/innings end → commit.
- Broadcast happens **strictly after commit**. On restart, `DataInitializer` hydrates the existing `demo` row without resetting `last_seq` or scores. When a match ends, it pauses briefly (`cooldown_ticks`), increments `cycle_number`, and starts a fresh fixture while preserving monotonic `seq`.

---

## 4. Native RFC 6455 WebSocket, Heartbeat & Bounded Replay

Endpoint: **`/ws?matchId=<id>&since=<seq>`** (plain RFC 6455 JSON WebSocket).

- **Origin policy (`WebSocketConfig`):** Configurable via `WS_ALLOW_ANY_ORIGIN` (defaults to `true` so CLI/automated test harnesses omitting `Origin` can connect; set `false` in strict browser-only deployments to restrict to `CORS_ALLOWED_ORIGINS`). REST endpoints strictly enforce `CORS_ALLOWED_ORIGINS`.
- **Race-safe replay-to-live (`WebSocketBroadcastService.registerAndReplay`):**
  1. Wraps socket in `ConcurrentWebSocketSessionDecorator` (5s send timeout, 256 KB buffer limit — isolates slow clients).
  2. Registers session in `REPLAYING` mode with an in-memory buffer queue **before** querying DB.
  3. Queries persisted `match_events` (`event_type='ball'`, `seq > since`) in **bounded pages of 500** up to a safety cap of **2,000 events** (preventing OOM on long-running matches).
  4. Drains buffered live events under the session monitor lock, dropping `seq <= lastSentSeq`, and flips to `LIVE`.
- **Heartbeat & stale cleanup:** `@Scheduled(fixedDelay = 25000)` sends RFC 6455 `PingMessage` frames and prunes disconnected/dead sessions.
- **Ball-history API pagination:** `GET /api/matches/{id}/balls?since=<seq>&limit=<n>` defaults to `500` (clamped `1..1000`).
- **Frontend efficiency (`useLiveMatch.js`):**
  - Tracks `latestServerSeqRef` in a ref (avoids stale closure bugs during reconnects).
  - Applies live scoreboard updates (`runs`, `wickets`, `overs`, `runRate`, `requiredRunRate`, `runsRequired`) directly from the WS `ball` frame instead of firing 2 HTTP GETs on every ball.
  - Refreshes full analytics immediately on key transitions (wicket, over complete, match complete) and throttles routine refreshes to at most once every `5s`.

---

## 5. Optional Redis Pub/Sub Multi-Instance Scaling (Bonus G1)

- Activated when `REDIS_ENABLED=true` (`RedisPubSubConfig`). `RedisAutoConfiguration` is excluded from auto-boot so single-instance deployments require no Redis server.
- `MatchEventPublisher` stamps each published envelope with a JVM-unique `sourceInstance` UUID:
  1. Delivers immediately to local WebSocket clients.
  2. Publishes the JSON envelope to Redis channel `krikbuzz:match:events` (`REDIS_CHANNEL`).
  3. If Redis throws or is down, logs a warning and continues uninterrupted with local delivery.
- Subscribing peer nodes check `publisher.getInstanceId().equals(source)` and ignore self-originated events to prevent broadcast loops.

---

## 6. Security & Authentication (M1)

- `UserDetailsServiceAutoConfiguration` is excluded so Spring Security never creates a default generated login password.
- **Fail-fast JWT secret (`JwtService`):** Refuses to start if `JWT_SECRET` is missing, blank, a placeholder (`replace_with_...` / `change_this...`), or shorter than 32 bytes. No hardcoded production default exists in `application.yml`.
- Passwords hashed with **BCrypt**. Public `POST /api/auth/signup` always assigns role **`fan`**.
- `POST /api/matches/{id}/simulate` requires `ROLE_ADMIN` (`401` unauth, `403` fan).
- Response headers set `X-Content-Type-Options: nosniff` and `X-Frame-Options: DENY`.
- **Admin Dashboard (`/api/admin/**`):** Protected both at URL layer (`.requestMatchers("/api/admin/**").hasRole("ADMIN")`) and method layer (`@PreAuthorize("hasRole('ADMIN')")`). Supports overview telemetry, match CRUD/lifecycle (`LIVE`/`PAUSED`/`COMPLETED`), simulator pause/resume, innings advancement, user role governance (blocks self-demotion), prediction monitoring, chat moderation removal (broadcasts `chat_deleted` over WS), and safe AI status metadata (never exposes `apiKey` or `passwordHash`).

---

## 7. Prediction Lifecycle & Competition Tie Ranking (M4)

- Buckets ordered: `0-5` (0), `6-10` (1), `11+` (2).
- `OPEN` before first ball → `LOCKED` on first ball → `EVALUATED` after over/innings completes.
- Scoring: `|pred - actual| == 0 → 10 pts`, `1 → 3 pts`, `2 → 0 pts`.
- DB unique constraint + pessimistic match-row lock prevent concurrent duplicate submissions.
- Leaderboard uses **standard competition tie ranking** (`1, 1, 3`) on `(totalPoints, exactHits, accuracy)`.
- Prediction history displays cycle badge (`C1`, `C2`, …) alongside innings and over.

---

## 8. AI Architecture, Grounding & Innings Summaries (M6 + G2)

1. **Async Ball Commentary (`generateCommentaryAsync`):** Runs on `@Async("aiCommentaryExecutor")` after DB commit. Grounded in the single delivery snapshot, verified by `containsOnlyAllowedNumbers()`. When accepted, updates **both** `balls.commentary` **and** `match_events.payload_json` (via `MatchEventService.updateBallCommentaryInEvent`) so reconnecting fans replay the enriched AI commentary too.
2. **Ask the Match (`askMatch`):** Deterministic SQL/Java calculations (`MatchStatsService`) build verified facts. Unavailable topics (weather, umpire, salary, bowling speed, etc.) trigger `grounded-refusal`. LLM output passes `containsOnlyAllowedNumbers()` (normalizing `12.0` ↔ `12` via `BigDecimal.stripTrailingZeros()`). Rejects invented numbers and falls back to deterministic answers.
3. **Chat Moderation (`ModerationService`):** Separate from commentary/Q&A. Defense-in-depth deterministic regex (profanity, threats, leetspeak, spam links, `<script>`/XSS patterns) runs first (`HTTP 422`), then sliding-window rate limit (`5/10s` → `HTTP 429`), then optional LLM review. Falls back to rule-based pass if LLM is unavailable/unconfigured.
4. **Innings Summaries (Bonus G2):** Triggered asynchronously when an innings finishes; persists **exactly 3 factual highlights** in `innings_summaries`, broadcasts `innings_summary` via WS/Redis, and exposes `GET /api/matches/{id}/summaries`.

---

## 9. Scaling Toward 100,000 Concurrent Fans

1. Run stateless WebSocket gateway replicas behind a load balancer with `REDIS_ENABLED=true` and only **one** leader replica running `SIMULATOR_ENABLED=true` (or ShedLock / Redis distributed lock).
2. Add Redis-backed rate limiting (replacing single-JVM `ChatRateLimiter` when running multiple replicas).
3. Put indexed MySQL read replicas behind replay/leaderboard queries plus short-lived Redis caches (1–2s TTL).
4. Monitor `/api/matches/demo/ws-stats`, p50/p95/p99 broadcast latency, HikariCP pool usage, and JVM heap/GC.

*(Note: Local benchmarks verify 50 simultaneous clients on embedded Tomcat loopback — not a 100,000-user cluster test.)*
