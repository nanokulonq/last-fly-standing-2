import { test } from 'node:test';
import assert from 'node:assert/strict';
import { DefenseCamera } from '../src/defenseCamera.mjs';
import { DefenseMovement } from '../src/defenseMovement.mjs';

const screen = { width: 800, height: 450 };
const start = { x: 400, y: 225 };
const end = { x: 500, y: 325 };

function setup() {
  const camera = new DefenseCamera({ width: 3920, height: 3144, columns: 3 }, 6, 4);
  camera.update(screen, .016);
  camera.wheel(-600, 400, 0);
  camera.update(screen, 1);
  const orders = [];
  const movement = new DefenseMovement(camera, 4, 3, order => orders.push(order));
  return { camera, orders, movement };
}

test('right hold sends immediately, coalesces movement and finishes at the release point', () => {
  const { movement, orders } = setup();
  movement.press(1, start, 0);
  assert.deepEqual(orders, [{ type: 'move', epoch: 3, seq: 1, x: 1960, y: 450 }]);
  movement.update({ x: 450, y: 280 }, 20);
  movement.update(end, 50);
  movement.update(end, 100);
  assert.equal(orders.length, 2);
  assert.deepEqual(orders[1], { type: 'move', epoch: 3, seq: 2, x: 2160, y: 650 });
  movement.release(start);
  movement.update(end, 200);
  assert.equal(orders.length, 3);
  assert.deepEqual(orders[2], { ...orders[0], seq: 3 });
});

test('a click sends once, a cancelled hold never resumes, and new presses keep the sequence', () => {
  const { movement, orders } = setup();
  movement.press(1, start, 0);
  movement.release(start);
  movement.press(1, end, 10);
  movement.cancel();
  movement.update(start, 100);
  movement.release(start);
  assert.deepEqual(orders.map(o => o.seq), [1, 2]);
});

test('hold projects through zoom and ignores neighboring areas until the pointer returns', () => {
  const { camera, movement, orders } = setup();
  movement.press(1, start, 0);
  camera.wheel(600, start.x, start.y);
  camera.update(screen, 1);
  movement.update(start, 1000);
  assert.equal(orders[1].y, camera.local(4, start).y);
  movement.update({ x: 10, y: 100 }, 1100);
  assert.equal(orders.length, 2);
  movement.update(end, 1200);
  assert.equal(orders[2].x, camera.local(4, end).x);
});
