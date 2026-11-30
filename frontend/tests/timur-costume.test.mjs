import assert from 'node:assert/strict';
import { test } from 'node:test';
import { timurDirtLevel } from '../src/timurCostume.mjs';

test('Timur gets dirtier at inclusive thresholds and starts each round clean', () => {
  const maxHp = 150;
  for (const [hp, level] of [[150, 0], [121, 0], [120, 1], [91, 1], [90, 2], [61, 2], [60, 3], [31, 3], [30, 4], [0, 4], [150, 0]]) {
    assert.equal(timurDirtLevel(hp, maxHp), level, `${hp}/${maxHp} HP`);
  }
});

test('Timur uses the configured maximum and the precision of network HP', () => {
  const maxHp = 7.3;
  for (const [fraction, level] of [[.8, 1], [.6, 2], [.4, 3], [.2, 4]]) {
    const threshold = maxHp * fraction;
    assert.equal(timurDirtLevel(Math.fround(threshold + .001), maxHp), level - 1);
    assert.equal(timurDirtLevel(Math.fround(threshold), maxHp), level);
  }
  assert.equal(timurDirtLevel(19, 100), 4, 'a large hit can enter the final level directly');
});
