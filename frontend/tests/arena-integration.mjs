import assert from 'node:assert/strict';
import { ARENA_WIDTH, ARENA_HEIGHT, CENTER_X, CENTER_Y } from '../src/arenaGeometry.mjs';
import { Client } from './client.mjs';

const clients = [], actor = (c, id) => c.frame?.actors.find(p => p.id === id);
try {
  const host = await new Client().open(); clients.push(host);
  host.send({ type: 'create', name: 'Arena host' }); await host.wait(c => c.room);
  for (let i = 1; i < 8; i++) {
    const peer = await new Client().open(); clients.push(peer);
    peer.send({ type: 'join', name: `Arena ${i}`, code: host.room.code }); await peer.wait(c => c.room);
  }
  await host.wait(c => c.room.players.length === 8);
  host.send({ type: 'class', class: 'VOLT' });
  host.send({ type: 'settings', settings: { playerHp: 1000, bossSpeed: 0, tongueCooldown: 60, rainStartInterval: 10, rainEndInterval: 10 } });
  host.send({ type: 'match', mode: 'BOSS', boss: 'TIMUR' });
  await host.wait(c => c.room.mode === 'BOSS' && c.room.settings.playerHp === 1000 && c.room.players[0].class === 'VOLT');
  host.send({ type: 'start' });
  await Promise.all(clients.map(c => c.wait(p => p.frame?.actors.length === 8)));
  await Promise.all(clients.map(c => c.waitForCombat()));
  for (const p of host.frame.actors) assert.ok(Math.abs(Math.hypot(p.x - CENTER_X, p.y - CENTER_Y) - 400) < .001);
  host.send({ type: 'skill', epoch: host.room.epoch, slot: 'Q', x: ARENA_WIDTH + 200, y: ARENA_HEIGHT + 200 });
  await Promise.all(clients.map(c => c.wait(p => actor(p, host.id)?.kit.blinkSerial === 1)));
  for (const c of clients) {
    assert.equal(actor(c, host.id).x, ARENA_WIDTH - 20);
    assert.equal(actor(c, host.id).y, ARENA_HEIGHT - 20);
  }
  // The aim point is in the void; its angle must not collapse to the corner.
  host.input(0, 0, ARENA_WIDTH + 800, ARENA_HEIGHT + 200, false);
  await host.wait(c => actor(c, c.id).seq === host.seq);
  assert.ok(Math.abs(actor(host, host.id).angle - Math.atan2(220, 820)) < 1e-6);
  host.send({ type: 'input', epoch: host.room.epoch, seq: ++host.seq, dx: -1, dy: 0,
    x: CENTER_X, y: CENTER_Y, fire: false, dash: true });
  await host.wait(c => actor(c, c.id).dashUntil > c.frame.motionTick);
  const end = actor(host, host.id).dashUntil;
  await Promise.all(clients.map(c => c.wait(p => p.frame.motionTick >= end + 3)));
  for (const c of clients) {
    assert.ok(Math.abs(actor(c, host.id).x - (ARENA_WIDTH - 20 - 400)) < .001);
    assert.equal(actor(c, host.id).y, ARENA_HEIGHT - 20);
  }
  await clients[7].close(); await host.wait(c => c.room.players.length === 7);
  const late = await new Client().open(); clients.push(late);
  late.send({ type: 'join', name: 'Arena observer', code: host.room.code }); await late.wait(c => c.frame);
  assert.equal(late.messages[0].snapshot, true); assert.equal(late.frame.actors.length, 7);
  assert.ok(actor(late, host.id).x > 3000 && actor(late, host.id).y > 1800);
  assert.equal(actor(late, late.id), undefined); assert.deepEqual(late.frame.volt.effects, []);
  console.log('Arena integration: eight clients, expanded spawns/walls, synchronized Blink, outside aim, dash and late snapshot passed.');
} finally { await Promise.all(clients.map(c => c.close())); }
