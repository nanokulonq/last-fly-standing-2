import { Container, Graphics, Sprite, type Texture } from 'pixi.js';
import { DIMA_BOSS, YAROSLAV_BOSS } from './protocol.mjs';
import type { ViewFrame } from './views/types';

/** Rig part textures drawn in the shared character frame of the supplied Dima walk cycle. */
export type WalkerParts = { leg: Texture; arm: Texture; torso: Texture; head: Texture };
/** SVG viewBox origin and width of each part in character units (see public/assets/kirill/*-leg|arm|torso|head.svg). */
const VIEW = { leg: [-26, -7, 46], arm: [-23, -6, 37], torso: [102, 108, 96], head: [90, 8, 124] } as const;
/** The character spans roughly y 8–306; scale it to Kirill's body height and center it on the boss position. */
const RIG_SCALE = .66, CENTER_X = 150, CENTER_Y = 160;
/** Walk cycle period at the reference speed, and the idle breathing period, in seconds. */
const WALK_PERIOD = .85, IDLE_PERIOD = 2, REFERENCE_SPEED = 330;
const DEG = Math.PI / 180;
const clamp = (t: number) => Math.max(0, Math.min(1, t));

function part(texture: Texture, [x, y, width]: readonly [number, number, number]) {
  const sprite = new Sprite(texture);
  sprite.position.set(x, y);
  sprite.scale.set(width / texture.width);
  return sprite;
}

/**
 * Front-facing walker: legs swing and lift, arms counter-swing, the upper body bobs and the head sways,
 * following the supplied walk cycle; standing still breathes instead.
 */
export class WalkerRig {
  readonly root = new Container();
  private readonly outline = this.root.addChild(new Graphics());
  private readonly figure = this.root.addChild(new Container());
  private readonly legs: Container[];
  private readonly upper = new Container();
  private readonly arms: Container[];
  private readonly head = new Container();
  private phase = 0;
  private idle = 0;
  private weight = 0;
  private speed = 0;
  private lastX = 0;
  private lastY = 0;
  private sampled = false;

  constructor(parts: WalkerParts) {
    this.figure.pivot.set(CENTER_X, CENTER_Y);
    this.legs = [-17, 17].map(side => {
      const leg = new Container();
      leg.addChild(part(parts.leg, VIEW.leg));
      leg.pivot.set(0, 1);
      leg.position.set(CENTER_X + side, 202);
      return this.figure.addChild(leg);
    });
    this.upper.pivot.set(150, 205);
    this.upper.position.set(150, 205);
    this.figure.addChild(this.upper);
    this.arms = [110, 185].map(x => {
      const arm = new Container();
      arm.addChild(part(parts.arm, VIEW.arm));
      arm.position.set(x, 140);
      return arm;
    });
    this.upper.addChild(this.arms[1], part(parts.torso, VIEW.torso), this.arms[0], this.head);
    this.head.pivot.set(150, 123);
    this.head.position.set(150, 123);
    this.head.addChild(part(parts.head, VIEW.head));
  }

  reset() {
    this.phase = this.idle = this.weight = this.speed = 0;
    this.sampled = false;
  }

  /** `throwing` runs 0→1 over a throw: the right arm winds up overhead and snaps forward. */
  update(x: number, y: number, dt: number, facing: number, throwing: number, radiusX: number, radiusY: number) {
    const velocity = this.sampled && dt > 0 ? Math.hypot(x - this.lastX, y - this.lastY) / dt : 0;
    this.lastX = x;
    this.lastY = y;
    this.sampled = true;
    const blend = 1 - Math.exp(-dt / .08);
    this.speed += (velocity - this.speed) * blend;
    this.weight += ((velocity > 1 ? 1 : 0) - this.weight) * blend;
    const rate = Math.max(.5, Math.min(2, this.speed / REFERENCE_SPEED));
    this.phase += dt * rate * Math.PI * 2 / WALK_PERIOD * this.weight;
    this.idle += dt * Math.PI * 2 / IDLE_PERIOD;
    const s = Math.sin(this.phase), c = Math.cos(this.phase);
    const amp = this.weight * Math.max(.6, Math.min(1.65, this.speed / REFERENCE_SPEED));
    this.root.position.set(x, y);
    this.figure.scale.set(facing * RIG_SCALE * radiusX / 51, RIG_SCALE * radiusY / 91);
    for (let i = 0; i < 2; i++) {
      const sign = i === 0 ? 1 : -1, leg = this.legs[i];
      leg.position.set(CENTER_X + (i === 0 ? -17 : 17) + sign * s * 4 * amp, 202 - Math.max(0, sign * c) * 10 * amp);
      leg.rotation = sign * s * 14 * amp * DEG;
    }
    const breathe = .008 * Math.sin(this.idle) * (1 - this.weight);
    this.upper.scale.set(1 + breathe, 1 - breathe);
    this.upper.position.y = 205 - Math.abs(c) * 5 * amp;
    this.arms[0].rotation = -s * 17 * amp * DEG;
    const windup = clamp(throwing / .45), release = clamp((throwing - .45) / .55);
    const swing = s * 17 * amp * DEG;
    this.arms[1].rotation = throwing > 0 && throwing < 1 ? swing * (1 - windup) - 2.4 * windup * (1 - release) + .5 * release * (1 - release) : swing;
    this.head.rotation = s * 1.7 * DEG * this.weight;
    this.outline.clear().ellipse(0, 0, radiusX, radiusY).fill({ color: 0xd98662, alpha: .065 }).stroke({ color: 0xd98662, alpha: .36, width: 2.5 });
  }
}

