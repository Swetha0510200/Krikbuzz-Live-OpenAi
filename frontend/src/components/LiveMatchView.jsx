import React from 'react';
import { Activity, MapPin, PauseCircle, RefreshCw, Trophy, Zap } from 'lucide-react';
import { getAiProviderMeta, getBallChipStyle, getBallShortLabel, getMatchStatusBadgeMeta } from '../utils/formatters';

export default function LiveMatchView({ match, balls, analytics, summaries = [], usingOfflineSnapshot = false, lastEventPulse, onNavigate, onSimulateReconnect }) {
  if (!match) {
    return (
      <div className="card-surface animate-pulse p-8">
        <div className="h-6 w-48 rounded bg-surface-elevated" />
        <div className="mt-4 h-14 w-72 rounded bg-surface-elevated" />
      </div>
    );
  }

  const latestBalls = [...balls].filter((b) => b.cycleNumber === match.cycleNumber).slice(-12).reverse();
  const innings1 = match.innings?.find((i) => i.inningsNumber === 1);
  const innings2 = match.innings?.find((i) => i.inningsNumber === 2);
  const statusBadge = getMatchStatusBadgeMeta(match.status);
  const isPaused = match.status === 'PAUSED';

  return (
    <div className="space-y-6">
      {usingOfflineSnapshot && (
        <div role="status" className="rounded-xl border border-amber-400/40 bg-amber-400/10 px-4 py-2.5 text-xs font-medium text-amber-200">
          Showing cached offline scorecard snapshot. Live WebSocket updates will resume automatically when connectivity returns.
        </div>
      )}
      {/* Hero Scoreboard */}
      <section className="relative overflow-hidden rounded-2xl border border-line bg-gradient-to-br from-[#0F182D] via-surface to-[#090F1D] p-5 shadow-card sm:p-7">
        <div className="pointer-events-none absolute -right-20 -top-20 h-64 w-64 rounded-full bg-lime-electric/10 blur-3xl" />
        <div className="pointer-events-none absolute -bottom-24 left-12 h-56 w-56 rounded-full bg-violet-subtle/10 blur-3xl" />

        <div className="relative z-10">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex flex-wrap items-center gap-2">
              <span className={`inline-flex items-center gap-1.5 rounded-full border px-2.5 py-0.5 text-xs font-bold uppercase tracking-wider ${statusBadge.pill}`}>
                <span className={`h-1.5 w-1.5 rounded-full ${statusBadge.dot}`} />
                {statusBadge.label}
              </span>
              <span className="rounded-full border border-line bg-surface-elevated px-2.5 py-0.5 font-mono text-[11px] text-slate-300">
                ID: {match.id}
              </span>
              <span className="rounded-full border border-line bg-surface-elevated px-2.5 py-0.5 text-[11px] text-slate-300">
                {match.format} • Cycle {match.cycleNumber}
              </span>
            </div>
            <span className="inline-flex items-center gap-1.5 text-xs text-slate-400">
              <MapPin className="h-3.5 w-3.5 text-slate-500" />
              {match.venue}
            </span>
          </div>

          <div className="mt-5 grid gap-6 lg:grid-cols-12 lg:items-center">
            <div className="lg:col-span-7">
              <p className="text-xs font-semibold uppercase tracking-[0.18em] text-violet-soft">
                {match.title}
              </p>
              <div className="mt-2 flex flex-wrap items-baseline gap-x-4 gap-y-1">
                <h1 className="font-display text-2xl font-bold text-white sm:text-3xl">
                  {match.battingTeam}
                </h1>
                <span
                  key={`${match.cycleNumber}-${match.runs}-${match.wickets}-${match.overs}`}
                  className={`font-mono text-4xl font-bold tracking-tight text-white tabular-nums sm:text-5xl ${
                    lastEventPulse ? 'score-pop' : ''
                  }`}
                >
                  {match.runs}/{match.wickets}
                </span>
                <span className="font-mono text-lg text-slate-400 tabular-nums">
                  ({match.overs} / {match.totalOvers} ov)
                </span>
              </div>

              <div className="mt-3 flex flex-wrap items-center gap-x-5 gap-y-2 text-sm text-slate-300">
                <span>
                  CRR <strong className="font-mono text-lime-glow tabular-nums">{match.runRate.toFixed(2)}</strong>
                </span>
                {match.currentInnings === 2 && match.targetScore != null && (
                  <>
                    <span>
                      Target <strong className="font-mono text-white tabular-nums">{match.targetScore}</strong>
                    </span>
                    <span>
                      Need <strong className="font-mono text-amber-300 tabular-nums">{match.runsRequired}</strong> off{' '}
                      <strong className="font-mono text-white tabular-nums">{match.ballsRemaining}</strong>
                    </span>
                    {match.requiredRunRate != null && (
                      <span>
                        RRR <strong className="font-mono text-violet-soft tabular-nums">{match.requiredRunRate.toFixed(2)}</strong>
                      </span>
                    )}
                  </>
                )}
              </div>

              {match.status === 'COMPLETED' && match.winner ? (
                <div className="mt-4 inline-flex items-center gap-2 rounded-xl border border-lime-electric/40 bg-lime-electric/10 px-4 py-2 text-sm font-semibold text-lime-glow">
                  <Trophy className="h-4 w-4" />
                  {match.winner === 'Match Tied'
                    ? `Match Tied — ${match.winMargin}`
                    : `${match.winner} won by ${match.winMargin}`}
                  <span className="text-xs font-normal text-slate-300">(next cycle starting shortly)</span>
                </div>
              ) : isPaused ? (
                <div role="status" className="mt-4 inline-flex items-center gap-2 rounded-xl border border-amber-400/40 bg-amber-400/10 px-4 py-2 text-xs font-medium text-amber-200">
                  <PauseCircle className="h-4 w-4 shrink-0 text-amber-300" />
                  <span>Live simulation is paused by admin. Current score and history are preserved until resumed.</span>
                </div>
              ) : (
                <p className="mt-3 text-xs text-slate-400">{match.tossInfo}</p>
              )}
            </div>

            {/* Innings mini scoreboard */}
            <div className="grid gap-3 sm:grid-cols-2 lg:col-span-5 lg:grid-cols-1">
              {[innings1, innings2].filter(Boolean).map((inn) => (
                <div
                  key={inn.inningsNumber}
                  className={`flex items-center justify-between rounded-xl border px-4 py-3 ${
                    inn.inningsNumber === match.currentInnings
                      ? 'border-lime-electric/35 bg-surface-elevated/90'
                      : 'border-line bg-canvas/50'
                  }`}
                >
                  <div>
                    <p className="text-[11px] uppercase tracking-wider text-slate-400">
                      Innings {inn.inningsNumber} {inn.status === 'ACTIVE' ? '• Batting' : ''}
                    </p>
                    <p className="font-display text-sm font-semibold text-white">{inn.battingTeam}</p>
                  </div>
                  <div className="text-right font-mono tabular-nums">
                    <p className="text-lg font-bold text-white">
                      {inn.runs}/{inn.wickets}
                    </p>
                    <p className="text-xs text-slate-400">{inn.overs} ov • 4s:{inn.fours} 6s:{inn.sixes}</p>
                  </div>
                </div>
              ))}
            </div>
          </div>

          {/* On-field players strip */}
          <div className="mt-6 grid gap-3 border-t border-line/80 pt-5 sm:grid-cols-3">
            <div className="rounded-xl border border-line/70 bg-canvas/60 px-4 py-3">
              <p className="text-[11px] font-medium uppercase tracking-wider text-lime-glow">Striker *</p>
              <p className="mt-0.5 font-display text-sm font-semibold text-white">{match.currentStriker || '—'}</p>
            </div>
            <div className="rounded-xl border border-line/70 bg-canvas/60 px-4 py-3">
              <p className="text-[11px] font-medium uppercase tracking-wider text-slate-400">Non-Striker</p>
              <p className="mt-0.5 font-display text-sm font-semibold text-slate-200">{match.currentNonStriker || '—'}</p>
            </div>
            <div className="rounded-xl border border-line/70 bg-canvas/60 px-4 py-3">
              <p className="text-[11px] font-medium uppercase tracking-wider text-violet-soft">Current Bowler</p>
              <p className="mt-0.5 font-display text-sm font-semibold text-white">{match.currentBowler || '—'}</p>
            </div>
          </div>
        </div>
      </section>

      {/* Ball Ticker + Reconnect Recovery Tester */}
      <section className="card-surface p-5">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 className="font-display text-sm font-semibold uppercase tracking-wider text-slate-200">
              Recent Deliveries
            </h2>
            <p className="text-xs text-slate-400">Synced live via WebSocket with monotonic sequence IDs</p>
          </div>
          <div className="flex items-center gap-2">
            <button
              onClick={onSimulateReconnect}
              className="inline-flex items-center gap-1.5 rounded-lg border border-line bg-surface-elevated px-3 py-1.5 text-xs font-medium text-slate-200 transition hover:border-violet-subtle/60 hover:text-violet-soft"
              title="Drop WebSocket to verify automatic reconnect and missed-ball replay"
            >
              <RefreshCw className="h-3.5 w-3.5" /> Test Reconnect Replay
            </button>
            <button
              onClick={() => onNavigate('commentary')}
              className="rounded-lg border border-line bg-canvas px-3 py-1.5 text-xs font-medium text-lime-glow transition hover:border-lime-electric/50"
            >
              Full Feed
            </button>
          </div>
        </div>

        <div className="mt-4 flex flex-wrap gap-2">
          {latestBalls.length === 0 ? (
            <p className="text-sm text-slate-400">Waiting for the opening delivery from the backend simulator...</p>
          ) : (
            latestBalls.map((b) => (
              <div
                key={b.seq}
                className={`flex min-w-[3.1rem] flex-col items-center justify-center rounded-xl border px-2.5 py-2 transition ${getBallChipStyle(b)}`}
              >
                <span className="font-mono text-sm font-bold leading-none">{getBallShortLabel(b)}</span>
                <span className="mt-1 font-mono text-[10px] opacity-75">#{b.seq}</span>
              </div>
            ))
          )}
        </div>
      </section>

      {/* Insights Grid: Top Performers + Momentum / Recap */}
      <div className="grid gap-6 lg:grid-cols-12">
        <div className="card-surface p-5 lg:col-span-7">
          <div className="mb-4 flex items-center justify-between">
            <h2 className="flex items-center gap-2 font-display text-base font-semibold text-white">
              <Activity className="h-4 w-4 text-lime-electric" />
              Match Performers
            </h2>
            <button
              onClick={() => onNavigate('ai')}
              className="text-xs font-medium text-violet-soft transition hover:text-white"
            >
              Open Momentum & AI →
            </button>
          </div>

          <div className="grid gap-4 sm:grid-cols-2">
            <div className="rounded-xl border border-line bg-canvas/60 p-4">
              <p className="text-[11px] font-semibold uppercase tracking-wider text-slate-400">Top Scorer</p>
              {analytics?.topScorer ? (
                <div className="mt-2">
                  <p className="font-display text-lg font-bold text-white">{analytics.topScorer.name}</p>
                  <p className="text-xs text-slate-400">{analytics.topScorer.team}</p>
                  <div className="mt-3 flex items-baseline gap-3 font-mono tabular-nums">
                    <span className="text-2xl font-bold text-lime-glow">{analytics.topScorer.runs}</span>
                    <span className="text-xs text-slate-400">({analytics.topScorer.balls}b)</span>
                    <span className="text-xs text-slate-300">SR {analytics.topScorer.strikeRate}</span>
                  </div>
                  <p className="mt-1 text-xs text-slate-400">
                    4s: {analytics.topScorer.fours} • 6s: {analytics.topScorer.sixes}
                  </p>
                </div>
              ) : (
                <p className="mt-2 text-sm text-slate-500">No batting records yet</p>
              )}
            </div>

            <div className="rounded-xl border border-line bg-canvas/60 p-4">
              <p className="text-[11px] font-semibold uppercase tracking-wider text-slate-400">Leading Bowler</p>
              {analytics?.topBowler ? (
                <div className="mt-2">
                  <p className="font-display text-lg font-bold text-white">{analytics.topBowler.name}</p>
                  <p className="text-xs text-slate-400">{analytics.topBowler.team}</p>
                  <div className="mt-3 flex items-baseline gap-3 font-mono tabular-nums">
                    <span className="text-2xl font-bold text-violet-soft">
                      {analytics.topBowler.wickets}/{analytics.topBowler.runsConceded}
                    </span>
                    <span className="text-xs text-slate-400">({analytics.topBowler.overs} ov)</span>
                  </div>
                  <p className="mt-1 text-xs text-slate-400">Econ {analytics.topBowler.economy}</p>
                </div>
              ) : (
                <p className="mt-2 text-sm text-slate-500">No bowling records yet</p>
              )}
            </div>
          </div>

          {analytics?.recap && (
            <div className="mt-4 rounded-xl border border-line/80 bg-surface-elevated/60 p-4">
              <p className="text-[11px] font-semibold uppercase tracking-wider text-lime-glow">Smart Match Recap</p>
              <p className="mt-1.5 text-sm leading-relaxed text-slate-200">{analytics.recap}</p>
            </div>
          )}
        </div>

        <div className="card-surface flex flex-col justify-between p-5 lg:col-span-5">
          <div>
            <h2 className="flex items-center gap-2 font-display text-base font-semibold text-white">
              <Zap className="h-4 w-4 text-violet-soft" />
              Momentum & Quick Actions
            </h2>
            <div className="mt-3 rounded-xl border border-violet-subtle/30 bg-violet-subtle/10 p-4">
              <p className="text-xs font-semibold uppercase tracking-wider text-violet-soft">
                Momentum: {analytics?.momentumTeam || 'Calculating...'}
              </p>
              <p className="mt-1.5 text-sm text-slate-200">
                {analytics?.momentumSummary || 'Deliveries are streaming in from the simulator.'}
              </p>
            </div>
          </div>

          <div className="mt-5 grid grid-cols-2 gap-3">
            <button
              onClick={() => onNavigate('predictions')}
              className="rounded-xl bg-lime-electric px-4 py-3 text-left transition hover:bg-lime-glow"
            >
              <p className="font-display text-sm font-bold text-slate-950">Predict Over {match.nextPredictableOver}</p>
              <p className="text-[11px] font-medium text-slate-800">Win up to 10 pts</p>
            </button>
            <button
              onClick={() => onNavigate('fanzone')}
              className="rounded-xl border border-line bg-surface-elevated px-4 py-3 text-left transition hover:border-violet-subtle/60"
            >
              <p className="font-display text-sm font-semibold text-white">Live Fan Zone</p>
              <p className="text-[11px] text-slate-400">Moderated real-time chat</p>
            </button>
          </div>
        </div>
      </div>

      {/* Bonus G2: AI Innings Summaries (3 Highlights) */}
      {summaries.length > 0 && (
        <section className="card-surface p-5">
          <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
            <h2 className="font-display text-base font-semibold text-white">
              Innings Summary — 3 Key Highlights
            </h2>
            {(() => {
              const pMeta = getAiProviderMeta(summaries[0].provider);
              return (
                <span className={`rounded-full border px-2.5 py-0.5 font-mono text-[10px] ${pMeta.pill}`}>
                  {pMeta.label}
                </span>
              );
            })()}
          </div>
          <div className="space-y-4">
            {summaries.slice(0, 2).map((s) => (
              <div key={`${s.cycleNumber}-${s.innings}`} className="rounded-xl border border-line bg-canvas/70 p-4">
                <p className="font-display text-sm font-bold text-lime-glow">{s.headline}</p>
                <ul className="mt-2.5 space-y-1.5 text-sm text-slate-200">
                  {(s.highlights || []).map((h, hi) => (
                    <li key={hi} className="flex items-start gap-2">
                      <span className="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-violet-soft" />
                      <span>{h}</span>
                    </li>
                  ))}
                </ul>
              </div>
            ))}
          </div>
        </section>
      )}
    </div>
  );
}
