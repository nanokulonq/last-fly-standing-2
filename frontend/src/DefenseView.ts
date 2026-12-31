import { talentSpot, towerRange, needsChoice } from './defenseTalents';
import { Container, Graphics, Sprite, Text, type Texture } from 'pixi.js';
import { enemyKey, PROJECTILE_MS, BOUNTY_MS, FLOOD_MS, defenseWorld, fishingSpot, shopSpot, mercenaries, elementals, elementalOf, type EnemyArt, categories, elements, enemyElements, comboIds, comboId, levelsFor, overlapsThermal, type Combo, type Element, type FlyClass, type DefenseRoom, type Inspection, type Placement, type Point } from './defense';
import { colors, type DefenseArt, ink, pad, turn, pedestal, shopIcon, Ward } from './DefenseArt';
import { alchemyShot, alchemyStatus, ionArc, metalGauge } from './DefenseAlchemy';
import { engineerShot, drawJet, firingLane, frozenShell } from './DefenseEngineer';
import { beamPulse, itemEffects, Steles } from './DefenseItemEffects';
import { drawZone, comboShot, drawShards, obsidianShell, synthShot, phaseRing } from './DefenseEffects';
import { drawPortals, drawSurges, drawSwords } from './DefenseElementals';
import { DefenseEnemy } from './DefenseEnemies';
import { vadimEgg } from './DefenseVadim';
import { beerPuddle, scream } from './DefenseRita';
import { Knives } from './DefenseIlya';
import { Feast, saidSize } from './DefenseSaid';
import { flightTilt, goldenBeam } from './DefenseZhabych';
import { combineRotation, DefenseWalk } from './defenseWalk.mjs';
import { Fly } from './Fly';
import { t } from './i18n.mjs';

function health(g: Graphics, x: number, y: number, fraction: number, color: number) {
  g.roundRect(x - 61, y, 122, 18, 8).fill(ink);
  if (fraction > 0) g.roundRect(x - 57, y + 4, 114 * fraction, 10, 5).fill(color);
}

type Enemy = DefenseRoom['frame']['enemies'][number];
const BEAM_MS = 190;
const BOSS_SIZE = 2.25;

function cleanseEffects(g: Graphics, enemy: Enemy, x: number, y: number, size: number, time: number) {
  if (enemy.warded) {
    const r = 62 * size;
    g.circle(x, y, r).fill({ color: 0xd9fff1, alpha: .1 }).stroke({ color: 0xd9fff1, width: 5, alpha: .85 });
    for (let i = 0; i < 6; i++) {
      const a = time * 2 + i * Math.PI / 3;
      g.star(x + Math.cos(a) * r, y + Math.sin(a) * r, 4, 12, 4, a).fill(0xffffff);
    }
  }
  if (enemy.rushing) for (const side of [-1, 1]) for (let i = 0; i < 2; i++) {
    const cx = x + 47 * size * side, cy = y + 24 - 15 * i - 6 * (time * 3 % 1);
    g.moveTo(cx - 10, cy + 9).lineTo(cx, cy - 6).lineTo(cx + 10, cy + 9).stroke({ color: 0x7dffcf, width: 6 });
  }
}

function mercenaryEffects(g: Graphics, enemy: Enemy, walks: Map<number, DefenseWalk>, x: number, y: number,
                          size: number, tick: number) {
  const age = tick - (enemy.born ?? tick);
  if (enemy.protector != null) {
    const ally = walks.get(enemy.protector);
    if (ally) g.moveTo(x, y).lineTo(ally.x, ally.y).stroke({ color: 0xe9a1ff, width: 5, alpha: .8 });
    g.circle(x, y, 56 * size).stroke({ color: 0xe9a1ff, width: 4 });
  }
  if (enemy.infected) {
    for (let i = 0; i < 3; i++) g.circle(x - 16 + 14 * i, y - 58 + i % 2 * 8, 8)
      .fill(0xa6ec36).stroke({ width: 3, color: 0x445025 });
  }
  if (enemy.drumming) for (const side of [-1, 1]) {
    const cx = x + 47 * size * side;
    g.moveTo(cx - 10, y + 9).lineTo(cx, y - 8).lineTo(cx + 10, y + 9).stroke({ color: 0xffe676, width: 6 });
  }
  if (enemy.taunting) g.circle(x, y, 500).fill({ color: 0xff7cb6, alpha: .07 }).stroke({ color: 0xff85c9, width: 5 });
  if (enemy.merc === 'ZHUKOV') {
    g.poly([x - 37, y - 118, x - 16, y - 101, x, y - 128, x + 16, y - 101, x + 37, y - 118,
      x + 28, y - 83, x - 28, y - 83]).fill(0xffcb38).stroke({ width: 4, color: 0x6b391c });
  }
  if (enemy.merc !== 'DRUMMER') return;
  const beat = age % 300, playing = age >= 300 && beat < 40;
  const cy = y + 18 + Math.sin(age / 15) * 5;
  g.roundRect(x - 43, cy, 86, 47, 10).fill(0xb22a40).stroke({ width: 5, color: ink });
  for (let i = -36; i < 36; i += 24)
    g.moveTo(x + i, cy + 10).lineTo(x + i + 12, cy + 41).lineTo(x + i + 24, cy + 10).stroke({ color: 0xffcf53, width: 4 });
  g.ellipse(x, cy, 43, 13).fill(0xffe2b2).stroke({ width: 5, color: ink });
  for (const side of [-1, 1]) {
    const sx = x + 19 * side, sy = cy - 6 - (playing ? 21 * (1 + side * Math.cos(beat * .54)) : 18);
    g.moveTo(x + 54 * side, cy - 24).lineTo(sx, sy).stroke({ width: 7, color: 0xfbb36d });
    g.circle(sx, sy, 8).fill(0xffeaaf).stroke({ width: 2, color: ink });
  }
  if (playing) g.circle(x, y, 600 * beat / 40).stroke({ color: 0xffdc5a, width: 9, alpha: 1 - beat / 40 });
}
// Each group has its own artwork. A drone needs a separate rig from its parent.
const poolKey = (enemy: Enemy) => enemy.merc ?? (enemy.general ? 'general-' + enemy.wave : enemy.summon?.element ?? enemyKey(enemy.unit === 'DRONE' ? -enemy.wave : enemy.wave, enemy.group));

function nearestTarget(point: Point, enemies: Map<number, Enemy>, range: number) {
  let target: Enemy | undefined, nearest = Infinity;
  for (const enemy of enemies.values()) {
    if (enemy.hp <= 0 || enemy.phased || enemy.unit === 'EGG') continue;
    const distance = Math.hypot(enemy.x - point.x, enemy.y - point.y);
    if (enemy.taunting && distance <= 500) return enemy;
    if (target?.ghostUntil && !enemy.ghostUntil) continue;
    const priority = enemy.ghostUntil && !target?.ghostUntil;
    if (distance > range || (!priority && distance >= nearest)) continue;
    target = enemy;
    nearest = distance;
  }
  return target;
}

// Earlier projectiles land where the rewind began instead of crossing the map.
function impact(layer: AreaView, shot: Point & { target: number }, tick: number) {
  const enemy = layer.enemies.get(shot.target);
  return enemy && (!enemy.rewind || enemy.rewind.tick < tick) ? layer.walks.get(shot.target)! : shot;
}

