import { Application, Container, Text } from 'pixi.js';
import { ClassVfx, BossFrostVfx } from '../src/ClassVfx';
import { Fly, flyTextures } from '../src/Fly';
import { CombatVfx } from '../src/CombatVfx';
import { frostTextures } from '../src/EnergyTextures';
import { idleKit, idleQueen, queenDiveTicks, queenPoisonTicks } from '../src/protocol.mjs';
import { world, type Actor } from '../src/store';
import { QueenVfx } from '../src/QueenVfx';

const app=new Application(); await app.init({width:1100,height:620,background:'#160e0a',antialias:true});
document.getElementById('canvas')!.appendChild(app.canvas);
const fly=await flyTextures(), actors: Actor[]=[], effects:ClassVfx[]=[], bodies:Fly[]=[];
for(let i=0;i<3;i++) {
  const actor:Actor={id:i+1,x:200+i*350,y:470,angle:-Math.PI/2,hp:10,seq:0,tongueHitTick:-100,stamina:200,dashUntil:0,invulnerableUntil:0,dashX:0,dashY:0,forcedUntil:0,forcedVx:0,forcedVy:0,kit:{...idleKit(),kind:i}};
  const root=new Container(); root.position.set(actor.x,actor.y); const body=new Fly(fly,i), effect=new ClassVfx(fly);
  app.stage.addChild(effect.mist); root.addChild(body,effect.root); app.stage.addChild(root); actors.push(actor); effects.push(effect); bodies.push(body);
  const label=new Text({text:['ACE FLY','BROODMOTHER','CRYOFLY'][i],style:{fontFamily:'system-ui',fontSize:19,fill:0xe0efcf}}); label.anchor.set(.5); label.position.set(actor.x,570); app.stage.addChild(label);
}
const frost=new BossFrostVfx(); app.stage.addChild(frost.root);
const queen = new QueenVfx(fly); app.stage.addChild(queen.layer);
const queenWorld = { ...world, queen: idleQueen() };
const queenContext = {
  world: queenWorld, displayMotion: 0, dt: 0, clearingCombat: false, cinematic: false,
};
const ice=new CombatVfx({},true), bolt=ice.createProjectile(); app.stage.addChild(bolt,ice.layer); bolt.visible=false;
const actorMap=new Map([[3,{body:{x:900,y:470,alpha:1} as Container}]]);
let tick=0,mode='passive',shotAt=-10000,hit=false;
function preview(next:string) {
  mode=next; tick=0;
  for(const a of actors) { a.kit={...idleKit(),kind:a.id-1,stacks:a.id===1?10:0,brood:a.id===2?3:0};
    if(next==='q') { a.kit.qUntil=a.id===2?0:360; a.kit.qReady=a.id===2?900:720; }
    if(next==='e') { a.kit.eUntil=a.id===2?360:900; a.kit.eReady=a.id===2?1800:2400; }
    if(next!=='passive'&&a.id===2) a.kit.brood=0;
    a.kit.mistX=550; a.kit.mistY=190; a.kit.mistUntil=next==='q'?360:0;
  }
  queen.reset();
  queenWorld.queen=idleQueen();
  if(next==='q') queenWorld.queen.strikes.push({boss:0,owner:2,impactAt:queenDiveTicks,brood:3,originX:550,originY:470,x:550,y:190});
  if(next==='e') queenWorld.queen.shells.push({id:1,owner:2,x:455,y:468,angle:-Math.PI/2,hp:3,maxHp:5});
}
for(const key of ['passive','q','e']) document.getElementById(key)!.onclick=()=>preview(key);
document.getElementById('fire')!.onclick=()=>{shotAt=tick/60;hit=false;ice.fire(3,900,440,-2.5);};
app.ticker.add(t=>{
  const dt=Math.min(.05,t.deltaMS/1000);tick+=dt*60;
  actors.forEach((a,i)=>{bodies[i].update(dt,a.angle,true);effects[i].update(a,tick,dt,a.angle,true);});
  if(tick>=queenDiveTicks+queenPoisonTicks) queenWorld.queen.strikes.length=0;
  queenWorld.motionTick=Math.floor(tick); queenContext.displayMotion=tick; queenContext.dt=dt;
  queen.update(queenContext);
  frost.update({stacks:mode==='e'?0:10,freezeUntil:mode==='e'?300:0,freezePower:mode==='e'?1:0,scale:mode==='e'&&tick<300?0:mode==='q'?.35:.7},tick,550,190,true);
  const age=tick/60-shotAt; bolt.visible=age>=.22&&age<.45;
  const progress=Math.max(0,Math.min(1,(age-.22)/.23));bolt.position.set(900-350*progress,440-250*progress);bolt.rotation=Math.atan2(-250,-350);
  if(age>=.45&&age<.98&&!hit){hit=true;ice.hit({id:1,x:550,y:190,angle:0,damage:1.4,tick:0,boss:0,kind:2});}
  ice.update(dt,actorMap);
});
document.getElementById('checks')!.onclick=()=>{
  const atlas=frostTextures(), probe=new ClassVfx(fly), a={...actors[1],kit:{...idleKit(),kind:1,brood:3}};
  const rigs=probe.root.children.filter(c=>c instanceof Fly) as Fly[];
  let orbitPassed=rigs.length===12;
  const orbit:number[]=[];
  for(const count of [3,12]) {
    a.kit.brood=count; probe.update(a,0,0,0,true);
    const active=rigs.filter(f=>f.visible);
    orbit.push(...active.map(f=>Math.hypot(f.x,f.y)));
    orbitPassed &&= active.length===count && active.every(f=>Math.abs(Math.hypot(f.x,f.y)-65)<.001);
  }
  probe.root.destroy({children:true,texture:false});probe.mist.destroy({children:true,texture:false});
  const pooled=new CombatVfx({},true), hit={id:1,x:100,y:100,angle:0,damage:1000000.1,tick:0,boss:0,kind:2};
  for(let cycle=0;cycle<100;cycle++) {for(let i=0;i<150;i++)pooled.hit(hit);pooled.update(1,new Map());}
  const poolPassed=pooled.stats.impactAllocated===96&&pooled.stats.impacts===0;
  pooled.layer.destroy({children:true,texture:false});
  for(let i=0;i<100;i++) {const v=new ClassVfx(fly);v.root.destroy({children:true,texture:false});v.mist.destroy({children:true,texture:false});const b=new BossFrostVfx();b.root.destroy({children:true,texture:false});}
  const cachePassed=frostTextures()===atlas&&!atlas.bolt.texture.destroyed&&!fly.body.destroyed;
  document.getElementById('result')!.textContent=JSON.stringify({passed:orbitPassed&&poolPassed&&cachePassed,orbit,orbitPassed,after100PoolCycles:pooled.stats,cachePassed},null,2);
};
preview('passive');
