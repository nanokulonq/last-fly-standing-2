import { test } from 'node:test';
import assert from 'node:assert/strict';
import { BrunoPhase, FightPhase, KirillEffect, KirillFlight, KirillPhase, decodeFrame, isCutscene, movement, dashDirection, idleKit, clipKirillMovement } from '../src/protocol.mjs';

test('binary frame decodes header, actor, projectile and removal', () => {
  const buffer = new ArrayBuffer(541), v = new DataView(buffer); let p = 0;
  const i = n => { v.setInt32(p, n, true); p += 4; }, f = n => { v.setFloat32(p, n, true); p += 4; };
  i(2); i(60); i(1); f(1); f(960); f(540); f(.5); f(4990); f(.12); i(10); i(20); i(3); f(.25); i(7); i(2); f(900); f(500); f(880); f(490); i(1);
  i(7); f(900); f(500); f(1); f(90); i(12); i(59); f(150); i(72); i(102); f(0); f(-1); i(75); f(-2000); f(100); i(1); i(25); v.setUint8(p++, 1); f(100); f(200); f(350); f(0); i(60); i(7); i(58); i(1); i(24);
  i(1); i(24); f(907); f(540); f(0); f(10); i(59); i(1);
  i(90); i(55); i(1); i(1); i(99); i(1); i(60); f(500); f(0); f(500);
  for (let n = 0; n < 18; n++) f(n * 10);
  i(1); i(98);
  i(BrunoPhase.firing); f(1.25); f(960); f(125); i(7); f(1.5); f(1.75); f(1300); f(700); i(1); i(42);
  i(0x434c5331); i(1); i(7); i(2); i(0); i(0); i(0); i(720); i(1500); i(360); i(300); f(1000); f(500); i(360);
  i(5); i(0); f(0); f(.85); i(0); i(300); f(1); f(0); i(2); i(2);
  i(FightPhase.absorption); f(2); i(1); i(1);
  i(13); i(42); f(120); f(350); f(0); f(0); f(1.25); f(.75); i(1); i(12); f(.25); i(1);
  const frame = decodeFrame(buffer); assert.equal(frame.epoch, 2); assert.equal(frame.bossHp, 4990);
  assert.deepEqual(frame.actors[0], { id: 7, x: 900, y: 500, angle: 1, hp: 90, seq: 12, tongueHitTick: 59, stamina: 150, dashUntil: 72, invulnerableUntil: 102, dashX: 0, dashY: -1, forcedUntil: 75, forcedVx: -2000, forcedVy: 100,
    kit: { ...idleKit(), kind: 2, qReady: 720, eReady: 1500, qUntil: 360, eUntil: 300, mistX: 1000, mistY: 500, mistUntil: 360 } });
  assert.deepEqual(frame.tongue, { phase: 3, time: .25, target: 7, attackId: 2, strikeX: 900, strikeY: 500, tipX: 880, tipY: 490 });
  assert.equal(frame.spawned[0].team, 1); assert.deepEqual(frame.removed, [24]);
  assert.equal(frame.spawned[0].owner, 7); assert.equal(frame.spawned[0].born, 58);
  assert.deepEqual(frame.impacts, [{ id: 24, x: 907, y: 540, angle: 0, damage: 10, tick: 59, boss: 1, kind: 2 }]);
  assert.equal(frame.mouthOpenUntil, 90); assert.equal(frame.swallowedTick, 55); assert.equal(frame.arrowCount, 1);
  assert.deepEqual(frame.arrows[0], { id: 99, mode: 1, tick: 60, speed: 500, vx: 0, vy: 500, points: Array.from({ length: 18 }, (_, n) => n * 10) });
  assert.deepEqual(frame.removedArrows, [98]);
  assert.deepEqual(frame.bruno, { phase: BrunoPhase.firing, time: 1.25, x: 960, hp: 125, target: 7, leftAngle: 1.5, rightAngle: 1.75, strikeX: 1300, strikeY: 700, locked: true });
  assert.equal(frame.motionTick, 42);
  assert.equal(frame.spawned[0].kind,2); assert.equal(frame.frost.timur.stacks,5); assert.equal(frame.frost.bruno.freezePower,1); assert.equal(frame.frost.bruno.scale,0);
  assert.equal(frame.fightPhase, FightPhase.absorption); assert.equal(frame.fightTime, 2); assert.equal(frame.turnstileCount, 1);
  assert.deepEqual(frame.turnstiles, [{ id: 13, tick: 42, x: 120, y: 350, vx: 0, vy: 0, angle: 1.25, scale: .75 }]);
  assert.deepEqual(frame.removedTurnstiles, [12]); assert.equal(frame.kickTime, .25); assert.equal(frame.kickLeft, true);
});
test('invalid truncated and trailing frames are rejected', () => {
  assert.throws(() => decodeFrame(new ArrayBuffer(12)));
  assert.throws(() => decodeFrame(new ArrayBuffer(155)));
  const trailing = new ArrayBuffer(225), view = new DataView(trailing); view.setInt32(156,0x434c5331,true);
  assert.throws(() => decodeFrame(trailing), /frame length/);
});

