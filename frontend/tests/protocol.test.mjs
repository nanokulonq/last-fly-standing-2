import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ARENA_WIDTH, ARENA_HEIGHT } from '../src/arenaGeometry.mjs';
import { FrameSection } from '../src/frameSections.mjs';
import { BrunoPhase, CarPhase, FightPhase, KirillEffect, KirillFlight, KirillPhase, decodeFrame, isCutscene, movement, dashDirection, idleKit, clipKirillMovement } from '../src/protocol.mjs';

test('binary frame decodes header, actor, projectile and removal', () => {
  const buffer = new ArrayBuffer(549), v = new DataView(buffer); let p = 0;
  const i = n => { v.setInt32(p, n, true); p += 4; }, f = n => { v.setFloat32(p, n, true); p += 4; };
  i(2); i(60); i(1); f(1); f(960); f(540); f(.5); f(4990); f(.12); i(10); i(20); i(3); f(.25); i(7); i(2); f(900); f(500); f(880); f(490); i(1);
  i(7); f(900); f(500); f(1); f(90); i(12); i(59); f(150); i(72); i(102); f(0); f(-1); i(75); f(-2000); f(100); i(1); i(25); v.setUint8(p++, 1); f(100); f(200); f(350); f(0); i(60); i(7); i(58); i(1); i(24);
  i(1); i(24); f(907); f(540); f(0); f(10); i(59); i(1);
  i(90); i(55); i(1); i(1); i(99); i(1); i(60); f(500); f(0); f(500);
  for (let n = 0; n < 18; n++) f(n * 10);
  i(1); i(98);
  i(BrunoPhase.firing); f(1.25); f(960); f(125); i(7); f(1.5); f(1.75); f(1300); f(700); i(1); i(42);
  const classAt = p;
  i(0x434c5331); i(1); i(7); i(2); i(0); i(0); i(0); i(720); i(1500); i(360); i(300); f(1000); f(500); i(360);
  i(5); i(0); f(0); f(.85); i(0); i(300); f(1); f(0); i(2); i(2);
  i(FightPhase.absorption); f(2); i(1); i(1);
  i(13); i(42); f(120); f(350); f(0); f(0); f(1.25); f(.75); i(1); i(12); f(.25); i(1);
  i(0x48555231); i(0);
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
  assert.deepEqual(frame.bruno, { phase: BrunoPhase.firing, time: 1.25, x: 960, y: 190, hp: 125, target: 7, leftAngle: 1.5, rightAngle: 1.75, strikeX: 1300, strikeY: 700, locked: true });
  assert.equal(frame.motionTick, 42);
  assert.equal(frame.spawned[0].kind,2); assert.equal(frame.frost.timur.stacks,5); assert.equal(frame.frost.bruno.freezePower,1); assert.equal(frame.frost.bruno.scale,0);
  assert.equal(frame.fightPhase, FightPhase.absorption); assert.equal(frame.fightTime, 2); assert.equal(frame.turnstileCount, 1);
  assert.deepEqual(frame.turnstiles, [{ id: 13, tick: 42, x: 120, y: 350, vx: 0, vy: 0, angle: 1.25, scale: .75 }]);
  assert.deepEqual(frame.removedTurnstiles, [12]); assert.equal(frame.kickTime, .25); assert.equal(frame.kickLeft, true);
  for (const kind of [0, 1, 2, 3, 4]) {
    for (const offset of [classAt + 12, classAt + 88, classAt + 92]) v.setInt32(offset, kind, true);
    const decoded = decodeFrame(buffer);
    assert.equal(decoded.actors[0].kit.kind, kind); assert.equal(decoded.spawned[0].kind, kind); assert.equal(decoded.impacts[0].kind, kind);
  }
  for (const offset of [classAt + 12, classAt + 88, classAt + 92]) {
    for (const invalid of [-1, offset === classAt + 12 ? 5 : 16, 42]) { v.setInt32(offset, invalid, true); assert.throws(() => decodeFrame(buffer), /class|style/); }
    v.setInt32(offset, 3, true);
  }
  v.setInt32(classAt + 92, 15, true);
  assert.equal(decodeFrame(buffer).impacts[0].kind, 15);
  v.setInt32(classAt + 88, 15, true);
  assert.throws(() => decodeFrame(buffer), /projectile style/);
  v.setInt32(classAt + 88, 4, true); v.setInt32(classAt + 92, 4, true);
  assert.equal(decodeFrame(buffer).spawned[0].kind,4); assert.equal(decodeFrame(buffer).impacts[0].kind,4);
  v.setInt32(classAt + 12, 4, true); v.setInt32(classAt + 88, 5, true); v.setInt32(classAt + 92, 5, true);
  assert.equal(decodeFrame(buffer).actors[0].kit.kind,4);
  assert.equal(decodeFrame(buffer).spawned[0].kind,5); assert.equal(decodeFrame(buffer).impacts[0].kind,5);
});

