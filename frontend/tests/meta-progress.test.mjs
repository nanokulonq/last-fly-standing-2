import { test } from 'node:test';
import assert from 'node:assert/strict';
import { activePath, achievements, nodes, unlocked } from '../src/metaProgress.mjs';
import { decodeFrame } from '../src/protocol.mjs';
import { FrameSection, FRAME_MAGIC } from '../src/frameSections.mjs';
import ru from '../src/locales/ru.mjs';

test('achievement thresholds unlock both exclusive paths and retain their ancestors', () => {
  const state = { slowTicks: 0, shots: 10000, selected: 'FROST' };
  assert.ok(unlocked(state, 'FROST')); assert.equal(unlocked(state, 'SNOW'), false);
  state.slowTicks = 30000; assert.ok(unlocked(state, 'SNOW_II')); assert.equal(unlocked(state, 'BEAM'), false);
  state.slowTicks = 180000; assert.ok(nodes.filter(n => n.class === 'CRYO').every(n => unlocked(state, n.id)));
  assert.deepEqual([...activePath('WINTER_BEAM')], ['WINTER_BEAM', 'BEAM', 'TRAIL', 'FROST']);
  assert.deepEqual([...activePath('SNOW_II')], ['SNOW_II', 'SNOW', 'TRAIL', 'FROST']);
  for (const node of nodes) for (const key of [node.name, node.description, node.branch].filter(Boolean)) assert.ok(Object.hasOwn(ru, key), key);
  for (const achievement of achievements) assert.ok(Object.hasOwn(ru, achievement.name));
});

function fixture() {
  const b = new ArrayBuffer(496), v = new DataView(b);
  v.setInt32(4, 60, true); v.setInt32(8, 1, true); v.setInt32(76, 2, true);
  v.setInt32(80, 1, true); v.setFloat32(96, 5, true); v.setInt32(140, 2, true); v.setFloat32(156, 5, true);
  v.setInt32(272, 60, true); v.setInt32(276, FrameSection.classes, true); v.setInt32(280, 2, true);
  v.setInt32(284, 1, true); v.setInt32(288, 2, true); v.setInt32(332, 2, true);
  v.setFloat32(432, -1, true); v.setInt32(440, FrameSection.hits, true);
  v.setInt32(448, FrameSection.cryo, true); v.setInt32(452, 1, true);
  v.setInt32(456, 1, true); v.setInt32(460, 75, true);
  for (const [at, n] of [[464, 100], [468, 200], [472, 500], [476, 200], [484, 100], [488, 200]]) v.setFloat32(at, n, true);
  v.setInt32(480, 1, true); v.setInt32(492, 180, true);
  return b;
}
function sections(buffer, extension = FrameSection.cryo) {
  const parts = [[1, 0, 212], [2, 212, 276], [FrameSection.classes, 276, 412], [3, 412, 440], [FrameSection.hits, 440, 448], [extension, 448, buffer.byteLength]];
  const out = new ArrayBuffer(buffer.byteLength + 12 + parts.length * 12), v = new DataView(out); let at = 0;
  for (const n of [FRAME_MAGIC, 2, parts.length]) { v.setInt32(at, n, true); at += 4; }
  for (const [id, start, end] of parts.reverse()) {
    for (const n of [id, end - start, 1]) { v.setInt32(at, n, true); at += 4; }
    new Uint8Array(out, at, end - start).set(new Uint8Array(buffer, start, end - start)); at += end - start;
  }
  return out;
}
test('Cryo ray and bounded trails decode in both formats and reordered sections', () => {
  const b = fixture(), expected = [{ id: 1, beamUntil: 75, x: 100, y: 200, endX: 500, endY: 200, trails: [{ x: 100, y: 200, until: 180 }] }];
  assert.deepEqual(decodeFrame(b).cryo, expected); assert.deepEqual(decodeFrame(sections(b)).cryo, expected);
  assert.deepEqual(decodeFrame(b.slice(0, 448)).cryo, []);
});
test('Cryo rejects wrong owners, duplicate capacity, invalid lifetimes, geometry and truncation', () => {
  for (const [at, value, float = false] of [[452, 9], [456, 2], [460, -1], [460, 60], [464, -1, true], [472, Infinity, true], [480, 33], [492, 60], [492, 181]]) {
    const b = fixture(); new DataView(b)[float ? 'setFloat32' : 'setInt32'](at, value, true);
    assert.throws(() => decodeFrame(b));
  }
  for (let n = 449; n < 496; n++) assert.throws(() => decodeFrame(fixture().slice(0, n)));
});