const KIRILL_SECTION_OFFSET = 332;
function kirillFrame(withNuke = false) {
  const size = KIRILL_SECTION_OFFSET + (withNuke ? 40 : 0) + 44 + 16 + 36 + 4 + 24;
  const data = new ArrayBuffer(size), v = new DataView(data);
  v.setInt32(76, 1, true); v.setInt32(80, 7, true);
  v.setInt32(216, 0x434c5331, true); v.setInt32(220, 1, true); v.setInt32(224, 7, true);
  v.setFloat32(KIRILL_SECTION_OFFSET - 8, -1, true);
  let at = KIRILL_SECTION_OFFSET;
  const i = n => { v.setInt32(at, n, true); at += 4; };
  const f = n => { v.setFloat32(at, n, true); at += 4; };
  if (withNuke) {
    i(0x50555031); i(0); i(0); i(0); i(1);
    i(12); i(2); f(1300); f(600); i(460);
  }
  i(0x4b495231); i(KirillPhase.final); i(324); i(489); i(0); f(.5); i(1);
  i(7); i(0); i(444); i(620);
  i(2); i(1);
  i(81); i(KirillFlight.cracking); i(4); i(424); f(1300); f(670); f(0); f(0); i(477);
  i(1); i(80);
  i(1); i(KirillEffect.laser); i(438); f(700); f(670); f(1268); f(670);
  assert.equal(at, size);
  return data;
}

test('Kirill section decodes actor controls, hazard deltas and effects with or without pickups', () => {
  for (const withNuke of [false, true]) {
    const { kirill, pickups, kickTime } = decodeFrame(kirillFrame(withNuke));
    assert.equal(kickTime, -1);
    assert.equal(kirill.phase, KirillPhase.final);
    assert.equal(kirill.started, 324);
    assert.deepEqual(kirill.statuses.get(7), { stunnedUntil: 0, pullUntil: 444, laserReady: 620 });
    assert.equal(kirill.count, 2);
    assert.deepEqual(kirill.flights, [{ id: 81, kind: KirillFlight.cracking, variant: 4, tick: 424, x: 1300, y: 670, vx: 0, vy: 0, until: 477 }]);
    assert.deepEqual(kirill.removed, [80]);
    assert.deepEqual(kirill.effects, [{ kind: KirillEffect.laser, tick: 438, x: 700, y: 670, endX: 1268, endY: 670 }]);
    assert.equal(pickups.nukes[0]?.boss, withNuke ? 2 : undefined);
  }
  assert.equal(isCutscene(BrunoPhase.dormant, FightPhase.opening, KirillPhase.transformation), true);
  assert.equal(isCutscene(BrunoPhase.dormant, FightPhase.opening, KirillPhase.final), false);
});

test('Kirill section rejects corrupt state, mismatched actors and out-of-range hazard records', () => {
  for (const [relativeOffset, value] of [[4, 4], [16, 1501], [24, 0], [28, 8], [44, 65], [56, 5], [60, 6], [88, 2049], [96, 129]]) {
    const data = kirillFrame();
    new DataView(data).setInt32(KIRILL_SECTION_OFFSET + relativeOffset, value, true);
    assert.throws(() => decodeFrame(data), /Kirill/, `relative offset ${relativeOffset}`);
  }
  const data = kirillFrame();
  new DataView(data).setInt32(KIRILL_SECTION_OFFSET + 16, 90, true);
  assert.equal(decodeFrame(data).kirill.bookTick, 90);
  assert.throws(() => decodeFrame(data.slice(0, data.byteLength - 1)));
});

test('Kirill movement prediction stops a fast crossing and respects custom body radii', () => {
  const block = clipKirillMovement(900, 540, 1020, 540, 960, 540, 20, 70);
  assert.ok(block.x < 920);
  assert.equal(block.y, 540);
  assert.equal(clipKirillMovement(900, 635, 1020, 635, 960, 540, 20, 70), null);
  assert.ok(clipKirillMovement(900, 635, 1020, 635, 960, 540, 20, 100));
});