function voltFrame() {
  const buffer=new ArrayBuffer(400), v=new DataView(buffer);
  v.setInt32(4,42,true); v.setInt32(76,1,true); v.setInt32(80,7,true);
  v.setInt32(216,0x434c5331,true); v.setInt32(220,1,true); v.setInt32(224,7,true); v.setInt32(228,3,true);
  v.setInt32(332,0x48555231,true); v.setInt32(340,0x564c5431,true);
  for(const [offset,value] of [[344,60],[348,90],[352,1],[356,7],[360,2],[364,1],[368,7],[372,1],[376,40]]) v.setInt32(offset,value,true);
  for(const [offset,value] of [[380,50],[384,60],[388,10],[392,20],[396,200]]) v.setFloat32(offset,value,true);
  return buffer;
}
test('Volt extension preserves blink discontinuities and independent stuns without snapshot history',()=>{
  const buffer=voltFrame(), frame=decodeFrame(buffer);
  assert.equal(frame.actors[0].kit.blinkSerial,2); assert.equal(frame.volt.primaryStunUntil,60); assert.equal(frame.volt.brunoStunUntil,90);
  assert.deepEqual(frame.volt.effects,[{owner:7,kind:1,tick:40,x:50,y:60,fromX:10,fromY:20,radius:200}]);
  const snapshot=buffer.slice(0,368);new DataView(snapshot).setInt32(364,0,true);
  assert.equal(decodeFrame(snapshot).actors[0].kit.blinkSerial,2); assert.deepEqual(decodeFrame(snapshot).volt.effects,[]);
});
test('Volt extension rejects malformed actors, future events, non-finite positions and unbounded effects',()=>{
  for(const [offset,value] of [[344,-1],[348,-1],[352,9],[356,8],[360,-1],[364,129],[368,0],[372,5],[376,43]]) {
    const b=voltFrame();new DataView(b).setInt32(offset,value,true);assert.throws(()=>decodeFrame(b),/Volt/);
  }
  for(const [offset,value] of [[380,NaN],[384,ARENA_HEIGHT + 1],[388,-1],[392,Infinity],[396,1001001]]) {
    const b=voltFrame();new DataView(b).setFloat32(offset,value,true);assert.throws(()=>decodeFrame(b),/Volt/);
  }
  assert.throws(()=>decodeFrame(voltFrame().slice(0,399)));
});

test('Volt events accept the expanded arena and reject points outside its new walls', () => {
  const buffer = voltFrame(), view = new DataView(buffer);
  for (const [offset, value] of [[380, ARENA_WIDTH], [384, ARENA_HEIGHT], [388, 3200], [392, 1800]]) view.setFloat32(offset, value, true);
  const frame = decodeFrame(buffer);
  assert.equal(frame.volt.effects[0].x, ARENA_WIDTH); assert.equal(frame.volt.effects[0].y, ARENA_HEIGHT);
  for (const [offset, value] of [[380, ARENA_WIDTH + 1], [392, ARENA_HEIGHT + 1]]) {
    const invalid = buffer.slice(0); new DataView(invalid).setFloat32(offset, value, true);
    assert.throws(() => decodeFrame(invalid), /Volt/);
  }
});
test('invalid truncated and trailing frames are rejected', () => {
  assert.throws(() => decodeFrame(new ArrayBuffer(12)));
  assert.throws(() => decodeFrame(new ArrayBuffer(155)));
  const trailing = new ArrayBuffer(233), view = new DataView(trailing); view.setInt32(156,0x434c5331,true); view.setInt32(224,0x48555231,true);
  assert.throws(() => decodeFrame(trailing), /frame length/);
});

const KIRILL_SECTION_OFFSET = 340;
function kirillFrame(withNuke = false) {
  const size = KIRILL_SECTION_OFFSET + (withNuke ? 40 : 0) + 44 + 12 + 36 + 4 + 16 + 56;
  const data = new ArrayBuffer(size), v = new DataView(data);
  v.setInt32(76, 1, true); v.setInt32(80, 7, true);
  v.setInt32(216, 0x434c5331, true); v.setInt32(220, 1, true); v.setInt32(224, 7, true);
  v.setFloat32(KIRILL_SECTION_OFFSET - 16, -1, true);
  v.setInt32(KIRILL_SECTION_OFFSET - 8, 0x48555231, true);
  let at = KIRILL_SECTION_OFFSET;
  const i = n => { v.setInt32(at, n, true); at += 4; };
  const f = n => { v.setFloat32(at, n, true); at += 4; };
  if (withNuke) {
    i(0x50555031); i(0); i(0); i(0); i(1);
    i(12); i(2); f(1300); f(600); i(460);
  }
  i(0x4b495232); i(KirillPhase.final); i(324); i(489); i(0); f(.5); i(1);
  i(7); i(0); i(444);
  i(2); i(1);
  i(81); i(KirillFlight.cracking); i(4); i(424); f(1300); f(670); f(0); f(0); i(477);
  i(1); i(80);
  i(1); i(KirillEffect.mock); i(438); f(700); f(670);
  // Andrey and Dima: Dima's position and health, both maxima, facings, throw ticks, Dima's Frost and stun.
  f(2200); f(900); f(60); f(100); f(120); i(-1); i(1); i(400); i(410); i(3); i(500); f(.25); f(.8); i(0);
  assert.equal(at, size);
  return data;
}

