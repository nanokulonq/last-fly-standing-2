import { Application } from 'pixi.js';
import { flyTextures } from '../src/Fly';
import { PickupVfx, pickupTextures } from '../src/PickupVfx';
import { idlePickups } from '../src/protocol.mjs';
import { world } from '../src/store';

const app=new Application();await app.init({width:1920,height:1080,background:'#160e0a',antialias:true,preference:'webgl'});
document.querySelector('#canvas')!.appendChild(app.canvas);
const icons=await pickupTextures(),fly=await flyTextures();let renderer=new PickupVfx(icons,fly);app.stage.addChild(renderer.layer);
const assert=(ok:boolean,label:string)=>{if(!ok)throw new Error(label);};
for(let cycle=0;cycle<100;cycle++) {
  world.pickups.drops=Array.from({length:48},(_,i)=>({id:cycle*48+i+1,kind:i%10,x:120+i%8*220,y:100+Math.floor(i/8)*130,until:1800}));
  world.pickups.nukes=Array.from({length:16},(_,i)=>({id:cycle*16+i+1,boss:0,x:300+i*75,y:950,land:45}));
  renderer.update(1,1/60);assert(renderer.stats.dropViews===48&&renderer.stats.bombViews===16,'Saturation allocated beyond caps');
}
world.pickups=idlePickups();renderer.update(1,0);assert(renderer.stats.drops===0&&renderer.stats.bombs===0,'Cleared views still active');
renderer.layer.destroy({children:true});
for(let cycle=0;cycle<100;cycle++) {
  renderer=new PickupVfx(icons,fly);app.stage.addChild(renderer.layer);
  world.pickups.drops=[{id:1,kind:cycle%10,x:100,y:100,until:1800}];renderer.update(0,0);renderer.layer.destroy({children:true});
}
assert(await pickupTextures()===icons&&icons.every(t=>!t.destroyed&&!t.source.destroyed),'Shared icon cache did not survive remounts');
renderer=new PickupVfx(icons,fly);app.stage.addChild(renderer.layer);
world.pickups.drops=Array.from({length:10},(_,kind)=>({id:kind+1,kind,x:220+kind%5*360,y:200+Math.floor(kind/5)*240,until:999999}));
world.pickups.buffs=[{id:1,flags:0,coffeeUntil:0,ghostUntil:0,decoyUntil:999999,decoyX:400,decoyY:800,rewindTick:0,trailCount:6,lastKind:0,lastTick:0,trail:[700,800,800,780,900,810,1000,790,1100,800,1200,780]}];
world.pickups.nukes=[{id:1,boss:0,x:1500,y:850,land:45}];let tick=0;
renderer.update(0,0);
const copy=renderer.layer.getChildByLabel('fly');
assert(!!copy&&Math.abs(copy.x-400)<.01&&Math.abs(copy.y-800)<=2.5,'Decoy animation moved its world anchor');
app.ticker.add(()=>{tick=(tick+app.ticker.deltaMS*.06)%105;world.pickups.buffs[0].rewindTick=Math.floor(tick/45)*45;renderer.update(tick,app.ticker.deltaMS/1000);});
document.querySelector('#result')!.textContent='PASS: all ten supplied/custom icons; correct decoy world anchor; 100 saturated replacement cycles at 48 drop and 16 bomb views; empty-state cleanup; 100 shared-texture-preserving remounts.';
