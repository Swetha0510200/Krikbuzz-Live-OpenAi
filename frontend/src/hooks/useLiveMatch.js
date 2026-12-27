import { useCallback, useEffect, useRef, useState } from 'react';
import { getWsUrl, matchApi } from '../services/api';

/**
 * Reliable live match hook with:
 * - Sequential event tracking (lastSeqRef + seenSeqsRef deduplication)
 * - Automatic gap detection & HTTP backfill (/api/matches/:id/balls?since=<seq>)
 * - Plain WebSocket connection with exponential backoff reconnection
 * - Explicit connection states: Connected | Synchronizing | Reconnecting | Offline
 */
export function useLiveMatch(matchId = 'demo', isAuthenticated = false, wicketAlertsEnabled = false) {
  const snapshotKey = `krikbuzz_snapshot_${matchId}`;
  const [match, setMatch] = useState(null);
  const [balls, setBalls] = useState([]);
  const [analytics, setAnalytics] = useState(null);
  const [summaries, setSummaries] = useState([]);
  const [leaderboard, setLeaderboard] = useState([]);
  const [chatMessages, setChatMessages] = useState([]);
  const [myPredictions, setMyPredictions] = useState([]);
  const [connectionState, setConnectionState] = useState('Synchronizing');
  const [usingOfflineSnapshot, setUsingOfflineSnapshot] = useState(false);
  const [lastSeq, setLastSeq] = useState(0);
  const [recoveredCount, setRecoveredCount] = useState(0);
  const [lastEventPulse, setLastEventPulse] = useState(0);
  const [loading, setLoading] = useState(true);
  const [historyLoading, setHistoryLoading] = useState(false);
  const [error, setError] = useState(null);

  const wicketAlertsRef = useRef(wicketAlertsEnabled);
  useEffect(() => {
    wicketAlertsRef.current = wicketAlertsEnabled;
  }, [wicketAlertsEnabled]);

  const lastSeqRef = useRef(0);
  const latestServerSeqRef = useRef(0);
  const isReconnectingRef = useRef(false);
  const seenSeqsRef = useRef(new Set());
  const seenChatIdsRef = useRef(new Set());
  const wsRef = useRef(null);
  const reconnectTimerRef = useRef(null);
  const reconnectAttemptRef = useRef(0);
  const mountedRef = useRef(true);
  const syncingGapRef = useRef(false);
  const metaRefreshTimerRef = useRef(null);
  const lastMetaRefreshRef = useRef(0);

  const refreshMatchMeta = useCallback(async () => {
    lastMetaRefreshRef.current = Date.now();
    try {
      const [m, a] = await Promise.all([matchApi.getMatch(matchId), matchApi.getAnalytics(matchId)]);
      if (mountedRef.current) {
        setMatch(m);
        setAnalytics(a);
        if (typeof m?.lastSeq === 'number' && m.lastSeq > latestServerSeqRef.current) {
          latestServerSeqRef.current = m.lastSeq;
        }
      }
    } catch {
      // Transient refresh failure does not break live WS stream
    }
  }, [matchId]);

  const scheduleMetaRefresh = useCallback((immediate = false) => {
    if (immediate) {
      if (metaRefreshTimerRef.current) {
        clearTimeout(metaRefreshTimerRef.current);
        metaRefreshTimerRef.current = null;
      }
      refreshMatchMeta();
      return;
    }
    const elapsed = Date.now() - lastMetaRefreshRef.current;
    const minIntervalMs = 5000;
    if (elapsed >= minIntervalMs) {
      refreshMatchMeta();
    } else if (!metaRefreshTimerRef.current) {
      metaRefreshTimerRef.current = setTimeout(() => {
        metaRefreshTimerRef.current = null;
        if (mountedRef.current) refreshMatchMeta();
      }, minIntervalMs - elapsed);
    }
  }, [refreshMatchMeta]);

  const refreshLeaderboard = useCallback(async () => {
    try {
      const lb = await matchApi.getLeaderboard(matchId);
      if (mountedRef.current) setLeaderboard(lb);
    } catch {
      // ignore transient error
    }
  }, [matchId]);

  const refreshMyPredictions = useCallback(async () => {
    if (!isAuthenticated) {
      setMyPredictions([]);
      return;
    }
    try {
      const preds = await matchApi.getMyPredictions(matchId);
      if (mountedRef.current) setMyPredictions(preds);
    } catch {
      // ignore transient error
    }
  }, [matchId, isAuthenticated]);

  const mergeBalls = useCallback((incomingList, isRecovery = false) => {
    if (!incomingList || incomingList.length === 0) return;
    let added = 0;
    const fresh = [];
    for (const b of incomingList) {
      if (!b || typeof b.seq !== 'number') continue;
      if (seenSeqsRef.current.has(b.seq)) continue;
      seenSeqsRef.current.add(b.seq);
      fresh.push(b);
      added++;
    }
    if (fresh.length === 0) return;
    fresh.sort((a, b) => a.seq - b.seq);
    const highest = fresh[fresh.length - 1].seq;
    if (highest > lastSeqRef.current) {
      lastSeqRef.current = highest;
      setLastSeq(highest);
    }
    if (isRecovery) {
      setRecoveredCount((c) => c + added);
    }
    setBalls((prev) => {
      const next = [...prev, ...fresh];
      next.sort((a, b) => a.seq - b.seq);
      return next.slice(-800);
    });
    setLastEventPulse(Date.now());
  }, []);

  const backfillGap = useCallback(async () => {
    if (syncingGapRef.current) return;
    syncingGapRef.current = true;
    setConnectionState('Synchronizing');
    try {
      const pageSize = 500;
      const maxPages = 20;
      let cursor = lastSeqRef.current;
      for (let page = 0; page < maxPages; page++) {
        const res = await matchApi.getBallsSince(matchId, cursor, pageSize);
        const batch = res?.balls || [];
        if (!mountedRef.current || batch.length === 0) {
          break;
        }
        mergeBalls(batch, true);
        const nextCursor = batch[batch.length - 1].seq;
        if (nextCursor <= cursor) {
          break;
        }
        cursor = nextCursor;
        if (batch.length < pageSize) {
          break;
        }
      }
      await refreshMatchMeta();
    } catch {
      // Will retry on next reconnect/gap
    } finally {
      syncingGapRef.current = false;
      if (mountedRef.current && wsRef.current?.readyState === WebSocket.OPEN) {
        setConnectionState('Connected');
      }
    }
  }, [matchId, mergeBalls, refreshMatchMeta]);

  const loadAllCyclesHistory = useCallback(async () => {
    setHistoryLoading(true);
    try {
      const res = await matchApi.getLatestBalls(matchId, false, 500);
      if (mountedRef.current && res?.balls?.length > 0) {
        mergeBalls(res.balls, false);
      }
    } catch {
      // Keep currently displayed deliveries on transient failure
    } finally {
      if (mountedRef.current) {
        setHistoryLoading(false);
      }
    }
  }, [matchId, mergeBalls]);

  const bootstrap = useCallback(async () => {
    setLoading(true);
    setError(null);
    setConnectionState('Synchronizing');
    try {
      const [m, ballRes, chatRes, lbRes, analyticsRes, summaryRes] = await Promise.all([
        matchApi.getMatch(matchId),
        matchApi.getLatestBalls(matchId, true, 300),
        matchApi.getChat(matchId),
        matchApi.getLeaderboard(matchId),
        matchApi.getAnalytics(matchId),
        matchApi.getSummaries(matchId).catch(() => []),
      ]);
      if (!mountedRef.current) return;
      setMatch(m);
      const serverSeq = typeof m?.lastSeq === 'number' ? m.lastSeq : 0;
      latestServerSeqRef.current = serverSeq;
      lastMetaRefreshRef.current = Date.now();
      setAnalytics(analyticsRes);
      setSummaries(summaryRes || []);
      setLeaderboard(lbRes);
      setUsingOfflineSnapshot(false);
      try {
        localStorage.setItem(snapshotKey, JSON.stringify({ match: m, analytics: analyticsRes, savedAt: Date.now() }));
      } catch {}
      seenChatIdsRef.current = new Set(chatRes.map((c) => c.id));
      setChatMessages(chatRes);

      seenSeqsRef.current = new Set();
      lastSeqRef.current = 0;
      setBalls([]);
      if (ballRes?.balls?.length > 0) {
        mergeBalls(ballRes.balls, false);
      }
      // Always advance WS cursor to at least the match's latest persisted seq so we never replay old cycles on first boot.
      if (serverSeq > lastSeqRef.current) {
        lastSeqRef.current = serverSeq;
        setLastSeq(serverSeq);
      }
      setLoading(false);
    } catch (err) {
      if (!mountedRef.current) return;
      try {
        const cached = localStorage.getItem(snapshotKey);
        if (cached) {
          const parsed = JSON.parse(cached);
          if (parsed?.match) {
            setMatch(parsed.match);
            if (parsed.analytics) setAnalytics(parsed.analytics);
            setUsingOfflineSnapshot(true);
            setConnectionState('Offline');
            setLoading(false);
            return;
          }
        }
      } catch {}
      setError(err?.response?.data?.message || 'Unable to reach Krikbuzz Live backend.');
      setConnectionState('Offline');
      setLoading(false);
    }
  }, [matchId, mergeBalls]);

  const connectSocket = useCallback(() => {
    if (!mountedRef.current) return;
    if (!navigator.onLine) {
      setConnectionState('Offline');
      return;
    }
    if (wsRef.current && (wsRef.current.readyState === WebSocket.OPEN || wsRef.current.readyState === WebSocket.CONNECTING)) {
      return;
    }
    const since = lastSeqRef.current;
    setConnectionState(reconnectAttemptRef.current > 0 ? 'Reconnecting' : 'Synchronizing');
    const ws = new WebSocket(getWsUrl(matchId, since));
    wsRef.current = ws;

    ws.onopen = () => {
      if (!mountedRef.current) {
        ws.close();
        return;
      }
      isReconnectingRef.current = reconnectAttemptRef.current > 0;
      reconnectAttemptRef.current = 0;
      setConnectionState('Connected');
    };

    ws.onmessage = (event) => {
      if (!mountedRef.current) return;
      try {
        const msg = JSON.parse(event.data);
        if (msg.type === 'resync_required') {
          // Server skipped stale historical cycles and is streaming the latest tail.
          setConnectionState('Synchronizing');
          scheduleMetaRefresh(true);
          return;
        }
        if (msg.type === 'ball') {
          const prevLastSeq = lastSeqRef.current;
          const isGap = prevLastSeq > 0 && msg.seq > prevLastSeq + 1;
          const isDuplicate = seenSeqsRef.current.has(msg.seq);
          const isReplayCatchup = isReconnectingRef.current && msg.seq <= latestServerSeqRef.current;
          const isFreshLive = !isDuplicate && !isReplayCatchup && msg.seq > prevLastSeq;

          if (msg.seq > latestServerSeqRef.current) {
            latestServerSeqRef.current = msg.seq;
            isReconnectingRef.current = false;
          }

          mergeBalls([msg], isGap || isReplayCatchup);
          setUsingOfflineSnapshot(false);

          let cycleRolledOver = false;
          // Update live scoreboard state directly from the WS frame (avoids 2 HTTP GETs per ball per fan).
          if (!isDuplicate && msg.seq >= prevLastSeq) {
            setMatch((prev) => {
              if (!prev) return prev;
              if (msg.cycleNumber !== prev.cycleNumber) {
                if (msg.cycleNumber > prev.cycleNumber) {
                  cycleRolledOver = true;
                }
                return prev;
              }
              const oversStr = msg.scoreOvers || prev.overs;
              const [ovDone = '0', ballsDone = '0'] = String(oversStr).split('.');
              const legalBalls = Number(ovDone) * 6 + Number(ballsDone);
              const rr = legalBalls > 0 ? Math.round(((msg.scoreRuns * 6) / legalBalls) * 100) / 100 : 0;
              const nextStatus = msg.matchStatus || prev.status;
              const nextInnings = msg.innings || prev.currentInnings;
              const target = msg.targetScore ?? prev.targetScore;
              let runsReq = prev.runsRequired;
              let ballsRem = prev.ballsRemaining;
              let reqRr = prev.requiredRunRate;
              if (nextInnings === 2 && target != null) {
                runsReq = Math.max(0, target - msg.scoreRuns);
                ballsRem = Math.max(0, prev.totalOvers * 6 - legalBalls);
                reqRr = ballsRem > 0 ? Math.round(((runsReq * 6) / ballsRem) * 100) / 100 : null;
              }
              return {
                ...prev,
                currentInnings: nextInnings,
                status: nextStatus,
                battingTeam: msg.battingTeam || prev.battingTeam,
                bowlingTeam: msg.bowlingTeam || prev.bowlingTeam,
                targetScore: target,
                winner: msg.winner ?? prev.winner,
                winMargin: msg.winMargin ?? prev.winMargin,
                lastSeq: Math.max(prev.lastSeq || 0, msg.seq),
                runs: msg.scoreRuns,
                wickets: msg.scoreWickets,
                overs: oversStr,
                runRate: rr,
                runsRequired: runsReq,
                ballsRemaining: ballsRem,
                requiredRunRate: reqRr,
              };
            });
          }

          if (isFreshLive && msg.wicket && wicketAlertsRef.current && typeof Notification !== 'undefined' && Notification.permission === 'granted') {
            try {
              new Notification(`WICKET! ${msg.battingTeam || ''} ${msg.scoreRuns}/${msg.scoreWickets}`, {
                body: `${msg.dismissedBatter || msg.batter} (${msg.wicketType || 'OUT'}) — ${msg.bowler}`,
              });
            } catch {}
          }

          if (isGap) {
            backfillGap();
          } else if (cycleRolledOver || msg.wicket || msg.matchStatus === 'COMPLETED' || (msg.legalDelivery && msg.ballInOver === 6)) {
            // Immediate refresh only on key transitions (new cycle, wicket, over end, match end).
            scheduleMetaRefresh(true);
          } else {
            // Throttled analytics refresh (max once per 5s).
            scheduleMetaRefresh(false);
          }
        } else if (msg.type === 'innings_summary') {
          setSummaries((prev) => {
            const exists = prev.some((s) => s.cycleNumber === msg.cycleNumber && s.innings === msg.innings);
            return exists ? prev : [msg, ...prev];
          });
        } else if (msg.type === 'commentary') {
          setBalls((prev) =>
            prev.map((b) =>
              b.seq === msg.seq
                ? { ...b, commentary: msg.commentary, aiCommentaryStatus: msg.aiCommentaryStatus || 'AI' }
                : b
            )
          );
        } else if (msg.type === 'chat') {
          if (!seenChatIdsRef.current.has(msg.id)) {
            seenChatIdsRef.current.add(msg.id);
            setChatMessages((prev) => [...prev.slice(-149), msg]);
          }
        } else if (msg.type === 'chat_deleted') {
          seenChatIdsRef.current.delete(msg.id);
          setChatMessages((prev) => prev.filter((c) => c.id !== msg.id));
        } else if (msg.type === 'prediction_evaluated') {
          refreshLeaderboard();
          refreshMyPredictions();
        } else if (msg.type === 'match_status') {
          if (msg.status === 'LIVE' || msg.status === 'PAUSED' || msg.status === 'COMPLETED') {
            setMatch((prev) => (prev ? { ...prev, status: msg.status } : prev));
          }
          if (msg.status === 'INNINGS_CHANGED' || msg.status === 'COMPLETED' || msg.status === 'NEW_CYCLE') {
            matchApi.getSummaries(matchId).then((s) => {
              if (mountedRef.current) setSummaries(s || []);
            }).catch(() => {});
          }
          refreshMatchMeta();
        }
      } catch {
        // ignore malformed frames
      }
    };

    ws.onclose = () => {
      if (!mountedRef.current) return;
      wsRef.current = null;
      if (!navigator.onLine) {
        setConnectionState('Offline');
        return;
      }
      setConnectionState('Reconnecting');
      const delay = Math.min(10000, 1000 * Math.pow(2, reconnectAttemptRef.current));
      reconnectAttemptRef.current += 1;
      reconnectTimerRef.current = setTimeout(() => {
        connectSocket();
      }, delay);
    };

    ws.onerror = () => {
      ws.close();
    };
  }, [matchId, mergeBalls, backfillGap, scheduleMetaRefresh, refreshMatchMeta, refreshLeaderboard, refreshMyPredictions]);

  useEffect(() => {
    mountedRef.current = true;
    bootstrap().then(() => {
      if (mountedRef.current) connectSocket();
    });

    const handleOnline = () => {
      reconnectAttemptRef.current = 0;
      setConnectionState('Synchronizing');
      backfillGap().then(() => connectSocket());
    };
    const handleOffline = () => {
      setConnectionState('Offline');
      if (wsRef.current) wsRef.current.close();
    };

    window.addEventListener('online', handleOnline);
    window.addEventListener('offline', handleOffline);

    return () => {
      mountedRef.current = false;
      window.removeEventListener('online', handleOnline);
      window.removeEventListener('offline', handleOffline);
      if (reconnectTimerRef.current) clearTimeout(reconnectTimerRef.current);
      if (metaRefreshTimerRef.current) clearTimeout(metaRefreshTimerRef.current);
      if (wsRef.current) {
        wsRef.current.onclose = null;
        wsRef.current.close();
      }
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [matchId]);

  useEffect(() => {
    refreshMyPredictions();
  }, [isAuthenticated, refreshMyPredictions]);

  const simulateReconnectTest = useCallback(() => {
    if (wsRef.current) {
      setConnectionState('Reconnecting');
      wsRef.current.close();
    }
  }, []);

  return {
    match,
    balls,
    analytics,
    summaries,
    leaderboard,
    chatMessages,
    myPredictions,
    connectionState,
    usingOfflineSnapshot,
    lastSeq,
    recoveredCount,
    lastEventPulse,
    loading,
    historyLoading,
    error,
    refreshMatchMeta,
    refreshLeaderboard,
    refreshMyPredictions,
    setChatMessages,
    bootstrap,
    simulateReconnectTest,
    backfillGap,
    loadAllCyclesHistory,
  };
}
