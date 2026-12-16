import { Container, Graphics, Text } from 'pixi.js';
import { defenseWorld, type DefenseRoom, type Point, type Tower } from './defense';
import { t } from './i18n.mjs';

const colors = [0xc6f481, 0x7adcf5, 0xffc478, 0xe6a8ff, 0x8ff2cb, 0xff9ca0];
const ink = 0x101d1c;
export const PAD = 92;

function floor(room: DefenseRoom, team: number) {
  const { width, height, roadY: y, goalX, spawnX } = room.rules;
  const g = new Graphics(), accent = colors[team];
  g.roundRect(6, 6, width - 12, height - 12, 38).fill(0x1b332f).stroke({ width: 4, color: accent, alpha: .45 });
  for (let x = 80; x < width; x += 80) g.moveTo(x, 24).lineTo(x, height - 24);
  for (let row = 80; row < height; row += 80) g.moveTo(24, row).lineTo(width - 24, row);
  g.stroke({ width: 1.6, color: 0x345045, alpha: .48 });
  // Small grass tufts break up the grid without loading textures.
  for (let i = 0; i < 80; i++) {
    const x = 46 + i * 271 % (width - 100), v = 50 + i * 157 % (height - 100);
    g.moveTo(x - 7, v - 7).lineTo(x, v).lineTo(x + 4, v - 12);
  }
  g.stroke({ color: 0x507655, width: 3, alpha: .55 });
  g.roundRect(70, y - 78, width - 140, 166, 72).fill(ink);
  g.roundRect(70, y - 82, width - 140, 164, 72).fill(0x687863).stroke({ width: 4, color: 0x96a188 });
  for (let i = 0; i < 13; i++) {
    const x = spawnX + 100 * i;
    g.roundRect(x, y - 73, 96, 146, 12).fill(i % 2 ? 0x45544c : 0x49584e);
    g.moveTo(x + 39, y - 16).lineTo(x + 55, y).lineTo(x + 39, y + 16)
      .stroke({ color: 0xb9c7a6, alpha: .5, width: 6, cap: 'round' });
  }
  for (const [x, color] of [[spawnX, 0xfa8177], [goalX, accent]]) {
    g.circle(x, y + 7, 71).fill(ink);
    g.circle(x, y, 68).fill(0x21312b).stroke({ width: 5, color });
    g.circle(x, y, 54).fill({ color, alpha: .22 }).stroke({ width: 2, color });
  }
  for (let i = -1; i <= 1; i++) {
    const x = spawnX + i * 19;
    g.moveTo(x - 8, y - 24).lineTo(x + 8, y).lineTo(x - 8, y + 24).stroke({ width: 7, color: 0xff9285 });
  }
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
  private areas: Container[];
  private dynamic = new Graphics();
  private labels: Text[] = [];
  private used = 0;

  constructor(room: DefenseRoom) {
    this.areas = room.areas.map((_, team) => {
      const area = this.root.addChild(new Container());
      area.position.set(team % room.rules.columns * room.rules.width, Math.floor(team / room.rules.columns) * room.rules.height);
      area.addChild(floor(room, team));
      return area;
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
    text.position.set(x, y);
  }

  draw(room: DefenseRoom, id: number, left: number, top: number, w: number, h: number, selected: Tower | null, hover: number) {
    const { current, previous, received, beams } = defenseWorld;
    if (!current) return;
    const g = this.dynamic.clear(), now = performance.now();
    const mix = Math.min(1, (now - received) / 50);
    const { cells, roadY, goalX, width, height, goalHp } = room.rules;
    const mine = room.players.find(p => p.id === id)?.team;
    this.used = 0;
    this.areas.forEach((base, team) => {
      const { x: ox, y: oy } = base;
      base.visible = ox < left + w && ox + width > left && oy < top + h && oy + height > top;
      if (!base.visible) return;
      const area = room.areas[team], color = colors[team], y = oy + roadY, goal = ox + goalX;
      const occupied = room.players.some(p => p.team === team);
      this.label(t`Team ${team + 1}`, ox + width / 2, oy + 163, color);
      for (const [i, cell] of cells.entries()) {
        const x = ox + cell.x, cy = oy + cell.y;
        const built = area.towers.find(b => b.cell === i);
        const available = !built && selected && mine === team && area.hp > 0;
        g.roundRect(x - PAD / 2, cy - PAD / 2 + 6, PAD, PAD, 16).fill(ink);
        g.roundRect(x - PAD / 2, cy - PAD / 2, PAD, PAD, 16)
          .fill(available ? 0x43623e : 0x283f38).stroke({ color: available || built ? color : 0x587365, width: 3 });
        if (built) drawTower(g, { x, y: cy }, color);
        else {
          g.moveTo(x - 13, cy).lineTo(x + 13, cy).moveTo(x, cy - 13).lineTo(x, cy + 13)
            .stroke({ color: available ? color : 0x779383, width: 5, cap: 'round' });
        }
      }
      if (mine === team && selected && hover >= 0) {
        const cell = cells[hover], x = ox + cell.x, cy = oy + cell.y;
        g.circle(x, cy, selected.range).fill({ color, alpha: .09 }).stroke({ color, alpha: .7, width: 3 });
        drawTower(g, { x, y: cy }, color);
      }
      g.poly([goal, y - 42, goal + 35, y - 26, goal + 29, y + 17, goal, y + 42, goal - 29, y + 17, goal - 35, y - 26]).fill(color);
      g.rect(goal - 6, y - 22, 12, 38).rect(goal - 19, y - 9, 38, 12).fill(ink);
      if (area.hp > 0) {
        health(g, goal, y - 107, area.hp / goalHp, color);
        this.label(`${area.hp} / ${goalHp}`, goal, y - 130);
      }
      const enemy = current.enemies.find(e => e.team === team);
      if (enemy) {
        const prior = previous?.enemies.find(e => e.team === team);
        const x = ox + (prior ? prior.x + (enemy.x - prior.x) * mix : enemy.x);
        g.circle(x, y + 4, 33).fill(ink);
        g.circle(x, y, 30).fill(0xee6359).stroke({ color: 0xffb293, width: 4 });
        g.circle(x + 12, y - 6, 6).fill(ink);
        health(g, x, y + 50, enemy.hp / enemy.maxHp, 0xff8476);
        this.label(`${enemy.hp} / ${enemy.maxHp}`, x, y + 88);
      }
      for (const beam of beams) if (beam.team === team && beam.until > now) {
        const cell = cells[beam.cell];
        g.moveTo(ox + cell.x, oy + cell.y).lineTo(ox + beam.x, y)
          .stroke({ width: 7, color: 0xf6ffbb, alpha: (beam.until - now) / 190 });
      }
      if (!area.hp) {
        g.roundRect(ox + 8, oy + 8, width - 16, height - 16, 36).fill({ color: 0x081515, alpha: .73 });
        this.label(occupied ? t('Goal destroyed') : t('Empty area'), ox + width / 2, y);
      }
    });
    for (const actor of current.actors) {
      const player = room.players.find(p => p.id === actor.id);
      if (!player || !this.areas[player.team]?.visible) continue;
      const base = this.areas[player.team], prior = previous?.actors.find(a => a.id === actor.id);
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
