import assert from 'node:assert/strict';
import { Client } from './client.mjs';

const clients = [];
const open = async () => { const client = await new Client().open(); clients.push(client); return client; };
let fire;
try {
  const host = await open(), guest = await open();
  host.send({ type: 'create', name: 'Boss host' }); await host.wait(c => c.room);
  guest.send({ type: 'join', name: 'Boss guest', code: host.room.code }); await guest.wait(c => c.room);
  assert.equal(guest.room.mode, 'WAVES');
  guest.send({ type: 'match', mode: 'BOSS', boss: 'KIRILL' });
  await guest.wait(c => c.messages.some(m => m.type === 'error' && /host/.test(m.message)));
  assert.equal(guest.room.mode, 'WAVES');
  host.send({ type: 'settings', settings: { playerHp: 1000, bossHp: 1, brunoHp: 1, kirillHp: 1, andreyHp: 1, dimaHp: 1, yaroslavHp: 1, mentorHp: 1, vladHp: 1, vladSpeed: 0,
    playerDamage: 100, playerRate: 10, playerBulletSpeed: 3000, bossSpeed: 0 } });
  await guest.wait(c => c.room.settings.playerHp === 1000);
  for (const boss of ['TIMUR', 'KIRILL', 'MENTOR', 'VLAD']) {
    host.send({ type: 'match', mode: 'BOSS', boss });
    await guest.wait(c => c.room.mode === 'BOSS' && c.room.selectedBoss === boss);
    const previousEpoch = host.room.epoch;
    host.send({ type: 'start' });
    await host.wait(c => c.frame?.epoch > previousEpoch && c.frame.epoch === c.room.epoch);
    assert.equal(host.room.encounter, boss); assert.equal(host.room.wave, 1);
    assert.equal(host.room.bossMaxHp, 2); assert.equal(host.room.brunoMaxHp, 2);
    assert.equal(host.frame.bossHp, 2);
    const waiting = await open();
    waiting.send({ type: 'join', name: 'Waiting observer', code: host.room.code });
    await waiting.wait(c => c.room && c.frame);
    assert.equal(waiting.room.bossMaxHp, 2); assert.equal(waiting.room.brunoMaxHp, 2);
    assert.equal(waiting.room.players.find(p => p.id === waiting.id).inRound, false);
    await waiting.close(); await host.wait(c => c.room.players.length === 2);
    assert.equal(host.room.bossMaxHp, 2);
    host.send({ type: 'match', mode: 'WAVES', boss });
    await host.wait(c => c.messages.some(m => m.type === 'error' && /lobby/.test(m.message)));
    fire = setInterval(() => { if (host.room.state === 'PLAYING') host.shootBoss(); }, 40);
    await Promise.all([host.wait(c => c.room.state === 'VICTORY', 60000), guest.wait(c => c.room.state === 'VICTORY', 60000)]);
    clearInterval(fire); fire = undefined;
    await host.wait(c => c.frame?.state === 2);
    assert.ok(host.frame.impacts.some(hit => hit.damage > 0), 'The victory frame retains the lethal impact');
    assert.equal(host.room.wave, 1); assert.equal(guest.room.encounter, boss);
    assert.deepEqual(host.room.matchResults, guest.room.matchResults);
    assert.ok(host.room.matchResults.find(p => p.id === host.id).damage > 0);
    assert.ok(host.room.matchResults.every(p => p.survivalSeconds > 0));
    const results = structuredClone(host.room.matchResults);
    const observer = await open();
    observer.send({ type: 'join', name: 'Results observer', code: host.room.code });
    await observer.wait(c => c.room && c.frame);
    assert.equal(observer.room.state, 'VICTORY'); assert.equal(observer.room.selectedBoss, boss);
    assert.deepEqual(observer.room.matchResults, results);
    assert.equal(observer.room.players.find(p => p.id === observer.id).inRound, false);
    await host.wait(c => c.room.players.some(p => p.id === observer.id));
    await observer.close();
    await host.wait(c => c.room.players.length === 2);
    const epoch = host.room.epoch;
    host.send({ type: 'start' }); await host.wait(c => c.frame?.epoch > epoch);
    assert.equal(host.room.mode, 'BOSS'); assert.equal(host.room.encounter, boss);
    assert.deepEqual(host.room.matchResults, []); assert.equal(host.room.wave, 1);
    host.send({ type: 'surrender' }); await guest.wait(c => c.room.state === 'DEFEAT');
    assert.equal(guest.room.matchResults.length, 2);
    host.send({ type: 'lobby' }); await host.wait(c => c.room.state === 'LOBBY');
    assert.deepEqual(host.room.matchResults, []);
  }
  host.send({ type: 'match', mode: 'WAVES', boss: 'TIMUR' });
  await guest.wait(c => c.room.mode === 'WAVES');
  host.send({ type: 'start' }); await host.wait(c => c.room.state === 'PLAYING');
  assert.equal(host.room.mode, 'WAVES');
  host.send({ type: 'surrender' }); await host.wait(c => c.room.state === 'DEFEAT');
  console.log('Boss battles: all complete encounters, shared selection, victory statistics, results joins, restart, surrender and return to waves passed.');
} finally {
  clearInterval(fire);
  await Promise.all(clients.map(client => client.close()));
}
