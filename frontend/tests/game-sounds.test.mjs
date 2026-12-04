import { strict as assert } from 'node:assert';
import { test } from 'node:test';
import { readFile } from 'node:fs/promises';
import { createGameSoundEvents } from '../src/gameSoundEvents.mjs';
import { soundCatalog, shotSounds } from '../src/soundCatalog.mjs';
import { BrunoPhase } from '../src/protocol.mjs';

function fixture() {
  const events = [], loops = [];
  const adapter = createGameSoundEvents({ enqueue: event => events.push(event), setLoop: (key, event) => loops.push({ key, event }) });
  const frame = { state: 1, tick: 11, bossX: 1000, bossY: 500, fightPhase: 0,
    actors: [{ id: 1, x: 100, y: 200, hp: 0 }, { id: 2, x: 300, y: 200 }],
    playerHits: [], impacts: [], spawned: [], tongue: { phase: 0, attackId: 0 },
    bruno: { phase: BrunoPhase.dormant, time: 0, hp: 100, x: 600, y: 400 } };
  return { frame, adapter, events, loops, receive(baseline = 10, encounter = 'TIMUR', id = 1) { adapter.receive(frame, id, baseline, encounter); } };
}

test('homing snowball upserts do not replay firing sounds, and a new birth still plays', () => {
  const f = fixture();
  f.frame.spawned = [{ team: 0, born: 11, owner: 1, kind: 6, x: 100, y: 200 }];
  f.receive(); assert.equal(f.events.length, 1); assert.equal(f.events[0].type, 'shotIce');
  f.frame.tick = 14; f.receive(); assert.equal(f.events.length, 1);
  f.frame.tick = 17; f.frame.spawned.push({ ...f.frame.spawned[0], born: 16 });
  f.receive(); assert.equal(f.events.length, 2);
});

test('Mentor finale laser audio follows either living owner and stops on phase cleanup', () => {
  const f = fixture();
  f.frame.bossHp = 150;
  f.frame.mentor = { phase: 4, assistantHp: 150, assistantX: 800, assistantY: 400,
    mentorEyes: { phase: 2, time: 1.2 }, assistantEyes: { phase: 2, time: .8 } };
  f.receive(10, 'MENTOR');
  assert.equal(f.loops.at(-1).event.x, 1000);
  f.frame.bossHp = 0;
  f.receive(10, 'MENTOR');
  assert.equal(f.loops.at(-1).event.x, 800);
  f.frame.mentor.assistantEyes.phase = 0;
  f.receive(10, 'MENTOR');
  assert.equal(f.loops.at(-1).event, null);
  f.frame.mentor.assistantEyes.phase = 2; f.frame.mentor.phase = 3;
  f.receive(10, 'MENTOR');
  assert.equal(f.loops.at(-1).event, null);
});

test('frame adapter skips historical/zero/departed hits and preserves lethal damage', () => {
  const f = fixture();
  f.frame.playerHits = [{ player: 2, tick: 11, x: 300, y: 200 }, { player: 1, tick: 11, x: 100, y: 200 },
    { player: 1, tick: 10 }, { player: 3, tick: 11 }];
  f.frame.impacts = [{ boss: 0, tick: 11, damage: 0 }, { boss: 0, tick: 10, damage: 1 },
    { boss: 1, tick: 11, damage: 2, x: 500, y: 300 }, { boss: 2, tick: 11, damage: 5, x: 900, y: 500 }, { boss: 3, tick: 11, damage: 1, x: 1000, y: 500 }];
  f.receive();
  assert.deepEqual(f.events.map(e => [e.type, e.own]), [['playerHurt', true], ['playerHurt', false], ['brunoHurt', false], ['kirillHurt', false], ['mentorHurt', false]]);
  assert(f.events.every(e => e.listenerX === 100 && e.listenerY === 200));
  f.events.length = 0; f.receive(10, 'TIMUR', 99);
  assert(f.events.every(e => !e.own && e.listenerX === 1000 && e.listenerY === 500));
});

test('Vlad uses the default hurt bank and ignores snapshot history', () => {
  const f = fixture(); f.frame.impacts = [{ boss: 5, tick: 11, damage: 1, x: 900, y: 500 }];
  f.receive(10, 'VLAD'); assert.equal(f.events[0].type, 'timurHurt');
  f.events.length = 0; f.receive(11, 'VLAD'); assert.equal(f.events.length, 0);
});

test('shots use immutable projectile style, including empowered Volt, and ignore old/enemy births', () => {
  const f = fixture();
  for (let kind = 0; kind < 6; kind++) f.frame.spawned.push({ kind, team: 0, born: 11, owner: kind % 2 + 1, x: 400, y: 300 });
  f.frame.spawned.push({ kind: 2, team: 1, born: 11 }, { kind: 3, team: 0, born: 10 });
  f.receive();
  assert.deepEqual(f.events.map(e => [e.type, e.own]), [['shotDefault', true], ['shotIce', true], ['shotVolt', true], ['shotDefault', false], ['shotVolt', false], ['shotDefault', false]]);
  assert.equal(shotSounds[0], shotSounds[1]);
  assert.equal(shotSounds[3], shotSounds[4]);
});

