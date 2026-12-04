import { Assets, Container, Graphics, Sprite, Texture } from 'pixi.js';
import { bossActionScale } from './bossTime.mjs';
import { sharedLoad } from './sharedLoad.mjs';
import { vladKeys, vladCombines, vladKisses, type VladFrame } from './store';
import { GothViews, gothTextures } from './VladGoths';
import { VladArm } from './VladArm';
import type { Settings } from './generated/settings.mjs';
import type { ViewFrame } from './views/types';

const names = ['legback', 'legfront', 'armback', 'torso', 'mhead', 'armfront', 'key', 'combine', 'sword', 'arm-upper', 'arm-forearm', 'heart', 'kiss'] as const;
type Art = Record<typeof names[number], Texture>;
export const vladTextures = sharedLoad(() => Promise.all(names.map(async name =>
  [name, await Assets.load<Texture>(`/assets/vlad/${name}.svg`)])) .then(entries => Object.fromEntries(entries) as Art));
const radians = Math.PI / 180;
function part(texture: Texture, x: number, y: number) {
  const root = new Container(); root.pivot.set(x, y); root.position.set(x, y); root.addChild(new Sprite(texture)); return root;
}
class VladRig extends Container {
  private readonly body = this.addChild(new Container());
  private readonly backLeg: Container; private readonly frontLeg: Container;
  private readonly backArm: Container; private readonly frontArm: Container; private readonly head: Container;
  private readonly arm: VladArm;
  get handX(){return this.x+this.arm.pose.x*this.scale.x;}
  get handY(){return this.y+this.arm.pose.y*this.scale.y;}
  constructor(art: Art) {
    super(); this.pivot.set(180, 150);
    this.body.pivot.set(180, 198); this.body.position.set(180, 198);
    this.backLeg = this.body.addChild(part(art.legback, 193, 195));
    this.frontLeg = this.body.addChild(part(art.legfront, 165, 195));
    this.backArm = this.body.addChild(part(art.armback, 207, 125));
    this.body.addChild(new Sprite(art.torso));
    this.head = this.body.addChild(part(art.mhead, 177, 107));
    this.frontArm = this.body.addChild(part(art.armfront, 140, 126));
    this.arm=this.body.addChild(new VladArm(art['arm-upper'],art['arm-forearm'],art.sword));
  }
  pose(state: VladFrame, walk: number, weight: number, scene: number, duration: number, multiplier: number) {
    const transforming = state.phase === 1, progress = Math.max(0, Math.min(1, scene / duration));
    const growth = transforming ? 1 + (multiplier - 1) * Math.max(0, Math.min(1, (progress - .5) * 2)) : state.size;
    this.scale.set(.72 * growth * state.facing, .72 * growth);
    const phase = walk * 1.55 * Math.PI * 2, a = Math.sin(phase), b = Math.cos(phase), amp = 19 * weight;
    this.body.y = 198 - 3 * Math.abs(b) * weight;
    this.body.rotation = a * 1.8 * weight * radians;
    this.frontLeg.y = 195 - Math.max(0, b) * 5 * weight; this.backLeg.y = 195 - Math.max(0, -b) * 5 * weight;
    this.frontLeg.rotation = a * amp * radians; this.backLeg.rotation = -a * amp * radians;
    this.frontArm.rotation = -a * amp * .78 * radians; this.backArm.rotation = a * amp * .85 * radians;
    this.head.rotation = a * 2.7 * weight * radians;
    const sword = state.phase >= 5;
    // A readable windup, fast wrench sweep and smooth recovery, driven by the boss clock.
    const t = state.strikeTime;
    if (!transforming && !sword && t >= 0 && t < .52) {
      const swing = t < .12 ? -.65 * t / .12 : t < .24 ? -.65 + 2.55 * (t - .12) / .12 : 1.9 * (1 - (t - .24) / .28);
      this.frontArm.rotation = swing; this.body.rotation = -swing * .07;
    }
    const injecting=transforming && progress>=.27 && progress<.85;
    this.arm.visible=injecting||sword;this.frontArm.visible=!injecting&&!sword;
    if(injecting)this.arm.inject(progress);
    if (transforming) {
      this.head.rotation = progress < .28 ? Math.sin(scene * 25) * .06 : -.08;
      this.body.rotation = progress > .5 ? Math.sin(scene * 32) * .025 : 0;
    }
    if (sword) { this.frontArm.rotation = -.8; this.backArm.rotation = -.25; this.body.rotation *= .4; }
  }
  weaponPose(phase:number,age:number,aim:number,settings:Settings) {
    const pose=this.arm.weapon(aim,age,phase,Math.sign(this.scale.x),settings.vladSwordWindup,settings.vladSwordActive,settings.vladSwordRecovery,settings.vladSwordReach,Math.abs(this.scale.y));
    this.body.rotation=pose.lean;this.body.y=198;
    const t=Math.max(0,Math.min(1,(age-settings.vladSwordWindup)/settings.vladSwordActive));
    this.backArm.rotation=phase===3?-.3+Math.sin(t*Math.PI)*.45:-.25;this.head.rotation=-pose.lean*.6;
  }
  reveal(scene:number,duration:number,settings:Settings){
    this.weaponPose(0,0,0,settings);this.arm.reveal(Math.min(1,scene/.3));
    this.head.rotation=-.05*Math.sin(Math.min(1,scene/duration)*Math.PI);
  }
}
class FlightViews {
  readonly root = new Container();
  private readonly active = new Map<number, Sprite>(); private readonly pool: Sprite[] = [];
  constructor(private readonly texture: Texture, private readonly combines: boolean, private readonly kisses = false) { }
  reset() { for (const s of this.active.values()) { s.visible = false; this.pool.push(s); } this.active.clear(); this.root.visible = false; }
  update(samples: typeof vladKeys, motion: number) {
    this.root.visible = true;
    for (const [id, s] of this.active) if (!samples.has(id)) { this.active.delete(id); s.visible = false; this.pool.push(s); }
    for (const [id, f] of samples) {
      let s = this.active.get(id);
      if (!s && this.active.size < 128) {
        s = this.pool.pop() ?? new Sprite(this.texture); s.anchor.set(.5);
        if (!s.parent) this.root.addChild(s); this.active.set(id, s);
      }
      if (!s) continue;
      const age = Math.max(0, (motion - f.tick) / 60);
      s.visible = true; s.position.set(f.x + f.vx * age, f.y + f.vy * age);
      // The supplied combine's cutter points up. Rotation always puts that cutter first.
      s.rotation = this.kisses ? f.angle + Math.sin(motion * .1 + id) * .12 : f.angle + Math.PI / 2 + (this.combines ? 0 : motion * .25);
      s.scale.set(this.combines ? f.radius * 2 / 320 : this.kisses ? f.radius * 3 / 64 : f.radius * 4 / 100);
    }
  }
}
export class VladView {
  readonly fighter: VladRig;
  readonly keys: FlightViews; readonly combines: FlightViews;
  readonly kisses: FlightViews; readonly goths: GothViews;
  readonly weapons = new Container(); readonly phantoms = new Container(); readonly effects = new Container();
  private readonly sword: SwordView;
  private readonly ghosts: {rig:VladRig;sword:SwordView}[];
  private readonly ghostState: VladFrame = {phase:6,started:0,facing:1,walkTime:0,strikeTime:-1,size:2,keys:{count:0,flights:[],removed:[]},combines:{count:0,flights:[],removed:[]},rageUntil:0,revenge:false,rate:1,goths:[],kisses:{count:0,flights:[],removed:[]},sword:{phase:0,age:0,angle:0,targetX:0,targetY:0},ghosts:[]};
  private readonly rage = this.effects.addChild(new Graphics().ellipse(0,0,70,125).stroke({color:0xff354b,alpha:.6,width:6}));
  private walk = 0; private lastWalk = 0; private stepped = -Infinity; private weight = 0;
  constructor(art: Art, gothArt: Awaited<ReturnType<typeof gothTextures>>) {
    this.fighter = new VladRig(art); this.keys = new FlightViews(art.key, false); this.combines = new FlightViews(art.combine, true);
    this.kisses = new FlightViews(art.kiss,false,true); this.goths = new GothViews(gothArt,art.heart);
    this.kisses.root.label='goth-kisses';this.phantoms.label='vlad-phantoms';
    this.sword = new SwordView(art.sword); this.weapons.addChild(this.sword.root);
    this.ghosts = Array.from({length:16},()=>{const rig=new VladRig(art),sword=new SwordView(art.sword);rig.tint=0x9fe5ff;rig.alpha=.25;this.phantoms.addChild(rig,sword.root);return {rig,sword};});
  }
  reset() {
    this.fighter.visible=this.weapons.visible=this.phantoms.visible=this.effects.visible=false;
    this.keys.reset(); this.combines.reset(); this.kisses.reset(); this.goths.reset(); this.walk = this.lastWalk = this.weight = 0; this.stepped = -Infinity;
    for(const g of this.ghosts){g.rig.visible=g.sword.root.visible=false;}
  }
  update(c: ViewFrame) {
    const state = c.world.vlad;
    this.fighter.visible = !!state && c.world.tick >= 0 && (c.world.bossHp > 0 || [1,3,4,5].includes(state.phase));
    if (!state) return;
    if (state.walkTime !== this.lastWalk) { this.lastWalk = state.walkTime; this.stepped = c.now; }
    const walking = c.living && !c.cinematic && c.now - this.stepped < 160 && c.world.frost.timur.scale > 0 && (state.phase!==6||state.sword.phase===0);
    this.weight += (Number(walking) - this.weight) * (1 - Math.exp(-c.dt * 18));
    this.walk += (state.walkTime - this.walk) * (1 - Math.exp(-c.dt * 24));
    const scene = (c.world.tick - state.started) / 60 + c.extrapolate;
    this.fighter.position.set(c.bossX, c.bossY);
    this.fighter.pose(state, this.walk, this.weight, scene, c.room.settings.vladTransformationDuration, c.room.settings.vladPhaseMultiplier);
    if(state.phase===3){const t=Math.min(1,scene/(c.room.settings.vladGothArrivalDuration*.4));this.fighter.scale.set(.72*(c.room.settings.vladPhaseMultiplier+(1-c.room.settings.vladPhaseMultiplier)*t)*state.facing,.72*(c.room.settings.vladPhaseMultiplier+(1-c.room.settings.vladPhaseMultiplier)*t));}
    if(state.phase===5){const t=Math.min(1,scene/(c.room.settings.vladFinaleDuration*.65));const s=.72*(1+(c.room.settings.vladPhaseMultiplier-1)*t);this.fighter.scale.set(s*state.facing,s);}
    const fallen=state.phase===4 && c.world.bossHp<=0;
    this.fighter.rotation=fallen?-1.35:0;this.fighter.alpha=fallen?.45:1;
    this.fighter.tint=state.rageUntil>c.displayMotion && !c.cinematic?0xffa49a:0xffffff;
    this.keys.update(vladKeys, c.displayMotion); this.combines.update(vladCombines, c.displayMotion); this.kisses.update(vladKisses,c.displayMotion);
    this.keys.root.visible = this.combines.root.visible = this.kisses.root.visible = c.living && !c.cinematic;
    this.goths.update(c);
    this.weapons.visible=!!state && state.phase>=5 && c.world.tick>=0 && (state.phase===5 || c.world.bossHp>0);
    const swordAge=state.sword.age+(!c.cinematic?c.extrapolate*bossActionScale(c.world.frost.timur.scale,c.world.pickups.slowUntil,c.world.motionTick)*state.rate:0);
    if(state.phase===6)this.fighter.weaponPose(state.sword.phase,swordAge,state.sword.angle,c.room.settings);
    if(state.phase===5)this.fighter.reveal(scene,c.room.settings.vladFinaleDuration,c.room.settings);
    this.sword.root.visible=state.phase===6;
    this.sword.update(c,this.fighter.handX,this.fighter.handY,state.sword.angle,swordAge,state.sword.phase,false);
    this.effects.visible=c.living&&!c.cinematic&&state.rageUntil>c.displayMotion&&c.world.bossHp>0;
    this.rage.position.set(c.bossX,c.bossY);this.rage.scale.set(state.size*(1+.04*Math.sin(c.displayMotion*.5)));this.rage.alpha=.5+.3*Math.sin(c.displayMotion*.6)**2;
    this.phantoms.visible=c.living&&!c.cinematic&&state.phase===6;
    for(let i=0;i<this.ghosts.length;i++){
      const slot=this.ghosts[i],g=state.ghosts[i];slot.rig.visible=slot.sword.root.visible=!!g;
      if(!g)continue;
      const age=g.age+c.extrapolate*(c.world.pickups.slowUntil>c.displayMotion?.5:1),fade=Math.max(0,Math.min(1,(c.room.settings.vladGhostWarning+ c.room.settings.vladSwordWindup+c.room.settings.vladSwordActive+c.room.settings.vladSwordRecovery-age)/.18));
      this.ghostState.size=c.room.settings.vladPhaseMultiplier;this.ghostState.facing=Math.cos(g.angle)<0?-1:1;
      slot.rig.position.set(g.x,g.y);slot.rig.pose(this.ghostState,0,0,0,1,this.ghostState.size);slot.rig.alpha=.32*fade;
      slot.rig.weaponPose(3,age-c.room.settings.vladGhostWarning,g.angle,c.room.settings);
      slot.sword.update(c,slot.rig.handX,slot.rig.handY,g.angle,age-c.room.settings.vladGhostWarning,3,true);slot.sword.root.alpha=fade*.7;
    }
  }
}

