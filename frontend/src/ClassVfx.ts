import { Container, Graphics, Sprite, Text } from 'pixi.js';
import { Fly, type flyTextures } from './Fly';
import { frostTextures } from './EnergyTextures';
import type { Actor } from './store';
import { idleFrost } from './protocol.mjs';

function text(size: number, color: number) {
  const t = new Text({ text: '', style: { fontFamily: 'system-ui', fontSize: size, fontWeight: 'bold', fill: color, stroke: { color: 0x101719, width: 4 } } });
  t.anchor.set(.5); return t;
}
function ring(radius: number, color: number, width = 2) { return new Graphics().circle(0,0,radius).stroke({color,width,alpha:.65}); }

/** Fixed geometry and lazily grown reusable companion rigs per player; transforms only in the render loop. */
export class ClassVfx {
  readonly root = new Container();
  readonly mist = new Container();
  private readonly dots = Array.from({length:30}, (_,i) => {
    const dot = new Graphics().circle(0,0,3.3).fill(0xffd76a); const a = Math.PI+i*Math.PI/29;
    dot.position.set(Math.cos(a)*34, 28+Math.sin(a)*15); return dot;
  });
  private readonly label = text(15,0xffdc79);
  private readonly companions: Fly[];
  private readonly art: Awaited<ReturnType<typeof flyTextures>>;
  private readonly shield = ring(85,0xa9e87e,3);
  private readonly shieldPulse = ring(85,0xe6ffad,5);
  private readonly voltAura = ring(45,0xffd94e,2);
  private readonly voltBolts = Array.from({length:8}, () => new Graphics().poly([0,0,9,-7,7,3,18,-2,10,12]).stroke({color:0xffe476,width:2}));
  private readonly aura = ring(48,0xe0adff,2);
  private readonly wind = Array.from({length:3}, () => new Graphics().poly([-55,-8,-95,0,-55,8,-66,0]).fill({color:0xffca6b,alpha:.55}));
  private readonly cast = ring(25,0xe1ffa9,4);
  private readonly fog = new Container();
  private readonly fogflakes: Sprite[];
  private lastQ = 0; private lastE = 0; private castAge = 1; private pulseAge = 1; private charges = 0;
  constructor(fly: Awaited<ReturnType<typeof flyTextures>>) {
    this.root.eventMode = this.mist.eventMode = 'none';
    this.art = fly;
    this.companions = Array.from({length:12}, () => { const f = new Fly(fly); f.scale.set(.4); return f; });
    this.label.y = 52;
    this.root.addChild(this.voltAura,...this.voltBolts,this.aura,...this.wind,this.shield,this.shieldPulse,...this.dots,...this.companions,this.label,this.cast);
    const base = new Graphics().circle(0,0,155).fill({color:0x70cfee,alpha:.10}).stroke({color:0xa4eaff,width:2,alpha:.55});
    this.fog.addChild(new Graphics().circle(0,0,135).fill({color:0xa7e7ff,alpha:.035}),ring(115,0x97eaff,1));
    this.fogflakes = Array.from({length:12}, (_,i) => { const s = new Sprite(frostTextures().particle.texture); s.anchor.set(.5); const a=i*2.399963; const r=40+(i%4)*28; s.position.set(Math.cos(a)*r,Math.sin(a)*r); s.scale.set(.4+i%3*.2); s.alpha=.4; this.fog.addChild(s); return s; });
    this.mist.addChild(base,this.fog); this.mist.visible=false;
  }
  reset() {
    this.lastQ = this.lastE = this.charges = 0; this.castAge = this.pulseAge = 1;
    this.root.visible = this.mist.visible = false;
    for (const companion of this.companions) companion.reset();
  }
  update(actor: Actor, tick: number, dt: number, angle: number, playing: boolean, voltMax = 10, mistRadius = 155) {
    const k = actor.kit, alive = playing && actor.hp>0, q=k.qUntil>tick, e=k.eUntil>tick;
    this.root.visible = alive; this.mist.visible = alive && k.kind===2 && k.mistUntil>tick;
    if (k.qReady>this.lastQ || k.eReady>this.lastE) this.castAge=0;
    this.lastQ=k.qReady; this.lastE=k.eReady;
    if (k.shield<this.charges) this.pulseAge=0; this.charges=k.shield;
    this.castAge+=dt; this.pulseAge+=dt;
    this.cast.visible=k.kind!==3 && this.castAge<.5; this.cast.scale.set(1+this.castAge*4); this.cast.alpha=Math.max(0,1-this.castAge*2);
    this.shieldPulse.visible=k.kind===1 && this.pulseAge<.3; this.shieldPulse.scale.set(1+this.pulseAge); this.shieldPulse.alpha=1-this.pulseAge/.3;
    this.shield.visible=k.kind===1 && k.shield>0; this.shield.alpha=.55+.2*Math.sin(tick*.15);
    this.aura.visible=k.kind===0 && e; this.aura.scale.set(1+.08*Math.sin(tick*.3));
    for(let i=0;i<this.wind.length;i++) { this.wind[i].visible=k.kind===0 && q; this.wind[i].rotation=angle; this.wind[i].scale.set(1+i*.15); this.wind[i].alpha=.3+.3*Math.sin(tick*.3+i)**2; }
    const powered = k.kind===3 && (k.stacks>=voltMax || e);
    this.voltAura.visible=powered; this.voltAura.alpha=.3+.3*Math.sin(tick*.14)**2;
    for(let i=0;i<this.voltBolts.length;i++) { const bolt=this.voltBolts[i], a=tick*.04+i*Math.PI/4; bolt.visible=powered; bolt.position.set(Math.cos(a)*39,Math.sin(a)*39); bolt.rotation=a; bolt.alpha=.4+.6*Math.sin(tick*.3+i)**2; }
    for(let i=0;i<this.dots.length;i++) {
      const dot=this.dots[i]; dot.visible=(k.kind===0 || k.kind===3) && i<k.stacks;
      const a=Math.PI+i*Math.PI/(k.kind===3 ? Math.max(1,voltMax-1) : 29); dot.position.set(Math.cos(a)*34,28+Math.sin(a)*15);
    }
    const label=k.kind===0 && k.stacks>0 ? `${k.stacks} INERTIA` : k.kind===1 && k.shield>0 ? `${k.shield} SHIELD` : k.kind===3 ? (e ? 'OVERVOLTAGE' : `${k.stacks}/${voltMax} CHARGE`) : '';
    if(this.label.text!==label) this.label.text=label;
    while (this.companions.length < Math.min(10012, k.brood)) {
      const companion = new Fly(this.art); companion.scale.set(.4); this.companions.push(companion); this.root.addChild(companion);
    }
    for(let i=0;i<this.companions.length;i++) {
      const f=this.companions[i]; f.visible=k.kind===1 && i<k.brood;
      if(!f.visible) continue;
      let x,y;
      if(q && !k.shield) { const side=(i-(k.brood-1)/2)*52; x=Math.cos(angle)*50-Math.sin(angle)*side; y=Math.sin(angle)*50+Math.cos(angle)*side; }
      else { const a=tick/60*2+i*Math.PI*2/k.brood; const r=k.shield ? 85 : 65; x=Math.cos(a)*r; y=Math.sin(a)*r; }
      f.update(dt,angle,true,0,0,0); f.position.set(x+f.x,y+f.y); f.body.tint=k.shield ? 0xadf49b : q ? 0xffe6a4 : 0xffffff;
    }
    if(this.mist.visible) {
      this.mist.scale.set(mistRadius / 155);
      this.mist.position.set(k.mistX,k.mistY); this.mist.alpha=Math.min(1,(k.mistUntil-tick)/30);
      this.fog.rotation=tick/60*.16;
      for(let i=0;i<this.fogflakes.length;i++) { const s=this.fogflakes[i]; s.rotation=-tick/60*.25; s.alpha=.25+.25*Math.sin(tick*.035+i)**2; }
    }
  }
}

