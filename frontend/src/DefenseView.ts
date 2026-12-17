import { Container, Graphics, Text } from 'pixi.js';
import { defenseWorld, type DefenseRoom, type Point, type Tower } from './defense';
import { t } from './i18n.mjs';

const colors = [0xc6f481, 0x7adcf5, 0xffc478, 0xe6a8ff, 0x8ff2cb, 0xff9ca0];
const ink = 0x101d1c;
export const PAD = 92;

function pine(g: Graphics, x: number, y: number, size: number) {
  g.ellipse(x, y + size * .5, size * .75, size * .39).fill(0x102723);
  for (let i = 0; i < 3; i++) {
    const w = size * (.75 - i * .12), v = y + size * (.65 - i * .39);
    g.poly([x - w, v, x, v - w * 1.65, x + w, v, x, v + w * .18]).fill([0x20463a, 0x2a5945, 0x387054][i]);
    g.poly([x - w, v, x, v - w * 1.65, x, v + w * .18]).fill({ color: ink, alpha: .24 });
  }
}

function pad(g: Graphics, { x, y }: Point, accent?: number) {
  g.roundRect(x - PAD / 2, y - PAD / 2, PAD, PAD, 16)
    .fill(accent ? 0x43623e : 0x283f38).stroke({ color: accent ?? 0x587365, width: 3 });
  g.moveTo(x - 13, y).lineTo(x + 13, y).moveTo(x, y - 13).lineTo(x, y + 13)
    .stroke({ color: accent ?? 0x779383, width: 5, cap: 'round' });
}

// All six areas share the same immutable Pixi geometry.
function terrain({ width, height, tile, path, cells }: DefenseRoom['rules']) {
  const g = new Graphics();
  g.roundRect(6, 6, width - 12, height - 12, 38).fill(0x152e2a);
  g.roundRect(tile, tile, width - 2 * tile, height - 2 * tile, 32).fill(0x254338);
  const spawn = path[0], goal = path[path.length - 1];
  for (let y = tile / 2; y < height; y += tile) {
    for (let x = tile / 2; x < width; x += tile) {
      if (x > tile && x < width - tile && y > tile && y < height - tile) continue;
      if (y < tile && x >= spawn.x - tile && x <= goal.x + tile) continue;
      pine(g, x - 12, y - 28, 76);
      pine(g, x + 42, y + 31, 63);
      pine(g, x - 53, y + 55, 48);
    }
  }
  for (const [inset, color] of [[12, ink], [19, 0x8c987e], [24, 0x63735e], [34, 0x47594f]]) {
    g.moveTo(spawn.x, spawn.y);
    for (const p of path.slice(1)) g.lineTo(p.x, p.y);
    g.stroke({ width: tile - 2 * inset, color, join: 'round', cap: 'round' });
  }
  for (let i = 1; i < path.length; i++) {
    const from = path[i - 1], to = path[i];
    const x = (from.x + to.x) / 2, y = (from.y + to.y) / 2;
    const dx = (to.x - from.x) / tile, dy = (to.y - from.y) / tile;
    for (const d of [-60, 60]) {
      const px = x + d * dx, py = y + d * dy;
      g.moveTo(px - dy * 83, py + dx * 83).lineTo(px + dy * 83, py - dx * 83)
        .stroke({ color: 0x374940, width: 4 });
    }
    g.moveTo(x - dx * 8 - dy * 19, y - dy * 8 + dx * 19).lineTo(x + dx * 10, y + dy * 10)
      .lineTo(x - dx * 8 + dy * 19, y - dy * 8 - dx * 19)
      .stroke({ color: 0xb9c7a6, alpha: .66, width: 7, cap: 'round', join: 'round' });
  }
  for (const cell of cells) {
    g.roundRect(cell.x - PAD / 2, cell.y - PAD / 2 + 6, PAD, PAD, 16).fill(ink);
    pad(g, cell);
  }
  return g;
}

