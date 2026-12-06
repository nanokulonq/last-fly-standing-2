import { test } from 'node:test';
import assert from 'node:assert/strict';
import { decodeFrame, idleSymbiote } from '../src/protocol.mjs';
import { FrameSection, FRAME_MAGIC } from '../src/frameSections.mjs';

function fixture() {
  const buffer = new ArrayBuffer(520), v = new DataView(buffer); // 448 base + 72 Symbiote.
  v.setInt32(4, 60, true); v.setInt32(8, 1, true); v.setInt32(76, 2, true);
  v.setInt32(80, 1, true); v.setFloat32(96, 5, true); v.setInt32(140, 2, true); v.setFloat32(156, 5, true);
  v.setInt32(272, 60, true); v.setInt32(276, FrameSection.classes, true); v.setInt32(280, 2, true);
  v.setInt32(284, 1, true); v.setInt32(288, 4, true); v.setInt32(332, 2, true); v.setInt32(336, 2, true);
  v.setFloat32(432, -1, true); v.setInt32(440, FrameSection.hits, true);
  v.setInt32(448, FrameSection.symbiote, true); v.setInt32(452, 1, true);
  for (const [at, value] of [[456, 1], [464, 0], [468, 360], [488, 2], [492, 660], [496, 1], [500, 2], [504, 1], [508, 60], [516, 2]]) v.setInt32(at, value, true);
  for (const [at, value] of [[460, .5], [472, 900], [476, 500], [480, 53], [484, 105], [512, .5]]) v.setFloat32(at, value, true);
  return buffer;
}
function sectioned(buffer) {
  const payloads = [[1, 0, 212], [2, 212, 276], [FrameSection.classes, 276, 412], [3, 412, 440], [FrameSection.hits, 440, 448], [FrameSection.symbiote, 448, buffer.byteLength]];
  const out = new ArrayBuffer(buffer.byteLength + 12 + payloads.length * 12), v = new DataView(out); let at = 0;
  for (const n of [FRAME_MAGIC, 2, payloads.length]) { v.setInt32(at, n, true); at += 4; }
  for (const [id, start, end] of payloads.reverse()) {
    for (const n of [id, end - start, 1]) { v.setInt32(at, n, true); at += 4; }
    new Uint8Array(out, at, end - start).set(new Uint8Array(buffer, start, end - start)); at += end - start;
  }
  return out;
}
test('Symbiote state and actual healing decode identically in legacy and reordered sections', () => {
  const buffer = fixture(), expected = { id: 1, bonus: .5, boss: 0, markUntil: 360, x: 900, y: 500, rx: 53, ry: 105, ally: 2, linkUntil: 660 };
  for (const bytes of [buffer, sectioned(buffer)]) {
    const f = decodeFrame(bytes);
    assert.deepEqual(f.symbiote.states.get(1), expected);
    assert.deepEqual(f.symbiote.heals, [{ source: 2, recipient: 1, tick: 60, amount: .5, kind: 2 }]);
  }
  assert.deepEqual(decodeFrame(buffer.slice(0, 448)).symbiote, idleSymbiote());
  const snapshot = buffer.slice(0, 500); new DataView(snapshot).setInt32(496, 0, true);
  assert.equal(decodeFrame(snapshot).symbiote.states.get(1).ally, 2); assert.deepEqual(decodeFrame(snapshot).symbiote.heals, []);
});
test('Symbiote rejects malformed ownership, bounds, timers, links, healing and truncation', () => {
  for (const [offset, value, float = false] of [[452, 9], [456, 2], [460, 2010.1, true], [460, NaN, true], [464, 11], [468, 60],
    [472, -1, true], [480, 0, true], [484, Infinity, true], [488, 1], [488, 99], [492, 60], [496, 129], [500, 0], [508, 61], [512, -.1, true], [516, 3]]) {
    const bytes = fixture(), view = new DataView(bytes); view[float ? 'setFloat32' : 'setInt32'](offset, value, true);
    assert.throws(() => decodeFrame(bytes), /Symbiote/, `${offset}=${value}`);
  }
  const bytes = fixture();
  for (let length = 449; length < bytes.byteLength; length++) assert.throws(() => decodeFrame(bytes.slice(0, length)));
});