// Idle barrels face the closest point on either corridor, even along long straights.
function idleAim(p: Point, paths: Point[][]) {
  let angle = 0, nearest = Infinity;
  for (const path of paths) for (let i = 1; i < path.length; i++) {
    const a = path[i - 1], b = path[i];
    const x = Math.max(Math.min(a.x, b.x), Math.min(p.x, Math.max(a.x, b.x)));
    const y = Math.max(Math.min(a.y, b.y), Math.min(p.y, Math.max(a.y, b.y)));
    const distance = Math.hypot(x - p.x, y - p.y);
    if (distance < nearest) {
      nearest = distance;
      angle = Math.atan2(y - p.y, x - p.x);
    }
  }
  return angle;
}

type Mount = { base: Graphics; head: Container; range: number; color: number; born: number; fired: number;
  type: string; combo?: Combo; level: number; element: Element; direction?: number };

function flyHead(texture: Texture) {
  const head = new Container();
  const fly = head.addChild(new Sprite(texture));
  fly.anchor.set(.5);
  fly.rotation = Math.PI / 2;
  fly.width = fly.height = 111;
  return head;
}

function projectile(sprite: Sprite, g: Graphics, from: Point, to: Point, age: number, color: number, scale: number) {
  const dx = to.x - from.x, dy = to.y - from.y;
  const start = Math.min(.5, 32 / Math.max(1, Math.hypot(dx, dy)));
  const t = start + (1 - start) * Math.min(1, age / .75);
  sprite.anchor.set(.72, .5);
  sprite.scale.set(scale);
  sprite.rotation = Math.atan2(dy, dx);
  sprite.position.set(from.x + dx * t, from.y + dy * t);
  sprite.alpha = Math.min(1, (1 - age) * 4);
  if (age >= .75) g.circle(to.x, to.y, 26 + 100 * (age - .75))
    .fill({ color, alpha: .5 * sprite.alpha }).stroke({ width: 5, color: 0xffffff, alpha: sprite.alpha });
}

function lightning(sprite: Sprite, from: Point, to: Point, fade: number, scale: number) {
  const dx = to.x - from.x, dy = to.y - from.y;
  sprite.anchor.set(0, .5);
  sprite.position.copyFrom(from);
  sprite.rotation = Math.atan2(dy, dx);
  const pulse = Math.floor(fade * 6) % 2;
  sprite.scale.set(Math.hypot(dx, dy) / sprite.texture.width, scale * (pulse ? 1 : -.72));
  sprite.alpha = Math.min(1, fade * 3) * (pulse ? 1 : .78);
}

export class AreaView extends Container {
  readonly ward: Ward;
  readonly pads = new Graphics();
  readonly fields = new Graphics();
  readonly mounts = new Map<number, Mount>();
  readonly crowd = new Container();
  readonly healthBars = new Graphics();
  readonly bosses = new Container();
  readonly hits = new Set<number>();
  readonly beerCells = new Set<number>();
  readonly prior = new Map<number, Enemy>();
  readonly walks = new Map<number, DefenseWalk>();
  readonly formations = new Map<number, { index: number; members: Enemy[] }>();

  private groupedTick = -1;
  readonly enemies = new Map<number, Enemy>();
  readonly knives = new Map<number, Knives>();
  readonly feasts = new Map<number, Feast>();
  private readonly pools = new Map<number | string, { wave: number; rigs: DefenseEnemy[]; used: number; live: number }>();
  readonly overlay = new Graphics();
  readonly previews = new Map<Element | Combo, { root: Container; base: Graphics }>();
  readonly structures = new Container();
  readonly steles: Steles;
  readonly shots = new Container();
  readonly fishing: Sprite;
  readonly shop: Graphics;
  private usedShots = 0;
  private buildings?: DefenseRoom['areas'][number]['towers'];
  highlighted: Placement | null = null;

  constructor(readonly art: DefenseArt, room: DefenseRoom, readonly team: number) {
    super();
    const { columns, width, height } = room.rules;
    this.position.set(team % columns * width, Math.floor(team / columns) * height);
    this.ward = this.addChild(new Ward(art, room.rules, room.areas[team].hp));
    this.shop = this.addChild(shopIcon());
    this.shop.visible = false;
    this.fishing = this.addChild(new Sprite(art.fishing));
    this.fishing.anchor.set(.5);
    this.fishing.visible = false;
    this.addChild(this.fields, this.pads, this.structures);
    for (const element of [...categories, ...comboIds]) {
      const base = pedestal();
      const root = this.addChild(new Container());
      root.addChild(base, flyHead(art.towers[element][0]));
      root.alpha = .75;
      root.visible = false;
      this.previews.set(element, { root, base });
    }
    this.steles = new Steles(art);
    this.addChild(this.steles, this.crowd, this.healthBars, this.bosses, this.shots, this.overlay);
    this.refresh(room, null, 0);
  }

  // Only separate overlapping portraits. Keep server positions for every gameplay decision.
  groupMercenaries(tick: number) {
    if (tick === this.groupedTick) return;
    this.groupedTick = tick;
    this.formations.clear();
    const groups: Enemy[][] = [];
    for (const enemy of this.enemies.values()) {
      if (!enemy.merc || enemy.merc === 'MINI_RITA' || enemy.merc === 'PARASITE') continue;
      let group = groups.find(([first]) => Math.hypot(first.x - enemy.x, first.y - enemy.y) < 140);
      if (!group) groups.push(group = []);
      this.formations.set(enemy.id, { index: group.length, members: group });
      group.push(enemy);
    }
  }

  resetCrowd(activeWave: number) {
    for (const id of this.walks.keys()) if (!this.enemies.has(id)) this.walks.delete(id);
    for (const id of this.knives.keys()) if (!this.enemies.has(id)) this.knives.delete(id);
    for (const id of this.feasts.keys()) if (!this.enemies.has(id)) this.feasts.delete(id);
    for (const pool of this.pools.values()) {
      for (let i = 0; i < pool.used; i++) pool.rigs[i].visible = false;
      pool.used = pool.live = 0;
    }
    for (const enemy of this.enemies.values()) {
      const wave = poolKey(enemy);
      const pool = this.pools.get(wave);
      if (pool) pool.live++;
      else this.pools.set(wave, { wave: enemy.wave, rigs: [], used: 0, live: 1 });
    }
    // Retain at most one rig per survivor. A later split can grow the pool again.
    for (const [wave, pool] of this.pools) if (!activeWave || pool.wave !== activeWave) {
      while (pool.rigs.length > pool.live) pool.rigs.pop()!.destroy({ children: true });
      if (!pool.live) this.pools.delete(wave);
    }
    this.hits.clear();
  }

  enemyRig(enemy: Enemy, type: EnemyArt) {
    const wave = poolKey(enemy);
    const pool = this.pools.get(wave)!;
    const parent = enemy.summon || enemy.general || enemy.merc ? this.bosses : this.crowd;
    return pool.rigs[pool.used++] ??= parent.addChild(new DefenseEnemy(this.art, type, enemy.unit === 'DRONE'));
  }

