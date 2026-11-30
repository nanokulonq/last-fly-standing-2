import assert from 'node:assert/strict';
import { BrunoPhase, BRUNO_Y } from '../src/protocol.mjs';
import { Client } from './client.mjs';

const host = await new Client().open(), guest = await new Client().open(), observer = new Client();
const actor = (client, id) => client.frame.actors.find(p => p.id === id);
const waitPhase = (client, phase) => client.wait(c => c.frame?.bruno.phase === phase && c.frame);

try {
  host.send({ type: 'create', name: 'Bruno Host' }); await host.wait(c => c.room);
  guest.send({ type: 'join', name: 'Bruno Guest', code: host.room.code }); await guest.wait(c => c.room);
  assert.equal(guest.room.settings.brunoHp, 150);
  assert.equal(guest.room.settings.brunoLaserSpeed, 300);
  assert.equal(guest.room.settings.tongueChaseSpeed, 480);
  host.send({ type: 'settings', settings: { ...host.room.settings, brunoLaserSpeed: 5001 } });
  await host.wait(c => c.messages.some(m => m.type === 'error'));

  host.send({ type: 'settings', settings: { ...host.room.settings, bossHp: 20, bossSpeed: 0, brunoHp: 11,
    brunoLaserSpeed: 300, playerDamage: 12, playerBulletSpeed: 3000, playerHp: 100,
    rainStartInterval: 10, rainEndInterval: 10 } });
  await guest.wait(c => c.room.settings.brunoLaserSpeed === 300);
  host.send({ type: 'start' }); await host.wait(c => c.frame?.epoch === 1);
  host.input();
  const intro = await waitPhase(host, BrunoPhase.intro);
  assert.equal(intro.bossHp, 8);
  const savedActor = actor(host, host.id);
  host.input(1, 0, 1920, 900, true);
  await observer.open();
  observer.send({ type: 'join', name: 'Bruno Observer', code: host.room.code });
  const snapshot = await waitPhase(observer, BrunoPhase.intro);
  assert.equal(observer.messages[0].snapshot, true);
  assert.equal(snapshot.bossHp, intro.bossHp);
  assert.equal(snapshot.motionTick, intro.motionTick);
  assert.equal(snapshot.actors.length, 2);
  assert.deepEqual(snapshot.impacts, []);
  await host.wait(c => c.frame.bruno.time > .5);
  assert.deepEqual(actor(host, host.id), savedActor);

  const warning = await waitPhase(guest, BrunoPhase.warning);
  assert.equal(warning.bruno.x, 960);
  assert.equal(warning.bruno.target, guest.id);
  assert.equal(warning.bruno.hp, 11);
  assert.equal(warning.tongue.phase, 0);
  assert.equal(warning.bruno.locked, false);
  guest.input(1, 0, 960, BRUNO_Y, false);
  await guest.wait(c => c.frame.bruno.phase === BrunoPhase.warning && c.frame.bruno.time >= .25);
  assert.ok(guest.frame.bruno.strikeX > warning.bruno.strikeX + 40);
  const lock = await guest.wait(c => c.frame.bruno.phase === BrunoPhase.warning && c.frame.bruno.locked && c.frame);
  guest.input(0, 0, 960, BRUNO_Y, false);
  await observer.wait(c => c.frame.bruno.phase === BrunoPhase.warning && c.frame.bruno.locked);
  assert.equal(observer.frame.bruno.strikeX, lock.bruno.strikeX);
  assert.equal(observer.frame.bruno.strikeY, lock.bruno.strikeY);
  await guest.wait(c => c.frame.bruno.phase === BrunoPhase.warning && c.frame.bruno.time >= .55);
  assert.equal(guest.frame.bruno.strikeX, lock.bruno.strikeX);
  assert.equal(guest.frame.bruno.strikeY, lock.bruno.strikeY);
  const firing = await waitPhase(guest, BrunoPhase.firing);
  assert.equal(firing.bruno.locked, true);
  assert.ok(firing.bruno.leftAngle < 0 && firing.bruno.rightAngle < 0, 'both eyes start toward the locked fly above Bruno');
  await guest.wait(c => c.frame.bruno.phase === BrunoPhase.firing && actor(c, c.id).hp === 99);
  assert.equal(actor(host, host.id).hp, 100, 'no accidental downward opening beam');
  assert.ok(firing.tick - warning.tick >= 34 && firing.tick - warning.tick <= 38);
  await observer.wait(c => c.frame.bruno.phase === BrunoPhase.firing);

  guest.input(0, 0, 960, BRUNO_Y);
  const outro = await waitPhase(guest, BrunoPhase.outro);
  assert.equal(outro.bruno.hp, 0);
  assert.equal(outro.bossHp, 8);
  assert.deepEqual(outro.impacts.map(h => [h.boss, h.damage]), [[1, 11]]);
  await host.wait(c => c.frame.bruno.phase === BrunoPhase.outro && c.frame.bruno.time > 2);
  assert.equal(host.frame.motionTick, outro.motionTick);
  const complete = await waitPhase(host, BrunoPhase.complete);
  assert.equal(complete.bossHp, 8);
  host.input();
  await observer.wait(c => c.room.state === 'VICTORY');
  host.send({ type: 'start' });
  await observer.wait(c => c.frame.epoch === 2);
  assert.equal(observer.frame.bruno.phase, BrunoPhase.dormant);
  assert.equal(observer.frame.bruno.locked, false);
  assert.equal(observer.frame.bossHp, 20);
  assert.equal(observer.frame.actors.length, 3);
  console.log('Bruno integration: validated settings, frozen input, late-join scene, synchronized laser damage, boss handoff and restart passed.');
} finally { await Promise.all([host, guest, observer].filter(c => c.ws).map(c => c.close())); }
