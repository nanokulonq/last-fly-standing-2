import type { Graphics } from 'pixi.js';
import type { DefenseFrame, Point } from './defense';

type Jet = NonNullable<DefenseFrame['jets']>[number];

// Intersect the forward strip with the tower's range circle, matching the server.
export function firingLane(g: Graphics, from: Point, angle: number, range: number, halfWidth: number, color: number) {
  const dx = Math.cos(angle), dy = Math.sin(angle), width = Math.min(halfWidth, range);
  const arc = Math.asin(width / range);
  const x = from.x + range * dx, y = from.y + range * dy;
  if (width > 0) g.beginPath().moveTo(from.x + dy * width, from.y - dx * width)
    .arc(from.x, from.y, range, angle - arc, angle + arc)
    .lineTo(from.x - dy * width, from.y + dx * width).closePath()
    .fill({ color, alpha: .24 }).stroke({ color, width: 4, alpha: .95 });
  const size = Math.min(28, range / 3);
  g.moveTo(from.x, from.y).lineTo(x, y).stroke({ color: 0xffffff, width: 3, alpha: .78 });
  g.poly([x, y, x - size * (dx + .7 * dy), y - size * (dy - .7 * dx),
    x - size * (dx - .7 * dy), y - size * (dy + .7 * dx)]).fill(0xffffff);
}

export function engineerShot(g: Graphics, type: string, from: Point, end: Point, age: number, critical = false) {
  const angle = Math.atan2(end.y - from.y, end.x - from.x);
  const dx = Math.cos(angle), dy = Math.sin(angle), distance = Math.hypot(end.x - from.x, end.y - from.y);
  const start = Math.min(42, distance * .5), x = from.x + start * dx, y = from.y + start * dy;
  const alpha = Math.min(1, (1 - age) * 4);
  if (type === 'RAILGUN') {
    const fade = (1 - age) ** 2;
    for (const [width, color] of [[36, 0x5624f3], [15, 0xdf7aff], [6, 0xffffff]])
      g.moveTo(x, y).lineTo(end.x, end.y).stroke({ width, color, alpha: fade });
    for (let i = 0; i < 6; i++) {
      const d = (distance - start) * (i + age) / 6;
      g.beginPath().arc(x + dx * d, y + dy * d, 8 + age * 32, angle - 2, angle + 2)
        .stroke({ width: 4, color: 0xbbfaff, alpha: fade });
    }
    g.star(x, y, 6, 64 * fade, 12 * fade, angle).fill({ color: 0xfffce1, alpha });
    return;
  }
  const ice = type === 'CRYOCANNON';
  const r = ice ? 13 : critical ? 9 : 6;
  const d = Math.min(1, age / .74) * Math.max(0, distance - start - (ice ? 0 : 1.7 * r));
  const px = x + d * dx, py = y + d * dy;
  const tint = ice ? 0x7effff : critical ? 0xff6d22 : 0xffd76c;
  const tail = ice ? 0 : Math.max(0, d - 55);
  g.moveTo(x + tail * dx, y + tail * dy).lineTo(px, py).stroke({ color: tint, width: ice ? 12 : critical ? 8 : 4, alpha: .55 * alpha });
  if (age < .4) g.star(x, y, 5, (1 - age * 2.5) * 31, 8, angle).fill({ color: tint, alpha });
  if (ice) {
    for (let i = 0; i < 3; i++) {
      const a = age * 13 + i * Math.PI * 2 / 3;
      g.star(px + 18 * Math.cos(a), py + 18 * Math.sin(a), 4, 9, 3, a).fill({ color: tint, alpha });
    }
  } else {
    // Brass casing ejected to the right of the chamber.
    const side = 30 + 44 * age;
    g.moveTo(from.x - dy * side, from.y + dx * side)
      .lineTo(from.x - dy * side + 12 * Math.cos(18 * age), from.y + dx * side + 12 * Math.sin(18 * age))
      .stroke({ width: 6, color: 0xffba39, alpha });
  }
  if (!ice && age >= .74) {
    g.star(end.x, end.y, 6, r * 4 * alpha, r, angle + age).fill({ color: tint, alpha });
    return;
  }
  g.poly([px + 1.7*r*dx, py + 1.7*r*dy, px - r*dy, py + r*dx,
    px - r*(dx+dy), py + r*(dx-dy), px + r*(dy-dx), py - r*(dx+dy), px + r*dy, py - r*dx])
    .fill({ color: ice ? 0x6786a9 : 0x9ca6ae, alpha }).stroke({ color: ice ? tint : 0x192331, width: 3, alpha });
  g.moveTo(px - dx*r, py - dy*r).lineTo(px + dx*r, py + dy*r).stroke({ color: 0xffffff, width: 4, alpha });
  if (ice && age > .72) g.star(end.x, end.y, 6, r * 3, r, angle + age).fill({ color: tint, alpha });
}

