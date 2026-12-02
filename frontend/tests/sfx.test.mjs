import { strict as assert } from 'node:assert';
import { test } from 'node:test';
import { createSfxPlayer, enqueueDamageFrame, spatialMix, SFX_LIMITS } from '../src/sfx.mjs';

class Node {
  connections = [];
  gain = { value: 1, setValueAtTime(value) { this.value = value; } };
  pan = { value: 0, setValueAtTime(value) { this.value = value; } };
  connect(node) { this.connections.push(node); }
  disconnect() { this.connections.length = 0; }
}
class Source extends Node {
  starts = 0;
  stopped = false;
  start() { assert.equal(this.starts++, 0, 'Sources must be one-shot'); }
  stop() { this.stopped = true; }
  end() { this.onended?.(); }
}
class Context {
  state = 'running'; currentTime = 0; destination = new Node(); sources = []; gains = []; panners = []; decoded = 0;
  createGain() { const n = new Node(); this.gains.push(n); return n; }
  createStereoPanner() { const n = new Node(); this.panners.push(n); return n; }
  createBufferSource() { const n = new Source(); this.sources.push(n); return n; }
  async decodeAudioData(bytes) { this.decoded++; return { bytes }; }
  async resume() { this.state = 'running'; }
  async close() { this.state = 'closed'; }
}
async function setup(options = {}) {
  const context = new Context(), target = new EventTarget(), tasks = [], fetched = [];
  let contexts = 0;
  const samples = { player: ['player'], boss0: ['a', 'b', 'c'], boss1: ['a', 'b', 'c'], boss2: ['a', 'b', 'c'] };
  const audio = createSfxPlayer({ samples, activationTarget: target, createContext: () => { contexts++; return context; },
    fetchAudio: async url => { fetched.push(url); return { ok: true, arrayBuffer: async () => url }; },
    schedule: fn => tasks.push(fn), random: () => 0, ...options });
  await Promise.all([audio.preload(), audio.preload()]);
  audio.setActive(true);
  const event = (extra = {}) => ({ type: 'player', own: false, boss: false, x: 0, y: 0, listenerX: 0, listenerY: 0, ...extra });
  return { audio, context, target, fetched, event, get contexts() { return contexts; },
    flush() { for (const fn of tasks.splice(0)) fn(); } };
}

test('one context, one decode/download per shared sample, permanently connected voice chains', async () => {
  const f = await setup();
  await f.audio.preload();
  assert.equal(f.contexts, 1);
  assert.deepEqual(f.fetched.sort(), ['a', 'b', 'c', 'player']);
  assert.equal(f.context.decoded, 4);
  assert.equal(f.context.gains.length, SFX_LIMITS.voices + 1);
  assert.equal(f.context.panners.length, SFX_LIMITS.voices);
  f.audio.enqueue(f.event());
  assert.equal(f.context.sources.length, 0, 'Network/render path only enqueues');
  f.flush();
  const first = f.context.sources[0], buffer = first.buffer;
  first.end();
  assert.equal(first.onended, null);
  assert.equal(first.connections.length, 0);
  f.context.currentTime = 1;
  f.audio.enqueue(f.event()); f.flush();
  assert.notEqual(f.context.sources[1], first);
  assert.equal(f.context.sources[1].buffer, buffer);
  assert.equal(f.context.gains.length, SFX_LIMITS.voices + 1);
  f.audio.dispose();
});

test('personal audio is centered at full gain; world audio falls off radially with horizontal pan', () => {
  assert.deepEqual(spatialMix(true, false, 99999, 99999, 0, 0), { gain: 1, pan: 0 });
  const near = spatialMix(false, false, 100, 0, 0, 0), far = spatialMix(false, false, 600, 0, 0, 0);
  assert(near.gain < .5 && far.gain < near.gain);
  assert(near.pan > 0);
  assert(spatialMix(false, false, -100, 0, 0, 0).pan < 0);
  assert.equal(spatialMix(false, true, 0, SFX_LIMITS.radius, 0, 0).gain, 0);
});

test('world throttling never blocks own sample, and every source has an independent slot gain', async () => {
  const f = await setup();
  f.audio.enqueue(f.event()); f.audio.enqueue(f.event()); f.audio.enqueue(f.event({ own: true })); f.flush();
  assert.equal(f.context.sources.length, 2);
  assert.equal(f.context.sources[0].connections[0].gain.value, SFX_LIMITS.teammateGain);
  assert.equal(f.context.sources[1].connections[0].gain.value, 1);
  f.audio.enqueue(f.event({ own: true })); f.flush();
  assert.equal(f.context.sources.length, 2);
  f.context.currentTime = .1;
  f.audio.enqueue(f.event({ own: true })); f.flush();
  assert.equal(f.context.sources.length, 3);
  f.audio.dispose();
});

