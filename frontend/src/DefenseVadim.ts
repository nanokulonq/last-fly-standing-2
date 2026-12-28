import { Container, Graphics, Sprite, type Texture } from 'pixi.js';
import type { DefenseArt } from './DefenseArt';

// Pivots from the supplied Red Atlas SVG. One cycle takes 0.95 s at 120 units/s.
export function vadimWalk(root: Container, art: DefenseArt['vadim']) {
  const radians = Math.PI / 180;
  root.pivot.set(210, 192);
  root.scale.set(.29);
  const pair = (parent: Container, texture: Texture, x: number, y: number, px: number, py: number) =>
    [1, -1].map(side => {
      const sprite = parent.addChild(new Sprite(texture));
      sprite.position.set(side === 1 ? x : 420 - x, y);
      sprite.pivot.set(px, py);
      sprite.scale.x = side;
      return sprite;
    });
  const legs = pair(root, art.leg, 157, 292, 50, 17);
  const body = root.addChild(new Container());
  body.pivot.set(210, 290);
  const upper = pair(body, art.upper, 111, 155, 100, 169);
  const lower = pair(body, art.lower, 111, 211, 62, 30);
  body.addChild(new Sprite(art.torso)).position.set(74, 105);
  const head = body.addChild(new Sprite(art.head));
  head.pivot.set(107, 130);
  head.position.set(210, 190);
  return (distance: number, moving: boolean) => {
    const phase = distance * Math.PI * 2 / 114;
    const swing = moving ? Math.sin(phase) : 0, lift = moving ? Math.cos(phase) : 0;
    for (let i = 0; i < 2; i++) {
      const side = i ? -1 : 1, step = side * swing;
      legs[i].position.set(210 - 53 * side + 5 * step, 292 - 14 * Math.max(0, side * lift) - 5 * step);
      legs[i].rotation = -10 * step * radians;
      legs[i].scale.y = 1 + .065 * step;
      upper[i].rotation = (5 * side + 9 * swing) * radians;
      lower[i].rotation = -10 * swing * radians;
    }
    body.position.set(210, 290 - 5 * Math.abs(swing));
    body.rotation = 2.7 * swing * radians;
    head.rotation = -1.6 * swing * radians;
  };
}

export function quadcopter(root: Container) {
  const frame = root.addChild(new Graphics());
  const blades: Graphics[] = [];
  for (const x of [-39, 39]) for (const y of [-27, 27]) {
    frame.moveTo(0, 0).lineTo(x, y).stroke({ width: 13, color: 0x201e2d });
    frame.circle(x, y, 23).fill({ color: 0x91e7ff, alpha: .36 }).stroke({ width: 4, color: 0x252535 });
    const rotor = root.addChild(new Graphics());
    rotor.position.set(x, y);
    rotor.roundRect(-21, -4, 42, 8, 4).fill(0xfff5dc);
    rotor.circle(0, 0, 7).fill(0x282736).circle(0, 0, 4).fill(y < 0 ? 0x68ffec : 0xff5d46);
    blades.push(rotor);
  }
  frame.roundRect(-25, -24, 50, 48, 14).fill(0xec4737).stroke({ width: 5, color: 0x261d2a });
  frame.roundRect(-14, -15, 28, 8, 4).fill(0xffad59);
  frame.circle(0, 6, 12).fill(0x231e29).circle(0, 6, 7).fill(0x76ecff).circle(-2, 4, 3).fill(0xffffff);
  return (_distance: number, _moving: boolean, time: number) => {
    root.y = Math.sin(time * 6) * 4;
    root.rotation = .1 * Math.sin(time * 4);
    for (let i = 0; i < 4; i++) blades[i].rotation = (i === 0 || i === 3 ? 1 : -1) * time * 29;
  };
}

export function vadimEgg(g: Graphics, x: number, y: number, time: number) {
  g.ellipse(x, y + 34, 36, 10).fill({ color: 0x19121b, alpha: .55 });
  const wobble = 5 * Math.sin(time * 11);
  g.moveTo(x, y + 36).bezierCurveTo(x - 64, y + 36, x - 27 + wobble, y - 45, x + wobble, y - 45)
    .bezierCurveTo(x + 27 + wobble, y - 45, x + 64, y + 36, x, y + 36)
    .fill(0xffe6be).stroke({ color: 0x432932, width: 5 });
  g.circle(x + wobble, y - 22, 9).circle(x - 17, y + 5, 10).circle(x + 13, y + 15, 8).fill(0xd84437);
  g.ellipse(x - 12 + wobble, y - 21, 4, 8).fill(0xfffdf5);
}
