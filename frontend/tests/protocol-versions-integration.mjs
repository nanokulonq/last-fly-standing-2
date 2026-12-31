import assert from 'node:assert/strict';
import { CENTER_X, CENTER_Y } from '../src/arenaGeometry.mjs';
import { Client } from './client.mjs';
import { FRAME_MAGIC } from '../src/frameSections.mjs';
const peers = [];
async function open(version) {
  const c = await new Client().open(); peers.push(c);
  c.ws.on('message', (data, binary) => { if (binary) c.magic = data.readInt32LE(0); });
  c.version = version; return c;
}
try {
  const host = await open(2), old = await open(1);
  host.send({ type: 'create', name: 'Modern host', binaryVersion: 2 }); await host.wait(c => c.room);
  old.send({ type: 'join', name: 'Legacy peer', code: host.room.code, binaryVersion: 1 }); await old.wait(c => c.room);
  host.send({ type: 'class', class: 'VOLT' });
  host.send({ type: 'settings', settings: { playerHp: 1000000, bossHp: 10000000, kirillHp: 10000000, playerBulletSpeed: 100 } });
  await host.wait(c => c.room.settings.playerHp === 1000000);
  host.send({ type: 'start' }); await host.wait(c => c.frame); await old.wait(c => c.frame);
  assert.equal(host.welcome.binaryVersion, 2); assert.equal(old.welcome.binaryVersion, 1);
  assert.equal(host.magic, FRAME_MAGIC); assert.notEqual(old.magic, FRAME_MAGIC);
  await Promise.all([host, old].map(c => c.waitForCombat()));
  // Sign the late peer in first and shoot away from the boss so the slow shot outlives the join.
  const late = await open(2), shooter = host.frame.actors.find(a => a.id === host.id);
  host.input(0, 0, 2 * shooter.x - CENTER_X, 2 * shooter.y - CENTER_Y, true);
  await host.wait(c => c.frame.spawned.some(s => s.owner === host.id && s.kind === 3));
  late.send({ type: 'join', name: 'Modern snapshot', code: host.room.code, binaryVersion: 2 }); await late.wait(c => c.frame);
  assert.ok(late.initialFrame.spawned.some(s => s.owner === host.id && s.kind === 3));
  assert.deepEqual(late.initialFrame.impacts, []); assert.deepEqual(late.initialFrame.volt.effects, []);
  host.input(0, 0, 1900, 1050, false);
  host.send({ type: 'skill', epoch: host.room.epoch, slot: 'Q', x: 100, y: 100 });
  await host.wait(c => c.frame.actors.find(a => a.id === host.id)?.kit.blinkSerial === 1);
  await old.wait(c => c.frame.actors.find(a => a.id === host.id)?.kit.blinkSerial === 1);
  for (const peer of [host, old]) {
    const actor = peer.frame.actors.find(a => a.id === host.id);
    assert.equal(actor.x, 100); assert.equal(actor.y, 100);
  }
  const lateOld = await open(1);
  lateOld.send({ type: 'join', name: 'Legacy snapshot', code: host.room.code, binaryVersion: 1 }); await lateOld.wait(c => c.frame);
  assert.equal(lateOld.frame.actors.find(a => a.id === host.id).kit.blinkSerial, 1);
  assert.deepEqual(lateOld.frame.volt.effects, []);
  console.log('Protocol versions: mixed peers, late snapshots, birth styles and instantaneous Blink state passed.');
} finally { await Promise.all(peers.map(c => c.close())); }
