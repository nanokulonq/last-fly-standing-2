import { Container, Graphics, Rectangle, Sprite, Texture } from 'pixi.js';
import { elements, type DefenseRoom, type EnemyArt, type Element } from './defense';
import type { DefenseArt } from './DefenseArt';
import { VladArm } from './VladArm';
import { MentorRig } from './Mentor';
import { AlexanderRig } from './MentorFinale';
import { WalkerFigure } from './KirillDuo';
import { YaroslavCar } from './Yaroslav';
import { quadcopter, vadimWalk } from './DefenseVadim';
import { ritaWalk } from './DefenseRita';
import { chepukhWalk } from './DefenseChepukh';
import { ilyaWalk } from './DefenseIlya';
import { zhabychFlight } from './DefenseZhabych';
import { yuraWalk } from './DefenseYura';
import { saidWalk } from './DefenseSaid';
import type { DefenseWalk } from './defenseWalk.mjs';

type Effects = Pick<DefenseRoom['frame']['enemies'][number],
  'burning' | 'slowed' | 'frozen' | 'stunned' | 'reviveAt' | 'driving' | 'bottleUntil' | 'dashUntil' | 'screamUntil' | 'knives' | 'merc' | 'born' | 'unarmored'>;

// Cut at the trouser seam in source viewBox coordinates. All instances share the same texture views.
export function walkerParts(body: Texture, width: number, height: number, seam: number, hip: number, shirt?: Texture) {
  const scale = body.width / width;
  const crop = (x: number, y: number, w: number, h: number) => new Texture({
    source: body.source, frame: new Rectangle(x * scale, y * scale, w * scale, h * scale),
  });
  return { width, height, seam, hip, shirt, upper: crop(0, 0, width, hip),
    left: crop(0, hip, seam, height - hip), right: crop(seam, hip, width - seam, height - hip) };
}

// In local coordinates the planted foot travels left. Lift it only on the return to the right.
function gait(root: Container, legs: Container[], stride: number, swing: number, lift: number,
              arms?: Container[], head?: Container, hair?: Container) {
  const hip = legs[0].y;
  return (distance: number, moving: boolean) => {
    const phase = distance * Math.PI * 2 / stride;
    const step = moving ? Math.sin(phase) : 0, raise = moving ? -Math.cos(phase) : 0;
    for (let i = 0; i < 2; i++) {
      const side = i ? -1 : 1;
      legs[i].rotation = side * step * swing;
      legs[i].y = hip - lift * Math.max(0, side * raise);
      if (arms) arms[i].rotation = -side * step * .27;
    }
    if (head) head.rotation = -.052 * step;
    if (hair) hair.rotation = moving ? .055 * Math.sin(phase - .55) : 0;
    root.rotation = .032 * step;
    root.y = -2.5 * raise * raise;
  };
}

function walker(root: Container, parts: ReturnType<typeof walkerParts>, suitArm?: Texture) {
  const { width, height, seam, hip, shirt } = parts;
  root.scale.set(123 / height);
  root.pivot.set(width / 2, height / 2);
  const legs = [parts.left, parts.right].map((texture, i) => {
    const leg = root.addChild(new Sprite(texture));
    leg.width = i ? width - seam : seam;
    leg.height = height - hip;
    leg.anchor.set(i ? .27 : .73, 0);
    leg.position.set((i ? seam : 0) + leg.anchor.x * leg.width, hip - (suitArm ? 3 : 1));
    return leg;
  });
  const upper = root.addChild(new Sprite(parts.upper));
  upper.width = width; upper.height = hip;
  if (shirt && suitArm) {
    // Classic's dark suit leaves the book arm separate. Swing it opposite the right leg.
    const arm = root.addChild(new Sprite(suitArm));
    arm.width = 29; arm.height = 53;
    arm.anchor.set(9 / 29, 10 / 53);
    arm.position.set(88, 93);
    const flowers = root.addChild(new Sprite(shirt));
    flowers.width = width; flowers.height = height;
    const step = gait(root, legs, 68, .3, 6);
    return (distance: number, moving: boolean, _time: number, effects: Effects) => {
      flowers.visible = !effects.reviveAt && effects.merc !== 'CHARMER';
      arm.visible = !flowers.visible;
      step(distance, moving);
      arm.rotation = -legs[1].rotation * .78;
    };
  }
  return gait(root, legs, 58, .33, (height - hip) * .17);
}

function limb(parent: Container, texture: Texture, x: number, y: number) {
  const part = parent.addChild(new Sprite(texture));
  part.pivot.set(x, y);
  part.position.set(x, y);
  return part;
}