  refresh(room: DefenseRoom, highlighted: Placement | null, now: number) {
    const { cells, towers, paths } = room.rules;
    const buildings = room.areas[this.team].towers;
    if (this.buildings === buildings && highlighted === this.highlighted) return;
    this.buildings = buildings;
    this.highlighted = highlighted;
    this.pads.clear();
    const remaining = new Set(this.mounts.keys());
    for (const { cell, type, level, direction, owner } of buildings) {
      const current = this.mounts.get(cell);
      if (current?.type === type && current.level === level) {
        current.direction = direction;
        const tier = levelsFor(room.rules.balance, towers.find(t => t.id === type)!)[level - 1];
        current.range = towerRange(room, owner, tier.range);
        remaining.delete(cell);
        continue;
      }
      const p = cells[cell], tower = towers.find(t => t.id === type)!;
      const { element } = tower;
      const tier = levelsFor(room.rules.balance, tower)[level - 1];
      const parts = this.previews.get(element)!;
      const base = this.structures.addChild(parts.base.clone());
      const head = this.structures.addChild(flyHead(this.art.towers[comboId(tower) ?? element][level - 1]));
      base.position.copyFrom(p);
      head.position.copyFrom(p);
      head.rotation = direction ?? current?.head.rotation ?? idleAim(p, paths);
      this.mounts.set(cell, { type, combo: comboId(tower), level, base, head, element, direction, range: towerRange(room, owner, tier.range),
        color: elements[element].color, born: now, fired: -Infinity });
      if (current) this.removeMount(current);
      remaining.delete(cell);
    }
    for (const cell of remaining) {
      this.removeMount(this.mounts.get(cell)!);
      this.mounts.delete(cell);
    }
    if (highlighted) cells.forEach((cell, i) => {
      if (highlighted.dual === 'THERMAL' && overlapsThermal(room, this.team, i, highlighted.range, highlighted.from)) return;
      if (!this.mounts.has(i)) pad(this.pads, cell, colors[this.team]);
    });
  }

  private removeMount(mount: Mount) {
    mount.base.destroy();
    mount.head.destroy({ children: true });
  }

  resetShots() {
    for (let i = 0; i < this.usedShots; i++) this.shots.children[i].visible = false;
    this.usedShots = 0;
  }

  effect(texture: Texture) {
    const sprite = this.shots.children[this.usedShots++] as Sprite ?? this.shots.addChild(new Sprite(texture));
    sprite.texture = texture;
    sprite.visible = true;
    return sprite;
  }

  symbol(texture: Texture, x: number, y: number, scale: number, alpha = 1, rotation = 0) {
    const sprite = this.effect(texture);
    sprite.anchor.set(.5);
    sprite.position.set(x, y);
    sprite.scale.set(scale);
    sprite.alpha = alpha;
    sprite.rotation = rotation;
  }

  bossAbility(enemy: Enemy, element: Element, x: number, y: number, time: number, cells: Point[], tick: number) {
    const g = this.overlay;
    if (enemy.rewind) {
      const age = Math.min(1, (tick - enemy.rewind.tick) / 60);
      const color = elements.NEUTRAL.color;
      g.circle(enemy.rewind.x, enemy.rewind.y, 110 * (1 - age)).stroke({ color, width: 9, alpha: 1 - age });
      g.circle(x, y, 65 + 100 * age).stroke({ color, width: 9, alpha: 1 - age });
    }
    if (enemy.invulnerable) this.symbol(this.art.abilities.guard, x, y, BOSS_SIZE * .87, .94);
    if (element === 'FROST') {
      g.circle(x, y, 480).fill({ color: 0x76daff, alpha: .09 })
        .stroke({ color: 0x9feaff, width: 5, alpha: .58 + Math.sin(time * 4) * .17 });
    }
    if (enemy.driving) {
      for (let i = 0; i < 2; i++) {
        const age = (time * 1.6 + i * .5) % 1;
        this.symbol(this.art.flood, x, y + 100, .45 + age, 1 - age, age);
      }
    }
    if (enemy.laserCell !== undefined) {
      const target = cells[enemy.laserCell];
      const size = 140 * BOSS_SIZE;
      const eyeY = y + BOSS_SIZE * 4 * Math.sin(time * 4) - size * 43 / 512;
      for (const side of [-1, 1]) {
        const eyeX = x + side * size * 68 / 512;
        g.moveTo(eyeX, eyeY).lineTo(target.x, target.y).stroke({ width: 25, color: 0xff2430, alpha: .35 });
        g.moveTo(eyeX, eyeY).lineTo(target.x, target.y).stroke({ width: 11, color: 0xff2430 });
        g.moveTo(eyeX, eyeY).lineTo(target.x, target.y).stroke({ width: 4, color: 0xffede3 });
      }
    }
  }

  ability(enemy: Enemy, type: NonNullable<DefenseRoom['enemy']>, x: number, y: number, tick: number, time: number) {
    const art = this.art.abilities;
    if (enemy.invulnerable && !enemy.phased) this.symbol(art.guard, x, y - 5, .82 + .035 * Math.sin(time * 9), .94);
    if (enemy.screamUntil && enemy.screamUntil > tick) scream(this.overlay, x, y, enemy.screamUntil - tick);
    if (!enemy.small && type.model === 'TIMUR') {
      const beat = Math.max(0, Math.sin(time * 5)) ** 6;
      this.symbol(art.vitality, x + 36, y + 32, .43 + .09 * beat, 1, -.14);
    }
    if (!enemy.small && type.model === 'GOTH' && enemy.hp < (enemy.maxHp ?? type.hp)) {
      for (let i = 0; i < 2; i++) {
        const phase = (time * .94 + i * .5) % 1;
        this.symbol(art.regen, x + (i ? -35 : 35), y + 41 - 98 * phase, .4 + .18 * phase,
          Math.min(1, phase * 6, (1 - phase) * 4));
      }
    }
    if (enemy.reviveAt) {
      const age = (tick - enemy.reviveAt) / 60;
      if (age < 0) {
        this.symbol(art.grave, x, y, .9, 1, .035 * Math.sin(time * 19) * (1 + age / 3));
        this.symbol(art.revive, x, y - 4, .82, (.36 + .2 * Math.sin(time * 8)) * (1 + age / 3));
      } else if (age < .8) this.symbol(art.revive, x, y - 10 - age * 45, .9 + age * .55, 1 - age / .8);
    }
    if (enemy.rewind) {
      const age = Math.min(1, (tick - enemy.rewind.tick) / 60);
      this.symbol(art.rewind, enemy.rewind.x, enemy.rewind.y, 1.1 - age, 1 - age, -age * 9);
      this.symbol(art.rewind, x, y, .65 + .55 * age, 1 - age, -age * 6);
    }
  }

