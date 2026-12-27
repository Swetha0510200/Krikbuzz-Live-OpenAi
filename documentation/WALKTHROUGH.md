# KRIKBUZZ LIVE — 20-Minute Technical Walkthrough Guide

Use this sheet to confidently explain every design decision and answer the three official walkthrough questions.

## 1. Opening Pitch (1 minute)
> "Krikbuzz Live is a real-time cricket intelligence platform with a React + Vite + Tailwind PWA frontend, Java 21 + Spring Boot 3.4 backend, and MySQL 8.4 persistence with Flyway migrations. Its centerpiece is a native RFC 6455 WebSocket engine backed by a continuous backend simulator (`demo`) that persists every ball before broadcasting, supports race-safe reconnect replay with monotonic `seq` IDs, scales horizontally via optional Redis Pub/Sub, runs an over-prediction leaderboard with tie handling, provides rate-limited moderated fan chat, and delivers grounded KRIK AI commentary, Ask the Match, and 3-highlight innings summaries."

---

## 2. Three Official Walkthrough Questions

### Q1: How does a reconnecting fan receive missed balls without gaps or duplicates?
1. Every committed ball writes both a `balls` row and a `match_events` row with a strictly increasing integer `seq` (`UNIQUE(match_id, seq)`).
2. Broadcast happens **only after** the database transaction commits, so a client querying MySQL never misses a ball that was already sent live.
3. On connect to `/ws?matchId=demo&since=<lastSeq>`, `WebSocketBroadcastService.registerAndReplay`:
   - Registers the session in **`REPLAYING` mode with an in-memory buffer queue BEFORE querying the database**.
   - Loads persisted ball events where `seq > since` ordered ascending and sends them in order, updating `lastSentSeq`.
   - Under the session monitor lock, drains queued live events dropping any with `seq <= lastSentSeq`, and flips the session to **`LIVE`**.
4. On the client (`useLiveMatch.js`), `seenSeqsRef` deduplicates incoming events; if a sequence gap is ever detected (`msg.seq > lastSeq + 1`), it transitions to `Synchronizing` and backfills from `GET /api/matches/demo/balls?since=<lastSeq>`.

### Q2: How do you stop AI from inventing statistics?
1. **Retrieval before generation:** `MatchStatsService` computes every number deterministically in Java directly from persisted MySQL `balls` and `innings` rows.
2. **Explicit refusal:** Topics absent from our database (`weather`, `umpire`, `salary`, `bowling speed`, etc.) return `provider: "grounded-refusal"` without invoking an LLM.
3. **Post-generation numeric validation:** `KrikAiService.containsOnlyAllowedNumbers()` extracts every number from the LLM's candidate answer (for Ask the Match, commentary, and innings summaries) and rejects the output if **any** number does not exist verbatim in the verified DB facts, falling back safely to the deterministic answer engine.
4. **Non-blocking isolation:** Ball commentary and innings summaries run asynchronously on `@Async("aiCommentaryExecutor")` so LLM latency never stalls live scores or WebSocket broadcasts.

### Q3: What breaks first at 100,000 concurrent fans, and how do you scale?
1. **Single-JVM WebSocket memory & fan-out loop:** A single Spring Boot instance cannot comfortably hold 100k TLS sockets plus synchronous broadcast loops. *Fix:* Run multiple stateless WebSocket gateway nodes behind a Layer-4/7 load balancer using our optional **Redis Pub/Sub** layer (`MatchEventPublisher` + `RedisPubSubConfig`, already implemented) so every node fans out to its local sockets without loops.
2. **Database read/write pressure:** Replay queries (`seq > since`) during reconnect storms can saturate MySQL connections. *Fix:* Add HikariCP tuning, indexed MySQL read replicas, and a short-lived Redis ring buffer (last N balls + match summary with 1–2s TTL).
3. **Duplicate simulator instances:** Multiple backend replicas would race on ticks. *Fix:* Only one leader instance sets `SIMULATOR_ENABLED=true` (or use ShedLock / Redis distributed lock).
4. **Slow clients & backpressure:** One lagging browser can stall a shared thread. *Fix:* Already mitigated per-session via `ConcurrentWebSocketSessionDecorator` (5s send timeout, 256 KB buffer limit, automatic stale-session pruning on 25s heartbeat pings).
5. **Static assets & observability:** Serve React via Vercel Edge CDN; monitor WS count (`/api/matches/demo/ws-stats`), p95/p99 broadcast latency, DB pool saturation, and JVM heap/GC.

*(Note: We have benchmarked 50 simultaneous clients locally — never claim 100,000-user load testing unless actually performed on a distributed cluster.)*

---

## 3. Additional Likely Interview Questions
- **Why plain `/ws` instead of STOMP?** Exact compatibility with competition automated tests (`{ "type": "ball", "seq": N }`) and minimal wire overhead.
- **How are duplicate concurrent predictions prevented?** Pessimistic row lock on `matches` (`SELECT ... FOR UPDATE`) plus DB `UNIQUE(match_id, cycle_number, user_id, innings_number, over_number)` returning HTTP `409`.
- **How does chat fail safely if the AI provider is down?** `ModerationService` always runs a deterministic profanity/threat/leetspeak/XSS filter first (`HTTP 422`), before rate limiting (`HTTP 429` at 5/10s) and optional LLM review.
- **Why exclude `UserDetailsServiceAutoConfiguration`?** Prevents Spring Boot from generating a confusing default in-memory password when all auth uses stateless JWT.