function markers({ width, height, path }: DefenseRoom['rules'], accent: number) {
  const g = new Graphics(), spawn = path[0], goal = path[path.length - 1];
  g.roundRect(6, 6, width - 12, height - 12, 38).stroke({ width: 4, color: accent, alpha: .45 });
  for (const p of [spawn, goal]) {
    const { x, y } = p, color = p === spawn ? 0xfa8177 : accent;
    g.circle(x, y + 7, 75).fill(ink);
    g.circle(x, y, 72).fill(0x21312b).stroke({ width: 5, color });
    g.circle(x, y, 57).fill({ color, alpha: .22 }).stroke({ width: 2, color });
  }
  for (let i = -1; i <= 1; i++) {
    const y = spawn.y + i * 19;
    g.moveTo(spawn.x - 24, y - 8).lineTo(spawn.x, y + 8).lineTo(spawn.x + 24, y - 8)
      .stroke({ width: 7, color: 0xff9285 });
  }
  const { x, y } = goal;
  g.poly([x, y - 42, x + 35, y - 26, x + 29, y + 17, x, y + 42, x - 29, y + 17, x - 35, y - 26]).fill(accent);
  g.rect(x - 6, y - 22, 12, 38).rect(x - 19, y - 9, 38, 12).fill(ink);
  return g;
}

function drawTower(g: Graphics, p: Point, color: number) {
  const { x, y } = p;
  g.circle(x, y + 6, 36).fill(ink);
  g.circle(x, y, 35).fill(0x344e48).stroke({ width: 4, color });
  g.poly([x, y - 32, x + 24, y, x, y + 29, x - 24, y]).fill(color);
  g.poly([x, y - 32, x, y + 29, x - 24, y]).fill({ color: 0xffffff, alpha: .44 });
  g.circle(x, y, 9).fill(ink);
}

function health(g: Graphics, x: number, y: number, fraction: number, color: number) {
  g.roundRect(x - 61, y, 122, 18, 8).fill(ink);
  if (fraction > 0) g.roundRect(x - 57, y + 4, 114 * fraction, 10, 5).fill(color);
}

/** Static floors and reusable labels live for one match. Only visible areas are redrawn. */
export class DefenseView {
  readonly root = new Container();
  private areas: { base: Container; structures: Graphics; built: number; highlighted: boolean }[];
  private dynamic = new Graphics();
  private labels: Text[] = [];
  private used = 0;

  constructor(room: DefenseRoom) {
    const ground = terrain(room.rules);
    this.areas = room.areas.map((_, team) => {
      const area = this.root.addChild(new Container());
      area.position.set(team % room.rules.columns * room.rules.width, Math.floor(team / room.rules.columns) * room.rules.height);
      area.addChild(team === 0 ? ground : ground.clone(), markers(room.rules, colors[team]));
      return { base: area, structures: area.addChild(new Graphics()), built: 0, highlighted: false };
    });
    this.root.addChild(this.dynamic);
  }

  private label(value: string, x: number, y: number, color = 0xffffff) {
    let text = this.labels[this.used++];
    if (!text) {
      text = new Text({ text: '', style: { fontFamily: 'Arial', fontSize: 24, fontWeight: 'bold',
        stroke: { color: ink, width: 6, join: 'round' } } });
      text.anchor.set(.5);
      this.labels.push(this.root.addChild(text));
    }
    text.visible = true; text.text = value; text.style.fill = color;
    text.scale.set(Math.max(1, Math.min(1.9, .52 / this.root.scale.x)));
    text.position.set(x, y);
  }