  animateTowers(now: number, dt: number, hasGhost: boolean) {
    for (const mount of this.mounts.values()) {
      const { base, head, range, born, fired } = mount;
      const age = born === 0 ? 1 : Math.min(1, (now - born) / 320);
      const rise = 1 - (1 - age) ** 3 + .11 * Math.sin(age * Math.PI);
      if (age < 1) this.overlay.circle(base.x, base.y, 30 + 40 * age)
        .stroke({ width: 4, color: colors[this.team], alpha: 1 - age });
      if (mount.direction !== undefined && !hasGhost) head.rotation = mount.direction;
      else if (now - fired >= BEAM_MS) {
        const enemy = nearestTarget(base, this.enemies, range);
        if (mount.direction !== undefined && !enemy?.ghostUntil && !enemy?.taunting) head.rotation = mount.direction;
        else if (enemy) head.rotation = turn(head.rotation, Math.atan2(enemy.y - base.y, enemy.x - base.x), dt);
      }
      base.scale.set(rise);
      head.scale.set(rise * (1 - .2 * Math.max(0, 1 - (now - fired) / BEAM_MS)), rise);
    }
  }
}

class Pilot extends Container {
  private fly: Fly;
  private heading = -Math.PI / 2;

  constructor(art: DefenseArt, flyClass: FlyClass) {
    super();
    this.fly = this.addChild(new Fly(art.flies[flyClass]));
    this.fly.scale.set(1.18);
  }

  update(x: number, y: number, direction: number | null, dt: number) {
    this.position.set(x, y);
    if (direction !== null) this.heading = turn(this.heading, direction, dt);
    this.fly.update(dt, this.heading, true);
    this.visible = true;
  }
}

/** World transforms stay on the root. All art and animation use team-local coordinates. */
export class DefenseView {
  readonly root = new Container();
  private areas: AreaView[];
  private pilots = new Map<number, Pilot>();
  private labels: Text[] = [];
  private used = 0;

  constructor(room: DefenseRoom, art: DefenseArt) {
    this.areas = room.areas.map((_, team) => this.root.addChild(new AreaView(art, room, team)));
    for (const p of room.players) if (p.team >= 0)
      this.pilots.set(p.id, this.areas[p.team].addChild(new Pilot(art, p.flyClass)));
  }

  private label(value: string, x: number, y: number, color = 0xffffff) {
    let text = this.labels[this.used++];
    if (!text) {
      text = new Text({ text: '', style: { fontFamily: 'Arial', fontSize: 24, fontWeight: 'bold',
        stroke: { color: ink, width: 6, join: 'round' } } });
      text.anchor.set(.5);
      this.labels.push(this.root.addChild(text));
    }
    text.visible = true; text.alpha = 1; text.text = value; text.style.fill = color;
    text.scale.set(Math.max(1, Math.min(2, .52 / this.root.scale.x)));
    text.position.set(x, y);
    return text;
  }