test('Symbiote has two direct mutually exclusive branches with independent healing requirements', () => {
  const state = { symbioteHeartHealing: 0, symbioteHealing: 50000, symbioteHearts: 500 };
  assert.ok(unlocked(state, 'LIFE_FORCE')); assert.equal(unlocked(state, 'INSATIABLE'), false);
  assert.ok(unlocked(state, 'OVERGROWTH')); state.symbioteHeartHealing = 10000; assert.ok(unlocked(state, 'INSATIABLE'));
  assert.deepEqual([...activePath('INSATIABLE')], ['INSATIABLE', 'LEECH', 'LIFE_FORCE']);
  assert.deepEqual([...activePath('OVERGROWTH')], ['OVERGROWTH', 'NUTRIENTS', 'LIFE_FORCE']);
  assert.equal(activePath('INSATIABLE').has('NUTRIENTS'), false);
});

test('Ace milestones can accrue before prerequisites, then equip one terminal path', () => {
  const state = { aceHits: 1999, aceFullTicks: 90000, aceFullHits: 10000 };
  assert.ok(unlocked(state, 'INERTIA'));
  for (const id of ['AUTO_AIM', 'TRACER_BELT', 'WIDE_FRONT', 'ZEROED_TARGET']) assert.equal(unlocked(state, id), false);
  state.aceHits++;
  state.aceFullTicks = 17999;
  assert.ok(unlocked(state, 'AUTO_AIM'));
  assert.equal(unlocked(state, 'ZEROED_TARGET'), false);
  state.aceFullTicks++;
  assert.ok(unlocked(state, 'ZEROED_TARGET'));
  assert.equal(unlocked(state, 'WIDE_FRONT'), false);
  state.aceFullTicks = 90000;
  assert.ok(unlocked(state, 'WIDE_FRONT'));
  assert.deepEqual([...activePath('WIDE_FRONT')], ['WIDE_FRONT', 'TRACER_BELT', 'AUTO_AIM', 'INERTIA']);
  assert.deepEqual([...activePath('ZEROED_TARGET')], ['ZEROED_TARGET', 'TRACER_BELT', 'AUTO_AIM', 'INERTIA']);
});

function aceMarksFrame() {
  const b = fixture().slice(0, 492), v = new DataView(b);
  v.setInt32(288, 0, true);
  for (const [at, n] of [[448, FrameSection.aceMarks], [452, 1], [456, 1], [460, 28], [464, 0], [468, 360], [472, 8], [476, 15]])
    v.setInt32(at, n, true);
  for (const [at, n] of [[480, 100], [484, 200], [488, 65]]) v.setFloat32(at, n, true);
  return b;
}

test('Ace mark snapshots preserve per-volley charge and expiry in both formats', () => {
  const b = aceMarksFrame(), expected = [{ id: 1, volley: 28, boss: 0, until: 360, hits: 8, required: 15, x: 100, y: 200, radius: 65 }];
  assert.deepEqual(decodeFrame(b).aceMarks, expected);
  assert.deepEqual(decodeFrame(sections(b, FrameSection.aceMarks)).aceMarks, expected);
  assert.deepEqual(decodeFrame(b.slice(0, 448)).aceMarks, []);
  new DataView(b).setInt32(468, 450, true);
  expected[0].until = 450;
  assert.deepEqual(decodeFrame(b).aceMarks, expected);
  assert.deepEqual(decodeFrame(sections(b, FrameSection.aceMarks)).aceMarks, expected);
});

