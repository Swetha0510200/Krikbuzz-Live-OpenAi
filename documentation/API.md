# KRIKBUZZ LIVE — API Reference

Base URL (local): `http://localhost:8080`
WebSocket URL (local): `ws://localhost:8080/ws?matchId=demo&since=0`

## 1. Health
- `GET /api/health`
- Response `200`: `{ "status": "ok" }`

## 2. Authentication
- `POST /api/auth/signup`
  - Request: `{ "email": "fan@example.com", "password": "secure-password", "name": "Fan Name" }`
  - Response `201`: `{ "token": "<jwt>", "user": { "id": 1, "name": "Fan Name", "email": "fan@example.com", "role": "fan", "createdAt": "..." } }`
  - Security: Always assigns `role: "fan"`, ignoring any client-supplied role. Duplicate email returns `409`.
- `POST /api/auth/login`
  - Request: `{ "email": "fan@example.com", "password": "secure-password" }`
  - Response `200`: `{ "token": "<jwt>", "user": { ... } }` (`401` on invalid credentials).
- `GET /api/auth/me` *(Bearer token)* → returns authenticated `UserDto` (`401` on missing/invalid JWT).

## 3. Matches, Balls & Analytics
- `GET /api/matches` → array of `MatchSummaryDto` (always includes ID `demo`).
- `GET /api/matches/{id}` → detailed `MatchSummaryDto`.
- `GET /api/matches/{id}/balls?since=<seq>&limit=<n>`
  - Response `200`: `{ "balls": [ ... ] }` strictly containing `seq > since` in ascending order (default limit `500`, max `1000`). Historical-cycle balls exclude the current cycle's `targetScore`, `winner`, and `winMargin` and resolve team names from the ball's own `(cycleNumber, inningsNumber)`.
- `GET /api/matches/{id}/balls/latest?cycleOnly=true&limit=300`
  - Returns the most recent deliveries (current cycle only by default, or all cycles when `cycleOnly=false`) in ascending `seq` order so the live UI always hydrates at the current match edge.
- `GET /api/matches/{id}/analytics` → batters, bowlers, over-by-over summary, top scorer/bowler, momentum summary, recap.
- `GET /api/matches/{id}/summaries` *(Bonus G2)* → persisted completed innings summaries, each containing **exactly 3 factual highlights**.
- `GET /api/matches/{id}/ws-stats` → `{ "matchId", "connectedClients", "redisPubSubActive", "instanceId" }`.

## 4. WebSocket Stream (Native RFC 6455)
- `WS /ws?matchId=<id>&since=<seq>`
- Ball event payload:
```json
{
  "type": "ball",
  "seq": 1,
  "matchId": "demo",
  "cycleNumber": 1,
  "innings": 1,
  "over": 1,
  "ballInOver": 1,
  "ballLabel": "0.1",
  "batter": "Aarav Mehta",
  "nonStriker": "Rohan Kulkarni",
  "bowler": "Omkar Sawant",
  "runsBatter": 4,
  "runsExtras": 0,
  "runsTotal": 4,
  "extraType": "NONE",
  "legalDelivery": true,
  "wicket": false,
  "boundaryType": "FOUR",
  "commentary": "...",
  "aiCommentaryStatus": "FALLBACK",
  "scoreRuns": 4,
  "scoreWickets": 0,
  "scoreOvers": "0.1",
  "matchStatus": "LIVE"
}
```
- Additional real-time event types: `commentary`, `chat`, `chat_deleted`, `prediction_evaluated`, `match_status`, `innings_summary`, `resync_required` (emitted when a connecting client is >2,000 deliveries behind before streaming the latest tail).
- Heartbeat: server sends RFC 6455 ping every `25s` and prunes dead sockets; client supports `"ping"` → `{"type":"pong"}`.

