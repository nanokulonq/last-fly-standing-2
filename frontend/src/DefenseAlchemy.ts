import type { Graphics } from 'pixi.js';
import type { DefenseFrame, Point } from './defense';

const gold = 0xffc333, shine = 0xfff6af, dark = 0x412436;
const tau = Math.PI * 2;

export function metalGauge(g: Graphics, x: number, y: number, count: number) {
  g.roundRect(x - 45, y + 34, 90, 17, 7).fill(0x151821).stroke({ width: 2, color: gold });
  for (let i = 0; i < 10; i++) {
    g.roundRect(x - 40 + i * 8, y + 37, 6, 11, 2).fill(i < count ? gold : 0x544032);
    if (i < count) g.rect(x - 39 + i * 8, y + 38, 4, 3).fill(shine);
  }
}

export function alchemyStatus(g: Graphics, x: number, y: number, scale: number, time: number,
                              enemy: Pick<DefenseFrame['enemies'][number], 'marked' | 'golden' | 'gilding' | 'corrosion'>) {
  if (enemy.golden) {
    const w = 36 * scale, h = 56 * scale;
    g.poly([x, y-h, x+w, y-h*.45, x+w*.76, y+h*.72, x, y+h, x-w*.76, y+h*.72, x-w, y-h*.45])
      .fill({ color: gold, alpha: .48 }).stroke({ color: shine, width: 5 });
    g.star(x+w*.6, y-h*.6, 4, 14+6*Math.sin(time*8), 4).fill(0xffffff);
  }
  if (enemy.marked) {
    const top = y - 64 * scale + 4 * Math.sin(time * 6);
    g.regularPoly(x, top, 18, 4).fill(dark).stroke({ width: 4, color: gold });
    g.star(x, top, 4, 12, 4, time).fill(shine);
  }
  for (let j = 0; j < (enemy.gilding ?? 0); j++)
    g.circle(x - 35 * scale, y + (26 - j * 15) * scale, 6).fill(gold).stroke({ color: dark, width: 2 });
  for (let j = 0; j < (enemy.corrosion ?? 0); j++)
    g.circle(x + 35 * scale, y + (30 - j * 12) * scale, 5).fill(0xc5ff38).stroke({ color: 0x145120, width: 2 });
}

export function ionArc(g: Graphics, from: Point, to: Point, age: number) {
  const dx = to.x - from.x, dy = to.y - from.y;
  const length = Math.max(1, Math.hypot(dx, dy));
  for (const sign of [-1, 1]) {
    g.moveTo(from.x, from.y);
    for (let i = 1; i <= 12; i++) {
      const t = i / 12;
      const shift = sign * Math.sin(Math.PI * t) * (12 + 10 * Math.sin(i * 19.7 + age * 25));
      g.lineTo(from.x + dx*t - dy/length*shift, from.y + dy*t + dx/length*shift);
    }
    g.stroke({ width: 5, color: sign > 0 ? 0xcd95ff : shine, alpha: 1 - age });
  }
  const back = age * age;
  g.regularPoly(to.x - dx*back, to.y - dy*back, 11, 6, age * 9).fill(gold).stroke({ color: shine, width: 3 });
  g.star(to.x, to.y, 6, 28 * (1-age), 6).fill({ color: shine, alpha: 1-age });
}

export function alchemyShot(g: Graphics, type: string, from: Point, to: Point, age: number,
                            stage = 0, critical = false, radius = 0) {
  const dx = to.x - from.x, dy = to.y - from.y;
  if (type === 'MINT') {
    const t = Math.max(0, (age - stage * .036) / .64);
    if (!t || t >= 1) return;
    const spread = Math.sin(t * Math.PI) * (stage - 5.5) * 5;
    const angle = Math.atan2(dy, dx);
    const x = from.x + dx*t - Math.sin(angle)*spread, y = from.y + dy*t + Math.cos(angle)*spread;
    g.moveTo(x, y).lineTo(x-dx*.09, y-dy*.09).stroke({ width: 6, color: critical ? 0xff6224 : gold, alpha: .64 });
    if (critical) g.star(x, y, 7, 22, 10, t*6).fill(0xff8234);
    g.ellipse(x, y, 4 + 8*Math.abs(Math.cos(t*13)), 14).fill(gold).stroke({ color: dark, width: 3 });
    g.rect(x-2, y-8, 4, 16).fill(shine);
    return;
  }
  const t = Math.min(1, age / .72), alpha = Math.min(1, (1 - age) * 4);
  const x = from.x + dx*t, y = from.y + dy*t;
  const tint = type === 'ACID' ? 0xb5ff20 : type === 'STATUE' ? 0x93faff : type === 'CRUCIBLE' ? 0xff7423 : 0xd1f343;
  if (t === 1) {
    const r = (age - .72) / .28 * (radius || 55);
    for (let i = 0; i < 8; i++) {
      const a = i * tau / 8;
      g.circle(x + Math.cos(a)*r, y + Math.sin(a)*r, 9*alpha).fill(i % 2 ? tint : shine);
    }
    return;
  }
  if (type === 'NEUTRAL_BASIC') {
    const h = y - 78 * Math.sin(t * Math.PI), a = tau * t;
    g.moveTo(x, h).lineTo(x+Math.sin(a)*26, h-Math.cos(a)*26).stroke({ width: 13, color: 0xd7fffb });
    g.circle(x+Math.sin(a)*26, h-Math.cos(a)*26, 8).fill(gold);
    g.circle(x, h, 17).fill(0x58ab46).stroke({ width: 4, color: 0xdeffff });
    g.circle(x, h+4, 11).fill(tint);
    g.circle(x-6, h-7, 5).fill(0xffffff);
  } else if (type === 'STATUE') {
    const a = Math.atan2(dy, dx);
    g.moveTo(from.x, from.y).lineTo(x, y).stroke({ width: 5, color: tint, alpha: .48 });
    g.regularPoly(x, y, 19, 4, a).fill(gold).stroke({ width: 4, color: tint });
    g.star(x, y, 4, 16, 5, age*9).fill(shine);
  } else if (type === 'CRUCIBLE') {
    for (let i = 5; i >= 0; i--) {
      const z = i * .04;
      g.circle(x - dx*z, y - dy*z - i*3, 21-i*3).fill(i > 1 ? 0xf03b19 : tint);
    }
    g.circle(x, y, 14).fill(gold);
    g.star(x, y, 5, 14, 6, age*14).fill(shine);
  } else {
    for (let i = 0; i < 5; i++) {
      const a = i * tau / 5 + t * 9;
      g.circle(x + Math.cos(a)*19, y + Math.sin(a)*19, 7).fill(0x77de42);
    }
    g.circle(x, y, 16).fill(tint).stroke({ width: 4, color: 0x216c42 });
    g.circle(x-4, y-5, 6).fill(0xffffff);
  }
}