test('Ace mark state rejects non-Ace owners, duplicate marks, invalid charge, geometry and deadlines', () => {
  for (const [at, value, float = false] of [[288, 2], [452, 321], [456, 9], [460, 0], [464, 11], [468, 451],
    [472, 15], [476, 14], [480, -1, true], [488, 0, true]]) {
    const b = aceMarksFrame();
    new DataView(b)[float ? 'setFloat32' : 'setInt32'](at, value, true);
    assert.throws(() => decodeFrame(b));
    assert.throws(() => decodeFrame(sections(b, FrameSection.aceMarks)));
  }
  const single = aceMarksFrame(), view = new DataView(single);
  view.setInt32(472, 2, true);
  view.setInt32(476, 3, true);
  assert.equal(decodeFrame(single).aceMarks[0].until, 360);
  view.setInt32(468, 361, true);
  assert.throws(() => decodeFrame(single), /Ace mark/);
  const b = aceMarksFrame(), duplicate = new Uint8Array(528);
  duplicate.set(new Uint8Array(b));
  duplicate.set(new Uint8Array(b, 456), 492);
  new DataView(duplicate.buffer).setInt32(452, 2, true);
  assert.throws(() => decodeFrame(duplicate.buffer), /Ace mark/);
});

test('Ace echo ranks unlock along their own path and require the intermediate achievement', () => {
  const state = { aceDashes: 1000, aceDashHits: 999, aceEchoHits: 2000 };
  assert.ok(unlocked(state, 'KINETIC_ECHO'));
  assert.ok(!unlocked(state, 'COORDINATED_VOLLEY_II'));
  assert.ok(!unlocked(state, 'PARTING_GIFT'));
  state.aceDashHits++;
  assert.ok(unlocked(state, 'COORDINATED_VOLLEY_II'));
  assert.ok(unlocked(state, 'PARTING_GIFT'));
  assert.deepEqual([...activePath('PARTING_GIFT')], ['PARTING_GIFT', 'COORDINATED_VOLLEY', 'KINETIC_ECHO', 'INERTIA']);
  assert.ok(!activePath('COORDINATED_VOLLEY_II').has('TRACER_BELT'));
});

test('Brood terminals require their own branch parent and equip mutually exclusive paths', () => {
  const state = { queenCompanionHits: 1999, queenEmptyHits: 100, queenFullTicks: 17999, queenSurvivedHits: 250 };
  assert.ok(unlocked({}, 'BROOD'));
  assert.ok(!unlocked(state, 'REPLACEMENT'));
  assert.ok(!unlocked(state, 'LAST_STAND'));
  state.queenCompanionHits++;
  state.queenFullTicks++;
  assert.ok(unlocked(state, 'REPLACEMENT'));
  assert.ok(unlocked(state, 'LAST_STAND'));
  assert.ok(!unlocked(state, 'LOCKED_IN'));
  assert.ok(!unlocked(state, 'IMMORTALITY'));
  assert.deepEqual([...activePath('REPLACEMENT')], ['REPLACEMENT', 'FOCUS_FIRE', 'BROOD']);
  assert.deepEqual([...activePath('LOCKED_IN')], ['LOCKED_IN', 'FOCUS_FIRE', 'BROOD']);
  assert.deepEqual([...activePath('LAST_STAND')], ['LAST_STAND', 'LIVING_ARMOR', 'BROOD']);
  assert.deepEqual([...activePath('IMMORTALITY')], ['IMMORTALITY', 'LIVING_ARMOR', 'BROOD']);
});