  draw(room: DefenseRoom, id: number, left: number, top: number, w: number, h: number, selected: Tower | null, hover: number) {
    const { current, previous, received, beams } = defenseWorld;
    if (!current) return;
    const g = this.dynamic.clear(), now = performance.now();
    const mix = Math.min(1, (now - received) / 50);
    const { cells, path, width, height, goalHp } = room.rules;
    const goal = path[path.length - 1];
    const mine = room.players.find(p => p.id === id)?.team;
    this.used = 0;
    this.areas.forEach((layer, team) => {
      const { base, structures } = layer;
      const { x: ox, y: oy } = base;
      base.visible = ox < left + w && ox + width > left && oy < top + h && oy + height > top;
      if (!base.visible) return;
      const area = room.areas[team], color = colors[team];
      const occupied = room.players.some(p => p.team === team);
      this.label(t`Team ${team + 1}`, ox + width / 2, oy + goal.y, color);
      const highlighted = !!selected && mine === team && area.hp > 0;
      // Buildings are append-only for the lifetime of this match.
      if (layer.built !== area.towers.length || layer.highlighted !== highlighted) {
        layer.built = area.towers.length;
        layer.highlighted = highlighted;
        structures.clear();
        const built = new Set(area.towers.map(t => t.cell));
        for (const [i, cell] of cells.entries()) {
          if (built.has(i)) drawTower(structures, cell, color);
          else if (highlighted) pad(structures, cell, color);
        }
      }
      if (mine === team && selected && hover >= 0) {
        const cell = cells[hover], x = ox + cell.x, cy = oy + cell.y;
        g.circle(x, cy, selected.range).fill({ color, alpha: .09 }).stroke({ color, alpha: .7, width: 3 });
        drawTower(g, { x, y: cy }, color);
      }
      if (area.hp > 0) {
        health(g, ox + goal.x + 190, oy + goal.y + 14, area.hp / goalHp, color);
        this.label(`${area.hp} / ${goalHp}`, ox + goal.x + 190, oy + goal.y - 20);
      }
      const enemy = current.enemies.find(e => e.team === team);
      if (enemy) {
        const prior = previous?.enemies.find(e => e.team === team);
        const x = ox + (prior ? prior.x + (enemy.x - prior.x) * mix : enemy.x);
        const y = oy + (prior ? prior.y + (enemy.y - prior.y) * mix : enemy.y);
        g.circle(x, y + 4, 33).fill(ink);
        g.circle(x, y, 30).fill(0xee6359).stroke({ color: 0xffb293, width: 4 });
        g.circle(x + 12, y - 6, 6).fill(ink);
        health(g, x, y + 50, enemy.hp / enemy.maxHp, 0xff8476);
        this.label(`${enemy.hp} / ${enemy.maxHp}`, x, y + 88);
      }
      for (const beam of beams) if (beam.team === team && beam.until > now) {
        const cell = cells[beam.cell];
        g.moveTo(ox + cell.x, oy + cell.y).lineTo(ox + beam.x, oy + beam.y)
          .stroke({ width: 7, color: 0xf6ffbb, alpha: (beam.until - now) / 190 });
      }
      if (!area.hp) {
        g.roundRect(ox + 8, oy + 8, width - 16, height - 16, 36).fill({ color: 0x081515, alpha: .73 });
        this.label(occupied ? t('Goal destroyed') : t('Empty area'), ox + width / 2, oy + height / 2);
      }
    });
    for (const actor of current.actors) {
      const player = room.players.find(p => p.id === actor.id);
      if (!player || !this.areas[player.team]?.base.visible) continue;
      const base = this.areas[player.team].base, prior = previous?.actors.find(a => a.id === actor.id);
      const x = base.x + (prior ? prior.x + (actor.x - prior.x) * mix : actor.x);
      const y = base.y + (prior ? prior.y + (actor.y - prior.y) * mix : actor.y);
      const color = colors[player.team];
      g.circle(x, y + 6, 26).fill(ink);
      g.circle(x, y, 23).fill(color).stroke({ width: 4, color: actor.id === id ? 0xffffff : ink });
      if (actor.id === id) g.poly([x - 10, y - 45, x + 10, y - 45, x, y - 32]).fill(0xffffff);
      this.label(player.name, x, y + 48, color);
    }
    for (let i = this.used; i < this.labels.length; i++) this.labels[i].visible = false;
  }
}
