import assert from 'node:assert/strict';
import { Client } from './client.mjs';

const clients = [], open = async () => { const c = await new Client().open(); clients.push(c); return c; };
let fire, travel;
try {
  const host = await open(), guest = await open();
  host.send({ type: 'create', name: 'Mentor host' }); await host.wait(c => c.room);
  guest.send({ type: 'join', name: 'Mentor guest', code: host.room.code }); await guest.wait(c => c.room);
  host.send({ type: 'match', mode: 'BOSS', boss: 'MENTOR' });
  host.send({ type: 'settings', settings: { playerHp: 1000, mentorSpeed: 0, playerDamage: 100, playerRate: 10, playerBulletSpeed: 3000 } });
  await host.wait(c => c.room.settings.mentorSpeed === 0 && c.room.selectedBoss === 'MENTOR');
  host.send({ type: 'start' }); await guest.wait(c => c.frame?.mentor);
  assert.equal(guest.room.bossMaxHp, 300); assert.equal(guest.frame.mentor.beamPhase, 1);
  const axis = guest.frame.mentor.beamAxis; assert.ok(axis === 0 || axis === 1);
  await host.wait(c => c.frame?.mentor?.beamPhase === 2, 4000);
  assert.equal(host.frame.mentor.beamAxis, axis, 'The projection orientation stays locked through firing');
  await host.wait(c => c.frame?.mentor?.flights.length >= 2, 5000);
  assert.deepEqual(new Set(host.frame.mentor.flights.map(f => f.target)), new Set([host.id, guest.id]));
  const waiting = await open(); waiting.send({ type: 'join', name: 'Mentor observer', code: host.room.code });
  await waiting.wait(c => c.frame?.mentor);
  assert.equal(waiting.room.bossMaxHp, 300); assert.ok(waiting.frame.mentor.count > 0);
  assert.equal(waiting.frame.mentor.beamAxis, axis, 'Late spectators see the same selected orientation');
  assert.equal(waiting.frame.mentor.count, waiting.frame.mentor.flights.length);
  assert.equal(waiting.frame.mentor.money.length, 0); assert.equal(waiting.room.players.find(p => p.id === waiting.id).inRound, false);
  // Walk a real participant into the aura; money is a confirmed server event, never inferred from range.
  const start = host.frame.actors.find(p => p.id === host.id);
  const dx = Math.sign(host.frame.bossX - start.x), dy = Math.sign(host.frame.bossY - start.y);
  travel = setInterval(() => host.input(dx, dy, 0, 0, false), 50);
  await host.wait(c => c.frame?.mentor?.money.some(m => m.player === c.id), 4000); clearInterval(travel); host.input(0, 0, 0, 0, false);
  fire = setInterval(() => host.shootBoss(), 40);
  await host.wait(c => c.room.state === 'VICTORY', 10000); clearInterval(fire); fire = undefined;
  await host.wait(c => c.frame?.state === 2);
  assert.equal(host.frame.mentor.count, 0); assert.equal(host.frame.mentor.beamPhase, 0);
  assert.ok(host.frame.impacts.some(hit => hit.boss === 3 && hit.damage > 0));
  const epoch = host.room.epoch; host.send({ type: 'start' });
  await host.wait(c => c.frame?.epoch > epoch); assert.equal(host.frame.mentor.count, 0); assert.equal(host.frame.mentor.walkTime, 0);
  host.send({ type: 'surrender' }); await host.wait(c => c.room.state === 'DEFEAT');
  host.send({ type: 'lobby' }); await host.wait(c => c.room.state === 'LOBBY');
  console.log('Mentor: projection, per-player homing volley, non-consuming spectator snapshot, money drain, victory, restart and lobby passed.');
} finally { clearInterval(fire); clearInterval(travel); await Promise.all(clients.map(c => c.close())); }
