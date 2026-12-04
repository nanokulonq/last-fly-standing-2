// Disposable auth fixture only: actual hearts, post-match commits and both parasite weapons.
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
const pause=ms=>new Promise(r=>setTimeout(r,ms));
const login=()=>fetch(provider+'/fixture/login?role=admin').then(r=>r.json());
const api=(auth, selected)=>fetch(base+'/api/progression/me',{method:selected?'PUT':'GET',headers:{Cookie:auth.cookie,Origin:base,'X-CSRF-Token':auth.csrfToken,'Content-Type':'application/json'},body:selected?JSON.stringify({selected}):undefined});
function seed(id, healing, total, hearts) {
  const db=new DatabaseSync(path.join(data,'data/game.sqlite'));
  try {db.exec('PRAGMA busy_timeout=5000');db.prepare('INSERT INTO meta_progress(user_id,slow_ticks,shots,selected,symbiote_heart_healing,symbiote_healing,symbiote_hearts) VALUES(?,180000,10000,\'SNOW_II\',?,?,?)').run(id,healing,total,hearts);} finally {db.close();}
}
async function fight(auth, overrides={}) {
  const c=new Client();c.cookie=auth.cookie;peers.push(c);await c.open();c.send({type:'create'});await c.wait(v=>v.room);
  c.send({type:'class',class:'SYMBIOTE'});
  c.send({type:'settings',settings:{playerHp:1000,playerSpeed:1000,mentorHp:1000000,mentorSpeed:0,playerDamage:1,playerRate:10,pickupHeartInterval:.25,
    damage:{mentorBeam:0,mentorTorpedo:0,mentorAura:0,mentorEye:0,alexanderPlane:0},
    classes:{symbioteQHealthCost:100,symbioteQDamageBonusPercent:0,symbioteDamageMultiplier:0},...overrides}});
  await c.wait(v=>v.room.settings.mentorSpeed===0||v.messages.some(m=>m.type==='error'));
  assert.equal(c.messages.find(m=>m.type==='error'),undefined,'Valid fixture settings');
  c.send({type:'match',mode:'BOSS',boss:'MENTOR'});await c.wait(v=>v.room.selectedBoss==='MENTOR');
  c.send({type:'start'});await c.waitForCombat();
  c.send({type:'skill',epoch:c.room.epoch,slot:'Q',x:c.frame.bossX,y:c.frame.bossY});await c.wait(v=>v.frame.actors.find(a=>a.id===v.id).hp<1000);
  return c;
}
async function heart(c) {
  const before=c.frame.actors.find(a=>a.id===c.id).hp;
  const move=setInterval(()=>{
    const actor=c.frame.actors.find(a=>a.id===c.id), drops=c.frame.pickups.drops.filter(d=>d.kind===0);
    const drop=drops.sort((a,b)=>Math.hypot(a.x-actor.x,a.y-actor.y)-Math.hypot(b.x-actor.x,b.y-actor.y))[0];
    c.input(drop?drop.x-actor.x:0,drop?drop.y-actor.y:0,c.frame.bossX,c.frame.bossY,false);
  },60);
  try {await c.wait(v=>v.frame.actors.find(a=>a.id===v.id).hp>before,20000);} finally {clearInterval(move);c.input(0,0,c.frame.bossX,c.frame.bossY,false);}
}
async function leave(c, achievements=false) {c.send({type:'surrender'});await c.wait(v=>v.room.state==='DEFEAT');if(achievements) await c.wait(v=>v.messages.some(m=>m.type==='achievements'));c.send({type:'leave'});await c.wait(v=>v.messages.some(m=>m.type==='left'));await c.close();}
try {
  const auth=await login();seed(auth.user.id,9999,49999,99);
  const c=await fight(auth);await heart(c);
  const pending=await (await api(auth)).json();assert.equal(pending.symbioteHeartHealing,9999);assert.equal(pending.symbioteHearts,99);
  await leave(c,true);await c.wait(v=>v.messages.some(m=>m.type==='achievements'));
  const completed=c.messages.find(m=>m.type==='achievements').completed;
  assert.ok(['SELF_NOURISHMENT','INSATIABLE_APPETITE','NOURISHING_COLONY'].every(id=>completed.includes(id)));
  for(const node of ['LEECH','INSATIABLE']) {
    const result=await api(auth,node);assert.equal(result.status,200);const selected=await result.json();assert.equal(selected.selected,'SNOW_II');assert.equal(selected.selectedSymbiote,node);
    const ray=await fight(auth,{playerDamage:999,playerRate:100,pickupHeartInterval:600,classes:{symbioteQHealthCost:100,symbioteQDamageBonusPercent:0,symbioteDamageMultiplier:100,symbioteInsatiableSeconds:.2}});
    const sustain=setInterval(()=>ray.input(0,0,ray.frame.bossX,ray.frame.bossY,true),60);
    try {
      await ray.wait(v=>v.frame.parasites.some(s=>s.id===v.id&&s.until>v.frame.motionTick&&(node==='LEECH'||s.growth>.999)));
      const before={tick:ray.frame.motionTick,hp:ray.frame.bossHp,own:ray.frame.actors.find(a=>a.id===ray.id).hp};
      await ray.wait(v=>v.frame.motionTick>=before.tick+60);
      const seconds=(ray.frame.motionTick-before.tick)/60, multiplier=node==='INSATIABLE'?2:1;
      assert.ok(Math.abs(before.hp-ray.frame.bossHp-2*multiplier*seconds)<.25,'Independent tendril DPS');
      assert.ok(Math.abs(ray.frame.actors.find(a=>a.id===ray.id).hp-before.own-.5*multiplier*seconds)<.15,`${node} healing: ${before.own} -> ${ray.frame.actors.find(a=>a.id===ray.id).hp} over ${seconds}s`);
      assert.equal(ray.frame.spawned.filter(s=>s.owner===ray.id).length,0);
    } finally {clearInterval(sustain);}
    await leave(ray);
  }
  const colonyAuth=await login();seed(colonyAuth.user.id,10000,50000,500);assert.equal((await api(colonyAuth,'OVERGROWTH')).status,200);
  const colony=await fight(colonyAuth);await heart(colony);await colony.wait(v=>v.frame.parasites.some(s=>s.id===v.id&&s.charged===1));
  const spawn=[];const observe=()=>{for(const s of colony.frame.spawned) if(s.owner===colony.id&&s.kind===7) spawn.push(s.id);};colony.waiters.add(observe);
  const fire=setInterval(()=>colony.input(0,0,colony.frame.bossX,colony.frame.bossY,true),60);
  try {
    await colony.wait(v=>v.frame.parasites.some(s=>s.id===v.id&&s.spores.length));
    const before={tick:colony.frame.motionTick,hp:colony.frame.bossHp};await colony.wait(v=>v.frame.motionTick>=before.tick+60);
    const seconds=(colony.frame.motionTick-before.tick)/60;
    assert.ok(Math.abs(colony.frame.bossHp-before.hp*Math.exp(-.04*seconds))<25,'Spore drains current HP, not maximum HP');assert.ok(spawn.length);
    await pause(100);assert.equal(colony.ws.readyState,1);
  } finally {clearInterval(fire);colony.waiters.delete(observe);}
  await leave(colony);
  console.log('Symbiote progression: actual hearts, deferred persistence, multiple achievements, independent class selections, leech DPS/healing, Insatiable and charged current-HP spores passed');
} finally {await Promise.all(peers.map(c=>c.close()));}