/** Fixed blade and trail sprites; the active arc follows the exact server angular sweep. */
class SwordView {
  readonly root=new Container();
  private readonly trails:Sprite[];
  private readonly arc=this.root.addChild(new Graphics().arc(0,0,100,-1.25,1.25).stroke({color:0x9feaff,width:11,alpha:.65}));
  private readonly warning=this.root.addChild(new Sprite(Texture.WHITE));
  constructor(texture:Texture){
    this.trails=Array.from({length:3},()=>{const s=this.root.addChild(new Sprite(texture));s.anchor.set(.5,388/448);s.tint=0x9acfff;return s;});
    this.warning.anchor.set(0,.5);this.warning.tint=0xff8493;
  }
  update(c:ViewFrame,x:number,y:number,aim:number,age:number,phase:number,ghost:boolean){
    const settings=c.room.settings,progress=Math.max(0,Math.min(1,(age-settings.vladSwordWindup)/settings.vladSwordActive));
    const angle=phase===3?aim-1.25+progress*2.5:aim-1.25;
    const active=phase===3&&age>=settings.vladSwordWindup&&age<=settings.vladSwordWindup+settings.vladSwordActive;
    this.root.position.set(x,y);this.root.rotation=0;
    this.arc.visible=active;this.arc.rotation=aim;this.arc.scale.set(settings.vladSwordReach/100);this.arc.alpha=.75*Math.sin(progress*Math.PI);
    this.warning.visible=phase===1||phase===3&&age<settings.vladSwordWindup;
    this.warning.rotation=aim;this.warning.width=phase===1?Math.min(settings.vladDashDistance,Math.hypot(c.world.vlad!.sword.targetX-x,c.world.vlad!.sword.targetY-y)):settings.vladSwordReach;
    this.warning.height=phase===1?14:7;this.warning.alpha=.15+.12*Math.sin(c.now*.025)**2;this.warning.tint=ghost?0x9feaff:0xff8493;
    for(let i=0;i<this.trails.length;i++){const s=this.trails[i];s.visible=active;s.rotation=angle+Math.PI/2-(i+1)*.18;s.scale.set(settings.vladSwordReach/381);s.alpha=(.2-i*.05);}
  }
}