test('tongue plays once at extension/chase, never at warning/retraction or across repeated frames', () => {
  const f = fixture();
  f.frame.tongue = { phase: 1, attackId: 1 }; f.receive(); assert.equal(f.events.length, 0);
  f.frame.tongue.phase = 2; f.receive(); f.receive();
  f.frame.tongue.phase = 3; f.receive();
  f.frame.tongue.phase = 4; f.receive();
  assert.deepEqual(f.events.map(e => e.type), ['timurTongue']);
  f.frame.tongue = { phase: 3, attackId: 2 }; f.receive();
  assert.equal(f.events.length, 2, 'A short extension skipped between broadcasts still plays once');
  f.adapter.reset(); f.frame.tongue = { phase: 2, attackId: 1 }; f.receive();
  assert.equal(f.events.length, 3, 'A new epoch may reuse attack IDs');
});

test('a simultaneous tongue volley plays once and spin audio follows its independent state', () => {
  const f = fixture();
  f.frame.timurAttacks = { tongues: [{phase:2,attackId:3},{phase:2,attackId:3}], spin: {phase:2,time:.5} };
  f.frame.bruno.phase = BrunoPhase.cooldown;
  f.receive(); f.receive();
  assert.deepEqual(f.events.map(e => e.type), ['timurTongue']);
  assert.equal(f.loops.at(-1).event.elapsed, .5);
  f.frame.timurAttacks.spin.phase = 0; f.receive();
  assert.equal(f.loops.at(-1).event, null);
  f.adapter.reset(); f.frame.tick = 11; f.receive(11);
  f.frame.tick = 12; f.receive(11);
  assert.equal(f.events.length, 1, 'A snapshot never replays an ongoing volley');
});

test('snapshots and returning tabs do not replay tongue starts; warning joins hear a future launch', () => {
  const f = fixture();
  f.frame.tongue = { phase: 2, attackId: 4 }; f.receive(11);
  f.frame.tick = 12; f.receive(11); assert.equal(f.events.length, 0);
  f.adapter.suspend(); f.frame.tongue = { phase: 3, attackId: 8 }; f.receive();
  assert.equal(f.events.length, 0);
  f.adapter.reset(); f.frame.tick = 11; f.frame.tongue = { phase: 1, attackId: 4 }; f.receive(11);
  f.frame.tick = 12; f.frame.tongue.phase = 2; f.receive(11);
  assert.equal(f.events.length, 1);
});

test('laser follows firing state through slow duration and snapshots; death/cutscene/cancellation stops it', () => {
  const f = fixture();
  f.frame.bruno.phase = BrunoPhase.warning; f.receive(); assert.equal(f.loops.at(-1).event, null);
  f.frame.bruno.phase = BrunoPhase.firing; f.frame.bruno.time = 9; f.receive(11);
  assert.deepEqual(f.loops.at(-1).event, { type: 'brunoLaser', own: false, x: 600, y: 400, listenerX: 100, listenerY: 200, elapsed: 9 });
  f.frame.bruno.x = 800; f.frame.bruno.y = 700; f.receive(); assert.equal(f.loops.at(-1).event.y, 700);
  f.frame.bruno.phase = BrunoPhase.cooldown; f.receive(); assert.equal(f.loops.at(-1).event, null);
  f.frame.bruno.phase = BrunoPhase.firing; f.frame.bruno.hp = 0; f.receive(); assert.equal(f.loops.at(-1).event, null);
  f.frame.bruno.hp = 100; f.frame.fightPhase = 2; f.receive(); assert.equal(f.loops.at(-1).event, null);
  f.frame.fightPhase = 0; f.frame.state = 3; f.receive(); assert.equal(f.loops.at(-1).event, null);
  f.frame.state = 1; f.receive(10, 'KIRILL'); assert.equal(f.loops.at(-1).event, null);
});

test('every configured sample exists as mono PCM; distinct boss/shot banks share only intended files', async () => {
  const urls = new Set(Object.values(soundCatalog).flatMap(d => d.files));
  assert.equal(urls.size, 25);
  for (const url of urls) {
    const bytes = await readFile(new URL(`../public${url}`, import.meta.url));
    assert.equal(bytes.toString('ascii', 0, 4), 'RIFF');
    assert.equal(bytes.toString('ascii', 8, 12), 'WAVE');
    assert.equal(bytes.readUInt16LE(22), 1);
    assert.equal(bytes.readUInt32LE(24), 44100);
    assert(bytes.length > 44);
  }
  assert.equal(soundCatalog.mentorHurt.files.length, 6);
  assert.notDeepEqual(soundCatalog.mentorHurt.files, soundCatalog.timurHurt.files);
  for (let i = 0; i < 6; i++) assert.deepEqual(await readFile(new URL(`../public${soundCatalog.mentorHurt.files[i]}`, import.meta.url)), await readFile(new URL(`../public${soundCatalog.timurHurt.files[i]}`, import.meta.url)));
  assert.equal(soundCatalog.shotIce.files.length, 4);
  assert.equal(soundCatalog.shotVolt.files.length, 4);
  assert.deepEqual(soundCatalog.kirillHurt.files, soundCatalog.timurHurt.files);
  assert.notDeepEqual(soundCatalog.brunoHurt.files, soundCatalog.timurHurt.files);
});
