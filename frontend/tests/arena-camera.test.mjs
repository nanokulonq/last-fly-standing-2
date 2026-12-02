import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ArenaCamera, ARENA_WIDTH, ARENA_HEIGHT, VIEW_WIDTH, VIEW_HEIGHT, cursorWorldX, cursorWorldY } from '../src/arenaGeometry.mjs';
import { clipKirillMovement } from '../src/protocol.mjs';

test('fixed viewport settles at every wall without clamping the camera', () => {
  const camera = new ArenaCamera();
  assert.equal(ARENA_WIDTH * ARENA_HEIGHT, VIEW_WIDTH * VIEW_HEIGHT * 4);
  for (const [x, y] of [[20, 20], [3820, 20], [3820, 2140], [20, 2140], [2500, 1700]]) {
    camera.update(x, y, null, 2);
    assert.ok(Math.abs(x + VIEW_WIDTH / 2 - camera.x - VIEW_WIDTH / 2) < .001);
    assert.ok(Math.abs(y + VIEW_HEIGHT / 2 - camera.y - VIEW_HEIGHT / 2) < .001);
  }
});

test('Blink moves the target immediately while the camera catches up monotonically', () => {
  const camera = new ArenaCamera(); camera.reset(1200, 700);
  for (let frame = 0; frame < 60; frame++) {
    const oldX = camera.x, oldY = camera.y;
    camera.update(2200, 1200, null, 1 / 60);
    assert.ok(camera.x > oldX && camera.x < 2200);
    assert.ok(camera.y > oldY && camera.y < 1200);
    if (frame === 0) assert.ok(camera.x < 1400, 'First render must not snap near the destination');
  }
  assert.ok(Math.hypot(camera.x - 2200, camera.y - 1200) < .5);
});

test('tongue displacement stays smooth while moving and settles after the pull ends', () => {
  const camera = new ArenaCamera(); camera.reset(2600, 1080);
  for (let frame = 1; frame <= 15; frame++) {
    const targetX = 2600 - frame * 40, oldX = camera.x;
    camera.update(targetX, 1080, null, 1 / 60);
    assert.ok(camera.x > targetX && camera.x < oldX);
  }
  assert.ok(camera.x > 2000 && camera.x < 2300);
  for (let frame = 0; frame < 60; frame++) camera.update(2000, 1080, null, 1 / 60);
  assert.ok(Math.abs(camera.x - 2000) < .1);
  assert.equal(camera.y, 1080);
});

test('follow speed is independent of frame rate and elapsed presentation time is not capped', () => {
  const positions = [30, 60, 144].map(fps => {
    const camera = new ArenaCamera(); camera.reset(100, 200);
    for (let frame = 0; frame < fps / 2; frame++) camera.update(2100, 1200, null, 1 / fps);
    return camera;
  });
  for (const camera of positions) {
    assert.ok(Math.abs(camera.x - positions[0].x) < 1e-8);
    assert.ok(Math.abs(camera.y - positions[0].y) < 1e-8);
  }
  const camera = new ArenaCamera(); camera.reset(100, 200);
  camera.update(2100, 1200, null, 0); assert.equal(camera.x, 100);
  camera.update(2100, 1200, null, 2);
  assert.ok(Math.hypot(camera.x - 2100, camera.y - 1200) < .001);
  camera.reset(20, 2140); camera.update(20, 2140, null, 1 / 60);
  assert.equal(camera.x, 20); assert.equal(camera.y, 2140);
});

test('cursor world position follows the lagging camera rather than the teleported actor', () => {
  const camera = new ArenaCamera(); camera.reset(1200, 700);
  camera.update(2200, 1200, null, 1 / 60);
  const rect = { left: 100, top: 50, width: 960, height: 540 };
  const aimX = cursorWorldX(580, rect, camera.x), aimY = cursorWorldY(320, rect, camera.y);
  assert.equal(aimX, camera.x); assert.equal(aimY, camera.y);
  assert.ok(aimX < 2200 && aimY < 1200);
  assert.equal((aimX - camera.x + VIEW_WIDTH / 2) / VIEW_WIDTH * rect.width + rect.left, 580);
  assert.equal((aimY - camera.y + VIEW_HEIGHT / 2) / VIEW_HEIGHT * rect.height + rect.top, 320);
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
    camera.update(3200, 1800, cue, 1 / 60); assert.equal(camera.x, 3200);
    cue.age = .2; camera.update(3200, 1800, cue, 1 / 60); assert.equal(camera.x, 2200);
    cue.age = .4; camera.update(3200, 1800, cue, 1 / 60); assert.equal(camera.x, 1200);
    cue.age = duration - .2; camera.update(3200, 1800, cue, 1 / 60); assert.ok(Math.abs(camera.x - 2200) < 1e-8);
    cue.age = duration; camera.update(3200, 1800, cue, 1 / 60); assert.equal(camera.x, 3200); assert.equal(camera.y, 1800);
    camera.update(3210, 1805, null, 1 / 60); assert.ok(camera.x > 3200 && camera.x < 3210); assert.ok(camera.y > 1800 && camera.y < 1805);
  }
});

test('absorption flows into revival from the current focus and resets cannot retain an old scene', () => {
  const camera = new ArenaCamera(); camera.reset(3200, 1800);
  const cue = { key: 'absorption', age: 4, duration: 4, x: 1400, y: 1500, hold: true };
  camera.update(3200, 1800, cue, 1 / 60); assert.equal(camera.x, 1400); assert.equal(camera.y, 1500);
  Object.assign(cue, { key: 'revival', age: 0, duration: 3, x: 1920, y: 190, hold: false });
  camera.update(3200, 1800, cue, 1 / 60); assert.equal(camera.x, 1400); assert.equal(camera.y, 1500);
  cue.age = .2; camera.update(3200, 1800, cue, 1 / 60); assert.equal(camera.x, 1660); assert.equal(camera.y, 845);
  camera.reset(2500, 1100); cue.age = 0;
  camera.update(2500, 1100, cue, 1 / 60); assert.equal(camera.x, 2500); assert.equal(camera.y, 1100);
  cue.age = 3; camera.update(2500, 1100, cue, 1 / 60); assert.equal(camera.x, 2500); assert.equal(camera.y, 1100);
});

test('Kirill presentation collision works in the new right and bottom halves', () => {
  const contact = clipKirillMovement(3300, 1800, 3400, 1800, 3400, 1800, 51, 91);
  assert.ok(contact && contact.x > 3200 && contact.x < 3330);
  assert.equal(contact.y, 1800);
});
