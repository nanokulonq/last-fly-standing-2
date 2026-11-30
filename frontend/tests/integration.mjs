import assert from 'node:assert/strict';
import { setTimeout as pause } from 'node:timers/promises';
import { Client } from './client.mjs';
const clients = []; let assertions = 0;
const check = (value, label) => { assert.ok(value, label); assertions++; console.log(`PASS ${label}`); };
async function open() { const c = await new Client().open(); clients.push(c); return c; }
const member = (client, peer) => client.room.players.find(p => p.id === peer.id);
async function roomWasDeleted(code) {
  for (let attempt = 0; attempt < 10; attempt++) {
    const probe = await open(); probe.send({ type: 'join', code, name: 'Returning' });
    const rejection = await probe.wait(c => c.messages.find(m => m.type === 'error') ?? c.room);
    await probe.close();
    if (/not found/.test(rejection.message ?? '')) return true;
    await pause(30);
  }
  return false;
}
async function verifyLateJoins() {
  const host = await open(); host.send({ type: 'create', name: 'Round Host' }); await host.wait(c => c.room);
  const code = host.room.code;
  const settings = { ...host.room.settings, playerHp: 100, bossHp: 1, brunoHp: 1, playerDamage: 100, bossSpeed: 0, rainStartSpeed: 100, rainEndSpeed: 100 };
  host.send({ type: 'settings', settings }); await host.wait(c => c.room.settings.rainStartSpeed === 100);
  host.send({ type: 'start' }); await host.wait(c => c.frame?.epoch === 1);
  host.input(0, 0, 0, 940);
  const existingShot = await host.wait(c => c.frame.spawned.find(shot => shot.owner === c.id));
  host.input(0, 0, 0, 940, false);
  const existingArrow = await host.wait(c => c.frame.arrows.find(arrow => arrow.mode === 0));
  await host.wait(c => c.frame.elapsed >= 1.1);

  const observer = await open(); observer.send({ type: 'join', code, name: 'Observer' });
  const snapshot = await observer.wait(c => c.frame);
  check(observer.messages[0].snapshot && observer.room.state === 'PLAYING' && !member(observer, observer).inRound, 'late join reserves a room place and sends room state before the snapshot');
  check(snapshot.actors.length === 1 && snapshot.actors[0].id === host.id, 'observer has no actor in the current fight');
  check(snapshot.spawned.some(shot => shot.id === existingShot.id) && snapshot.arrows.some(arrow => arrow.id === existingArrow.id), 'snapshot includes already announced projectiles and arrows');
  observer.input(1, 0);
  await observer.wait(c => c.frame.tick >= snapshot.tick + 6);
  check(observer.frame.actors.length === 1 && observer.spawned === snapshot.spawned.length, 'observer input does not spawn shots or change the fighters');

  const timer = setInterval(() => host.shootBoss(), 33);
  try { await observer.wait(c => c.room.state === 'VICTORY', 18000); } finally { clearInterval(timer); }
  const results = await open(); results.send({ type: 'join', code, name: 'Victory Guest' });
  const final = await results.wait(c => c.frame);
  check(results.room.state === 'VICTORY' && !member(results, results).inRound && final.state === 2 && final.actors.length === 1, 'new guest can enter on victory');
  check(results.room.elapsed === observer.room.elapsed && results.room.elapsed > 1, 'late results use the same final duration');

  host.send({ type: 'start' }); await observer.wait(c => c.frame.epoch === 2);
  await results.wait(c => c.frame.epoch === 2);
  check(member(observer, observer).inRound && member(results, results).inRound
    && observer.frame.actors.length === 3 && observer.frame.actors.every(actor => actor.hp === settings.playerHp), 'direct restart spawns all waiting guests at full health');
  const observerX = observer.frame.actors.find(actor => actor.id === observer.id).x;
  observer.input(1, 0, 1900, 940);
  await observer.wait(c => c.frame.actors.find(actor => actor.id === c.id).x > observerX + 20);
  check(observer.spawned > snapshot.spawned.length, 'former observer can move and shoot');

  const nextHost = await open(); nextHost.send({ type: 'join', code, name: 'Waiting Host' });
  await nextHost.wait(c => c.frame?.epoch === 2);
  await Promise.all([host.close(), observer.close(), results.close()]);
  await nextHost.wait(c => c.room.state === 'DEFEAT' && c.room.host === c.id);
  check(nextHost.room.players.length === 1, 'last fighter leaving ends the round and transfers host to the observer');
  const defeat = await open(); defeat.send({ type: 'join', code, name: 'Defeat Guest' });
  const emptyFinal = await defeat.wait(c => c.frame);
  check(defeat.room.state === 'DEFEAT' && emptyFinal.state === 3 && emptyFinal.actors.length === 0, 'new guest can enter on defeat');
  nextHost.send({ type: 'lobby' }); await defeat.wait(c => c.room.state === 'LOBBY');
  nextHost.send({ type: 'start' }); await defeat.wait(c => c.frame.epoch === 3);
  check(member(defeat, defeat).inRound && defeat.frame.actors.length === 2, 'starting from the lobby includes both waiting guests');
}
try {
  const a = await open(); a.send({ type: 'create', name: 'Host Fly' }); await a.wait(c => c.room); const code = a.room.code;
  check(/^[A-Z2-9]{6}$/.test(code), 'six-character private room'); check(a.room.host === a.id, 'creator is host');
  const b = await open(); b.send({ type: 'join', code, name: 'Guest Fly' }); await b.wait(c => c.room?.players.length === 2); await a.wait(c => c.room.players.length === 2);
  check(a.room.players.map(p => p.id).join() === b.room.players.map(p => p.id).join(), 'synchronized lobby roster');
  b.send({ type: 'start' }); await b.wait(c => c.messages.some(m => m.type === 'error')); check(b.room.state === 'LOBBY', 'guest cannot start');
  const settings = { ...a.room.settings, bossHp: 1, brunoHp: 1, playerBulletSpeed: 3000, playerDamage: 100, bossSpeed: 0 };
  a.send({ type: 'settings', settings }); await b.wait(c => c.room.settings.bossHp === 1); check(true, 'settings synchronized');
  for (let i = 2; i < 8; i++) { const c = await open(); c.send({ type: 'join', code, name: `Fly ${i}` }); await c.wait(c => c.room); }
  await a.wait(c => c.room.players.length === 8); check(true, 'eight-player room');
  const extra = await open(); extra.send({ type: 'join', code, name: 'Overflow' }); await extra.wait(c => c.messages.some(m => m.type === 'error' && /full/.test(m.message))); check(true, 'full room rejected'); await extra.close();
  const missing = await open(); missing.send({ type: 'join', code: 'ZZZZZZ', name: 'Lost Fly' }); await missing.wait(c => c.messages.some(m => /not found/.test(m.message ?? ''))); check(true, 'missing room rejected'); await missing.close();
  for (let round = 0; round < 3; round++) {
    a.send({ type: 'start' }); await a.wait(c => c.room.state === 'PLAYING' && c.room.epoch === round + 1); await a.wait(c => c.frame?.epoch === round + 1);
    if (round === 0) {
      const late = await open(); late.send({ type: 'join', code, name: 'Late Fly' }); await late.wait(c => c.messages.some(m => /full/.test(m.message ?? ''))); check(true, 'full active room rejects joining'); await late.close();
      a.send({ type: 'settings', settings }); await a.wait(c => c.messages.some(m => /locked/.test(m.message ?? ''))); check(true, 'active settings locked');
      const x = a.frame.actors.find(p => p.id === a.id).x; a.input(1, 0, 960, 540, false);
      await a.wait(c => c.frame.actors.find(p => p.id === c.id).x > x + 20); check(true, 'authoritative movement');
    }
    const timer = setInterval(() => a.shootBoss(), 33);
    try { await a.wait(c => c.room.state === 'VICTORY', 18000); await b.wait(c => c.room.state === 'VICTORY'); } finally { clearInterval(timer); }
    check(a.room.epoch === b.room.epoch, `round ${round + 1}: synchronized victory and restart`);
    check(a.frame.playerBullets === 0 && a.frame.bossBullets === 0, 'finished match clears projectiles');
  }
  a.send({ type: 'lobby' }); await b.wait(c => c.room.state === 'LOBBY'); check(true, 'back to lobby');
  await a.close(); await b.wait(c => c.room.host === c.id && c.room.players.length === 7); check(true, 'host migration after disconnect');
  b.send({ type: 'settings', settings: { ...b.room.settings, playerHp: 1, bossHp: 10000, tongueDamage: 100, tongueCooldown: 0, bossSpeed: 0 } });
  await b.wait(c => c.room.settings.tongueDamage === 100); b.send({ type: 'start' }); await b.wait(c => c.room.state === 'DEFEAT', 25000); check(true, 'all-dead defeat synchronized');
  await Promise.all(clients.map(c => c.close()));
  check(await roomWasDeleted(code), 'empty room deleted');
  await verifyLateJoins();
  console.log(`Integration: ${assertions} assertions passed.`);
} finally { await Promise.all(clients.map(c => c.close())); }
