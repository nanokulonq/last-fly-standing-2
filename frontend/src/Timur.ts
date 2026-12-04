import { Assets, Container, Graphics, Rectangle, Sprite, Text, Texture } from 'pixi.js';
import type { Tongue } from './store';
import { energyTextures } from './EnergyTextures';
import { timurDirtLevel } from './timurCostume.mjs';
import { timurKickPose } from './timurKick.mjs';
import { tongueSample } from './tongueMotion.mjs';
import { BossGait } from './BossGait';
import { ARENA_WIDTH, ARENA_HEIGHT } from './arenaGeometry.mjs';
import { sharedLoad } from './sharedLoad.mjs';

// SVG viewBox (20,-5,100,180), displayed at 1.2x. Keep the mouth and
// quadratic control point in sync with Engine's authoritative tongue geometry.
const SCALE = 1.2, MOUTH_X = 1.2, MOUTH_Y = -26.4;
const WARNING = 1, EXTENDING = 2, CHASING = 3, RETRACTING = 4;
const arenaViewport = { left: 0, top: 0, right: ARENA_WIDTH, bottom: ARENA_HEIGHT };

// Crop texture views once; all parts retain the original artwork and dirt.
// SVG coordinates: split at y=129 under the jacket and x=71 between the legs.
function parts(texture: Texture) {
  const sx = texture.width / 100, sy = texture.height / 180;
  const crop = (x: number, y: number, width: number, height: number) => new Texture({
    source: texture.source, frame: new Rectangle(x * sx, y * sy, width * sx, height * sy),
  });
  return { upper: crop(0, 0, 100, 134), left: crop(0, 134, 51, 46), right: crop(51, 134, 49, 46) };
}
export const timurTextures = sharedLoad(() =>
  Promise.all(['', '_dirt_1', '_dirt_2', '_dirt_3', '_dirt_4'].map(async suffix => {
    const [idle, attack] = await Promise.all([
      Assets.load<Texture>(`/assets/timur/character_idle${suffix}.svg`),
      Assets.load<Texture>(`/assets/timur/character_attack${suffix}.svg`),
    ]);
    return { idle, attack, idleParts: parts(idle), attackParts: parts(attack) };
  })));

export class Timur extends Container {
  readonly impacts = new Graphics();
  private readonly shadow = new Graphics().ellipse(0, 102, 42, 7.2).fill({ color: 0x888888, alpha: .2 });
  private readonly body = new Container();
  private readonly sprite: Sprite;
  private readonly kickRig = new Container();
  private readonly upper = new Container();
  private readonly leftLeg = new Container();
  private readonly rightLeg = new Container();
  private readonly upperSprite: Sprite;
  private readonly leftSprite: Sprite;
  private readonly rightSprite: Sprite;
  private readonly energyFlash = new Sprite(energyTextures().timurFlash.texture);
  private readonly pen = new Graphics()
    .circle(0, 0, 7).fill(0xefb184).stroke({ color: 0x33271e, width: 2 })
    .roundRect(-4, -24, 8, 37, 2).fill(0x3d74a3).stroke({ color: 0x182e43, width: 2 })
    .poly([-3, 13, 0, 19, 3, 13]).fill(0xf5db95);
  private readonly certificate = new Graphics()
    .roundRect(-18, -16, 36, 31, 3).fill(0xffe9b9).stroke({ color: 0x93663e, width: 2 })
    .rect(-13, -11, 26, 21).stroke({ color: 0xbf9d62, width: 1 })
    .moveTo(-9, -5).lineTo(9, -5).moveTo(-9, 0).lineTo(6, 0).stroke({ color: 0x986b42, width: 1.4 })
    .circle(7, 7, 4).fill(0xb75241).circle(17, 8, 6).fill(0xefb184).stroke({ color: 0x33271e, width: 2 });
  private readonly tongue = new Graphics();
  private readonly marker = new Graphics();
  private readonly targetLabel = new Text({ text: '', style: { fontFamily: 'system-ui', fontSize: 20, fontWeight: 'bold', fill: 0xff5a62, stroke: { color: 0x171d19, width: 4 } } });
  private readonly gait = new BossGait();
  private epoch = -1;