test('boss family throttling survives random variants; positive damage selects a random shared variant', async () => {
  let value = 0;
  const f = await setup({ random: () => value });
  const boss = f.event({ type: 'boss0', boss: true });
  f.audio.enqueue(boss); f.flush(); value = .99;
  f.context.currentTime = .1; f.audio.enqueue(boss); f.flush();
  assert.equal(f.context.sources.length, 1);
  f.context.currentTime = .3; f.audio.enqueue(boss); f.flush();
  assert.equal(f.context.sources[0].buffer.bytes, 'a');
  assert.equal(f.context.sources[1].buffer.bytes, 'c');
  f.context.currentTime = .6; f.audio.enqueue({ ...boss, type: 'boss2' }); f.flush();
  assert.equal(f.context.sources[2].buffer, f.context.sources[1].buffer);
  f.audio.dispose();
});

test('a shared sample cannot start within 40 ms on two boss banks', async () => {
  const f = await setup();
  f.audio.enqueue(f.event({ type: 'boss0', boss: true }));
  f.audio.enqueue(f.event({ type: 'boss1', boss: true })); f.flush();
  assert.equal(f.context.sources.length, 1);
  f.context.currentTime = .041;
  f.audio.enqueue(f.event({ type: 'boss1', boss: true })); f.flush();
  assert.equal(f.context.sources.length, 2);
  f.audio.dispose();
});

test('bounded burst queue retains personal damage and ignores inaudible events', async () => {
  const f = await setup();
  for (let i = 0; i < 10000; i++) f.audio.enqueue(f.event());
  f.audio.enqueue(f.event({ own: true })); f.flush();
  assert.equal(f.context.sources.length, 2);
  assert(f.context.sources.some(source => source.connections[0].gain.value === 1));
  f.context.currentTime = 1;
  f.audio.enqueue(f.event({ x: SFX_LIMITS.radius })); f.flush();
  assert.equal(f.context.sources.length, 2);
  f.audio.dispose();
});

test('more distinct banks than queue slots remain bounded and retain an incoming personal event', async () => {
  const samples = Object.fromEntries(Array.from({ length: 20 }, (_, i) => [`bank${i}`, [`clip${i}`]]));
  const f = await setup({ samples });
  for (let i = 0; i < 19; i++) f.audio.enqueue(f.event({ type: `bank${i}` }));
  f.audio.enqueue(f.event({ type: 'bank19', own: true })); f.flush();
  assert.equal(f.context.sources.length, SFX_LIMITS.queue);
  assert(f.context.sources.some(source => source.buffer.bytes === 'clip19'));
  f.audio.dispose();
});

test('saturated voice pool evicts foreign first and world audio cannot stop personal voices', async () => {
  const f = await setup();
  for (let i = 0; i < SFX_LIMITS.voices; i++) {
    f.context.currentTime = i;
    f.audio.enqueue(f.event({ own: i !== 0 })); f.flush();
  }
  const staleEnded = f.context.sources[0].onended;
  f.context.currentTime = 10;
  f.audio.enqueue(f.event({ own: true })); f.flush();
  assert(f.context.sources[0].stopped);
  assert.equal(f.context.sources.filter(source => !source.stopped).length, SFX_LIMITS.voices);
  staleEnded();
  f.context.currentTime = 11;
  f.audio.enqueue(f.event()); f.flush();
  assert.equal(f.context.sources.length, SFX_LIMITS.voices + 1);
  f.audio.enqueue(f.event({ own: true })); f.flush();
  assert(f.context.sources[1].stopped, 'Personal audio reclaims the oldest own voice when necessary');
  f.audio.dispose();
});

