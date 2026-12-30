import { Container, Sprite, type Texture } from 'pixi.js';
import type { DefenseArt } from './DefenseArt';

// Joint positions in the original 320 × 400 SVG. The demo's swing follows distance in TD.
const THIGH = 51, SHIN = 47, CYCLE = 68;
const DASH_TICKS = 18;

export function yuraWalk(root: Container, art: DefenseArt['yura']) {
  root.scale.set(.36);
  root.pivot.set(160, 207);
  const joint = (parent: Container, x: number, y: number) => {
    const node = parent.addChild(new Container());
    node.position.set(x, y);
    return node;
  };
  const part = (parent: Container, texture: Texture, x: number, y: number) => {
    const sprite = parent.addChild(new Sprite(texture));
    sprite.position.set(x, y);
    return sprite;
  };
  const leg = (side: 'far' | 'near', x: number) => {
    const thigh = joint(root, x, 241);
    part(thigh, art[`thigh-${side}`], -30, -14);
    const shin = joint(thigh, 0, THIGH);
    part(shin, art[`shin-${side}`], -18, -10);
    const shoe = part(shin, art.shoe, 0, SHIN);
    shoe.pivot.set(22, 12);
    // Solve for a forward knee and keep the sole level throughout ground contact.
    return (reach: number, height: number, pitch: number) => {
      const length = Math.min(THIGH + SHIN, Math.hypot(reach, height));
      thigh.rotation = Math.atan2(-reach, height) -
        Math.acos((THIGH ** 2 + length ** 2 - SHIN ** 2) / (2 * THIGH * length));
      shin.rotation = Math.PI - Math.acos((THIGH ** 2 + SHIN ** 2 - length ** 2) / (2 * THIGH * SHIN));
      shoe.rotation = pitch - thigh.rotation - shin.rotation;
    };
  };
  const farLeg = leg('far', 178), nearLeg = leg('near', 143);
  const body = joint(root, 158, 235);
  body.pivot.set(158, 235);
  const arm = (side: 'far' | 'near', x: number) => {
    const upper = joint(body, x, 164);
    part(upper, art[`arm-${side}`], -28, -15);
    const fore = part(upper, art[`fore-${side}`], 0, 43);
    fore.pivot.set(17, 13);
    return (swing: number, bend: number) => {
      upper.rotation = swing;
      fore.rotation = -.14 - .3 * Math.max(0, -swing) - bend;
    };
  };
  const farArm = arm('far', 194);
  part(body, art.torso, 108, 124);
  const head = part(body, art.head, 158, 156);
  head.pivot.set(53, 117);
  const nearArm = arm('near', 118);

  return (distance: number, moving: boolean, _time: number, effects: { dashUntil?: number }, tick: number) => {
    const remaining = (effects.dashUntil ?? 0) - tick;
    const dash = remaining > 0 && remaining <= DASH_TICKS && moving;
    const brace = remaining > DASH_TICKS ? Math.min(1, (60 + DASH_TICKS - remaining) / 45) : 0;
    const walking = moving && remaining <= 0;
    const turn = distance * Math.PI * 2 / CYCLE;
    const swing = walking ? Math.sin(turn) : 0, lift = walking ? Math.cos(turn) : 0;
    const bob = walking ? 4 - 7 * lift * lift : 10 * brace;
    root.y = bob * root.scale.y;
    body.rotation = dash ? .45 : .23 * brace + .06 * lift * swing;
    head.rotation = -.55 * body.rotation;
    // Narrow the gap between the hip pivots at the ankles so both steps have a clear silhouette.
    const reach = dash ? -42 : walking ? 9 + 39 * swing : 0;
    const height = 89 - bob;
    farLeg(-reach, height - 19 * Math.max(0, -lift), -.16 * Math.max(0, -lift));
    nearLeg(reach, height - (dash ? 24 : 19 * Math.max(0, lift)), dash ? .52 : -.16 * Math.max(0, lift));
    const pump = dash ? -.88 : .4 * swing + .36 * brace;
    farArm(-pump, dash ? .5 : .6 * brace);
    nearArm(pump, dash ? .9 : .6 * brace);
  };
}
