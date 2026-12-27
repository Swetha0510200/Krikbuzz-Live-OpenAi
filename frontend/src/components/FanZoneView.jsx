import React, { useEffect, useRef, useState } from 'react';
import { MessageSquare, Send, ShieldCheck, AlertTriangle } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { extractErrorMessage, matchApi } from '../services/api';
import { formatTimeShort } from '../utils/formatters';

export default function FanZoneView({ matchId, messages, onOpenAuth }) {
  const { user } = useAuth();
  const [text, setText] = useState('');
  const [sending, setSending] = useState(false);
  const [alert, setAlert] = useState(null);
  const bottomRef = useRef(null);

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages.length]);

  async function handleSend(e) {
    e.preventDefault();
    if (!user) {
      onOpenAuth();
      return;
    }
    const trimmed = text.trim();
    if (!trimmed) return;
    setSending(true);
    setAlert(null);
    try {
      await matchApi.postChat(matchId, trimmed);
      setText('');
    } catch (err) {
      const status = err?.response?.status;
      if (status === 422) {
        setAlert({
          type: 'blocked',
          text: `Blocked by moderation (HTTP 422): ${extractErrorMessage(err, 'Abusive language is not allowed.')}`,
        });
      } else if (status === 429) {
        setAlert({
          type: 'rate',
          text: 'Rate limit reached (HTTP 429): Maximum 5 messages every 10 seconds.',
        });
      } else {
        setAlert({
          type: 'error',
          text: extractErrorMessage(err, 'Message could not be sent.'),
        });
      }
    } finally {
      setSending(false);
    }
  }

  return (
    <div className="card-surface flex h-[calc(100vh-13rem)] min-h-[500px] flex-col overflow-hidden">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-line bg-surface-elevated/60 px-5 py-4">
        <div>
          <h1 className="flex items-center gap-2 font-display text-lg font-bold text-white">
            <MessageSquare className="h-5 w-5 text-lime-electric" />
            Live Fan Zone
          </h1>
          <p className="text-xs text-slate-400">Real-time persistent chat • AI-moderated • Rate limit 5 msgs / 10s</p>
        </div>
        <span className="inline-flex items-center gap-1.5 rounded-full border border-violet-subtle/40 bg-violet-subtle/15 px-3 py-1 text-xs font-medium text-violet-soft">
          <ShieldCheck className="h-3.5 w-3.5" /> Protected by Moderation
        </span>
      </div>

      <div className="flex-1 space-y-3 overflow-y-auto p-5">
        {messages.length === 0 ? (
          <div className="flex h-full flex-col items-center justify-center text-center text-slate-400">
            <MessageSquare className="mb-2 h-8 w-8 text-slate-600" />
            <p className="text-sm font-medium text-slate-300">No messages yet</p>
            <p className="text-xs text-slate-500">Be the first fan to react to the match!</p>
          </div>
        ) : (
          messages.map((m) => {
            const mine = user?.id === m.userId;
            return (
              <div key={m.id} className={`flex flex-col ${mine ? 'items-end' : 'items-start'}`}>
                <div
                  className={`max-w-[82%] rounded-2xl border px-4 py-2.5 sm:max-w-[68%] ${
                    mine
                      ? 'border-lime-electric/35 bg-lime-electric/15 text-slate-100'
                      : 'border-line bg-surface-elevated text-slate-100'
                  }`}
                >
                  <div className="mb-1 flex items-center gap-2 text-[11px]">
                    <span className={`font-semibold ${mine ? 'text-lime-glow' : 'text-violet-soft'}`}>
                      {m.userName}
                    </span>
                    {m.userRole === 'admin' && (
                      <span className="rounded bg-amber-500/20 px-1.5 py-0.5 text-[9px] font-bold uppercase text-amber-300">
                        Admin
                      </span>
                    )}
                    <span className="font-mono text-slate-500">{formatTimeShort(m.createdAt)}</span>
                  </div>
                  <p className="break-words text-sm leading-relaxed">{m.text}</p>
                </div>
              </div>
            );
          })
        )}
        <div ref={bottomRef} />
      </div>

      <div className="border-t border-line bg-canvas/80 p-4">
        {alert && (
          <div
            role="alert"
            className={`mb-3 flex items-start gap-2 rounded-xl border px-3 py-2 text-xs font-medium ${
              alert.type === 'blocked'
                ? 'border-rose-500/50 bg-rose-500/15 text-rose-300'
                : 'border-amber-400/50 bg-amber-400/15 text-amber-300'
            }`}
          >
            <AlertTriangle className="mt-0.5 h-3.5 w-3.5 shrink-0" />
            <span>{alert.text}</span>
          </div>
        )}

        <form onSubmit={handleSend} className="flex gap-2">
          <input
            type="text"
            value={text}
            maxLength={500}
            onChange={(e) => setText(e.target.value)}
            placeholder={user ? 'React to the live ball...' : 'Sign in to join fan chat...'}
            aria-label="Chat message"
            className="flex-1 rounded-xl border border-line bg-surface px-4 py-2.5 text-sm text-white outline-none transition focus:border-lime-electric/70 focus:ring-2 focus:ring-lime-electric/20"
          />
          <button
            type="submit"
            disabled={sending}
            className="inline-flex items-center gap-2 rounded-xl bg-lime-electric px-4 py-2.5 font-display text-sm font-bold text-slate-950 transition hover:bg-lime-glow disabled:opacity-60"
          >
            <Send className="h-4 w-4" />
            <span className="hidden sm:inline">{user ? 'Send' : 'Sign In'}</span>
          </button>
        </form>
      </div>
    </div>
  );
}
