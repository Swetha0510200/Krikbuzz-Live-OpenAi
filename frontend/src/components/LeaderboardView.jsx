import React from 'react';
import { Trophy, Flame, Target, Award } from 'lucide-react';
import { useAuth } from '../context/AuthContext';

export default function LeaderboardView({ leaderboard }) {
  const { user } = useAuth();
  const top3 = leaderboard.slice(0, 3);

  return (
    <div className="space-y-6">
      <div className="card-surface p-6">
        <h1 className="flex items-center gap-2 font-display text-xl font-bold text-white">
          <Trophy className="h-5 w-5 text-lime-electric" />
          Live Prediction Leaderboard
        </h1>
        <p className="mt-1 text-sm text-slate-400">
          Rankings computed purely from persisted prediction results stored in MySQL. Zero fabricated entries.
        </p>
      </div>

      {leaderboard.length === 0 ? (
        <div className="card-surface p-12 text-center">
          <Award className="mx-auto h-10 w-10 text-slate-600" />
          <p className="mt-3 font-display text-base font-semibold text-slate-200">No evaluated predictions yet</p>
          <p className="mt-1 text-sm text-slate-400">
            Predict an upcoming over before it starts to claim the #1 spot when the over finishes!
          </p>
        </div>
      ) : (
        <>
          <div className="grid gap-4 md:grid-cols-3">
            {top3.map((entry, idx) => {
              const accent =
                idx === 0
                  ? 'border-lime-electric/50 bg-lime-electric/10'
                  : idx === 1
                  ? 'border-violet-subtle/50 bg-violet-subtle/10'
                  : 'border-sky-500/40 bg-sky-500/10';
              return (
                <div key={entry.userId} className={`rounded-2xl border p-5 ${accent}`}>
                  <div className="flex items-center justify-between">
                    <span className="font-mono text-xs font-bold uppercase tracking-wider text-slate-300">
                      Rank #{entry.rank}
                    </span>
                    <span className="inline-flex items-center gap-1 rounded-full bg-canvas/60 px-2.5 py-0.5 text-xs font-semibold text-amber-300">
                      <Flame className="h-3.5 w-3.5" /> {entry.currentStreak}
                    </span>
                  </div>
                  <p className="mt-3 font-display text-lg font-bold text-white">{entry.name}</p>
                  <p className="mt-1 font-mono text-3xl font-bold text-lime-glow tabular-nums">
                    {entry.totalPoints} <span className="text-sm font-medium text-slate-300">pts</span>
                  </p>
                  <p className="mt-2 text-xs text-slate-300">
                    {entry.exactHits} exact • {entry.closeHits} close • {entry.accuracy}% accuracy
                  </p>
                </div>
              );
            })}
          </div>

          <div className="card-surface overflow-hidden p-5">
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <caption className="sr-only">Live prediction leaderboard rankings</caption>
                <thead>
                  <tr className="border-b border-line text-xs uppercase tracking-wider text-slate-400">
                    <th className="py-3 pr-4">Rank</th>
                    <th className="py-3 pr-4">Fan</th>
                    <th className="py-3 pr-4 text-right">Points</th>
                    <th className="py-3 pr-4 text-right">Exact</th>
                    <th className="py-3 pr-4 text-right">Close</th>
                    <th className="py-3 pr-4 text-right">Accuracy</th>
                    <th className="py-3 text-right">Streak / Best</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-line/60">
                  {leaderboard.map((e, idx) => {
                    const isMe = user?.id === e.userId;
                    const isTied =
                      (idx > 0 && leaderboard[idx - 1].rank === e.rank) ||
                      (idx < leaderboard.length - 1 && leaderboard[idx + 1].rank === e.rank);
                    return (
                      <tr key={e.userId} className={isMe ? 'bg-lime-electric/5' : ''}>
                        <td className="py-3.5 pr-4 font-mono font-bold text-slate-200">
                          #{e.rank}
                          {isTied && (
                            <span className="ml-1.5 rounded bg-violet-subtle/20 px-1 py-0.5 text-[9px] font-bold text-violet-soft">
                              TIE
                            </span>
                          )}
                        </td>
                        <td className="py-3.5 pr-4 font-medium text-white">
                          {e.name}{' '}
                          {isMe && (
                            <span className="ml-1.5 rounded bg-lime-electric/20 px-1.5 py-0.5 text-[10px] font-bold text-lime-glow">
                              YOU
                            </span>
                          )}
                        </td>
                        <td className="py-3.5 pr-4 text-right font-mono font-bold text-lime-glow tabular-nums">
                          {e.totalPoints}
                        </td>
                        <td className="py-3.5 pr-4 text-right font-mono text-slate-200 tabular-nums">
                          {e.exactHits}
                        </td>
                        <td className="py-3.5 pr-4 text-right font-mono text-slate-400 tabular-nums">
                          {e.closeHits}
                        </td>
                        <td className="py-3.5 pr-4 text-right font-mono text-violet-soft tabular-nums">
                          <span className="inline-flex items-center gap-1">
                            <Target className="h-3 w-3" />
                            {e.accuracy}%
                          </span>
                        </td>
                        <td className="py-3.5 text-right font-mono text-amber-300 tabular-nums">
                          {e.currentStreak} / {e.bestStreak}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>
        </>
      )}
    </div>
  );
}
