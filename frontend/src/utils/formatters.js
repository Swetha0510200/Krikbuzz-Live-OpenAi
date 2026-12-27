export function getBallChipStyle(ball) {
  if (ball.wicket) {
    return 'bg-rose-500/20 text-rose-300 border-rose-500/50 ring-1 ring-rose-500/20';
  }
  if (ball.boundaryType === 'SIX') {
    return 'bg-lime-electric/20 text-lime-glow border-lime-electric/60 ring-1 ring-lime-electric/30';
  }
  if (ball.boundaryType === 'FOUR') {
    return 'bg-sky-500/20 text-sky-300 border-sky-500/50';
  }
  if (ball.extraType && ball.extraType !== 'NONE') {
    return 'bg-amber-500/20 text-amber-300 border-amber-500/50';
  }
  if (ball.runsTotal === 0) {
    return 'bg-slate-800/80 text-slate-400 border-slate-700';
  }
  return 'bg-surface-elevated text-slate-100 border-line';
}

export function getBallShortLabel(ball) {
  if (ball.wicket) return 'W';
  if (ball.extraType === 'WIDE') return ball.runsExtras > 1 ? `${ball.runsExtras}wd` : 'wd';
  if (ball.extraType === 'NO_BALL') return ball.runsBatter > 0 ? `${ball.runsBatter}nb` : 'nb';
  if (ball.extraType === 'BYE') return `${ball.runsExtras}b`;
  if (ball.extraType === 'LEG_BYE') return `${ball.runsExtras}lb`;
  return String(ball.runsBatter);
}

export function formatTimeShort(iso) {
  if (!iso) return '';
  try {
    return new Date(iso).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' });
  } catch {
    return '';
  }
}

export function getConnectionBadgeMeta(state) {
  switch (state) {
    case 'Connected':
      return {
        dot: 'bg-lime-electric pulse-live',
        pill: 'border-lime-electric/35 bg-lime-electric/10 text-lime-glow',
        label: 'Connected',
      };
    case 'Synchronizing':
      return {
        dot: 'bg-violet-soft animate-pulse',
        pill: 'border-violet-subtle/40 bg-violet-subtle/15 text-violet-soft',
        label: 'Synchronizing',
      };
    case 'Reconnecting':
      return {
        dot: 'bg-amber-400 animate-pulse',
        pill: 'border-amber-400/40 bg-amber-400/15 text-amber-300',
        label: 'Reconnecting',
      };
    default:
      return {
        dot: 'bg-rose-500',
        pill: 'border-rose-500/40 bg-rose-500/15 text-rose-300',
        label: 'Offline',
      };
  }
}

export function filterBallsByCycle(balls, match, cycleScope = 'current') {
  if (!Array.isArray(balls)) return [];
  if (cycleScope === 'all' || !match || typeof match.cycleNumber !== 'number') {
    return balls;
  }
  return balls.filter((b) => b.cycleNumber === match.cycleNumber);
}

export function mergeSortedUniqueBalls(existing, incoming, maxSize = 800) {
  const bySeq = new Map();
  for (const b of existing || []) {
    if (b && typeof b.seq === 'number') bySeq.set(b.seq, b);
  }
  for (const b of incoming || []) {
    if (b && typeof b.seq === 'number' && !bySeq.has(b.seq)) {
      bySeq.set(b.seq, b);
    }
  }
  const sorted = Array.from(bySeq.values()).sort((a, b) => a.seq - b.seq);
  return maxSize > 0 ? sorted.slice(-maxSize) : sorted;
}

export function getMatchStatusBadgeMeta(status) {
  const normalized = String(status || '').toUpperCase();
  if (normalized === 'PAUSED') {
    return {
      label: 'Paused',
      pill: 'border-amber-400/45 bg-amber-400/15 text-amber-300',
      dot: 'bg-amber-400',
    };
  }
  if (normalized === 'COMPLETED') {
    return {
      label: 'Result',
      pill: 'border-slate-500/45 bg-slate-700/35 text-slate-200',
      dot: 'bg-slate-400',
    };
  }
  return {
    label: 'Live',
    pill: 'border-lime-electric/40 bg-lime-electric/10 text-lime-glow',
    dot: 'bg-lime-electric pulse-live',
  };
}

export function getAiProviderMeta(provider) {
  const raw = String(provider || '').trim();
  const lower = raw.toLowerCase();
  if (!raw || lower === 'error') {
    return { label: raw || 'unavailable', isFallback: true, pill: 'border-rose-500/40 bg-rose-500/10 text-rose-300' };
  }
  if (lower.includes('deterministic') || lower.includes('fallback') || lower.includes('rule')) {
    return { label: `Fallback · ${raw}`, isFallback: true, pill: 'border-amber-400/35 bg-amber-400/10 text-amber-200' };
  }
  return { label: `AI · ${raw}`, isFallback: false, pill: 'border-violet-subtle/40 bg-violet-subtle/15 text-violet-soft' };
}
