import { MAX_PLAYERS } from './protocol.mjs';
import { CanvasSource, Container, Graphics, Rectangle, Sprite, Texture } from 'pixi.js';
import type { ViewFrame } from './views/types';
import { ARENA_WIDTH, ARENA_HEIGHT } from './arenaGeometry.mjs';

let cached: ReturnType<typeof bakeTrail> | undefined;
/** Shared atlas: translucent irregular ice, low fog and small edge crystals. */
function bakeTrail() {
  const canvas = document.createElement('canvas'); canvas.width = canvas.height = 512;
  const ctx = canvas.getContext('2d')!, source = new CanvasSource({ resource: canvas });
  const tile = (x: number, y: number, draw: () => void) => {
    ctx.save(); ctx.translate(x + 64, y + 64); draw(); ctx.restore();
    return new Texture({ source, frame: new Rectangle(x, y, 128, 128) });
  };
  const ice = Array.from({ length: 3 }, (_, variant) => tile(variant * 128, 0, () => {
    const wash = ctx.createRadialGradient(0, 0, 4, 0, 0, 59);
    wash.addColorStop(0, '#72ddf54d'); wash.addColorStop(.55, '#63cde533'); wash.addColorStop(1, '#5bc7ef00');
    ctx.fillStyle = wash; ctx.fillRect(-64, -64, 128, 128);
    const outline = new Path2D();
    for (let i = 0; i < 32; i++) {
      const a = i * Math.PI / 16, radius = 44 + 4 * Math.sin(i * 2.4 + variant * 3) + 2 * Math.cos(i * 1.7 + variant);
      const x = Math.cos(a) * radius * 1.1, y = Math.sin(a) * radius * .78;
      if (i === 0) outline.moveTo(x, y); else outline.lineTo(x, y);
    }
    outline.closePath();
    const fill = ctx.createLinearGradient(-24, -36, 24, 36);
    fill.addColorStop(0, '#d7faff50'); fill.addColorStop(.5, '#67bcdf20'); fill.addColorStop(1, '#b8eaff38');
    ctx.fillStyle = fill; ctx.fill(outline); ctx.strokeStyle = '#b5efff12'; ctx.lineWidth = 1.3; ctx.stroke(outline);
    ctx.strokeStyle = '#e8fcff55'; ctx.lineWidth = .9; ctx.beginPath();
    ctx.moveTo(-31, -8 + variant * 4); ctx.lineTo(-13, -3); ctx.lineTo(-5, -12); ctx.lineTo(12, -9);
    ctx.moveTo(-13, -3); ctx.lineTo(-15, 8);
    ctx.moveTo(13, 23 - variant * 3); ctx.lineTo(23, 12); ctx.lineTo(37, 15); ctx.stroke();
    for (let i = 0; i < (variant === 2 ? 1 : 0); i++) {
      const x = -26 + i * 25, y = (i % 2 ? -1 : 1) * (24 + variant * 2);
      ctx.beginPath(); ctx.moveTo(x - 4, y + 3); ctx.lineTo(x, y - 7); ctx.lineTo(x + 5, y + 2); ctx.closePath();
      ctx.fillStyle = '#c9f4ff99'; ctx.fill(); ctx.strokeStyle = '#f1fdff88'; ctx.lineWidth = .7; ctx.stroke();
    }
  }));
  const mist = tile(0, 128, () => {
    ctx.scale(1, .6); const haze = ctx.createRadialGradient(0, 0, 0, 0, 0, 60);
    haze.addColorStop(0, '#e0fbff55'); haze.addColorStop(.4, '#a0e3ff28'); haze.addColorStop(1, '#8cdcff00');
    ctx.fillStyle = haze; ctx.fillRect(-64, -64, 128, 128);
  });
  const crystal = tile(128, 128, () => {
    ctx.beginPath(); ctx.moveTo(0, -9); ctx.lineTo(4, 0); ctx.lineTo(0, 9); ctx.lineTo(-4, 0); ctx.closePath();
    ctx.fillStyle = '#eafdff'; ctx.fill();
  });
  return { ice, mist, crystal };
}