## 5. Predictions & Leaderboard
- `POST /api/matches/{id}/predictions` *(Bearer token)*
  - Request: `{ "innings": 1, "over": 5, "bucket": "6-10" }`
  - Allowed buckets: `"0-5"`, `"6-10"`, `"11+"`
  - Errors: `400` invalid bucket/over, `401` unauthenticated, `409` duplicate / over already started / completed.
- `GET /api/matches/{id}/predictions/me` *(Bearer token)* → caller's prediction history & evaluated points.
- `GET /api/matches/{id}/leaderboard` → sorted array of `{ rank, userId, name, totalPoints, totalPredictions, exactHits, closeHits, accuracy, currentStreak, bestStreak }` with standard competition tie ranking (`1, 1, 3`).

## 6. Fan Chat
- `GET /api/matches/{id}/chat` → recent 100 persisted messages in chronological order.
- `POST /api/matches/{id}/chat` *(Bearer token)*
  - Request: `{ "text": "What a fantastic six!" }`
  - Responses: `201` approved & broadcast, `401` unauthenticated, `422` blocked by moderation (including abusive/XSS payloads), `429` rate limit exceeded (`5 / 10s`).

## 7. Ask the Match (KRIK AI)
- `POST /api/matches/{id}/ask`
  - Request: `{ "question": "Who is the top scorer?" }`
  - Response `200`: `{ "answer": "...", "provider": "deterministic-sql|groq|gemini|grounded-refusal", "factsUsed": ["..."] }`
  - Supports player lookups, current bowler/batter, wickets, CRR/RRR, target, last over, momentum, and explicit refusal for unavailable data (weather, umpire, speeds, salary, etc.).

## 8. Admin Simulation & Admin Dashboard APIs (`ROLE_ADMIN` ONLY)
All endpoints below return `401` when unauthenticated and `403` for `fan` accounts.

- `POST /api/matches/{id}/simulate` — Optional body: `{ "balls": 1 }` (1–20). Triggers controlled delivery simulation.
- `GET /api/admin/overview` — Real DB counts (users, matches, balls, predictions by state, chat, summaries), simulator state, safe AI metadata (no keys), WebSocket/Redis status, JVM health/uptime/memory.
- `GET /api/admin/matches` — List all matches with live summaries.
- `POST /api/admin/matches` — Create a new match + initial Innings 1 (`409` duplicate ID).
- `PATCH /api/admin/matches/{id}` — Update `title`, `venue`, `totalOvers`, `tossInfo`.
- `POST /api/admin/matches/{id}/status` — Set `LIVE`, `PAUSED`, or `COMPLETED` (with optional `winner` / `winMargin`). Syncs demo auto-sim pause/resume and broadcasts `match_status`.
- `POST /api/admin/matches/{id}/innings/advance` — End Innings 1, evaluate pending predictions, compute `targetScore`, create Innings 2, generate Bonus G2 summary, broadcast `match_status`.
- `POST /api/admin/simulator/pause` / `POST /api/admin/simulator/resume` — Pause/resume global demo auto-simulator **and** synchronize the `demo` match status (`LIVE` ↔ `PAUSED`) while broadcasting `match_status`. Returns `{ enabled, paused, running, intervalMs, demoMatchId, matchStatus }` where `running` reflects the true effective state.
- `GET /api/admin/users` — Registered users (never exposes `passwordHash`), prediction counts, points, chat counts.
- `PATCH /api/admin/users/{id}/role` — Change role (`fan` / `admin`; blocks self-demotion with `400`).
- `GET /api/admin/matches/{id}/predictions` — Recent 100 predictions + results for monitoring.
- `GET /api/admin/chat?matchId=<optional>` — Recent 100 persisted chat messages with moderation metadata.
- `DELETE /api/admin/chat/{messageId}` — Remove a message from DB and broadcast `chat_deleted` over WebSocket.
- `GET /api/admin/ai/status` — Safe AI configuration metadata (configured bool, provider, model, AI vs fallback commentary counts, total summaries; never exposes API keys).
