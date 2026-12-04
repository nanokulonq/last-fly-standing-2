import { t } from './i18n.mjs';
import { ARENA_WIDTH, ARENA_HEIGHT } from './arenaGeometry.mjs';
import { Assets, Container, Graphics, Sprite, Text, type Texture } from 'pixi.js';
import { BrunoPhase, isBrunoActive } from './protocol.mjs';
import type { BrunoState, world } from './store';
import { sharedLoad } from './sharedLoad.mjs';

const SIZE = 180, EYE_X = 68 * SIZE / 512, EYE_Y = -43 * SIZE / 512;
const WARNING_RED = 0xff625c, BEAM_CORE = 0xffe0dc;
export const brunoTexture = sharedLoad(() => Assets.load<Texture>('/assets/bruno_blue_gem.svg'));

export class Bruno extends Container {
  private readonly beams = new Graphics();
  private readonly sprite: Sprite;
  private readonly lockLabel = new Text({ text: t('LOCKED'), style: { fontFamily: 'system-ui', fontSize: 17, fontWeight: 'bold', fill: WARNING_RED, stroke: { color: 0x160e0a, width: 4 } } });

  constructor(texture: Texture) {
    super();
    this.eventMode = 'none';
    this.sprite = new Sprite(texture);
    this.sprite.anchor.set(.5);
    this.sprite.width = this.sprite.height = SIZE;
    this.lockLabel.anchor.set(.5);
    this.addChild(this.sprite, this.beams, this.lockLabel);
    this.visible = false;
  }

  update(current: BrunoState, previous: BrunoState, alpha: number, target?: { x: number; y: number }, flashing = false, spin?: typeof world.timurAttacks.spin, previousSpin?: typeof world.timurAttacks.spin) {
    this.visible = isBrunoActive(current.phase) || current.phase === BrunoPhase.reviving;
    this.beams.clear();
    this.lockLabel.visible = false;
    if (!this.visible) return;
    const x = isBrunoActive(previous.phase) ? previous.x + (current.x - previous.x) * alpha : current.x;
    const y = isBrunoActive(previous.phase) ? previous.y + (current.y - previous.y) * alpha : current.y;
    const eyeY = y + EYE_Y;
    this.sprite.position.set(x, y);
    this.sprite.tint = flashing ? 0xafdcff : 0xffffff;
    if (current.phase === BrunoPhase.warning) {
      const opacity = current.locked ? 1 : .45 + .5 * Math.pow(Math.sin(current.time * Math.PI * 6), 2);
      for (const eye of [x - EYE_X, x + EYE_X])
        this.beams.circle(eye, eyeY, 13).fill({ color: WARNING_RED, alpha: opacity * .45 });
      const mx = current.locked ? current.strikeX : target?.x ?? current.strikeX;
      const my = current.locked ? current.strikeY : target?.y ?? current.strikeY;
      this.beams.circle(mx, my, 35).fill({ color: WARNING_RED, alpha: opacity * .1 }).stroke({ color: WARNING_RED, width: current.locked ? 4 : 3, alpha: opacity });
      for (const [dx, dy] of [[-1, 0], [1, 0], [0, -1], [0, 1]])
        this.beams.moveTo(mx + dx * 26, my + dy * 26).lineTo(mx + dx * 45, my + dy * 45).stroke({ color: WARNING_RED, width: 3, alpha: opacity });
      if (current.locked) {
        this.lockLabel.visible = true;
        this.lockLabel.text = t('LOCKED');
        this.lockLabel.position.set(mx, my < 135 ? my + 56 : my - 105);
      }
    } else if (current.phase === BrunoPhase.firing) {
      const blend = previous.phase === current.phase ? alpha : 1;
      this.beam(x - EYE_X, eyeY, previous.leftAngle + (current.leftAngle - previous.leftAngle) * blend);
      this.beam(x + EYE_X, eyeY, previous.rightAngle + (current.rightAngle - previous.rightAngle) * blend);
    }
    if (spin?.phase === 1) {
      const opacity = .5 + .5 * Math.sin(spin.time * Math.PI * 12) ** 2;
      this.beams.circle(x, eyeY, 65).stroke({ color: WARNING_RED, width: 4, alpha: opacity });
      for (const eye of [x - EYE_X, x + EYE_X]) this.beams.circle(eye, eyeY, 13).fill({ color: WARNING_RED, alpha: opacity * .45 });
    } else if (spin?.phase === 2) {
      const blend = previousSpin?.phase === 2 ? alpha : 1;
      const before = previousSpin ?? spin;
      this.beam(x - EYE_X, eyeY, before.left + (spin.left - before.left) * blend);
      this.beam(x + EYE_X, eyeY, before.right + (spin.right - before.right) * blend);
    }
  }

  private beam(x: number, eyeY: number, angle: number) {
    const dx = Math.cos(angle), dy = Math.sin(angle);
    const length = Math.min(Math.abs(((dx < 0 ? 0 : ARENA_WIDTH) - x) / dx), Math.abs(((dy < 0 ? 0 : ARENA_HEIGHT) - eyeY) / dy));
    const endX = x + length * dx, endY = eyeY + length * dy;
    this.beams.moveTo(x, eyeY).lineTo(endX, endY).stroke({ color: 0xff2028, width: 26, alpha: .25 });
    this.beams.moveTo(x, eyeY).lineTo(endX, endY).stroke({ color: 0xff3a35, width: 12 });
    this.beams.moveTo(x, eyeY).lineTo(endX, endY).stroke({ color: BEAM_CORE, width: 4 });
    this.beams.circle(x, eyeY, 5).fill(BEAM_CORE);
  }
}
