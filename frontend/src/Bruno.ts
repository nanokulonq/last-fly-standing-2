import { Assets, Container, Graphics, Sprite, type Texture } from 'pixi.js';
import { BrunoPhase, BRUNO_Y, isBrunoActive } from './protocol.mjs';
import type { BrunoState } from './store';

const SIZE = 180, EYE_X = 68 * SIZE / 512, EYE_Y = BRUNO_Y - 43 * SIZE / 512;
let cachedTexture: Promise<Texture> | undefined;
export function brunoTexture() {
  return cachedTexture ??= Assets.load<Texture>('/assets/bruno_blue_gem.svg');
}

export class Bruno extends Container {
  private readonly beams = new Graphics();
  private readonly sprite: Sprite;

  constructor(texture: Texture) {
    super();
    this.eventMode = 'none';
    this.sprite = new Sprite(texture);
    this.sprite.anchor.set(.5);
    this.sprite.width = this.sprite.height = SIZE;
    this.addChild(this.sprite, this.beams);
    this.visible = false;
  }

  update(current: BrunoState, previous: BrunoState, alpha: number, target?: { x: number; y: number }, flashing = false) {
    this.visible = isBrunoActive(current.phase);
    this.beams.clear();
    if (!this.visible) return;
    const x = isBrunoActive(previous.phase) ? previous.x + (current.x - previous.x) * alpha : current.x;
    this.sprite.position.set(x, BRUNO_Y);
    this.sprite.tint = flashing ? 0xafdcff : 0xffffff;
    if (current.phase === BrunoPhase.warning) {
      const opacity = .45 + .5 * Math.pow(Math.sin(current.time * Math.PI * 6), 2);
      for (const eye of [x - EYE_X, x + EYE_X])
        this.beams.circle(eye, EYE_Y, 13).fill({ color: 0x7deaff, alpha: opacity * .45 });
      if (target) {
        this.beams.circle(target.x, target.y, 35).stroke({ color: 0x7deaff, width: 3, alpha: opacity });
      }
    } else if (current.phase === BrunoPhase.firing) {
      const blend = previous.phase === current.phase ? alpha : 1;
      this.beam(x - EYE_X, previous.leftAngle + (current.leftAngle - previous.leftAngle) * blend);
      this.beam(x + EYE_X, previous.rightAngle + (current.rightAngle - previous.rightAngle) * blend);
    }
  }

  private beam(x: number, angle: number) {
    const dx = Math.cos(angle), dy = Math.sin(angle);
    const length = Math.min(Math.abs(((dx < 0 ? 0 : 1920) - x) / dx), Math.abs(((dy < 0 ? 0 : 1080) - EYE_Y) / dy));
    const endX = x + length * dx, endY = EYE_Y + length * dy;
    this.beams.moveTo(x, EYE_Y).lineTo(endX, endY).stroke({ color: 0x28b8ff, width: 26, alpha: .22 });
    this.beams.moveTo(x, EYE_Y).lineTo(endX, endY).stroke({ color: 0x57d8ff, width: 12 });
    this.beams.moveTo(x, EYE_Y).lineTo(endX, endY).stroke({ color: 0xe7fcff, width: 4 });
    this.beams.circle(x, EYE_Y, 5).fill(0xe7fcff);
  }
}
