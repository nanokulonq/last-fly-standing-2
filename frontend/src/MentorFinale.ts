import { Container, Graphics, Sprite, Text, Texture } from 'pixi.js';
import { mentorPlanes, type MentorFrame } from './store';
import type { ViewFrame } from './views/types';
import { ARENA_WIDTH, ARENA_HEIGHT } from './arenaGeometry.mjs';

type Eyes = MentorFrame['mentorEyes'];
class EyeView {
  readonly root = new Container();
  private readonly rays = Array.from({ length: 2 }, () => {
    const root = this.root.addChild(new Container());
    const layers = [0xff2028, 0xff3a35, 0xffe0dc].map(color => {
      const s = root.addChild(new Sprite(Texture.WHITE)); s.tint = color; s.anchor.set(0, .5); return s;
    });
    return { root, layers };
  });
  private readonly marker = this.root.addChild(new Graphics().circle(0, 0, 35).stroke({ color: 0xff625c, width: 3 })
    .moveTo(-45, 0).lineTo(45, 0).moveTo(0, -45).lineTo(0, 45).stroke({ color: 0xff625c, width: 2 }));
  update(s: Eyes, x: number, y: number, facing: number, assistant: boolean, visible: boolean) {
    this.root.visible = visible && s.phase !== 0;
    this.marker.visible = s.phase === 1;
    this.marker.position.set(s.strikeX, s.strikeY); this.marker.alpha = s.locked ? 1 : .55;
    for (let i=0;i<2;i++) {
      const ray = this.rays[i], ox = x + (assistant ? (i ? 11.7 : -12.35) : (i ? 11.05 : -9.75)) * facing;
      const oy = y - (assistant ? 62.4 : 61.75), a = s.phase === 2 ? (i ? s.right : s.left) : Math.atan2(s.strikeY-oy, s.strikeX-ox);
      const dx=Math.cos(a), dy=Math.sin(a);
      const length = Math.min(Math.abs(((dx<0?0:ARENA_WIDTH)-ox)/dx), Math.abs(((dy<0?0:ARENA_HEIGHT)-oy)/dy));
      ray.root.position.set(ox,oy); ray.root.rotation=a;
      for (let j=0;j<3;j++) {
        const sprite=ray.layers[j]; sprite.width=length; sprite.height=[26,12,4][j];
        sprite.alpha=s.phase===2?[.25,1,1][j]:[.02,.08,.2][j];
      }
    }
  }
}
function heart() {
  return new Graphics().moveTo(0, 5).bezierCurveTo(-22,-7,-13,-20,0,-10).bezierCurveTo(13,-20,22,-7,0,5).fill(0xff4869);
}
export class AlexanderRig extends Container {
  private readonly pilot: Container;

  constructor(art: { alexander: Texture; table: Texture }) {
    super();
    this.pivot.set(250, 265);
    const table = this.addChild(new Sprite(art.table));
    table.position.set(126, 235);
    table.width = 245; table.height = 95;
    this.pilot = this.addChild(new Container());
    this.pilot.pivot.set(250, 260); this.pilot.position.set(250, 260);
    const character = this.pilot.addChild(new Sprite(art.alexander));
    character.position.set(108, 0);
    character.width = 270; character.height = 268;
  }

  pose(time: number, neutral: boolean) {
    const cycle = (1 - Math.cos(time * Math.PI)) / 2;
    this.rotation = neutral ? 0 : (-3 + 6 * cycle) * Math.PI / 180;
    this.y = 105 + (neutral ? 0 : -5 - 18 * cycle);
    this.pilot.rotation = neutral ? 0 : (2 - 4 * cycle) * Math.PI / 180;
  }
}

