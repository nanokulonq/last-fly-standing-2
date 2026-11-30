import { test } from 'node:test';
import assert from 'node:assert/strict';
import { FlyMotion } from '../src/flyMotion.mjs';

const near = (a, b) => assert.ok(Math.abs(a - b) < 1e-10, `${a} != ${b}`);

test('flight matches reference flap and bob with six wing cycles per second', () => {
  const fly = new FlyMotion();
  for (let i = 1; i <= 240; i++) {
    fly.update(1 / 240);
    near(fly.flap, .55 + Math.sin(i / 240 * 6 * Math.PI * 2) * .57);
    near(fly.bob, Math.sin(i / 240 / .11) * 2.5);
  }
  near(fly.flap, .55);
  fly.update(1 / 24); near(fly.flap, 1.12);
});

test('wing and bob timing are independent of frame rate', () => {
  const slow = new FlyMotion(), fast = new FlyMotion();
  for (let i = 0; i < 30; i++) slow.update(1 / 30);
  for (let i = 0; i < 144; i++) fast.update(1 / 144);
  near(slow.flap, fast.flap); near(slow.bob, fast.bob);
});

test('dead flies stop bobbing and flapping', () => {
  const fly = new FlyMotion(); fly.update(.1);
  fly.update(.5, false);
  near(fly.flap, .99); near(fly.bob, 0);
});
