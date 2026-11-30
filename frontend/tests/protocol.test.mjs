import { test } from 'node:test';
import assert from 'node:assert/strict';
import { decodeFrame, movement } from '../src/protocol.mjs';

test('binary frame decodes header, actor, projectile and removal', () => {
  const buffer = new ArrayBuffer(181), v = new DataView(buffer); let p = 0;
  const i = n => { v.setInt32(p, n, true); p += 4; }, f = n => { v.setFloat32(p, n, true); p += 4; };
  i(2); i(60); i(1); f(1); f(960); f(540); f(.5); f(4990); f(.12); i(10); i(20); i(3); f(.25); i(7); i(2); f(900); f(500); f(880); f(490); i(1);
  i(7); f(900); f(500); f(1); f(90); i(12); i(59); i(1); i(25); v.setUint8(p++, 1); f(100); f(200); f(350); f(0); i(60); i(7); i(58); i(1); i(24);
  i(1); i(24); f(907); f(540); f(0); f(10); i(59);
  const frame = decodeFrame(buffer); assert.equal(frame.epoch, 2); assert.equal(frame.bossHp, 4990);
  assert.deepEqual(frame.actors[0], { id: 7, x: 900, y: 500, angle: 1, hp: 90, seq: 12, tongueHitTick: 59 });
  assert.deepEqual(frame.tongue, { phase: 3, time: .25, target: 7, attackId: 2, strikeX: 900, strikeY: 500, tipX: 880, tipY: 490 });
  assert.equal(frame.spawned[0].team, 1); assert.deepEqual(frame.removed, [24]);
  assert.equal(frame.spawned[0].owner, 7); assert.equal(frame.spawned[0].born, 58);
  assert.deepEqual(frame.impacts, [{ id: 24, x: 907, y: 540, angle: 0, damage: 10, tick: 59 }]);
});
test('invalid truncated and trailing frames are rejected', () => {
  assert.throws(() => decodeFrame(new ArrayBuffer(12)));
  const b = new ArrayBuffer(89); assert.throws(() => decodeFrame(b));
});
test('diagonal and alternate inputs preserve movement speed', () => {
  const diagonal = movement(new Set(['KeyW', 'KeyD'])); assert.ok(Math.abs(Math.hypot(diagonal.dx, diagonal.dy) - 1) < 1e-9);
  assert.deepEqual(movement(new Set(['KeyW', 'KeyS'])), { dx: 0, dy: 0 });
  assert.deepEqual(movement(new Set(['ArrowLeft'])), { dx: -1, dy: 0 });
});
