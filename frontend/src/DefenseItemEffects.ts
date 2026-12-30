import { Container, Sprite, type Graphics } from 'pixi.js';
import type { DefenseArt } from './DefenseArt';
import { ink } from './DefenseArt';
import { itemKeys, type DefenseRoom, type ItemCast, type Point } from './defense';
import type { AreaView } from './DefenseView';

type Wall = NonNullable<DefenseRoom['areas'][number]['walls']>[number];
type Label = (value: string, x: number, y: number, color?: number) => unknown;
const RUBBLE_MS = 700;

/** Walls stand behind the crowd. A missing ID crumbles once, then its sprite is freed. */
export class Steles extends Container {
  private readonly standing = new Map<number, { sprite: Sprite; hp: number; hit: number }>();
  readonly rubble: (Point & { started: number })[] = [];

  constructor(private readonly art: DefenseArt) { super(); }

  update(walls: Wall[] = [], now: number) {
    for (const [id, { sprite }] of this.standing) if (!walls.some(w => w.id === id)) {
      this.rubble.push({ x: sprite.x, y: sprite.y, started: now });
      sprite.destroy();
      this.standing.delete(id);
    }
    while (this.rubble.length && this.rubble[0].started + RUBBLE_MS <= now) this.rubble.shift();
    for (const { id, x, y, hp, maxHp } of walls) {
      let wall = this.standing.get(id);
      if (!wall) {
        const sprite = this.addChild(new Sprite());
        sprite.anchor.set(.5, .78);
        wall = { sprite, hp, hit: -Infinity };
        this.standing.set(id, wall);
      }
      if (hp < wall.hp) wall.hit = now;
      wall.hp = hp;
      wall.sprite.texture = this.art.effects[hp * 2 <= maxHp ? 'stele-cracked' : 'stele'];
      const shake = Math.max(0, 1 - (now - wall.hit) / 260);
      wall.sprite.position.set(x, y);
      wall.sprite.rotation = .045 * shake * Math.sin(now / 17);
      wall.sprite.tint = shake > .5 ? 0xffb3a1 : 0xffffff;
    }
  }
}

export function beamPulse(layer: AreaView, g: Graphics, cast: ItemCast, tick: number) {
  const { x, y, fromX, fromY, radius, start, until } = cast;
  const age = Math.max(0, (tick - start) / (until - start)), fade = 1 - age;
  g.moveTo(fromX, fromY).lineTo(x, y).stroke({ color: 0x8c5cff, width: 46 * fade, alpha: .4 * fade });
  g.moveTo(fromX, fromY).lineTo(x, y).stroke({ color: 0xf4eaff, width: 14 * fade, alpha: fade });
  g.circle(x, y, radius).fill({ color: 0x4b1f8f, alpha: .32 * fade }).stroke({ color: 0xc9a3ff, width: 9, alpha: fade });
  for (let i = 0; i < 3; i++) {
    const ring = (age * 2 + i / 3) % 1;
    g.circle(x, y, radius * ring).stroke({ color: 0xe7d2ff, width: 7, alpha: fade * (1 - ring) });
  }
  layer.symbol(layer.art.items.geyserbeam, x, y, radius / 128 * (1 + .5 * age), .85 * fade, .06 * Math.sin(age * 40));
}

/** Team-wide and tower effects. Everything follows server deadlines, including for late spectators. */
export function itemEffects(layer: AreaView, g: Graphics, room: DefenseRoom, tick: number, time: number, label: Label) {
  const { width, height, cells } = room.rules, area = room.areas[layer.team];
  const { effects, items } = layer.art;
  const door = width / 2;
  const defenders = room.players.filter(p => p.team === layer.team);
  const equipped = (item: 'PLATING' | 'ROADMAP') =>
    defenders.some(p => p.inventory.slice(0, itemKeys.length).includes(item) && !p.locked?.includes(item));
  if (equipped('PLATING')) {
    const pulse = .5 + .5 * Math.sin(time * 2);
    for (const side of [-1, 1]) layer.symbol(effects.plating, door + side * 122, 118, .82, .9 + .1 * pulse, 0);
    g.roundRect(door - 170, 48, 340, 148, 18).stroke({ color: 0x6ff0e2, width: 5, alpha: .25 + .4 * pulse });
  }
  if (equipped('ROADMAP')) layer.symbol(items.roadmap, door + 142, 262 + 3 * Math.sin(time * 2), .85, 1, .08);
  if (area.lockUntil && area.lockUntil > tick) {
    const left = area.lockUntil - tick, alpha = Math.min(1, left / 20);
    g.roundRect(door - 185, 34, 370, 210, 24).fill({ color: 0x2aa6df, alpha: .24 * alpha })
      .stroke({ color: 0x9be5ff, width: 9, alpha: (.65 + .3 * Math.sin(time * 9)) * alpha });
    layer.symbol(effects.lock, door, 268, .85 + .03 * Math.sin(time * 9), alpha);
    label(Math.ceil(left / 60) + '', door, 345, 0x9be5ff);
  }
  if (area.smokeUntil && area.smokeUntil > tick) {
    const alpha = .5 * Math.min(1, (area.smokeUntil - tick) / 60);
    for (let i = 0; i < 16; i++) {
      const drift = (i / 16 + time * .018) % 1;
      const x = width * drift, y = height * ((i * .381) % 1) + 90 * Math.sin(time * .6 + i * 2);
      layer.symbol(effects.smoke, x, y, 3.3 + i % 3 * .7, alpha * Math.min(1, drift * 6, (1 - drift) * 6), time * .06 + i);
    }
  }
  for (const { x, y, hp, maxHp } of area.walls ?? []) {
    g.roundRect(x - 61, y + 52, 122, 18, 8).fill(ink);
    g.roundRect(x - 57, y + 56, 114 * hp / maxHp, 10, 5).fill(0xd8dccf);
    label(`${hp} / ${maxHp}`, x, y + 88);
  }
  const now = time * 1000;
  for (const { x, y, started } of layer.steles.rubble) {
    const age = Math.min(1, (now - started) / RUBBLE_MS);
    g.circle(x, y, 60 + 100 * age).fill({ color: 0xb8b9ae, alpha: .4 * (1 - age) });
    for (let i = 0; i < 11; i++) {
      const a = i * 2.4, r = (50 + i * 9) * age, size = 9 + i % 4 * 5;
      g.regularPoly(x + Math.cos(a) * r, y + Math.sin(a) * r * .6 - 90 * Math.sin(age * Math.PI) * (.4 + i % 3 * .3), size, 5, a + age * 5)
        .fill({ color: i % 2 ? 0x8d9188 : 0xc9cabd, alpha: 1 - age ** 3 }).stroke({ color: ink, width: 3, alpha: 1 - age });
    }
  }
  for (const { cell, logicUntil, movedAt } of area.towers) {
    const { x, y } = cells[cell];
    if (logicUntil && logicUntil > tick) layer.symbol(effects.bits, x, y, 1, Math.min(1, (logicUntil - tick) / 30), time * 1.7);
    if (movedAt !== undefined && tick - movedAt < 50) {
      const age = Math.max(0, (tick - movedAt) / 50);
      g.circle(x, y, 45 + 70 * age).stroke({ color: 0xffc65c, width: 8, alpha: 1 - age });
      layer.symbol(items.wrench, x + 46, y - 46, .72, Math.min(1, (1 - age) * 3), Math.sin(age * Math.PI * 5) * .7);
    }
  }
}
