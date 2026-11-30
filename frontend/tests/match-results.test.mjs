import test from 'node:test';
import assert from 'node:assert/strict';
import { rankResults, survivalTime } from '../src/resultsRanking.mjs';

test('rankings sort each metric independently, share tied ranks and preserve the room results', () => {
  const results = [
    { id: 3, name: 'Third', damage: 9.5, survivalSeconds: 30 },
    { id: 2, name: 'Second', damage: 20, survivalSeconds: 10 },
    { id: 1, name: 'First', damage: 20, survivalSeconds: 20 },
    { id: 4, name: 'Fourth', damage: 0, survivalSeconds: 10 },
  ];
  const original = structuredClone(results);
  assert.deepEqual(rankResults(results, 'damage').map(p => [p.id, p.rank]), [[1, 1], [2, 1], [3, 3], [4, 4]]);
  assert.deepEqual(rankResults(results, 'survivalSeconds').map(p => [p.id, p.rank]), [[3, 1], [1, 2], [2, 3], [4, 3]]);
  assert.deepEqual(results, original);
  assert.deepEqual(rankResults([], 'damage'), []);
});

test('survival display preserves tenths, minute boundaries and long matches', () => {
  assert.equal(survivalTime(0), '00:00.0');
  assert.equal(survivalTime(59.99), '00:59.9');
  assert.equal(survivalTime(60), '01:00.0');
  assert.equal(survivalTime(13 * (1 / 60)), '00:00.2');
  assert.equal(survivalTime(6000.5), '100:00.5');
});