export class MentorFinaleView {
  readonly body = new Container(); readonly effects = new Container(); readonly flights = new Container();
  private readonly craft: AlexanderRig;
  private readonly transfer = this.effects.addChild(new Container());
  private readonly link = this.transfer.addChild(new Sprite(Texture.WHITE));
  private readonly hearts = Array.from({length: 9},()=>this.transfer.addChild(heart()));
  private readonly ghosts = ['топ','литерал литералов','Джалал Аюбов','77_Г','Тимур'].map(name=> {
    const root=this.effects.addChild(new Container());
    root.addChild(new Graphics().moveTo(-28,30).lineTo(-28,-7).bezierCurveTo(-28,-52,28,-52,28,-7)
      .lineTo(28,30).lineTo(14,21).lineTo(0,32).lineTo(-14,21).closePath().fill({color:0xc2f4ff,alpha:.8})
      .stroke({color:0xf1ffff,width:2}).ellipse(-10,-9,4,7).ellipse(10,-9,4,7).fill(0x415a83));
    const label=root.addChild(new Text({text:name,style:{fontFamily:'system-ui',fontSize:21,fontWeight:'bold',fill:0xe6fcff,stroke:{color:0x172b46,width:4}}}));
    label.anchor.set(.5); label.y=-65; return root;
  });
  private readonly primary = new EyeView(); private readonly secondary = new EyeView();
  private readonly active = new Map<number,Sprite>(); private readonly pool: Sprite[]=[];
  constructor(private readonly art: {alexander:Texture;table:Texture;plane:Texture}) {
    this.craft = this.body.addChild(new AlexanderRig(art));
    this.link.tint=0xf02c50; this.link.anchor.set(0,.5); this.link.height=4;
    this.effects.addChild(this.primary.root,this.secondary.root); this.reset();
  }
  reset() {
    this.body.visible=this.effects.visible=this.flights.visible=false;
    for(const s of this.active.values()){s.visible=false;this.pool.push(s);} this.active.clear();
  }
  update(c:ViewFrame) {
    const s=c.world.mentor;
    if(!s){this.reset();return;}
    const cinematic=s.phase===1||s.phase===3, age=(c.world.tick-s.started)/60+c.extrapolate;
    this.body.visible=s.phase>0 && (s.assistantHp>0||cinematic) && c.world.tick>=0;
    this.effects.visible=c.living; this.flights.visible=c.living&&!cinematic;
    this.body.position.set(s.assistantX,s.assistantY); this.body.scale.set(.65*s.assistantFacing,.65);
    // The supplied craft/pilot counterbalance uses a two-second ease-in-out cycle.
    // Hold a neutral pose during lasers so the authoritative eye origins stay exact.
    this.craft.pose(s.flightTime, s.assistantEyes.phase !== 0);
    this.transfer.visible=s.phase===1&&age>=4.5&&age<6.5;
    const dx=c.bossX-s.assistantX,dy=c.bossY-s.assistantY;
    this.link.position.set(s.assistantX,s.assistantY-35); this.link.width=Math.hypot(dx,dy); this.link.rotation=Math.atan2(dy,dx);
    for(let i=0;i<this.hearts.length;i++) {
      const t=(age*.5+i/this.hearts.length)%1;
      this.hearts[i].position.set(s.assistantX+dx*t,s.assistantY-35+dy*t+Math.sin(age*5+i)*8);
      this.hearts[i].scale.set(.7+.2*Math.sin(age*8+i));
    }
    this.ghosts.forEach((g,i)=> {
      const t=(age-i*1.5)/1.5; g.visible=s.phase===3&&t>=0&&t<1;
      const x=i===4?s.assistantX:c.bossX,y=i===4?s.assistantY:c.bossY;
      const a=i*2.4, radius=460*(1-t*t*(3-2*t));
      g.position.set(Math.max(45,Math.min(ARENA_WIDTH-45,x+Math.cos(a)*radius)),Math.max(80,Math.min(ARENA_HEIGHT-50,y+Math.sin(a)*radius)));
      g.alpha=Math.min(1,t*6,(1-t)*5); g.scale.set(.7+.3*(1-t));
    });
    this.primary.update(s.mentorEyes,c.bossX,c.bossY,s.facing,false,c.living&&!cinematic&&c.world.bossHp>0);
    this.secondary.update(s.assistantEyes,s.assistantX,s.assistantY,s.assistantFacing,true,c.living&&!cinematic&&s.assistantHp>0);
    for(const [id,sprite] of this.active) if(!mentorPlanes.has(id)){sprite.visible=false;this.pool.push(sprite);this.active.delete(id);}
    for(const [id,f] of mentorPlanes) {
      let sprite=this.active.get(id);
      if(!sprite && this.active.size<128){sprite=this.pool.pop()??new Sprite(this.art.plane);sprite.anchor.set(.5);if(!sprite.parent)this.flights.addChild(sprite);this.active.set(id,sprite);}
      if(!sprite)continue;
      const t=Math.max(0,(c.displayMotion-f.tick)/60); sprite.visible=true; sprite.position.set(f.x+f.vx*t,f.y+f.vy*t);sprite.rotation=f.angle+c.displayMotion*.18;
    }
  }
}