  constructor(private readonly costumes: Awaited<ReturnType<typeof timurTextures>>) {
    super();
    this.eventMode = 'none';
    this.impacts.eventMode = 'none';
    this.sprite = new Sprite(costumes[0].idle); this.sprite.anchor.set(.5);
    this.sprite.width = 100 * SCALE; this.sprite.height = 180 * SCALE;
    const cropped = costumes[0].idleParts;
    this.upperSprite = new Sprite(cropped.upper); this.leftSprite = new Sprite(cropped.left); this.rightSprite = new Sprite(cropped.right);
    for (const part of [this.upperSprite, this.leftSprite, this.rightSprite]) part.scale.set(100 * SCALE / costumes[0].idle.width);
    this.upperSprite.position.set(-60, -108);
    this.leftSprite.position.set(-44.4, 0);
    this.rightSprite.position.set(-14.4, 0);
    this.leftLeg.position.set(-15.6, 52.8); this.rightLeg.position.set(15.6, 52.8);
    this.upper.pivot.set(0, 52.8); this.upper.position.set(0, 52.8);
    this.leftLeg.addChild(this.leftSprite); this.rightLeg.addChild(this.rightSprite); this.upper.addChild(this.upperSprite);
    this.kickRig.addChild(this.leftLeg, this.rightLeg, this.upper); this.kickRig.visible = false;
    this.body.pivot.set(0, 90); this.body.position.set(0, 90);
    this.energyFlash.anchor.set(.5); this.energyFlash.scale.set(SCALE); this.energyFlash.visible = false;
    this.pen.visible = this.certificate.visible = false;
    this.body.addChild(this.sprite, this.kickRig, this.energyFlash, this.certificate, this.pen); this.targetLabel.anchor.set(.5);
    this.addChild(this.shadow, this.body, this.tongue, this.marker, this.targetLabel);
  }

  reset() {
    this.gait.reset(); this.epoch = -1; this.visible = false;
    this.body.rotation = 0; this.body.position.y = 90;
    this.impacts.clear(); this.tongue.clear(); this.marker.clear();
    this.targetLabel.text = ''; this.energyFlash.visible = false;
    this.write(0, 0);
  }

  write(progress: number, time: number) {
    this.pen.visible = this.certificate.visible = progress > 0;
    if (progress <= 0) return;
    const lift = 1 - (1 - progress) ** 2;
    const stroke = Math.sin(time * 19) * lift;
    this.pen.position.set(-40 + 31 * lift + 2 * stroke, 40 - 19 * lift + stroke);
    this.pen.rotation = -.65 - .15 * stroke;
    this.certificate.position.set(41 - 28 * lift, 41 - 16 * lift);
    this.certificate.rotation = .18;
  }

