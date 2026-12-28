import { Container, Graphics, Sprite } from 'pixi.js';
import type { DefenseArt } from './DefenseArt';

const degree = Math.PI / 180;
export const flightTilt = 8 * degree;

// Keep the pivots in the original 640 × 600 drawing, including the knot and neckline.
export function zhabychFlight(root: Container, art: DefenseArt['zhabych']) {
  root.scale.set(.21);
  root.pivot.set(320, 340);
  const puffs = Array.from({ length: 11 }, () =>
    root.addChild(new Graphics().ellipse(0, 0, 24, 16).fill(0xfff9ef)));
  const cloud = root.addChild(new Sprite(art.cloud));
  cloud.pivot.set(275, 120);
  cloud.position.set(320, 510);
  root.addChild(new Sprite(art.body)).position.set(10, 150);
  const tail = root.addChild(new Sprite(art.tail));
  tail.pivot.set(26, 27);
  tail.position.set(326, 377);
  const head = root.addChild(new Sprite(art.head));
  head.pivot.set(110, 210);
  head.position.set(320, 210);
  return (_distance: number, _moving: boolean, time: number) => {
    const tilt = root.rotation, drift = tilt / flightTilt;
    const hover = Math.sin(time * 2.7);
    root.y = (hover * 11 + Math.sin(time * 5.4) * 1.5) * root.scale.y;
    cloud.y = 510 + Math.sin(time * 3.1 + 1) * 4;
    cloud.scale.x = 1 + .018 * Math.sin(time * 3.1);
    head.rotation = hover * 1.2 * degree - tilt * .18;
    tail.rotation = Math.sin(time * 5) * 5 * degree - tilt * 1.6;
    for (let i = 0; i < puffs.length; i++) {
      const puff = puffs[i], phase = (time * .9 + i / puffs.length) % 1;
      puff.x = 320 - drift * (160 + phase * 300) + (1 - Math.abs(drift)) * Math.sin(i * 4.2) * 195;
      puff.y = 520 + Math.sin(i * 2.1) * 22 + phase * 80;
      puff.scale.set(.3 + phase);
      puff.alpha = (1 - phase) * (.28 + Math.abs(drift) * .4);
    }
  };
}

export function goldenBeam(g: Graphics, x: number, y: number, remaining: number) {
  const gold = 0xffc326;
  if (remaining > 0) {
    const pulse = .5 + .5 * Math.sin(remaining * .15);
    g.circle(x, y, 61).fill({ color: gold, alpha: .09 + .1 * pulse })
      .stroke({ color: gold, width: 5 });
    g.circle(x, y, 68).stroke({ color: 0xffec8c, width: 2, alpha: .5 + .5 * pulse });
    const angle = -Math.PI / 2;
    g.moveTo(x, y - 61).arc(x, y, 61, angle, angle + Math.PI * 2 * remaining / 300)
      .stroke({ color: 0xfff9c0, width: 6 });
    for (let i = 0; i < 4; i++) {
      const a = i * Math.PI / 2 + remaining * .015;
      const cx = x + Math.cos(a) * 61, cy = y + Math.sin(a) * 61;
      g.poly([cx, cy - 11, cx + 7, cy, cx, cy + 11, cx - 7, cy]).fill(0xfffaeb).stroke({ color: gold, width: 3 });
    }
  } else if (remaining > -42) {
    const age = -remaining / 42, fade = 1 - age;
    for (const width of [88, 52, 23]) {
      const r = width * fade;
      g.poly([x - r, 0, x + r, 0, x + r * .65, y, x - r * .65, y])
        .fill({ color: width === 23 ? 0xfffef0 : gold, alpha: fade * 23 / width });
    }
    g.circle(x, y, 60 * fade).fill({ color: 0xffffe7, alpha: fade });
    g.circle(x, y, 55 + age * 68).stroke({ color: 0xffe994, width: 10 * fade, alpha: fade });
  }
}
