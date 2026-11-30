import assert from 'node:assert/strict';
import { Client } from './client.mjs';
import { BrunoPhase, KirillEffect, KirillFlight, KirillPhase } from '../src/protocol.mjs';

const host = await new Client().open(), guest = await new Client().open(), spectator = await new Client().open();
let fire, approach;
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
  const { kirill: defaults, ...base } = host.room.settings;
  assert.equal(defaults.stunDuration, .75);
  host.send({ type: 'settings', settings: { ...base, bossHp: 12, bossSpeed: 0, playerHp: 100,
    playerDamage: 5, playerRate: 12, playerBulletSpeed: 3000, pickupHeartInterval: 600,
    pickupUpgradeMinInterval: 600, pickupUpgradeMaxInterval: 600 } });
  await guest.wait(c => c.room.settings.bossHp === 12);
  host.send({ type: 'settings', settings: { kirill: { bookImpactDuration: 5.01 } } });
  const rejected = await host.wait(c => c.messages.find(m => m.type === 'error'));
  assert.match(rejected.message, /settings/i);
  const tuned = { preparationDuration: 6, bookWindup: .2, stunDuration: 1.1, bodyRadiusY: 100,
    bodyContactInterval: .2, transformationDuration: .6, coconutCrackDuration: .8 };
  host.send({ type: 'settings', settings: { kirill: tuned } });
  await guest.wait(c => c.room.settings.kirill.stunDuration === tuned.stunDuration);
  host.send({ type: 'settings', settings: { kirill: { coconutBlastRadius: 200 } } });
  await guest.wait(c => c.room.settings.kirill.coconutBlastRadius === 200);
  assert.equal(guest.room.settings.kirill.questionInterval, defaults.questionInterval);
  assert.equal(guest.room.settings.kirill.bookImpactDuration, defaults.bookImpactDuration);
  assert.equal(guest.room.settings.kirill.stunDuration, tuned.stunDuration);
  assert.equal(guest.room.settings.bossHp, 12);
  host.send({ type: 'start' });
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
  assert.ok(stunLength >= 64 && stunLength <= 66);
  const fly = stunned.actors.find(a => a.id === host.id);
  assert.ok(fly.hp <= 97, 'The fly took body contact damage before the book stun');
  assert.ok(stunned.playerHits.some(hit => hit.player === host.id && hit.damage === 2), 'Book damage is delivered alongside the stun');
  assert.ok(fly.y >= stunned.bossY + tuned.bodyRadiusY + 20, 'The body stopped the fly at the configured surface');
  const interview = await host.wait(c => c.frame?.kirill?.phase === KirillPhase.interview && c.frame, 10_000);
  assert.equal(interview.kirill.started, tuned.preparationDuration * 60);
  await guest.wait(c => c.frame?.kirill?.flights.some(f => f.kind === KirillFlight.ricochet));

  fire = setInterval(() => host.shootBoss(), 80);
  const transform = await host.wait(c => c.frame?.kirill?.phase === KirillPhase.transformation && c.frame);
  clearInterval(fire);
  assert.equal(transform.bossHp, 0);
  assert.equal(transform.state, 1);
  assert.equal(transform.kirill.count, 0);
  const final = await guest.wait(c => c.frame?.kirill?.phase === KirillPhase.final && c.frame);
  assert.equal(final.kirill.started - transform.kirill.started, tuned.transformationDuration * 60);
  assert.ok(final.motionTick - transform.motionTick <= 3);
  assert.equal(final.bossHp, 12);

  const burst = await host.wait(c => c.frame?.kirill?.effects.some(effect => effect.kind === KirillEffect.ban
    || effect.kind === KirillEffect.mock) && c.frame, 16_000);
  assert.ok(burst.kirill.removed.length > 0);

  fire = setInterval(() => host.shootBoss(), 80);
  await host.wait(c => c.room.state === 'VICTORY');
  clearInterval(fire);
  assert.equal(host.frame.bossHp, 0);
  assert.ok(host.frame.impacts.some(impact => impact.boss === 2 && impact.damage > 0));
  const epoch = host.room.epoch;
  host.send({ type: 'start' });
  await spectator.wait(c => c.frame?.epoch === epoch + 1 && c.frame.kirill.phase === KirillPhase.preparation);
  assert.equal(spectator.room.players.find(p => p.id === spectator.id).inRound, true);
  assert.deepEqual(spectator.frame.kirill.statuses.get(host.id), { stunnedUntil: 0, pullUntil: 0 });
  console.log('Kirill integration: settings, body collision, stun, late snapshot, ricochet, revival, coconut burst and restart passed.');
} finally {
  clearInterval(approach);
  clearInterval(fire);
  await Promise.all([host.close(), guest.close(), spectator.close()]);
}
