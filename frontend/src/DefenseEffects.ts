import type { Graphics } from 'pixi.js';
import type { DefenseFrame, Combo, Element, Point } from './defense';

const tau = Math.PI * 2;
const colors = { ACID: 0xa2ff36, CRUCIBLE: 0xffb019, ELECTROLYSIS: 0xc98bff, STATUE: 0xffd66e, MINT: 0xffc431,
  FLAMETHROWER: 0xff7432, CRYOCANNON: 0xaafaff, RAILGUN: 0xbb91ff, HYDROCANNON: 0x4aa5ff, SYNTHESIZER: 0xd8acff, THERMAL: 0x62eeff, SUPERCONDUCTOR: 0x85ffff, TIDE: 0x9feaff,
  INSTABILITY: 0xffde41, CYCLONE: 0x6bfaff, GEYSER: 0xff673a, ION: 0x7d70ff,
  PLASMA: 0xff478f, STEAM: 0xffac65, STORM: 0x518fff };

export function drawZone(g: Graphics, zone: NonNullable<DefenseFrame['zones']>[number], tick: number, mix = 1, mintPool?: { intervalSeconds: number; durationSeconds: number }) {
  const { radius: r, type, until, id, previous } = zone;
  const x = previous ? previous.x + (zone.x - previous.x) * mix : zone.x;
  const y = previous ? previous.y + (zone.y - previous.y) * mix : zone.y;
  if (!r) return;
  const color = colors[type], fade = Math.max(0, Math.min(1, (until - tick) / 18));
  const phase = tick / 60 + id;
  g.circle(x, y, r).fill({ color, alpha: .19 * fade }).stroke({ color, width: 4, alpha: .76 * fade });
  if (type === 'MINT') {
    g.circle(x, y, r * .96).fill({ color: 0xee970b, alpha: .58 * fade });
    g.circle(x, y, r * .83).fill({ color, alpha: .62 * fade });
    for (let i = 0; i < 6; i++) {
      const a = i * 2.4 + id, d = r * (.38 + .18 * (i % 3));
      const size = r * (.07 + .05 * Math.sin(phase * 5 + i * 4));
      g.star(x + Math.cos(a)*d, y + Math.sin(a)*d, 4, size, size * .3)
        .fill({ color: 0xfffbc3, alpha: fade });
    }
    const age = mintPool ? mintPool.durationSeconds + (tick - until) / 60 : tick / 60;
    const ripple = (age / (mintPool?.intervalSeconds ?? .5)) % 1;
    g.circle(x, y, r * ripple).stroke({ width: 4, color: 0xfff6af, alpha: (1 - ripple) * fade });
    return;
  }
  if (type === 'ACID' || type === 'CRUCIBLE') {
    const acid = type === 'ACID';
    g.circle(x, y, r * .88).fill({ color: acid ? 0x58dd18 : 0xff5b0d, alpha: .31 * fade });
    for (let i = 0; i < 8; i++) {
      const t = (phase * 1.6 + i * .37) % 1, a = i * 2.4 + id;
      const d = r * (.22 + .18 * (i % 4));
      g.circle(x + Math.cos(a)*d, y + Math.sin(a)*d - t*r*.17, r * (.03 + .07*t))
        .fill({ color, alpha: (1-t) * fade }).stroke({ width: 3, color: acid ? 0xe7ff97 : 0xfff496, alpha: fade * (1-t) });
    }
    return;
  }
  if (type === 'CYCLONE') {
    for (let i = 0; i < 3; i++) {
      const a = i * tau / 3 + phase * 4;
      g.moveTo(x, y);
      for (let j = 1; j <= 12; j++) {
        const angle = a + j * .24, d = r * j / 13;
        g.lineTo(x + Math.cos(angle) * d, y + Math.sin(angle) * d);
      }
      g.stroke({ color: i === 1 ? 0x429aff : 0xe9ffff, width: 9, alpha: .68 * fade });
      g.star(x - Math.cos(a) * r * .9, y - Math.sin(a) * r * .9, 6, 14, 4, a).fill({ color: 0xffffff, alpha: fade });
    }
    g.circle(x, y, r * .14).fill({ color: 0x1e4277, alpha: fade }).stroke({ color, width: 6, alpha: fade });
    return;
  }
  if (type === 'ION') {
    const heat = zone.stacks ?? 0;
    for (let i = 0; i < 8; i++) {
      const a = tau * i / 8 + phase, d = r * (.46 + .12 * Math.sin(phase * 5 + i));
      g.circle(x + Math.cos(a) * d, y + Math.sin(a) * d, r * (.35 + .05 * Math.cos(a * 3)))
        .fill({ color: i % 2 ? 0xff54b1 : 0x27daff, alpha: (.18 + heat * .018) * fade });
    }
    for (let i = 0; i < heat; i++) {
      const a = tau * i / heat - phase * 3;
      g.star(x + Math.cos(a) * r * .8, y + Math.sin(a) * r * .8, 4, 15, 5, a).fill({ color: 0xffdf77, alpha: fade });
    }
    return;
  }
  if (type === 'STORM') {
    const wave = Math.max(0, until - tick) % 30 / 30;
    g.circle(x, y, r * (1 - wave)).stroke({ color: 0x94fcff, width: 6, alpha: wave * fade });
  }
  for (let i = 0; i < 6; i++) {
    const a = i * tau / 6 + id;
    const px = x + Math.cos(a) * r * .64, py = y + Math.sin(a) * r * .64;
    if (type === 'TIDE') {
      g.moveTo(px, py).lineTo(x + Math.cos(a + .15) * r * .42, y + Math.sin(a + .15) * r * .42)
        .lineTo(x + Math.cos(a) * r * .19, y + Math.sin(a) * r * .19)
        .stroke({ color: 0xffffff, alpha: fade * (.56 + .25 * Math.sin(phase * 5 + i)), width: 4 });
    } else if (type === 'STEAM') {
      const t = (phase + i * .37) % 1;
      g.circle(px + Math.cos(phase * 4 + i) * r * .08, py - t * r * .22, r * (.13 + t * .25))
        .fill({ color: 0xffedd8, alpha: .5 * fade * Math.sin(t * Math.PI) });
    } else {
      g.circle(px, py, 4 + 3 * Math.sin(phase * 6 + i)).fill({ color: 0xffea65, alpha: fade });
    }
  }
}