function nikonFlight(root: Container, art: DefenseArt['nikon']) {
  const degrees = Math.PI / 180;
  root.scale.set(.36);
  root.pivot.set(190, 169);
  const body = root.addChild(new Container());
  body.pivot.set(190, 272);
  const part = (texture: Texture, x: number, y: number, px: number, py: number, angle = 0) => {
    const sprite = body.addChild(new Sprite(texture));
    sprite.pivot.set(px, py);
    sprite.position.set(x, y);
    sprite.rotation = angle * degrees;
    return sprite;
  };
  const left = part(art.wing, 136.5, 199, 105, 80), right = part(art.wing, 243.5, 199, 105, 80);
  part(art.legback, 215, 274, 27, 13, -9);
  part(art.legfront, 163, 274, 49, 13, 9);
  part(art.armback, 259, 190, 19, 20, -7);
  part(art.torso, 190, 272, 93, 110);
  const head = part(art.head, 190, 179, 88, 178);
  part(art.armfront, 119, 190, 49, 21, 7);
  return (_distance: number, _moving: boolean, time: number) => {
    const flap = Math.sin(time * 8.5 * Math.PI * 2), hover = Math.sin(time * 4);
    const sway = Math.sin(time * 3.3) * 3.5;
    left.scale.set(.6 - .4 * flap, 1 + .045 * flap);
    right.scale.set(-left.scale.x, left.scale.y);
    left.rotation = (-4 + 16 * flap) * degrees;
    right.rotation = -left.rotation;
    body.position.set(190 + Math.sin(time * 2) * 4, 272 - 23 - 6 * hover);
    body.rotation = sway * degrees;
    body.scale.y = 1 + .008 * hover;
    head.rotation = (-.6 * sway + .8 * hover) * degrees;
    head.texture = time % 4.1 > 3.97 ? art['head-blink'] : art.head;
  };
}

function combine(root: Container, art: DefenseArt) {
  root.pivot.set(160, 160);
  root.scale.set(.36);
  root.addChild(new Sprite(art.vlad.combine));
  // Fit moving slats between the gold supports on the Classic header.
  const slats = [0, 1, 2].map(() => {
    const bar = root.addChild(new Graphics());
    for (const x of [69, 117, 167, 217]) bar.rect(x, -3, 34, 6);
    return bar.fill(0xffedb5);
  });
  const teeth = root.addChild(new Graphics());
  for (let x = 43; x < 290; x += 20) teeth.poly([x - 8, 24, x, 11, x + 8, 24]);
  teeth.fill(0xfff4d0).stroke({ color: 0x43333a, width: 2 });
  const beacon = root.addChild(new Sprite(art.glow));
  beacon.anchor.set(.5);
  beacon.position.set(160, 156);
  beacon.tint = 0xffb025;
  beacon.blendMode = 'add';
  return (distance: number, _moving: boolean, time: number) => {
    teeth.x = 6 * Math.sin(distance * .32);
    for (let i = 0; i < slats.length; i++) {
      const angle = distance * .085 + i * Math.PI * 2 / 3;
      slats[i].y = 50 + 14 * Math.sin(angle);
      slats[i].scale.y = Math.max(0, Math.cos(angle));
    }
    beacon.scale.set(.32 + .22 * Math.cos(time * 9));
  };
}

function dimaDrink(root: Container, actor: WalkerFigure, texture: Texture, step: ReturnType<typeof gait>) {
  const streaks = root.addChildAt(new Graphics(), 0);
  streaks.poly([-204, -45, -60, -55, -60, -35]).poly([-244, 4, -40, -7, -40, 15])
    .poly([-174, 53, -56, 44, -56, 62]).fill(0xffe270);
  const arm = actor.arms[1];
  // Follow the rear arm, but draw the neck of the bottle in front of the face.
  const grip = actor.upper.addChild(new Container());
  grip.position.copyFrom(arm.position);
  const bottle = grip.addChild(new Sprite(texture));
  bottle.anchor.set(.5, .76);
  bottle.position.set(-3, 72);
  bottle.width = 57;
  bottle.height = 114;
  return (distance: number, moving: boolean, time: number, effects: Effects, tick: number) => {
    step(distance, moving);
    const remaining = (effects.bottleUntil ?? 0) - tick;
    streaks.visible = remaining > 0;
    const age = 180 - remaining;
    grip.visible = age >= 0 && age < 60;
    if (!streaks.visible) return;
    streaks.x = 18 * Math.sin(time * 23);
    streaks.alpha = Math.min(.95, remaining / 20);
    if (!grip.visible) return;
    const lift = Math.min(1, age / 14, (60 - age) / 16);
    arm.rotation += (-2.55 - arm.rotation) * lift;
    grip.rotation = arm.rotation;
    actor.head.rotation -= .18 * lift;
    bottle.rotation = .64 * lift;
    bottle.alpha = Math.min(1, lift * 3);
  };
}

