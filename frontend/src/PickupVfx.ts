import { MAX_PLAYERS } from './protocol.mjs';
import { Assets, Container, Graphics, Sprite, type Texture } from 'pixi.js';
import { pickupIcon, pickupKinds } from './Pickups';
import { Fly, type flyTextures } from './Fly';
import { world } from './store';
import { sharedLoad } from './sharedLoad.mjs';

export const pickupTextures = sharedLoad(() => Promise.all(pickupKinds.map((_,kind)=>Assets.load<Texture>(pickupIcon(kind)))));
type DropView = { root:Container; icon:Sprite; kind:number };
/** Small bounded pools, with shared SVG textures retained across arena remounts. */
export class PickupVfx {
  readonly layer=new Container();
  private drops=new Map<number,DropView>();
  private free:DropView[]=[];
  private decoys=new Map<number,{ fly:Fly; ring:Graphics; trails:Sprite[] }>();
  private bombs=new Map<number,{ icon:Sprite; ring:Graphics }>();
  private bombPool:{ icon:Sprite; ring:Graphics }[]=[];
  constructor(private textures:Texture[],private fly:Awaited<ReturnType<typeof flyTextures>>) { this.layer.eventMode='none'; }
  get stats() {return {drops:this.drops.size,dropViews:this.drops.size+this.free.length,decoys:this.decoys.size,bombs:this.bombs.size,bombViews:this.bombs.size+this.bombPool.length};}
  reset() {
    for (const view of this.drops.values()) { view.root.visible=false; this.free.push(view); }
    this.drops.clear();
    for (const view of this.bombs.values()) { view.icon.visible=view.ring.visible=false; this.bombPool.push(view); }
    this.bombs.clear();
    for (const view of this.decoys.values()) {
      view.fly.destroy({children:true,texture:false}); view.ring.destroy();
      for (const trail of view.trails) trail.destroy({texture:false});
    }
    this.decoys.clear();
  }
  update(tick:number,dt:number) {
    const state=world.pickups;
    for (const [id,v] of this.decoys) if (!state.buffs.some(b=>b.id===id)) {
      v.fly.destroy({children:true});v.ring.destroy();for (const trail of v.trails) trail.destroy();this.decoys.delete(id);
    }
    for (const [id,v] of this.drops) if (!state.drops.some(d=>d.id===id)) { v.root.visible=false; this.free.push(v); this.drops.delete(id); }
    for (const d of state.drops) {
      let v=this.drops.get(d.id);
      if (!v) {
        if (this.drops.size>=48) break;
        v=this.free.pop();
        if (!v) {
          const root=new Container();
          const icon=new Sprite(); icon.anchor.set(.5);
          root.addChild(icon); this.layer.addChild(root); v={root,icon,kind:-1};
        }
        this.drops.set(d.id,v); v.root.visible=true;
      }
      if (v.kind!==d.kind) { v.kind=d.kind; v.icon.texture=this.textures[d.kind]; v.icon.width=v.icon.height=d.kind===0?44:52; }
      v.root.position.set(d.x,d.y); v.icon.y=Math.sin(tick*.075+d.id)*3; v.root.alpha=d.until-tick<180 ? .55+.45*Math.sin(tick*.2)**2 : 1;
    }
    for (const b of state.buffs) {
      if (!this.decoys.has(b.id) && (b.decoyUntil>0 || b.trailCount>0) && this.decoys.size<MAX_PLAYERS) {
        const fly=new Fly(this.fly); fly.alpha=.65; fly.body.tint=0xffc56c;
        const ring=new Graphics().circle(0,0,220).stroke({color:0xffd58b,width:4});
        const trails=Array.from({length:6},()=>{const s=new Sprite(this.textures[6]);s.anchor.set(.5);s.width=s.height=65;return s;});
        this.layer.addChild(ring,...trails,fly); this.decoys.set(b.id,{fly,ring,trails});
      }
    }
    for (const [id,v] of this.decoys) {
      const b=state.buffs.find(b=>b.id===id);
      v.fly.visible=!!b && tick<b.decoyUntil; v.ring.visible=!!b && b.decoyUntil>0 && tick>=b.decoyUntil && tick<b.decoyUntil+30;
      if (b) {
        v.fly.update(dt,-Math.PI/2,true,0,0,0,0xffc56c); v.fly.position.x+=b.decoyX; v.fly.position.y+=b.decoyY;
        v.ring.position.set(b.decoyX,b.decoyY); const age=(tick-b.decoyUntil)/30; v.ring.scale.set(Math.max(.01,age)); v.ring.alpha=1-age;
      }
      for (let i=0;i<6;i++) { const s=v.trails[i];s.visible=!!b && i<b.trailCount && tick>=b.rewindTick && tick<b.rewindTick+45;
        if (b) { s.position.set(b.trail[i*2],b.trail[i*2+1]); s.alpha=(1-(tick-b.rewindTick)/45)*(.2+i*.1); }
      }
    }
    for (const [id,v] of this.bombs) if (!state.nukes.some(n=>n.id===id)) {v.icon.visible=v.ring.visible=false;this.bombPool.push(v);this.bombs.delete(id);}
    for (const n of state.nukes) {
      let v=this.bombs.get(n.id);
      if (!v) {
        if (this.bombs.size>=16) break;
        v=this.bombPool.pop();
        if (!v) {const icon=new Sprite(this.textures[2]);icon.anchor.set(.5);icon.width=icon.height=100;icon.rotation=-Math.PI/6;
          const ring=new Graphics().circle(0,0,180).fill({color:0xffc66b,alpha:.22}).stroke({color:0xffecb0,width:8});this.layer.addChild(icon,ring);v={icon,ring};}
        this.bombs.set(n.id,v);
      }
      const age=(tick-n.land)/60;v.icon.visible=age<0;v.icon.position.set(n.x,n.y+Math.min(0,age)*850);
      v.ring.visible=age>=0 && age<1;v.ring.position.set(n.x,n.y);v.ring.scale.set(Math.max(.01,age*2));v.ring.alpha=Math.max(0,1-age);
    }
  }
}
