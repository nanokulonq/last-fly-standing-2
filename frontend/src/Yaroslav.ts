import { Assets, Container, Graphics, Rectangle, Sprite, Texture } from 'pixi.js';
import { ARENA_WIDTH } from './arenaGeometry.mjs';
import { ANGEL_BEATS, entrance } from './KirillDuo';
import type { KirillSettings } from './KirillSettings';
import { CarPhase, KirillPhase } from './protocol.mjs';
import { sharedLoad } from './sharedLoad.mjs';
import type { KirillState } from './store';

export const yaroslavTextures = sharedLoad(() => Promise.all([
  Assets.load<Texture>('/assets/kirill/vesta-cabriolet.svg'),
  // Both modes use the cabin crop. TD also loads the full figure for walking.
  Assets.load<Texture>('/assets/kirill/yaroslav-driver.svg').then(({ source, width }) =>
    new Texture({ source, frame: new Rectangle(0, 0, width, width * 166 / 136) })),
  Assets.load<Texture>('/assets/kirill/vesta-wheel.svg'),
] as const));

export class YaroslavCar extends Container {
  private readonly driver: Sprite;
  private readonly wheels: readonly [Sprite, Sprite];

  constructor([bodyArt, driverArt, wheelArt]: Awaited<ReturnType<typeof yaroslavTextures>>) {
    super();
    const cabin = this.addChild(new Graphics());
    cabin.ellipse(-12, -26, 59, 16).fill(0x362825).stroke({ color: 0x643819, width: 3 });
    cabin.roundRect(-44, -51, 26, 29, 7).fill(0x693d31).stroke({ color: 0x38242a, width: 3 });
    this.driver = this.addChild(new Sprite(driverArt));
    this.driver.anchor.set(.5, .93);
    this.driver.scale.set(.51);
    this.driver.position.set(-1, -21);
    const wheel = (x: number) => {
      const sprite = this.addChild(new Sprite(wheelArt));
      sprite.anchor.set(.5);
      sprite.position.set(x, 15);
      sprite.scale.set(.89);
      return sprite;
    };
    this.wheels = [wheel(-77), wheel(61)];
    const body = this.addChild(new Sprite(bodyArt));
    body.position.set(-128, -96);
  }

  pose(distance: number, bounce: number, facing = 1) {
    this.y = -Math.abs(bounce) * 3;
    this.rotation = facing * bounce * .033;
    this.driver.rotation = bounce * .07;
    for (const wheel of this.wheels) wheel.rotation = distance / 19;
  }
}

export class YaroslavView {
  readonly route = new Graphics();
  readonly root = new Container();
  private readonly ground = this.root.addChild(new Graphics());
  private readonly rig: YaroslavCar;
  private lastX = 0;
  private lastY = 0;
  private distance = 0;

  constructor(art: Awaited<ReturnType<typeof yaroslavTextures>>) {
    this.rig = this.root.addChild(new YaroslavCar(art));
    this.reset();
  }

  reset() {
    this.root.visible = this.route.visible = false;
    this.distance = 0;
  }

  update(state: KirillState | null, settings: KirillSettings | undefined, x: number, y: number, simTick: number, motion: number, dt: number) {
    const car = state?.car;
    const entering = state?.phase === KirillPhase.angel;
    const progress = state && settings ? (simTick - state.started) / (settings.angelDuration * 60) : 0;
    if (!settings || !car || !(entering ? car.x > 0 && progress >= ANGEL_BEATS.leave : car.hp > 0)) {
      this.reset();
      return;
    }
    const facing = Math.cos(car.angle) < 0 ? -1 : 1;
    if (entering) x = entrance(progress, facing > 0 ? -136 : ARENA_WIDTH + 136, x);
    const driving = !entering && car.phase === CarPhase.driving;
    const warning = !entering && car.phase === CarPhase.warning;
    const delta = this.root.visible ? Math.hypot(x - this.lastX, y - this.lastY) : 0;
    const roll = delta < 160 ? delta : 0;
    this.lastX = x;
    this.lastY = y;
    this.distance += roll;
    this.root.visible = true;
    this.root.position.set(x, y);
    const rx = settings.yaroslavRadiusX, ry = settings.yaroslavRadiusY;
    this.ground.clear().ellipse(0, 4, rx + 3, ry * .78).fill({ color: 0x1a1015, alpha: .42 });
    if ((driving || entering) && roll > .1) {
      const dx = entering ? facing : Math.cos(car.angle), dy = entering ? 0 : Math.sin(car.angle);
      for (let i = 0; i < 6; i++) {
        const age = (this.distance / 42 + i / 6) % 1;
        const rear = 58 + age * 94, side = (i % 2 ? -1 : 1) * (13 + age * 23);
        this.ground.circle(-dx * rear - dy * side, -dy * rear + dx * side, 5 + age * 15)
          .fill({ color: 0xd6a680, alpha: .32 * (1 - age) });
      }
    }
    this.rig.scale.set(facing * rx / 118, ry / 39);
    const speed = Math.min(1, roll / (Math.max(dt, .001) * 500));
    this.rig.pose(this.distance, speed * Math.sin(this.distance * .19), facing);
    this.route.visible = warning;
    if (!warning) return;

    const dx = car.endX - x, dy = car.endY - y, length = Math.hypot(dx, dy);
    this.route.clear();
    if (length < 1) return;
    this.route.position.set(x, y);
    this.route.rotation = Math.atan2(dy, dx);
    const halfWidth = Math.hypot((rx + 20) * dy / length, (ry + 20) * dx / length);
    const overhang = Math.hypot((rx + 20) * dx / length, (ry + 20) * dy / length);
    const pulse = .5 + .5 * Math.sin(motion * .3);
    this.route.roundRect(-overhang, -halfWidth, length + 2 * overhang, 2 * halfWidth, Math.min(overhang, halfWidth))
      .fill({ color: 0xf08424, alpha: .13 + .11 * pulse })
      .stroke({ color: 0xffbc55, width: 3, alpha: .65 + .25 * pulse });
    for (let offset = 56; offset < length; offset += 86)
      this.route.moveTo(offset - 18, -17).lineTo(offset, 0).lineTo(offset - 18, 17)
        .stroke({ color: 0xffd176, width: 5, alpha: .65 + .25 * pulse, cap: 'round', join: 'round' });
  }
}
