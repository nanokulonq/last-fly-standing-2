import { test } from 'node:test';
import assert from 'node:assert/strict';
import { HitStagger, hitDefaults } from '../src/hitStagger.mjs';
import { decodeFrame } from '../src/protocol.mjs';

const near = (a, b) => assert.ok(Math.abs(a - b) < 1e-9, `${a} != ${b}`);

test('stagger follows world direction, stays bounded and settles after a frame stall', () => {
  for (const angle of [0, Math.PI / 2, Math.PI, -Math.PI / 2]) {
    const h = new HitStagger(); h.hit(angle);
    assert.equal(h.flash, 1);
    for (let i = 0; i < 80; i++) {
      h.update(.005);
      near(h.x * Math.sin(angle) - h.y * Math.cos(angle), 0);
      assert.ok(Math.hypot(h.x, h.y) <= hitDefaults.distance);
      assert.ok(Math.abs(h.rotation) <= hitDefaults.degrees * Math.PI / 180);
      assert.ok(h.squash >= 0 && h.squash <= hitDefaults.squash);
    }
    h.update(2);
    for (const k of ['x', 'y', 'rotation', 'squash', 'flash']) near(h[k], 0);
  }
});

test('rapid alternating hits replace offsets and preserve continuous wing phase', () => {
  const h = new HitStagger();
  for (let i = 0; i < 1000; i++) {
    const phase = h.wingPhase;
    h.hit(i % 2 ? Math.PI : 0);
    near(h.wingPhase, phase); near(h.x, 0); near(h.y, 0);
    h.update(.02);
    assert.ok(Math.hypot(h.x, h.y) <= hitDefaults.distance);
  }
  h.reset(); near(h.wingPhase, 0); near(h.rotation, 0); near(h.flash, 0);
});

test('stagger and integrated wing boost are independent of frame rate', () => {
  const a = new HitStagger(), b = new HitStagger(); a.hit(.7); b.hit(.7);
  for (let i = 0; i < 6; i++) a.update(1 / 30);
  for (let i = 0; i < 24; i++) b.update(1 / 120);
  for (const k of ['x', 'y', 'rotation', 'squash', 'flash', 'wingPhase']) near(a[k], b[k]);
  a.update(.3); b.update(.2); near(a.wingPhase, b.wingPhase);
});

function hitFrame() {
  const data = new ArrayBuffer(280), v = new DataView(data);
  v.setInt32(4, 60, true); v.setInt32(156, 0x434c5331, true); v.setFloat32(216, -1, true);
  v.setInt32(224, 0x48555231, true); v.setInt32(228, 2, true);
  for (let p = 232; p < 280; p += 24) {
    v.setInt32(p, 7, true); v.setFloat32(p + 4, 500, true); v.setFloat32(p + 8, 400, true);
    v.setFloat32(p + 12, 1.5, true); v.setFloat32(p + 16, .5, true); v.setInt32(p + 20, 59, true);
  }
  return data;
}

test('confirmed player hits preserve simultaneous events and actual fractional damage', () => {
  const f = decodeFrame(hitFrame());
  assert.equal(f.playerHits.length, 2);
  assert.deepEqual(f.playerHits[0], { player: 7, x: 500, y: 400, angle: 1.5, damage: .5, tick: 59 });
});

test('player hit section rejects invalid counts, payloads, future ticks and truncation', () => {
  for (const [at, n] of [[224, 0], [228, -1], [228, 257], [232, 0], [252, -1], [252, 61]]) {
    const data = hitFrame(); new DataView(data).setInt32(at, n, true);
    assert.throws(() => decodeFrame(data), /player hit/);
  }
  for (const at of [236, 240, 244, 248]) {
    const data = hitFrame(); new DataView(data).setFloat32(at, NaN, true);
    assert.throws(() => decodeFrame(data), /player hit/);
  }
  const zero = hitFrame(); new DataView(zero).setFloat32(248, 0, true); assert.throws(() => decodeFrame(zero), /player hit/);
  assert.throws(() => decodeFrame(hitFrame().slice(0, 279)), /player hit/);
});
