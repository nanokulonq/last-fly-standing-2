import { CENTER_X, CENTER_Y } from '../src/arenaGeometry.mjs';
import assert from 'node:assert/strict';
import { BrunoPhase, BRUNO_Y, FightPhase } from '../src/protocol.mjs';
import { Client } from './client.mjs';

const host = await new Client().open(), guest = await new Client().open(), observer = new Client(), late = new Client();
const actor = (client, id) => client.frame.actors.find(p => p.id === id);
const waitPhase = (client, phase) => client.wait(c => c.frame?.bruno.phase === phase && c.frame);

try {
  host.send({ type: 'create', name: 'Bruno Host' }); await host.wait(c => c.room);
  guest.send({ type: 'join', name: 'Bruno Guest', code: host.room.code }); await guest.wait(c => c.room);
  assert.equal(guest.room.settings.brunoHp, 150);
  assert.equal(guest.room.settings.brunoLaserSpeed, 300);
  assert.equal(guest.room.settings.tongueChaseSpeed, 480);
  host.send({ type: 'settings', settings: { brunoLaserSpeed: 5001 } });
  await host.wait(c => c.messages.some(m => m.type === 'error'));

  host.send({ type: 'settings', settings: { bossHp: 10, kirillHp: 10, mentorHp: 10, vladHp: 10, mentorSpeed: 0, bossSpeed: 0, brunoHp: 5.5,
    brunoLaserSpeed: 300, playerDamage: 12, playerBulletSpeed: 3000, playerHp: 100,
    rainStartInterval: 10, rainEndInterval: 10 } });
  await guest.wait(c => c.room.settings.bossHp === 10 && c.room.settings.brunoHp === 5.5);
  await host.startEncounter('TIMUR', [guest]); await host.wait(c => c.frame?.epoch === 1);
  host.input();
  const intro = await waitPhase(host, BrunoPhase.intro);
  assert.equal(intro.bossHp, 8);
  assert.equal(intro.bruno.x, intro.bossX); assert.equal(intro.bruno.y, intro.bossY - 180);
  const savedActor = actor(host, host.id);
  host.input(1, 0, 1920, 900, true);
  await observer.open();
  observer.send({ type: 'join', name: 'Bruno Observer', code: host.room.code });
  const snapshot = await waitPhase(observer, BrunoPhase.intro);
  assert.equal(observer.welcome.snapshot, true);
  assert.equal(snapshot.bossHp, intro.bossHp);
  assert.equal(snapshot.motionTick, intro.motionTick);
  assert.equal(snapshot.actors.length, 2);
  assert.deepEqual(snapshot.impacts, []);
  await host.wait(c => c.frame.bruno.time > .5);
  assert.deepEqual(actor(host, host.id), savedActor);

  const warning = await waitPhase(guest, BrunoPhase.warning);
  assert.equal(warning.bruno.hp, 11);
  assert.equal(warning.tongue.phase, 0);
  const nearest = [...warning.actors].sort((a,b) => Math.hypot(a.x-warning.bruno.x,a.y-warning.bruno.y)-Math.hypot(b.x-warning.bruno.x,b.y-warning.bruno.y))[0];
  assert.equal(warning.bruno.target, nearest.id);
  const tracked = nearest.id === guest.id ? guest : host;
  tracked.input(1, 0, warning.bruno.x, warning.bruno.y, false);
  const lock = await tracked.wait(c => c.frame.bruno.phase === BrunoPhase.warning && c.frame.bruno.locked && c.frame);
  tracked.input(0, 0, lock.bruno.x, lock.bruno.y, false);
  await observer.wait(c => c.frame.bruno.phase === BrunoPhase.warning && c.frame.bruno.locked);
  assert.equal(observer.frame.bruno.strikeX, lock.bruno.strikeX);
  assert.equal(observer.frame.bruno.strikeY, lock.bruno.strikeY);
  const firing = await waitPhase(tracked, BrunoPhase.firing);
  assert.equal(firing.bruno.locked, true);
  assert.ok(firing.tick - warning.tick >= 32 && firing.tick - warning.tick <= 38);
  // The first 20 Hz firing frame can already include up to two ticks of beam travel toward the target.
  const eyeX = firing.bruno.x - 68*180/512, eyeY = firing.bruno.y - 43*180/512;
  const strikeDx = lock.bruno.strikeX - eyeX, strikeDy = lock.bruno.strikeY - eyeY;
  const turned = host.room.settings.brunoLaserSpeed * firing.bruno.time / Math.hypot(strikeDx, strikeDy);
  assert.ok(Math.abs(firing.bruno.leftAngle - Math.atan2(strikeDy, strikeDx)) < .02 + turned);
  const cooldown = await waitPhase(tracked, BrunoPhase.cooldown);
  assert.ok(cooldown.tick - firing.tick >= 178 && cooldown.tick - firing.tick <= 182);
  await tracked.wait(c => c.frame.timurAttacks.spin.phase === 1);
  const spin = await tracked.wait(c => c.frame.timurAttacks.spin.phase === 2 && c.frame);
  assert.equal(spin.bruno.phase, BrunoPhase.cooldown, 'spin occupies the eyes without a tracked salvo');
  assert.equal(spin.timurAttacks.spin.left, spin.timurAttacks.spin.right, 'parallel eye beams');
  const recovered = await tracked.wait(c => c.frame.timurAttacks.spin.phase === 0 && c.frame);
  const nextWarning = await waitPhase(tracked, BrunoPhase.warning);
  assert.ok(nextWarning.tick - recovered.tick >= 28 && nextWarning.tick - recovered.tick <= 32, 'half-second gap after the full circular animation');
  assert.ok(nextWarning.tick - cooldown.tick >= 120, 'ordinary cooldown still applies');
  assert.ok(Math.abs(nextWarning.bruno.y - warning.bruno.y) > 100, 'Bruno pursues vertically toward the nearest fly');
  const followSnapshot = new Client();
  try {
    await followSnapshot.open(); followSnapshot.send({ type:'join', code: host.room.code, name:'Moving snapshot' });
    const frame = await followSnapshot.wait(c => c.frame);
    assert.equal(frame.bruno.y, nextWarning.bruno.y);
  } finally { await followSnapshot.close(); }
  await waitPhase(tracked, BrunoPhase.firing);
  const shootGem = setInterval(() => guest.shootBoss(), 33);
  try { await waitPhase(guest, BrunoPhase.outro); }
  finally { clearInterval(shootGem); guest.input(0,0,CENTER_X,BRUNO_Y,false); }
  const outro = await waitPhase(guest, BrunoPhase.outro);
  assert.equal(outro.bruno.hp, 0);
  assert.equal(outro.bossHp, 8);
  assert.equal(outro.playerBullets + outro.bossBullets + outro.arrowCount, 0);
  assert.deepEqual(outro.impacts.map(h => [h.boss, h.damage]), [[1, 11]]);
  await host.wait(c => c.frame.bruno.phase === BrunoPhase.outro && c.frame.bruno.time > 3.9);
  assert.equal(host.frame.motionTick, outro.motionTick);
  const complete = await waitPhase(host, BrunoPhase.complete);
  assert.equal(complete.bossHp, 8); assert.equal(complete.fightPhase, FightPhase.turnstiles);
  const gates = await host.wait(c => c.frame.turnstiles.length > 0 && c.frame);
  const firstGate = gates.turnstiles[0];
  assert.equal(Math.hypot(firstGate.vx, firstGate.vy), 450);
  assert.equal(gates.arrowCount, 0);
  await observer.wait(c => c.frame.tick >= gates.tick);
  host.input();
  const absorption = await host.wait(c => c.frame.fightPhase === FightPhase.absorption && c.frame);
  assert.equal(host.room.state, 'PLAYING');
  assert.ok(absorption.bossHp < 1);
  assert.ok(absorption.turnstileCount > 0);
  assert.ok(absorption.turnstiles.every(g => g.vx === 0 && g.vy === 0));
  const frozen = actor(host, host.id);
  host.send({ type: 'input', epoch: host.room.epoch, seq: ++host.seq, dx: 1, dy: 0, x: CENTER_X, y: CENTER_Y, fire: true, dash: true });
  host.send({ type: 'skill', epoch: host.room.epoch, slot: 'Q', x: CENTER_X, y: CENTER_Y });
  await late.open(); late.send({ type: 'join', code: host.room.code, name: 'Absorption Observer' });
  const pullSnapshot = await late.wait(c => c.frame);
  assert.equal(pullSnapshot.fightPhase, FightPhase.absorption);
  assert.equal(pullSnapshot.turnstiles.length, pullSnapshot.turnstileCount);
  assert.deepEqual(pullSnapshot.impacts, []);
  const half = await host.wait(c => c.frame.fightPhase === FightPhase.absorption && c.frame.fightTime >= 2 && c.frame);
  assert.ok(half.bossHp >= 10 && half.bossHp <= 10.3);
  assert.deepEqual(actor(host, host.id), frozen);
  assert.equal(half.motionTick, absorption.motionTick);
  const revival = await waitPhase(host, BrunoPhase.reviving);
  assert.equal(revival.bossHp, 20); assert.equal(revival.bruno.hp, 11); assert.equal(revival.bruno.x, revival.bossX); assert.equal(revival.bruno.y, revival.bossY - 180);
  assert.equal(revival.turnstileCount, 0); assert.equal(revival.motionTick, absorption.motionTick);
  await host.wait(c => c.frame.fightPhase === FightPhase.final);
  const fireAtTimur = setInterval(() => host.input(), 33);
  try { await host.wait(c => c.frame.bossHp === 0, 4000); }
  finally { clearInterval(fireAtTimur); host.input(0, 0, CENTER_X, CENTER_Y, false); }
  assert.equal(host.room.state, 'PLAYING'); assert.equal(host.frame.bruno.hp, 11);
  const fireAtBruno = setInterval(() => guest.shootBoss(), 33);
  try { await observer.wait(c => c.frame?.bossHp === 0 && c.frame.bruno.hp === 0 && c.frame.fightPhase === 4); }
  finally { clearInterval(fireAtBruno); }
  assert.equal(observer.frame.bossHp, 0); assert.equal(observer.frame.bruno.hp, 0);

  await Promise.all([host, guest].map(c => c.chooseUpgrades()));
  await observer.wait(c => c.frame.epoch === 2);
  assert.equal(observer.frame.bruno.phase, BrunoPhase.dormant);
  assert.equal(observer.frame.bruno.locked, false);
  assert.equal(observer.frame.bossHp, 22); assert.equal(observer.room.bossMaxHp, 22);
  assert.equal(observer.room.wave, 2); assert.ok(['KIRILL', 'MENTOR', 'VLAD'].includes(observer.room.encounter));
  assert.equal(observer.frame.actors.length, 2);
  assert.equal(observer.frame.fightPhase, FightPhase.opening); assert.equal(observer.frame.turnstileCount, 0);
  console.log('Bruno integration: synchronized lasers, frozen cutscenes, fixed turnstiles and late snapshot, absorption healing, revival, dual-boss wave clear and transition passed.');
} finally { await Promise.all([host, guest, observer, late].filter(c => c.ws).map(c => c.close())); }
