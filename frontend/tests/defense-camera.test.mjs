import { test } from 'node:test';
import assert from 'node:assert/strict';
import { DefenseCamera } from '../src/defenseCamera.mjs';

const rules = { width: 1600, height: 900, columns: 3 };
const screen = { width: 800, height: 450 };

test('drag holds the grabbed world point under the cursor and stops on release', () => {
  const camera = new DefenseCamera(rules, 6, 1);
  camera.update(screen, 1 / 60);
  const start = camera.local(1, { x: 450, y: 300 });
  camera.grab(450, 300);
  camera.pan(300, 225);
  camera.update(screen, 1 / 60);
  assert.deepEqual(camera.local(1, { x: 300, y: 225 }), start);
  camera.reset();
  camera.pan(0, 0);
  camera.update(screen, 1 / 30);
  assert.deepEqual(camera.local(1, { x: 300, y: 225 }), start);
});

test('drag interrupts focus, respects map bounds and projects clicks after resize', () => {
  const camera = new DefenseCamera(rules, 6, 0);
  camera.focus = camera.teamCenter(2);
  camera.update(screen, .05);
  camera.grab(100, 50);
  camera.pan(-5000, -5000);
  camera.update({ width: 400, height: 800 }, .05);
  assert.deepEqual(camera.local(5, { x: 200, y: 400 }), { x: 800, y: 450 });
  assert.deepEqual(camera.local(0, { x: 200, y: 400 }), { x: 4000, y: 1350 });
  camera.pan(-4950, -4950);
  camera.update({ width: 400, height: 800 }, .05);
  assert.deepEqual(camera.local(5, { x: 200, y: 400 }), { x: 600, y: 250 });
});
