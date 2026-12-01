import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ArenaCamera, ARENA_WIDTH, ARENA_HEIGHT, VIEW_WIDTH, VIEW_HEIGHT, cursorWorldX, cursorWorldY } from '../src/arenaGeometry.mjs';
import { clipKirillMovement } from '../src/protocol.mjs';

test('fixed viewport follows players exactly at every wall and on teleports', () => {
  const camera = new ArenaCamera();
  assert.equal(ARENA_WIDTH * ARENA_HEIGHT, VIEW_WIDTH * VIEW_HEIGHT * 4);
  for (const [x, y] of [[20, 20], [3820, 20], [3820, 2140], [20, 2140], [2500, 1700]]) {
    camera.update(x, y, null);
    assert.equal(x + VIEW_WIDTH / 2 - camera.x, VIEW_WIDTH / 2);
    assert.equal(y + VIEW_HEIGHT / 2 - camera.y, VIEW_HEIGHT / 2);
  }
});

test('stationary screen cursor tracks the camera and current canvas rectangle without distorting outside aim', () => {
  const rect = { left: 100, top: 50, width: 960, height: 540 };
  assert.equal(cursorWorldX(580, rect, 2500), 2500);
  assert.equal(cursorWorldY(320, rect, 1700), 1700);
  assert.equal(cursorWorldX(580, rect, 2800), 2800);
  assert.equal(cursorWorldY(320, rect, 1800), 1800);
  assert.equal(cursorWorldX(100, rect, 20), -940);
  assert.equal(cursorWorldY(50, rect, 20), -520);
  assert.equal(cursorWorldX(1060, rect, 3820), 4780);
  assert.equal(cursorWorldY(590, rect, 2140), 2680);
  // Resizing stretches each axis independently, preserving the logical view.
  assert.equal(cursorWorldX(580, { ...rect, width: 1920 }, 2500), 2020);
  assert.equal(cursorWorldY(320, { ...rect, height: 1080 }, 1700), 1430);
});

test('cutscene pans smoothly and returns before combat, including a one-second transformation', () => {
  for (const duration of [1, 3, 4]) {
    const camera = new ArenaCamera(); camera.reset(3200, 1800);
    const cue = { key: 'scene', age: 0, duration, x: 1200, y: 600, hold: false };
    camera.update(3200, 1800, cue); assert.equal(camera.x, 3200);
    cue.age = .2; camera.update(3200, 1800, cue); assert.equal(camera.x, 2200);
    cue.age = .4; camera.update(3200, 1800, cue); assert.equal(camera.x, 1200);
    cue.age = duration - .2; camera.update(3200, 1800, cue); assert.ok(Math.abs(camera.x - 2200) < 1e-8);
    cue.age = duration; camera.update(3200, 1800, cue); assert.equal(camera.x, 3200); assert.equal(camera.y, 1800);
    camera.update(3210, 1805, null); assert.equal(camera.x, 3210); assert.equal(camera.y, 1805);
  }
});

test('absorption flows into revival from the current focus and resets cannot retain an old scene', () => {
  const camera = new ArenaCamera(); camera.reset(3200, 1800);
  const cue = { key: 'absorption', age: 4, duration: 4, x: 1400, y: 1500, hold: true };
  camera.update(3200, 1800, cue); assert.equal(camera.x, 1400); assert.equal(camera.y, 1500);
  Object.assign(cue, { key: 'revival', age: 0, duration: 3, x: 1920, y: 190, hold: false });
  camera.update(3200, 1800, cue); assert.equal(camera.x, 1400); assert.equal(camera.y, 1500);
  cue.age = .2; camera.update(3200, 1800, cue); assert.equal(camera.x, 1660); assert.equal(camera.y, 845);
  camera.reset(2500, 1100); cue.age = 0;
  camera.update(2500, 1100, cue); assert.equal(camera.x, 2500); assert.equal(camera.y, 1100);
  cue.age = 3; camera.update(2500, 1100, cue); assert.equal(camera.x, 2500); assert.equal(camera.y, 1100);
});

test('Kirill presentation collision works in the new right and bottom halves', () => {
  const contact = clipKirillMovement(3300, 1800, 3400, 1800, 3400, 1800, 51, 91);
  assert.ok(contact && contact.x > 3200 && contact.x < 3330);
  assert.equal(contact.y, 1800);
});
