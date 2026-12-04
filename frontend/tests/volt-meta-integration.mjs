// Disposable OIDC fixture only: dash/full-charge milestones and authoritative lightning.
import assert from 'node:assert/strict';
import { DatabaseSync } from 'node:sqlite';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { Client, base } from './client.mjs';
const provider=process.env.GAME_TEST_AUTH_URL, data=process.env.GAME_TEST_DATA;
if(!provider || !data) throw Error('Use the isolated auth-server fixture.');
const relative=path.relative(fileURLToPath(new URL('../../.tools/',import.meta.url)),path.resolve(data));
if(relative.startsWith('..') || path.isAbsolute(relative) || !path.basename(data).startsWith('auth-fixture-')) throw Error('Expected an isolated auth-fixture directory.');
const peers=[];
const login=()=>fetch(provider+'/fixture/login?role=admin').then(r=>r.json());
const api=(auth, selected)=>fetch(base+'/api/progression/me',{method:selected?'PUT':'GET',headers:{Cookie:auth.cookie,Origin:base,'X-CSRF-Token':auth.csrfToken,'Content-Type':'application/json'},body:selected?JSON.stringify({selected}):undefined});
function seed(id,ticks,charges) {
  const db=new DatabaseSync(path.join(data,'data/game.sqlite'));
  try {db.exec('PRAGMA busy_timeout=5000');db.prepare('INSERT INTO meta_progress(user_id,volt_full_ticks,volt_dash_charges) VALUES(?,?,?) ON CONFLICT(user_id) DO UPDATE SET volt_full_ticks=excluded.volt_full_ticks,volt_dash_charges=excluded.volt_dash_charges').run(id,ticks,charges);} finally {db.close();}
}
async function fight(auth) {
  const c=new Client();c.cookie=auth.cookie;peers.push(c);await c.open();c.send({type:'create'});await c.wait(v=>v.room);
  c.send({type:'class',class:'VOLT'});
  c.send({type:'settings',settings:{playerHp:1000,mentorHp:1000000,mentorSpeed:0,playerDamage:999,playerRate:100,playerDashCost:0,
    damage:{mentorBeam:0,mentorTorpedo:0,mentorAura:0,mentorEye:0,alexanderPlane:0},classes:{voltDamageMultiplier:100}}});
  await c.wait(v=>v.room.players.find(p=>p.id===v.id)?.class==='VOLT' && v.room.settings.mentorSpeed===0);
  c.send({type:'match',mode:'BOSS',boss:'MENTOR'});await c.wait(v=>v.room.selectedBoss==='MENTOR');
  c.send({type:'start'});await c.waitForCombat();return c;
}
const skill=(c,slot)=>c.send({type:'skill',epoch:c.room.epoch,slot,x:c.frame.bossX,y:c.frame.bossY});
const actor=c=>c.frame.actors.find(a=>a.id===c.id);
async function leave(c) {c.send({type:'leave'});await c.wait(v=>v.messages.some(m=>m.type==='left'));await c.close();}
try {
  const auth=await login();seed(auth.user.id,17999,299);
  assert.equal((await api(auth,'ARC_CANNON')).status,409);
  const c=await fight(auth);
  c.send({type:'input',epoch:c.room.epoch,seq:++c.seq,dx:1,dy:0,x:1800,y:900,fire:false,dash:true});
  await c.wait(v=>actor(v).kit.stacks===1);c.send({type:'input',epoch:c.room.epoch,seq:++c.seq,dx:0,dy:0,x:1800,y:900,fire:false,dash:false});
  skill(c,'E');await c.wait(v=>actor(v).kit.stacks===10);
  assert.equal((await (await api(auth)).json()).voltFullTicks,17999);
  assert.equal((await (await api(auth)).json()).voltDashCharges,299);
  await c.wait(v=>v.frame.motionTick>5);
  c.send({type:'surrender'});await c.wait(v=>v.room.state==='DEFEAT');
  await c.wait(v=>v.messages.some(m=>m.type==='achievements' && m.completed.includes('CHARGED_UP') && m.completed.includes('STATIC_BUILDUP')));
  const saved=await (await api(auth)).json();assert.ok(saved.voltFullTicks>=18000);assert.equal(saved.voltDashCharges,300);
  assert.equal((await api(auth,'ARC_CANNON')).status,409);await leave(c);
  assert.equal((await api(auth,'STATIC_FIELD')).status,200);
  const field=await fight(auth);
  field.send({type:'input',epoch:field.room.epoch,seq:++field.seq,dx:1,dy:0,x:1800,y:900,fire:false,dash:true});
  await field.wait(v=>v.frame.volt.effects.some(e=>e.kind===3));assert.equal(field.room.settings.classes.voltStaticDamage,0);
  await leave(field);
  const advanced=await login();seed(advanced.user.id,90000,1500);
  assert.equal((await api(advanced,'RETURN_CURRENT')).status,200);
  const ray=await fight(advanced), timer=setInterval(()=>ray.input(0,0,ray.frame.bossX,ray.frame.bossY,true),50);
  try {
    await ray.wait(v=>v.frame.arc.some(s=>s.id===v.id && s.until>v.frame.motionTick && s.mode===2));
    await ray.wait(v=>v.frame.impacts.some(h=>h.id<0 && h.kind===9 && h.damage>0));
    const before={tick:ray.frame.motionTick,hp:ray.frame.bossHp};
    await ray.wait(v=>v.frame.motionTick>=before.tick+60);
    const damage=before.hp-ray.frame.bossHp, expected=4.5*(ray.frame.motionTick-before.tick)/60;
    assert.ok(Math.abs(damage-expected)<.21,`Return Current must deal 4.5 DPS: ${damage} vs ${expected}`);
    skill(ray,'E');await ray.wait(v=>v.frame.arc.some(s=>s.powered===1));
    assert.equal(ray.spawned,0);
    const late=new Client();peers.push(late);await late.open();late.send({type:'join',code:ray.room.code});await late.wait(v=>v.frame?.arc.length);
    assert.ok(late.initialFrame.arc.some(s=>s.id===ray.id && s.powered===1));assert.deepEqual(late.initialFrame.volt.effects,[]);
  } finally {clearInterval(timer);}
  await leave(ray);assert.equal((await api(advanced,'BREAKDOWN')).status,200);
  const breakdown=await fight(advanced);skill(breakdown,'E');await breakdown.wait(v=>actor(v).kit.stacks===10);
  breakdown.send({type:'input',epoch:breakdown.room.epoch,seq:++breakdown.seq,dx:1,dy:0,x:1800,y:900,fire:false,dash:true});
  await breakdown.wait(v=>v.frame.volt.effects.some(e=>e.kind===4));assert.equal(actor(breakdown).kit.stacks,10);
  await leave(breakdown);
  console.log('Volt meta: actual dash/full-charge counters, post-match unlocks, selection locks, zero-base field, continuous return DPS, charged appearance, late snapshots and full-charge Breakdown passed.');
} finally {await Promise.all(peers.map(c=>c.close()));}