  update(x: number, y: number, dt: number, epoch: number, hp: number, maxHp: number, playing: boolean,
    current: Tongue, previous: Tongue, alpha: number, extendDuration: number,
    targetName: string, targetPosition?: { x: number; y: number }, eating = false, kickTime = -1, kickLeft = false,
    viewport = arenaViewport, tongues: Tongue[] = [], previousTongues: Tongue[] = []) {
    if (epoch !== this.epoch) {
      this.epoch = epoch;
      this.gait.reset();
    }
    const delay = (1 - alpha) * .05;
    const poseCurrent = current.phase !== 0 ? current : tongues[0] ?? current;
    const posePrevious = poseCurrent === current ? previous : previousTongues.find(t => t.target === poseCurrent.target && t.attackId === poseCurrent.attackId) ?? poseCurrent;
    const displayed = tongueSample(poseCurrent, posePrevious, alpha);
    const age = displayed === posePrevious ? posePrevious.time + alpha * .05 : Math.max(0, poseCurrent.time - delay);
    const attacking = playing && displayed.phase !== 0;
    const dangerous = current.phase >= EXTENDING || tongues.some(t => t.phase >= EXTENDING);
    const kick = timurKickPose(playing ? kickTime : -1, kickLeft);
    const preparing = displayed.phase === WARNING && age >= .46;
    const lean = preparing && !dangerous ? -4 * Math.sin(Math.min(1, (age - .46) / .14) * Math.PI) * Math.sign(poseCurrent.strikeX - x || 1) : 0;
    // Waddle eases out during the warning; the lunge has a stable mouth origin.
    this.gait.update(x, y, dt, playing && !attacking, dangerous || eating || kick.active);
    this.body.rotation = this.gait.rotation + lean * Math.PI / 180;
    this.body.position.y = 90 - this.gait.lift * SCALE;
    const open = eating || attacking && (preparing || dangerous)
      || playing && displayed.phase === 0 && displayed.attackId > 0 && age < .11;
    const costume = this.costumes[timurDirtLevel(hp, maxHp)];
    const texture = open ? costume.attack : costume.idle;
    if (this.sprite.texture !== texture) this.sprite.texture = texture;
    const cropped = open ? costume.attackParts : costume.idleParts;
    this.upperSprite.texture = cropped.upper; this.leftSprite.texture = cropped.left; this.rightSprite.texture = cropped.right;
    this.sprite.visible = !kick.active; this.kickRig.visible = kick.active;
    this.leftLeg.rotation = kickLeft ? kick.leg : 0;
    this.rightLeg.rotation = kickLeft ? 0 : kick.leg;
    // Keep the mouth aligned with the authoritative tongue during its attack.
    this.upper.rotation = displayed.phase === 0 && !eating ? kick.lean : 0;
    this.position.set(x, y); this.alpha = hp > 0 ? 1 : .3;
    this.body.x = 0; this.energyFlash.visible = false;
    this.tongue.clear(); this.marker.clear(); this.targetLabel.visible = false;
    this.impacts.clear();
    if (!playing) return;

    this.drawTongue(x, y, current, previous, alpha, extendDuration, targetName, this.targetLabel, targetPosition, viewport);
    for (let i = 0; i < tongues.length; i++) {
      const tongue = tongues[i];
      const before = previousTongues.find(t => t.target === tongue.target && t.attackId === tongue.attackId) ?? tongue;
      this.drawTongue(x, y, tongue, before, alpha, extendDuration, '', undefined, undefined, viewport);
    }
  }

