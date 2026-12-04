import test from 'node:test';
import assert from 'node:assert/strict';
import { bossActionScale } from '../src/bossTime.mjs';

test('attack extrapolation ignores partial cold but retains team time and the stun gate', () => {
  for (const movement of [1, .97, .7, .5, .35, .01]) {
    assert.equal(bossActionScale(movement, 0, 60), 1);
    assert.equal(bossActionScale(movement / 2, 61, 60), .5);
    assert.equal(bossActionScale(movement, 60, 60), 1);
  }
  assert.equal(bossActionScale(0, 0, 60), 0);
  assert.equal(bossActionScale(0, 100, 60), 0);
});
