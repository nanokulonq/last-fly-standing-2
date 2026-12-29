import test from 'node:test';
import assert from 'node:assert/strict';
import { moveWave, waveDrop } from '../src/defenseWaves.mjs';

test('moving to a numbered slot shifts intervening waves and retains row identity', () => {
  const rows = Object.freeze([1, 2, 3, 4, 5, 6].map(id => ({ id })));
  const next = moveWave(rows, 0, 4);
  assert.deepEqual(next.map(row => row.id), [2, 3, 4, 5, 1, 6]);
  assert.equal(next[4], rows[0]);
  assert.deepEqual(moveWave(next, 4, 0), rows);
  for (const to of [-1, 2, rows.length]) assert.equal(moveWave(rows, 2, to), rows);
});

test('wave drop respects scroll offset, sticky header, compact layout and leaving the list', () => {
  const bounds = { top: 100, bottom: 400, left: 40, right: 750 };
  const drop = (y, x = 70) => waveDrop(x, y, bounds, 30, [80, 130, 180, 230, 330, 380, 430]);
  assert.deepEqual(drop(250), { index: 4, scroll: 0 });
  assert.equal(drop(110).index, 2);
  assert.ok(drop(110).scroll < 0);
  assert.ok(drop(395).scroll > 0);
  assert.deepEqual(drop(300, 30), { index: -1, scroll: 0 });
  assert.deepEqual(drop(405), { index: -1, scroll: 0 });
  assert.equal(drop(320).index, 4);
  assert.equal(drop(330).index, 5);
  assert.equal(waveDrop(70, 260, bounds, 0, [268, 604, 772]).index, 0);
  assert.equal(waveDrop(70, 270, bounds, 0, [268, 604, 772]).index, 1);
});
