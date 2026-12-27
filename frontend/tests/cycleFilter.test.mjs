import test from 'node:test';
import assert from 'node:assert/strict';
import { filterBallsByCycle, mergeSortedUniqueBalls } from '../src/utils/formatters.js';

const sampleBalls = [
  { seq: 4499, cycleNumber: 20, innings: 1, scoreRuns: 99, scoreWickets: 6, scoreOvers: '11.3' },
  { seq: 4500, cycleNumber: 20, innings: 1, scoreRuns: 101, scoreWickets: 6, scoreOvers: '11.4' },
  { seq: 4580, cycleNumber: 21, innings: 1, scoreRuns: 117, scoreWickets: 4, scoreOvers: '12.1' },
  { seq: 4581, cycleNumber: 21, innings: 1, scoreRuns: 118, scoreWickets: 4, scoreOvers: '12.2' },
];

test('filterBallsByCycle shows only current cycle by default', () => {
  const match = { id: 'demo', cycleNumber: 21, currentInnings: 1 };
  const current = filterBallsByCycle(sampleBalls, match, 'current');
  assert.equal(current.length, 2);
  assert.deepEqual(current.map((b) => b.seq), [4580, 4581]);
  assert.equal(current[current.length - 1].scoreRuns, 118);
  assert.equal(current[current.length - 1].scoreWickets, 4);
});

test('filterBallsByCycle returns historical deliveries when All Cycles selected', () => {
  const match = { id: 'demo', cycleNumber: 21, currentInnings: 1 };
  const all = filterBallsByCycle(sampleBalls, match, 'all');
  assert.equal(all.length, 4);
  assert.deepEqual(all.map((b) => b.cycleNumber), [20, 20, 21, 21]);
});

test('mergeSortedUniqueBalls deduplicates, sorts ascending, and keeps latest tail', () => {
  const existing = [{ seq: 500, cycleNumber: 2 }, { seq: 502, cycleNumber: 2 }];
  const incoming = [{ seq: 501, cycleNumber: 2 }, { seq: 502, cycleNumber: 2 }, { seq: 503, cycleNumber: 3 }];
  const merged = mergeSortedUniqueBalls(existing, incoming, 3);
  assert.deepEqual(merged.map((b) => b.seq), [501, 502, 503]);
});
