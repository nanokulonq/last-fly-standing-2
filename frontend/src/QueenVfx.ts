import { Container, Graphics } from 'pixi.js';
import { Fly, type flyTextures } from './Fly';
import { queenDiveTicks, queenPoisonTicks } from './protocol.mjs';
import type { ViewFrame } from './views/types';

type Art = Awaited<ReturnType<typeof flyTextures>>;
const MAX_DRAWN_SWARM = 24;

function strikeRig() {
  const root = new Container();
  const burst = new Graphics().circle(0, 0, 42).fill({ color: 0xe9ffab, alpha: .65 })
    .circle(0, 0, 48).stroke({ color: 0xdcff94, width: 5 });
  const poison = new Graphics().ellipse(0, 0, 56, 38).stroke({ color: 0x9be354, width: 3 })
    .ellipse(0, 0, 45, 28).stroke({ color: 0xc3ee5e, width: 2, alpha: .5 });
  root.addChild(poison, burst);
  return { root, burst, poison, flies: [] as Fly[] };
}

function shellRig(art: Art) {
  const root = new Container(), fly = new Fly(art, 1);
  const outline = new Graphics().ellipse(0, 9, 29, 17).stroke({ color: 0xcbb286, width: 2 });
  const bar = new Graphics().roundRect(-23, -52, 46, 8, 3).fill(0x302a1c);
  const health = new Graphics().rect(0, 0, 42, 4).fill(0xe4c181);
  health.position.set(-21, -50);
  fly.alpha = .75;
  root.addChild(outline, fly, bar, health);
  return { root, fly, health };
}

export class QueenVfx {
  readonly layer = new Container();
  private readonly strikes: ReturnType<typeof strikeRig>[] = [];
  private readonly shells: ReturnType<typeof shellRig>[] = [];

  constructor(private readonly art: Art) { this.layer.eventMode = 'none'; }

  update(c: Pick<ViewFrame, 'world' | 'displayMotion' | 'dt' | 'cinematic' | 'clearingCombat'>) {
    if (c.clearingCombat) { this.reset(); return; }
    const now = c.displayMotion, dt = c.cinematic ? 0 : c.dt;
    const { strikes, shells } = c.world.queen;
    strikes.forEach((strike, index) => {
      let rig = this.strikes[index];
      if (!rig) {
        rig = strikeRig();
        this.strikes.push(rig);
        this.layer.addChild(rig.root);
      }
      const age = now - strike.impactAt;
      const landed = age >= 0 && c.world.motionTick >= strike.impactAt;
      const count = landed ? 0 : Math.min(strike.brood, MAX_DRAWN_SWARM);
      const progress = Math.max(0, Math.min(1, (age + queenDiveTicks) / queenDiveTicks));
      const travel = progress * progress;
      rig.root.visible = age < queenPoisonTicks;
      rig.root.position.set(strike.x, strike.y);
      rig.burst.visible = landed && age < 22;
      rig.burst.scale.set(.55 + Math.max(0, age) * .095);
      rig.burst.alpha = Math.max(0, 1 - age / 22);
      rig.poison.visible = landed;
      rig.poison.alpha = (.63 + .16 * Math.sin(now * .2)) * Math.min(1, (queenPoisonTicks - age) / 18);
      while (rig.flies.length < count) {
        const fly = new Fly(this.art);
        fly.scale.set(.4);
        rig.flies.push(fly);
        rig.root.addChild(fly);
      }
      rig.flies.forEach((fly, i) => {
        fly.visible = i < count;
        if (!fly.visible) return;
        const orbit = (strike.impactAt - queenDiveTicks) / 30 + i * Math.PI * 2 / count;
        const dx = strike.originX + Math.cos(orbit) * 65 - strike.x;
        const dy = strike.originY + Math.sin(orbit) * 65 - strike.y;
        fly.update(dt, Math.atan2(-dy, -dx), true, 0, 0, 0, 0xe9ffa1);
        fly.position.set(dx * (1 - travel), dy * (1 - travel));
      });
    });
    for (let i = strikes.length; i < this.strikes.length; i++) this.strikes[i].root.visible = false;

    shells.forEach((shell, index) => {
      let rig = this.shells[index];
      if (!rig) {
        rig = shellRig(this.art);
        this.shells.push(rig);
        this.layer.addChild(rig.root);
      }
      rig.root.visible = true;
      rig.root.position.set(shell.x, shell.y);
      rig.fly.update(0, shell.angle, false, 0, 0, 0, 0xd3b890);
      rig.health.scale.x = shell.hp / shell.maxHp;
    });
    for (let i = shells.length; i < this.shells.length; i++) this.shells[i].root.visible = false;
  }

  reset() {
    for (const strike of this.strikes) strike.root.visible = false;
    for (const shell of this.shells) shell.root.visible = false;
  }
}
