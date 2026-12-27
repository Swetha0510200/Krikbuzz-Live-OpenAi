# KRIKBUZZ LIVE — Competition Submission Checklist & Summary

## 1. Three-Line Project Description (≤ 600 characters)

```text
Krikbuzz Live is a real-time cricket match centre powered by React, Spring Boot (Java 21), MySQL 8.4, and plain RFC 6455 WebSockets.
An always-live backend simulator persists every delivery before broadcasting with monotonic seq IDs, enabling race-safe reconnect replay across 50+ concurrent clients.
It pairs over-run predictions, live leaderboards, and rate-limited moderated fan chat with grounded KRIK AI commentary, Ask the Match, and 3-highlight innings summaries.
```
*(Character count: 472 characters — well within the 600-character limit.)*

---

## 2. Official Submission Checklist

- [ ] Public GitHub repository created after the competition brief was opened.
- [ ] Repository pushed with clean code (**no `.env`, passwords, API keys, JWT secrets, `node_modules`, or `target`**).
- [x] `README.md` present and accurate.
- [x] `ARCHITECTURE.md` present with system design, ER diagram, replay protocol, AI grounding, and 100k scaling plan.
- [x] Exact API contracts verified (`/api/health`, `/api/auth/signup`, `/api/auth/login`, `/api/matches`, `/api/matches/:id/balls?since=`, `/ws?matchId=&since=`, `/predictions`, `/leaderboard`, `/chat`, `/ask`, `/simulate`).
- [x] `.env.example` included with placeholder values only.
- [x] `backend/Dockerfile`, `render.yaml`, and `frontend/vercel.json` prepared for deployment.
- [ ] Deploy backend (Render + managed MySQL 8.4) and frontend (Vercel) — requires user cloud accounts.
- [ ] Test live deployed URL in an **incognito browser** window and verify `demo` simulator + WebSocket reconnect replay.
- [ ] Keep live deployment active through **31 January**.
- [x] Verified clean archive `Krikbuzz-Live-Final.zip` created and checked.

---

## 3. Multi-Instance Redis Pub/Sub Runbook (Bonus G1)

When Redis is available (e.g., `localhost:6379` or managed Redis URL):
```powershell
# Instance 1 (drives the single demo simulator)
$env:SERVER_PORT="8080"
$env:SIMULATOR_ENABLED="true"
$env:REDIS_ENABLED="true"
$env:REDIS_HOST="localhost"
$env:REDIS_PORT="6379"
mvn -f backend/pom.xml spring-boot:run

# Instance 2 (subscriber-only WebSocket gateway)
$env:SERVER_PORT="8081"
$env:SIMULATOR_ENABLED="false"
$env:REDIS_ENABLED="true"
$env:REDIS_HOST="localhost"
$env:REDIS_PORT="6379"
mvn -f backend/pom.xml spring-boot:run
```
Both instances share MySQL 8.4 for persistence and relay committed events through Redis channel `krikbuzz:match:events` while ignoring their own `sourceInstance` ID to prevent duplicate broadcasts. If Redis is disabled or temporarily unreachable, single-instance local WebSocket delivery continues uninterrupted.
