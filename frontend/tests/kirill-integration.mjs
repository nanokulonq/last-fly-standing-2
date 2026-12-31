import assert from 'node:assert/strict';
import { Client } from './client.mjs';
import { BrunoPhase, CarPhase, KirillEffect, KirillFlight, KirillPhase, YAROSLAV_BOSS } from '../src/protocol.mjs';

const host = await new Client().open(), guest = await new Client().open(), spectator = await new Client().open();
let fire, approach;
try {
  host.send({ type: 'create', name: 'Kirill host' });
  await host.wait(c => c.room);
  assert.equal(host.room.encounter, 'TIMUR');
  guest.send({ type: 'join', code: host.room.code, name: 'Kirill guest' });
  await guest.wait(c => c.room);
  const { kirill: defaults } = host.room.settings;
  assert.equal(defaults.stunDuration, .75);
  assert.equal(defaults.speed, 400);
  // The host stands beside Kirill for the whole preparation, so random flights need a large HP margin.
  // Keep Kirill still and remove the random course objects from shot and collision checks.
  host.send({ type: 'settings', settings: { bossHp: 12, kirillHp: 12, andreyHp: 6, dimaHp: 6, yaroslavHp: 6, bossSpeed: 0, kirill: { speed: 0, obstacleCount: 0 }, playerHp: 1000,
    playerDamage: 5, playerRate: 12, playerBulletSpeed: 3000, pickupHeartInterval: 600,
    pickupUpgradeMinInterval: 600, pickupUpgradeMaxInterval: 600 } });
  await guest.wait(c => c.room.settings.bossHp === 12);
  host.send({ type: 'settings', settings: { kirill: { bookImpactDuration: 5.01 } } });
  const rejected = await host.wait(c => c.messages.find(m => m.type === 'error'));
  assert.match(rejected.message, /settings/i);
  const tuned = { ...defaults, speed: 0, obstacleCount: 0 };
  host.send({ type: 'settings', settings: { kirill: { stunDuration: 1.1 } } });
  await host.wait(c => c.messages.filter(m => m.type === 'error').length === 2);
  assert.deepEqual(guest.room.settings.kirill, tuned);
  assert.equal(guest.room.settings.bossHp, 12);
  await host.startEncounter('KIRILL', [guest]);
  await host.wait(c => c.frame?.kirill?.count >= 2);
  assert.equal(host.frame.kirill.phase, KirillPhase.preparation);
  assert.equal(host.frame.bruno.phase, BrunoPhase.dormant);
  assert.equal(host.frame.arrowCount, 0);

  spectator.send({ type: 'join', code: host.room.code, name: 'Kirill spectator' });
  const snapshot = await spectator.wait(c => c.frame?.kirill && c.frame);
  assert.equal(snapshot.kirill.flights.length, snapshot.kirill.count);
  assert.equal(snapshot.kirill.effects.length, 0);
  assert.equal(snapshot.playerHits.length, 0);
  assert.equal(snapshot.kirill.statuses.size, 2);
  assert.equal(spectator.room.players.find(p => p.id === spectator.id).inRound, false);

  approach = setInterval(() => host.input(0, -1, 960, 540, false), 65);
  const stunned = await host.wait(c => c.frame.kirill?.statuses.get(c.id)?.stunnedUntil > c.frame.motionTick && c.frame);
  clearInterval(approach);
  host.input(0, 0, 960, 540, false);
  const stunLength = stunned.kirill.statuses.get(host.id).stunnedUntil - stunned.motionTick;
  assert.ok(stunLength >= 42 && stunLength <= 45);
  const fly = stunned.actors.find(a => a.id === host.id);
  assert.ok(fly.hp <= 997, 'The fly took body contact damage before the book stun');
  assert.ok(stunned.playerHits.some(hit => hit.player === host.id && hit.damage === 2), 'Book damage is delivered alongside the stun');
  assert.ok(fly.y >= stunned.bossY + tuned.bodyRadiusY + 20, 'The body stopped the fly at the fixed surface');
  const interview = await host.wait(c => c.frame?.kirill?.phase === KirillPhase.interview && c.frame, 35_000);
  assert.equal(interview.kirill.started, tuned.preparationDuration * 60);
  await guest.wait(c => c.frame?.kirill?.flights.some(f => f.kind === KirillFlight.mumble));

  fire = setInterval(() => host.shootBoss(), 80);
  const transform = await host.wait(c => c.frame?.kirill?.phase === KirillPhase.transformation && c.frame);
  clearInterval(fire);
  assert.equal(transform.bossHp, 0);
  assert.equal(transform.state, 1);
  assert.equal(transform.kirill.count, 0);
  const final = await guest.wait(c => c.frame?.kirill?.phase === KirillPhase.final && c.frame);
  assert.equal(final.kirill.started - transform.kirill.started, tuned.transformationDuration * 60);
  assert.ok(final.motionTick - transform.motionTick <= 3);
  assert.equal(final.bossHp, 24);

  const burst = await host.wait(c => c.frame?.kirill?.effects.some(effect => effect.kind === KirillEffect.ban
    || effect.kind === KirillEffect.mock) && c.frame, 16_000);
  assert.ok(burst.kirill.removed.length > 0);

  fire = setInterval(() => host.shootBoss(), 80);
  const angel = await host.wait(c => c.frame?.kirill?.phase === KirillPhase.angel && c.frame);
  clearInterval(fire);
  host.input(0, 0, angel.bossX, angel.bossY, false);
  assert.equal(angel.state, 1);
  assert.ok(angel.kirill.car.x > 0 && angel.kirill.car.hp === 0, 'The entrance point is available during the cutscene');
  const finale = await host.wait(c => c.frame?.kirill?.phase === KirillPhase.finale && c.frame, 15_000);
  assert.equal(finale.kirill.andreyMaxHp, 12, 'Base HP scales with two players');
  assert.equal(finale.kirill.dimaMaxHp, 12);
  assert.equal(finale.kirill.car.hp, 12);
  assert.equal(finale.kirill.car.maxHp, 12);
  assert.ok(finale.kirill.dimaHp > 0 && finale.bossHp > 0);
  const warned = await host.wait(c => c.frame?.kirill?.car.phase === CarPhase.warning && c.frame);
  const drove = await host.wait(c => {
    const car = c.frame?.kirill?.car;
    return car?.phase === CarPhase.driving && (car.x !== warned.kirill.car.x || car.y !== warned.kirill.car.y) && c.frame;
  });
  assert.equal(drove.kirill.car.endX, warned.kirill.car.endX, 'The locked route survives across frames');
  fire = setInterval(() => host.shootBoss(), 80);
  let hitYaroslav = false;
  const completed = await host.wait(c => {
    hitYaroslav ||= c.frame?.impacts.some(hit => hit.boss === YAROSLAV_BOSS);
    return c.room.choosingUpgrades && c.frame?.kirill?.car.hp === 0 && c.frame;
  }, 30_000);
  clearInterval(fire);
  assert.equal(completed.bossHp, 0);
  assert.equal(completed.kirill.dimaHp, 0);
  assert.equal(completed.kirill.car.hp, 0);
  assert.ok(hitYaroslav);
  const epoch = completed.epoch;
  await Promise.all([host, guest].map(c => c.chooseUpgrades()));
  await spectator.wait(c => c.frame?.epoch === epoch + 1);
  assert.equal(spectator.room.wave, 2);
  assert.ok(['TIMUR', 'MENTOR', 'VLAD'].includes(spectator.room.encounter));
  assert.equal(spectator.room.players.find(p => p.id === spectator.id).inRound, false);
  assert.equal(spectator.frame.kirill, null);
  assert.equal(spectator.frame.actors.length, 2);
  assert.ok(spectator.frame.actors.every(a => a.hp === spectator.room.players.find(p => p.id === a.id).upgrades.stats.playerHp));
  console.log('Kirill integration: settings, body collision, stun, late snapshot, mumbled phrases, revival, coconut burst, angel, three-boss finale, and next-wave cleanup passed.');
} finally {
  clearInterval(approach);
  clearInterval(fire);
  await Promise.all([host.close(), guest.close(), spectator.close()]);
}
