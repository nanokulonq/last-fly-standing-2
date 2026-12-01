import { ARENA_WIDTH } from '../src/arenaGeometry.mjs';
import assert from 'node:assert/strict';
import { Client } from './client.mjs';

const clients = [], me = c => c.frame.actors.find(p => p.id === c.id);
try {
  const host = await new Client().open(); clients.push(host);
  host.send({ type: 'create', name: 'Dash host' }); await host.wait(c => c.room);
  const settings = { ...host.room.settings, playerStamina: 100, playerDashCost: 50, playerStaminaRegen: 0,
    playerDashSpeed: 1000, bossSpeed: 0, tongueCooldown: 60, rainStartInterval: 10, rainEndInterval: 10 };
  host.send({ type: 'settings', settings }); await host.wait(c => c.room.settings.playerStamina === 100);
  const peer = await new Client().open(); clients.push(peer);
  peer.send({ type: 'join', name: 'Dash peer', code: host.room.code }); await peer.wait(c => c.room);
  await host.startEncounter('TIMUR', [peer]); await host.wait(c => c.frame?.epoch === 1); await peer.wait(c => c.frame?.epoch === 1);
  const input = (dx, dy, x, y, dash) => host.send({ type: 'input', epoch: host.room.epoch,
    seq: ++host.seq, dx, dy, x, y, fire: false, dash });
  const start = { ...me(host) };
  input(0, 0, ARENA_WIDTH - 20, start.y, true);
  await host.wait(c => me(c).stamina === 50);
  const dash = { ...me(host) };
  assert.equal(dash.dashX, 1); assert.equal(dash.dashY, 0);
  assert.equal(dash.invulnerableUntil - dash.dashUntil, 30);
  await peer.wait(c => c.frame.actors.find(p => p.id === host.id)?.dashUntil === dash.dashUntil);
  assert.equal(peer.frame.actors.find(p => p.id === host.id).stamina, 50);
  const observer = await new Client().open(); clients.push(observer);
  observer.send({ type: 'join', name: 'Dash observer', code: host.room.code }); await observer.wait(c => c.frame);
  const joined = observer.frame.actors.find(p => p.id === host.id);
  assert.equal(joined.dashUntil, dash.dashUntil); assert.equal(joined.stamina, 50);
  await host.wait(c => c.frame.motionTick >= dash.invulnerableUntil + 3);
  assert.ok(Math.abs(me(host).x - start.x - 500) < .01);
  input(0, 0, 20, start.y, true);
  const tick = host.frame.motionTick;
  await host.wait(c => c.frame.motionTick >= tick + 9);
  assert.equal(me(host).stamina, 50); assert.equal(me(host).dashUntil, dash.dashUntil);
  input(0, 0, 20, start.y, false); input(0, 0, 20, start.y, true);
  await host.wait(c => me(c).stamina === 0);
  const second = me(host).dashUntil;
  await host.wait(c => c.frame.motionTick >= second + 3);
  assert.ok(Math.abs(me(host).x - start.x) < .01);
  input(0, 0, ARENA_WIDTH - 20, start.y, false); input(0, 0, ARENA_WIDTH - 20, start.y, true);
  const emptyTick = host.frame.motionTick;
  await host.wait(c => c.frame.motionTick >= emptyTick + 9);
  assert.equal(me(host).dashUntil, second); assert.equal(me(host).stamina, 0);
  // A waiting member's dash never creates a combat actor.
  observer.send({ type: 'input', epoch: 1, seq: 1, dx: 1, dy: 0, x: ARENA_WIDTH - 20, y: 500, dash: true });
  assert.equal(observer.frame.actors.length, 2);
  console.log('Dash WebSocket checks passed: settings, movement, stamina cost, held Shift, exhaustion, synchronized immunity and late snapshot.');
} finally { await Promise.all(clients.map(c => c.close())); }