  private drawTongue(x: number, y: number, current: Tongue, previous: Tongue, alpha: number,
    extendDuration: number, targetName: string, label?: Text, targetPosition?: { x: number; y: number }, viewport = arenaViewport) {
    const delay = (1 - alpha) * .05;
    const displayed = tongueSample(current, previous, alpha);
    const age = displayed === previous ? previous.time + alpha * .05 : Math.max(0, current.time - delay);
    if (displayed.phase === WARNING) {
      // Follow the displayed fly until the server supplies the locked strike point.
      const locked = age >= .42;
      const mx = (locked ? current.strikeX : targetPosition?.x ?? current.strikeX) - x;
      const my = (locked ? current.strikeY : targetPosition?.y ?? current.strikeY) - y;
      const color = locked ? 0xff354a : 0xff806d;
      const opacity = locked ? 1 : .35 + .65 * (.5 + .5 * Math.cos(age * Math.PI * 16));
      this.marker.circle(mx, my, 36).fill({ color, alpha: .13 * opacity }).stroke({ color, width: 3, alpha: opacity });
      for (const [dx, dy] of [[-1, 0], [1, 0], [0, -1], [0, 1]]) {
        this.marker.moveTo(mx + dx * 28, my + dy * 28).lineTo(mx + dx * 46, my + dy * 46).stroke({ color, width: 3, alpha: opacity, cap: 'round' });
      }
      if (label) {
        label.visible = true; label.text = targetName; label.style.fill = color; label.alpha = opacity;
        const half = label.width / 2 + 6;
        label.visible = mx + x >= viewport.left && mx + x <= viewport.right && my + y >= viewport.top && my + y <= viewport.bottom;
        label.position.set(Math.max(viewport.left + half - x, Math.min(viewport.right - half - x, mx)), my + (my + y - viewport.top < 125 ? 76 : -110));
      }
    }
    if (displayed.phase >= EXTENDING && displayed.phase <= RETRACTING) {
      const sameAttack = previous.attackId === current.attackId && previous.phase >= EXTENDING && previous.phase <= RETRACTING;
      let tx = (sameAttack ? previous.tipX + (current.tipX - previous.tipX) * alpha : current.tipX) - x;
      let ty = (sameAttack ? previous.tipY + (current.tipY - previous.tipY) * alpha : current.tipY) - y;
      // Reconstruct the short linear phases from their server clock so a 20 Hz
      // snapshot does not turn a fast lunge into a jump on its first frame.
      if (displayed.phase === EXTENDING) {
        const t = Math.min(1, age / extendDuration);
        tx = MOUTH_X + (current.strikeX - x - MOUTH_X) * t;
        ty = MOUTH_Y + (current.strikeY - y - MOUTH_Y) * t;
      } else if (displayed.phase === RETRACTING) {
        const sample = current.phase === RETRACTING ? current : previous;
        const remaining = Math.max(.001, 1 - sample.time / .25);
        const t = Math.max(0, 1 - age / .25) / remaining;
        tx = MOUTH_X + (sample.tipX - x - MOUTH_X) * t;
        ty = MOUTH_Y + (sample.tipY - y - MOUTH_Y) * t;
      }
      const dx = tx - MOUTH_X, dy = ty - MOUTH_Y;
      const cx = MOUTH_X + .46875 * dx + .09375 * dy;
      const cy = MOUTH_Y + .46875 * dy - .09375 * dx;
      this.tongue.moveTo(MOUTH_X, MOUTH_Y).quadraticCurveTo(cx, cy, tx, ty).stroke({ color: 0x8c344c, width: 15 * SCALE, cap: 'round', join: 'round' });
      this.tongue.moveTo(MOUTH_X, MOUTH_Y).quadraticCurveTo(cx, cy, tx, ty).stroke({ color: 0xf17e9f, width: 10 * SCALE, cap: 'round', join: 'round' });
    }
  }

  /** Add the energy reaction after Idle/Waddle/Attack pose selection. Mouth stays authoritative. */
  energyHit(age: number, duration: number) {
    if (age < 0 || age >= duration) return;
    const h = age / duration;
    this.body.x = 9 * Math.sin(h * 21) * Math.exp(-h * 4);
    this.energyFlash.visible = h < .13;
  }

  impact(x: number, y: number, angle: number, age: number) {
    if (age < 0 || age >= .1) return;
    const alpha = 1 - age / .1;
    // The three golden impact rays from the HTML reference, rotated with the hit.
    for (const [sx, sy, ex, ey] of [[-17, -16, -27, -28], [-17, -1, -33, -1], [-12, -26, -15, -39]]) {
      const rotate = (px: number, py: number) => ({ x: x + (px * Math.cos(angle) - py * Math.sin(angle)) * SCALE, y: y + (px * Math.sin(angle) + py * Math.cos(angle)) * SCALE });
      const a = rotate(sx, sy), b = rotate(ex, ey);
      this.impacts.moveTo(a.x, a.y).lineTo(b.x, b.y).stroke({ color: 0xe9ac32, width: 3 * SCALE, cap: 'round', alpha });
    }
  }
}
