import { MAX_PLAYERS } from './protocol.mjs';
import { CanvasSource, Container, Rectangle, Sprite, Texture } from 'pixi.js';
import type { ViewFrame } from './views/types';

let cached: ReturnType<typeof bake> | undefined;
/** Small shared atlas; gameplay geometry comes only from the authoritative parasite section. */
function bake() {
  const canvas = document.createElement('canvas'); canvas.width = 256; canvas.height = 128;
  const ctx = canvas.getContext('2d')!;
  const tube = ctx.createLinearGradient(0, 0, 0, 32);
  tube.addColorStop(0, '#330d49'); tube.addColorStop(.28, '#a645c5'); tube.addColorStop(.43, '#f3b2ff'); tube.addColorStop(.6, '#9635ad'); tube.addColorStop(1, '#310e45');
  ctx.fillStyle = tube; ctx.beginPath(); ctx.ellipse(64, 16, 64, 12, 0, 0, Math.PI * 2); ctx.fill();
  const glow = ctx.createRadialGradient(176, 32, 0, 176, 32, 30);
  glow.addColorStop(0, '#ffd7ff'); glow.addColorStop(.18, '#fc96ed'); glow.addColorStop(.45, '#cd3bbaaa'); glow.addColorStop(1, '#bd3bda00');
  ctx.fillStyle = glow; ctx.fillRect(144, 0, 64, 64);
  const pod = ctx.createRadialGradient(44, 80, 2, 55, 96, 29);
  pod.addColorStop(0, '#f8ccff'); pod.addColorStop(.25, '#dc8fed'); pod.addColorStop(.55, '#9d42b8'); pod.addColorStop(1, '#3e1558');
  ctx.fillStyle = pod; ctx.beginPath(); ctx.ellipse(48, 96, 30, 25, -.25, 0, Math.PI * 2); ctx.fill();
  ctx.fillStyle = '#ff74c8'; ctx.beginPath(); ctx.ellipse(53, 98, 11, 14, -.2, 0, Math.PI * 2); ctx.fill();
  ctx.strokeStyle = '#ffd5f4aa'; ctx.lineWidth = 2; ctx.beginPath(); ctx.ellipse(48, 96, 25, 20, -.25, Math.PI, Math.PI * 1.65); ctx.stroke();
  const source = new CanvasSource({ resource: canvas });
  return {
    tube: new Texture({ source, frame: new Rectangle(0, 0, 128, 32) }),
    glow: new Texture({ source, frame: new Rectangle(144, 0, 64, 64) }),
    pod: new Texture({ source, frame: new Rectangle(16, 64, 64, 64) }),
  };
}
const sprite = (texture: Texture) => { const s = new Sprite(texture); s.anchor.set(.5); return s; };
function line(s: Sprite, x: number, y: number, nx: number, ny: number, width: number) {
  s.position.set((x + nx) / 2, (y + ny) / 2); s.rotation = Math.atan2(ny - y, nx - x);
  s.width = Math.hypot(nx - x, ny - y) + 2; s.height = width;
}

