import assert from 'node:assert/strict';
import { Client } from './client.mjs';

const host = await new Client().open(), guest = await new Client().open();
let timer;
try {
  host.send({ type: 'create', name: 'Energy Host' }); await host.wait(c => c.room);
  guest.send({ type: 'join', name: 'Energy Guest', code: host.room.code }); await guest.wait(c => c.room);
  host.send({ type: 'settings', settings: { ...host.room.settings, bossSpeed: 0, bossHp: 7.5, brunoHp: 3.5, playerDamage: 10, playerRate: 1, playerBulletSpeed: 3000 } });
  await guest.wait(c => c.room.settings.bossHp === 7.5);
  const received = [[], []], spawned = [];
  for (const [index, client] of [host, guest].entries()) {
    client.waiters.add(() => {
      if (client.frame && received[index].at(-1)?.tick !== client.frame.tick) {
        received[index].push(client.frame);
        if (!index) spawned.push(...client.frame.spawned);
      }
    });
  }
  await host.startEncounter('TIMUR', [guest]); await host.wait(c => c.frame?.epoch === 1);
  timer = setInterval(() => host.shootBoss(), 33);
  await guest.wait(c => c.frame?.bossHp === 0 && c.frame.bruno.hp === 0 && c.frame.fightPhase === 4, 30000);
  await host.wait(c => c.frame?.bossHp === 0 && c.frame.bruno.hp === 0 && c.frame.fightPhase === 4);
  clearInterval(timer);
  const hits = received.map(frames => frames.flatMap(f => f.impacts));
  assert.deepEqual(hits[0], hits[1]);
  const actual = hits[0].filter(h => h.damage > 0).map(h => [h.boss, h.damage]);
  assert.deepEqual(actual.slice(0, 3), [[0, 10], [1, 7], [0, 5]]);
  assert.ok(Math.abs(actual.slice(3).filter(([boss]) => boss === 0).reduce((sum, [, damage]) => sum + damage, 0) - 15) < 1e-5);
  assert.deepEqual(actual.slice(3).filter(([boss]) => boss === 1), [[1, 7]]);
  assert.ok(spawned.length > 0 && spawned.every(s => s.owner === host.id && s.born <= host.frame.tick));
  assert.equal(hits[0].at(-1).tick, host.frame.tick);
  assert.ok(received[0].some(f => f.bossHp === 0 && f.bruno.hp === 0 && f.impacts.length === 1));
  await Promise.all([host, guest].map(c => c.chooseUpgrades()));
  await host.wait(c => c.frame?.epoch === 2);
  assert.deepEqual(host.frame.impacts, []);
  console.log('Energy integration: ownership, synchronized surface hits, actual damage, lethal hit and epoch cleanup passed.');
} finally { clearInterval(timer); await Promise.all([host.close(), guest.close()]); }