/** Bounded sprites; only transforms change while authoritative ice grows and melts. */
export class CryoSkillVfx {
  readonly layer = new Container();
  private readonly art = cached ??= bakeTrail();
  private readonly rigs = Array.from({ length: MAX_PLAYERS }, () => {
    const root = new Container(), beam = new Graphics().rect(0, -7, 1, 14).fill({ color: 0x49b8ef, alpha: .35 })
      .rect(0, -3, 1, 6).fill(0xa2e9ff).rect(0, -1, 1, 2).fill(0xffffff);
    const contact = new Sprite(this.art.mist); contact.anchor.set(.5); contact.tint = 0xb6edff;
    const trails = Array.from({ length: 32 }, (_, i) => {
      const body = new Container(), ice = new Sprite(this.art.ice[i % 3]), mist = new Sprite(this.art.mist), crystal = new Sprite(this.art.crystal);
      for (const sprite of [ice, mist, crystal]) sprite.anchor.set(.5);
      ice.scale.set(.95, .55); mist.scale.set(.72); crystal.scale.set(.32);
      body.addChild(ice, mist, crystal); root.addChild(body); return { body, ice, mist, crystal };
    });
    root.addChild(beam, contact); this.layer.addChild(root); return { root, beam, contact, trails };
  });
  update(c: ViewFrame) {
    this.reset();
    if (c.clearingCombat) return;
    for (let i = 0; i < c.world.cryo.length && i < this.rigs.length; i++) {
      const state = c.world.cryo[i], rig = this.rigs[i]; rig.root.visible = true;
      for (let j = 0; j < state.trails.length; j++) {
        const trail = state.trails[j], patch = rig.trails[j], remaining = trail.until - c.displayMotion;
        const age = Math.max(0, 120 - remaining), emerge = Math.min(1, age / 10), melt = Math.min(1, Math.max(0, remaining) / 36);
        const previous = state.trails[j - 1], next = state.trails[j + 1];
        patch.body.visible = remaining > 0; patch.body.position.set(trail.x, trail.y);
        patch.body.rotation = previous ? Math.atan2(trail.y - previous.y, trail.x - previous.x)
          : next ? Math.atan2(next.y - trail.y, next.x - trail.x) : 0;
        patch.body.scale.set(.72 + .28 * emerge); patch.body.alpha = (.35 + .65 * emerge) * melt * melt;
        patch.ice.texture = this.art.ice[Math.floor(trail.until / 6) % 3];
        patch.mist.y = -4 - age * .045; patch.mist.x = Math.sin(age * .045 + trail.until) * 4;
        patch.mist.alpha = .08 + .08 * Math.sin(age * .05 + trail.until) ** 2;
        patch.mist.scale.set(.65 + age * .002, .72 + age * .0015);
        patch.crystal.position.set(Math.sin(trail.until * 2.3) * 24, (j % 2 ? -1 : 1) * 15);
        patch.crystal.alpha = Math.floor(trail.until / 6) % 4 === 0 ? .45 * Math.max(0, Math.sin(age * .11 + trail.until)) : 0;
        patch.crystal.scale.set(.18 + .12 * Math.sin(age * .07) ** 2);
      }
      rig.beam.visible = state.beamUntil > c.displayMotion;
      if (rig.beam.visible) {
        rig.beam.position.set(state.x, state.y); rig.beam.rotation = Math.atan2(state.endY - state.y, state.endX - state.x);
        const width = c.room.players.find(p => p.id === state.id)?.upgrades?.beamWidth ?? 6;
        rig.beam.scale.set(Math.hypot(state.endX - state.x, state.endY - state.y), width / 6);
        rig.contact.visible = state.endX > 0 && state.endX < ARENA_WIDTH && state.endY > 0 && state.endY < ARENA_HEIGHT;
        rig.contact.position.set(state.endX, state.endY); rig.contact.scale.set(.22 * Math.sqrt(width / 6));
        rig.contact.alpha = .6 + .1 * Math.sin(c.displayMotion / 10);
      }
    }
  }
  reset() { for (const rig of this.rigs) { rig.root.visible = false; rig.beam.visible = rig.contact.visible = false; for (const trail of rig.trails) trail.body.visible = false; } }
}