export function comboShot(g: Graphics, type: Combo, from: Point, to: Point, age: number,
                         hot = false, burst = 0, stage = 0) {
  const color = stage === 1 ? 0x77ffff : stage === 2 ? 0xff682f : hot ? 0xff7034 : colors[type];
  const dx = to.x - from.x, dy = to.y - from.y;
  const progress = Math.min(1, .1 + age * 1.25);
  const x = from.x + dx * progress, y = from.y + dy * progress;
  const alpha = Math.min(1, (1 - age) * 4);
  const angle = Math.atan2(dy, dx);
  const line = (width: number, tint = color) => ({ width, color: tint, alpha });
  if (type === 'INSTABILITY') {
    for (let i = 0; i < 3; i++) {
      const a = age * 12 + i * tau / 3;
      g.beginPath().arc(x, y, 24, a, a + 1.65).stroke(line(6, [0x6cefff, 0xff6329, 0xffe547][i]));
    }
    g.star(x, y, stage === 1 ? 6 : stage === 2 ? 5 : 4, 20, 9, age * 9).fill({ color, alpha });
  } else if (type === 'CYCLONE') {
    for (let i = 0; i < 3; i++) {
      const a = age * 16 + i * 2;
      g.beginPath().arc(x, y + i * 11 - 11, 25 - i * 6, a, a + 4.7).stroke(line(6, i === 1 ? 0xffffff : color));
    }
  } else if (type === 'GEYSER') {
    const h = Math.sin(progress * Math.PI) * 70;
    g.star(x, y - h, 5, 23, 15, age * 13).fill({ color: 0x261834, alpha }).stroke(line(5));
    g.star(x, y - h, 4, 13, 4, age * 13).fill({ color: 0xffb345, alpha });
  } else if (type === 'ION') {
    for (let i = 0; i < 7; i++) {
      const t = progress * (1 - i * .085), d = 13 * Math.sin(i + age * 15);
      for (const sign of [-1, 1])
        g.circle(from.x + dx * t - sign * Math.sin(angle) * d, from.y + dy * t + sign * Math.cos(angle) * d, 11 - i)
          .fill({ color: sign > 0 ? 0xff72db : 0x55efff, alpha });
    }
  } else if (type === 'SUPERCONDUCTOR') {
    for (const sign of [-1, 1]) {
      g.moveTo(from.x, from.y);
      for (let i = 1; i <= 16; i++) {
        const d = sign * Math.sin(i * Math.PI / 16) * Math.sin(i * 1.45 + age * 14) * 20;
        g.lineTo(from.x + dx * i / 16 - Math.sin(angle) * d, from.y + dy * i / 16 + Math.cos(angle) * d);
      }
      g.stroke(line(6, sign === 1 ? 0xffed63 : color));
    }
  } else if (type === 'TIDE') {
    // Pixi continues an arc from the previous stroke's endpoint unless it starts a new path.
    for (let i = 0; i < 3; i++)
      g.beginPath().arc(x - i * 13 * Math.cos(angle), y - i * 13 * Math.sin(angle), 24 - i * 4,
        angle - 1.3, angle + 1.3).stroke(line(8 - i, i === 1 ? 0x3984ff : color));
  } else if (type === 'STEAM') {
    for (let i = 0; i < 6; i++) {
      const t = progress * (1 - i * .14);
      g.circle(from.x + dx * t, from.y + dy * t - Math.sin(age * 8 + i) * 10, 7 + t * 16)
        .fill({ color: i % 2 ? 0xfff3d9 : color, alpha: alpha * .72 });
    }
  } else {
    g.moveTo(from.x + dx * progress * .65, from.y + dy * progress * .65).lineTo(x, y).stroke(line(9));
    g.circle(x, y, 17).fill({ color, alpha }).stroke(line(4, 0xffffff));
    if (type === 'PLASMA') {
      for (let i = 0; i < 3; i++) {
        const a = age * 10 + i * tau / 3;
        g.circle(x + Math.cos(a) * 22, y + Math.sin(a) * 22, 7).fill({ color: 0xffcb45, alpha });
      }
    } else if (type === 'STORM') {
      g.poly([x + 5, y - 22, x - 12, y + 3, x, y + 3, x - 5, y + 22, x + 12, y - 3, x, y - 3])
        .fill({ color: 0xffef59, alpha });
    } else {
      g.star(x, y, hot ? 5 : 6, 21, hot ? 10 : 6, age * 6).fill({ color: 0xffffff, alpha });
    }
  }
  if (progress === 1 || type === 'SUPERCONDUCTOR') {
    const t = type === 'SUPERCONDUCTOR' ? age : (age - .72) / .28;
    const radius = 8 + Math.max(0, t) * (burst || 32);
    g.circle(to.x, to.y, radius).stroke(line(burst ? 10 : 4));
    if (burst) g.star(to.x, to.y, 10, radius, radius * .55, age)
      .fill({ color, alpha: alpha * .38 }).stroke(line(4, 0xffffff));
  }
}

