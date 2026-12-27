import React, { useEffect, useState } from 'react';
import { Target, CheckCircle2, Lock, AlertCircle, Clock } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { extractErrorMessage, matchApi } from '../services/api';

const BUCKETS = [
  { value: '0-5', label: '0–5 Runs', desc: 'Tight bowling over or wicket maiden' },
  { value: '6-10', label: '6–10 Runs', desc: 'Steady T20 rotation & odd boundary' },
  { value: '11+', label: '11+ Runs', desc: 'Big hitting over with multiple boundaries' },
];

export default function PredictionsView({ match, myPredictions, onPredicted, onOpenAuth }) {
  const { user } = useAuth();
  const [innings, setInnings] = useState(match?.currentInnings || 1);
  const [over, setOver] = useState(match?.nextPredictableOver || 2);
  const [bucket, setBucket] = useState('6-10');
  const [submitting, setSubmitting] = useState(false);
  const [feedback, setFeedback] = useState(null);

  useEffect(() => {
    if (match) {
      setInnings(match.currentInnings);
      setOver((prev) => (prev < match.nextPredictableOver ? match.nextPredictableOver : prev));
    }
  }, [match?.currentInnings, match?.nextPredictableOver]);

  async function handleSubmit(e) {
    e.preventDefault();
    if (!user) {
      onOpenAuth();
      return;
    }
    setSubmitting(true);
    setFeedback(null);
    try {
      const created = await matchApi.submitPrediction(match.id, {
        innings: Number(innings),
        over: Number(over),
        bucket,
      });
      setFeedback({
        type: 'success',
        text: `Locked in! Predicted ${created.bucket} runs for Innings ${created.innings}, Over ${created.over}.`,
      });
      await onPredicted();
      setOver((o) => Math.min(match.totalOvers, Number(o) + 1));
    } catch (err) {
      setFeedback({
        type: 'error',
        text: extractErrorMessage(err, 'Could not submit prediction.'),
      });
    } finally {
      setSubmitting(false);
    }
  }

  const evaluated = myPredictions.filter((p) => p.status === 'EVALUATED');
  const totalPoints = evaluated.reduce((sum, p) => sum + (p.pointsAwarded || 0), 0);
  const exactHits = evaluated.filter((p) => p.exactHit).length;
  const accuracy = evaluated.length ? ((exactHits / evaluated.length) * 100).toFixed(1) : '0.0';
  const ballsBowledInCurrentOver = match?.overs ? Number((String(match.overs).split('.')[1]) || 0) : 0;
  const ballsUntilNextLock = match ? Math.max(0, 6 - ballsBowledInCurrentOver) : 0;

  return (
    <div className="space-y-6">
      <div className="grid gap-6 lg:grid-cols-12">
        {/* Submission card */}
        <div className="card-surface p-6 lg:col-span-7">
          <div className="flex items-start justify-between gap-4">
            <div>
              <h1 className="flex items-center gap-2 font-display text-xl font-bold text-white">
                <Target className="h-5 w-5 text-lime-electric" />
                Over-by-Over Predictions
              </h1>
              <p className="mt-1 text-sm text-slate-400">
                Predict total runs before an over starts. Predictions lock the instant its first ball is bowled.
              </p>
            </div>
            {match && (
              <div className="flex shrink-0 flex-col items-end gap-1">
                <span className="rounded-full border border-lime-electric/40 bg-lime-electric/10 px-3 py-1 font-mono text-xs font-semibold text-lime-glow">
                  Next Open: Ov {match.nextPredictableOver}
                </span>
                <span className="font-mono text-[11px] text-slate-400">
                  {ballsBowledInCurrentOver === 0
                    ? 'Window open now'
                    : `Locks in ${ballsUntilNextLock} legal ball${ballsUntilNextLock === 1 ? '' : 's'}`}
                </span>
              </div>
            )}
          </div>

          {feedback && (
            <div
              role="status"
              aria-live="polite"
              className={`mt-4 flex items-start gap-2 rounded-xl border p-3 text-sm ${
                feedback.type === 'success'
                  ? 'border-lime-electric/40 bg-lime-electric/10 text-lime-glow'
                  : 'border-rose-500/40 bg-rose-500/10 text-rose-300'
              }`}
            >
              {feedback.type === 'success' ? (
                <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0" />
              ) : (
                <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
              )}
              <span>{feedback.text}</span>
            </div>
          )}

          <form onSubmit={handleSubmit} className="mt-5 space-y-5">
            <div className="grid grid-cols-2 gap-4">
              <div>
                <label htmlFor="pred-innings" className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-400">
                  Innings
                </label>
                <select
                  id="pred-innings"
                  value={innings}
                  onChange={(e) => setInnings(Number(e.target.value))}
                  className="w-full rounded-xl border border-line bg-canvas px-3.5 py-2.5 text-sm text-white outline-none focus:border-lime-electric/70"
                >
                  <option value={1} disabled={match && match.currentInnings > 1}>
                    Innings 1
                  </option>
                  <option value={2}>Innings 2</option>
                </select>
              </div>
              <div>
                <label htmlFor="pred-over" className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-400">
                  Over (1–{match?.totalOvers || 20})
                </label>
                <input
                  id="pred-over"
                  type="number"
                  min={1}
                  max={match?.totalOvers || 20}
                  value={over}
                  onChange={(e) => setOver(Number(e.target.value))}
                  className="w-full rounded-xl border border-line bg-canvas px-3.5 py-2.5 font-mono text-sm text-white outline-none focus:border-lime-electric/70"
                />
              </div>
            </div>

            <div>
              <p className="mb-2 text-xs font-semibold uppercase tracking-wider text-slate-400">
                Select Runs Bucket
              </p>
              <div className="grid gap-3 sm:grid-cols-3">
                {BUCKETS.map((b) => (
                  <button
                    key={b.value}
                    type="button"
                    aria-pressed={bucket === b.value}
                    onClick={() => setBucket(b.value)}
                    className={`rounded-xl border p-4 text-left transition ${
                      bucket === b.value
                        ? 'border-lime-electric bg-lime-electric/15 shadow-lime'
                        : 'border-line bg-canvas hover:border-slate-600'
                    }`}
                  >
                    <p className={`font-mono text-lg font-bold ${bucket === b.value ? 'text-lime-glow' : 'text-white'}`}>
                      {b.label}
                    </p>
                    <p className="mt-1 text-xs text-slate-400">{b.desc}</p>
                  </button>
                ))}
              </div>
            </div>

            <button
              type="submit"
              disabled={submitting}
              className="w-full rounded-xl bg-lime-electric px-5 py-3 font-display text-sm font-bold text-slate-950 transition hover:bg-lime-glow disabled:opacity-60"
            >
              {!user
                ? 'Sign In to Submit Prediction'
                : submitting
                ? 'Submitting...'
                : `Submit Prediction (${bucket} in Inn ${innings}, Ov ${over})`}
            </button>
          </form>
        </div>

        {/* Scoring Rules & Personal Stats */}
        <div className="space-y-6 lg:col-span-5">
          <div className="card-surface p-6">
            <h2 className="font-display text-base font-semibold text-white">Scoring Rules</h2>
            <div className="mt-4 space-y-3 text-sm">
              <div className="flex items-center justify-between rounded-xl border border-lime-electric/30 bg-lime-electric/10 px-4 py-3">
                <span className="text-slate-100">Exact bucket match</span>
                <span className="font-mono font-bold text-lime-glow">+10 pts</span>
              </div>
              <div className="flex items-center justify-between rounded-xl border border-violet-subtle/30 bg-violet-subtle/10 px-4 py-3">
                <span className="text-slate-200">Next closest bucket (adjacent)</span>
                <span className="font-mono font-bold text-violet-soft">+3 pts</span>
              </div>
              <div className="flex items-center justify-between rounded-xl border border-line bg-canvas px-4 py-3">
                <span className="text-slate-400">Any other bucket</span>
                <span className="font-mono font-bold text-slate-400">0 pts</span>
              </div>
            </div>
            <p className="mt-3 text-xs text-slate-400">
              Adjacency follows the ordered scale <span className="font-mono text-slate-300">0-5 ↔ 6-10 ↔ 11+</span>.
              One prediction allowed per fan per over.
            </p>
          </div>

          <div className="card-surface p-6">
            <h2 className="font-display text-base font-semibold text-white">Your Prediction Stats</h2>
            <div className="mt-4 grid grid-cols-3 gap-3 text-center">
              <div className="rounded-xl border border-line bg-canvas p-3">
                <p className="font-mono text-2xl font-bold text-lime-glow tabular-nums">{totalPoints}</p>
                <p className="text-[11px] text-slate-400">Points</p>
              </div>
              <div className="rounded-xl border border-line bg-canvas p-3">
                <p className="font-mono text-2xl font-bold text-white tabular-nums">{exactHits}</p>
                <p className="text-[11px] text-slate-400">Exact</p>
              </div>
              <div className="rounded-xl border border-line bg-canvas p-3">
                <p className="font-mono text-2xl font-bold text-violet-soft tabular-nums">{accuracy}%</p>
                <p className="text-[11px] text-slate-400">Accuracy</p>
              </div>
            </div>
          </div>
        </div>
      </div>

      {/* Prediction History */}
      <div className="card-surface p-6">
        <h2 className="font-display text-base font-semibold text-white">Your Prediction History</h2>
        {!user ? (
          <p className="mt-3 text-sm text-slate-400">
            <button onClick={onOpenAuth} className="font-semibold text-lime-glow underline">
              Sign in
            </button>{' '}
            to track your predictions and earn leaderboard points.
          </p>
        ) : myPredictions.length === 0 ? (
          <p className="mt-3 text-sm text-slate-400">No predictions submitted yet for this match.</p>
        ) : (
          <div className="mt-4 overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead>
                <tr className="border-b border-line text-xs uppercase tracking-wider text-slate-400">
                  <th className="py-2.5 pr-4">Over</th>
                  <th className="py-2.5 pr-4">Your Pick</th>
                  <th className="py-2.5 pr-4">Actual</th>
                  <th className="py-2.5 pr-4">Status</th>
                  <th className="py-2.5 text-right">Points</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line/60">
                {myPredictions.map((p) => (
                  <tr key={p.id}>
                    <td className="py-3 pr-4 font-mono text-slate-200">
                      <span className="mr-1.5 rounded bg-surface-elevated px-1.5 py-0.5 text-[10px] text-slate-400">
                        C{p.cycleNumber || 1}
                      </span>
                      Inn {p.innings} • Ov {p.over}
                    </td>
                    <td className="py-3 pr-4 font-mono font-semibold text-lime-glow">{p.bucket}</td>
                    <td className="py-3 pr-4 font-mono text-slate-300">
                      {p.actualBucket ? `${p.actualRuns} (${p.actualBucket})` : '—'}
                    </td>
                    <td className="py-3 pr-4">
                      <span
                        className={`inline-flex items-center gap-1 rounded-full border px-2.5 py-0.5 text-[11px] font-semibold ${
                          p.status === 'EVALUATED'
                            ? 'border-lime-electric/40 bg-lime-electric/10 text-lime-glow'
                            : p.status === 'LOCKED'
                            ? 'border-amber-400/40 bg-amber-400/10 text-amber-300'
                            : 'border-violet-subtle/40 bg-violet-subtle/15 text-violet-soft'
                        }`}
                      >
                        {p.status === 'LOCKED' && <Lock className="h-3 w-3" />}
                        {p.status === 'OPEN' && <Clock className="h-3 w-3" />}
                        {p.status === 'EVALUATED' && <CheckCircle2 className="h-3 w-3" />}
                        {p.status}
                      </span>
                    </td>
                    <td className="py-3 text-right font-mono font-bold tabular-nums text-white">
                      {p.pointsAwarded != null ? `+${p.pointsAwarded}` : '—'}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}