test('Kirill finale and Parting Gift decode together in both frame formats', () => {
  const previous = kirillFrame(), carOffset = previous.byteLength;
  assert.equal(decodeFrame(previous).kirill.car.hp, 0);
  new DataView(previous).setFloat32(96, 100, true);
  const echoOffset = carOffset + 52;
  const legacy = new Uint8Array(echoOffset + 44), view = new DataView(legacy.buffer);
  legacy.set(new Uint8Array(previous));
  const sectionId = FrameSection.kirillFinale;
  view.setInt32(KIRILL_SECTION_OFFSET, sectionId, true);
  view.setInt32(KIRILL_SECTION_OFFSET + 4, KirillPhase.finale, true);
  const floats = [700, 600, 90, 100, 0, 1430, 600];
  floats.forEach((value, i) => view.setFloat32(carOffset + i * 4, value, true));
  view.setInt32(carOffset + 28, CarPhase.warning, true);
  view.setInt32(carOffset + 32, 4, true);
  view.setFloat32(carOffset + 44, .75, true);
  [FrameSection.aceEchoes, 1, 1, 7, 0, -1].forEach((value, i) => view.setInt32(echoOffset + i * 4, value, true));
  [800, 600, 0, 7, 10].forEach((value, i) => view.setFloat32(echoOffset + 24 + i * 4, value, true));
  const sections = sectionsOf(sectionFrame(previous)).filter(s => s.id !== FrameSection.volt);
  const modern = () => envelope([...sections,
    { id: sectionId, flags: 1, payload: legacy.subarray(KIRILL_SECTION_OFFSET, echoOffset) },
    { id: FrameSection.aceEchoes, flags: 1, payload: legacy.subarray(echoOffset) },
  ]);
  assert.deepEqual(decodeFrame(legacy.buffer), decodeFrame(modern()));
  assert.deepEqual(decodeFrame(modern()).aceEchoes, [{ id: 1, owner: 7, until: 0, lastShot: -1, x: 800, y: 600, angle: 0, hp: 7, maxHp: 10 }]);
  assert.deepEqual(decodeFrame(modern()).kirill.car, { x: 700, y: 600, hp: 90, maxHp: 100, angle: 0, endX: 1430, endY: 600,
    phase: CarPhase.warning, frost: { stacks: 4, freezeUntil: 0, freezePower: 0, scale: .75 }, stunUntil: 0 });
  for (const [offset, value] of [[0, -1], [8, 101], [16, 4], [20, ARENA_WIDTH + 1], [44, 1.5]]) {
    const original = view.getFloat32(carOffset + offset, true);
    view.setFloat32(carOffset + offset, value, true);
    assert.throws(() => decodeFrame(modern()), /Yaroslav/);
    view.setFloat32(carOffset + offset, original, true);
  }
  view.setInt32(carOffset + 28, 3, true);
  assert.throws(() => decodeFrame(modern()), /Yaroslav/);
});

test('Kirill section decodes actor controls, hazard deltas and effects with or without pickups', () => {
  for (const withNuke of [false, true]) {
    const { kirill, pickups, kickTime } = decodeFrame(kirillFrame(withNuke));
    assert.equal(kickTime, -1);
    assert.equal(kirill.phase, KirillPhase.final);
    assert.equal(kirill.started, 324);
    assert.deepEqual(kirill.statuses.get(7), { stunnedUntil: 0, pullUntil: 444 });
    assert.equal(kirill.count, 2);
    assert.deepEqual(kirill.flights, [{ id: 81, kind: KirillFlight.cracking, variant: 4, tick: 424, x: 1300, y: 670, vx: 0, vy: 0, until: 477 }]);
    assert.deepEqual(kirill.removed, [80]);
    assert.deepEqual(kirill.effects, [{ kind: KirillEffect.mock, tick: 438, x: 700, y: 670 }]);
    assert.equal(pickups.nukes[0]?.boss, withNuke ? 2 : undefined);
    assert.deepEqual([kirill.dimaX, kirill.dimaY, kirill.dimaHp, kirill.dimaMaxHp, kirill.andreyMaxHp], [2200, 900, 60, 100, 120]);
    assert.deepEqual([kirill.andreyFacing, kirill.dimaFacing, kirill.andreyThrowTick, kirill.dimaThrowTick, kirill.dimaStunUntil], [-1, 1, 400, 410, 0]);
    assert.deepEqual(kirill.dimaFrost, { stacks: 3, freezeUntil: 500, freezePower: .25, scale: Math.fround(.8) });
  }
  assert.equal(isCutscene(BrunoPhase.dormant, FightPhase.opening, KirillPhase.angel), true);
  assert.equal(isCutscene(BrunoPhase.dormant, FightPhase.opening, KirillPhase.finale), false);
  assert.equal(isCutscene(BrunoPhase.dormant, FightPhase.opening, KirillPhase.transformation), true);
  assert.equal(isCutscene(BrunoPhase.dormant, FightPhase.opening, KirillPhase.final), false);
});

test('confirmed player hits coexist with Kirill controls, hazards and optional pickups', () => {
  for (const withNuke of [false, true]) {
    const original = kirillFrame(withNuke);
    const data = new ArrayBuffer(original.byteLength + 24), bytes = new Uint8Array(data), v = new DataView(data);
    bytes.set(new Uint8Array(original, 0, KIRILL_SECTION_OFFSET));
    bytes.set(new Uint8Array(original, KIRILL_SECTION_OFFSET), KIRILL_SECTION_OFFSET + 24);
    v.setInt32(4, 444, true);
    v.setInt32(KIRILL_SECTION_OFFSET - 4, 1, true);
    let at = KIRILL_SECTION_OFFSET;
    for (const [value, integer] of [[7, true], [1000, false], [540, false], [Math.PI / 2, false], [2, false], [443, true]]) {
      v[integer ? 'setInt32' : 'setFloat32'](at, value, true); at += 4;
    }
    const frame = decodeFrame(data);
    assert.equal(frame.playerHits.length, 1);
    assert.equal(frame.playerHits[0].damage, 2);
    assert.equal(frame.playerHits[0].tick, 443);
    assert.deepEqual(frame.kirill.statuses.get(7), { stunnedUntil: 0, pullUntil: 444 });
    assert.equal(frame.kirill.flights[0].id, 81);
    assert.equal(frame.pickups.nukes.length, withNuke ? 1 : 0);
  }
});

