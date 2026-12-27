import React, { useState } from 'react';
import { User, LogOut, Shield, PlayCircle, CheckCircle2, AlertCircle } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { extractErrorMessage, matchApi } from '../services/api';

export default function ProfileView({ matchId, myPredictions, onOpenAuth, onNavigate }) {
  const { user, isAdmin, logout } = useAuth();
  const [simStatus, setSimStatus] = useState(null);
  const [simBusy, setSimBusy] = useState(false);

  async function triggerSim(count) {
    setSimBusy(true);
    setSimStatus(null);
    try {
      const res = await matchApi.simulate(matchId, count);
      setSimStatus({ type: 'ok', text: `Admin triggered +${res.simulatedCount} ball(s) successfully.` });
    } catch (err) {
      setSimStatus({ type: 'err', text: extractErrorMessage(err, 'Simulation request failed.') });
    } finally {
      setSimBusy(false);
    }
  }

  if (!user) {
    return (
      <div className="card-surface mx-auto max-w-lg p-10 text-center">
        <User className="mx-auto h-12 w-12 text-slate-600" />
        <h1 className="mt-4 font-display text-xl font-bold text-white">Your Profile</h1>
        <p className="mt-2 text-sm text-slate-400">
          Sign in or register as a fan to submit predictions, earn leaderboard points, and chat live.
        </p>
        <button
          onClick={onOpenAuth}
          className="mt-6 rounded-xl bg-lime-electric px-6 py-2.5 font-display text-sm font-bold text-slate-950 transition hover:bg-lime-glow"
        >
          Sign In / Sign Up
        </button>
      </div>
    );
  }

  const evaluated = myPredictions.filter((p) => p.status === 'EVALUATED');
  const totalPts = evaluated.reduce((s, p) => s + (p.pointsAwarded || 0), 0);

  return (
    <div className="mx-auto max-w-2xl space-y-6">
      <div className="card-surface p-6">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div className="flex items-center gap-4">
            <div className="flex h-14 w-14 items-center justify-center rounded-2xl bg-gradient-to-br from-lime-electric/25 to-violet-subtle/25 font-display text-xl font-bold text-lime-glow">
              {user.name?.slice(0, 2).toUpperCase()}
            </div>
            <div>
              <h1 className="font-display text-xl font-bold text-white">{user.name}</h1>
              <p className="text-sm text-slate-400">{user.email}</p>
              <span
                className={`mt-1.5 inline-flex items-center gap-1 rounded-full border px-2.5 py-0.5 text-[11px] font-bold uppercase ${
                  isAdmin
                    ? 'border-amber-400/50 bg-amber-400/15 text-amber-300'
                    : 'border-lime-electric/40 bg-lime-electric/10 text-lime-glow'
                }`}
              >
                <Shield className="h-3 w-3" /> Role: {user.role}
              </span>
            </div>
          </div>
          <button
            onClick={logout}
            className="inline-flex items-center gap-2 rounded-xl border border-line bg-canvas px-4 py-2 text-sm font-medium text-slate-300 transition hover:border-rose-500/50 hover:text-rose-300"
          >
            <LogOut className="h-4 w-4" /> Log Out
          </button>
        </div>

        <div className="mt-6 grid grid-cols-3 gap-3 border-t border-line pt-5 text-center">
          <div>
            <p className="font-mono text-2xl font-bold text-lime-glow tabular-nums">{totalPts}</p>
            <p className="text-xs text-slate-400">Total Points</p>
          </div>
          <div>
            <p className="font-mono text-2xl font-bold text-white tabular-nums">{myPredictions.length}</p>
            <p className="text-xs text-slate-400">Predictions</p>
          </div>
          <div>
            <p className="font-mono text-2xl font-bold text-violet-soft tabular-nums">{evaluated.length}</p>
            <p className="text-xs text-slate-400">Evaluated</p>
          </div>
        </div>
      </div>

      {isAdmin && (
        <div className="card-surface border-amber-500/30 p-6">
          <h2 className="flex items-center gap-2 font-display text-base font-bold text-amber-300">
            <PlayCircle className="h-5 w-5" />
            Admin Simulator Controls
          </h2>
          <p className="mt-1 text-xs text-slate-400">
            Protected backend endpoint <span className="font-mono text-slate-300">POST /api/matches/{matchId}/simulate</span>{' '}
            (returns HTTP 403 for fan accounts).
          </p>
          <div className="mt-4 flex flex-wrap gap-3">
            {onNavigate && (
              <button
                onClick={() => onNavigate('admin')}
                className="rounded-xl bg-violet-subtle px-4 py-2 text-xs font-bold text-white transition hover:bg-violet-soft hover:text-slate-950"
              >
                Open Full Admin Dashboard
              </button>
            )}
            <button
              onClick={() => triggerSim(1)}
              disabled={simBusy}
              className="rounded-xl bg-amber-400 px-4 py-2 text-xs font-bold text-slate-950 transition hover:bg-amber-300 disabled:opacity-60"
            >
              Simulate +1 Ball
            </button>
            <button
              onClick={() => triggerSim(6)}
              disabled={simBusy}
              className="rounded-xl border border-amber-400/50 bg-amber-400/10 px-4 py-2 text-xs font-bold text-amber-300 transition hover:bg-amber-400/20 disabled:opacity-60"
            >
              Simulate +1 Over (6 Balls)
            </button>
          </div>
          {simStatus && (
            <div
              className={`mt-3 flex items-center gap-2 rounded-xl border px-3 py-2 text-xs ${
                simStatus.type === 'ok'
                  ? 'border-lime-electric/40 bg-lime-electric/10 text-lime-glow'
                  : 'border-rose-500/40 bg-rose-500/10 text-rose-300'
              }`}
            >
              {simStatus.type === 'ok' ? (
                <CheckCircle2 className="h-4 w-4" />
              ) : (
                <AlertCircle className="h-4 w-4" />
              )}
              {simStatus.text}
            </div>
          )}
        </div>
      )}
    </div>
  );
}