test('reset clears scheduled events and throttles, pause/dispose stops voices and removes activation', async () => {
  const f = await setup();
  f.audio.enqueue(f.event()); f.audio.reset(); f.flush();
  assert.equal(f.context.sources.length, 0);
  f.audio.enqueue(f.event()); f.flush();
  f.audio.setActive(false);
  assert(f.context.sources[0].stopped);
  f.audio.enqueue(f.event()); f.flush();
  assert.equal(f.context.sources.length, 1);
  f.audio.setActive(true); f.audio.enqueue(f.event()); f.flush();
  assert.equal(f.context.sources.length, 2);
  f.audio.dispose(); f.audio.dispose();
  assert.equal(f.context.state, 'closed');
  assert(f.context.sources.every(source => source.onended === null && source.connections.length === 0));
  assert(f.context.gains.every(node => node.connections.length === 0));
  f.target.dispatchEvent(new Event('pointerdown'));
  f.audio.enqueue(f.event()); f.flush();
  assert.equal(f.context.state, 'closed');
});

test('dedicated master volume updates active voices, mute drops backlog and resumes without stale audio', async () => {
  const f = await setup();
  f.audio.enqueue(f.event({ own: true })); f.flush();
  f.audio.setVolume(.25);
  assert.equal(f.context.gains[0].gain.value, .25);
  assert.equal(f.context.sources[0].connections[0].gain.value, 1);
  f.audio.setVolume(0);
  assert(f.context.sources[0].stopped);
  f.audio.enqueue(f.event()); f.flush();
  assert.equal(f.context.sources.length, 1);
  f.audio.setVolume(1); f.audio.enqueue(f.event({ own: true })); f.flush();
  assert.equal(f.context.sources.length, 2);
  f.audio.reset(); assert.equal(f.context.gains[0].gain.value, 1);
  f.audio.dispose();
});

test('blocked autoplay drops old events and resumes from a gesture', async () => {
  const f = await setup();
  f.context.state = 'suspended';
  f.audio.enqueue(f.event()); f.flush();
  assert.equal(f.context.sources.length, 0);
  f.target.dispatchEvent(new Event('keydown'));
  await Promise.resolve();
  assert.equal(f.context.state, 'running');
  f.audio.enqueue(f.event()); f.flush();
  assert.equal(f.context.sources.length, 1);
  f.audio.dispose();
});

test('failed loads retry without redecoding successful siblings; dispose aborts in-flight fetches', async () => {
  let fail = true, signal;
  const f = await setup({ fetchAudio: async (url, options) => {
    signal = options.signal;
    return { ok: url !== 'c' || !fail, arrayBuffer: async () => url };
  } });
  assert.equal(f.context.decoded, 3);
  fail = false; await f.audio.preload();
  assert.equal(f.context.decoded, 4);
  f.audio.dispose(); assert(signal.aborted);
});

test('disposing during a delayed download prevents late decoding and playback', async () => {
  let resolveFetch, signal;
  const context = new Context();
  const audio = createSfxPlayer({ samples: { player: ['delayed'] }, activationTarget: new EventTarget(),
    createContext: () => context, fetchAudio: (_, options) => {
      signal = options.signal;
      return new Promise(resolve => { resolveFetch = resolve; });
    } });
  const pending = audio.preload();
  audio.dispose(); assert(signal.aborted);
  resolveFetch({ ok: true, arrayBuffer: async () => 'late' });
  await pending;
  assert.equal(context.decoded, 0);
  assert.equal(context.state, 'closed');
});

test('accepted frame adapter skips snapshots, zero damage and departed actors; preserves lethal hits', () => {
  const events = [], audio = { enqueue: event => events.push(event) };
  const frame = { actors: [{ id: 1, x: 100, y: 200, hp: 0 }, { id: 2, x: 300, y: 200 }], bossX: 1000, bossY: 500,
    playerHits: [{ player: 2, tick: 11, x: 300, y: 200 }, { player: 1, tick: 11, x: 100, y: 200 },
      { player: 1, tick: 10 }, { player: 3, tick: 11 }],
    impacts: [{ boss: 0, tick: 11, damage: 0 }, { boss: 0, tick: 10, damage: 1 },
      { boss: 1, tick: 11, damage: 2, x: 500, y: 300 }, { boss: 2, tick: 11, damage: 5, x: 900, y: 500 }] };
  enqueueDamageFrame(audio, frame, 1, 10);
  assert.deepEqual(events.map(event => [event.type, event.own]), [['player', true], ['player', false], ['boss1', false], ['boss2', false]]);
  assert(events.every(event => event.listenerX === 100 && event.listenerY === 200));
  events.length = 0; enqueueDamageFrame(audio, frame, 99, 10);
  assert(events.every(event => !event.own && event.listenerX === 1000 && event.listenerY === 500));
});
