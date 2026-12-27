import React, { useState } from 'react';
import {
  Activity,
  ListChecks,
  Target,
  Trophy,
  MessageSquare,
  Sparkles,
  User,
  LogIn,
  AlertCircle,
  RefreshCw,
  Bell,
  BellOff,
  Shield,
} from 'lucide-react';
import { useAuth } from './context/AuthContext';
import { useLiveMatch } from './hooks/useLiveMatch';
import ConnectionBadge from './components/ConnectionBadge';
import AuthModal from './components/AuthModal';
import LiveMatchView from './components/LiveMatchView';
import CommentaryView from './components/CommentaryView';
import PredictionsView from './components/PredictionsView';
import LeaderboardView from './components/LeaderboardView';
import FanZoneView from './components/FanZoneView';
import AiAnalystView from './components/AiAnalystView';
import ProfileView from './components/ProfileView';
import AdminDashboardView from './components/AdminDashboardView';

const BASE_NAV_ITEMS = [
  { id: 'live', label: 'Live Match', icon: Activity },
  { id: 'commentary', label: 'Commentary', icon: ListChecks },
  { id: 'predictions', label: 'Predictions', icon: Target },
  { id: 'leaderboard', label: 'Leaderboard', icon: Trophy },
  { id: 'fanzone', label: 'Fan Zone', icon: MessageSquare },
  { id: 'ai', label: 'AI Analyst', icon: Sparkles },
  { id: 'profile', label: 'Profile', icon: User },
];

