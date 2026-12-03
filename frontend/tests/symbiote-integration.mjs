import assert from 'node:assert/strict';
import { Client } from './client.mjs';

const clients = [], timers = [];
const open = async () => { const client = await new Client().open(); clients.push(client); return client; };
try {
  const host = await open(), peer = await open();
  host.send({ type: 'create', name: 'Symbiote host' }); await host.wait(c => c.room);
  peer.send({ type: 'join', name: 'Symbiote peer', code: host.room.code }); await peer.wait(c => c.room);
  for (const client of [host, peer]) client.send({ type: 'class', class: 'SYMBIOTE' });
  host.send({ type: 'match', mode: 'BOSS', boss: 'TIMUR' });
  host.send({ type: 'settings', settings: { playerHp: 1000, bossHp: 10000, bossSpeed: 0, playerRate: 10,
    playerBulletSpeed: 700, tongueCooldown: 60, rainStartInterval: 10, rainEndInterval: 10,
    classes: { symbioteDamageMultiplier: 2, symbioteQHealthCost: 10 } } });
  await host.wait(c => c.room.players.length === 2 && c.room.players.every(p => p.class === 'SYMBIOTE')
    && c.room.mode === 'BOSS' && c.room.settings.classes.symbioteDamageMultiplier === 2);
  host.send({ type: 'start' }); await host.wait(c => c.frame?.actors.length === 2);
  await Promise.all([host, peer].map(c => c.waitForCombat()));
  for (const client of [host, peer]) client.send({ type: 'skill', epoch: host.room.epoch, slot: 'Q', x: host.frame.bossX, y: host.frame.bossY });
  host.send({ type: 'skill', epoch: host.room.epoch, slot: 'E', x: 0, y: 0 });
  await host.wait(c => c.frame.symbiote.states.get(c.id)?.ally === peer.id && c.frame.actors.every(a => a.kit.qReady > 0));
  assert.ok(host.frame.actors.every(a => a.hp === 990));
  assert.equal(host.frame.symbiote.states.get(host.id).boss, 0);
  for (const client of [host, peer]) timers.push(setInterval(() => client.input(0, 0, client.frame.bossX, client.frame.bossY, true), 33));
  await host.wait(c => c.frame.spawned.some(s => s.owner === c.id && s.kind === 5));
  await peer.wait(c => c.frame.impacts.some(h => h.kind === 5 && h.damage === 4));
  await host.wait(c => c.frame.symbiote.heals.some(h => h.recipient === c.id && h.source === peer.id && h.amount === 2));
  const late = await open(); late.send({ type: 'join', name: 'Observer', code: host.room.code });
  const first = []; late.ws.on('message', (_data, binary) => { if (binary && first.length === 0) first.push(late.frame); });
  await late.wait(c => c.frame?.symbiote.states.size === 2);
  assert.deepEqual(first[0].symbiote.heals, []);
  assert.equal(first[0].symbiote.states.get(host.id).ally, peer.id);
  for (const client of [host, peer, late]) {
    assert.ok(client.frame.actors.every(a => a.kit.kind === 4));
    for (const a of client.frame.actors) for (const field of ['stacks', 'brood', 'shield']) assert.equal(a.kit[field], 0);
    assert.ok(client.frame.actors.every(a => a.kit.qReady > 0));
    assert.equal(client.frame.frost.timur.stacks, 0);
  }
  for (const timer of timers) clearInterval(timer);
  host.send({ type: 'surrender' }); await host.wait(c => c.room.state === 'DEFEAT');
  host.send({ type: 'start' }); await host.wait(c => c.frame.epoch === c.room.epoch && c.room.state === 'PLAYING');
  assert.ok(host.frame.actors.filter(a => a.id === host.id || a.id === peer.id).every(a => a.kit.kind === 4));
  assert.equal(host.frame.symbiote.states.get(host.id).ally, 0);
  console.log('Symbiote WebSocket checks passed: shared selection, marked slime damage, HP costs, reciprocal healing, peer/late state without historical healing and restart.');
} finally {
  for (const timer of timers) clearInterval(timer);
  await Promise.all(clients.map(c => c.close()));
}
