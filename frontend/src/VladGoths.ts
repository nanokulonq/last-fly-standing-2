import { Assets, Container, Graphics, Sprite, Texture } from 'pixi.js';
import { sharedLoad } from './sharedLoad.mjs';
import type { VladFrame } from './store';
import type { ViewFrame } from './views/types';
import { PlayerHealth } from './PlayerHealth';

const names = ['hairBack', 'legBack', 'legFront', 'armBack', 'torso', 'armFront', 'head', 'eyes'] as const;
type Art = Record<typeof names[number], Texture>;
export const gothTextures = sharedLoad(() => Promise.all(names.map(async name =>
  [name, await Assets.load<Texture>(`/assets/vlad/goth/${name}.svg`)])) .then(entries => Object.fromEntries(entries) as Art));
function part(texture: Texture, x: number, y: number) {
  const c = new Container(); c.pivot.set(x, y); c.position.set(x, y); c.addChild(new Sprite(texture)); return c;
}
class GothRig extends Container {
  private readonly body = this.addChild(new Container()); private readonly upper: Container;
  private readonly frontLeg: Container; private readonly backLeg: Container;
  private readonly frontArm: Container; private readonly backArm: Container; private readonly head: Container; private readonly hair: Container; private readonly eyes: Container;
  constructor(art: Art) {
    super(); this.pivot.set(125, 195);
    this.hair = this.body.addChild(part(art.hairBack, 125, 86));
    this.backLeg = this.body.addChild(part(art.legBack, 140, 254));
    this.frontLeg = this.body.addChild(part(art.legFront, 109, 254));
    this.upper = this.body.addChild(new Container()); this.upper.pivot.set(125, 250); this.upper.position.set(125, 250);
    this.backArm = this.upper.addChild(part(art.armBack, 157, 179));
    this.upper.addChild(new Sprite(art.torso));
    this.frontArm = this.upper.addChild(part(art.armFront, 92, 179));
    this.head = this.upper.addChild(part(art.head, 125, 160));
    this.eyes = this.head.addChild(part(art.eyes, 125, 99));
  }
  pose(g: VladFrame['goths'][number], walk: number, weight: number, motion: number) {
    this.scale.set(.6 * g.facing, .6);
    const phase = walk * 7.7, a = Math.sin(phase), b = -a, radians = Math.PI / 180;
    this.body.y = -Math.abs(Math.cos(phase)) * 4 * weight;
    this.frontLeg.rotation = a * 20 * radians * weight; this.backLeg.rotation = b * 20 * radians * weight;
    this.frontLeg.y = 254 - Math.max(0, -a) * 9 * weight; this.backLeg.y = 254 - Math.max(0, -b) * 9 * weight;
    this.frontArm.rotation = b * 16 * radians * weight; this.backArm.rotation = a * 16 * radians * weight;
    this.upper.rotation = a * 1.6 * radians * weight; this.head.rotation = b * 2 * radians * weight;
    this.hair.rotation = Math.sin(phase - .65) * 3 * radians * weight;
    this.eyes.scale.y = motion % 264 < 6 ? .13 : 1;
  }
}
function sprite(texture: Texture) { const s = new Sprite(texture); s.anchor.set(.5); return s; }
function line(s: Sprite, x: number, y: number, nx: number, ny: number, width: number) {
  s.position.set((x + nx) / 2, (y + ny) / 2); s.rotation = Math.atan2(ny - y, nx - x); s.width = Math.hypot(nx - x, ny - y); s.height = width;
}
export class GothViews {
  readonly ground = new Container(); readonly bodies = new Container(); readonly overlay = new Container();
  private readonly slots;
  constructor(art: Art, heart: Texture) {
    this.bodies.label='goth-bodies';this.overlay.label='goth-overhead';
    this.slots = Array.from({length:3}, () => {
      const body = this.bodies.addChild(new GothRig(art));
      const health = this.overlay.addChild(new PlayerHealth());
      const aura = this.ground.addChild(new Container());
      const glow = aura.addChild(new Graphics().circle(0,0,100).fill({color:0xf16cae,alpha:.12}).stroke({color:0xff9bcd,alpha:.5,width:1.5}));
      const hearts = Array.from({length:12}, () => { const s = aura.addChild(sprite(heart)); s.scale.set(.45); return s; });
      const link = this.ground.addChild(new Container());
      link.label='goth-link';health.label='goth-health';
      const rays = [0x8c3369, 0x08070b].map(color=>{const s=link.addChild(sprite(Texture.WHITE));s.tint=color;return s;});
      const flow = Array.from({length:8},()=>link.addChild(sprite(heart)));
      const shield = this.overlay.addChild(new Container());
      shield.addChild(new Graphics().ellipse(0,0,64,120).fill({color:0xe795e0,alpha:.11}).stroke({color:0xf5bdff,alpha:.9,width:2}));
      const arcs = shield.addChild(new Graphics().ellipse(0,0,72,127).stroke({color:0xff90da,alpha:.4,width:4}));
      return {body,health,aura,glow,hearts,link,rays,flow,shield,arcs,walk:0,lastWalk:0,stepped:-Infinity,weight:0};
    });
  }
  reset() {
    this.ground.visible = this.bodies.visible = this.overlay.visible = false;
    for (const s of this.slots) { s.body.visible=s.health.visible=s.aura.visible=s.link.visible=s.shield.visible=false; s.walk=s.lastWalk=s.weight=0; s.stepped=-Infinity; }
  }
  update(c: ViewFrame) {
    const state = c.world.vlad, active = !!state && (state.phase === 3 || state.phase === 4) && c.world.tick >= 0;
    this.ground.visible=this.bodies.visible=this.overlay.visible=active;
    if (!active || !state) return;
    const scene = (c.world.tick-state.started)/60+c.extrapolate;
    const linkVisible = state.phase === 4 || scene / c.room.settings.vladGothArrivalDuration >= .55;
    const time = state.phase === 3 ? c.world.tick / 60 + c.extrapolate : c.displayMotion / 60;
    for(let i=0;i<3;i++) {
      const s=this.slots[i],g=state.goths[i]; if(!g) {s.body.visible=s.health.visible=s.aura.visible=s.link.visible=s.shield.visible=false;continue;}
      const alive=g.hp>0, gx=gothCoordinate(c,i,'x'), gy=gothCoordinate(c,i,'y');
      s.body.visible=alive;
      s.health.visible=alive; s.health.position.set(gx,gy-125); s.health.update(g.hp,g.maxHp);
      if(g.walkTime!==s.lastWalk){s.lastWalk=g.walkTime;s.stepped=c.now;}
      const walking=alive && c.now-s.stepped<160 && (state.phase===3 || g.frost.scale>0);
      s.weight+=(Number(walking)-s.weight)*(1-Math.exp(-c.dt*18));s.walk+=(g.walkTime-s.walk)*(1-Math.exp(-c.dt*24));
      s.body.position.set(gx,gy);s.body.pose(g,s.walk,s.weight,c.displayMotion);
      s.aura.visible=alive && state.phase===4 && g.frost.scale>0 && c.room.settings.vladGothAuraRadius>0;
      s.aura.position.set(gx,gy);s.glow.scale.set(c.room.settings.vladGothAuraRadius/100*(1+.025*Math.sin(time*4)));
      for(let j=0;j<s.hearts.length;j++) {
        const t=(time*.5+j/s.hearts.length)%1,a=j*Math.PI*2/s.hearts.length+time*.35;
        const r=c.room.settings.vladGothAuraRadius*(.35+.6*t),h=s.hearts[j];
        h.position.set(Math.cos(a)*r,Math.sin(a)*r-10*t);h.alpha=Math.sin(t*Math.PI)*.8;h.rotation=Math.sin(time*3+j)*.2;
      }
      s.link.visible=alive && linkVisible;
      if(s.link.visible){
        line(s.rays[0],gx,gy,c.bossX,c.bossY,12);s.rays[0].alpha=.32+.1*Math.sin(time*5);
        line(s.rays[1],gx,gy,c.bossX,c.bossY,7);
        for(let j=0;j<s.flow.length;j++) {const t=(time*.55+j/s.flow.length)%1,h=s.flow[j];
          h.position.set(gx+(c.bossX-gx)*t,gy+(c.bossY-gy)*t+Math.sin(t*Math.PI*4-time*6)*5);
          h.scale.set(.35+.12*Math.sin(t*Math.PI));h.alpha=.85;h.rotation=Math.sin(time*3+j)*.12;
        }
      }
      s.shield.visible=alive && state.phase===4 && state.rageUntil>c.displayMotion;
      s.shield.position.set(gx,gy);s.shield.scale.set(1+.025*Math.sin(time*8));s.arcs.alpha=.5+.3*Math.sin(time*5);
    }
  }
}

export function gothCoordinate(c: ViewFrame, index: number, axis: 'x' | 'y') {
  const current=c.world.vlad?.goths[index], previous=c.world.previousVlad?.goths[index];
  if(!current)return 0;
  return previous && c.world.previousVlad?.phase===c.world.vlad?.phase ? previous[axis]+(current[axis]-previous[axis])*c.alpha : current[axis];
}
