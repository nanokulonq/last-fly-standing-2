import { CENTER_Y } from '../src/arenaGeometry.mjs';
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
  check(host.room.settings.bossKickDistance === 300, 'default kick distance reaches clients');
  check(host.room.settings.playerHp === 10 && host.room.settings.playerDamage === 1 && host.room.settings.playerRate === 2
    && host.room.settings.playerSpeed === 400 && host.room.settings.playerBulletSpeed === 500 && host.room.settings.bossHp === 150
    && host.room.settings.bossSpeed === 150 && host.room.settings.tongueExtendDuration === .1 && host.room.settings.tongueChaseSpeed === 480,
    'new room balance and absolute tongue speed reach both clients');
  host.send({ type: 'settings', settings: { ...host.room.settings, playerHp: 100, playerSpeed: 300, bossSpeed: 100, tongueExtendDuration: .2, tongueChaseSpeed: 210, rainStartInterval: 10, rainEndInterval: 10, pickupHeartInterval: 600 } });
  await runner.wait(c => c.room.settings.tongueExtendDuration === .2 && c.room.settings.tongueChaseSpeed === 210);
  check(true, 'custom lunge duration and absolute chase speed synchronize');
  host.send({ type: 'settings', settings: { ...runner.room.settings, tongueExtendDuration: .06, tongueChaseSpeed: 540 } });
  await runner.wait(c => c.room.settings.tongueExtendDuration === .06 && c.room.settings.tongueChaseSpeed === 540);
  check(runner.room.settings.tongueExtendDuration === .06 && runner.room.settings.tongueChaseSpeed === 540, 'fast tongue settings reach the guest');
  await host.startEncounter('TIMUR', [runner]);
  await runner.wait(c => c.frame?.elapsed >= 2.7);
  check(runner.frame.tongue.phase === 0 && runner.frame.tongue.attackId === 0 && runner.frame.bossY < CENTER_Y - 40,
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
  check(runner.frame.actors.find(p => p.id === runner.id).hp === 98 && runner.frame.actors.find(p => p.id === host.id).hp === 100, 'tongue hit followed by a kick deals one HP each');
  host.input(0, -1, 960, 140, false);
  movementTimer = setInterval(() => host.input(0, -1, 960, 140, false), 1000 / 30);
  await host.wait(c => c.frame.actors.find(p => p.id === c.id).y <= CENTER_Y - 190);
  clearInterval(movementTimer); host.input(0, 0, 960, 140, false);
  await runner.wait(c => c.frame.elapsed >= endedAt + 2.7);
  check(runner.frame.tongue.phase === 0 && runner.frame.tongue.attackId === 1, 'cooldown is measured after retraction');
  check(Math.hypot(runner.frame.bossX - start.x, runner.frame.bossY - start.y) > 20, 'Timur moves again during cooldown');
  await runner.wait(c => c.frame.tongue.phase === 1 && c.frame.tongue.attackId === 2);
  const mouth = { x: runner.frame.bossX + 1.2, y: runner.frame.bossY - 26.4 };
  const nearest = runner.frame.actors.filter(p => p.hp > 0).sort((a,b) => Math.hypot(a.x-mouth.x,a.y-mouth.y)-Math.hypot(b.x-mouth.x,b.y-mouth.y))[0];
  check(runner.frame.tongue.target === nearest.id, 'next attack selects the nearest fly after pull and kick displacement');
  const selected = nearest.id === host.id ? host : runner, remaining = selected === host ? runner : host;
  await selected.close();
  await remaining.wait(c => c.frame.tongue.phase === 4 && c.frame.tongue.attackId === 2);
  check(remaining.room.host === remaining.id, 'target disconnect retracts the attack and retains an eligible host');

  const pulled = await new Client().open(); clients.push(pulled);
  pulled.send({ type: 'create', name: 'Pulled Fly' }); await pulled.wait(c => c.room);
  pulled.send({ type: 'settings', settings: { ...pulled.room.settings, playerHp: 100, bossSpeed: 0, tongueCooldown: .2,
    bossKickDistance: 300, rainStartInterval: 10, rainEndInterval: 10, pickupHeartInterval: 600 } });
  await pulled.wait(c => c.room.settings.bossKickDistance === 300 && c.room.settings.bossSpeed === 0);
  await pulled.startEncounter('TIMUR');
  await pulled.wait(c => {
    const p = c.frame?.actors.find(p => p.id === c.id);
    return p && p.tongueHitTick > 0 && p.forcedUntil > c.frame.motionTick && p.forcedVy < 0;
  });
  const pull = pulled.frame, fly = pull.actors.find(p => p.id === pulled.id);
  check(fly.hp === 99 && fly.y > pull.bossY && fly.forcedVy < 0, 'tongue hit authoritatively pulls the fly toward Timur');
  const spectator = await new Client().open(); clients.push(spectator);
  spectator.send({ type: 'join', name: 'Pull Observer', code: pulled.room.code });
  await spectator.wait(c => c.frame?.actors.some(p => p.forcedUntil > c.frame.motionTick));
  check(spectator.room.settings.bossKickDistance === 300, 'late spectator receives custom kick settings and active displacement');
  await pulled.wait(c => {
    const p = c.frame.actors.find(p => p.id === c.id);
    return p.forcedUntil > c.frame.motionTick && p.y < c.frame.bossY && Math.abs(Math.hypot(p.forcedVx,p.forcedVy)-1200) < .1;
  });
  const kicked = pulled.frame.actors.find(p => p.id === pulled.id);
  check(pulled.frame.kickTime >= 0 && pulled.frame.kickTime < .3, 'authoritative kick animation clock reaches clients');
  check(pulled.frame.kickLeft === false, 'fly right of Timur receives a right-leg kick');
  check(kicked.hp === 98, 'close-range kick pushes the pulled fly away and deals one additional HP');
  await pulled.wait(c => c.frame.motionTick >= kicked.forcedUntil);
  const landed = pulled.frame.actors.find(p => p.id === pulled.id);
  check(landed.hp === 98 && landed.y < pulled.frame.bossY - 290 && landed.y >= 20, 'kick completes within arena bounds');
  console.log(`Timur integration: ${assertions} assertions passed.`);
} finally { clearInterval(movementTimer); await Promise.all(clients.map(c => c.close())); }
