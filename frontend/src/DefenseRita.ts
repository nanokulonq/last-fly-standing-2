import { Container, Graphics, Sprite, type Texture } from 'pixi.js';
import type { DefenseArt } from './DefenseArt';
import type { Point } from './defense';

// Original 260 × 320 canvas and pivots. A full leg cycle takes 1.3 s at 120 units/s.
export function ritaWalk(root: Container, art: DefenseArt['rita']) {
  root.pivot.set(130, 157);
  root.scale.set(.4);
  const part = (texture: Texture, x: number, y: number) => {
    const sprite = root.addChild(new Sprite(texture));
    sprite.pivot.set(x, y);
    sprite.position.set(x, y);
    return sprite;
  };
  const left = part(art.legleft, 105, 232), right = part(art.legright, 156, 232);
  part(art.torso, 0, 0);
  const wingL = part(art.wingl, 92, 144), wingR = part(art.wingr, 168, 144);
  part(art.details, 0, 0);
  const head = part(art.headwalk, 130, 123);
  const mouth = head.addChild(new Graphics());
  mouth.ellipse(0, 0, 12, 9).fill(0x581e29).stroke({ width: 2, color: 0xbb615e });
  mouth.ellipse(0, 5, 7, 3).fill(0xff9889);
  mouth.position.set(131, 104);
  return (distance: number, moving: boolean, time: number, effects: { screamUntil?: number }, tick: number) => {
    const phase = distance * Math.PI * 2 / 156;
    const swing = moving ? -Math.cos(phase) : 0;
    const lift = moving ? Math.sin(phase) : 0;
    left.rotation = swing * Math.PI / 10;
    right.rotation = -left.rotation;
    left.y = 232 - 7 * Math.max(0, -lift);
    right.y = 232 - 7 * Math.max(0, lift);
    root.y = -6 * lift * lift * root.scale.y;
    const shouting = (effects.screamUntil ?? 0) - tick > 13 * 60;
    mouth.visible = shouting;
    mouth.scale.y = 1 + .19 * Math.sin(time * 32);
    head.rotation = moving ? -Math.cos(phase * 2) * Math.PI / 60 : 0;
    head.y = shouting ? 116 + 3 * Math.sin(time * 33) : 123;
    wingL.rotation = shouting ? 1.15 : left.rotation / 2;
    wingR.rotation = shouting ? -1.15 : wingL.rotation;
  };
}

export function scream(g: Graphics, x: number, y: number, remaining: number) {
  const age = 900 - remaining;
  const alpha = Math.min(1, remaining / 24);
  // The gold guard lasts the full buff. Sound waves only accompany the opening cry.
  for (const side of [-1, 1]) {
    const a = side === 1 ? 0 : Math.PI;
    g.moveTo(x + 97 * Math.cos(a - .68), y + 97 * Math.sin(a - .68))
      .arc(x, y, 97, a - .68, a + .68).stroke({ color: 0xff8a30, width: 12, alpha: alpha * .7 });
    g.moveTo(x + 97 * Math.cos(a - .68), y + 97 * Math.sin(a - .68))
      .arc(x, y, 97, a - .68, a + .68).stroke({ color: 0xffef99, width: 4, alpha });
    if (age >= 120) continue;
    for (let i = 0; i < 3; i++) {
      const progress = (age / 36 + i / 3) % 1;
      const r = 76 + 190 * progress, cy = y - 53;
      g.moveTo(x + r * Math.cos(a - .58), cy + r * Math.sin(a - .58))
        .arc(x, cy, r, a - .58, a + .58)
        .stroke({ color: 0xfff8dc, width: 12 - 7 * progress, alpha: (1 - progress) * Math.min(1, (120 - age) / 12) });
    }
  }
}

export function beerPuddle(g: Graphics, { x, y }: Point, radius: number, age: number, remaining: number) {
  const alpha = Math.min(1, remaining / 24);
  g.circle(x, y, radius).fill({ color: 0xcd650b, alpha: .56 * alpha })
    .stroke({ color: 0xffc241, width: 9, alpha });
  if (age < 26) g.circle(x, y, radius * Math.sqrt(age / 26))
    .stroke({ color: 0xfff4c6, width: 18, alpha: 1 - age / 26 });
  for (let i = 0; i < 24; i++) {
    const a = i * 2.4, r = radius * (i < 12 ? .95 : Math.sqrt((i - 11) / 16));
    const px = x + r * Math.cos(a), py = y + r * Math.sin(a);
    const size = 14 + 5 * Math.sin(a + age * .07);
    if (i < 12) g.circle(px, py, size).circle(px + 17, py + 7, 10).circle(px - 13, py - 9, 8)
      .fill({ color: 0xfff7dc, alpha: alpha * .9 });
    else g.circle(px, py, size).stroke({ color: 0xffea9a, width: 4, alpha: alpha * .85 });
  }
}
