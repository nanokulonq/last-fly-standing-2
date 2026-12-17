import { Container, Graphics, Rectangle, Sprite, Texture } from 'pixi.js';
import { elements, type DefenseRoom, type Element } from './defense';
import type { DefenseArt } from './DefenseArt';
import { MentorRig } from './Mentor';
import { AlexanderRig } from './MentorFinale';

type Enemy = NonNullable<DefenseRoom['enemy']>;

// Cut at the trouser seam in source viewBox coordinates. All instances share the same texture views.
export function walkerParts(body: Texture, width: number, height: number, seam: number, hip: number, shirt?: Texture) {
  const scale = body.width / width;
  const crop = (x: number, y: number, w: number, h: number) => new Texture({
    source: body.source, frame: new Rectangle(x * scale, y * scale, w * scale, h * scale),
  });
  return { width, height, seam, hip, shirt, upper: crop(0, 0, width, hip),
    left: crop(0, hip, seam, height - hip), right: crop(seam, hip, width - seam, height - hip) };
}

function walker(root: Container, parts: ReturnType<typeof walkerParts>) {
  const { width, height, seam, hip, shirt } = parts;
  root.scale.set(123 / height);
  root.pivot.set(width / 2, height / 2);
  const legs = [parts.left, parts.right].map((texture, i) => {
    const leg = root.addChild(new Sprite(texture));
    leg.width = i ? width - seam : seam;
    leg.height = height - hip;
    leg.anchor.set(i ? .27 : .73, 0);
    leg.position.set((i ? seam : 0) + leg.anchor.x * leg.width, hip - 1);
    return leg;
  });
  const upper = root.addChild(new Sprite(parts.upper));
  upper.width = width; upper.height = hip;
  if (shirt) {
    const flowers = root.addChild(new Sprite(shirt));
    flowers.width = width; flowers.height = height;
  }
  return (time: number, moving: boolean) => {
    const step = moving ? Math.sin(time * 8) : 0;
    for (let i = 0; i < legs.length; i++) {
      const stride = i ? step : -step;
      legs[i].rotation = .22 * stride;
      legs[i].y = hip - 1 - 8 * Math.max(0, stride);
    }
    root.rotation = step * .055;
    root.y = -4 * Math.abs(step);
  };
}

function character(root: Container, model: Enemy['model'], art: DefenseArt) {
  switch (model) {
    case 'TIMUR': return walker(root, art.timur);
    case 'KIRILL': return walker(root, art.kirill);
    case 'MENTOR': {
      const mentor = root.addChild(new MentorRig(art.mentor));
      const state = { facing: 1 };
      root.scale.set(.6);
      return (time: number, moving: boolean) => mentor.pose(state, time, moving ? 1 : 0);
    }
    case 'ALEXANDER': {
      const craft = root.addChild(new AlexanderRig(art.mentor));
      root.scale.set(.36);
      return (time: number) => craft.pose(time, false);
    }
  }
}

function motes(element: Element) {
  const g = new Graphics(), color = elements[element].color;
  for (const side of [-1, 1]) {
    const x = side * 37, y = side * 18;
    switch (element) {
      case 'FIRE':
        g.poly([x - 9,y + 8, x - 5,y - 6, x,y, x + 3,y - 19, x + 10,y + 6, x,y + 13]).fill(0xff5727);
        g.poly([x - 5,y + 9, x + 1,y - 3, x + 5,y + 9]).fill(0xffec80);
        break;
      case 'ELECTRIC':
        g.moveTo(x + 6,y - 20).lineTo(x - 6,y).lineTo(x + 6,y).lineTo(x - 7,y + 20)
          .stroke({ color, width: 5, join: 'round' });
        break;
      case 'FROST':
        g.poly([x,y - 14, x + 4,y - 4, x + 11,y, x + 4,y + 4, x,y + 14, x - 4,y + 4, x - 11,y, x - 4,y - 4])
          .fill(0xffffff).stroke({ width: 2, color: 0x6fdcff });
        break;
      case 'WATER':
        g.circle(x,y,9).fill({ color, alpha: .6 }).stroke({ color: 0x99efff, width: 2 });
        g.circle(x - 3,y - 3,3).fill(0xddffff);
        break;
    }
    g.circle(x * .8, y - 28, 4).fill(color);
  }
  return g;
}

export class DefenseEnemy extends Container {
  private readonly body = new Container();
  private readonly pose: (time: number, moving: boolean) => void;
  private readonly aura?: Sprite;
  private readonly particles?: Graphics;
  private readonly flames: Sprite;
  private readonly frost: Sprite;
  private readonly stars: Sprite;

  constructor(art: DefenseArt, enemy: Enemy) {
    super();
    this.addChild(new Graphics().ellipse(0, 53, 33, 10).fill({ color: 0x11151d, alpha: .55 }));
    if (enemy.element !== 'NONE') {
      this.aura = this.addChild(new Sprite(art.glow));
      this.aura.anchor.set(.5);
      this.aura.tint = elements[enemy.element].color;
      this.aura.width = 148; this.aura.height = 177;
      this.aura.blendMode = 'add';
    }
    this.pose = character(this.addChild(this.body), enemy.model, art);
    if (enemy.element !== 'NONE') this.particles = this.addChild(motes(enemy.element));
    this.flames = this.addChild(new Sprite(art.burn));
    this.flames.anchor.set(.5, 1);
    this.flames.y = 56;
    this.frost = this.addChild(new Sprite(art.slow));
    this.frost.anchor.set(.5, 1);
    this.frost.scale.set(.86);
    this.frost.y = 57;
    this.stars = this.addChild(new Sprite(art.stun));
    this.stars.anchor.set(.5, 1);
    this.stars.scale.set(.77);
  }

  update(time: number, hit: boolean, arrival: number, attacking: boolean, flash: number,
         burning = false, slowed = false, stunned = false) {
    this.frost.visible = slowed;
    this.stars.visible = stunned;
    if (stunned) {
      this.stars.y = -48 + 5 * Math.sin(time * 16);
      this.stars.rotation = .16 * Math.cos(time * 13);
    }
    this.flames.visible = burning;
    if (burning) this.flames.scale.set(.72 + .04 * Math.sin(time * 16), .75 + .11 * Math.sin(time * 21));
    this.body.y = 0;
    this.pose(time, !attacking && !stunned);
    this.body.tint = hit ? 0xff958b : 0xffffff;
    if (attacking && !stunned) this.body.y -= 9 * flash;
    this.scale.set(Math.min(1, .6 + arrival / 90) * (hit ? .94 : 1));
    if (this.aura && this.particles) {
      this.aura.alpha = hit ? .95 : .49 + .12 * Math.sin(time * 6);
      this.particles.y = 6 * Math.sin(time * 4);
      this.particles.alpha = .76 + .23 * Math.cos(time * 7);
    }
  }
}
