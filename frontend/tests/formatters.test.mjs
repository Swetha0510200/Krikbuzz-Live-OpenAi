import test from 'node:test';
import assert from 'node:assert/strict';
import {
  getAiProviderMeta,
  getBallChipStyle,
  getBallShortLabel,
  getConnectionBadgeMeta,
  getMatchStatusBadgeMeta,
} from '../src/utils/formatters.js';

test('getBallShortLabel formats wickets, extras, and normal runs accurately', () => {
  assert.equal(getBallShortLabel({ wicket: true, extraType: 'NONE', runsBatter: 0 }), 'W');
  assert.equal(getBallShortLabel({ wicket: false, extraType: 'WIDE', runsExtras: 1 }), 'wd');
  assert.equal(getBallShortLabel({ wicket: false, extraType: 'WIDE', runsExtras: 2 }), '2wd');
  assert.equal(getBallShortLabel({ wicket: false, extraType: 'NO_BALL', runsBatter: 4 }), '4nb');
  assert.equal(getBallShortLabel({ wicket: false, extraType: 'NO_BALL', runsBatter: 0 }), 'nb');
  assert.equal(getBallShortLabel({ wicket: false, extraType: 'BYE', runsExtras: 1 }), '1b');
  assert.equal(getBallShortLabel({ wicket: false, extraType: 'LEG_BYE', runsExtras: 2 }), '2lb');
  assert.equal(getBallShortLabel({ wicket: false, extraType: 'NONE', runsBatter: 6 }), '6');
  assert.equal(getBallShortLabel({ wicket: false, extraType: 'NONE', runsBatter: 0 }), '0');
});

test('getBallChipStyle distinguishes wickets, sixes, fours, extras, and dots', () => {
  assert.match(getBallChipStyle({ wicket: true }), /rose/);
  assert.match(getBallChipStyle({ boundaryType: 'SIX' }), /lime/);
  assert.match(getBallChipStyle({ boundaryType: 'FOUR' }), /sky/);
  assert.match(getBallChipStyle({ extraType: 'WIDE' }), /amber/);
  assert.match(getBallChipStyle({ extraType: 'NONE', runsTotal: 0 }), /slate-800/);
});

test('getConnectionBadgeMeta returns all four official connection states', () => {
  assert.equal(getConnectionBadgeMeta('Connected').label, 'Connected');
  assert.equal(getConnectionBadgeMeta('Synchronizing').label, 'Synchronizing');
  assert.equal(getConnectionBadgeMeta('Reconnecting').label, 'Reconnecting');
  assert.equal(getConnectionBadgeMeta('Offline').label, 'Offline');
});

test('getMatchStatusBadgeMeta never shows pulsing Live badge when PAUSED', () => {
  const paused = getMatchStatusBadgeMeta('PAUSED');
  assert.equal(paused.label, 'Paused');
  assert.match(paused.pill, /amber/);
  assert.doesNotMatch(paused.dot, /pulse-live/);

  const completed = getMatchStatusBadgeMeta('COMPLETED');
  assert.equal(completed.label, 'Result');
  assert.doesNotMatch(completed.dot, /pulse-live/);

  const live = getMatchStatusBadgeMeta('LIVE');
  assert.equal(live.label, 'Live');
  assert.match(live.dot, /pulse-live/);
});

test('getAiProviderMeta distinguishes fallback responses from live LLM responses', () => {
  const fallback = getAiProviderMeta('deterministic-sql');
  assert.equal(fallback.isFallback, true);
  assert.match(fallback.label, /Fallback/);

  const ruleFallback = getAiProviderMeta('rule-fallback');
  assert.equal(ruleFallback.isFallback, true);

  const liveLlm = getAiProviderMeta('groq');
  assert.equal(liveLlm.isFallback, false);
  assert.match(liveLlm.label, /AI/);
});
