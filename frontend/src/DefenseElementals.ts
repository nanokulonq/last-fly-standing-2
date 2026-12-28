import type { Graphics } from 'pixi.js';
import { ink } from './DefenseArt';
import type { AreaView } from './DefenseView';
import type { DefenseFrame, DefenseRoom, Point } from './defense';

const tau = Math.PI * 2;
type Area = DefenseRoom['areas'][number];

/** A giant blade in the ground. The red sector shows where its tower cannot shoot. */
export function drawSwords(layer: AreaView, g: Graphics, swords: NonNullable<Area['swords']>, cells: Point[], tick: number) {
  for (const { cell, x, y, hits, start } of swords) {
    const p = cells[cell], angle = Math.atan2(y - p.y, x - p.x);
    const drop = Math.min(1, Math.max(0, (tick - start) / 14)), height = 420 * (1 - drop ** 2);
    if (layer.mounts.has(cell)) layer.fields.moveTo(p.x, p.y).arc(p.x, p.y, 210, angle - Math.PI / 4, angle + Math.PI / 4)
      .lineTo(p.x, p.y).fill({ color: 0xff3b2e, alpha: .2 * drop }).stroke({ color: 0xff8a5c, width: 4, alpha: .6 * drop });
    g.ellipse(x, y + 4, 34, 14).fill({ color: ink, alpha: .75 * drop });
    for (let i = 0; i < 5; i++) g.star(x - 28 + i * 14, y + 4 + 6 * (i % 2), 5, 11, 6, i).fill({ color: 0x77685a, alpha: drop });
    const age = tick - start - 14;
    if (age >= 0 && age < 24) g.circle(x, y, 40 + 5 * age).stroke({ color: 0xffb26b, width: 10, alpha: 1 - age / 24 });
    const blade = layer.effect(layer.art.vlad.sword);
    blade.anchor.set(.5, .06);
    blade.position.set(x, y - height);
    blade.rotation = Math.PI;
    blade.scale.set(.5);
    blade.alpha = Math.min(1, drop * 3);
    for (let i = 0; i < 10; i++) g.rect(x - 49 + i * 10, y + 24, 8, 10)
      .fill(i < hits ? 0xff8a5c : 0x3a2b2b).stroke({ color: ink, width: 2 });
  }
}

/** Souls orbit inside until the clock runs out and the copies walk away. */
export function drawPortals(g: Graphics, portals: NonNullable<Area['portals']>, tick: number) {
  for (const { x, y, radius, start, until, souls = 0 } of portals) {
    if (tick >= until) continue;
    const open = Math.min(1, Math.max(0, (tick - start) / 15), (until - tick) / 10);
    const r = radius * open, phase = tick / 60, left = (until - tick) / (until - start);
    g.circle(x, y, r).fill({ color: 0x1b1550, alpha: .5 }).stroke({ color: 0x8fe9ff, width: 8, alpha: .85 });
    for (let arm = 0; arm < 4; arm++) {
      const a = arm * tau / 4 - phase * 2;
      g.moveTo(x, y);
      for (let i = 1; i <= 14; i++) g.lineTo(x + Math.cos(a + i * .2) * r * i / 15, y + Math.sin(a + i * .2) * r * i / 15);
      g.stroke({ color: arm % 2 ? 0xb58cff : 0x7fdcff, width: 10, alpha: .55 });
    }
    for (let i = 0; i < 12; i++) {
      const a = i * tau / 12;
      g.moveTo(x + Math.cos(a) * r * .86, y + Math.sin(a) * r * .86).lineTo(x + Math.cos(a) * r * .95, y + Math.sin(a) * r * .95)
        .stroke({ color: 0xe9fbff, width: 6, alpha: .9 });
    }
    const hand = -Math.PI / 2 + tau * (1 - left);
    g.moveTo(x, y).lineTo(x + Math.cos(hand) * r * .8, y + Math.sin(hand) * r * .8).stroke({ color: 0xffffff, width: 7, alpha: .9 });
    for (let i = 0; i < Math.min(souls, 24); i++) {
      const a = i * tau / Math.min(souls, 24) + phase * 1.5, d = r * (.5 + .08 * Math.sin(phase * 5 + i));
      g.circle(x + Math.cos(a) * d, y + Math.sin(a) * d, 11).fill({ color: 0xd9fbff, alpha: .95 })
        .stroke({ color: 0x5f7dff, width: 4 });
    }
  }
}

export function drawSurges(g: Graphics, team: number, current: DefenseFrame, previous: DefenseFrame | null, mix: number) {
  for (const surge of current.surges ?? []) {
    if (surge.team !== team) continue;
    const prior = previous?.surges?.find(s => s.team === team && s.id === surge.id) ?? surge;
    const x = prior.x + (surge.x - prior.x) * mix, y = prior.y + (surge.y - prior.y) * mix;
    const tick = current.tick + mix * 3, r = surge.radius, a = surge.direction;
    const alpha = Math.min(1, Math.max(0, (surge.until - tick) / 15));
    const ux = Math.cos(a), uy = Math.sin(a);
    g.circle(x, y, r).fill({ color: 0x1f7be0, alpha: .42 * alpha });
    // Trailing rows roll toward the crest.
    for (let i = 0; i < 4; i++) {
      const row = (i / 4 + tick / 40) % 1, back = r * (1 - 1.7 * row), width = Math.sqrt(Math.max(0, r * r - back * back)) * .9;
      const bend = r * .22;
      g.moveTo(x - ux * back - uy * width, y - uy * back + ux * width)
        .quadraticCurveTo(x - ux * (back - bend * 2), y - uy * (back - bend * 2), x - ux * back + uy * width, y - uy * back - ux * width)
        .stroke({ color: i % 2 ? 0x8fd8ff : 0x4aa5ff, width: 12, alpha: .75 * alpha * Math.sin(Math.PI * row) });
    }
    g.beginPath().arc(x, y, r, a - 1.15, a + 1.15).stroke({ color: 0x2f8df2, width: 46, alpha: .85 * alpha });
    g.beginPath().arc(x, y, r + 16, a - 1.05, a + 1.05).stroke({ color: 0xeafaff, width: 14, alpha });
    for (let i = 0; i < 11; i++) {
      const b = a - 1.1 + i * .22, d = r + 14 + 12 * Math.sin(tick * .35 + i * 2);
      g.circle(x + Math.cos(b) * d, y + Math.sin(b) * d, 13 + i % 3 * 5).fill({ color: 0xffffff, alpha: .88 * alpha });
    }
  }
}
