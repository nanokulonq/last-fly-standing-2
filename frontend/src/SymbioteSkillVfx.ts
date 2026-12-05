import { MAX_PLAYERS } from './protocol.mjs';
import { gothCoordinate } from './VladGoths';
import { kirillBossCoordinate } from './KirillDuo';
import { t as translate } from './i18n.mjs';
import { Assets, CanvasSource, Container, Rectangle, Sprite, Text, Texture } from 'pixi.js';
import { sharedLoad } from './sharedLoad.mjs';
import { EffectPool } from './energyMotion.mjs';
import { combatEvents, type SymbioteHeal } from './store';
import type { ViewFrame } from './views/types';
import { defaultClassSettings } from './ClassBalanceSettings';

/** Fixed atlas geometry, generated eye art and cached textures; no renderer-owned shared resources. */
export const symbioteSkillTextures = sharedLoad(async () => {
  const eye = await Assets.load<Texture>('/assets/symbiote/mark-eye.png');
  const canvas = document.createElement('canvas'); canvas.width = 512; canvas.height = 256;
  const ctx = canvas.getContext('2d')!, source = new CanvasSource({ resource: canvas });
  ctx.strokeStyle = '#d987ff'; ctx.lineWidth = 6; ctx.lineCap = 'round';
  ctx.beginPath(); ctx.moveTo(5, 12); ctx.lineTo(59, 12); ctx.stroke();
  ctx.strokeStyle = '#f6d8ff'; ctx.lineWidth = 2; ctx.stroke();
  const line = new Texture({ source, frame: new Rectangle(4, 0, 56, 24) });
  ctx.save(); ctx.translate(90, 18); ctx.fillStyle = '#a1ffc4';
  ctx.beginPath(); ctx.moveTo(0, 12); ctx.bezierCurveTo(-24, -2, -11, -20, 0, -8); ctx.bezierCurveTo(11, -20, 24, -2, 0, 12); ctx.fill(); ctx.restore();
  const heart = new Texture({ source, frame: new Rectangle(68, 0, 44, 36) });
  ctx.strokeStyle = '#c473ed'; ctx.lineWidth = 3;
  ctx.beginPath(); ctx.arc(180, 66, 56, 0, Math.PI * 2); ctx.stroke();
  const ring = new Texture({ source, frame: new Rectangle(116, 2, 128, 128) });
  const glow = ctx.createRadialGradient(280, 24, 0, 280, 24, 22);
  glow.addColorStop(0, '#f2d5ff'); glow.addColorStop(.3, '#d780ffd0'); glow.addColorStop(1, '#ac44ff00');
  ctx.fillStyle = glow; ctx.fillRect(256, 0, 48, 48);
  const orb = new Texture({ source, frame: new Rectangle(256, 0, 48, 48) });
  source.update(); return { eye, line, heart, ring, orb };
});
type Art = Awaited<ReturnType<typeof symbioteSkillTextures>>;
const sprite = (texture: Texture) => { const s = new Sprite(texture); s.anchor.set(.5); return s; };
function label(size: number) {
  const text = new Text({ text: '', style: { fontFamily: 'system-ui', fontSize: size, fontWeight: 'bold', fill: 0xefd2ff, stroke: { color: 0x201025, width: 4 } } });
  text.anchor.set(.5); return text;
}
type Rig = { root: Container; aura: Sprite; dots: Sprite[]; segments: Sprite[]; hearts: Sprite[]; ends: Sprite[]; timer: Text; owner: number };
type Mark = { root: Container; eye: Sprite; halo: Sprite; timer: Text; boss: number; until: number; age: number };
type Heal = { root: Container; ring: Sprite; hearts: Sprite[]; text: Text; recipient: number; age: number; radius: number; wave: boolean };