export class BossFrostVfx {
  readonly root = new Container();
  private readonly label=text(19,0xc1f1ff);
  private readonly crystal = new Graphics().poly([-70,-105,-40,-130,15,-118,60,-80,78,15,55,100,-30,120,-75,70]).fill({color:0x81dfff,alpha:.13}).stroke({color:0xb0f2ff,width:3,alpha:.65})
    .poly([-70,-105,15,-118,-15,-15,60,-80]).stroke({color:0xc2f5ff,width:1.5,alpha:.5})
    .poly([-75,70,-15,-15,78,15,55,100,-15,-15,-30,120]).stroke({color:0xc2f5ff,width:1.5,alpha:.5});
  private readonly flakes = Array.from({length:10}, (_,i) => {
    const s=new Sprite(frostTextures().particle.texture); s.anchor.set(.5); s.scale.set(.55+i%3*.2); const a=i*2.399963;
    s.position.set(Math.cos(a)*(65+i%2*15),Math.sin(a)*105); return s;
  });
  constructor() { this.root.eventMode='none'; this.label.y=-151; this.root.addChild(this.crystal,...this.flakes,this.label); }
  update(f: ReturnType<typeof idleFrost>, tick: number, x: number, y: number, visible: boolean, stunned = false) {
    const freeze=f.freezeUntil>tick; this.root.visible=visible && (f.stacks>0 || freeze || !stunned && f.scale<1);
    this.root.position.set(x,y); this.crystal.visible=freeze; this.crystal.alpha=.35+.65*f.freezePower;
    const frozen=freeze && f.freezePower>=.999;
    const label=frozen ? `FROZEN ${((f.freezeUntil-tick)/60).toFixed(1)}s` : `${f.stacks>0 ? `❄ ${f.stacks}  ·  ` : ''}${Math.round((1-f.scale)*100)}% SLOW${freeze ? `  ${((f.freezeUntil-tick)/60).toFixed(1)}s` : ''}`;
    if(this.label.text!==label) this.label.text=label;
    for(let i=0;i<this.flakes.length;i++) { this.flakes[i].visible=i<f.stacks || freeze; this.flakes[i].rotation=tick/60*.3+i; this.flakes[i].alpha=.5+.25*Math.sin(tick*.06+i); }
  }
}
