import { test } from 'node:test';
import assert from 'node:assert/strict';
import { tongueSample } from '../src/tongueMotion.mjs';

test('authoritative cancellation immediately removes warning, active tongue and retraction at every render alpha', () => {
  const idle = { phase: 0, attackId: 7, time: 0 };
  for (const phase of [1, 2, 3, 4]) {
    const previous = { phase, attackId: 7, time: .2 };
    for (const alpha of [0, .1, .5, 1]) assert.equal(tongueSample(idle, previous, alpha), idle);
  }
});

test('ordinary attack transitions retain the sampled timing and a cancelled attack cannot resume', () => {
  const warning = { phase: 1, attackId: 8, time: 0 };
  const active = { phase: 2, attackId: 8, time: 0 };
  assert.equal(tongueSample(active, warning, 0), warning);
  assert.equal(tongueSample(active, warning, 1), active);
  const idle = { phase: 0, attackId: 8, time: .2 };
  assert.equal(tongueSample(idle, active, 0), idle);
  assert.equal(tongueSample(idle, idle, .5), idle);
});
