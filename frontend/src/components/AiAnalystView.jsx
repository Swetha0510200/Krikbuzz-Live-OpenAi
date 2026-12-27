import React, { useState } from 'react';
import { Sparkles, Send, BarChart3, ChevronDown, ChevronUp, Mic, MicOff } from 'lucide-react';
import {
  ResponsiveContainer,
  BarChart,
  Bar,
  XAxis,
  YAxis,
  Tooltip,
  CartesianGrid,
  Cell,
} from 'recharts';
import { extractErrorMessage, matchApi } from '../services/api';
import { getAiProviderMeta } from '../utils/formatters';

const QUICK_QUESTIONS = [
  'What is the current match situation?',
  'Who is the top scorer?',
  'How many wickets have fallen?',
  'What happened in the last over?',
  'Which team has momentum?',
  'What is the current run rate?',
];

export default function AiAnalystView({ matchId, analytics, summaries = [] }) {
  const [question, setQuestion] = useState('');
  const [history, setHistory] = useState([]);
  const [asking, setAsking] = useState(false);
  const [listening, setListening] = useState(false);
  const [voiceNote, setVoiceNote] = useState('');
  const [expandedFactsIdx, setExpandedFactsIdx] = useState(null);

  function startVoiceAsk() {
    const SpeechRec = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!SpeechRec) {
      setVoiceNote('Voice input is not supported in this browser. Type or tap a prompt above.');
      return;
    }
    setVoiceNote('');
    const rec = new SpeechRec();
    rec.lang = 'en-IN';
    rec.interimResults = false;
    rec.maxAlternatives = 1;
    setListening(true);
    rec.onresult = (event) => {
      const spoken = event.results?.[0]?.[0]?.transcript;
      if (spoken) {
        setQuestion(spoken);
        ask(spoken);
      }
    };
    rec.onerror = () => setVoiceNote('Could not capture voice input. Please try again or type.');
    rec.onend = () => setListening(false);
    rec.start();
  }

  async function ask(q) {
    const trimmed = q.trim();
    if (!trimmed || asking) return;
    setAsking(true);
    setQuestion('');
    try {
      const res = await matchApi.askMatch(matchId, trimmed);
      setHistory((prev) => [{ question: trimmed, ...res }, ...prev]);
    } catch (err) {
      setHistory((prev) => [
        {
          question: trimmed,
          answer: extractErrorMessage(err, 'Unable to reach KRIK AI right now.'),
          provider: 'error',
          factsUsed: [],
        },
        ...prev,
      ]);
    } finally {
      setAsking(false);
    }
  }

  const chartData = (analytics?.overs || []).map((o) => ({
    label: `${o.innings}.${o.over}`,
    runs: o.runs,
    wickets: o.wickets,
    bucket: o.bucket,
    bowler: o.bowler,
  }));

  return (
    <div className="space-y-6">
      {/* KRIK AI Ask the Match */}
      <section className="card-surface p-6">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h1 className="flex items-center gap-2 font-display text-xl font-bold text-white">
              <Sparkles className="h-5 w-5 text-violet-soft" />
              KRIK AI — Ask the Match
            </h1>
            <p className="mt-1 text-sm text-slate-400">
              Grounded strictly in persisted match statistics. Refuses to fabricate missing facts.
            </p>
          </div>
          <span className="rounded-full border border-violet-subtle/40 bg-violet-subtle/15 px-3 py-1 font-mono text-[11px] font-semibold text-violet-soft">
            POST /api/matches/{matchId}/ask
          </span>
        </div>

        <div className="mt-4 flex flex-wrap gap-2">
          {QUICK_QUESTIONS.map((qq) => (
            <button
              key={qq}
              onClick={() => ask(qq)}
              disabled={asking}
              className="rounded-full border border-line bg-canvas px-3 py-1.5 text-xs text-slate-300 transition hover:border-lime-electric/60 hover:text-lime-glow"
            >
              {qq}
            </button>
          ))}
        </div>

        <form
          onSubmit={(e) => {
            e.preventDefault();
            ask(question);
          }}
          className="mt-4 flex gap-2"
        >
          <input
            type="text"
            value={question}
            onChange={(e) => setQuestion(e.target.value)}
            placeholder="Ask about scores, wickets, top scorer, momentum, or last over..."
            aria-label="Ask KRIK AI"
            className="flex-1 rounded-xl border border-line bg-canvas px-4 py-3 text-sm text-white outline-none transition focus:border-violet-subtle/70 focus:ring-2 focus:ring-violet-subtle/20"
          />
          <button
            type="button"
            onClick={startVoiceAsk}
            aria-label="Ask by voice"
            title="Ask KRIK AI by voice"
            className={`inline-flex items-center justify-center rounded-xl border px-3.5 py-3 transition ${
              listening
                ? 'border-rose-400 bg-rose-500/20 text-rose-300 animate-pulse'
                : 'border-line bg-canvas text-slate-300 hover:border-violet-subtle/60 hover:text-violet-soft'
            }`}
          >
            {listening ? <MicOff className="h-4 w-4" /> : <Mic className="h-4 w-4" />}
          </button>
          <button
            type="submit"
            disabled={asking || !question.trim()}
            className="inline-flex items-center gap-2 rounded-xl bg-violet-subtle px-5 py-3 font-display text-sm font-bold text-white transition hover:bg-violet-soft hover:text-slate-950 disabled:opacity-60"
          >
            <Send className="h-4 w-4" />
            {asking ? 'Analyzing...' : 'Ask'}
          </button>
        </form>
        {voiceNote && <p className="mt-2 text-xs text-amber-300">{voiceNote}</p>}

        <div className="mt-5 space-y-3">
          {history.length === 0 ? (
            <div className="rounded-xl border border-dashed border-line bg-canvas/50 p-5 text-center text-sm text-slate-400">
              Try clicking a suggested question above or ask anything about the live match!
            </div>
          ) : (
            history.map((item, idx) => (
              <div key={idx} className="rounded-xl border border-line bg-surface-elevated/70 p-4">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <p className="text-xs font-semibold text-slate-400">Q: {item.question}</p>
                  {(() => {
                    const pMeta = getAiProviderMeta(item.provider);
                    return (
                      <span className={`rounded-full border px-2 py-0.5 font-mono text-[10px] ${pMeta.pill}`}>
                        {pMeta.label}
                      </span>
                    );
                  })()}
                </div>
                <p className="mt-2 text-sm leading-relaxed text-white">{item.answer}</p>
                {item.factsUsed?.length > 0 && (
                  <div className="mt-3">
                    <button
                      onClick={() => setExpandedFactsIdx(expandedFactsIdx === idx ? null : idx)}
                      className="inline-flex items-center gap-1 text-[11px] font-medium text-violet-soft hover:underline"
                    >
                      {expandedFactsIdx === idx ? (
                        <ChevronUp className="h-3.5 w-3.5" />
                      ) : (
                        <ChevronDown className="h-3.5 w-3.5" />
                      )}
                      {expandedFactsIdx === idx ? 'Hide verified facts' : `Inspect ${item.factsUsed.length} verified facts`}
                    </button>
                    {expandedFactsIdx === idx && (
                      <ul className="mt-2 space-y-1 rounded-lg border border-line bg-canvas p-3 font-mono text-[11px] text-slate-300">
                        {item.factsUsed.map((f, fi) => (
                          <li key={fi}>• {f}</li>
                        ))}
                      </ul>
                    )}
                  </div>
                )}
              </div>
            ))
          )}
        </div>
      </section>

      {/* Momentum Chart */}
      <section className="card-surface p-6">
        <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 className="flex items-center gap-2 font-display text-lg font-bold text-white">
              <BarChart3 className="h-5 w-5 text-lime-electric" />
              Match Momentum — Runs Per Over
            </h2>
            <p className="text-xs text-slate-400">
              {analytics?.momentumSummary || 'Bars highlight wicket overs in rose and big overs (11+) in electric lime.'}
            </p>
          </div>
          <div className="flex items-center gap-3 text-[11px] text-slate-400">
            <span className="inline-flex items-center gap-1.5">
              <span className="h-2.5 w-2.5 rounded-sm bg-lime-electric" /> 11+ runs
            </span>
            <span className="inline-flex items-center gap-1.5">
              <span className="h-2.5 w-2.5 rounded-sm bg-violet-subtle" /> 6–10 runs
            </span>
            <span className="inline-flex items-center gap-1.5">
              <span className="h-2.5 w-2.5 rounded-sm bg-rose-500" /> Wicket over
            </span>
          </div>
        </div>

        <div className="h-72 w-full">
          {chartData.length === 0 ? (
            <div className="flex h-full items-center justify-center rounded-xl border border-dashed border-line text-sm text-slate-500">
              Momentum chart populates as overs are bowled.
            </div>
          ) : (
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={chartData} margin={{ top: 10, right: 12, left: -16, bottom: 0 }}>
                <CartesianGrid strokeDasharray="3 3" stroke="#1E2C47" vertical={false} />
                <XAxis dataKey="label" stroke="#64748b" fontSize={12} />
                <YAxis stroke="#64748b" fontSize={12} allowDecimals={false} />
                <Tooltip
                  cursor={{ fill: 'rgba(139,92,246,0.08)' }}
                  contentStyle={{
                    backgroundColor: '#0B1120',
                    borderColor: '#1E2C47',
                    borderRadius: '12px',
                    fontSize: '12px',
                  }}
                  formatter={(value, name, props) => [
                    `${value} runs (${props.payload.wickets} wkt, ${props.payload.bucket})`,
                    props.payload.bowler,
                  ]}
                />
                <Bar dataKey="runs" radius={[6, 6, 0, 0]}>
                  {chartData.map((d, index) => (
                    <Cell
                      key={`cell-${index}`}
                      fill={
                        d.wickets > 0
                          ? '#F43F5E'
                          : d.runs >= 11
                          ? '#A3E635'
                          : d.runs >= 6
                          ? '#8B5CF6'
                          : '#38BDF8'
                      }
                    />
                  ))}
                </Bar>
              </BarChart>
            </ResponsiveContainer>
          )}
        </div>
      </section>

      {/* Innings Summaries */}
      {summaries.length > 0 && (
        <section className="card-surface p-6">
          <h2 className="font-display text-lg font-bold text-white">Completed Innings Summaries</h2>
          <div className="mt-4 grid gap-4 md:grid-cols-2">
            {summaries.map((s) => {
              const pMeta = getAiProviderMeta(s.provider);
              return (
                <div key={`${s.cycleNumber}-${s.innings}`} className="rounded-xl border border-line bg-canvas/70 p-4">
                  <div className="flex items-center justify-between gap-2">
                    <p className="font-display text-sm font-bold text-lime-glow">{s.headline}</p>
                    <span className={`rounded-full border px-2 py-0.5 font-mono text-[10px] ${pMeta.pill}`}>
                      {pMeta.label}
                    </span>
                  </div>
                  <ol className="mt-3 list-decimal space-y-1.5 pl-4 text-xs text-slate-200">
                    {(s.highlights || []).map((h, i) => (
                      <li key={i}>{h}</li>
                    ))}
                  </ol>
                </div>
              );
            })}
          </div>
        </section>
      )}

      <div className="grid gap-6 lg:grid-cols-2">
        <div className="card-surface p-5">
          <h3 className="font-display text-base font-semibold text-white">Batting Scorecard</h3>
          <div className="mt-3 overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead>
                <tr className="border-b border-line uppercase tracking-wider text-slate-400">
                  <th className="py-2 pr-3">Batter</th>
                  <th className="py-2 pr-2 text-right">R</th>
                  <th className="py-2 pr-2 text-right">B</th>
                  <th className="py-2 pr-2 text-right">4s/6s</th>
                  <th className="py-2 text-right">SR</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line/60">
                {(analytics?.batters || []).length === 0 ? (
                  <tr>
                    <td colSpan={5} className="py-6 text-center text-slate-500">
                      Waiting for batting statistics
                    </td>
                  </tr>
                ) : (
                  analytics.batters.map((bat, i) => (
                    <tr key={`${bat.name}-${i}`}>
                      <td className="py-2.5 pr-3">
                        <p className="font-medium text-white">{bat.name}</p>
                        <p className="text-[10px] text-slate-500">{bat.dismissal}</p>
                      </td>
                      <td className="py-2.5 pr-2 text-right font-mono font-bold text-lime-glow tabular-nums">
                        {bat.runs}
                      </td>
                      <td className="py-2.5 pr-2 text-right font-mono text-slate-300 tabular-nums">{bat.balls}</td>
                      <td className="py-2.5 pr-2 text-right font-mono text-slate-400 tabular-nums">
                        {bat.fours}/{bat.sixes}
                      </td>
                      <td className="py-2.5 text-right font-mono text-slate-200 tabular-nums">{bat.strikeRate}</td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>

        <div className="card-surface p-5">
          <h3 className="font-display text-base font-semibold text-white">Bowling Figures</h3>
          <div className="mt-3 overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead>
                <tr className="border-b border-line uppercase tracking-wider text-slate-400">
                  <th className="py-2 pr-3">Bowler</th>
                  <th className="py-2 pr-2 text-right">O</th>
                  <th className="py-2 pr-2 text-right">R</th>
                  <th className="py-2 pr-2 text-right">W</th>
                  <th className="py-2 text-right">Econ</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line/60">
                {(analytics?.bowlers || []).length === 0 ? (
                  <tr>
                    <td colSpan={5} className="py-6 text-center text-slate-500">
                      Waiting for bowling figures
                    </td>
                  </tr>
                ) : (
                  analytics.bowlers.map((bw, i) => (
                    <tr key={`${bw.name}-${i}`}>
                      <td className="py-2.5 pr-3">
                        <p className="font-medium text-white">{bw.name}</p>
                        <p className="text-[10px] text-slate-500">{bw.team}</p>
                      </td>
                      <td className="py-2.5 pr-2 text-right font-mono text-slate-300 tabular-nums">{bw.overs}</td>
                      <td className="py-2.5 pr-2 text-right font-mono text-slate-300 tabular-nums">
                        {bw.runsConceded}
                      </td>
                      <td className="py-2.5 pr-2 text-right font-mono font-bold text-violet-soft tabular-nums">
                        {bw.wickets}
                      </td>
                      <td className="py-2.5 text-right font-mono text-slate-200 tabular-nums">{bw.economy}</td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      </div>
    </div>
  );
}