  draw(room: DefenseRoom, id: number, left: number, top: number, w: number, h: number,
       selected: Placement | null, hover: number, dt: number, inspected: Inspection | null,
       target?: { point: Point; center: Point; valid: boolean; radius: number } | null, seen = false) {
    const { current, previous, received, beams, pulses, bounties } = defenseWorld;
    if (!current) return;
    const now = performance.now(), time = now / 1000;
    const mix = Math.min(1, (now - received) / 50);
    const { cells, paths, width, height, goalHp } = room.rules;
    const mine = room.players.find(p => p.id === id)?.team;
    this.used = 0;
    for (const pilot of this.pilots.values()) pilot.visible = false;
    for (const layer of this.areas) {
      const { team, x: ox, y: oy, enemies, hits } = layer;
      layer.visible = ox < left + w && ox + width > left && oy < top + h && oy + height > top;
      if (!layer.visible) continue;
      const area = room.areas[team], color = colors[team], g = layer.overlay.clear();
      layer.healthBars.clear();
      enemies.clear();
      layer.prior.clear();
      if (previous) for (const e of previous.enemies) if (e.team === team) layer.prior.set(e.id, e);
      let spawning = room.spawnAt > 0;
      let hasGhost = false;
      for (const enemy of current.enemies) if (enemy.team === team) enemies.set(enemy.id, enemy);
      layer.groupMercenaries(current.tick);
      for (const enemy of enemies.values()) {
        if (enemy.ghostUntil) hasGhost = true;
        const path = paths[enemy.route], door = path[0];
        if (enemy.x === door.x && enemy.y < door.y + 120) spawning = true;
        // Shots and rigs share the same interpolated position between server samples.
        const sample = layer.prior.get(enemy.id);
        const prior = enemy.rewind && sample?.rewind?.tick !== enemy.rewind.tick ? undefined : sample;
        let walk = layer.walks.get(enemy.id);
        if (!walk) {
          walk = new DefenseWalk(prior?.x ?? enemy.x, prior?.y ?? enemy.y, Math.sign(path[2].x - door.x) || 1);
          layer.walks.set(enemy.id, walk);
        }
        const group = layer.formations.get(enemy.id);
        const offset = group ? (group.index - (group.members.length - 1) / 2) * 150 : 0;
        walk.move((prior ? prior.x + (enemy.x - prior.x) * mix : enemy.x) + Math.max(-180, Math.min(180, offset)),
          prior ? prior.y + (enemy.y - prior.y) * mix : enemy.y);
        const type = room.enemyTypes[enemyKey(enemy.wave, enemy.group)];
        if (elementalOf(room, enemy) === 'PHYSICAL') walk.rotation = combineRotation(path, walk.x, walk.y);
        if (!enemy.merc && type?.model === 'NSVI_ZHABYCH' && prior) {
          const dx = enemy.x - prior.x, dy = enemy.y - prior.y;
          const lean = dx / (Math.hypot(dx, dy) || 1) * flightTilt;
          walk.rotation += (lean - walk.rotation) * (1 - Math.exp(-5 * dt));
        }
      }
      layer.resetCrowd(room.spawnAt ? 0 : room.wave);
      const flash = layer.ward.update(time, area.hp, spawning);
      layer.refresh(room, mine === team && area.hp > 0 ? selected : null, now);
      layer.fields.clear();
      layer.steles.update(area.walls, now);
      if (area.hp) for (const zone of defenseWorld.zones.values()) {
        if (zone.team === team) drawZone(layer.fields, zone, current.tick + mix * 3, mix, room.rules.balance.mintPool);
      }
      for (const { root } of layer.previews.values()) root.visible = false;
      this.label(t`Team ${team + 1}`, ox + width / 2, oy + 101, color);
      layer.shop.visible = layer.fishing.visible = false;
      const focus = inspected?.team === team ? layer.mounts.get(inspected.cell) : null;
      if (focus) {
        const { x, y } = focus.base;
        g.circle(x, y, focus.range).fill({ color: focus.color, alpha: .09 }).stroke({ color: focus.color, width: 4 });
        if (focus.direction !== undefined && (focus.combo === 'RAILGUN' || focus.combo === 'HYDROCANNON')) {
          const tier = room.rules.balance.dual[focus.combo][focus.level - 1];
          firingLane(g, focus.base, focus.direction, focus.range, tier.effectRadius, focus.color);
        }
        if (focus.combo === 'SYNTHESIZER') g.circle(x, y, room.rules.balance.synthesizer[focus.level - 1].auraRadius)
          .stroke({ color: 0xd6acff, width: 5 });
        g.circle(x, y, 56).stroke({ color: 0xffffff, width: 4 });
      }
      if (!area.hp) {
        g.rect(0, 0, width, height).fill({ color: 0x050b0a, alpha: .73 });
        const occupied = room.players.some(p => p.team === team);
        this.label(occupied ? t('Goal destroyed') : t('Empty area'), ox + width / 2, oy + height / 2);
        continue;
      }
      health(g, width / 2, 186, area.hp / (area.maxHp ?? goalHp), color);
      this.label(`${area.hp} / ${area.maxHp ?? goalHp}`, ox + width / 2, oy + 151);
      const charges = mine === team && room.state === 'PLAYING' ? room.players.find(p => p.id === id)!.charges : -1;
      if (charges >= 0) {
        layer.shop.visible = layer.fishing.visible = true;
        const me = room.players.find(p => p.id === id)!;
        const tree = talentSpot(room.rules), tx = tree.x, ty = tree.y;
        const glow = needsChoice(room, me) || me.talents?.ultimate && !seen;
        const gold = glow ? 0xffe997 : 0xe9bf67;
        if (glow) for (let i = 1; i <= 4; i++)
          g.circle(tx, ty, 85 + i * (8 + 4 * Math.sin(time * 5))).fill({ color: gold, alpha: .14 });
        g.circle(tx, ty, 81).fill(0x10201e).stroke({ color: ink, width: 12 })
          .circle(tx, ty, 78).stroke({ color: gold, width: 7 });
        for (const dx of [-41, 0, 41]) {
          const y = ty - (dx ? 14 : 43);
          g.moveTo(tx, ty + 18).lineTo(tx + dx, y).stroke({ color: gold, width: 7 });
          g.circle(tx + dx, y, 13).fill(dx ? 0xb8e6a2 : gold);
        }
        g.circle(tx, ty + 15, 11).fill(gold);
        this.label('TAB', ox + tx, oy + ty + 47, gold);
        const shop = shopSpot(room.rules);
        layer.shop.position.set(shop.x, shop.y + 4 * Math.sin(time * 2.5));
        layer.shop.scale.set(1 + .04 * Math.sin(time * 4));
        const spot = fishingSpot(room.rules), ready = charges > 0;
        const size = 2 * spot.radius * (ready ? 1 + .05 * Math.sin(time * 4) : 1);
        layer.fishing.position.set(spot.x, spot.y + (ready ? 4 * Math.sin(time * 2.5) : 0));
        layer.fishing.width = layer.fishing.height = size;
        layer.fishing.alpha = ready ? 1 : .55;
        if (ready) g.circle(spot.x, spot.y, spot.radius + 6 + 6 * Math.sin(time * 4))
          .stroke({ color: 0x9fe8f2, width: 4, alpha: .35 + .25 * Math.sin(time * 4) });
        g.circle(spot.x + spot.radius * .72, spot.y + spot.radius * .72, 27)
          .fill(ready ? 0xffd266 : 0x46534c).stroke({ color: ink, width: 5 });
        this.label(`${charges}`, ox + spot.x + spot.radius * .72, oy + spot.y + spot.radius * .72);
      }

      if (layer.highlighted && selected && hover >= 0) {
        const { x, y } = cells[hover];
        const blocked = selected.dual === 'THERMAL' && overlapsThermal(room, team, hover, selected.range, selected.from);
        const color = blocked ? 0xff4343 : elements[selected.element].color;
        const preview = layer.previews.get(comboId(selected) ?? selected.element)!.root;
        g.circle(x, y, selected.range).fill({ color, alpha: .09 }).stroke({ color, alpha: .7, width: 3 });
        if (selected.id === 'SYNTHESIZER') g.circle(x, y, room.rules.balance.synthesizer[0].auraRadius)
          .stroke({ color: 0xd6acff, width: 5 });
        preview.position.set(x, y);
        preview.visible = true;
        if (selected.dual === 'RAILGUN' || selected.dual === 'HYDROCANNON') {
          preview.rotation = -Math.PI / 2;
          firingLane(g, cells[hover], preview.rotation, selected.range, room.rules.balance.dual[selected.dual][0].effectRadius, color);
        } else {
          const enemy = nearestTarget(cells[hover], enemies, selected.range);
          preview.rotation = enemy ? Math.atan2(enemy.y - y, enemy.x - x) : idleAim(cells[hover], paths);
        }
      }

      layer.resetShots();
      const visualTick = current.tick + mix * 3;
      for (const bait of area.baits ?? []) {
        if (visualTick >= bait.until) continue;
        g.circle(bait.x, bait.y, room.rules.balance.talents.baitRadius).fill({ color: 0xffbf55, alpha: .07 })
          .stroke({ color: 0xffbf55, width: 3, alpha: .7 });
        g.circle(bait.x, bait.y, 47).fill(0x123830).stroke({ color: 0xffbf55, width: 5 });
        this.label('⚓ ' + bait.hp, ox + bait.x, oy + bait.y, 0xffdd85);
        this.label(Math.ceil((bait.until - visualTick) / 60).toString(), ox + bait.x, oy + bait.y - 65);
      }
      const hunt = room.players.find(p => p.team === team && (p.talents?.huntUntil ?? 0) > visualTick)?.talents;
      drawPortals(layer.fields, area.portals ?? [], visualTick);
      drawSurges(layer.fields, team, current, previous, mix);
      drawSwords(layer, g, area.swords ?? [], cells, visualTick);
      layer.beerCells.clear();
      for (let i = (area.beer?.length ?? 0) - 1; i >= 0; i--) {
        const b = area.beer![i];
        if (visualTick >= b.until) continue;
        const to = cells[b.cell];
        if (visualTick < b.impact) {
          const f = Math.max(0, (visualTick - b.start) / (b.impact - b.start));
          layer.symbol(layer.art.bottle, b.fromX + (to.x - b.fromX) * f,
            b.fromY + (to.y - b.fromY) * f - 240 * Math.sin(Math.PI * f), .55, 1, f * Math.PI * 3);
        } else if (!layer.beerCells.has(b.cell)) {
          // Several flights may land on the same plot between room snapshots.
          layer.beerCells.add(b.cell);
          beerPuddle(layer.fields, to, b.radius, visualTick - b.impact, b.until - visualTick);
        }
      }
      for (const cast of area.casts ?? []) {
        if (visualTick >= cast.until) continue;
        const { x, y, radius, impact, start, fromX, fromY } = cast;
        if (cast.item === 'GEYSERBEAM') {
          beamPulse(layer, g, cast, visualTick);
          continue;
        }
        const honey = cast.item === 'HONEY';
        if (visualTick < impact) {
          const f = Math.max(0, (visualTick - start) / (impact - start));
          const px = fromX + (x - fromX) * f;
          const py = fromY + (y - fromY) * f - (honey ? 220 * Math.sin(Math.PI * f) : 0);
          const angle = Math.atan2(y - fromY, x - fromX);
          if (!honey) g.moveTo(px, py).lineTo(px - Math.cos(angle) * 112, py - Math.sin(angle) * 112)
            .stroke({ color: 0xffae56, width: 18, alpha: .75 });
          layer.symbol(honey ? layer.art.items.honey : layer.art.items.torpedo, px, py, .88, 1,
            honey ? f * Math.PI * 2 : angle + Math.PI / 4);
        } else if (honey) {
          const alpha = Math.min(1, (cast.until - visualTick) / 30);
          layer.fields.circle(x, y, radius).fill({ color: 0xe58912, alpha: .5 * alpha })
            .stroke({ color: 0xffdc57, width: 8, alpha });
          for (let i = 0; i < 10; i++) {
            const a = i * 2.4, r = radius * Math.sqrt(i / 12);
            layer.fields.circle(x + Math.cos(a) * r, y + Math.sin(a) * r, (2 + Math.sin(time * 4 + a)) * radius * .024)
              .stroke({ color: 0xffeda0, width: 4, alpha: .65 * alpha });
          }
        } else {
          const f = (visualTick - impact) / (cast.until - impact);
          g.circle(x, y, radius * Math.sqrt(f)).fill({ color: 0xff794a, alpha: .6 * (1 - f) })
            .stroke({ color: 0xffeb9f, width: 22, alpha: 1 - f });
        }
      }
      itemEffects(layer, g, room, visualTick, time,
        (value, x, y, color) => this.label(value, ox + x, oy + y, color));
      if (mine === team && target) {
        const { center, point, radius, valid } = target;
        const color = valid ? 0xbfff77 : 0xff6565;
        g.circle(center.x, center.y, radius).fill({ color, alpha: .17 }).stroke({ color, width: 6 });
        g.circle(point.x, point.y, 22).stroke({ color, width: 5 });
        if (point !== center) g.moveTo(point.x, point.y).lineTo(center.x, center.y).stroke({ color, width: 3, alpha: .65 });
      }
      for (const wave of pulses) if (wave.team === team && wave.until > now) {
        const fade = (wave.until - now) / FLOOD_MS;
        const radius = wave.radius * (1 - .85 * fade ** 3);
        if (wave.kind === 'explosion') {
          g.circle(wave.x, wave.y, radius).fill({ color: 0xff6a26, alpha: .55 * fade })
            .stroke({ color: 0xffcb54, width: 10, alpha: fade });
          g.star(wave.x, wave.y, 9, radius * 1.3, radius * .48).fill({ color: 0xfff0a3, alpha: fade });
        } else if (wave.kind === 'disable') {
          g.circle(wave.x, wave.y, radius).fill({ color: elements.NEUTRAL.color, alpha: .22 * fade })
            .stroke({ color: elements.NEUTRAL.color, width: 12, alpha: fade });
          g.circle(wave.x, wave.y, radius * .85).stroke({ color: 0xf6ffdd, width: 4, alpha: fade });
        } else layer.symbol(wave.kind === 'heal' ? layer.art.abilities.heal : layer.art.flood, wave.x, wave.y,
          radius / 168, Math.min(1, fade * 2), wave.kind === 'heal' ? 0 : (1 - fade) * .8);
      }
      for (const beam of beams) if (beam.team === team) {
        if (beam.cell < 0) {
          if (beam.shardRadius !== undefined) {
            drawShards(g, beam, beam.shardRadius, (now - beam.started) / PROJECTILE_MS, beam.phase === 'FROST');
            continue;
          }
          const fade = 1 - (now - beam.started) / BEAM_MS;
          if (fade <= 0) continue;
          let from: Point = beam;
          for (const link of beam.links ?? []) {
            const to = impact(layer, link, beam.tick);
            hits.add(link.target);
            lightning(layer.effect(layer.art.shots.ELECTRIC), from, to, fade, .8);
            from = to;
          }
          continue;
        }
        const cell = cells[beam.cell], mount = layer.mounts.get(beam.cell);
        if (!mount) continue;
        const duration = !mount.combo && mount.element === 'ELECTRIC' ? BEAM_MS : PROJECTILE_MS;
        const elapsed = now - beam.started;
        if (elapsed >= duration) continue;
        if (mount.fired < beam.started) {
          mount.fired = beam.started;
          mount.head.rotation = Math.atan2(beam.y - cell.y, beam.x - cell.x);
        }
        const fade = 1 - elapsed / duration;
        const end = impact(layer, beam, beam.tick);
        if (beam.target === -2) {
          const x = cell.x + (end.x - cell.x) * (1 - fade), y = cell.y + (end.y - cell.y) * (1 - fade);
          g.moveTo(cell.x, cell.y).lineTo(x, y).stroke({ color: 0xffbd3c, width: 6, alpha: fade });
          g.moveTo(x - 14, y - 14).lineTo(x + 14, y + 14).moveTo(x - 14, y + 14).lineTo(x + 14, y - 14)
            .stroke({ color: 0xfff1b1, width: 8 });
          continue;
        }
        if (mount.combo === 'ELECTROLYSIS') {
          ionArc(g, cell, end, 1 - fade);
          hits.add(beam.target);
          let from = end;
          for (const link of beam.links ?? []) {
            const to = impact(layer, link, beam.tick);
            ionArc(g, from, to, 1 - fade);
            hits.add(link.target);
            from = to;
          }
          continue;
        }
        if (mount.element === 'NEUTRAL' || mount.combo === 'MINT' || mount.combo === 'STATUE' || mount.combo === 'CRUCIBLE') {
          alchemyShot(g, mount.type, cell, end, 1 - fade, beam.burst);
          if (fade <= .3 && beam.target >= 0) hits.add(beam.target);
          continue;
        }
        if (mount.element === 'PHYSICAL') {
          engineerShot(g, mount.type, cell, end, 1 - fade, beam.critical);
          if (fade <= .3 && beam.target >= 0) hits.add(beam.target);
          continue;
        }
        const texture = layer.art.shots[mount.element];
        const scale = .42 + mount.level * .055;
        if (beam.phase === 'ELECTRIC') {
          hits.add(beam.target);
          const bolt = layer.art.shots.ELECTRIC;
          lightning(layer.effect(bolt), cell, end, fade, 1.15);
          let from = end;
          for (const link of beam.links ?? []) {
            const to = impact(layer, link, beam.tick);
            lightning(layer.effect(bolt), from, to, fade, .95);
            hits.add(link.target);
            from = to;
          }
        } else if (beam.phase) {
          synthShot(g, cell, end, 1 - fade, beam.phase, elements[beam.phase].color, beam.burst ?? 0);
          if (fade <= .45) hits.add(beam.target);
        } else if (mount.combo) {
          comboShot(g, mount.combo, cell, end, 1 - fade, beam.hot, beam.burst, beam.stage);
          if (fade <= .28 || mount.combo === 'SUPERCONDUCTOR') hits.add(beam.target);
        } else if (mount.element === 'ELECTRIC') {
          hits.add(beam.target);
          lightning(layer.effect(texture), cell, end, fade, scale * 1.5);
          for (const link of beam.links ?? [])
            lightning(layer.effect(texture), end, impact(layer, link, beam.tick), fade, scale);
        } else {
          const age = (1 - fade) * (beam.links?.length ? 1.8 : 1);
          if (age < 1) projectile(layer.effect(texture), g, cell, end, age, mount.color, scale);
          if (age >= .75) {
            hits.add(beam.target);
            for (const link of beam.links ?? []) {
              projectile(layer.effect(texture), g, end, impact(layer, link, beam.tick), (age - .75) / 1.05, mount.color, scale * .8);
              if (age > 1.5) hits.add(link.target);
            }
          }
        }
      }
      layer.animateTowers(now, dt, hasGhost);
      for (const jet of current.jets ?? []) {
        if (jet.team !== team) continue;
        const mount = layer.mounts.get(jet.cell);
        if (!mount || (mount.combo !== 'FLAMETHROWER' && mount.combo !== 'HYDROCANNON')) continue;
        mount.head.rotation = jet.direction;
        const tier = room.rules.balance.dual[mount.combo][mount.level - 1];
        drawJet(g, cells[jet.cell], jet, mount.range, tier.effectRadius, mount.combo === 'FLAMETHROWER', time);
      }
      for (const tower of area.towers) {
        const { weakness, disabledUntil, beamAt, phase, phaseUntil, resonance, fireResonance } = tower;
        if (tower.favorite) {
          const p = cells[tower.cell], color = tower.legendary ? 0xffce52 : 0x7decff;
          g.circle(p.x, p.y, 54).stroke({ color, width: tower.legendary ? 8 : 4 });
          this.label(tower.legendary ? '♛' : '★', ox + p.x + 36, oy + p.y - 42, color);
        }
        if (tower.type === 'MINT') metalGauge(g, cells[tower.cell].x, cells[tower.cell].y, tower.metal ?? 0);
        if (tower.injectionUntil && tower.injectionUntil > current.tick) {
          const p = cells[tower.cell];
          g.circle(p.x, p.y, 54).stroke({ color: 0x7affbb, width: 5 + Math.sin(time * 8) * 2 });
          this.label('×' + room.rules.balance.items.injectionMultiplier, ox + p.x, oy + p.y + 48, 0x7affbb);
        }
        if (tower.empCharges) {
          const p = cells[tower.cell];
          this.label('⚡' + tower.empCharges + '/5', ox + p.x, oy + p.y - 62, 0x94dfff);
        }
        if (tower.updateAt && tower.updateAt > visualTick) {
          const { x, y } = cells[tower.cell];
          g.circle(x, y - 64, 34).fill(0x096bbb).stroke({ width: 3, color: 0xb9edff });
          for (const dx of [-16, 2]) for (const dy of [-16, 2]) g.rect(x + dx, y - 64 + dy, 14, 14).fill(0xffffff);
          const angle = time * 4;
          g.arc(x, y - 64, 27, angle, angle + 4.7).stroke({ width: 3, color: 0xffffff });
        }
        if (!weakness && !disabledUntil && !beamAt && !phase && !resonance && !fireResonance) continue;
        const { x, y } = cells[tower.cell];
        if (phase && phaseUntil)
          phaseRing(g, x, y, elements[phase].color, (phaseUntil - current.tick - mix * 3) / 300);
        if (resonance || fireResonance) {
          const tint = resonance ? layer.mounts.get(tower.cell)!.color : elements.FIRE.color;
          g.moveTo(x - 15, y + 52).lineTo(x, y + 38).lineTo(x + 15, y + 52)
            .stroke({ color: tint, width: 8 });
        }
        if (disabledUntil && disabledUntil > current.tick) {
          g.circle(x, y, 51).fill({ color: 0x290613, alpha: .58 }).stroke({ color: 0xff595e, width: 5 });
          g.moveTo(x - 35, y + 35).lineTo(x + 35, y - 35).stroke({ color: 0xff595e, width: 7 });
        }
        if (weakness && weakness.until > current.tick) {
          const progress = (weakness.until - current.tick) / 300;
          g.circle(x, y, 49).fill({ color: 0x571986, alpha: .32 });
          g.moveTo(x, y - 49).arc(x, y, 49, -Math.PI / 2, Math.PI * (progress * 2 - .5))
            .stroke({ color: 0xd895ff, width: 6 });
          this.label(`↓${weakness.stacks}`, ox + x, oy + y - 38, 0xf2bcff);
        }
        if (beamAt) goldenBeam(g, x, y, beamAt - visualTick);
      }
      for (const enemy of enemies.values()) {
        const boss = enemy.summon;
        const type = room.enemyTypes[enemyKey(enemy.wave, enemy.group)];
        const merc = enemy.merc, elemental = elementalOf(room, enemy);
        const wave: EnemyArt = merc ? {
          model: merc === 'MINI_RITA' ? 'RITA' : merc === 'PARASITE' ? 'PARASITE' : mercenaries[merc].model,
          label: merc === 'MINI_RITA' ? 'Mini Rita' : merc === 'PARASITE' ? 'Parasite' : mercenaries[merc].name,
          element: 'NONE', hp: enemy.maxHp!,
        } : boss ? elementals[boss.element] : enemy.general
          ? { ...type, model: 'MENTOR' as const, label: 'General Zhukov' } : type;
        if (!wave) continue;
        const path = paths[enemy.route], door = path[0], goal = path[path.length - 1];
        const walk = layer.walks.get(enemy.id)!;
        const { x, y } = walk;
        const growth = saidSize(enemy.absorbed);
        const large = !!merc || elemental || enemy.general || wave.model === 'RITA' || wave.model === 'NSVI_ZHABYCH' || (wave.model === 'VADIM_UA' && !enemy.unit);
        if (!large && !enemy.rewind && (ox + x < left - 90 * growth || ox + x > left + w + 90 * growth || oy + y < top - 100 * growth || oy + y > top + h + 100 * growth)) continue;
        const phase = time + enemy.id * .37;
        if (enemy.unit === 'EGG') {
          vadimEgg(g, x, y, phase);
          continue;
        }
        if (elemental) layer.bossAbility(enemy, elemental, x, y, phase, cells, visualTick);
        else if (!merc && !enemy.ghostUntil && !enemy.general) layer.ability(enemy, type, x, y, visualTick, phase);
        if (enemy.bond) this.label('∞ ' + enemy.bond, ox + x, oy + y - 64 * (large ? BOSS_SIZE : growth), 0xbfe0ff).scale.set(.8);
        if (enemy.linkUntil) {
          layer.symbol(layer.art.abilities.revive, x, y, .9, .8);
          this.label(String(Math.max(0, Math.ceil((enemy.linkUntil - visualTick) / 60))), ox + x, oy + y, 0xffdd85);
        }
        if (enemy.hp <= 0) continue;
        const rig = layer.enemyRig(enemy, wave);
        rig.visible = true;
        rig.position.set(x, y);
        const helper = merc === 'PARASITE' || merc === 'MINI_RITA';
        let feast: Feast | undefined;
        if (!enemy.small && wave.model === 'SAID') {
          feast = layer.feasts.get(enemy.id);
          if (!feast) layer.feasts.set(enemy.id, feast = new Feast(enemy.absorbed ?? 0, walk.distance, time));
          feast.update(enemy.absorbed ?? 0, walk.distance, time);
          feast.draw(g, x, y, time);
        }
        const size = merc ? (helper ? .74 : 1.65) : (large ? BOSS_SIZE : feast?.size ?? 1) * (enemy.small ? .55 : 1);
        mercenaryEffects(g, enemy, layer.walks, x, y, size, visualTick);
        cleanseEffects(g, enemy, x, y, size, time);
        const fraction = enemy.unit === 'DRONE' ? .01 : enemy.unit === 'MINI' ? .1 : enemy.small ? .5 : 1;
        const maxHp = boss?.maxHp ?? enemy.maxHp ?? type.hp * fraction;
        let knives: Knives | undefined, shown = enemy;
        if (!enemy.small && wave.model === 'ILYA') {
          knives = layer.knives.get(enemy.id);
          if (!knives) layer.knives.set(enemy.id, knives = new Knives(enemy.knives));
          knives.update(enemy.knives ?? 0, time);
          knives.draw(g, (kx, ky, scale, alpha, rotation) => layer.symbol(layer.art.ilya.knife, kx, ky, scale, alpha, rotation),
            x, y, time, phase);
          shown = { ...enemy, knives: knives.visible(time) };
        }
        rig.update(phase, feast ? { distance: feast.distance, facing: walk.facing, rotation: 0 } : walk, !enemy.invulnerable && !knives?.blocking(time) && hits.has(enemy.id), large || enemy.unit ? 90 : Math.hypot(x - door.x, y - door.y),
          !enemy.ghostUntil && (enemy.atGoal || (x === goal.x && y === goal.y)), flash, enemy.ghostUntil ? undefined : shown, visualTick);
        if (size !== 1) rig.scale.set(rig.scale.x * size);
        if (hunt?.huntTarget === enemy.id) {
          g.circle(x, y, 66 * size).stroke({ color: 0xff615b, width: 8 });
          this.label('▼ ' + Math.ceil((hunt.huntUntil! - visualTick) / 60), ox + x, oy + y - 114 * size, 0xff8a66);
        }
        rig.alpha = enemy.phased ? .32 : 1;
        if (enemy.ghostUntil) {
          const fade = Math.max(0, Math.min(1, (enemy.ghostUntil - visualTick) / 18));
          rig.tint = 0x85eaff;
          rig.alpha = (.56 + .09 * Math.sin(phase * 9)) * fade;
          layer.symbol(layer.art.glow, x, y, 3.2, fade * .4);
          continue;
        }
        rig.tint = enemy.golden ? 0xffc92c : enemy.echo ? 0x86cfff : 0xffffff;
        alchemyStatus(g, x, y, size, phase, enemy);
        if (enemy.scared) layer.symbol(layer.art.effects.fear, x + 5 * Math.sin(time * 31 + enemy.id), y - 74 * size,
          .42 * Math.sqrt(size), 1, .12 * Math.sin(time * 23 + enemy.id));
        if (enemy.frozen) frozenShell(g, x, y, size);
        if (enemy.obsidian) obsidianShell(g, x, y, size);
        const bar = y + (wave.model === 'COMBINE' ? 78 : 58) * size;
        const color = merc ? 0xffb956 : wave.element === 'NONE' ? enemyElements.NONE.color : elements[wave.element].color;
        const bars = boss || enemy.general || merc ? g : layer.healthBars;
        if (enemy.elite) {
          bars.roundRect(x - 43 * size - 5, bar - 5, 86 * size + 10, 23, 9).fill(ink);
          bars.roundRect(x - 43 * size - 3, bar - 3, 86 * size + 6, 19, 7).fill(0xffd34e);
        }
        bars.roundRect(x - 43 * size, bar, 86 * size, 13, 5).fill(ink);
        bars.rect(x - 40 * size, bar + 3, 80 * size * enemy.hp / maxHp, 7).fill(color);
        if (enemy.barrier) bars.rect(x - 40 * size, bar - (enemy.elite ? 10 : 4), 80 * size * enemy.barrier / maxHp, 5).fill(0x84e7ff);
        if (enemy.napalm && (boss || this.root.scale.x > .55))
          this.label(`×${enemy.napalm}`, ox + x + 43 * size + 22, oy + bar + 6, 0xff903d).scale.set(.8);
        if (boss || enemy.general || merc && !helper) {
          const formation = layer.formations.get(enemy.id);
          // Keep the full names legible as a list when the units walk side by side.
          if (formation && formation.members.length > 1) {
            const first = formation.members[0];
            const line = this.label(`${t(wave.label)} · ${Math.ceil(enemy.hp)}`, ox + first.x,
              oy + first.y + 140 + formation.index * 39, color);
            line.scale.set(Math.min(1.25, line.scale.x));
          } else this.label(`${t(wave.label)} · ${Math.ceil(enemy.hp)}`, ox + x, oy + bar + 40, color);
        } else if (this.root.scale.x > .55) {
          const label = this.label(`${Math.ceil(enemy.hp)}`, ox + x, oy + bar + 27);
          if (enemy.small) label.scale.set(.75);
        }
        if (enemy.resistance && (boss || merc || this.root.scale.x > .55)) {
          let offset = boss || merc ? 74 : 56;
          for (const key of Object.keys(enemy.resistance) as (keyof typeof enemy.resistance)[]) {
            const info = elements[key];
            this.label(`${t(info.name)} −${enemy.resistance[key]}%`, ox + x, oy + bar + offset, info.color);
            offset += 32;
          }
        }
      }
    }
    for (const actor of current.actors) {
      const player = room.players.find(p => p.id === actor.id);
      if (!player || !this.areas[player.team]?.visible) continue;
      const layer = this.areas[player.team], prior = previous?.actors.find(a => a.id === actor.id);
      const x = prior ? prior.x + (actor.x - prior.x) * mix : actor.x;
      const y = prior ? prior.y + (actor.y - prior.y) * mix : actor.y;
      const direction = prior && (actor.x !== prior.x || actor.y !== prior.y)
        ? Math.atan2(actor.y - prior.y, actor.x - prior.x) : null;
      this.pilots.get(actor.id)!.update(x, y, direction, dt);
      const color = colors[player.team], g = layer.overlay;
      g.ellipse(x, y + 16, 36, 24).fill({ color: ink, alpha: .45 });
      if (actor.id === id) {
        g.ellipse(x, y + 16, 40, 27).stroke({ color, width: 3, alpha: .8 });
        const v = y - 59 + 4 * Math.sin(time * 4);
        g.poly([x - 11, v, x + 11, v, x, v + 13]).fill(color).stroke({ width: 2, color: ink });
      }
      this.label(player.online ? player.name : `${player.name} · ${t('Offline')}`, layer.x + x, layer.y + y + 67, color);
    }
    for (const payout of bounties) {
      const layer = this.areas[payout.team];
      if (!layer.visible || payout.until <= now) continue;
      const age = 1 - (payout.until - now) / BOUNTY_MS;
      const scale = this.root.scale.x;
      const x = layer.x + payout.x, y = layer.y + payout.y - (18 + 46 * (1 - (1 - age) ** 2)) / scale;
      if (x < left - 80 || x > left + w + 80 || y < top - 80 || y > top + h + 80) continue;
      const text = this.label(payout.label, x, y, payout.color ?? 0xffdf48);
      text.scale.set((.83 + .18 * Math.sin(Math.min(1, age * 4) * Math.PI)) / scale);
      text.alpha = Math.min(1, (1 - age) * 3);
    }
    for (let i = this.used; i < this.labels.length; i++) this.labels[i].visible = false;
  }
}