test('Kirill section rejects corrupt state, mismatched actors and out-of-range hazard records', () => {
  for (const [relativeOffset, value] of [[4, 6], [16, 1501], [24, 0], [28, 8], [40, 129], [52, 8], [56, 6], [84, 2049], [92, 129], [96, 7],
    [124, 0], [128, 0], [132, 0], [136, 0], [140, -1], [144, -1], [148, -1], [148, 31], [152, -1], [164, -1]]) {
    const data = kirillFrame();
    new DataView(data).setInt32(KIRILL_SECTION_OFFSET + relativeOffset, value, true);
    assert.throws(() => decodeFrame(data), /Kirill/, `relative offset ${relativeOffset}`);
  }
  const course = kirillFrame(), view = new DataView(course);
  view.setInt32(KIRILL_SECTION_OFFSET + 52, KirillFlight.obstacle, true);
  view.setInt32(KIRILL_SECTION_OFFSET + 56, 4, true);
  assert.equal(decodeFrame(course).kirill.flights[0].kind, KirillFlight.obstacle);
  view.setInt32(KIRILL_SECTION_OFFSET + 56, 5, true);
  assert.throws(() => decodeFrame(course), /Kirill/, 'unknown course object');
  view.setInt32(KIRILL_SECTION_OFFSET + 56, 4, true);
  for (const [kind, variants] of [[KirillFlight.andreyItem, 6], [KirillFlight.dimaItem, 3]]) {
    const items = kirillFrame(), itemView = new DataView(items);
    itemView.setInt32(KIRILL_SECTION_OFFSET + 52, kind, true);
    itemView.setInt32(KIRILL_SECTION_OFFSET + 56, variants - 1, true);
    assert.equal(decodeFrame(items).kirill.flights[0].kind, kind);
    itemView.setInt32(KIRILL_SECTION_OFFSET + 56, variants, true);
    assert.throws(() => decodeFrame(items), /Kirill/, `unknown item ${kind}`);
  }
  view.setInt32(KIRILL_SECTION_OFFSET + 96, KirillEffect.review, true);
  assert.equal(decodeFrame(course).kirill.effects[0].kind, KirillEffect.review);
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
  const buffer = new ArrayBuffer(232), view = new DataView(buffer);
  view.setInt32(156, 0x434c5331, true); view.setInt32(224, 0x48555231, true);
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
  const actor=new ArrayBuffer(340), a=new DataView(actor);
  a.setInt32(76,1,true);a.setInt32(80,7,true);a.setInt32(216,0x434c5331,true);a.setInt32(220,1,true);a.setInt32(224,8,true);
  assert.throws(()=>decodeFrame(actor),/class state/);
  a.setInt32(224,7,true);a.setInt32(228,5,true);assert.throws(()=>decodeFrame(actor),/class state/);
  a.setInt32(228,1,true);a.setInt32(240,100220121,true);assert.throws(()=>decodeFrame(actor),/class state/);
  a.setInt32(332,0x48555231,true); a.setInt32(240,9,true);assert.equal(decodeFrame(actor).actors[0].kit.shield,9);
  a.setInt32(232,30,true); a.setInt32(236,12,true); a.setInt32(240,120,true); a.setInt32(272,30,true);
  const expanded=decodeFrame(actor); assert.equal(expanded.actors[0].kit.brood,12); assert.equal(expanded.actors[0].kit.stacks,30);
  assert.equal(expanded.actors[0].kit.shield,120); assert.equal(expanded.frost.timur.stacks,30);
  for(const [offset,max] of [[232,30],[236,10012],[240,100220120],[272,30]]) {
    a.setInt32(offset,max+1,true); assert.throws(()=>decodeFrame(actor)); a.setInt32(offset,max,true);
  }
  a.setInt32(228,0,true); a.setInt32(232,31,true); a.setInt32(236,13,true); a.setInt32(240,130,true);
  const upgraded = decodeFrame(actor); assert.equal(upgraded.actors[0].kit.stacks,31);
  assert.equal(upgraded.actors[0].kit.brood,13); assert.equal(upgraded.actors[0].kit.shield,130);
  assert.throws(()=>decodeFrame(actor.slice(0,303)));
});

