import assert from 'node:assert/strict';
import { Client } from './client.mjs';

const clients = [];
const open = async () => { const c = await new Client().open(); clients.push(c); return c; };
let fire;
try {
  const host = await open(), guest = await open();
  host.send({ type: 'create' }); await host.wait(c => c.room);
  guest.send({ type: 'join', code: host.room.code }); await guest.wait(c => c.room);
  host.send({ type: 'class', class: 'VOLT' });
  host.send({ type: 'settings', settings: { playerHp: 1000, bossHp: 1, brunoHp: 1, kirillHp: 1, andreyHp: 1, dimaHp: 1, yaroslavHp: 1, mentorHp: 1, alexanderHp: 1, vladHp: 1, vladGothHp: 1,
    playerDamage: 100, playerRate: 10, playerBulletSpeed: 3000, bossSpeed: 0, mentorSpeed: 0, alexanderSpeed: 0 } });
  await host.wait(c => c.room.players.length === 2 && c.room.settings.playerHp === 1000 && c.room.players[0].class === 'VOLT');
  host.send({ type: 'start' });
  await Promise.all([host, guest].map(c => c.wait(v => v.frame?.epoch === v.room.epoch)));
  assert.equal(host.room.startCountdown, 3);
  const initialFrames = host.frames;
  const initialActors = host.frame.actors;
  const blockedCommands = () => {
    host.send({ type: 'input', epoch: host.room.epoch, seq: ++host.seq, dx: 1, dy: 0, x: 0, y: 0, fire: true, dash: true });
    host.send({ type: 'skill', epoch: host.room.epoch, slot: 'Q', x: 0, y: 0 });
  };
  for (const digit of [3, 2, 1, 0]) {
    await Promise.all([host, guest].map(c => c.wait(v => v.room.startCountdown === digit)));
    blockedCommands();
    assert.equal(host.frame.tick, 0); assert.equal(host.frame.motionTick, 0); assert.equal(host.room.elapsed, 0);
    assert.equal(host.frames, initialFrames); assert.deepEqual(host.frame.actors, initialActors);
  }
  const late = await open(); late.send({ type: 'join', code: host.room.code });
  await late.wait(c => c.frame);
  assert.equal(late.room.startCountdown, 0); assert.equal(late.frame.tick, 0);
  assert.equal(late.room.players.find(p => p.id === late.id).inRound, false);
  assert.deepEqual(late.frame.impacts, []);
  await host.wait(c => c.room.startCountdown === -1 && c.frame.tick > 0);
  assert.equal(host.frame.actors.find(p => p.id === host.id).seq, 0);
  assert.equal(host.frame.actors.find(p => p.id === host.id).kit.blinkSerial, 0);
  assert.deepEqual(host.messages.filter(m => m.type === 'room' && m.state === 'PLAYING').map(m => m.startCountdown).filter((v, i, a) => i === 0 || v !== a[i - 1]), [3, 2, 1, 0, -1]);

  fire = setInterval(() => host.shootBoss(), 33);
  await host.wait(c => c.room.choosingUpgrades, 60000); clearInterval(fire);
  const epoch = host.room.epoch, elapsed = host.room.elapsed;
  await host.chooseUpgrades(); await guest.chooseUpgrades();
  await Promise.all([host, guest, late].map(c => c.wait(v => v.room.epoch > epoch && v.frame.epoch === v.room.epoch)));
  const frames = host.frames;
  assert.equal(host.room.startCountdown, 1); blockedCommands();
  await guest.wait(c => c.room.startCountdown === 0);
  assert.equal(host.frame.tick, 0); assert.equal(host.room.elapsed, elapsed); assert.equal(host.frames, frames);
  await host.wait(c => c.room.startCountdown === -1 && c.frame.tick > 0);
  const values = host.messages.filter(m => m.type === 'room' && m.epoch === epoch + 1).map(m => m.startCountdown);
  assert.deepEqual(values, [1, 0, -1]);
  assert.equal(host.frame.actors.find(p => p.id === host.id).seq, 0);
  host.send({ type: 'surrender' }); await host.wait(c => c.room.state === 'DEFEAT');
  assert.equal(host.room.startCountdown, -1);
  host.send({ type: 'start' }); await host.wait(c => c.room.state === 'PLAYING');
  assert.equal(host.room.startCountdown, 3);
  host.send({ type: 'surrender' }); await host.wait(c => c.room.state === 'DEFEAT');
  assert.equal(host.room.startCountdown, -1);
  console.log('Countdown: shared 3–2–1–0 and 1–0, frozen frames/clocks/input, late snapshot, restart and cancellation passed');
} finally {
  clearInterval(fire);
  await Promise.all(clients.map(c => c.close()));
}