export class SymbiotePassiveVfx {
  readonly layer = new Container();
  readonly overlay = new Container();
  private readonly art = cached ??= bake();
  private readonly rigs = Array.from({ length: MAX_PLAYERS }, () => {
    const root = new Container(), segments = Array.from({ length: 24 }, () => sprite(this.art.tube));
    const flow = Array.from({ length: 6 }, () => sprite(this.art.glow));
    const charge = new Container(), chargePod = sprite(this.art.pod), chargeGlow = sprite(this.art.glow);
    charge.addChild(chargeGlow, chargePod); root.addChild(...segments, ...flow, charge); this.layer.addChild(root);
    const infections = new Container(); this.overlay.addChild(infections);
    const mouth = sprite(this.art.pod), contactGlow = sprite(this.art.glow); infections.addChild(contactGlow, mouth);
    return { root, segments, flow, charge, chargePod, chargeGlow, infections, mouth, contactGlow, spread: [] as Sprite[], spores: [] as ReturnType<SymbiotePassiveVfx['spore']>[] };
  });
  private spore() {
    const root = new Container(), halo = sprite(this.art.glow), stalks = Array.from({ length: 6 }, () => sprite(this.art.tube));
    const buds = Array.from({ length: 3 }, () => sprite(this.art.pod)), drops = Array.from({ length: 3 }, () => sprite(this.art.glow));
    root.addChild(halo, ...stalks, ...buds, ...drops); return { root, halo, stalks, buds, drops, until: 0, seenAt: 0, epoch: -1, owner: 0 };
  }
  update(c: ViewFrame) {
    this.reset();
    if (c.clearingCombat || c.cinematic) return;
    const clock = c.displayMotion / 60;
    for (let i = 0; i < (c.world.parasites?.length ?? 0) && i < this.rigs.length; i++) {
      const state = c.world.parasites[i], rig = this.rigs[i], actor = c.actors.get(state.id);
      rig.root.visible = rig.infections.visible = true;
      const direction = Math.atan2(state.endY - state.y, state.endX - state.x);
      const startX = actor ? actor.body.x + Math.cos(direction) * 25 : state.x;
      const startY = actor ? actor.body.y + Math.sin(direction) * 25 : state.y;
      if (state.until > c.displayMotion) {
        const dx = state.endX - startX, dy = state.endY - startY, length = Math.max(1, Math.hypot(dx, dy));
        const strength = Math.min(1, state.growth), width = 18 + strength * 12;
        let lastX = startX, lastY = startY;
        for (let j = 0; j < rig.segments.length; j++) {
          const t = (j + 1) / rig.segments.length, bend = Math.sin(t * Math.PI) * Math.sin(t * 11 - clock * 8) * (7 + strength * 3);
          const x = startX + dx * t - dy / length * bend, y = startY + dy * t + dx / length * bend;
          const segment = rig.segments[j]; segment.visible = true;
          line(segment, lastX, lastY, x, y, width * (1 - t * .45)); lastX = x; lastY = y;
        }
        if (state.boss >= 0) for (let j = 0; j < rig.flow.length; j++) {
          const t = 1 - (clock * (1.1 + strength * .7) + j / rig.flow.length) % 1, dot = rig.flow[j];
          const bend = Math.sin(t * Math.PI) * Math.sin(t * 11 - clock * 8) * (7 + strength * 3);
          dot.visible = true; dot.position.set(startX + dx * t - dy / length * bend, startY + dy * t + dx / length * bend);
          dot.scale.set(.16 + strength * .07); dot.alpha = .8;
        }
        rig.mouth.visible = state.boss >= 0; rig.mouth.position.set(state.endX, state.endY);
        rig.mouth.scale.set(.19 + strength * .1 + .015 * Math.sin(clock * 10)); rig.mouth.rotation = direction;
        rig.contactGlow.visible = state.boss >= 0; rig.contactGlow.position.set(state.endX, state.endY);
        rig.contactGlow.scale.set(.45 + strength * .15); rig.contactGlow.alpha = .25 + .06 * Math.sin(clock * 6);
      }
      rig.charge.visible = state.charged === 1;
      if (rig.charge.visible) {
        rig.charge.position.set((actor?.body.x ?? startX) - 25, (actor?.body.y ?? startY) - 30 + Math.sin(clock * 5) * 3);
        rig.chargePod.rotation = Math.sin(clock * 3) * .2; rig.chargePod.scale.set(.45 + Math.sin(clock * 6) * .035);
        rig.chargeGlow.scale.set(.8 + Math.sin(clock * 6) * .13); rig.chargeGlow.alpha = .7;
      }
      for (let j = 0; j < state.spores.length; j++) {
        let spore = rig.spores[j];
        if (!spore) { spore = this.spore(); rig.spores.push(spore); rig.infections.addChild(spore.root); }
        const data = state.spores[j];
        if (spore.until !== data.until || spore.epoch !== c.room.epoch || spore.owner !== state.id) {
          spore.until = data.until; spore.seenAt = c.displayMotion; spore.epoch = c.room.epoch; spore.owner = state.id;
        }
        const age = Math.max(0, (c.displayMotion - spore.seenAt) / 60), fade = Math.min(1, Math.max(0, (data.until - c.displayMotion) / 20));
        spore.root.visible = data.until > c.displayMotion; spore.root.position.set(data.x, data.y); spore.root.alpha = fade;
        const pulse = 1 + .08 * Math.sin(clock * 7 + j * 2), emerge = Math.min(1, age * 5);
        spore.halo.scale.set((.8 + (1 - emerge) * 1.1) * pulse); spore.halo.alpha = .15 + (1 - emerge) * .3;
        for (let k = 0; k < spore.stalks.length; k++) {
          const angle = k * Math.PI / 3 + .3, sway = Math.sin(clock * 3 + k) * 3;
          line(spore.stalks[k], 0, 0, Math.cos(angle) * data.rx * .7 * emerge, Math.sin(angle) * data.ry * .5 * emerge + sway, 6 * pulse);
          spore.stalks[k].alpha = .7;
        }
        spore.buds.forEach((bud, k) => {
          bud.position.set((k - 1) * 15, -12 + (k === 1 ? -11 : 0)); bud.rotation = (k - 1) * .45;
          bud.scale.set((k === 1 ? .65 : .4) * pulse * (.3 + .7 * emerge));
        });
        spore.drops.forEach((drop, k) => {
          const t = (clock * .75 + k / 3) % 1, angle = k * Math.PI * 2 / 3 + clock * .3;
          drop.position.set(Math.cos(angle) * (16 + t * 22), Math.sin(angle) * (16 + t * 14) - t * 16);
          drop.scale.set(.1 + .09 * (1 - t)); drop.alpha = (1 - t) * .75;
        });
      }
      const source = state.spores[0];
      if (source) for (let j = 1; j < state.spores.length; j++) {
        const target = state.spores[j], age = (c.displayMotion - rig.spores[j].seenAt) / 60;
        if (source.until !== target.until || age < 0 || age > .7) continue;
        for (let k = 0; k < 4; k++) {
          const index = (j - 1) * 4 + k;
          let vine = rig.spread[index];
          if (!vine) { vine = sprite(this.art.tube); rig.spread[index] = vine; rig.infections.addChild(vine); }
          const progress = Math.min(1, age / .25), start = k / 4 * progress, end = (k + 1) / 4 * progress;
          const dx = target.x - source.x, dy = target.y - source.y;
          line(vine, source.x + dx * start, source.y + dy * start - Math.sin(start * Math.PI) * 24,
            source.x + dx * end, source.y + dy * end - Math.sin(end * Math.PI) * 24, 6);
          vine.visible = true; vine.alpha = Math.min(1, (.7 - age) * 3);
        }
      }
    }
  }
  reset() {
    for (const rig of this.rigs) {
      rig.root.visible = rig.infections.visible = false; rig.charge.visible = rig.mouth.visible = rig.contactGlow.visible = false;
      for (const s of rig.segments) s.visible = false;
      for (const s of rig.flow) s.visible = false;
      for (const spore of rig.spores) spore.root.visible = false;
      for (const vine of rig.spread) if (vine) vine.visible = false;
    }
  }
}
