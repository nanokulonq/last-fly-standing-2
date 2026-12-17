import { test } from 'node:test';
import assert from 'node:assert/strict';
import { DefenseCamera } from '../src/defenseCamera.mjs';

const rules = { width: 1600, height: 900, columns: 3 };
const screen = { width: 800, height: 450 };
const winding = { width: 2160, height: 3097, columns: 3 };

function settle(camera, viewport = screen) {
  for (let i = 0; i < 80; i++) camera.update(viewport, .05);
}

test('wheel starts at the old scale and smoothly fits one whole area, including after resize', () => {
  for (let team = 0; team < 6; team++) {
    const camera = new DefenseCamera(winding, 6, team);
    camera.update(screen, .016);
    assert.equal(camera.scale, .5);
    assert.deepEqual(camera.local(team, { x: 400, y: 0 }), { x: 1080, y: 0 });
    camera.wheel(1200, 400, 225);
    camera.update(screen, .016);
    assert.ok(camera.scale < .5 && camera.scale > screen.height / winding.height);
    for (const viewport of [screen, { width: 400, height: 800 }]) {
      settle(camera, viewport);
      const { width, height } = viewport;
      assert.ok(Math.abs(camera.scale - Math.min(width / winding.width, height / winding.height)) < 1e-8);
      const center = camera.local(team, { x: width / 2, y: height / 2 });
      assert.ok(Math.abs(center.x - 1080) < .001 && Math.abs(center.y - 1548.5) < .001);
    }
  }
});

test('zoom-in keeps a build cell under the pointer and drag can reach the last corner', () => {
  const camera = new DefenseCamera(winding, 6, 1);
  camera.wheel(600, 400, 225);
  settle(camera);
  const pointer = { x: 400 + (658 - 1080) * camera.scale, y: 225 + (1135 - 1548.5) * camera.scale };
  camera.wheel(-1200, pointer.x, pointer.y);
  for (let i = 0; i < 30; i++) {
    camera.update(screen, .05);
    const point = camera.local(1, pointer);
    assert.ok(Math.abs(point.x - 658) < .001 && Math.abs(point.y - 1135) < .001);
  }
  assert.equal(camera.scale, .5);
  camera.grab(400, 225);
  camera.pan(-5000, -5000);
  camera.update(screen, .05);
  assert.deepEqual(camera.local(5, { x: 800, y: 450 }), { x: 2160, y: 3097 });
});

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
