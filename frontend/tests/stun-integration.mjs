import assert from 'node:assert/strict';
import { Client } from './client.mjs';
import { BrunoPhase } from '../src/protocol.mjs';

const clients = [];
const open = async () => { const c = await new Client().open(); clients.push(c); return c; };
async function arena(boss, settings = {}) {
  const host = await open(), peer = await open();
  host.send({ type: 'create', name: 'Stun host' }); await host.wait(c => c.room);
  peer.send({ type: 'join', name: 'Stun peer', code: host.room.code }); await peer.wait(c => c.room);
  host.send({ type: 'class', class: 'VOLT' });
  host.send({ type: 'settings', settings: { playerHp: 1000, bossHp: 100000, kirillHp: 100000, brunoHp: 100000,
    bossSpeed: 0, tongueCooldown: .5, tongueExtendDuration: .4, rainStartInterval: 10, rainEndInterval: 10,
    classes: { voltQCooldown: .1 }, ...settings } });
  host.send({ type: 'match', mode: 'BOSS', boss });
  await host.wait(c => c.room.mode === 'BOSS' && c.room.players.find(p => p.id === c.id).class === 'VOLT');
  host.send({ type: 'start' });
  await Promise.all([host, peer].map(c => c.wait(v => v.frame?.epoch === v.room.epoch)));
  await Promise.all([host, peer].map(c => c.waitForCombat()));
  return [host, peer];
}
async function blink(host, x, y) {
  const old = host.frame.actors.find(p => p.id === host.id).kit.blinkSerial;
  host.send({ type: 'skill', epoch: host.room.epoch, slot: 'Q', x, y });
  return host.wait(c => c.frame.actors.find(p => p.id === c.id).kit.blinkSerial > old && c.frame);
}
async function cancelled(peers, predicate) {
  await Promise.all(peers.map(c => c.wait(v => predicate(v.frame) && v.frame)));
}

try {
  const [timur, timurPeer] = await arena('TIMUR');
  for (const active of [false, true]) {
    await timur.wait(c => active ? c.frame.tongue.phase >= 2 && c.frame.tongue.phase <= 3 : c.frame.tongue.phase === 1);
    const attackId = timur.frame.tongue.attackId;
    const frame = await blink(timur, timur.frame.bossX, timur.frame.bossY);
    assert.ok(frame.volt.primaryStunUntil > frame.motionTick);
    await cancelled([timur, timurPeer], f => f.tongue.phase === 0 && f.tongue.target === 0 && f.kickTime < 0);
    if (!active) {
      const late = await open(); late.send({ type: 'join', name: 'Stun snapshot', code: timur.room.code });
      const snapshot = await late.wait(c => c.frame);
      assert.equal(snapshot.tongue.phase, 0); assert.ok(snapshot.volt.primaryStunUntil > snapshot.motionTick);
      await timur.wait(c => c.frame.tongue.attackId > attackId);
      assert.equal(timur.frame.tongue.attackId, attackId + 1);
    }
  }
  await timur.close(); await timurPeer.close();

  // Keep the caster able to use Q during the active book window; player stun is tested separately.
  const [kirill, kirillPeer] = await arena('KIRILL', { damage: { book: 0, contact: 0 }, kirill: { speed: 0, obstacleCount: 0 } });
  await blink(kirill, kirill.frame.bossX + 100, kirill.frame.bossY);
  const windup = Math.round(kirill.room.settings.kirill.bookWindup * 60);
  for (const active of [false, true]) {
    await kirill.wait(c => active ? c.frame.kirill.bookTick > windup : c.frame.kirill.bookTick > 0);
    const frame = await blink(kirill, kirill.frame.bossX + 100, kirill.frame.bossY);
    assert.ok(frame.volt.primaryStunUntil > frame.motionTick);
    await cancelled([kirill, kirillPeer], f => f.kirill.bookTick === 0);
  }
  await kirill.close(); await kirillPeer.close();

  const [bruno, brunoPeer] = await arena('TIMUR', { bossHp: 2, playerDamage: 1, playerBulletSpeed: 3000 });
  const fire = setInterval(() => bruno.shootBoss(), 60);
  try { await bruno.wait(c => c.frame.bruno.phase === BrunoPhase.intro); }
  finally { clearInterval(fire); }
  for (const active of [false, true]) {
    await bruno.wait(c => c.frame.bruno.phase === (active ? BrunoPhase.firing : BrunoPhase.warning), 15000);
    bruno.input(0, 0, 960, 190, false);
    const frame = await blink(bruno, bruno.frame.bruno.x, bruno.frame.bruno.y);
    assert.ok(frame.volt.brunoStunUntil > frame.motionTick);
    await cancelled([bruno, brunoPeer], f => f.bruno.phase === BrunoPhase.cooldown && f.bruno.target === 0 && !f.bruno.locked);
    if (!active) {
      const late = await open(); late.send({ type: 'join', name: 'Laser snapshot', code: bruno.room.code });
      const snapshot = await late.wait(c => c.frame);
      assert.equal(snapshot.bruno.phase, BrunoPhase.cooldown); assert.equal(snapshot.bruno.locked, false);
    }
  }
  console.log('Stun integration: tongue, book and laser windup/active cancellation reaches both clients; new attacks replace cancelled ones; late snapshots retain cancellation.');
} finally {
  await Promise.all(clients.map(c => c.close()));
}
