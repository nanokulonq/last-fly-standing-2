import assert from 'node:assert/strict';
import { Client } from './client.mjs';
import { BrunoPhase, KirillEffect, KirillFlight, KirillPhase } from '../src/protocol.mjs';

const host = await new Client().open(), guest = await new Client().open(), spectator = await new Client().open();
let fire;
try {
  host.send({ type: 'create', name: 'Kirill host' });
  await host.wait(c => c.room);
  assert.equal(host.room.encounter, 'TIMUR');
  guest.send({ type: 'join', code: host.room.code, name: 'Kirill guest' });
  await guest.wait(c => c.room);
  guest.send({ type: 'encounter', encounter: 'KIRILL' });
  await guest.wait(c => c.messages.some(m => m.type === 'error' && /host/i.test(m.message)));
  host.send({ type: 'encounter', encounter: 'KIRILL' });
  await guest.wait(c => c.room.encounter === 'KIRILL');
  host.send({ type: 'settings', settings: { ...host.room.settings, bossHp: 12, bossSpeed: 0, playerHp: 100,
    playerDamage: 5, playerRate: 12, playerBulletSpeed: 3000, pickupHeartInterval: 600,
    pickupUpgradeMinInterval: 600, pickupUpgradeMaxInterval: 600 } });
  await guest.wait(c => c.room.settings.bossHp === 12);
  host.send({ type: 'start' });
  await host.wait(c => c.frame?.kirill?.count >= 2);
  assert.equal(host.frame.kirill.phase, KirillPhase.preparation);
  assert.equal(host.frame.bruno.phase, BrunoPhase.dormant);
  assert.equal(host.frame.arrowCount, 0);

  spectator.send({ type: 'join', code: host.room.code, name: 'Kirill spectator' });
  const snapshot = await spectator.wait(c => c.frame?.kirill && c.frame);
  assert.equal(snapshot.kirill.flights.length, snapshot.kirill.count);
  assert.equal(snapshot.kirill.effects.length, 0);
  assert.equal(snapshot.kirill.statuses.size, 2);
  assert.equal(spectator.room.players.find(p => p.id === spectator.id).inRound, false);
  const interview = await host.wait(c => c.frame?.kirill?.phase === KirillPhase.interview && c.frame, 40_000);
  assert.equal(interview.kirill.started, 1800);
  await guest.wait(c => c.frame?.kirill?.flights.some(f => f.kind === KirillFlight.ricochet));

  fire = setInterval(() => host.shootBoss(), 80);
  const transform = await host.wait(c => c.frame?.kirill?.phase === KirillPhase.transformation && c.frame);
  clearInterval(fire);
  assert.equal(transform.bossHp, 0);
  assert.equal(transform.state, 1);
  assert.equal(transform.kirill.count, 0);
  const final = await guest.wait(c => c.frame?.kirill?.phase === KirillPhase.final && c.frame);
  assert.equal(final.kirill.started - transform.kirill.started, 60);
  assert.ok(final.motionTick - transform.motionTick <= 3);
  assert.equal(final.bossHp, 12);

  const target = await host.wait(c => {
    const frame = c.frame;
    for (const flight of frame.kirill.flights) {
      if (flight.kind !== KirillFlight.cracking) continue;
      const actor = frame.actors.find(a => Math.hypot(a.x - flight.x, a.y - flight.y) < 800);
      if (actor) return { pilot: actor.id === host.id ? host : guest, flight };
    }
    return false;
  }, 16_000);
  target.pilot.send({ type: 'skill', epoch: host.room.epoch, slot: 'R', x: target.flight.x, y: target.flight.y });
  const laser = await host.wait(c => c.frame?.kirill?.effects.some(effect => effect.kind === KirillEffect.laser) && c.frame);
  const beam = laser.kirill.effects.find(effect => effect.kind === KirillEffect.laser);
  assert.ok(Math.hypot(beam.endX - beam.x, beam.endY - beam.y) < 800);
  assert.ok(laser.kirill.removed.length > 0);
  assert.ok(laser.kirill.statuses.get(target.pilot.id).laserReady > laser.motionTick);

  fire = setInterval(() => host.shootBoss(), 80);
  await host.wait(c => c.room.state === 'VICTORY');
  clearInterval(fire);
  assert.equal(host.frame.bossHp, 0);
  assert.ok(host.frame.impacts.some(impact => impact.boss === 2 && impact.damage > 0));
  const epoch = host.room.epoch;
  host.send({ type: 'start' });
  await spectator.wait(c => c.frame?.epoch === epoch + 1 && c.frame.kirill.phase === KirillPhase.preparation);
  assert.equal(spectator.room.players.find(p => p.id === spectator.id).inRound, true);
  assert.equal(spectator.frame.kirill.statuses.get(target.pilot.id).laserReady, 0);
  console.log('Kirill integration: host selection, late snapshot, ricochet, revival, electric laser, victory and restart passed.');
} finally {
  clearInterval(fire);
  await Promise.all([host.close(), guest.close(), spectator.close()]);
}
