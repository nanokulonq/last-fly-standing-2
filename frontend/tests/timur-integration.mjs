import assert from 'node:assert/strict';
import { Client } from './client.mjs';

const clients = []; let movementTimer; let assertions = 0;
const check = (value, label) => { assert.ok(value, label); assertions++; console.log(`PASS ${label}`); };
try {
  const host = await new Client().open(); clients.push(host);
  host.send({ type: 'create', name: 'Stationary Fly' }); await host.wait(c => c.room);
  const runner = await new Client().open(); clients.push(runner);
  runner.send({ type: 'join', name: 'Dodging Fly', code: host.room.code });
  await host.wait(c => c.room.players.length === 2); await runner.wait(c => c.room);
  check(host.room.settings.tongueDamage === 1 && host.room.settings.tongueCooldown === 3, 'tongue defaults reach both clients');
  check(host.room.settings.playerHp === 10 && host.room.settings.playerDamage === 1 && host.room.settings.playerRate === 2
    && host.room.settings.playerSpeed === 400 && host.room.settings.playerBulletSpeed === 500 && host.room.settings.bossHp === 150
    && host.room.settings.bossSpeed === 150 && host.room.settings.tongueExtendDuration === .1 && host.room.settings.tongueChaseSpeed === 600,
    'new room balance and absolute tongue speed reach both clients');
  host.send({ type: 'settings', settings: { ...host.room.settings, playerHp: 100, playerSpeed: 300, bossSpeed: 100, tongueExtendDuration: .2, tongueChaseSpeed: 210, rainStartInterval: 10, rainEndInterval: 10 } });
  await runner.wait(c => c.room.settings.tongueExtendDuration === .2 && c.room.settings.tongueChaseSpeed === 210);
  check(true, 'custom lunge duration and absolute chase speed synchronize');
  host.send({ type: 'settings', settings: { ...runner.room.settings, tongueExtendDuration: .06, tongueChaseSpeed: 540 } });
  await runner.wait(c => c.room.settings.tongueExtendDuration === .06 && c.room.settings.tongueChaseSpeed === 540);
  check(runner.room.settings.tongueExtendDuration === .06 && runner.room.settings.tongueChaseSpeed === 540, 'fast tongue settings reach the guest');
  host.send({ type: 'start' });
  await runner.wait(c => c.frame?.elapsed >= 2.7);
  check(runner.frame.tongue.phase === 0 && runner.frame.tongue.attackId === 0 && runner.frame.bossY < 500,
    'Timur pursues the nearest fly before the first warning');
  await runner.wait(c => c.frame?.tongue.phase === 1);
  check(Math.abs(runner.frame.elapsed - runner.frame.tongue.time - host.room.settings.tongueCooldown) < .001,
    'first warning begins after the configured cooldown');
  await host.wait(c => c.frame?.tongue.phase === 1);
  check(runner.frame.tongue.target === runner.id && host.frame.tongue.target === runner.id, 'closest fly to the mouth is marked for both clients');
  const start = { x: runner.frame.bossX, y: runner.frame.bossY }, initialStrike = runner.frame.tongue.strikeX;
  runner.input(1, 0, 1900, 140, false);
  movementTimer = setInterval(() => runner.input(1, 0, 1900, 140, false), 1000 / 30);
  await runner.wait(c => c.frame.tongue.phase === 1 && c.frame.tongue.time >= .25);
  check(runner.frame.tongue.strikeX > initialStrike + 30, 'warning follows the moving target');
  await runner.wait(c => c.frame.tongue.phase === 1 && c.frame.tongue.time >= .45);
  const locked = { x: runner.frame.tongue.strikeX, y: runner.frame.tongue.strikeY };
  await runner.wait(c => c.frame.tongue.phase === 1 && c.frame.tongue.time >= .55);
  check(runner.frame.tongue.strikeX === locked.x && runner.frame.tongue.strikeY === locked.y, 'strike point stays locked during the dodge window');
  await runner.wait(c => c.frame.tongue.phase === 2);
  check(runner.frame.bossX === start.x && runner.frame.bossY === start.y, 'Timur stands still for the lunge');
  await runner.wait(c => c.frame.tongue.phase === 3);
  const before = runner.frame;
  await runner.wait(c => c.frame.tongue.phase === 3 && c.frame.tick > before.tick);
  const after = runner.frame;
  const distance = Math.hypot(after.tongue.tipX - before.tongue.tipX, after.tongue.tipY - before.tongue.tipY);
  check(distance > 0 && distance <= host.room.settings.tongueChaseSpeed * (after.tick - before.tick) / 60 + .01, 'network tip moves at the absolute chase speed');
  check(after.tongue.target === runner.id, 'the chase retains the active target');
  await runner.wait(c => c.frame.tongue.phase === 4);
  check(runner.frame.bossX === start.x && runner.frame.bossY === start.y, 'Timur also stands still while retracting');
  await runner.wait(c => c.frame.tongue.phase === 0);
  clearInterval(movementTimer); runner.input(0, 0, 1900, 140, false);
  const endedAt = runner.frame.elapsed;
  check(runner.frame.actors.find(p => p.id === runner.id).hp === 99 && runner.frame.actors.find(p => p.id === host.id).hp === 100, 'fast chase catches straight flight and damages only once');
  host.input(0, -1, 960, 140, false);
  movementTimer = setInterval(() => host.input(0, -1, 960, 140, false), 1000 / 30);
  await host.wait(c => c.frame.actors.find(p => p.id === c.id).y <= 350);
  clearInterval(movementTimer); host.input(0, 0, 960, 140, false);
  await runner.wait(c => c.frame.elapsed >= endedAt + 2.7);
  check(runner.frame.tongue.phase === 0 && runner.frame.tongue.attackId === 1, 'cooldown is measured after retraction');
  check(Math.hypot(runner.frame.bossX - start.x, runner.frame.bossY - start.y) > 20, 'Timur moves again during cooldown');
  await runner.wait(c => c.frame.tongue.phase === 1 && c.frame.tongue.attackId === 2);
  check(runner.frame.tongue.target === host.id, 'next attack selects the new nearest fly');
  await host.close();
  await runner.wait(c => c.frame.tongue.phase === 4 && c.frame.tongue.attackId === 2);
  check(runner.room.host === runner.id, 'target disconnect retracts the attack and transfers the host');
  console.log(`Timur integration: ${assertions} assertions passed.`);
} finally { clearInterval(movementTimer); await Promise.all(clients.map(c => c.close())); }
