/**
 * Standalone 50-Client WebSocket Load Test Utility for Krikbuzz Live
 * Usage (Node 22+ native WebSocket):
 *   node load-test/ws_load_test.mjs --url ws://localhost:8080 --matchId demo --clients 50 --duration 15
 */

const args = Object.fromEntries(
  process.argv.slice(2).reduce((acc, cur, i, arr) => {
    if (cur.startsWith('--')) acc.push([cur.slice(2), arr[i + 1] ?? 'true']);
    return acc;
  }, [])
);

const BASE_WS = (args.url || 'ws://localhost:8080').replace(/\/$/, '');
const MATCH_ID = args.matchId || 'demo';
const CLIENTS = Number(args.clients || 50);
const DURATION_SEC = Number(args.duration || 15);
const RECONNECT_COUNT = Number(args.reconnect || 10);

console.log(`Connecting ${CLIENTS} WS clients to ${BASE_WS}/ws?matchId=${MATCH_ID}&since=0 for ${DURATION_SEC}s...`);

const stats = [];
let failures = 0;

function connectClient(idx, since = 0) {
  const s = {
    idx,
    seqs: [],
    seen: new Set(),
    duplicates: 0,
    outOfOrder: 0,
    closed: false,
    recvTimes: new Map(),
  };
  stats[idx] = s;
  const ws = new WebSocket(`${BASE_WS}/ws?matchId=${encodeURIComponent(MATCH_ID)}&since=${since}`);
  ws.addEventListener('message', (evt) => {
    try {
      const msg = JSON.parse(evt.data);
      if (msg.type === 'ball') {
        const seq = Number(msg.seq);
        if (s.seen.has(seq)) s.duplicates++;
        else s.seen.add(seq);
        if (s.seqs.length > 0 && seq <= s.seqs[s.seqs.length - 1]) s.outOfOrder++;
        s.seqs.push(seq);
        s.recvTimes.set(seq, Date.now());
      }
    } catch {}
  });
  ws.addEventListener('error', () => { failures++; });
  ws.addEventListener('close', () => { s.closed = true; });
  return ws;
}

const sockets = Array.from({ length: CLIENTS }, (_, i) => connectClient(i, 0));

// Mid-test reconnect simulation for the first N clients
setTimeout(() => {
  for (let i = 0; i < Math.min(RECONNECT_COUNT, CLIENTS); i++) {
    const last = stats[i].seqs.length ? stats[i].seqs[stats[i].seqs.length - 1] : 0;
    const dropSince = Math.max(0, last - 2);
    sockets[i].close();
    setTimeout(() => {
      sockets[i] = connectClient(i, dropSince);
    }, 500);
  }
}, Math.floor((DURATION_SEC * 1000) / 2));

setTimeout(() => {
  sockets.forEach((ws) => { try { ws.close(); } catch {} });
  const maxSeq = Math.max(0, ...stats.flatMap((s) => s.seqs));
  const minSeq = Math.min(...stats.filter((s) => s.seqs.length).map((s) => s.seqs[0]), maxSeq);
  let totalDupes = 0;
  let totalOOO = 0;
  const spreads = [];

  for (let seq = minSeq; seq <= maxSeq; seq++) {
    const times = stats.map((s) => s.recvTimes.get(seq)).filter((t) => t !== undefined);
    if (times.length >= 2) {
      spreads.push(Math.max(...times) - Math.min(...times));
    }
  }
  for (const s of stats) {
    totalDupes += s.duplicates;
    totalOOO += s.outOfOrder;
  }
  spreads.sort((a, b) => a - b);
  const pct = (arr, p) => (arr.length ? arr[Math.min(arr.length - 1, Math.ceil((p / 100) * arr.length) - 1)] : 0);

  console.log('\n=== KRIKBUZZ LIVE WS LOAD REPORT ===');
  console.log(`Clients: ${CLIENTS} (reconnected: ${RECONNECT_COUNT})`);
  console.log(`Failures/Errors: ${failures}`);
  console.log(`Seq Range Observed: ${minSeq}..${maxSeq}`);
  console.log(`Duplicates: ${totalDupes} | Out-of-order: ${totalOOO}`);
  console.log(`Fan-out spread p50=${pct(spreads, 50)}ms p95=${pct(spreads, 95)}ms p99=${pct(spreads, 99)}ms`);
  process.exit(failures > 0 || totalDupes > 0 || totalOOO > 0 ? 1 : 0);
}, DURATION_SEC * 1000);
