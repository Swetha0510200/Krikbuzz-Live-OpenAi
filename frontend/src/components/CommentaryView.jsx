import React, { useMemo, useState } from 'react';
import { History, Sparkles } from 'lucide-react';
import {
  getBallChipStyle,
  getBallShortLabel,
  formatTimeShort,
  filterBallsByCycle,
} from '../utils/formatters';

export default function CommentaryView({ balls, match, onLoadHistory, historyLoading = false }) {
  const [filter, setFilter] = useState('all');
  const [cycleScope, setCycleScope] = useState('current'); // 'current' | 'all'

  const scopedBalls = useMemo(
    () => filterBallsByCycle(balls, match, cycleScope),
    [balls, match, cycleScope]
  );

  const filtered = useMemo(() => {
    const rev = [...scopedBalls].reverse();
    switch (filter) {
      case 'boundaries':
        return rev.filter((b) => b.boundaryType === 'FOUR' || b.boundaryType === 'SIX');
      case 'wickets':
        return rev.filter((b) => b.wicket);
      case 'extras':
        return rev.filter((b) => b.extraType && b.extraType !== 'NONE');
      default:
        return rev;
    }
  }, [scopedBalls, filter]);

  function handleSelectAllCycles() {
    setCycleScope('all');
    if (onLoadHistory) {
      onLoadHistory();
    }
  }

  const filters = [
    { id: 'all', label: `All (${scopedBalls.length})` },
    { id: 'boundaries', label: 'Boundaries' },
    { id: 'wickets', label: 'Wickets' },
    { id: 'extras', label: 'Extras' },
  ];

  return (
    <div className="space-y-5">
      <div className="card-surface flex flex-col gap-4 p-5">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="font-display text-xl font-bold text-white">Ball-by-Ball Commentary</h1>
            <p className="mt-1 text-sm text-slate-400">
              {cycleScope === 'all'
                ? 'Showing deliveries across all persisted match cycles (latest 500+).'
                : `Showing current live cycle deliveries${match ? ` (Cycle ${match.cycleNumber}, Innings ${match.currentInnings})` : ''}.`}
            </p>
          </div>

          <div className="flex items-center gap-1 rounded-xl border border-line bg-canvas p-1" role="group" aria-label="Cycle scope">
            <button
              type="button"
              aria-pressed={cycleScope === 'current'}
              onClick={() => setCycleScope('current')}
              className={`rounded-lg px-3 py-1.5 text-xs font-semibold transition ${
                cycleScope === 'current'
                  ? 'bg-lime-electric/20 text-lime-glow ring-1 ring-lime-electric/40'
                  : 'text-slate-400 hover:text-white'
              }`}
            >
              {match ? `Cycle ${match.cycleNumber} (Live)` : 'Current Cycle'}
            </button>
            <button
              type="button"
              aria-pressed={cycleScope === 'all'}
              onClick={handleSelectAllCycles}
              className={`inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-semibold transition ${
                cycleScope === 'all'
                  ? 'bg-violet-subtle/20 text-violet-soft ring-1 ring-violet-subtle/40'
                  : 'text-slate-400 hover:text-white'
              }`}
            >
              <History className="h-3.5 w-3.5" />
              {historyLoading ? 'Loading…' : 'All Cycles'}
            </button>
          </div>
        </div>

        <div className="flex flex-wrap gap-2">
          {filters.map((f) => (
            <button
              key={f.id}
              onClick={() => setFilter(f.id)}
              aria-pressed={filter === f.id}
              className={`rounded-full border px-3.5 py-1.5 text-xs font-semibold transition ${
                filter === f.id
                  ? 'border-lime-electric bg-lime-electric/15 text-lime-glow'
                  : 'border-line bg-canvas text-slate-400 hover:text-white'
              }`}
            >
              {f.label}
            </button>
          ))}
        </div>
      </div>

      <div className="space-y-3">
        {filtered.length === 0 ? (
          <div className="card-surface p-10 text-center text-sm text-slate-400">
            {cycleScope === 'current' && balls.length > 0
              ? 'No deliveries recorded in the current cycle yet. Switch to All Cycles to browse earlier history.'
              : 'No deliveries match this filter yet. Live updates will appear here automatically.'}
          </div>
        ) : (
          filtered.map((b) => {
            const isHistorical = match && b.cycleNumber !== match.cycleNumber;
            return (
              <article
                key={b.seq}
                className={`card-surface flex items-start gap-4 p-4 transition hover:border-line/90 hover:bg-surface-elevated/60 ${
                  isHistorical ? 'opacity-85' : ''
                }`}
              >
                <div className="flex shrink-0 flex-col items-center gap-1.5">
                  <div
                    className={`flex h-11 w-11 items-center justify-center rounded-xl border font-mono text-sm font-bold ${getBallChipStyle(b)}`}
                  >
                    {getBallShortLabel(b)}
                  </div>
                  <span className="font-mono text-[10px] text-slate-500">#{b.seq}</span>
                </div>

                <div className="min-w-0 flex-1">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex flex-wrap items-center gap-2 text-xs">
                      <span
                        className={`rounded-md border px-1.5 py-0.5 font-mono text-[10px] font-bold ${
                          isHistorical
                            ? 'border-slate-600 bg-slate-800/80 text-slate-300'
                            : 'border-lime-electric/40 bg-lime-electric/10 text-lime-glow'
                        }`}
                      >
                        C{b.cycleNumber}
                      </span>
                      <span className="font-mono font-semibold text-white">
                        Inn {b.innings} • Ov {b.ballLabel}
                      </span>
                      <span className="font-mono text-slate-400 tabular-nums">
                        Score {b.scoreRuns}/{b.scoreWickets} ({b.scoreOvers})
                      </span>
                      {b.battingTeam && (
                        <span className="hidden text-[11px] text-slate-500 sm:inline">
                          {b.battingTeam}
                        </span>
                      )}
                      {isHistorical && (
                        <span className="rounded-full border border-slate-600/80 bg-slate-800/70 px-2 py-0.5 text-[10px] font-medium text-slate-300">
                          History
                        </span>
                      )}
                      {b.aiCommentaryStatus === 'AI' && (
                        <span className="inline-flex items-center gap-1 rounded-full border border-violet-subtle/40 bg-violet-subtle/15 px-2 py-0.5 text-[10px] font-semibold text-violet-soft">
                          <Sparkles className="h-3 w-3" /> KRIK AI
                        </span>
                      )}
                    </div>
                    <span className="font-mono text-[11px] text-slate-500">{formatTimeShort(b.createdAt)}</span>
                  </div>
                  <p className="mt-1.5 text-sm leading-relaxed text-slate-200">{b.commentary}</p>
                </div>
              </article>
            );
          })
        )}
      </div>
    </div>
  );
}
