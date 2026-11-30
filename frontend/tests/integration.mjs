import assert from 'node:assert/strict';
import { setTimeout as pause } from 'node:timers/promises';
import { Client } from './client.mjs';
const clients = []; let fire;
const open = async () => { const c = await new Client().open(); clients.push(c); return c; };
const member = (c, peer) => c.room.players.find(p => p.id === peer.id);
try {
  const host = await open(), guest = await open();
  host.send({ type: 'create', name: 'Wave host' }); await host.wait(c => c.room);
  const code = host.room.code;
  assert.match(code, /^[A-Z2-9]{6}$/); assert.equal(host.room.wave, 0);
  guest.send({ type: 'join', code, name: 'Wave guest' }); await guest.wait(c => c.room);
  await host.wait(c => c.room.players.length === 2);
  guest.send({ type: 'start' }); await guest.wait(c => c.messages.some(m => /host/.test(m.message ?? '')));
  assert.equal(guest.room.state, 'LOBBY');
  host.send({ type: 'settings', settings: { ...host.room.settings, playerHp: 1000, bossHp: 1, kirillHp: 1, brunoHp: 1,
    playerDamage: 100, playerRate: 10, playerBulletSpeed: 3000, bossSpeed: 0 } });
  await guest.wait(c => c.room.settings.bossHp === 1);
  host.send({ type: 'settings', settings: { damage: { coconut: 9, laser: 3 }, scaling: { coconut: 25, rain: 0 } } });
  await guest.wait(c => c.room.settings.damage.coconut === 9);
  assert.equal(guest.room.settings.scaling.coconut, 25); assert.equal(guest.room.settings.scaling.book, 10);
  assert.equal(guest.room.settings.scaling.rain, 0); assert.equal(guest.room.settings.damage.laser, 3);
  host.send({ type: 'start' }); await host.wait(c => c.frame?.epoch === 1);
  assert.equal(host.room.wave, 1);
  host.send({ type: 'settings', settings: host.room.settings }); await host.wait(c => c.messages.some(m => /locked/.test(m.message ?? '')));
  host.send({ type: 'start' }); await host.wait(c => c.messages.some(m => /already running/.test(m.message ?? '')));
  host.send({ type: 'lobby' }); await host.wait(c => c.messages.some(m => /Wait until/.test(m.message ?? '')));
  const observer = await open(); observer.send({ type: 'join', code, name: 'Wave observer' });
  const snapshot = await observer.wait(c => c.frame);
  assert.equal(observer.messages[0].snapshot, true);
  assert.equal(observer.room.wave, 1); assert.equal(observer.room.settings.damage.coconut, 9); assert.equal(observer.room.bossMaxHp, 1); assert.equal(member(observer, observer).inRound, false);
  assert.equal(snapshot.actors.length, 2); assert.deepEqual(snapshot.impacts, []);
  const extraPeers = [];
  for (let i = 3; i < 8; i++) {
    const c = await open(); extraPeers.push(c); c.send({ type: 'join', code, name: 'Waiting ' + i }); await c.wait(v => v.frame);
  }
  const overflow = await open(); overflow.send({ type: 'join', code, name: 'Overflow' });
  await overflow.wait(c => c.messages.some(m => /full/.test(m.message ?? ''))); await overflow.close();
  const order = [];
  let previousElapsed = 0;
  for (let wave = 1; wave <= 4; wave++) {
    order.push(host.room.encounter);
    const oldEpoch = host.room.epoch;
    fire = setInterval(() => host.shootBoss(), 33);
    await host.wait(c => c.room.wave === wave + 1 && c.frame?.epoch === c.room.epoch, 35000);
    clearInterval(fire);
    await guest.wait(c => c.room.wave === wave + 1 && c.frame?.epoch === c.room.epoch);
    await observer.wait(c => c.room.wave === wave + 1 && c.frame?.epoch === c.room.epoch);
    assert.equal(host.room.state, 'PLAYING'); assert.equal(host.room.epoch, oldEpoch + 1);
    assert.equal(host.frame.tick, 0); assert.ok(Math.abs(host.frame.bossHp - host.room.bossMaxHp) < 1e-5); assert.equal(host.room.bossMaxHp, [1.1, 1.2, 1.3, 1.5][wave - 1]); assert.equal(host.room.settings.bossHp, 1); assert.equal(host.room.settings.kirillHp, 1); assert.ok(host.frame.elapsed > previousElapsed); previousElapsed = host.frame.elapsed;
    assert.ok(host.frame.actors.every(a => a.hp === 1000));
    assert.equal(host.frame.actors.length, 2); assert.equal(member(observer, observer).inRound, false);
    assert.equal(host.frame.spawned.length, 0); assert.deepEqual(host.frame.impacts, []);
    host.send({ type: 'input', epoch: oldEpoch, seq: 1000000, dx: 1, dy: 0, x: 0, y: 0, fire: true });
    await host.wait(c => c.frame.tick >= 3);
    assert.equal(host.frame.actors.find(a => a.id === host.id).seq, 0);
  }
  for (let i = 0; i < order.length; i += 2) assert.deepEqual(new Set(order.slice(i, i + 2)), new Set(['TIMUR', 'KIRILL']));
  await Promise.all([host.close(), guest.close(), ...extraPeers.map(c => c.close())]);
  await observer.wait(c => c.room.state === 'DEFEAT' && c.room.host === c.id);
  assert.equal(observer.room.wave, 5); assert.ok(observer.room.elapsed >= previousElapsed);
  const results = await open(); results.send({ type: 'join', code, name: 'Results guest' }); await results.wait(c => c.frame);
  assert.equal(results.room.wave, 5); assert.equal(results.frame.state, 3); assert.equal(results.frame.actors.length, 0);
  observer.send({ type: 'start' }); await results.wait(c => c.frame?.epoch === c.room.epoch && c.room.state === 'PLAYING');
  assert.equal(results.room.wave, 1); assert.ok(results.frame.elapsed < .1);
  assert.ok(member(results, results).inRound); assert.equal(results.frame.actors.length, 2);
  const waitingHost = await open(); waitingHost.send({ type: 'join', code, name: 'Next host' }); await waitingHost.wait(c => c.frame);
  await Promise.all([observer.close(), results.close()]); await waitingHost.wait(c => c.room.state === 'DEFEAT' && c.room.host === c.id);
  waitingHost.send({ type: 'lobby' }); await waitingHost.wait(c => c.room.state === 'LOBBY');
  waitingHost.send({ type: 'start' }); await waitingHost.wait(c => c.room.state === 'PLAYING' && c.frame?.epoch === c.room.epoch);
  assert.equal(waitingHost.room.wave, 1); assert.ok(member(waitingHost, waitingHost).inRound);
  await waitingHost.close();
  await pause(100);
  const missing = await open(); missing.send({ type: 'join', code, name: 'Returning' });
  await missing.wait(c => c.messages.some(m => /not found/.test(m.message ?? '')));
  console.log('Integration: randomized unique cycles, wave JSON/frame ordering, health, stale input, spectators, capacity, permissions, defeat, host migration, results, restart and room deletion passed.');
} finally { clearInterval(fire); await Promise.all(clients.map(c => c.close())); }