test('binary frame rejects an unknown Bruno phase', () => {
  const buffer = new ArrayBuffer(156);
  new DataView(buffer).setInt32(112, 9, true);
  assert.throws(() => decodeFrame(buffer), /Bruno phase/);
});

test('kick clock rejects non-finite, negative and out-of-range values', () => {
  const buffer = new ArrayBuffer(224), view = new DataView(buffer);
  view.setInt32(156, 0x434c5331, true);
  for (const invalid of [NaN, Infinity, -2, -.5, 1.01]) {
    view.setFloat32(216, invalid, true);
    assert.throws(() => decodeFrame(buffer), /kick time/);
  }
  view.setFloat32(216, -1, true); assert.equal(decodeFrame(buffer).kickTime, -1);
  for (const invalid of [-1, 2]) {
    view.setInt32(220, invalid, true);
    assert.throws(() => decodeFrame(buffer), /kick side/);
  }
  view.setInt32(220, 0, true); assert.equal(decodeFrame(buffer).kickLeft, false);
});

test('class extension rejects unknown versions, unmatched actors, out-of-range kits and truncated styles', () => {
  const empty=new ArrayBuffer(196), v=new DataView(empty);
  assert.throws(()=>decodeFrame(empty),/class section/);
  v.setInt32(156,0x434c5331,true);v.setInt32(160,1,true);
  assert.throws(()=>decodeFrame(empty),/class section/);
  const actor=new ArrayBuffer(332), a=new DataView(actor);
  a.setInt32(76,1,true);a.setInt32(80,7,true);a.setInt32(216,0x434c5331,true);a.setInt32(220,1,true);a.setInt32(224,8,true);
  assert.throws(()=>decodeFrame(actor),/class state/);
  a.setInt32(224,7,true);a.setInt32(228,3,true);assert.throws(()=>decodeFrame(actor),/class state/);
  a.setInt32(228,1,true);a.setInt32(240,10,true);assert.throws(()=>decodeFrame(actor),/class state/);
  a.setInt32(240,9,true);assert.equal(decodeFrame(actor).actors[0].kit.shield,9);
  assert.throws(()=>decodeFrame(actor.slice(0,303)));
});

test('turnstile section rejects impossible counts and an unknown encounter phase', () => {
  const buffer = new ArrayBuffer(224), v = new DataView(buffer);
  v.setInt32(156, 0x434c5331, true);
  v.setInt32(196, 5, true); assert.throws(() => decodeFrame(buffer), /fight phase/);
  v.setInt32(196, FightPhase.turnstiles, true);
  v.setInt32(204, 129, true); assert.throws(() => decodeFrame(buffer), /turnstile count/);
  v.setInt32(204, 0, true); v.setInt32(208, 1, true); assert.throws(() => decodeFrame(buffer), /turnstile count/);
  v.setInt32(208, 0, true); v.setInt32(212, -1, true); assert.throws(() => decodeFrame(buffer), /removal count/);
});

test('rain frame rejects impossible counts, modes and truncated node data', () => {
  const base = new ArrayBuffer(112), v = new DataView(base);
  v.setInt32(100, 129, true); assert.throws(() => decodeFrame(base), /arrow count/);
  v.setInt32(100, 0, true); v.setInt32(104, 1, true); assert.throws(() => decodeFrame(base));
  const badMode = new ArrayBuffer(208), m = new DataView(badMode);
  m.setInt32(104, 1, true); m.setInt32(112, 5, true); assert.throws(() => decodeFrame(badMode), /arrow mode/);
});
test('diagonal and alternate inputs preserve movement speed', () => {
  const diagonal = movement(new Set(['KeyW', 'KeyD'])); assert.ok(Math.abs(Math.hypot(diagonal.dx, diagonal.dy) - 1) < 1e-9);
  assert.deepEqual(movement(new Set(['KeyW', 'KeyS'])), { dx: 0, dy: 0 });
  assert.deepEqual(movement(new Set(['ArrowLeft'])), { dx: -1, dy: 0 });
});
test('dash prefers normalized movement, otherwise mouse aim with a facing fallback', () => {
  const moving = dashDirection(movement(new Set(['KeyW', 'KeyD'])), 100, 100, 0, 100);
  assert.ok(Math.abs(moving.dx - Math.SQRT1_2) < 1e-12); assert.ok(Math.abs(moving.dy + Math.SQRT1_2) < 1e-12);
  assert.deepEqual(dashDirection({ dx: 0, dy: 0 }, 100, 100, 0, 100), { dx: -1, dy: 0 });
  assert.deepEqual(dashDirection({ dx: 0, dy: 0 }, 100, 100, 100, 100, 0), { dx: 1, dy: 0 });
});