export function obsidianShell(g: Graphics, x: number, y: number, size: number) {
  for (let i = 0; i < 6; i++) {
    const a = tau * i / 6;
    const px = x + Math.cos(a) * 46 * size, py = y + Math.sin(a) * 44 * size;
    g.star(px, py, 3, 18 * size, 10 * size, a).fill(0x26142e)
      .stroke({ color: 0xff783d, width: 3 * size });
  }
}

export function drawShards(g: Graphics, p: Point, radius: number, age: number, gold = false) {
  if (age >= 1) return;
  for (let i = 0; i < 12; i++) {
    const a = tau * i / 12, d = radius * (1 - (1 - age) ** 2) * (i % 2 ? 1 : .72);
    const x = p.x + Math.cos(a) * d, y = p.y + Math.sin(a) * d;
    g.star(x, y, 3, 22, 8, a + age * 4).fill({ color: gold ? 0xffbd36 : 0x24102e, alpha: 1 - age })
      .stroke({ color: gold ? 0xfff3a5 : 0xff9a41, width: 4, alpha: 1 - age });
  }
}

const facets = [0x93faff, 0xffdc4d, 0x478aff, 0xff673a];

export function synthShot(g: Graphics, from: Point, to: Point, age: number, phase: Element, color: number, radius: number) {
  const t = Math.min(1, age / .55);
  const x = from.x + (to.x - from.x) * t, y = from.y + (to.y - from.y) * t;
  if (t < 1) {
    for (let i = 0; i < 4; i++) {
      const a = i * Math.PI / 2 + t * 5;
      g.star(x + Math.cos(a) * 18, y + Math.sin(a) * 18, 4, 12, 6, a).fill(facets[i]);
    }
    g.circle(x, y, 13).fill(color).stroke({ color: 0xffffff, width: 3 });
    return;
  }
  const impact = (age - .55) / .45, alpha = 1 - impact, r = radius * Math.sqrt(impact);
  g.circle(x, y, r).fill({ color, alpha: alpha * .18 }).stroke({ color, width: 8, alpha });
  if (phase === 'WATER') {
    g.circle(x, y, r * .74).stroke({ color: 0xdbefff, width: 6, alpha });
    g.circle(x, y, r * .48).stroke({ color, width: 10, alpha });
  } else {
    for (let i = 0; i < 10; i++) {
      const a = i * tau / 10, px = x + Math.cos(a) * r, py = y + Math.sin(a) * r;
      if (phase === 'FROST')
        g.star(px, py, 6, 22, 6, a).fill({ color, alpha }).stroke({ color: 0xffffff, width: 2, alpha });
      else g.poly([px - 14, py, px + 4, py - 28 - 38 * impact, px + 14, py, px, py + 12])
        .fill({ color: 0xff4821, alpha }).stroke({ color: 0xffdf6c, width: 4, alpha });
    }
  }
}

export function phaseRing(g: Graphics, x: number, y: number, color: number, remaining: number) {
  g.circle(x, y, 54).stroke({ color: 0x201532, width: 10 });
  const a = -Math.PI / 2, end = a + tau * Math.max(0, Math.min(1, remaining));
  g.beginPath().arc(x, y, 54, a, end).stroke({ color, width: 7 });
  g.star(x + 54 * Math.cos(end), y + 54 * Math.sin(end), 4, 15, 7, end)
    .fill(color).stroke({ color: 0xffffff, width: 2 });
}
