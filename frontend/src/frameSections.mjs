export const FrameSection = Object.freeze({ core: 1, flight: 2, phase: 3, vlad: 0x564c4431, vladFinal: 0x564c4432,
  classes: 0x434c5331, hits: 0x48555231, pickups: 0x50555031, kirill: 0x4b495232, kirillFinale: 0x4b495233, mentor: 0x4d4e5431, mentorFinal: 0x4d4e5432, volt: 0x564c5431, brunoPosition: 0x42525031, timurAttacks: 0x544d5231, symbiote: 0x53594d31, cryo: 0x43525931, arc: 0x56415231, parasites: 0x53595031, aceMarks: 0x41434531, aceEchoes: 0x41434532, queen: 0x51554531, aceDiscs: 0x41434533 });
export const FRAME_MAGIC = 0x4c465332;
const known = new Set(Object.values(FrameSection));

/** Index bounded, length-delimited sections without copying their payloads. */
export function frameReader(buffer) {
  if (buffer.byteLength > 2 * 1024 * 1024) throw new Error('Invalid frame length');
  const view = new DataView(buffer);
  let offset = 0, end = buffer.byteLength, selected = false, nonFinite = false;
  const sections = new Map();
  const sectioned = end >= 4 && view.getInt32(0, true) === FRAME_MAGIC;
  if (sectioned) {
    if (end < 12 || view.getInt32(4, true) !== 2) throw new Error('Invalid frame version');
    const count = view.getInt32(8, true);
    if (count < 5 || count > 32) throw new Error('Invalid section count');
    let at = 12;
    for (let i = 0; i < count; i++) {
      if (at + 12 > end) throw new Error('Invalid section header');
      const id = view.getInt32(at, true), length = view.getInt32(at + 4, true), flags = view.getInt32(at + 8, true);
      at += 12;
      if (id <= 0 || sections.has(id) || length < 0 || length > end - at || (flags !== 0 && flags !== 1))
        throw new Error('Invalid section length, ID or flags');
      if (!known.has(id) && flags === 1) throw new Error('Unknown required section');
      sections.set(id, { start: at, end: at + length, read: !known.has(id) });
      at += length;
    }
    if (at !== end) throw new Error('Invalid frame length');
  }
  const check = bytes => { if (offset + bytes > end) throw new Error('Invalid section/frame length'); };
  const complete = () => { if (sectioned && selected && offset !== end) throw new Error('Invalid section length'); };
  const select = (id, required = true) => {
    if (!sectioned) return true;
    complete();
    const section = sections.get(id);
    if (!section) {
      if (required) throw new Error('Missing required section');
      return false;
    }
    if (section.read) throw new Error('Duplicate section read');
    offset = section.start; end = section.end; selected = section.read = true;
    return true;
  };
  return {
    int: () => { check(4); const v = view.getInt32(offset, true); offset += 4; return v; },
    float: () => {
      check(4); const v = view.getFloat32(offset, true); offset += 4;
      if (!Number.isFinite(v)) nonFinite = true;
      return v;
    },
    byte: () => { check(1); return view.getUint8(offset++); },
    remaining: () => end - offset,
    select,
    optional: id => sectioned ? select(id, false) : offset + 4 <= end && view.getInt32(offset, true) === id,
    finish: () => {
      if (nonFinite) throw new Error("Invalid non-finite frame value");
      if (sectioned) {
        complete();
        for (const section of sections.values()) if (!section.read) throw new Error('Unread known section');
      } else if (offset !== end) throw new Error('Invalid frame length');
    },
  };
}