export default function App() {
  const { user, isAdmin } = useAuth();
  const [activeTab, setActiveTab] = useState('live');
  const [selectedMatchId, setSelectedMatchId] = useState('demo');
  const [authModalOpen, setAuthModalOpen] = useState(false);
  const [wicketAlerts, setWicketAlerts] = useState(false);

  const navItems = isAdmin
    ? [...BASE_NAV_ITEMS, { id: 'admin', label: 'Admin', icon: Shield }]
    : BASE_NAV_ITEMS;

  const live = useLiveMatch(selectedMatchId, Boolean(user), wicketAlerts);

  async function toggleWicketAlerts() {
    if (wicketAlerts) {
      setWicketAlerts(false);
      return;
    }
    if (typeof Notification === 'undefined') {
      return;
    }
    const perm = Notification.permission === 'granted'
      ? 'granted'
      : await Notification.requestPermission();
    if (perm === 'granted') setWicketAlerts(true);
  }

  return (
    <div className="min-h-screen bg-canvas text-slate-100">
      <a
        href="#main-content"
        className="sr-only focus:not-sr-only focus:fixed focus:left-4 focus:top-4 focus:z-50 focus:rounded-lg focus:bg-lime-electric focus:px-4 focus:py-2 focus:text-xs focus:font-bold focus:text-slate-950"
      >
        Skip to main content
      </a>
      {/* Top Header */}
      <header className="sticky top-0 z-40 border-b border-line/90 bg-canvas/90 backdrop-blur-md">
        <div className="mx-auto flex max-w-7xl items-center justify-between gap-4 px-4 py-3 sm:px-6">
          <button
            onClick={() => setActiveTab('live')}
            className="flex items-center gap-3 text-left"
          >
            <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-gradient-to-br from-lime-electric to-lime-glow shadow-lime">
              <span className="font-display text-lg font-black tracking-tight text-slate-950">K</span>
            </div>
            <div>
              <div className="flex items-baseline gap-2">
                <span className="font-display text-lg font-bold tracking-tight text-white">
                  KRIKBUZZ <span className="text-lime-glow">LIVE</span>
                </span>
              </div>
              <p className="hidden text-[11px] text-slate-400 sm:block">
                Every Ball. Every Insight. Every Fan.
              </p>
            </div>
          </button>

          <div className="hidden lg:block">
            <ConnectionBadge
              state={live.connectionState}
              lastSeq={live.lastSeq}
              recoveredCount={live.recoveredCount}
            />
          </div>

          <div className="flex items-center gap-2">
            <button
              onClick={toggleWicketAlerts}
              aria-label={wicketAlerts ? 'Disable wicket alerts' : 'Enable wicket alerts'}
              title={wicketAlerts ? 'Wicket alerts ON' : 'Enable wicket alerts'}
              className={`inline-flex h-9 w-9 items-center justify-center rounded-xl border transition ${
                wicketAlerts
                  ? 'border-lime-electric/50 bg-lime-electric/15 text-lime-glow'
                  : 'border-line bg-surface-elevated text-slate-400 hover:text-white'
              }`}
            >
              {wicketAlerts ? <Bell className="h-4 w-4" /> : <BellOff className="h-4 w-4" />}
            </button>
            {user ? (
              <button
                onClick={() => setActiveTab('profile')}
                className="inline-flex items-center gap-2 rounded-xl border border-line bg-surface-elevated px-3 py-2 text-xs font-semibold text-white transition hover:border-lime-electric/50"
              >
                <span className="flex h-6 w-6 items-center justify-center rounded-lg bg-lime-electric/20 font-mono text-[11px] font-bold text-lime-glow">
                  {user.name?.slice(0, 1).toUpperCase()}
                </span>
                <span className="hidden sm:inline">{user.name}</span>
              </button>
            ) : (
              <button
                onClick={() => setAuthModalOpen(true)}
                className="inline-flex items-center gap-1.5 rounded-xl bg-lime-electric px-3.5 py-2 font-display text-xs font-bold text-slate-950 transition hover:bg-lime-glow"
              >
                <LogIn className="h-3.5 w-3.5" /> Sign In
              </button>
            )}
          </div>
        </div>

        {/* Navigation Strip */}
        <nav aria-label="Primary navigation" className="border-t border-line/60 bg-surface/70">
          <div className="mx-auto flex max-w-7xl items-center gap-1 overflow-x-auto px-4 py-2 sm:px-6">
            {navItems.map(({ id, label, icon: Icon }) => {
              const active = activeTab === id;
              return (
                <button
                  key={id}
                  onClick={() => setActiveTab(id)}
                  aria-current={active ? 'page' : undefined}
                  className={`inline-flex shrink-0 items-center gap-2 rounded-xl px-3.5 py-2 text-xs font-semibold transition focus:outline-none focus:ring-2 focus:ring-lime-electric/60 ${
                    active
                      ? id === 'admin'
                        ? 'bg-amber-400/15 text-amber-300 ring-1 ring-amber-400/40'
                        : 'bg-lime-electric/15 text-lime-glow ring-1 ring-lime-electric/40'
                      : id === 'admin'
                      ? 'text-amber-300/80 hover:bg-surface-elevated hover:text-amber-300'
                      : 'text-slate-400 hover:bg-surface-elevated hover:text-white'
                  }`}
                >
                  <Icon className="h-4 w-4" />
                  {label}
                </button>
              );
            })}
          </div>
        </nav>
      </header>

      {/* Mobile Connection Bar */}
      <div className="mx-auto max-w-7xl px-4 pt-3 lg:hidden">
        <ConnectionBadge
          state={live.connectionState}
          lastSeq={live.lastSeq}
          recoveredCount={live.recoveredCount}
        />
      </div>

      {/* Main Content */}
      <main id="main-content" className="mx-auto max-w-7xl px-4 py-6 sm:px-6">
        {live.error ? (
          <div className="card-surface mx-auto max-w-xl p-8 text-center">
            <AlertCircle className="mx-auto h-10 w-10 text-rose-400" />
            <h2 className="mt-3 font-display text-lg font-bold text-white">Connection Error</h2>
            <p className="mt-1.5 text-sm text-slate-400">{live.error}</p>
            <button
              onClick={live.bootstrap}
              className="mt-5 inline-flex items-center gap-2 rounded-xl bg-lime-electric px-5 py-2.5 text-sm font-bold text-slate-950 transition hover:bg-lime-glow"
            >
              <RefreshCw className="h-4 w-4" /> Retry Connection
            </button>
          </div>
        ) : live.loading && !live.match ? (
          <div className="card-surface animate-pulse space-y-4 p-8">
            <div className="h-6 w-40 rounded bg-surface-elevated" />
            <div className="h-14 w-64 rounded bg-surface-elevated" />
            <div className="h-24 w-full rounded bg-surface-elevated" />
          </div>
        ) : (
          <>
            {activeTab === 'live' && (
              <LiveMatchView
                match={live.match}
                balls={live.balls}
                analytics={live.analytics}
                summaries={live.summaries}
                usingOfflineSnapshot={live.usingOfflineSnapshot}
                lastEventPulse={live.lastEventPulse}
                onNavigate={setActiveTab}
                onSimulateReconnect={live.simulateReconnectTest}
              />
            )}
            {activeTab === 'commentary' && (
              <CommentaryView
                balls={live.balls}
                match={live.match}
                onLoadHistory={live.loadAllCyclesHistory}
                historyLoading={live.historyLoading}
              />
            )}
            {activeTab === 'predictions' && (
              <PredictionsView
                match={live.match}
                myPredictions={live.myPredictions}
                onPredicted={live.refreshMyPredictions}
                onOpenAuth={() => setAuthModalOpen(true)}
              />
            )}
            {activeTab === 'leaderboard' && (
              <LeaderboardView leaderboard={live.leaderboard} />
            )}
            {activeTab === 'fanzone' && (
              <FanZoneView
                matchId={selectedMatchId}
                messages={live.chatMessages}
                onOpenAuth={() => setAuthModalOpen(true)}
              />
            )}
            {activeTab === 'ai' && (
              <AiAnalystView matchId={selectedMatchId} analytics={live.analytics} summaries={live.summaries} />
            )}
            {activeTab === 'profile' && (
              <ProfileView
                matchId={selectedMatchId}
                myPredictions={live.myPredictions}
                onOpenAuth={() => setAuthModalOpen(true)}
                onNavigate={setActiveTab}
              />
            )}
            {activeTab === 'admin' && (
              <AdminDashboardView
                activeMatchId={selectedMatchId}
                onSelectMatch={setSelectedMatchId}
                onOpenAuth={() => setAuthModalOpen(true)}
              />
            )}
          </>
        )}
      </main>

      <footer className="mt-8 border-t border-line/70 py-6 text-center text-xs text-slate-500">
        <p>
          KRIKBUZZ LIVE — Every Ball. Every Insight. Every Fan. • Spring Boot 3.4 + Java 21 + MySQL 8.4 + React
        </p>
      </footer>

      <AuthModal open={authModalOpen} onClose={() => setAuthModalOpen(false)} />
    </div>
  );
}