export function drawJet(g: Graphics, from: Point, jet: Jet, range: number, width: number, fire: boolean, time: number) {
  const dx = Math.cos(jet.direction), dy = Math.sin(jet.direction);
  const x = from.x + dx * 44, y = from.y + dy * 44;
  const heat = jet.cooling ? jet.cooling / 90 : jet.heat / 300;
  if (fire) {
    g.moveTo(from.x + dx * 21, from.y + dy * 21).lineTo(x, y)
      .stroke({ width: 19, color: 0xff1905, alpha: heat, cap: 'round' });
    g.circle(x, y, 10).fill({ color: 0xffb028, alpha: heat });
  }
  if (jet.cooling) {
    for (let i = 0; i < 8; i++) {
      const p = (1 - heat + i / 8) % 1;
      g.circle(x + Math.sin(i * 19 + p * 3) * p * 42, y - 93 * p, 6 + 21 * p)
        .fill({ color: 0xebfaff, alpha: (1 - p) * heat * .64 });
    }
    return;
  }
  const length = Math.max(0, range - 44);
  const angle = Math.atan2(width, range);
  const spread = fire ? Math.sin(angle) * range : width;
  const reach = fire ? range * Math.cos(angle) : range;
  const ex = from.x + dx * reach, ey = from.y + dy * reach;
  if (fire) {
    g.beginPath().moveTo(x, y).lineTo(ex + dy * spread, ey - dx * spread)
      .arc(from.x, from.y, range, jet.direction - angle, jet.direction + angle)
      .closePath().fill({ color: 0xff4a0a, alpha: .38 });
  } else {
    for (const [size, color, alpha] of [[2 * width, 0x257bfc, .32], [width, 0x22ceff, .72], [9, 0xe7ffff, .95]])
      g.moveTo(x, y).lineTo(ex, ey).stroke({ width: size, color, alpha });
  }
  for (let i = 0; i < (fire ? 26 : 13); i++) {
    const p = (time * (fire ? 2 : 3.5) + i * .618) % 1;
    const phase = Math.sin(i * 31 + time * 6);
    const side = phase * spread * (fire ? .8 * p : .65);
    const d = p * (length - (fire ? (range - reach) * phase ** 2 : 0));
    const px = x + dx * d - dy * side, py = y + dy * d + dx * side;
    if (fire) {
      const r = Math.min(14 + jet.heat / 30, spread * .26) * (.6 + p);
      const tip = Math.min(3 * r, length - d), sway = phase * r;
      g.beginPath().moveTo(px - dx * r, py - dy * r)
        .quadraticCurveTo(px - dy * r * 2, py + dx * r * 2, px + dx * tip - dy * sway, py + dy * tip + dx * sway)
        .quadraticCurveTo(px + dy * r * 2, py - dx * r * 2, px - dx * r, py - dy * r)
        .fill({ color: p < .55 ? 0xffad15 : 0xff481e, alpha: .92 - .45 * p });
      g.circle(px, py, r * .46).fill({ color: 0xfff993, alpha: 1 - p });
    } else {
      g.moveTo(px, py).lineTo(px + 26 * dx, py + 26 * dy).stroke({ width: 4, color: 0xbdffff, alpha: .85 });
      g.circle(ex + phase * width, ey + Math.cos(i * 23 + time * 9) * width, 4 + 8 * p)
        .stroke({ color: 0xbbfaff, width: 3, alpha: 1 - p });
    }
  }
}

export function frozenShell(g: Graphics, x: number, y: number, scale: number) {
  const r = 50 * scale;
  g.poly([x, y-r*1.6, x+r, y-r*.55, x+r*.8, y+r, x-r*.8, y+r, x-r, y-r*.55])
    .fill({ color: 0x51d5ff, alpha: .46 }).stroke({ color: 0xbaffff, width: 4 });
  g.moveTo(x-r*.8, y+r).lineTo(x+r*.36, y-r*.8).moveTo(x-r*.5, y+r).lineTo(x+r*.5, y-r*.38)
    .stroke({ width: 5, color: 0xffffff, alpha: .7 });
}
