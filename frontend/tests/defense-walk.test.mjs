import { test } from 'node:test';
import assert from 'node:assert/strict';
import { combineRotation, DefenseWalk } from '../src/defenseWalk.mjs';

test('the upward-facing cutter follows mirrored bends, including a stationary join and the exit', () => {
  for (const side of [-1, 1]) {
    const path = [{ x: 0, y: 0 }, { x: 0, y: 500 }, { x: side * 500, y: 500 }, { x: side * 500, y: 0 }];
    const angle = (x, y) => combineRotation(path, side * x, y);
    assert.equal(angle(0, 0), Math.PI);
    assert.equal(angle(20, 480), side * .75 * Math.PI);
    assert.equal(angle(250, 500), side * Math.PI / 2);
    assert.equal(angle(480, 480), side * Math.PI / 4);
    assert.equal(angle(500, 0), 0);
  }
});

test('mirrored lanes keep their heading through vertical runs and turn with the route', () => {
  for (const side of [-1, 1]) {
    const walk = new DefenseWalk(0, 0, side);
    walk.move(0, 40);
    walk.move(3 * side, 44);
    assert.equal(walk.facing, side);
    assert.equal(walk.distance, 45);
    walk.move(-17 * side, 44);
    walk.move(-17 * side, 35);
    assert.equal(walk.facing, -side);
    assert.equal(walk.distance, 74);
  }
});

test('step phase depends on actual travel, including slower samples and stops', () => {
  const walk = new DefenseWalk(100, 50, 1);
  walk.move(90, 50);
  walk.move(83, 50);
  for (let i = 0; i < 60; i++) walk.move(83, 50);
  assert.equal(walk.distance, 17);
  assert.equal(walk.facing, -1);
});