/** Angel props: the angel, her «Мама» heart and the money bag. */
export type AngelArt = { angel: Texture; heart: Texture; bag: Texture };
/** Cutscene beats as fractions of the configured angel duration. */
export const ANGEL_BEATS = { arrive: .22, heal: .45, bag: .6, leave: .8 } as const;

function ease(t: number) { const x = clamp(t); return x * x * (3 - 2 * x); }
function sprite(texture: Texture, width: number) {
  const view = new Sprite(texture);
  view.anchor.set(.5);
  view.scale.set(width / texture.width);
  return view;
}

/**
 * The angel descends above Kirill, her heart pulses while his health refills, she hands him the money bag
 * and both fly away. Positions are relative to Kirill; `rise` lifts Kirill with her.
 */
export class AngelScene {
  readonly root = new Container();
  private readonly glow = this.root.addChild(new Graphics());
  private readonly angel: Sprite;
  private readonly heart: Sprite;
  private readonly bag: Sprite;
  /** Kirill's vertical offset while the angel carries him away. */
  rise = 0;
  /** Whether Kirill holds the money bag. */
  holding = false;

  constructor(art: AngelArt) {
    this.angel = this.root.addChild(sprite(art.angel, 190));
    this.heart = this.root.addChild(sprite(art.heart, 92));
    this.bag = this.root.addChild(sprite(art.bag, 64));
    this.root.visible = false;
  }

  update(progress: number, x: number, y: number, motion: number) {
    const visible = progress >= 0 && progress < ANGEL_BEATS.leave + .02;
    this.root.visible = visible;
    this.root.position.set(x, y);
    this.rise = 0;
    this.holding = false;
    if (!visible) return;
    const { arrive, heal, bag, leave } = ANGEL_BEATS;
    const away = ease((progress - bag) / (leave - bag));
    // Kirill and the angel leave the arena upward together.
    this.rise = -away * Math.max(1400, y + 400);
    const descend = ease(progress / arrive);
    const hover = Math.sin(motion * .08) * 6;
    this.angel.position.set(0, -230 - (1 - descend) * (y + 300) + hover + this.rise);
    this.angel.rotation = Math.sin(motion * .05) * .05;
    const healing = clamp((progress - arrive) / (heal - arrive));
    const pulse = healing > 0 && healing < 1 ? .12 * Math.sin(healing * Math.PI * 6) ** 2 : 0;
    this.heart.position.set(0, this.angel.position.y + 50);
    this.heart.scale.set((92 / this.heart.texture.width) * (1 + pulse + .25 * Math.sin(healing * Math.PI)));
    this.glow.clear();
    if (healing > 0 && healing < 1) {
      for (let i = 0; i < 3; i++) {
        const t = (healing * 3 + i / 3) % 1;
        this.glow.ellipse(0, 0, 60 + 90 * t, 100 + 110 * t).stroke({ color: 0xff7a93, alpha: (1 - t) * .7, width: 5 });
      }
    }
    // The bag travels from the angel's hands to Kirill's, then rises with him.
    const hand = ease((progress - heal) / (bag - heal));
    this.bag.visible = progress >= heal;
    this.holding = progress >= bag;
    const fromY = this.angel.position.y + 60, toY = 24 + this.rise;
    this.bag.position.set(46 * hand, fromY + (toY - fromY) * hand);
    this.bag.rotation = Math.sin(motion * .1) * .08 * (1 - hand);
  }
}

/** Enter-walk for the duo after the angel leaves: from the arena edge to their starting spots. */
export function entrance(progress: number, fromX: number, toX: number) {
  const walk = ease((progress - ANGEL_BEATS.leave) / (1 - ANGEL_BEATS.leave));
  return fromX + (toX - fromX) * walk;
}

/** Use the same displayed center for the rig, hit effects, marks and spectator focus. */
export function kirillBossCoordinate(c: ViewFrame, boss: number, axis: 'x' | 'y') {
  const w = c.world, k = w.kirill;
  let position = axis === 'x' ? c.bossX : c.bossY;
  if (!k) return position;
  let previous = position;
  if (boss === YAROSLAV_BOSS) {
    position = k.car[axis];
    previous = w.previousCar?.[axis] ?? position;
  } else if (boss === DIMA_BOSS) {
    position = axis === 'x' ? k.dimaX : k.dimaY;
    previous = axis === 'x' ? w.previousDimaX : w.previousDimaY;
  }
  return previous + (position - previous) * c.alpha;
}