function character(root: Container, model: EnemyArt['model'], art: DefenseArt) {
  switch (model) {
    case 'BUS':
    case 'VAT':
    case 'PARASITE': {
      const sprite = root.addChild(new Sprite(art.mercs[model === 'VAT' ? 'vat' : model === 'BUS' ? 'bus' : 'parasite']));
      sprite.anchor.set(.5);
      const armor = model === 'BUS' ? root.addChild(new Graphics()) : null;
      if (armor) {
        armor.roundRect(-68, 0, 91, 23, 4).fill(0x7793ab).stroke({ width: 3, color: 0x182338 });
        for (let x = -60; x < 22; x += 22) armor.circle(x, 10, 4).fill(0xe3f6ff);
      }
      return (distance: number, moving: boolean, time: number, effects: Effects) => {
        if (armor) {
          armor.visible = !effects.unarmored;
          root.y = -7 - (moving ? Math.abs(Math.sin(distance / 25)) * 3 : 0);
        } else if (model === 'VAT') {
          sprite.y = Math.sin(time * 5) * 10 - 8;
          sprite.rotation = .14 * Math.sin(time * 4);
        } else {
          sprite.rotation = .2 * Math.sin(time * 13);
          sprite.scale.y = .94 + .1 * Math.sin(time * 16);
        }
      };
    }
    case 'VADIM_UA': return vadimWalk(root, art.vadim);
    case 'RITA': return ritaWalk(root, art.rita);
    case 'NIKON_CHEPUKH': return chepukhWalk(root, art.chepukh);
    case 'ILYA': return ilyaWalk(root, art.ilya);
    case 'YURA': return yuraWalk(root, art.yura);
    case 'NSVI_ZHABYCH': return zhabychFlight(root, art.zhabych);
    case 'SAID': return saidWalk(root, art.said);
    case 'COMBINE': return combine(root, art);
    case 'WATER_TIMUR':
    case 'TIMUR': return walker(root, art.timur);
    case 'NIKON': return nikonFlight(root, art.nikon);
    case 'KIRILL': return walker(root, art.kirill, art.arm);
    case 'YARIK': {
      const figure = root.addChild(new Container());
      const step = walker(figure, art.yarik);
      const car = root.addChild(new YaroslavCar(art.car));
      car.scale.set(.72);
      car.pivot.y = -36;
      return (distance: number, moving: boolean, time: number, effects: Effects) => {
        figure.visible = !effects.driving;
        car.visible = !!effects.driving;
        if (car.visible) car.pose(distance / car.scale.x, moving ? .65 * Math.sin(distance * .05) : 0);
        else step(distance, moving, time, effects);
      };
    }
    case 'ANDREY':
    case 'DIMA': {
      const actor = new WalkerFigure(model === 'DIMA' ? art.dima : art.andrey);
      root.addChild(actor.figure);
      root.scale.set(.4);
      const step = gait(root, actor.legs, 68, .36, 12, actor.arms, actor.head);
      return model === 'DIMA' ? dimaDrink(root, actor, art.bottle, step) : step;
    }
    case 'ARTHUR': {
      const a = art.arthur;
      root.pivot.set(180, 164);
      root.scale.set(.4);
      // These SVGs are cropped to each part. Place local pivots on the original canvas.
      const part = (texture: Texture, x: number, y: number, px: number, py: number) => {
        const sprite = limb(root, texture, px, py);
        sprite.position.set(x + px, y + py);
        return sprite;
      };
      const back = part(a.legback, 176, 210, 21, 9), front = part(a.legfront, 105, 208, 56, 11);
      const arm = part(a.armback, 211, 135, 18, 18);
      part(a.torso, 114, 119, 66, 99);
      const head = part(a.head, 106, 10, 74, 133), hand = part(a.armfront, 79, 135, 51, 19);
      const step = gait(root, [front, back], 66, .26, 10, [hand, arm], head);
      return (distance: number, moving: boolean, time: number) => {
        step(distance, moving);
        head.texture = time % 4.6 > 4.46 ? a['head-blink'] : a.head;
      };
    }
    case 'BRUNO': {
      const gem = root.addChild(new Sprite(art.bruno));
      gem.anchor.set(.5);
      gem.width = gem.height = 140;
      return (_distance: number, _moving: boolean, time: number) => { root.y = Math.sin(time * 4) * 4; };
    }
    case 'RAGING_VLAD':
    case 'VLAD': {
      const v = art.vlad;
      root.pivot.set(180, 155);
      root.scale.set(.4);
      const back = limb(root, v.legback, 193, 195), front = limb(root, v.legfront, 165, 195);
      const arm = limb(root, v.armback, 207, 125);
      root.addChild(new Sprite(v.torso));
      const head = limb(root, v.mhead, 177, 107);
      if (model === 'RAGING_VLAD') {
        const sword = root.addChild(new VladArm(v['arm-upper'], v['arm-forearm'], v.sword));
        sword.pivot.set(140, 126);
        sword.position.set(140, 126);
        sword.weapon(0, 0, 1, 1, 1, 1, 1, 94, .4);
        const step = gait(root, [front, back], 158, .42, 16, undefined, head);
        return (distance: number, moving: boolean) => {
          step(distance, moving);
          arm.rotation = -.24 + front.rotation * .74;
          sword.rotation = .27 - front.rotation * .24;
        };
      }
      const wrench = limb(root, v.armfront, 140, 126);
      return gait(root, [front, back], 74, .37, 13, [wrench, arm], head);
    }
    case 'GOTH': {
      const g = art.goth;
      root.pivot.set(125, 195);
      root.scale.set(.32);
      const hair = limb(root, g.hairBack, 125, 86);
      const back = limb(root, g.legBack, 140, 254), front = limb(root, g.legFront, 109, 254);
      const arm = limb(root, g.armBack, 157, 179);
      root.addChild(new Sprite(g.torso));
      const hand = limb(root, g.armFront, 92, 179), head = root.addChild(new Container());
      head.pivot.set(125, 160);
      head.position.set(125, 160);
      head.addChild(new Sprite(g.head), new Sprite(g.eyes));
      return gait(root, [front, back], 65, .35, 15, [hand, arm], head, hair);
    }
    case 'GREEDY_MENTOR':
    case 'MENTOR': {
      const mentor = root.addChild(new MentorRig(art.mentor));
      const state = { facing: 1 };
      root.scale.set(.6);
      return (distance: number, moving: boolean) => mentor.pose(state, distance * .94 / 72, moving ? 1 : 0);
    }
    case 'FROST_ALEXANDER':
    case 'ALEXANDER': {
      const craft = root.addChild(new AlexanderRig(art.mentor));
      root.scale.set(.36);
      return (_distance: number, _moving: boolean, time: number) => craft.pose(time, false);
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
  private readonly pose: (distance: number, moving: boolean, time: number, effects: Effects, tick: number) => void;
  private readonly walking: boolean;
  private readonly aura?: Sprite;
  private readonly particles?: Graphics;
  private readonly flames: Sprite;
  private readonly frost: Sprite;
  private readonly stars: Sprite;

  constructor(art: DefenseArt, enemy: EnemyArt, drone = false) {
    super();
    const vehicle = enemy.model === 'COMBINE';
    const shadow = this.addChild(new Graphics());
    if (vehicle) shadow.circle(0, 6, 48);
    else shadow.ellipse(0, 53, 33, 10);
    shadow.fill({ color: 0x11151d, alpha: .55 });
    if (enemy.element !== 'NONE') {
      this.aura = this.addChild(new Sprite(art.glow));
      this.aura.anchor.set(.5);
      this.aura.tint = elements[enemy.element].color;
      this.aura.width = 148; this.aura.height = 177;
      this.aura.blendMode = 'add';
    }
    this.addChild(this.body);
    this.pose = drone ? quadcopter(this.body) : character(this.body, enemy.model, art);
    this.walking = !vehicle && enemy.model !== 'ALEXANDER' && enemy.model !== 'FROST_ALEXANDER' && enemy.model !== 'NSVI_ZHABYCH';
    if (!vehicle && enemy.element !== 'NONE') this.particles = this.addChild(motes(enemy.element));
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

  update(time: number, walk: Pick<DefenseWalk, 'distance' | 'facing' | 'rotation'>, hit: boolean, arrival: number, attacking: boolean, flash: number,
         effects: Effects = {}, tick = 0) {
    const { burning = false, slowed = false, stunned = false } = effects;
    this.frost.visible = slowed;
    this.stars.visible = stunned;
    if (stunned) {
      this.stars.y = -48 + 5 * Math.sin(time * 16);
      this.stars.rotation = .16 * Math.cos(time * 13);
    }
    this.flames.visible = burning;
    if (burning) this.flames.scale.set(.72 + .04 * Math.sin(time * 16), .75 + .11 * Math.sin(time * 21));
    this.body.y = 0;
    if (this.walking) this.body.scale.x = this.body.scale.y * walk.facing;
    else this.body.rotation = walk.rotation;
    this.pose(walk.distance, !attacking && !stunned && !effects.frozen, time, effects, tick);
    this.body.tint = hit ? 0xff958b : 0xffffff;
    if (attacking && !stunned && !effects.frozen) this.body.y -= 9 * flash;
    this.scale.set(Math.min(1, .6 + arrival / 90) * (hit ? .94 : 1));
    if (this.aura) this.aura.alpha = hit ? .95 : .49 + .12 * Math.sin(time * 6);
    if (this.particles) {
      this.particles.y = 6 * Math.sin(time * 4);
      this.particles.alpha = .76 + .23 * Math.cos(time * 7);
    }
  }
}
