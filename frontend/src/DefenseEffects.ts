import type { Graphics } from 'pixi.js';
import type { DefenseFrame, Dual, Point } from './defense';

const tau = Math.PI * 2;
const colors = { THERMAL: 0x62eeff, SUPERCONDUCTOR: 0x85ffff, TIDE: 0x9feaff,
  PLASMA: 0xff478f, STEAM: 0xffac65, STORM: 0x518fff };

export function drawZone(g: Graphics, zone: NonNullable<DefenseFrame['zones']>[number], tick: number) {
  const { x, y, radius: r, type, until, id } = zone;
  if (!r) return;
  const color = colors[type], fade = Math.max(0, Math.min(1, (until - tick) / 18));
  const phase = tick / 60 + id;
  g.circle(x, y, r).fill({ color, alpha: .19 * fade }).stroke({ color, width: 4, alpha: .76 * fade });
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

export function dualShot(g: Graphics, type: Dual, from: Point, to: Point, age: number,
                         hot = false, burst = 0) {
  const color = hot ? 0xff7034 : colors[type];
  const dx = to.x - from.x, dy = to.y - from.y;
  const progress = Math.min(1, .1 + age * 1.25);
  const x = from.x + dx * progress, y = from.y + dy * progress;
  const alpha = Math.min(1, (1 - age) * 4);
  const angle = Math.atan2(dy, dx);
  const line = (width: number, tint = color) => ({ width, color: tint, alpha });
  if (type === 'SUPERCONDUCTOR') {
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
