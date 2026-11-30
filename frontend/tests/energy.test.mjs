import { test } from 'node:test';
import assert from 'node:assert/strict';
import { chargeAt, recoilAt, EffectPool } from '../src/energyMotion.mjs';

test('reference charge and recoil boundaries use seconds and expire after stalls', () => {
  assert.equal(chargeAt(-.01), 0); assert.equal(chargeAt(0), 0);
  assert.equal(chargeAt(.04), .5); assert.equal(chargeAt(.08), 1);
  assert.equal(chargeAt(.169), 1); assert.equal(chargeAt(.17), 0); assert.equal(chargeAt(30), 0);
  assert.equal(recoilAt(0), 0); assert.equal(recoilAt(.07), 1);
  assert.equal(recoilAt(.14), 0); assert.equal(recoilAt(30), 0);
  assert.equal(chargeAt(.1, .4, .2), .5); assert.equal(recoilAt(.2, .4), 1);
});

test('VFX pool is bounded and reuses every object across sustained bursts and resets', () => {
  let allocations = 0;
  const pool = new EffectPool(3, () => ({ id: ++allocations }));
  const first = [pool.acquire(), pool.acquire(), pool.acquire()];
  assert.equal(pool.acquire(), undefined); assert.equal(allocations, 3);
  const removed = pool.release(1);
  assert.equal(pool.active.length, 2); assert.ok(pool.active.includes(first[2]));
  assert.equal(pool.acquire(), removed);
  for (let round = 0; round < 1000; round++) {
    pool.clear(); assert.equal(pool.active.length, 0);
    const reused = new Set([pool.acquire(), pool.acquire(), pool.acquire()]);
    assert.equal(reused.size, 3); assert.ok(first.every(item => reused.has(item)));
    assert.equal(pool.acquire(), undefined);
  }
  assert.equal(pool.allocated, 3); assert.equal(allocations, 3);
});

test('disabled decorative pool allocates nothing', () => {
  const pool = new EffectPool(0, () => { throw new Error('Must not allocate'); });
  assert.equal(pool.acquire(), undefined); pool.clear(); assert.equal(pool.allocated, 0);
});