/** Independent class overlays: eye marks sit above encounter Frost/freeze/stun, without tinting bosses. */
export class SymbioteSkillVfx {
  readonly layer = new Container();
  readonly overlay = new Container();
  private readonly rigs: Rig[];
  private readonly marks: Mark[];
  private readonly heals: EffectPool<Heal>;
  constructor(private readonly art: Art) {
    this.layer.eventMode = this.overlay.eventMode = 'none';
    this.layer.label = 'symbiote-links'; this.overlay.label = 'symbiote-marks';
    this.rigs = Array.from({ length: MAX_PLAYERS }, () => {
      const root = new Container(), aura = sprite(art.ring), dots = Array.from({ length: 3 }, () => sprite(art.orb));
      const segments = Array.from({ length: 20 }, () => { const s = sprite(art.line); s.anchor.x = 1 / 56; return s; });
      const hearts = Array.from({ length: 8 }, () => sprite(art.heart)), ends = [sprite(art.orb), sprite(art.orb)], timer = label(12);
      root.addChild(...segments, aura, ...dots, ...ends, ...hearts, timer); this.layer.addChild(root); root.visible = false;
      return { root, aura, dots, segments, hearts, ends, timer, owner: 0 };
    });
    this.marks = Array.from({ length: MAX_PLAYERS }, () => {
      const root = new Container(), eye = sprite(art.eye), halo = sprite(art.orb), timer = label(15);
      root.addChild(halo, eye, timer); this.overlay.addChild(root); root.visible = false;
      return { root, eye, halo, timer, boss: -1, until: 0, age: 0 };
    });
    this.heals = new EffectPool(48, () => {
      const root = new Container(), ring = sprite(art.ring), hearts = Array.from({ length: 5 }, () => sprite(art.heart)), text = label(16);
      ring.tint = 0x9cffbb; text.style.fill = 0xaaffc8;
      root.addChild(ring, ...hearts, text); this.overlay.addChild(root);
      return { root, ring, hearts, text, recipient: 0, age: 0, radius: 40, wave: false };
    });
  }
  trigger(event: SymbioteHeal, age = 0, radius = 400) {
    if (age >= .7) return;
    const h = this.heals.acquire(); if (!h) return;
    h.age = Math.max(0, age); h.recipient = event.recipient; h.wave = event.kind === 0;
    h.radius = h.wave ? radius : 42; h.root.visible = true;
    const text = event.amount > 0 ? `+${event.amount.toFixed(1)}` : '';
    if (h.text.text !== text) h.text.text = text;
  }
  update(c: ViewFrame) {
    const w = c.world, tick = c.displayMotion, dt = c.cinematic ? 0 : c.elapsed;
    const balance = c.room.settings.classes ?? defaultClassSettings;
    if (c.clearingCombat || !c.living) { this.reset(); return; }
    if (!c.cinematic) for (const event of combatEvents.heals)
      this.trigger(event, Math.max(0, (w.tick - event.tick) / 60 + c.extrapolate), balance.symbioteHeartRadius);
    for (const rig of this.rigs) rig.root.visible = false;
    let index = 0;
    for (const state of w.symbiote.states.values()) {
      const actor = c.actors.get(state.id), alive = w.actors.find(a => a.id === state.id)?.hp! > 0;
      if (!actor || !alive || index === this.rigs.length) continue;
      const r = this.rigs[index++]; r.owner = state.id; r.root.visible = true;
      const x = actor.body.x + actor.visual.x, y = actor.body.y + actor.visual.y, t = tick / 60;
      const maximum = balance.symbioteMaxDamageBonusPercent / 100;
      const power = maximum > 0 ? Math.min(1, state.bonus / maximum) : 0;
      r.aura.visible = power > 0; r.aura.position.set(x, y); r.aura.scale.set(.36 + power * .24 + Math.sin(t * 5) * .02); r.aura.alpha = .2 + power * .5;
      for (let i = 0; i < r.dots.length; i++) {
        const dot = r.dots[i], a = t * 1.8 + i * Math.PI * 2 / 3;
        dot.visible = power > 0; dot.position.set(x + Math.cos(a) * 32, y + Math.sin(a) * 25); dot.scale.set(.16 + power * .2); dot.alpha = .4 + .4 * power;
      }
      const other = c.actors.get(state.ally), linked = !!other && state.linkUntil > tick;
      for (const s of r.segments) s.visible = linked;
      for (const s of r.hearts) s.visible = linked;
      for (const s of r.ends) s.visible = linked;
      r.timer.visible = linked;
      if (!linked || !other) continue;
      const bx = other.body.x + other.visual.x, by = other.body.y + other.visual.y, dx = bx - x, dy = by - y, distance = Math.max(1, Math.hypot(dx, dy));
      const nx = -dy / distance, ny = dx / distance;
      let px = x, py = y;
      for (let i = 0; i < r.segments.length; i++) {
        const u = (i + 1) / r.segments.length, bend = Math.sin(u * Math.PI) * (12 + Math.sin(t * 5 - u * 10) * 6);
        const sx = x + dx * u + nx * bend, sy = y + dy * u + ny * bend, segment = r.segments[i];
        segment.position.set(px, py); segment.rotation = Math.atan2(sy - py, sx - px); segment.scale.set(Math.hypot(sx - px, sy - py) / 54 + .025, .7 + .13 * Math.sin(t * 6 - u * 8));
        segment.alpha = .7; px = sx; py = sy;
      }
      for (let i = 0; i < r.hearts.length; i++) {
        let u = (t * .65 + i % 4 / 4) % 1; if (i >= 4) u = 1 - u;
        const bend = Math.sin(u * Math.PI) * (12 + Math.sin(t * 5 - u * 10) * 6) + (i < 4 ? -5 : 5);
        r.hearts[i].position.set(x + dx * u + nx * bend, y + dy * u + ny * bend); r.hearts[i].scale.set(.22); r.hearts[i].alpha = Math.sin(u * Math.PI) * .85;
      }
      r.ends[0].position.set(x, y); r.ends[1].position.set(bx, by); for (const end of r.ends) { end.scale.set(.8); end.alpha = .6; }
      r.timer.position.set((x + bx) / 2 + nx * 28, (y + by) / 2 + ny * 28);
      const text = translate`COMMON CAUSE ${Math.max(0, (state.linkUntil - tick) / 60).toFixed(1)}s`; if (r.timer.text !== text) r.timer.text = text;
    }
    for (const mark of this.marks) mark.root.visible = false;
    let marks = 0;
    for (const state of w.symbiote.states.values()) {
      if (state.boss < 0 || state.markUntil <= tick) continue;
      let duplicate = false;
      for (let i = 0; i < marks; i++) if (this.marks[i].boss === state.boss) duplicate = true;
      if (duplicate || marks === this.marks.length) continue;
      let until = state.markUntil;
      for (const other of w.symbiote.states.values()) if (other.boss === state.boss) until = Math.max(until, other.markUntil);
      const m = this.marks[marks++]; if (m.boss !== state.boss || m.until !== until) m.age = 0;
      m.boss = state.boss; m.until = until; m.age += dt; m.root.visible = true;
      // Share the displayed boss center; never interpolate through a separate status position.
      const goth = state.boss >= 6 ? w.vlad?.goths[state.boss - 6] : undefined;
      const x = goth ? gothCoordinate(c,state.boss-6,'x') : state.boss === 4 && w.mentor ? w.mentor.assistantX : state.boss === 1 ? w.previousBruno.x + (w.bruno.x - w.previousBruno.x) * c.alpha : kirillBossCoordinate(c, state.boss, 'x');
      const y = goth ? gothCoordinate(c,state.boss-6,'y') : state.boss === 4 && w.mentor ? w.mentor.assistantY : state.boss === 1 ? w.previousBruno.y + (w.bruno.y - w.previousBruno.y) * c.alpha : kirillBossCoordinate(c, state.boss, 'y');
      m.root.position.set(x, y - Math.min(22, state.ry * .15));
      const size = Math.max(70, Math.min(110, state.rx * 1.6)), pulse = 1 + .055 * Math.sin(tick * .1);
      const appear = 1 + .35 * Math.exp(-m.age * 10);
      m.eye.scale.set(size / 256 * pulse * appear); m.eye.alpha = .88 + .12 * Math.sin(tick * .13) ** 2;
      m.halo.scale.set(size / 48 * 1.1); m.halo.alpha = .28;
      m.timer.y = state.ry + 40;
      const text = translate`MARK +${balance.symbioteQDamageBonusPercent}% · ${Math.max(0, (until - tick) / 60).toFixed(1)}s`;
      if (m.timer.text !== text) m.timer.text = text;
    }
    for (let i = this.heals.active.length - 1; i >= 0; i--) {
      const h = this.heals.active[i]; h.age += dt; const actor = c.actors.get(h.recipient), t = h.age / .7;
      if (!actor || t >= 1) { this.heals.release(i).root.visible = false; continue; }
      h.root.position.set(actor.body.x, actor.body.y); h.root.alpha = 1 - t;
      h.ring.scale.set((.1 + (1 - (1 - t) ** 3) * .9) * h.radius / 56); h.ring.alpha = h.wave ? .7 : .35;
      h.text.position.set(0, -45 - t * 28);
      for (let j = 0; j < h.hearts.length; j++) {
        const a = j * Math.PI * 2 / 5 + t;
        h.hearts[j].position.set(Math.cos(a) * (15 + t * 14), Math.sin(a) * (15 + t * 14) - t * 22); h.hearts[j].scale.set(.22 + .1 * (1 - t));
      }
    }
  }
  reset() {
    for (const r of this.rigs) r.root.visible = false;
    for (const m of this.marks) { m.root.visible = false; m.boss = -1; m.until = m.age = 0; }
    for (const h of this.heals.active) h.root.visible = false;
    this.heals.clear();
  }
  get stats() { return { heals: this.heals.active.length, allocated: this.heals.allocated, links: this.rigs.filter(r => r.timer.visible && r.root.visible).length, marks: this.marks.filter(m => m.root.visible).length }; }
}
