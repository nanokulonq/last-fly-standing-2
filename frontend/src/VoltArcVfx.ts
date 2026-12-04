import { CanvasSource, Container, Rectangle, Sprite, Texture } from 'pixi.js';
import { MAX_PLAYERS } from './protocol.mjs';
import type { ViewFrame } from './views/types';

let cached: ReturnType<typeof bake> | undefined;
/** Eight hand-shaped lightning variants; shared across mounts, never drawn per frame. */
function bake() {
  const canvas = document.createElement('canvas'); canvas.width = 1024; canvas.height = 512;
  const ctx = canvas.getContext('2d')!, source = new CanvasSource({ resource: canvas });
  const bolts: Texture[] = [], loops: Texture[] = [];
  for (let variant = 0; variant < 8; variant++) for (let loop = 0; loop < 2; loop++) {
    const ox = variant % 4 * 256, oy = Math.floor(variant / 4) * 128 + loop * 64;
    ctx.save(); ctx.translate(ox, oy + 32);
    ctx.beginPath();
    if (loop) {
      ctx.moveTo(0, 0);
      for (let j = 1; j <= 32; j++) {
        const a = j / 32 * Math.PI * 2, jitter = Math.sin(j * 8.3 + variant * 2) * 4;
        ctx.lineTo(110 * (1 - Math.cos(a)) + jitter, Math.sin(a) * (22 + jitter));
      }
    } else {
      ctx.moveTo(0, 0);
      for (let j = 1; j < 24; j++) ctx.lineTo(j / 24 * 256, Math.sin(j * 8.3 + variant * 2) * (5 + j % 3 * 3));
      ctx.lineTo(256, 0);
    }
    ctx.lineJoin = 'round';
    for (const [width, color] of [[15, '#ffaa0018'], [8, '#ffd54c55'], [3, '#ffe47d'], [1.2, '#fffcea']] as const) {
      ctx.lineWidth = width; ctx.strokeStyle = color; ctx.stroke();
    }
    ctx.restore();
    (loop ? loops : bolts).push(new Texture({ source, frame: new Rectangle(ox, oy, 256, 64) }));
  }
  return { bolts, loops };
}

/** Fixed actor rigs with three animated strands and a distinct returning current loop. */
export class VoltArcVfx {
  readonly layer = new Container();
  private readonly art = cached ??= bake();
  private readonly rigs = Array.from({ length: MAX_PLAYERS }, () => {
    const root = new Container();
    const strands = Array.from({ length: 3 }, () => {
      const main = new Sprite(this.art.bolts[0]), chain = new Sprite(this.art.bolts[0]);
      main.anchor.set(0, .5); chain.anchor.set(0, .5); root.addChild(main, chain); return { main, chain };
    });
    this.layer.addChild(root); return { root, strands };
  });
  update(c: ViewFrame) {
    this.reset();
    if (c.clearingCombat) return;
    for (let i = 0; i < c.world.arc.length && i < this.rigs.length; i++) {
      const s = c.world.arc[i], rig = this.rigs[i];
      if (s.until <= c.displayMotion) continue;
      rig.root.visible = true;
      const width = c.room.players.find(p => p.id === s.id)?.upgrades?.arcWidth ?? 6;
      for (let j = 0; j < rig.strands.length; j++) {
        const { main, chain } = rig.strands[j], variant = (Math.floor(c.displayMotion / 2) + i * 3 + j * 2) % 8;
        main.visible = chain.visible = j === 0 || s.powered === 1;
        main.texture = this.art.bolts[variant];
        main.position.set(s.x, s.y + (j - 1) * (s.powered ? 2 : 0));
        main.rotation = Math.atan2(s.endY - s.y, s.endX - s.x);
        main.scale.set(Math.hypot(s.endX - s.x, s.endY - s.y) / 256, width / 6 * (s.powered ? 1.35 : .7));
        main.alpha = j === 0 ? 1 : .45;
        chain.visible &&= s.mode > 0;
        chain.texture = s.mode === 2 ? this.art.loops[variant] : this.art.bolts[variant];
        chain.position.set(s.endX, s.endY);
        chain.rotation = s.mode === 2 ? c.displayMotion * .035 : Math.atan2(s.chainY - s.endY, s.chainX - s.endX);
        chain.scale.set(s.mode === 2 ? .5 : Math.hypot(s.chainX - s.endX, s.chainY - s.endY) / 256, s.powered ? 1.2 : .7);
        chain.alpha = s.mode === 2 ? .65 : j === 0 ? 1 : .45;
      }
    }
  }
  reset() { for (const rig of this.rigs) rig.root.visible = false; }
}
