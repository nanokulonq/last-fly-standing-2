import assert from 'node:assert/strict';
import { test } from 'node:test';
import { KICK_DURATION, timurKickPose } from '../src/timurKick.mjs';

test('kick uses the fixed backswing and strike angles and settles at rest', () => {
  for (const age of [-1, KICK_DURATION, 10, NaN])
    assert.deepEqual(timurKickPose(age), { active: false, leg: 0, lean: 0 });
  const degrees = value => value * 180 / Math.PI;
  assert.equal(timurKickPose(0).leg, 0);
  assert.ok(Math.abs(degrees(timurKickPose(.06).leg) - 18) < 1e-10);
  assert.equal(degrees(timurKickPose(.18).leg), -62);
  assert.ok(Math.abs(degrees(timurKickPose(.21).lean) + 13) < 1e-10);
  assert.ok(Math.abs(timurKickPose(KICK_DURATION - .00001).leg) < 1e-7);
});

test('kick remains continuous and bounded when frames skip phase boundaries', () => {
  for (const boundary of [.06, .18, .24, KICK_DURATION]) {
    const before = timurKickPose(boundary - 1e-8), after = timurKickPose(boundary);
    assert.ok(Math.abs(before.leg - after.leg) < 1e-5);
    assert.ok(Math.abs(before.lean - after.lean) < 1e-5);
  }
  for (let age = 0; age < KICK_DURATION; age += 1 / 240) {
    const pose = timurKickPose(age);
    assert.ok(pose.leg >= -62 * Math.PI / 180 && pose.leg <= 18 * Math.PI / 180);
    assert.ok(pose.lean >= -13 * Math.PI / 180 && pose.lean <= 0);
  }
  assert.ok(timurKickPose(.4).leg < 0, 'a late snapshot renders the return directly');
});

test('left kick mirrors both leg rotation and torso lean through the full motion', () => {
  for (let age = 0; age < KICK_DURATION; age += 1 / 120) {
    const right = timurKickPose(age), left = timurKickPose(age, true);
    assert.equal(left.leg, -right.leg); assert.equal(left.lean, -right.lean);
    assert.equal(left.active, right.active);
  }
  assert.deepEqual(timurKickPose(-1, true), { active: false, leg: 0, lean: 0 });
});
