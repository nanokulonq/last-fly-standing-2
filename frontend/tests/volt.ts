import { Application, Container } from 'pixi.js';
import { Fly, flyTextures } from '../src/Fly';
import { VoltVfx, voltTextures } from '../src/VoltVfx';
import { BossStunVfx, VoltSkillVfx } from '../src/VoltSkillVfx';
import { ClassVfx } from '../src/ClassVfx';
import { idleKit } from '../src/protocol.mjs';
import type { Actor } from '../src/store';

const app = new Application(); await app.init({ width: 900, height: 420, background: '#160e0a', antialias: true, preference: 'webgl' });
document.getElementById('canvas')!.appendChild(app.canvas);
const art = await voltTextures(), skins = await flyTextures(), volt = new VoltVfx(art);
const body = new Container(), visual = new Fly(skins, 3); body.position.set(130, 230); body.addChild(visual);
const actors = new Map([[1, { body, visual }]]), bolt = volt.createProjectile(); bolt.visible = false;
const skills = new VoltSkillVfx(art), stun = new BossStunVfx(art), kitView = new ClassVfx(skins);
const actor = { kit: { ...idleKit(), kind: 3 }, hp: 10 } as Actor;
body.addChild(kitView.root); app.stage.addChild(body, bolt, volt.layer, skills.layer, stun.root);
let elapsed = 0, shotAt = -10, hit = false, empowered = false, stunUntil = 0;
document.getElementById('fire')!.onclick = () => { shotAt = elapsed; hit = false; empowered = actor.kit.stacks === 10; volt.fire(1, body.x, body.y, 0); };
document.getElementById('spark')!.onclick = () => { actor.kit.stacks = Math.max(0,actor.kit.stacks-2); stunUntil=elapsed*60+60; skills.trigger({owner:1,kind:0,tick:0,x:body.x,y:body.y,fromX:body.x,fromY:body.y,radius:200}); };
document.getElementById('blink')!.onclick = () => { const fromX=body.x; body.x=fromX<450?680:130; stunUntil=elapsed*60+60; skills.trigger({owner:1,kind:1,tick:0,x:body.x,y:body.y,fromX,fromY:body.y,radius:200}); };
document.getElementById('overvoltage')!.onclick = () => { actor.kit.stacks=10; actor.kit.eUntil=elapsed*60+600; skills.trigger({owner:1,kind:2,tick:0,x:body.x,y:body.y,fromX:body.x,fromY:body.y,radius:200}); };
app.ticker.add(t => {
  const dt = t.deltaMS / 1000; elapsed += dt;
  visual.update(dt, 0, true, volt.recoilFor(1), volt.options.recoilDistance, volt.options.recoilDegrees);
  const age = elapsed - shotAt; bolt.visible = age >= 0 && age < .5;
  if (bolt.visible) { bolt.position.set(130 + age * 1100, 230); volt.updateProjectile(bolt, age, 1100, empowered); }
  if (!hit && age >= .5 && age < .93) { hit = true; volt.hit({ id: 1, x: 680, y: 230, angle: 0, damage: empowered?4.8:2.4, tick: 0, boss: 0, kind: empowered?4:3 }); }
  volt.update(dt, actors); skills.update(dt); kitView.update(actor,elapsed*60,dt,0,true); stun.update(stunUntil,elapsed*60,680,230,true);
});
document.getElementById('checks')!.onclick = async () => {
  const probe = new VoltVfx(art), impact = { id: 1, x: 500, y: 180, angle: 0, damage: 1.4, tick: 0, boss: 0, kind: 3 };
  for (let i = 0; i < 150; i++) probe.hit(impact);
  const saturated = probe.stats.impacts === 96 && probe.stats.impactAllocated === 96;
  for (let i = 1; i < 50; i++) probe.fire(i, 0, 0, 0);
  const muzzleBound = probe.stats.muzzles === 32;
  probe.reset(); probe.fire(1, 0, 0, 0); probe.fire(1, 0, 0, 0);
  const coalesced = probe.stats.muzzles === 1;
  probe.update(.1, actors);
  const muzzle = probe.layer.children.find(c => c.visible && c.children.length === 5)!;
  const attached = Math.abs(muzzle.x - (body.x + visual.x + 35)) < .001 && Math.abs(muzzle.y - (body.y + visual.y)) < .001;
  probe.update(1, actors);
  const expired = probe.stats.muzzles === 0 && probe.recoilFor(1) === 0;
  probe.fire(1, 0, 0, 0); probe.update(.01, new Map());
  const departed = probe.stats.muzzles === 0;
  for (let cycle = 0; cycle < 100; cycle++) { for (let i = 0; i < 150; i++) probe.hit(impact); probe.update(1, actors); }
  const reused = probe.stats.impactAllocated === 96 && probe.stats.impacts === 0;
  probe.reset(); probe.layer.destroy({ children: true, texture: false });
  for (let i = 0; i < 100; i++) {
    const remount = new VoltVfx(await voltTextures()), shot = remount.createProjectile(); remount.updateProjectile(shot, .1);
    shot.destroy({ children: true, texture: false }); remount.layer.destroy({ children: true, texture: false });
  }
  const cached = await voltTextures() === art && Object.values(art).every(t => !t.destroyed);
  const skillProbe=new VoltSkillVfx(art), event={owner:1,kind:1,tick:0,x:680,y:230,fromX:130,fromY:230,radius:200};
  for(let i=0;i<100;i++) skillProbe.trigger(event);
  const skillsBounded=skillProbe.stats.active===32;
  for(let cycle=0;cycle<100;cycle++) { skillProbe.update(1); for(let i=0;i<100;i++) skillProbe.trigger(event); }
  skillProbe.reset(); const skillsReused=skillProbe.stats.allocated===32&&skillProbe.stats.active===0;
  const poweredShot=volt.createProjectile(); volt.updateProjectile(poweredShot,.1,500,true);
  const poweredVisible=poweredShot.children[9].visible; volt.updateProjectile(poweredShot,.1,500,false);
  const powerResets=poweredVisible&&!poweredShot.children[9].visible;
  poweredShot.destroy({children:true,texture:false}); skillProbe.layer.destroy({children:true,texture:false});
  document.getElementById('result')!.textContent = JSON.stringify({ passed: saturated && muzzleBound && coalesced && attached && expired && departed && reused && cached && skillsBounded && skillsReused && powerResets, saturated, muzzleBound, coalesced, attached, expired, departed, reused, cached, skillsBounded, skillsReused, powerResets }, null, 2);
};