test('Ace echo state validates timed echoes and untimed decoys in both frame formats', () => {
  const b = aceMarksFrame(), view = new DataView(b);
  for (const [at, n] of [[448, FrameSection.aceEchoes], [456, 8], [460, 1], [464, 230], [468, 59]]) view.setInt32(at, n, true);
  for (const [at, n] of [[472, 100], [476, 200], [480, 1.5], [484, 0], [488, 0]]) view.setFloat32(at, n, true);
  const timed = { id: 8, owner: 1, until: 230, lastShot: 59, x: 100, y: 200, angle: 1.5, hp: 0, maxHp: 0 };
  const decoy = b.slice(0), decoyView = new DataView(decoy);
  decoyView.setInt32(464, 0, true);
  decoyView.setFloat32(484, 4, true);
  decoyView.setFloat32(488, 10, true);
  for (const encode of [b => b, b => sections(b, FrameSection.aceEchoes)]) {
    assert.deepEqual(decodeFrame(encode(b)).aceEchoes, [timed]);
    assert.deepEqual(decodeFrame(encode(decoy)).aceEchoes, [{ ...timed, until: 0, hp: 4, maxHp: 10 }]);
    for (const [frame, at, n, float = false] of [
      [b, 456, 0], [b, 460, 9], [b, 464, 0], [b, 464, 241], [b, 468, 61], [b, 472, -1, true],
      [decoy, 464, 230], [decoy, 484, 0, true], [decoy, 484, 11, true],
    ]) {
      const invalid = frame.slice(0), bad = new DataView(invalid);
      bad[float ? 'setFloat32' : 'setInt32'](at, n, true);
      assert.throws(() => decodeFrame(encode(invalid)), /Ace echo/);
    }
  }
  assert.deepEqual(decodeFrame(b.slice(0, 448)).aceEchoes, []);
});

test('Ace discs have independent goals with a shared launch prerequisite', () => {
  const state = { aceHits: 1000, aceOrbitHits: 499, aceLaunchHits: 1000, aceFullSalvos: 150 };
  assert.ok(unlocked(state, 'KINETIC_DISCS'));
  assert.ok(!unlocked(state, 'AUTO_AIM'));
  assert.ok(!unlocked(state, 'RETURN_TRAJECTORY'));
  assert.ok(!unlocked(state, 'CIRCULAR_SAW'));
  state.aceOrbitHits++;
  assert.ok(unlocked(state, 'RETURN_TRAJECTORY'));
  assert.ok(unlocked(state, 'CIRCULAR_SAW'));
  assert.deepEqual([...activePath('CIRCULAR_SAW')], ['CIRCULAR_SAW', 'LAUNCH_CIRCUIT', 'KINETIC_DISCS', 'INERTIA']);
  assert.deepEqual([...activePath('RETURN_TRAJECTORY')], ['RETURN_TRAJECTORY', 'LAUNCH_CIRCUIT', 'KINETIC_DISCS', 'INERTIA']);
});

test('Ace disc records validate slots, modes and living Ace owners in both frame formats', () => {
  const b = new ArrayBuffer(504), v = new DataView(b);
  new Uint8Array(b).set(new Uint8Array(aceMarksFrame().slice(0, 448)));
  v.setInt32(448, FrameSection.aceDiscs, true); v.setInt32(452, 2, true);
  const expected = [
    { owner: 1, slot: 0, mode: 1, x: 100, y: 200, angle: .5 },
    { owner: 1, slot: 2, mode: 4, x: 300, y: 400, angle: -.5 },
  ];
  for (const [i, disc] of expected.entries()) {
    const at = 456 + i * 24;
    for (const [j, value] of [disc.owner, disc.slot, disc.mode].entries()) v.setInt32(at + j * 4, value, true);
    for (const [j, value] of [disc.x, disc.y, disc.angle].entries()) v.setFloat32(at + 12 + j * 4, value, true);
  }
  for (const encode of [b => b, b => sections(b, FrameSection.aceDiscs)]) {
    assert.deepEqual(decodeFrame(encode(b)).aceDiscs, expected);
    for (const [at, n, float = false] of [[452, 31], [460, 3], [464, 0], [464, 5], [484, 0], [468, -1, true], [476, NaN, true], [288, 1], [96, 0, true]]) {
      const invalid = b.slice(0), bad = new DataView(invalid);
      bad[float ? 'setFloat32' : 'setInt32'](at, n, true);
      assert.throws(() => decodeFrame(encode(invalid)), /Ace disc|non-finite/);
    }
    assert.throws(() => decodeFrame(encode(b.slice(0, -1))), /Ace disc/);
  }
  assert.deepEqual(decodeFrame(b.slice(0, 448)).aceDiscs, []);
});
