import React, { useCallback, useEffect, useState } from 'react';
import {
  LayoutDashboard,
  Shield,
  Users,
  MessageSquare,
  Sparkles,
  Trophy,
  Play,
  Pause,
  CheckCircle2,
  AlertCircle,
  RefreshCw,
  Plus,
  Trash2,
  FastForward,
  Activity,
  Server,
  Radio,
  Cpu,
  Edit3,
  Target,
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { adminApi, extractErrorMessage, matchApi } from '../services/api';
import { formatTimeShort } from '../utils/formatters';

const ADMIN_SECTIONS = [
  { id: 'overview', label: 'Overview', icon: LayoutDashboard },
  { id: 'matches', label: 'Matches & Sim', icon: Activity },
  { id: 'users', label: 'Users & Roles', icon: Users },
  { id: 'predictions', label: 'Predictions', icon: Target },
  { id: 'chat', label: 'Chat Moderation', icon: MessageSquare },
  { id: 'ai', label: 'AI & Summaries', icon: Sparkles },
];

export default function AdminDashboardView({ activeMatchId = 'demo', onSelectMatch, onOpenAuth }) {
  const { user, isAdmin } = useAuth();
  const [section, setSection] = useState('overview');
  const [selectedMatchId, setSelectedMatchId] = useState(activeMatchId);
  const [overview, setOverview] = useState(null);
  const [matches, setMatches] = useState([]);
  const [users, setUsers] = useState([]);
  const [predictions, setPredictions] = useState([]);
  const [leaderboard, setLeaderboard] = useState([]);
  const [chatList, setChatList] = useState([]);
  const [summaries, setSummaries] = useState([]);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [feedback, setFeedback] = useState(null);

  // Create Match Form
  const [showCreate, setShowCreate] = useState(false);
  const [newMatch, setNewMatch] = useState({
    id: '',
    title: '',
    teamA: '',
    teamAShort: '',
    teamB: '',
    teamBShort: '',
    venue: '',
    format: 'T20',
    totalOvers: 20,
    battingFirst: '',
  });

  // Edit Match Form
  const [editing, setEditing] = useState(false);
  const [editForm, setEditForm] = useState({ title: '', venue: '', totalOvers: 20, tossInfo: '' });

  const loadAll = useCallback(async (matchIdToLoad) => {
    if (!isAdmin) return;
    setLoading(true);
    try {
      const [ov, ms, us, ch, preds, lb, sums] = await Promise.all([
        adminApi.getOverview(),
        adminApi.listMatches(),
        adminApi.listUsers(),
        adminApi.listChat(''),
        adminApi.getMatchPredictions(matchIdToLoad).catch(() => []),
        matchApi.getLeaderboard(matchIdToLoad).catch(() => []),
        matchApi.getSummaries(matchIdToLoad).catch(() => []),
      ]);
      setOverview(ov);
      setMatches(ms);
      setUsers(us);
      setChatList(ch);
      setPredictions(preds);
      setLeaderboard(lb);
      setSummaries(sums);
      const current = ms.find((m) => m.id === matchIdToLoad);
      if (current) {
        setEditForm({
          title: current.title || '',
          venue: current.venue || '',
          totalOvers: current.totalOvers || 20,
          tossInfo: current.tossInfo || '',
        });
      }
    } catch (err) {
      setFeedback({ type: 'error', text: extractErrorMessage(err, 'Failed to load admin dashboard data.') });
    } finally {
      setLoading(false);
    }
  }, [isAdmin]);

  useEffect(() => {
    if (isAdmin) {
      loadAll(selectedMatchId);
    } else {
      setLoading(false);
    }
  }, [isAdmin, selectedMatchId, loadAll]);

  async function runAction(actionFn, successMsg) {
    setBusy(true);
    setFeedback(null);
    try {
      await actionFn();
      setFeedback({ type: 'success', text: successMsg });
      await loadAll(selectedMatchId);
    } catch (err) {
      setFeedback({ type: 'error', text: extractErrorMessage(err, 'Action failed.') });
    } finally {
      setBusy(false);
    }
  }

  async function handleCreateMatch(e) {
    e.preventDefault();
    await runAction(async () => {
      const created = await adminApi.createMatch({
        ...newMatch,
        totalOvers: Number(newMatch.totalOvers),
        battingFirst: newMatch.battingFirst || newMatch.teamA,
      });
      setShowCreate(false);
      setNewMatch({
        id: '',
        title: '',
        teamA: '',
        teamAShort: '',
        teamB: '',
        teamBShort: '',
        venue: '',
        format: 'T20',
        totalOvers: 20,
        battingFirst: '',
      });
      setSelectedMatchId(created.id);
    }, 'Match created and initialized with Innings 1.');
  }

  async function handleUpdateMatch(e) {
    e.preventDefault();
    await runAction(async () => {
      await adminApi.updateMatch(selectedMatchId, {
        ...editForm,
        totalOvers: Number(editForm.totalOvers),
      });
      setEditing(false);
    }, `Updated match '${selectedMatchId}'.`);
  }

  if (!user || !isAdmin) {
    return (
      <div className="card-surface mx-auto max-w-lg p-10 text-center">
        <Shield className="mx-auto h-12 w-12 text-amber-400" />
        <h1 className="mt-4 font-display text-xl font-bold text-white">Admin Access Required</h1>
        <p className="mt-2 text-sm text-slate-400">
          This dashboard and all <span className="font-mono text-slate-300">/api/admin/**</span> endpoints are strictly protected on the backend for <strong className="text-amber-300">admin</strong> accounts only.
        </p>
        {!user && (
          <button
            onClick={onOpenAuth}
            className="mt-6 rounded-xl bg-lime-electric px-6 py-2.5 font-display text-sm font-bold text-slate-950 transition hover:bg-lime-glow"
          >
            Sign In as Admin
          </button>
        )}
      </div>
    );
  }

  const selectedMatch = matches.find((m) => m.id === selectedMatchId) || matches[0];

  return (
    <div className="space-y-6">
      {/* Header */}
      <div className="card-surface flex flex-wrap items-center justify-between gap-4 border-amber-500/30 p-5">
        <div>
          <div className="flex items-center gap-2">
            <span className="inline-flex items-center gap-1 rounded-full border border-amber-400/40 bg-amber-400/15 px-2.5 py-0.5 text-[10px] font-bold uppercase tracking-wider text-amber-300">
              <Shield className="h-3 w-3" /> Admin Console
            </span>
            {overview?.system?.status === 'ok' && (
              <span className="inline-flex items-center gap-1 rounded-full border border-lime-electric/40 bg-lime-electric/10 px-2.5 py-0.5 text-[10px] font-semibold text-lime-glow">
                Backend OK
              </span>
            )}
          </div>
          <h1 className="mt-2 font-display text-2xl font-bold text-white">Krikbuzz Live Control Center</h1>
          <p className="text-xs text-slate-400">
            Real-time match operations, user role governance, prediction monitoring, chat moderation, and AI status.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <select
            aria-label="Select match to manage"
            value={selectedMatchId}
            onChange={(e) => {
              setSelectedMatchId(e.target.value);
              if (onSelectMatch) onSelectMatch(e.target.value);
            }}
            className="rounded-xl border border-line bg-canvas px-3 py-2 font-mono text-xs text-white outline-none focus:border-amber-400/60"
          >
            {matches.map((m) => (
              <option key={m.id} value={m.id}>
                {m.id} — {m.teamAShort} vs {m.teamBShort} ({m.status})
              </option>
            ))}
          </select>
          <button
            onClick={() => loadAll(selectedMatchId)}
            disabled={loading || busy}
            className="inline-flex items-center gap-1.5 rounded-xl border border-line bg-surface-elevated px-3.5 py-2 text-xs font-semibold text-slate-200 transition hover:border-lime-electric/50 hover:text-lime-glow disabled:opacity-50"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} /> Refresh
          </button>
        </div>
      </div>

      {/* Sub-navigation */}
      <div className="flex gap-1.5 overflow-x-auto pb-1" role="tablist" aria-label="Admin sections">
        {ADMIN_SECTIONS.map(({ id, label, icon: Icon }) => (
          <button
            key={id}
            role="tab"
            aria-selected={section === id}
            onClick={() => setSection(id)}
            className={`inline-flex shrink-0 items-center gap-2 rounded-xl border px-3.5 py-2 text-xs font-semibold transition ${
              section === id
                ? 'border-amber-400/60 bg-amber-400/15 text-amber-300'
                : 'border-line bg-surface text-slate-400 hover:text-white'
            }`}
          >
            <Icon className="h-3.5 w-3.5" />
            {label}
          </button>
        ))}
      </div>

      {feedback && (
        <div
          role="status"
          aria-live="polite"
          className={`flex items-center gap-2 rounded-xl border px-4 py-3 text-sm ${
            feedback.type === 'success'
              ? 'border-lime-electric/40 bg-lime-electric/10 text-lime-glow'
              : 'border-rose-500/40 bg-rose-500/10 text-rose-300'
          }`}
        >
          {feedback.type === 'success' ? (
            <CheckCircle2 className="h-4 w-4 shrink-0" />
          ) : (
            <AlertCircle className="h-4 w-4 shrink-0" />
          )}
          <span>{feedback.text}</span>
        </div>
      )}

      {loading && !overview ? (
        <div className="card-surface animate-pulse p-10 text-center text-sm text-slate-400">
          Loading admin telemetry from backend...
        </div>
      ) : (
        <>
          {/* === OVERVIEW === */}
          {section === 'overview' && overview && (
            <div className="space-y-6">
              <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
                <StatCard label="Registered Users" value={overview.totalUsers} sub={`${overview.fanCount} fans • ${overview.adminCount} admin`} accent="text-lime-glow" />
                <StatCard label="Matches" value={overview.totalMatches} sub={`${overview.liveMatches} live • ${overview.pausedMatches} paused • ${overview.completedMatches} done`} accent="text-white" />
                <StatCard label="Persisted Balls" value={overview.totalBalls} sub={`${overview.totalInningsSummaries} innings summaries`} accent="text-violet-soft" />
                <StatCard label="Predictions" value={overview.totalPredictions} sub={`${overview.openPredictions} open • ${overview.lockedPredictions} locked • ${overview.evaluatedPredictions} scored`} accent="text-amber-300" />
              </div>

              <div className="grid gap-4 lg:grid-cols-3">
                <div className="card-surface p-5">
                  <h2 className="flex items-center gap-2 font-display text-sm font-bold text-white">
                    <Radio className="h-4 w-4 text-lime-electric" /> Demo Auto-Simulator
                  </h2>
                  <p className="mt-2 font-mono text-xs text-slate-300">
                    State:{' '}
                    <strong className={overview.simulator.running ? 'text-lime-glow' : 'text-amber-300'}>
                      {overview.simulator.enabled ? (overview.simulator.running ? 'RUNNING' : 'PAUSED') : 'DISABLED'}
                    </strong>
                  </p>
                  <p className="mt-1 text-xs text-slate-400">
                    Match ID: <span className="font-mono text-slate-200">{overview.simulator.demoMatchId}</span>{' '}
                    ({overview.simulator.matchStatus || 'UNKNOWN'}) • Interval: {overview.simulator.intervalMs}ms
                  </p>
                  {overview.simulator.enabled && !overview.simulator.running && (
                    <p className="mt-1 text-[11px] text-amber-300/90">
                      Resuming starts both the auto-simulator and the demo match live feed.
                    </p>
                  )}
                  <div className="mt-4 flex gap-2">
                    <button
                      disabled={busy || !overview.simulator.enabled || !overview.simulator.running}
                      onClick={() => runAction(adminApi.pauseSimulator, 'Demo auto-simulator and match paused.')}
                      className="inline-flex items-center gap-1.5 rounded-lg border border-amber-400/40 bg-amber-400/10 px-3 py-1.5 text-xs font-semibold text-amber-300 hover:bg-amber-400/20 disabled:opacity-40"
                    >
                      <Pause className="h-3.5 w-3.5" /> Pause Auto-Sim
                    </button>
                    <button
                      disabled={busy || !overview.simulator.enabled || overview.simulator.running}
                      onClick={() => runAction(adminApi.resumeSimulator, 'Demo auto-simulator and match resumed.')}
                      className="inline-flex items-center gap-1.5 rounded-lg bg-lime-electric px-3 py-1.5 text-xs font-bold text-slate-950 hover:bg-lime-glow disabled:opacity-40"
                    >
                      <Play className="h-3.5 w-3.5" /> Resume Auto-Sim
                    </button>
                  </div>
                </div>

                <div className="card-surface p-5">
                  <h2 className="flex items-center gap-2 font-display text-sm font-bold text-white">
                    <Server className="h-4 w-4 text-violet-soft" /> WebSocket & Redis
                  </h2>
                  <p className="mt-2 font-mono text-xs text-slate-300">
                    Connected clients: <strong className="text-white">{overview.websocket.totalConnectedClients}</strong>
                  </p>
                  <p className="mt-1 font-mono text-xs text-slate-400">
                    Redis Pub/Sub:{' '}
                    <span className={overview.websocket.redisPubSubActive ? 'text-lime-glow' : 'text-slate-300'}>
                      {overview.websocket.redisPubSubActive ? 'ACTIVE' : 'OFF (single-instance)'}
                    </span>
                  </p>
                  <p className="mt-1 truncate font-mono text-[10px] text-slate-500">
                    Instance: {overview.websocket.instanceId}
                  </p>
                </div>

                <div className="card-surface p-5">
                  <h2 className="flex items-center gap-2 font-display text-sm font-bold text-white">
                    <Cpu className="h-4 w-4 text-sky-400" /> System Health
                  </h2>
                  <p className="mt-2 font-mono text-xs text-slate-300">
                    Java <strong className="text-white">{overview.system.javaVersion}</strong> • Uptime {overview.system.uptimeSeconds}s
                  </p>
                  <p className="mt-1 font-mono text-xs text-slate-400">
                    JVM Heap: {overview.system.memoryUsedMb} MB / {overview.system.memoryMaxMb} MB
                  </p>
                  <p className="mt-1 font-mono text-xs text-slate-400">
                    AI Mode:{' '}
                    <span className={overview.ai.configured ? 'text-lime-glow' : 'text-amber-300'}>
                      {overview.ai.activeProvider} ({overview.ai.fallbackActive ? 'fallback' : 'live LLM'})
                    </span>
                  </p>
                </div>
              </div>
            </div>
          )}

          {/* === MATCHES & SIMULATION === */}
          {section === 'matches' && (
            <div className="space-y-6">
              {selectedMatch && (
                <div className="card-surface p-6">
                  <div className="flex flex-wrap items-start justify-between gap-4">
                    <div>
                      <span className="font-mono text-xs text-violet-soft">ID: {selectedMatch.id} • Cycle {selectedMatch.cycleNumber}</span>
                      <h2 className="mt-1 font-display text-xl font-bold text-white">{selectedMatch.title}</h2>
                      <p className="text-xs text-slate-400">{selectedMatch.venue} • {selectedMatch.format} ({selectedMatch.totalOvers} ov)</p>
                      <p className="mt-2 font-mono text-2xl font-bold text-lime-glow tabular-nums">
                        {selectedMatch.battingTeam} {selectedMatch.runs}/{selectedMatch.wickets} ({selectedMatch.overs} ov)
                      </p>
                    </div>
                    <span className={`rounded-full border px-3 py-1 text-xs font-bold ${
                      selectedMatch.status === 'LIVE'
                        ? 'border-lime-electric/40 bg-lime-electric/10 text-lime-glow'
                        : selectedMatch.status === 'PAUSED'
                        ? 'border-amber-400/40 bg-amber-400/10 text-amber-300'
                        : 'border-slate-500/40 bg-slate-700/30 text-slate-200'
                    }`}>
                      {selectedMatch.status}
                    </span>
                  </div>

                  <div className="mt-5 flex flex-wrap gap-2">
                    <button
                      disabled={busy}
                      onClick={() => runAction(() => matchApi.simulate(selectedMatch.id, 1), `Simulated +1 ball for '${selectedMatch.id}'.`)}
                      className="inline-flex items-center gap-1.5 rounded-xl bg-lime-electric px-4 py-2 text-xs font-bold text-slate-950 hover:bg-lime-glow disabled:opacity-50"
                    >
                      <Play className="h-3.5 w-3.5" /> Simulate +1 Ball
                    </button>
                    <button
                      disabled={busy}
                      onClick={() => runAction(() => matchApi.simulate(selectedMatch.id, 6), `Simulated +1 over (6 balls) for '${selectedMatch.id}'.`)}
                      className="inline-flex items-center gap-1.5 rounded-xl border border-lime-electric/40 bg-lime-electric/10 px-4 py-2 text-xs font-bold text-lime-glow hover:bg-lime-electric/20 disabled:opacity-50"
                    >
                      <FastForward className="h-3.5 w-3.5" /> Simulate +6 Balls
                    </button>
                    <button
                      disabled={busy || selectedMatch.status === 'PAUSED'}
                      onClick={() => runAction(() => adminApi.updateMatchStatus(selectedMatch.id, { status: 'PAUSED' }), `Paused '${selectedMatch.id}'.`)}
                      className="inline-flex items-center gap-1.5 rounded-xl border border-amber-400/40 bg-amber-400/10 px-3.5 py-2 text-xs font-semibold text-amber-300 hover:bg-amber-400/20 disabled:opacity-40"
                    >
                      <Pause className="h-3.5 w-3.5" /> Pause Match
                    </button>
                    <button
                      disabled={busy || selectedMatch.status === 'LIVE'}
                      onClick={() => runAction(() => adminApi.updateMatchStatus(selectedMatch.id, { status: 'LIVE' }), `Resumed '${selectedMatch.id}'.`)}
                      className="inline-flex items-center gap-1.5 rounded-xl border border-sky-400/40 bg-sky-400/10 px-3.5 py-2 text-xs font-semibold text-sky-300 hover:bg-sky-400/20 disabled:opacity-40"
                    >
                      <Play className="h-3.5 w-3.5" /> Resume Match
                    </button>
                    <button
                      disabled={busy || selectedMatch.currentInnings >= 2 || selectedMatch.status === 'COMPLETED'}
                      onClick={() => runAction(() => adminApi.advanceInnings(selectedMatch.id), `Advanced '${selectedMatch.id}' to Innings 2 and queued Innings 1 summary.`)}
                      className="inline-flex items-center gap-1.5 rounded-xl border border-violet-subtle/50 bg-violet-subtle/15 px-3.5 py-2 text-xs font-semibold text-violet-soft hover:bg-violet-subtle/25 disabled:opacity-40"
                    >
                      Start Innings 2
                    </button>
                    <button
                      disabled={busy || selectedMatch.status === 'COMPLETED'}
                      onClick={() => runAction(() => adminApi.updateMatchStatus(selectedMatch.id, { status: 'COMPLETED' }), `Marked '${selectedMatch.id}' as COMPLETED.`)}
                      className="inline-flex items-center gap-1.5 rounded-xl border border-rose-500/40 bg-rose-500/10 px-3.5 py-2 text-xs font-semibold text-rose-300 hover:bg-rose-500/20 disabled:opacity-40"
                    >
                      Complete Match
                    </button>
                    <button
                      onClick={() => setEditing((v) => !v)}
                      className="inline-flex items-center gap-1.5 rounded-xl border border-line bg-canvas px-3.5 py-2 text-xs font-semibold text-slate-300 hover:text-white"
                    >
                      <Edit3 className="h-3.5 w-3.5" /> Edit Details
                    </button>
                  </div>

                  {editing && (
                    <form onSubmit={handleUpdateMatch} className="mt-5 grid gap-3 border-t border-line pt-4 sm:grid-cols-2">
                      <input
                        aria-label="Match title"
                        value={editForm.title}
                        onChange={(e) => setEditForm({ ...editForm, title: e.target.value })}
                        placeholder="Match title"
                        className="rounded-xl border border-line bg-canvas px-3 py-2 text-sm text-white"
                      />
                      <input
                        aria-label="Venue"
                        value={editForm.venue}
                        onChange={(e) => setEditForm({ ...editForm, venue: e.target.value })}
                        placeholder="Venue"
                        className="rounded-xl border border-line bg-canvas px-3 py-2 text-sm text-white"
                      />
                      <input
                        aria-label="Total overs"
                        type="number"
                        min={1}
                        max={50}
                        value={editForm.totalOvers}
                        onChange={(e) => setEditForm({ ...editForm, totalOvers: e.target.value })}
                        className="rounded-xl border border-line bg-canvas px-3 py-2 font-mono text-sm text-white"
                      />
                      <input
                        aria-label="Toss info"
                        value={editForm.tossInfo}
                        onChange={(e) => setEditForm({ ...editForm, tossInfo: e.target.value })}
                        placeholder="Toss info"
                        className="rounded-xl border border-line bg-canvas px-3 py-2 text-sm text-white"
                      />
                      <div className="flex gap-2 sm:col-span-2">
                        <button type="submit" disabled={busy} className="rounded-xl bg-lime-electric px-4 py-2 text-xs font-bold text-slate-950">
                          Save Changes
                        </button>
                        <button type="button" onClick={() => setEditing(false)} className="rounded-xl border border-line px-4 py-2 text-xs text-slate-300">
                          Cancel
                        </button>
                      </div>
                    </form>
                  )}
                </div>
              )}

              {/* Create Match */}
              <div className="card-surface p-6">
                <div className="flex items-center justify-between">
                  <h2 className="font-display text-base font-bold text-white">All Matches ({matches.length})</h2>
                  <button
                    onClick={() => setShowCreate((v) => !v)}
                    className="inline-flex items-center gap-1.5 rounded-xl bg-violet-subtle px-3.5 py-2 text-xs font-bold text-white hover:bg-violet-soft hover:text-slate-950"
                  >
                    <Plus className="h-3.5 w-3.5" /> Create Match
                  </button>
                </div>

                {showCreate && (
                  <form onSubmit={handleCreateMatch} className="mt-4 grid gap-3 rounded-xl border border-line bg-canvas p-4 sm:grid-cols-2 lg:grid-cols-3">
                    <input required pattern="[a-zA-Z0-9_-]{2,64}" placeholder="Match ID (e.g. finals-2026)" value={newMatch.id} onChange={(e) => setNewMatch({ ...newMatch, id: e.target.value })} className="rounded-lg border border-line bg-surface px-3 py-2 font-mono text-xs text-white" />
                    <input required placeholder="Match Title" value={newMatch.title} onChange={(e) => setNewMatch({ ...newMatch, title: e.target.value })} className="rounded-lg border border-line bg-surface px-3 py-2 text-xs text-white" />
                    <input required placeholder="Venue" value={newMatch.venue} onChange={(e) => setNewMatch({ ...newMatch, venue: e.target.value })} className="rounded-lg border border-line bg-surface px-3 py-2 text-xs text-white" />
                    <input required placeholder="Team A Name" value={newMatch.teamA} onChange={(e) => setNewMatch({ ...newMatch, teamA: e.target.value })} className="rounded-lg border border-line bg-surface px-3 py-2 text-xs text-white" />
                    <input required placeholder="Team A Code (e.g. CSK)" maxLength={12} value={newMatch.teamAShort} onChange={(e) => setNewMatch({ ...newMatch, teamAShort: e.target.value })} className="rounded-lg border border-line bg-surface px-3 py-2 font-mono text-xs text-white" />
                    <input required placeholder="Team B Name" value={newMatch.teamB} onChange={(e) => setNewMatch({ ...newMatch, teamB: e.target.value })} className="rounded-lg border border-line bg-surface px-3 py-2 text-xs text-white" />
                    <input required placeholder="Team B Code (e.g. MI)" maxLength={12} value={newMatch.teamBShort} onChange={(e) => setNewMatch({ ...newMatch, teamBShort: e.target.value })} className="rounded-lg border border-line bg-surface px-3 py-2 font-mono text-xs text-white" />
                    <input type="number" min={1} max={50} placeholder="Overs" value={newMatch.totalOvers} onChange={(e) => setNewMatch({ ...newMatch, totalOvers: e.target.value })} className="rounded-lg border border-line bg-surface px-3 py-2 font-mono text-xs text-white" />
                    <input placeholder="Format (T20 / ODI / T10)" value={newMatch.format} onChange={(e) => setNewMatch({ ...newMatch, format: e.target.value })} className="rounded-lg border border-line bg-surface px-3 py-2 font-mono text-xs text-white" />
                    <div className="flex gap-2 sm:col-span-2 lg:col-span-3">
                      <button type="submit" disabled={busy} className="rounded-lg bg-lime-electric px-4 py-2 text-xs font-bold text-slate-950">Create & Start</button>
                      <button type="button" onClick={() => setShowCreate(false)} className="rounded-lg border border-line px-4 py-2 text-xs text-slate-400">Cancel</button>
                    </div>
                  </form>
                )}

                <div className="mt-4 overflow-x-auto">
                  <table className="w-full text-left text-xs">
                    <thead>
                      <tr className="border-b border-line uppercase tracking-wider text-slate-400">
                        <th className="py-2 pr-3">ID</th>
                        <th className="py-2 pr-3">Fixture</th>
                        <th className="py-2 pr-3">Score</th>
                        <th className="py-2 pr-3">Status</th>
                        <th className="py-2 text-right">Action</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-line/60">
                      {matches.map((m) => (
                        <tr key={m.id}>
                          <td className="py-3 pr-3 font-mono text-lime-glow">{m.id}</td>
                          <td className="py-3 pr-3 font-medium text-white">{m.title}</td>
                          <td className="py-3 pr-3 font-mono text-slate-300 tabular-nums">{m.runs}/{m.wickets} ({m.overs})</td>
                          <td className="py-3 pr-3 font-mono text-slate-300">{m.status}</td>
                          <td className="py-3 text-right">
                            <button onClick={() => setSelectedMatchId(m.id)} className="rounded-lg border border-line px-2.5 py-1 text-[11px] text-slate-200 hover:border-amber-400/50 hover:text-amber-300">
                              Manage
                            </button>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>
            </div>
          )}

          {/* === USERS & ROLES === */}
          {section === 'users' && (
            <div className="card-surface p-6">
              <h2 className="font-display text-lg font-bold text-white">Registered Users ({users.length})</h2>
              <p className="mt-1 text-xs text-slate-400">Passwords are BCrypt-hashed and never returned by the API. Self-demotion is blocked on the backend.</p>
              <div className="mt-4 overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead>
                    <tr className="border-b border-line uppercase tracking-wider text-slate-400">
                      <th className="py-2.5 pr-3">User</th>
                      <th className="py-2.5 pr-3">Role</th>
                      <th className="py-2.5 pr-3 text-right">Predictions</th>
                      <th className="py-2.5 pr-3 text-right">Points</th>
                      <th className="py-2.5 pr-3 text-right">Chats</th>
                      <th className="py-2.5 text-right">Role Action</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-line/60">
                    {users.map((u) => {
                      const isSelf = u.id === user.id;
                      const nextRole = u.role === 'admin' ? 'fan' : 'admin';
                      return (
                        <tr key={u.id}>
                          <td className="py-3 pr-3">
                            <p className="font-semibold text-white">{u.name} {isSelf && <span className="text-[10px] text-lime-glow">(YOU)</span>}</p>
                            <p className="text-[11px] text-slate-400">{u.email}</p>
                          </td>
                          <td className="py-3 pr-3">
                            <span className={`rounded-full border px-2 py-0.5 text-[10px] font-bold uppercase ${
                              u.role === 'admin'
                                ? 'border-amber-400/50 bg-amber-400/15 text-amber-300'
                                : 'border-lime-electric/40 bg-lime-electric/10 text-lime-glow'
                            }`}>
                              {u.role}
                            </span>
                          </td>
                          <td className="py-3 pr-3 text-right font-mono text-slate-200">{u.predictionCount}</td>
                          <td className="py-3 pr-3 text-right font-mono font-bold text-lime-glow">{u.totalPoints}</td>
                          <td className="py-3 pr-3 text-right font-mono text-slate-300">{u.chatMessageCount}</td>
                          <td className="py-3 text-right">
                            <button
                              disabled={busy || isSelf}
                              onClick={() => runAction(() => adminApi.updateUserRole(u.id, nextRole), `Updated ${u.email} to role '${nextRole}'.`)}
                              className="rounded-lg border border-line px-2.5 py-1 text-[11px] font-medium text-slate-200 hover:border-amber-400/50 hover:text-amber-300 disabled:cursor-not-allowed disabled:opacity-35"
                            >
                              {isSelf ? 'Current Admin' : `Make ${nextRole}`}
                            </button>
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            </div>
          )}

          {/* === PREDICTIONS & LEADERBOARD === */}
          {section === 'predictions' && (
            <div className="grid gap-6 lg:grid-cols-12">
              <div className="card-surface p-6 lg:col-span-7">
                <h2 className="font-display text-base font-bold text-white">Recent Predictions — {selectedMatchId}</h2>
                {predictions.length === 0 ? (
                  <p className="mt-4 text-sm text-slate-400">No predictions submitted for this match yet.</p>
                ) : (
                  <div className="mt-4 overflow-x-auto">
                    <table className="w-full text-left text-xs">
                      <thead>
                        <tr className="border-b border-line uppercase tracking-wider text-slate-400">
                          <th className="py-2 pr-2">Fan</th>
                          <th className="py-2 pr-2">Over</th>
                          <th className="py-2 pr-2">Pick</th>
                          <th className="py-2 pr-2">Status</th>
                          <th className="py-2 text-right">Pts</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-line/60">
                        {predictions.map((p) => (
                          <tr key={p.id}>
                            <td className="py-2.5 pr-2 font-medium text-white">{p.userName}</td>
                            <td className="py-2.5 pr-2 font-mono text-slate-300">C{p.cycleNumber} I{p.innings}.{p.over}</td>
                            <td className="py-2.5 pr-2 font-mono text-lime-glow">{p.bucket}</td>
                            <td className="py-2.5 pr-2 font-mono text-[11px] text-slate-300">{p.status}</td>
                            <td className="py-2.5 text-right font-mono font-bold text-white">{p.pointsAwarded ?? '—'}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>

              <div className="card-surface p-6 lg:col-span-5">
                <h2 className="flex items-center gap-2 font-display text-base font-bold text-white">
                  <Trophy className="h-4 w-4 text-lime-electric" /> Leaderboard Snapshot
                </h2>
                {leaderboard.length === 0 ? (
                  <p className="mt-4 text-sm text-slate-400">No scored predictions yet.</p>
                ) : (
                  <div className="mt-4 space-y-2">
                    {leaderboard.slice(0, 10).map((e) => (
                      <div key={e.userId} className="flex items-center justify-between rounded-xl border border-line bg-canvas px-3.5 py-2.5 text-xs">
                        <div>
                          <span className="mr-2 font-mono font-bold text-slate-400">#{e.rank}</span>
                          <span className="font-semibold text-white">{e.name}</span>
                        </div>
                        <span className="font-mono font-bold text-lime-glow">{e.totalPoints} pts ({e.accuracy}%)</span>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>
          )}

          {/* === CHAT MODERATION === */}
          {section === 'chat' && (
            <div className="card-surface p-6">
              <h2 className="font-display text-lg font-bold text-white">Fan Chat Monitor & Moderation ({chatList.length})</h2>
              <p className="mt-1 text-xs text-slate-400">Deleting a message removes it from MySQL and broadcasts <span className="font-mono text-slate-300">chat_deleted</span> over WebSocket to all connected fans.</p>
              {chatList.length === 0 ? (
                <p className="mt-6 text-sm text-slate-400">No persisted chat messages yet.</p>
              ) : (
                <div className="mt-4 space-y-2.5">
                  {chatList.map((m) => (
                    <div key={m.id} className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-line bg-canvas px-4 py-3">
                      <div className="min-w-0 flex-1">
                        <div className="flex flex-wrap items-center gap-2 text-[11px]">
                          <span className="font-semibold text-violet-soft">{m.userName}</span>
                          <span className="rounded bg-surface-elevated px-1.5 py-0.5 font-mono text-slate-400">{m.matchId}</span>
                          <span className="rounded border border-lime-electric/30 bg-lime-electric/10 px-1.5 py-0.5 font-mono text-[10px] text-lime-glow">
                            {m.moderationStatus} • {m.moderationProvider}
                          </span>
                          <span className="font-mono text-slate-500">{formatTimeShort(m.createdAt)}</span>
                        </div>
                        <p className="mt-1 break-words text-sm text-slate-100">{m.text}</p>
                      </div>
                      <button
                        disabled={busy}
                        onClick={() => runAction(() => adminApi.deleteChatMessage(m.id), `Deleted message #${m.id} from database and live chat.`)}
                        aria-label={`Delete message ${m.id}`}
                        className="inline-flex items-center gap-1 rounded-lg border border-rose-500/40 bg-rose-500/10 px-3 py-1.5 text-xs font-semibold text-rose-300 hover:bg-rose-500/20 disabled:opacity-40"
                      >
                        <Trash2 className="h-3.5 w-3.5" /> Remove
                      </button>
                    </div>
                  ))}
                </div>
              )}
            </div>
          )}

          {/* === AI STATUS & SUMMARIES === */}
          {section === 'ai' && overview && (
            <div className="space-y-6">
              <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
                <StatCard label="AI Provider" value={overview.ai.activeProvider} sub={overview.ai.configured ? `Model: ${overview.ai.model}` : 'Deterministic fallback active'} accent={overview.ai.configured ? 'text-lime-glow' : 'text-amber-300'} />
                <StatCard label="LLM Commentary" value={overview.ai.totalAiCommentaries} sub="Async verified lines" accent="text-violet-soft" />
                <StatCard label="Fallback Commentary" value={overview.ai.totalFallbackCommentaries} sub="Rule-grounded lines" accent="text-white" />
                <StatCard label="Innings Summaries" value={overview.ai.totalInningsSummaries} sub="3-highlight G2 records" accent="text-sky-300" />
              </div>

              <div className="card-surface p-6">
                <h2 className="font-display text-base font-bold text-white">Persisted Innings Summaries — {selectedMatchId}</h2>
                {summaries.length === 0 ? (
                  <p className="mt-3 text-sm text-slate-400">No innings summaries persisted for this match yet. Complete Innings 1 or use "Start Innings 2" in Matches & Sim.</p>
                ) : (
                  <div className="mt-4 grid gap-4 md:grid-cols-2">
                    {summaries.map((s) => (
                      <div key={s.id} className="rounded-xl border border-line bg-canvas p-4">
                        <div className="flex items-center justify-between gap-2">
                          <p className="font-display text-sm font-bold text-lime-glow">{s.headline}</p>
                          <span className="rounded bg-surface-elevated px-2 py-0.5 font-mono text-[10px] text-slate-300">{s.provider}</span>
                        </div>
                        <ol className="mt-2.5 list-decimal space-y-1 pl-4 text-xs text-slate-200">
                          {(s.highlights || []).map((h, i) => <li key={i}>{h}</li>)}
                        </ol>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>
          )}
        </>
      )}
    </div>
  );
}

function StatCard({ label, value, sub, accent }) {
  return (
    <div className="card-surface p-5">
      <p className="text-[11px] font-semibold uppercase tracking-wider text-slate-400">{label}</p>
      <p className={`mt-2 font-mono text-3xl font-bold tabular-nums ${accent}`}>{value}</p>
      <p className="mt-1 text-xs text-slate-400">{sub}</p>
    </div>
  );
}
