import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ArenaCamera } from '../src/arenaGeometry.mjs';
import { BrunoPhase, FightPhase } from '../src/protocol.mjs';
import { primaryCameraTarget, timurCameraTarget, mentorCameraTarget } from '../src/views/spectatorCamera.mjs';

const frame = () => ({ bossX: 1200, bossY: 700, alpha: .25, world: {
  bossHp: 100, fightPhase: FightPhase.opening,
  bruno: { phase: BrunoPhase.dormant, hp: 0, x: 3000, y: 1700 },
  previousBruno: { phase: BrunoPhase.cooldown, x: 2800, y: 1500 }, mentor: null,
} });

test('opening Timur and Kirill use the displayed primary position', () => {
  for (const focus of [primaryCameraTarget, timurCameraTarget]) {
    const c = frame(), target = { x: 0, y: 0 };
    focus(c, target); assert.deepEqual(target, { x: 1200, y: 700 });
    c.bossX += 50; c.bossY += 25;
    focus(c, target); assert.deepEqual(target, { x: c.bossX, y: c.bossY });
  }
});

test('Bruno solo follows the moving active boss rather than the writing Timur', () => {
  const c = frame(), target = { x: 0, y: 0 }; c.world.bruno.hp = 100;
  for (const phase of [BrunoPhase.approach, BrunoPhase.warning, BrunoPhase.firing, BrunoPhase.cooldown]) {
    c.world.bruno.phase = phase;
    timurCameraTarget(c, target); assert.deepEqual(target, { x: 2850, y: 1550 });
  }
  // Match the rig when its previous sample was not active yet.
  c.world.previousBruno.phase = BrunoPhase.intro;
  timurCameraTarget(c, target); assert.deepEqual(target, { x: 3000, y: 1700 });
  c.world.bruno.phase = BrunoPhase.complete;
  timurCameraTarget(c, target); assert.deepEqual(target, { x: 1200, y: 700 });
});

test('joint finale follows living Timur, then surviving Bruno, and excludes dead or absent Bruno', () => {
  const c = frame(), target = { x: 0, y: 0 }; c.world.fightPhase = FightPhase.final;
  Object.assign(c.world.bruno, { hp: 100, phase: BrunoPhase.cooldown });
  timurCameraTarget(c, target); assert.deepEqual(target, { x: 1200, y: 700 });
  c.world.bossHp = 0;
  timurCameraTarget(c, target); assert.deepEqual(target, { x: 2850, y: 1550 });
  c.world.bruno.hp = 0;
  timurCameraTarget(c, target); assert.deepEqual(target, { x: 1200, y: 700 });
  c.world.bruno.hp = 100; c.world.bruno.phase = BrunoPhase.dormant;
  timurCameraTarget(c, target); assert.deepEqual(target, { x: 1200, y: 700 });
});

test('Mentor duo and finale transfer focus to Alexander only when the primary dies', () => {
  const c = frame(), target = { x: 0, y: 0 };
  for (const phase of [2, 4]) {
    c.world.mentor = { phase, assistantHp: 100, assistantX: 3100, assistantY: 1800 };
    c.world.bossHp = 100;
    mentorCameraTarget(c, target); assert.deepEqual(target, { x: 1200, y: 700 });
    c.world.bossHp = 0;
    mentorCameraTarget(c, target); assert.deepEqual(target, { x: 3100, y: 1800 });
    c.world.mentor.assistantHp = 0;
    mentorCameraTarget(c, target); assert.deepEqual(target, { x: 1200, y: 700 });
  }
  c.world.mentor = null;
  mentorCameraTarget(c, target); assert.deepEqual(target, { x: 1200, y: 700 });
  c.world.mentor = { phase: 0, assistantHp: 100, assistantX: 3100, assistantY: 1800 };
  mentorCameraTarget(c, target); assert.deepEqual(target, { x: 1200, y: 700 });
});

test('death focus and boss replacement retain damping and cutscene return uses the boss focus', () => {
  const c = frame(), target = { x: 0, y: 0 }, camera = new ArenaCamera(); camera.reset(20, 20);
  timurCameraTarget(c, target);
  camera.update(target.x, target.y, null, 1 / 60);
  assert.ok(camera.x > 20 && camera.x < target.x);
  camera.update(target.x, target.y, null, 2);
  Object.assign(c.world.bruno, { hp: 100, phase: BrunoPhase.cooldown });
  timurCameraTarget(c, target);
  const before = camera.x;
  camera.update(target.x, target.y, null, 1 / 60);
  assert.ok(camera.x > before && camera.x < target.x);
  camera.update(target.x, target.y, { key: 'scene', age: 3, duration: 3, x: 1200, y: 700 }, 1 / 60);
  assert.equal(camera.x, target.x); assert.equal(camera.y, target.y);
});
