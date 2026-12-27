import React from 'react';
import { getConnectionBadgeMeta } from '../utils/formatters';

export default function ConnectionBadge({ state, lastSeq, recoveredCount }) {
  const meta = getConnectionBadgeMeta(state);
  return (
    <div className="flex flex-wrap items-center gap-2">
      <span
        role="status"
        aria-live="polite"
        className={`inline-flex items-center gap-2 rounded-full border px-3 py-1 text-xs font-semibold ${meta.pill}`}
      >
        <span className={`h-2 w-2 rounded-full ${meta.dot}`} />
        {meta.label}
      </span>
      <span className="inline-flex items-center rounded-full border border-line bg-surface-elevated px-2.5 py-1 font-mono text-[11px] font-medium text-slate-300 tabular-nums">
        SEQ #{lastSeq}
      </span>
      {recoveredCount > 0 && (
        <span className="inline-flex items-center rounded-full border border-violet-subtle/40 bg-violet-subtle/15 px-2.5 py-1 text-[11px] font-medium text-violet-soft">
          Recovered +{recoveredCount}
        </span>
      )}
    </div>
  );
}