test('turnstile section rejects impossible counts and an unknown encounter phase', () => {
  const buffer = new ArrayBuffer(232), v = new DataView(buffer);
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

// Same payloads as v1; the envelope permits independent section order and safe skipping.
function sectionFrame(legacy = voltFrame(), extra = []) {
  const ranges = [[1,0,152],[2,152,216],[0x434c5331,216,304],[3,304,332],[0x48555231,332,340],
    [0x564c5431,340,legacy.byteLength]];
  const sections = ranges.map(([id,start,end]) => ({id, flags:1, payload: new Uint8Array(legacy,start,end-start)}));
  return envelope([...sections, ...extra]);
}
function envelope(sections) {
  const size=12+sections.reduce((n,s)=>n+12+s.payload.length,0), buffer=new ArrayBuffer(size), v=new DataView(buffer);
  v.setInt32(0,0x4c465332,true);v.setInt32(4,2,true);v.setInt32(8,sections.length,true);
  let at=12;
  for(const s of sections) {
    v.setInt32(at,s.id,true);v.setInt32(at+4,s.payload.length,true);v.setInt32(at+8,s.flags,true);
    new Uint8Array(buffer,at+12,s.payload.length).set(s.payload);at+=12+s.payload.length;
  }
  return buffer;
}
function sectionsOf(buffer) {
  const v=new DataView(buffer), sections=[];let at=12;
  for(let n=0;n<v.getInt32(8,true);n++) {
    const id=v.getInt32(at,true),len=v.getInt32(at+4,true),flags=v.getInt32(at+8,true);
    sections.push({id,flags,payload:new Uint8Array(buffer,at+12,len)});at+=12+len;
  }
  return sections;
}

test('Queen dives and untimed shells decode in both layouts with bounded state', () => {
  const base = voltFrame().slice(0, 340);
  const actor = new DataView(base);
  actor.setInt32(228, 1, true);
  const queen = new Uint8Array(72), field = new DataView(queen.buffer);
  for (const [at, n] of [[0, FrameSection.queen], [4, 1], [8, 0], [12, 9], [16, 30], [20, 5], [40, 1], [44, 11], [48, 7]])
    field.setInt32(at, n, true);
  for (const [at, n] of [[24, 450], [28, 760], [32, 800], [36, 600], [52, 550], [56, 760], [60, .5], [64, 4], [68, 10]])
    field.setFloat32(at, n, true);

  const legacy = () => {
    const joined = new Uint8Array(base.byteLength + queen.byteLength);
    joined.set(new Uint8Array(base));
    joined.set(queen, base.byteLength);
    return joined.buffer;
  };
  const sections = sectionsOf(sectionFrame());
  sections.pop();
  sections[2].payload = new Uint8Array(base, 216, 88);
  const versionTwo = () => envelope([{ id: FrameSection.queen, flags: 1, payload: queen }, ...sections]);
  const expected = {
    strikes: [{ boss: 0, owner: 9, impactAt: 30, brood: 5, originX: 450, originY: 760, x: 800, y: 600 }],
    shells: [{ id: 11, owner: 7, x: 550, y: 760, angle: .5, hp: 4, maxHp: 10 }],
  };
  assert.deepEqual(decodeFrame(legacy()).queen, expected);
  assert.deepEqual(decodeFrame(versionTwo()).queen, expected);
  assert.deepEqual(decodeFrame(base).queen, { strikes: [], shells: [] });
  assert.throws(() => decodeFrame(legacy().slice(0, -1)));

  for (const [at, n] of [[4, 17], [16, 31], [20, 0], [40, 41], [48, 9]]) {
    const previous = field.getInt32(at, true);
    field.setInt32(at, n, true);
    assert.throws(() => decodeFrame(legacy()), /Swarm Strike|Molt/);
    assert.throws(() => decodeFrame(versionTwo()), /Swarm Strike|Molt/);
    field.setInt32(at, previous, true);
  }
});

test('both wire formats accept ten actors with buffs and Volt state and reject an eleventh actor', () => {
  const sections = sectionsOf(sectionFrame()), originalBase = sections[0].payload, originalClasses = sections[2].payload;
  const base = new Uint8Array(80 + 10 * 60 + 12), baseView = new DataView(base.buffer);
  base.set(originalBase.subarray(0, 80)); baseView.setInt32(76, 10, true);
  const classes = new Uint8Array(8 + 10 * 48 + 32), classView = new DataView(classes.buffer);
  classes.set(originalClasses.subarray(0, 8)); classView.setInt32(4, 10, true);
  const buffs = new Uint8Array(20 + 10 * 92), buffView = new DataView(buffs.buffer);
  buffView.setInt32(0, 0x50555031, true); buffView.setInt32(12, 10, true);
  const volt = new Uint8Array(20 + 10 * 8), voltView = new DataView(volt.buffer);
  voltView.setInt32(0, 0x564c5431, true); voltView.setInt32(12, 10, true);
  for (let i = 0; i < 10; i++) {
    base.set(originalBase.subarray(80, 140), 80 + i * 60); baseView.setInt32(80 + i * 60, i + 1, true);
    classes.set(originalClasses.subarray(8, 56), 8 + i * 48); classView.setInt32(8 + i * 48, i + 1, true);
    buffView.setInt32(16 + i * 92, i + 1, true);
    voltView.setInt32(16 + i * 8, i + 1, true); voltView.setInt32(20 + i * 8, i + 1, true);
  }
  base.set(originalBase.subarray(140), 680); classes.set(originalClasses.subarray(56), 488);
  sections[0].payload = base; sections[2].payload = classes; sections.pop();
  sections.push({id:0x50555031, flags:1, payload:buffs}, {id:0x564c5431, flags:1, payload:volt});
  const legacy = new Uint8Array(sections.reduce((sum, section) => sum + section.payload.length, 0));
  let at = 0; for (const section of sections) { legacy.set(section.payload, at); at += section.payload.length; }
  for (const buffer of [legacy.buffer, envelope(sections)]) {
    const frame = decodeFrame(buffer);
    assert.equal(frame.actors.length, 10); assert.equal(frame.pickups.buffs.length, 10);
    assert.equal(frame.actors[9].kit.blinkSerial, 10);
  }
  baseView.setInt32(76, 11, true); assert.throws(() => decodeFrame(envelope(sections)), /actor count/);
});

function vladPayload() {
  const buffer = new ArrayBuffer(116), view = new DataView(buffer); let at = 0;
  const i = n => { view.setInt32(at, n, true); at += 4; }, f = n => { view.setFloat32(at, n, true); at += 4; };
  i(0x564c4431); i(2); i(0); i(-1); f(1.25); f(.2); f(2);
  for (const radius of [24, 80]) {
    i(1); i(1); i(1); i(0); f(960); f(540); f(1000); f(0); f(0); f(radius); i(0);
  }
  assert.equal(at, 116); return new Uint8Array(buffer);
}
function vladFinalPayload() {
  const buffer=new ArrayBuffer(352),v=new DataView(buffer);new Uint8Array(buffer).set(vladPayload());
  v.setInt32(0,0x564c4432,true);v.setInt32(4,4,true);let at=116;
  const i=n=>{v.setInt32(at,n,true);at+=4;},f=n=>{v.setFloat32(at,n,true);at+=4;};
  i(600);i(1);f(2);
  for(let n=0;n<3;n++){f(500+n*300);f(800);f(100);f(100);i(n===0?-1:1);f(2);i(3);i(0);f(0);f(.91);i(0);}
  i(1);i(1);i(10);i(0);f(500);f(800);f(450);f(0);f(0);f(14);i(2);i(0);
  i(3);f(.2);f(1);f(900);f(800);i(1);i(11);f(700);f(800);f(1);f(.3);
  assert.equal(at,352);return new Uint8Array(buffer);
}
test('Vlad linked targets, rage, kisses, sword and phantoms decode in both wire formats',()=>{
  const payload=vladFinalPayload(),section={id:0x564c4432,flags:1,payload},base=voltFrame();
  const legacy=new Uint8Array(base.byteLength+payload.length);
  legacy.set(new Uint8Array(base,0,340));legacy.set(payload,340);legacy.set(new Uint8Array(base,340),340+payload.length);
  const a=decodeFrame(legacy.buffer),b=decodeFrame(envelope([section,...sectionsOf(sectionFrame()).reverse()]));
  assert.deepEqual(a,b);assert.equal(a.vlad.goths.length,3);assert.equal(a.vlad.goths[0].hp,100);
  assert.equal(a.vlad.kisses.flights[0].owner,2);assert.equal(a.vlad.rageUntil,600);assert.equal(a.vlad.rate,2);
  assert.equal(a.vlad.sword.phase,3);assert.equal(a.vlad.ghosts.length,1);
  for(const [at,n,float=false]of [[4,7],[116,-1],[120,2],[124,4,true],[128,-1,true],[136,101,true],[140,0,true],[144,0],[152,31],[172,-1],[260,129],[296,51,true],[300,3],[308,4],[312,-1,true],[328,17],[332,0],[348,-1,true]]){
    const invalid=vladFinalPayload();new DataView(invalid.buffer)[float?'setFloat32':'setInt32'](at,n,true);
    assert.throws(()=>decodeFrame(sectionFrame(base,[{...section,payload:invalid}])));
  }
  for(let n=0;n<payload.length;n++)assert.throws(()=>decodeFrame(sectionFrame(base,[{...section,payload:payload.slice(0,n)}])));
  for(const phase of [3,5])assert.equal(isCutscene(0,0,-1,-1,phase),true);
});
test('Vlad phases, cone flights and combines decode in both formats and reversed sections', () => {
  const payload = vladPayload(), section = { id: 0x564c4431, flags: 1, payload };
  const base = voltFrame(), legacy = new Uint8Array(base.byteLength + payload.length);
  legacy.set(new Uint8Array(base, 0, 340)); legacy.set(payload, 340); legacy.set(new Uint8Array(base, 340), 340 + payload.length);
  const a = decodeFrame(legacy.buffer), b = decodeFrame(envelope([section, ...sectionsOf(sectionFrame()).reverse()]));
  assert.deepEqual(a, b); assert.equal(a.vlad.size, 2); assert.equal(a.vlad.facing, -1);
  assert.equal(a.vlad.keys.flights[0].radius, 24); assert.equal(a.vlad.combines.flights[0].radius, 80);
  assert.equal(decodeFrame(base).vlad, null); assert.equal(isCutscene(0, 0, -1, -1, 1), true);
  for (const [at, n, float = false] of [[4, 3], [8, 43], [12, 0], [16, -1, true], [20, -2, true], [24, 4, true],
    [28, 129], [32, 2], [36, 0], [40, 43], [44, NaN, true], [52, 6002, true], [64, 321, true], [68, 2049]]) {
    const invalid = vladPayload(); new DataView(invalid.buffer)[float ? 'setFloat32' : 'setInt32'](at, n, true);
    assert.throws(() => decodeFrame(sectionFrame(base, [{ ...section, payload: invalid }])));
  }
  for (let n = 0; n < payload.length; n++) assert.throws(() => decodeFrame(sectionFrame(base, [{ ...section, payload: payload.slice(0, n) }])));
});

function mentorPayload() {
  const buffer = new ArrayBuffer(88), v = new DataView(buffer); let at = 0;
  const i = n => { v.setInt32(at, n, true); at += 4; }, f = n => { v.setFloat32(at, n, true); at += 4; };
  i(0x4d4e5431); i(2); i(1); f(.5); i(-1); f(1.25);
  i(1); i(1); i(9); i(0); f(100); f(200); f(270); f(0); i(7); f(0);
  i(0); i(1); i(7); i(0); f(120); f(220);
  return new Uint8Array(buffer);
}

function mentorFinalPayload() {
  const buffer = new ArrayBuffer(252), v = new DataView(buffer); let at = 88;
  new Uint8Array(buffer).set(mentorPayload()); v.setInt32(0, 0x4d4e5432, true);
  const i = n => { v.setInt32(at,n,true); at+=4; }, f = n => { v.setFloat32(at,n,true); at+=4; };
  i(4);i(0);f(2100);f(900);f(120);f(150);i(-1);f(5);
  i(7);i(0);f(0);f(.79);i(0);i(0);
  for(let n=0;n<2;n++){i(2);f(.2);i(7);f(1);f(1.1);f(1100);f(1000);i(1);}
  i(1);i(1);i(11);i(0);f(2100);f(900);f(-500);f(0);i(0);f(Math.PI);i(0);
  assert.equal(at,252); return new Uint8Array(buffer);
}

test('Mentor finale carries separate HP, status, eye lasers and sparse wood planes in both formats', () => {
  const payload=mentorFinalPayload(), section={id:0x4d4e5432,flags:1,payload};
  const parts=sectionsOf(sectionFrame()); const b=decodeFrame(envelope([section,...parts.reverse()]));
  const base=voltFrame(), legacy=new Uint8Array(base.byteLength+payload.length);
  legacy.set(new Uint8Array(base,0,340));legacy.set(payload,340);legacy.set(new Uint8Array(base,340),340+payload.length);
  assert.deepEqual(decodeFrame(legacy.buffer),b);
  assert.equal(b.mentor.phase,4);assert.equal(b.mentor.assistantHp,120);assert.equal(b.mentor.assistantFrost.stacks,7);
  assert.equal(b.mentor.assistantEyes.phase,2);assert.equal(b.mentor.planes.flights[0].target,0);
  for(const [offset,value,float=false] of [[88,5],[92,43],[96,NaN,true],[100,-1,true],[104,151,true],[108,0,true],[112,0],
    [116,-1,true],[120,31],[136,-1],[144,3],[148,-1,true],[172,2],[208,129],[212,2],[216,0],[220,43],[240,1]]) {
    const bytes=mentorFinalPayload(), v=new DataView(bytes.buffer);v[float?'setFloat32':'setInt32'](offset,value,true);
    assert.throws(()=>decodeFrame(sectionFrame(voltFrame(),[{...section,payload:bytes}])));
  }
  for(let n=0;n<payload.length;n++) assert.throws(()=>decodeFrame(sectionFrame(voltFrame(),[{...section,payload:payload.slice(0,n)}])));
  assert.equal(decodeFrame(voltFrame()).mentor,null);
});
test('Mentor beams, gait, torpedo upserts and confirmed money decode in either envelope', () => {
  const section = { id: 0x4d4e5431, flags: 1, payload: mentorPayload() };
  const legacy = new Uint8Array(voltFrame().byteLength + section.payload.length);
  // Encounter payloads precede Volt in legacy frames.
  legacy.set(new Uint8Array(voltFrame(), 0, 340)); legacy.set(section.payload, 340);
  legacy.set(new Uint8Array(voltFrame(), 340), 340 + section.payload.length);
  const a = decodeFrame(legacy.buffer), b = decodeFrame(envelope([section, ...sectionsOf(sectionFrame()).reverse()]));
  assert.deepEqual(a, b);
  assert.equal(a.mentor.facing, -1); assert.equal(a.mentor.beamAxis, 1); assert.equal(a.mentor.beamPhase, 2);
  assert.equal(a.mentor.flights[0].target, 7); assert.equal(a.mentor.money[0].player, 7);
  for (const [offset, value, float = false] of [[4, 3], [8, 2], [12, -1, true], [16, 0], [20, NaN, true], [24, 129],
    [28, 2], [32, 0], [36, 43], [40, Infinity, true], [48, 2002, true], [56, -1], [64, 2049], [68, 129], [72, 0], [76, 43]]) {
    const payload = mentorPayload(), v = new DataView(payload.buffer); v[float ? 'setFloat32' : 'setInt32'](offset, value, true);
    assert.throws(() => decodeFrame(sectionFrame(voltFrame(), [{ ...section, payload }])));
  }
  for (let n = 0; n < section.payload.length; n++) assert.throws(() => decodeFrame(sectionFrame(voltFrame(), [{ ...section, payload: section.payload.slice(0, n) }])));
});
test('v2 sections preserve legacy records, Blink serials, stuns and snapshot event suppression',()=>{
  const legacy=voltFrame();assert.deepEqual(decodeFrame(sectionFrame(legacy)),decodeFrame(legacy));
  const snapshot=legacy.slice(0,368);new DataView(snapshot).setInt32(364,0,true);
  assert.deepEqual(decodeFrame(sectionFrame(snapshot)),decodeFrame(snapshot));
  const sections=sectionsOf(sectionFrame());
  assert.deepEqual(decodeFrame(envelope(sections.reverse())),decodeFrame(legacy));
  const unknown={id:123456,flags:0,payload:Uint8Array.of(1,2,3)};
  sections.splice(2,0,unknown);
  assert.deepEqual(decodeFrame(envelope(sections)),decodeFrame(legacy));
  unknown.flags=1;assert.throws(()=>decodeFrame(envelope(sections)),/Unknown required/);
});
test('v2 rejects invalid versions, duplicate/missing IDs, flags, lengths and crossing section boundaries',()=>{
  for(const [offset,value] of [[4,3],[8,-1],[8,33],[12,0],[16,-1],[16,2147483647],[20,2]]) {
    const b=sectionFrame();new DataView(b).setInt32(offset,value,true);assert.throws(()=>decodeFrame(b));
  }
  const sections=sectionsOf(sectionFrame());
  assert.throws(()=>decodeFrame(envelope([...sections,sections[0]])),/section/);
  assert.throws(()=>decodeFrame(envelope(sections.filter(s=>s.id!==1))),/Missing required/);
  const extra={...sections[0],payload:new Uint8Array(sections[0].payload.length+4)};
  extra.payload.set(sections[0].payload);
  assert.throws(()=>decodeFrame(envelope([extra,...sections.slice(1)])),/section length/);
  const moved={...sections[0],payload:sections[0].payload.slice(0,-4)};
  assert.throws(()=>decodeFrame(envelope([moved,...sections.slice(1)])),/length/);
  const b=sectionFrame();for(let n=0;n<b.byteLength;n++) assert.throws(()=>decodeFrame(b.slice(0,n)));
});
test('v2 keeps exact class validation and rejects non-finite values and mismatched payload magics',()=>{
  const b=sectionFrame(), parts=sectionsOf(b), classes=parts.find(s=>s.id===0x434c5331);
  new DataView(classes.payload.buffer,classes.payload.byteOffset).setInt32(12,42,true);
  assert.throws(()=>decodeFrame(envelope(parts)),/class/);
  const core=parts.find(s=>s.id===1);
  new DataView(core.payload.buffer,core.payload.byteOffset).setFloat32(16,NaN,true);
  assert.throws(()=>decodeFrame(envelope(parts)));
  for (const id of [0x50555031,0x4b495232,0x564c5431]) {
    const sections=sectionsOf(sectionFrame()).filter(s=>s.id!==id);
    sections.push({id,flags:1,payload:new Uint8Array(4)});
    assert.throws(()=>decodeFrame(envelope(sections)),/section/);
  }
});


test('Bruno position extension preserves legacy fields, validates bounds and decodes reordered sections', () => {
  const payload = new Uint8Array(8), view = new DataView(payload.buffer);
  view.setInt32(0, 0x42525031, true); view.setFloat32(4, 1700, true);
  const section = { id: 0x42525031, flags: 1, payload };
  assert.equal(decodeFrame(sectionFrame(voltFrame(), [section])).bruno.y, 1700);
  assert.equal(decodeFrame(envelope([section, ...sectionsOf(sectionFrame()).reverse()])).bruno.y, 1700);
  const base = voltFrame(), legacy = new Uint8Array(base.byteLength + 8);
  legacy.set(new Uint8Array(base).slice(0,340)); legacy.set(payload,340); legacy.set(new Uint8Array(base).slice(340),348);
  assert.equal(decodeFrame(legacy.buffer).bruno.y, 1700);
  for (const y of [-1, ARENA_HEIGHT + 1, NaN, Infinity]) {
    view.setFloat32(4,y,true);
    assert.throws(() => decodeFrame(sectionFrame(voltFrame(), [section])), /Bruno position/);
  }
  view.setFloat32(4,1700,true); view.setInt32(0,42,true);
  assert.throws(() => decodeFrame(sectionFrame(voltFrame(), [section])), /Bruno position section/);
});

function timurAttackPayload(count = 2) {
  const payload = new Uint8Array(28 + count * 32), v = new DataView(payload.buffer);
  v.setInt32(0, 0x544d5231, true); v.setFloat32(4, 1700, true);
  v.setInt32(8, 2, true); v.setFloat32(12, .5, true);
  v.setFloat32(16, 5, true); v.setFloat32(20, 5 + Math.PI, true); v.setInt32(24, count, true);
  for (let i = 0; i < count; i++) {
    const at = 28 + i * 32;
    v.setInt32(at, 2, true); v.setFloat32(at + 4, .05, true);
    v.setInt32(at + 8, i + 1, true); v.setInt32(at + 12, 3, true);
    for (const offset of [16, 20, 24, 28]) v.setFloat32(at + offset, 500 + i * 100, true);
  }
  return payload;
}

test('Timur simultaneous tongues and untargeted spin decode in both formats and reordered sections', () => {
  const payload = timurAttackPayload(10), section = { id: 0x544d5231, flags: 1, payload };
  const modern = decodeFrame(envelope([section, ...sectionsOf(sectionFrame()).reverse()]));
  const base = voltFrame(), legacy = new Uint8Array(base.byteLength + payload.length);
  legacy.set(new Uint8Array(base, 0, 340)); legacy.set(payload, 340);
  legacy.set(new Uint8Array(base, 340), 340 + payload.length);
  assert.deepEqual(decodeFrame(legacy.buffer), modern);
  assert.equal(modern.bruno.y, 1700); assert.equal(modern.timurAttacks.spin.phase, 2);
  assert.equal(modern.timurAttacks.tongues.length, 10);
  assert.deepEqual(modern.timurAttacks.tongues.map(t => t.target), [1,2,3,4,5,6,7,8,9,10]);
  assert.deepEqual(decodeFrame(voltFrame()).timurAttacks.tongues, []);
});

test('Timur specials reject invalid phases, geometry, duplicate targets, counts and truncation', () => {
  for (const [offset, value, float = false] of [[4,-1,true],[4,ARENA_HEIGHT+1,true],[8,3],[12,-1,true],
    [16,NaN,true],[24,11],[28,0],[32,3,true],[36,0],[40,0],[44,-1,true],[48,ARENA_HEIGHT+1,true],[68,1]]) {
    const payload = timurAttackPayload(), v = new DataView(payload.buffer);
    v[float ? 'setFloat32' : 'setInt32'](offset, value, true);
    assert.throws(() => decodeFrame(sectionFrame(voltFrame(), [{id:0x544d5231, flags:1, payload}])));
  }
  const payload = timurAttackPayload();
  for (let i = 0; i < payload.length; i++)
    assert.throws(() => decodeFrame(sectionFrame(voltFrame(), [{id:0x544d5231, flags:1, payload:payload.slice(0,i)}])));
});
