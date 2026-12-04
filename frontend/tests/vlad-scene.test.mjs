import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ArenaCamera } from '../src/arenaGeometry.mjs';
import { vladCameraCue } from '../src/vladScene.mjs';
import { defaultSettings } from '../src/generated/settings.mjs';

test('arrival holds one group focus through moving network frames and the former 1.6s switch', () => {
  for (const [x, y] of [[1920, 1080], [90, 200], [3750, 1960]]) {
    for (const duration of [3, 6, 15]) for (const fps of [30, 60, 144]) {
      const settings = { ...defaultSettings, vladGothArrivalDuration: duration };
      const camera = new ArenaCamera(); camera.reset(x + 150, y + 100);
      const state = { phase: 3, started: 120, goths: [{ x: 120, y: 120 }] }, cue = {};
      let focus;
      for (let frame = 0; frame <= duration * fps; frame++) {
        const age = frame / fps;
        // Server coordinates jump at 20 Hz. They must never drive this focus.
        state.goths[0].x = 120 + Math.floor(age * 20) * 15;
        const tick = 120 + Math.floor(age * 20) * 3;
        assert.ok(vladCameraCue(cue, state, x, y, tick, age - (tick - 120) / 60, settings));
        camera.update(x + 150, y + 100, cue, 1 / fps);
        if (age >= .4 && age <= duration - .4) {
          focus ??= [camera.x, camera.y];
          assert.deepEqual([camera.x, camera.y], focus);
        }
      }
      assert.equal(camera.x, x + 150); assert.equal(camera.y, y + 100);
    }
  }
});

test('other Vlad scenes keep boss focus and combat releases the cue', () => {
  const cue = {};
  for (const phase of [1, 5]) {
    assert.ok(vladCameraCue(cue, { phase, started: 60 }, 2200, 800, 120, .025, defaultSettings));
    assert.equal(cue.x, 2200); assert.equal(cue.y, 800); assert.equal(cue.age, 1.025);
  }
  for (const phase of [0, 2, 4, 6]) assert.equal(vladCameraCue(cue, { phase }, 0, 0, 0, 0, defaultSettings), false);
  assert.equal(vladCameraCue(cue, null, 0, 0, 0, 0, defaultSettings), false);
});
