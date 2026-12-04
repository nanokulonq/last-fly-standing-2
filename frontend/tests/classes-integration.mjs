import assert from 'node:assert/strict';
import { Client } from './client.mjs';
import { FightPhase } from '../src/protocol.mjs';
const clients = [], timers = [];
const open = async () => { const c = await new Client().open(); clients.push(c); return c; };
const me = c => c.frame?.actors.find(p => p.id === c.id);
const skill = (c,slot) => c.send({type:'skill',epoch:c.room.epoch,slot,x:c.frame.bossX,y:c.frame.bossY});
try {
  const host=await open(), queen=await open(), cryo=await open();
  host.send({type:'create',name:'Ace'}); await host.wait(c=>c.room);
  for(const [c,name] of [[queen,'Queen'],[cryo,'Cryo']]) { c.send({type:'join',code:host.room.code,name}); await c.wait(v=>v.room); }
  queen.send({type:'class',class:'QUEEN'}); cryo.send({type:'class',class:'CRYO'});
  await host.wait(c=>c.room.players.some(p=>p.id===cryo.id&&p.class==='CRYO'));
  host.send({type:'class',class:'CRYO'}); await host.wait(c=>c.messages.some(m=>m.type==='error'&&m.message.includes('already selected')));
  assert.equal(host.room.players.find(p=>p.id===host.id).class,'ACE');
  host.send({type:'settings',settings:{playerHp:1000,playerRate:100,playerBulletSpeed:3000,bossHp:100000,bossSpeed:0,tongueCooldown:60,rainStartInterval:10,rainEndInterval:10,rainStartSpeed:50,rainEndSpeed:50}});
  await cryo.wait(c=>c.room.settings.bossHp===100000);
  await host.startEncounter('TIMUR',[queen,cryo]); await Promise.all([host,queen,cryo].map(c=>c.wait(v=>v.frame?.epoch===1)));
  assert.equal(me(host).kit.kind,0); assert.equal(me(queen).kit.brood,1); assert.equal(me(cryo).kit.kind,2);
  skill(host,'Q'); skill(host,'E'); skill(queen,'Q'); skill(queen,'E');
  await queen.wait(c=>me(c).kit.shield===3);
  await host.wait(c=>me(c).kit.stacks===10&&me(c).kit.eReady>0);
  const ace=me(host).kit;
  assert.equal(ace.qReady-ace.qUntil,480); assert.equal(ace.eReady-ace.eUntil,960);
  const ready=ace.eReady; skill(host,'E');
  await host.wait(c=>c.frame.motionTick>30); assert.equal(me(host).kit.eReady,ready);
  host.send({type:'class',class:'QUEEN'}); await host.wait(c=>c.messages.some(m=>m.type==='error'&&m.message.includes('Choose a class')));
  const shoot=setInterval(()=>cryo.shootBoss(),33); timers.push(shoot);
  await cryo.wait(c=>c.frame.frost.timur.stacks===10);
  clearInterval(shoot); cryo.input(0,0,cryo.frame.bossX,cryo.frame.bossY,false);
  await cryo.wait(c=>c.frame.playerBullets===0);
  skill(cryo,'Q'); await cryo.wait(c=>me(c).kit.mistUntil>c.frame.motionTick);
  assert.ok(Math.abs(cryo.frame.frost.timur.scale-.35)<1e-5);
  skill(cryo,'E'); await cryo.wait(c=>c.frame.frost.timur.freezePower===1&&c.frame.frost.timur.scale===0);
  assert.equal(cryo.frame.frost.timur.stacks,0);
  const until=cryo.frame.frost.timur.freezeUntil;
  await queen.wait(c=>c.frame.frost.timur.freezeUntil===until);
  assert.equal(queen.frame.frost.timur.scale,0);
  const late=await open(); late.send({type:'join',code:host.room.code,name:'Observer'}); await late.wait(c=>c.frame);
  assert.equal(late.frame.frost.timur.freezeUntil,until); assert.equal(late.frame.frost.timur.scale,0);
  assert.equal(late.frame.actors.find(p=>p.id===queen.id).kit.shield,3); assert.equal(late.frame.actors.find(p=>p.id===cryo.id).kit.mistUntil,me(cryo).kit.mistUntil);
  assert.deepEqual(late.frame.impacts,[]); assert.ok(!late.frame.actors.some(p=>p.id===late.id));
  late.send({type:'skill',epoch:late.room.epoch,slot:'Q',x:960,y:540});
  await cryo.wait(c=>c.frame.motionTick>=until);
  assert.ok(cryo.frame.frost.timur.scale>0); assert.ok(me(queen).kit.brood>=2);
  await cryo.close(); await host.wait(c=>!c.room.players.some(p=>p.id===cryo.id));
  for(const c of [late,queen,host]) await c.close();

  const round=await open(); round.send({type:'create',name:'Restart'}); await round.wait(c=>c.room);
  round.send({type:'settings',settings:{playerHp:1,bossSpeed:500,tongueCooldown:0,rainStartInterval:10,rainEndInterval:10}});
  await round.wait(c=>c.room.settings.playerHp===1); await round.startEncounter('TIMUR'); await round.wait(c=>c.room.state==='DEFEAT',8000);
  round.send({type:'class',class:'QUEEN'}); await round.wait(c=>c.room.players[0].class==='QUEEN');
  round.send({type:'start'}); await round.wait(c=>c.frame?.epoch===2);
  assert.equal(me(round).kit.kind,1); assert.equal(me(round).kit.brood,1); assert.equal(me(round).kit.qReady,0); assert.equal(me(round).kit.shield,0); assert.equal(round.frame.frost.timur.stacks,0);
  await round.close();
  const finisher=await open(); finisher.send({type:'create',name:'Freeze finisher'}); await finisher.wait(c=>c.room);
  finisher.send({type:'class',class:'CRYO'});
  finisher.send({type:'settings',settings:{playerHp:1000,playerDamage:4,playerRate:100,playerBulletSpeed:3000,bossHp:1000,bossSpeed:0,brunoHp:1,tongueCooldown:60,rainStartInterval:10,rainEndInterval:10}});
  await finisher.wait(c=>c.room.settings.bossHp===1000); await finisher.startEncounter('TIMUR'); await finisher.wait(c=>c.frame);
  const combat=setInterval(()=>{
    if(finisher.frame.fightPhase===FightPhase.final&&finisher.frame.bruno.hp===0&&finisher.frame.bossHp<=75) finisher.input(0,0,finisher.frame.bossX,finisher.frame.bossY,false);
    else finisher.shootBoss(true);
  },33);timers.push(combat);
  await finisher.wait(c=>c.frame.fightPhase===FightPhase.final&&c.frame.bruno.hp===0&&c.frame.bossHp>0&&c.frame.bossHp<=75&&c.frame.playerBullets===0,35000);
  clearInterval(combat);assert.equal(finisher.frame.frost.timur.stacks,10);
  const remaining=finisher.frame.bossHp;skill(finisher,'E');await finisher.wait(c=>c.frame?.bossHp===0&&c.frame.bruno.hp===0&&c.frame.fightPhase===FightPhase.final);
  assert.equal(finisher.frame.state,1);assert.equal(finisher.frame.bossHp,0);
  assert.ok(finisher.frame.impacts.some(h=>h.id===-finisher.id&&h.kind===2&&Math.abs(h.damage-remaining)<.01));
  await finisher.close();
  const dual=await open(); dual.send({type:'create',name:'Dual freeze'}); await dual.wait(c=>c.room);
  dual.send({type:'class',class:'CRYO'});
  dual.send({type:'settings',settings:{playerHp:1000,playerDamage:4,playerRate:100,playerBulletSpeed:3000,bossHp:1000,brunoHp:1000,bossSpeed:0,brunoLaserSpeed:1,tongueCooldown:60,rainStartInterval:10,rainEndInterval:10}});
  await dual.wait(c=>c.room.settings.bossHp===1000&&c.room.players[0].class==='CRYO'); await dual.startEncounter('TIMUR');
  const progress=setInterval(()=>{
    if(dual.frame.fightPhase===FightPhase.final) dual.input(0,0,0,1080,false);
    else dual.shootBoss();
  },33);timers.push(progress);
  await dual.wait(c=>c.frame.fightPhase===FightPhase.final&&c.frame.playerBullets===0,35000);clearInterval(progress);
  for(const gem of [false,true]) {
    const shots=setInterval(()=>dual.shootBoss(gem),33);timers.push(shots);
    await dual.wait(c=>c.frame.frost[gem?'bruno':'timur'].stacks>=6);
    clearInterval(shots);dual.input(0,0,0,1080,false);
    await dual.wait(c=>c.frame.playerBullets===0);
  }
  assert.ok(dual.frame.frost.timur.stacks>0&&dual.frame.frost.bruno.stacks>0);
  dual.send({type:'skill',epoch:dual.room.epoch,slot:'E',x:-10000,y:10000});
  await dual.wait(c=>c.frame.frost.timur.freezePower>0&&c.frame.frost.bruno.freezePower>0);
  const frozen=dual.frame;
  assert.equal(frozen.frost.timur.stacks,0);assert.equal(frozen.frost.bruno.stacks,0);
  assert.equal(frozen.frost.timur.freezeUntil,frozen.frost.bruno.freezeUntil);
  assert.equal(me(dual).kit.eReady-frozen.frost.timur.freezeUntil,1200);
  assert.ok(frozen.impacts.some(h=>h.kind===2&&h.boss===0&&h.damage>0));
  assert.ok(frozen.impacts.some(h=>h.kind===2&&h.boss===1&&h.damage>0));
  const observer=await open();observer.send({type:'join',code:dual.room.code,name:'Freeze observer'});await observer.wait(c=>c.frame);
  assert.deepEqual(observer.frame.frost,frozen.frost);

  const protectedQueen=await open(); protectedQueen.send({type:'create'}); await protectedQueen.wait(c=>c.room);
  protectedQueen.send({type:'class',class:'QUEEN'});
  protectedQueen.send({type:'settings',settings:{playerHp:10,bossSpeed:0,bossKickDistance:0,tongueDamage:100,
    tongueCooldown:.2,tongueChaseSpeed:2000,rainStartInterval:10,rainEndInterval:10,
    classes:{queenSpawnInterval:600}}});
  protectedQueen.send({type:'match',mode:'BOSS',boss:'TIMUR'});
  await protectedQueen.wait(c=>c.room.settings.tongueDamage===100&&c.room.players[0].class==='QUEEN'&&c.room.mode==='BOSS');
  protectedQueen.send({type:'start'}); await protectedQueen.waitForCombat(); skill(protectedQueen,'E');
  await protectedQueen.wait(c=>me(c).kit.shield===3);
  for (const charges of [2,1,0]) {
    await protectedQueen.wait(c=>me(c).kit.shield===charges);
    assert.equal(me(protectedQueen).hp,10); assert.equal(me(protectedQueen).kit.brood,1);
    assert.equal(protectedQueen.frame.playerHits.length,0);
  }
  await protectedQueen.wait(c=>c.room.state==='DEFEAT'); assert.equal(me(protectedQueen).hp,0);
  console.log('Classes integration: selection, cooldowns, synchronized frost/mist/freeze, lifecycle, instant and two-boss freeze, late snapshots and Queen shield absorbing three lethal tongue hits before depletion passed.');
} finally { for(const t of timers) clearInterval(t); await Promise.all(clients.map(c=>c.close())); }
