import { ARENA_WIDTH, ARENA_HEIGHT } from '../src/arenaGeometry.mjs';
import assert from 'node:assert/strict';
import { Client } from './client.mjs';

const host = await new Client().open(), guest = await new Client().open();
let timer;
try {
  host.send({ type: 'create', name: 'Rain Host' }); await host.wait(c => c.room);
  guest.send({ type: 'join', name: 'Rain Guest', code: host.room.code }); await guest.wait(c => c.room);
  assert.equal(host.room.settings.rainStartInterval, .42); assert.equal(host.room.settings.rainEndInterval, .16);
  assert.equal(host.room.settings.rainRampDuration, 120); assert.equal(host.room.settings.rainDamage, 1);
  const settings = { ...host.room.settings, bossSpeed: 0, bossHp: 1, brunoHp: 1, playerDamage: 100, playerHp: 1000000, playerBulletSpeed: 3000,
    rainStartInterval: .05, rainEndInterval: .04, rainStartSpeed: 900, rainEndSpeed: 1200, rainRampDuration: 1, rainDamage: 7 };
  host.send({ type: 'settings', settings: { ...settings, rainEndSpeed: 100 } });
  await host.wait(c => c.messages.some(m => m.type === 'error'));
  assert.equal(host.room.settings.rainEndSpeed, 900);
  host.send({ type: 'settings', settings }); await guest.wait(c => c.room.settings.rainDamage === 7);
  const frames = [new Map(), new Map()];
  for (const [index, client] of [host, guest].entries()) client.waiters.add(() => {
    if (client.frame) frames[index].set(`${client.frame.epoch}:${client.frame.tick}`, client.frame);
  });
  await host.startEncounter('TIMUR', [guest]); await guest.wait(c => c.frame?.epoch === 1 && c.frame.arrows.length > 0);
  await host.wait(c => c.frame?.swallowedTick > 0, 15000);
  assert.ok([...frames[0].values()].some(f => f.mouthOpenUntil > f.tick && f.arrows.every(a => a.mode === 0)));
  assert.ok([...frames[0].values()].some(f => f.arrows.some(a => a.mode === 1)));
  const births = new Set(); let curved = false, compared = 0;
  for (const [key, frame] of frames[0]) {
    const other = frames[1].get(key); if (other) { assert.deepEqual(frame.arrows, other.arrows); compared++; }
    for (const a of frame.arrows) {
      if (a.mode === 0) {
        assert.ok(!births.has(a.id), 'straight arrows are sent only once'); births.add(a.id);
        const heading = Math.atan2(a.vy, a.vx) / (Math.PI / 4);
        assert.ok(Math.abs(heading - Math.round(heading)) < .00001);
        assert.ok(a.speed >= 810 && a.speed <= 1200);
        assert.ok(a.points[0] < 0 || a.points[0] > ARENA_WIDTH || a.points[1] < 0 || a.points[1] > ARENA_HEIGHT);
      } else {
        const dx = a.points[2] - a.points[0], dy = a.points[3] - a.points[1];
        curved ||= Math.abs(dx * (a.points[17] - a.points[1]) - dy * (a.points[16] - a.points[0])) > 1;
      }
    }
  }
  assert.ok(compared > 10 && births.size > 5 && curved);
  timer = setInterval(() => host.shootBoss(), 33);
  await host.wait(c => c.frame?.bossHp === 0 && c.frame.bruno.hp === 0 && c.frame.fightPhase === 4, 30000); clearInterval(timer);
  await guest.wait(c => c.frame?.bossHp === 0 && c.frame.bruno.hp === 0 && c.frame.fightPhase === 4);
  assert.equal(host.frame.arrowCount, 0); assert.equal(host.frame.mouthOpenUntil, -1);
  await Promise.all([host, guest].map(c => c.chooseUpgrades()));
  await guest.wait(c => c.frame?.epoch === 2);
  assert.equal(guest.frame.swallowedTick, -100); assert.ok(guest.frame.tick < 25);
  assert.equal(guest.frame.arrowCount, guest.frame.arrows.length);
  assert.ok(guest.frame.arrows.every((arrow, i) => arrow.id === i + 1 && arrow.mode === 0), 'only new-epoch births can appear in the first frame');
  console.log('Rain integration: settings validation, synchronized eight-direction births/bends, anticipation, swallowing, sparse deltas, wave clear and transition cleanup passed.');
} finally { clearInterval(timer); await Promise.all([host.close(), guest.close()]); }
