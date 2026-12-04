import assert from 'node:assert/strict';
import { Client } from './client.mjs';
import { BrunoPhase } from '../src/protocol.mjs';

const clients = [];
async function open() { const c = await new Client().open(); clients.push(c); return c; }
try {
  const host = await open(), guest = await open();
  host.send({type:'create'}); await host.wait(c => c.room);
  guest.send({type:'join',code:host.room.code}); await host.wait(c => c.room.players.length === 2);
  host.send({type:'settings',settings:{playerHp:1000,playerDamage:12000,playerBulletSpeed:3000,
    bossHp:10000,brunoHp:100000,bossSpeed:0,bossKickDistance:0,tongueDamage:0,
    rainDamage:0,rainStartInterval:10,rainEndInterval:10}});
  host.send({type:'match',mode:'BOSS',boss:'TIMUR'});
  await host.wait(c => c.room.mode === 'BOSS' && c.room.settings.playerDamage === 12000);
  host.send({type:'start'}); await host.waitForCombat();
  const first = await host.wait(c => c.frame?.timurAttacks.tongues.length === 2 && c.frame);
  assert.equal(first.tongue.phase, 0, 'volley excludes the ordinary tongue');
  assert.equal(first.tick / 60 - first.timurAttacks.tongues[0].time, 5);
  assert.deepEqual(first.timurAttacks.tongues.map(t => t.target).sort((a,b)=>a-b), [host.id,guest.id].sort((a,b)=>a-b));
  await guest.wait(c => c.frame.timurAttacks.tongues.length === 2);
  const late = await open(); late.send({type:'join',code:host.room.code});
  const snapshot = await late.wait(c => c.frame);
  assert.equal(snapshot.actors.length, 2);
  assert.equal(snapshot.timurAttacks.tongues.length, 2);
  assert.equal(snapshot.timurAttacks.tongues[0].attackId, first.timurAttacks.tongues[0].attackId);
  assert.equal(late.messages.find(m => m.type === 'welcome').snapshot, true);
  const retracted = await host.wait(c => c.frame.timurAttacks.tongues.length === 0 && c.frame);
  const single = await host.wait(c => c.frame.tongue.phase === 1 && c.frame);
  assert.ok(single.tick - Math.round(single.tongue.time * 60) - retracted.tick >= 28, 'ordinary warning waits half a second after the last branch retracts');
  const second = await host.wait(c => c.frame.timurAttacks.tongues[0]?.attackId === 2 && c.frame);
  assert.equal(second.tick / 60 - second.timurAttacks.tongues[0].time, 10);
  host.input(0,0,second.bossX,second.bossY,true);
  await host.wait(c => c.frame.bruno.phase === BrunoPhase.intro);
  host.input(0,0,second.bossX,second.bossY,false);
  await guest.wait(c => c.frame.bruno.phase === BrunoPhase.intro);
  assert.equal(host.frame.timurAttacks.tongues.length, 0);
  const warning = await host.wait(c => c.frame.timurAttacks.spin.phase === 1 && c.frame);
  assert.equal(warning.timurAttacks.tongues.length, 0, 'Timur remains inactive during Bruno solo');
  const firing = await host.wait(c => c.frame.timurAttacks.spin.phase === 2 && c.frame);
  assert.equal(firing.bruno.phase, BrunoPhase.cooldown, 'spin excludes ordinary warning/firing');
  assert.equal(firing.timurAttacks.spin.left, firing.timurAttacks.spin.right);
  const sample = await host.wait(c => c.frame.timurAttacks.spin.phase === 2 && c.frame.tick >= firing.tick + 30 && c.frame);
  const delta = sample.timurAttacks.spin.left - firing.timurAttacks.spin.left;
  assert.ok(Math.abs(delta - (sample.tick-firing.tick)/60*Math.PI*300/180) < .00001);
  assert.equal(sample.timurAttacks.spin.left, sample.timurAttacks.spin.right);
  const observer = await open(); observer.send({type:'join',code:host.room.code});
  const spinSnapshot = await observer.wait(c => c.frame);
  assert.equal(spinSnapshot.timurAttacks.spin.phase, 2);
  assert.equal(spinSnapshot.timurAttacks.tongues.length, 0);
  const recovered = await host.wait(c => c.frame.timurAttacks.spin.phase === 0 && c.frame);
  const firingStart = firing.tick - Math.round(firing.timurAttacks.spin.time * 60);
  assert.ok(recovered.tick - firingStart >= 144 && recovered.tick - firingStart <= 146, 'spin completes two turns in 2.4 action-clock seconds');
  assert.ok(Math.abs(recovered.timurAttacks.spin.left - Math.PI * 4) < .00001);
  const tracked = await host.wait(c => c.frame.bruno.phase === BrunoPhase.warning && c.frame);
  assert.ok(tracked.tick - Math.round(tracked.bruno.time * 60) - recovered.tick >= 28, 'tracked warning waits half a second after spin ends');
  host.send({type:'surrender'}); await host.wait(c => c.room.state === 'DEFEAT');
  assert.equal(host.frame.timurAttacks.spin.phase, 0);
  host.send({type:'start'}); await host.waitForCombat();
  assert.equal(host.frame.timurAttacks.tongues.length, 0);
  assert.equal(host.frame.timurAttacks.spin.phase, 0);
  console.log('PASS: exclusive volleys/spin, half-second recovery, target roster, parallel 300°/s beams capped at two turns, late snapshots and restart');
} finally { await Promise.all(clients.map(c => c.close())); }
