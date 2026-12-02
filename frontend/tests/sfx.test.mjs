import { strict as assert } from 'node:assert';
import { test } from 'node:test';
import { createSfxPlayer, spatialMix, SFX_LIMITS } from '../src/sfx.mjs';

const definition = (files, options = {}) => ({ files, gain: 1, worldGain: .3, minInterval: .09, sampleInterval: .04, priority: 100, loop: false, ...options });
const toCatalog = samples => Object.fromEntries(Object.entries(samples).map(([type, files]) => [type, definition(files,
  type.startsWith('boss') ? { worldGain: .45, minInterval: .24, priority: 70 } : {})]));
const mix = (own, boss, x, y, listenerX, listenerY) => spatialMix({ own, x, y, listenerX, listenerY }, definition([], { worldGain: boss ? .45 : .3 }));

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
  start(...args) { this.arguments = args; assert.equal(this.starts++, 0, 'Sources must be one-shot'); }
  stop(when = 0) { this.stopAt = when; if (when === 0) this.stopped = true; }
  end() { this.stopped = true; this.onended?.(); }
}
class Context {
  state = 'running'; currentTime = 0; destination = new Node(); sources = []; gains = []; panners = []; decoded = 0;
  createGain() { const n = new Node(); this.gains.push(n); return n; }
  createStereoPanner() { const n = new Node(); this.panners.push(n); return n; }
  createBufferSource() { const n = new Source(); this.sources.push(n); return n; }
  async decodeAudioData(bytes) { this.decoded++; return { bytes, duration: .25 }; }
  async resume() { this.state = 'running'; }
  async close() { this.state = 'closed'; }
}
async function setup(options = {}) {
  const context = new Context(), target = new EventTarget(), tasks = [], fetched = [];
  let contexts = 0;
  const samples = { player: ['player'], boss0: ['a', 'b', 'c'], boss1: ['a', 'b', 'c'], boss2: ['a', 'b', 'c'] };
  const audio = createSfxPlayer({ catalog: toCatalog(options.samples ?? samples), activationTarget: target, createContext: () => { contexts++; return context; },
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
  assert.deepEqual(mix(true, false, 99999, 99999, 0, 0), { gain: 1, pan: 0 });
  const near = mix(false, false, 100, 0, 0, 0), far = mix(false, false, 600, 0, 0, 0);
  assert(near.gain < .5 && far.gain < near.gain);
  assert(near.pan > 0);
  assert(mix(false, false, -100, 0, 0, 0).pan < 0);
  assert.equal(mix(false, true, 0, SFX_LIMITS.radius, 0, 0).gain, 0);
});

test('world throttling never blocks own sample, and every source has an independent slot gain', async () => {
  const f = await setup();
  f.audio.enqueue(f.event()); f.audio.enqueue(f.event()); f.audio.enqueue(f.event({ own: true })); f.flush();
  assert.equal(f.context.sources.length, 2);
  assert.equal(f.context.sources[0].connections[0].gain.value, .3);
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
  f.context.currentTime = 20;
  f.audio.enqueue(f.event({ own: true })); f.flush();
  assert(f.context.sources[0].stopped);
  assert.equal(f.context.sources.filter(source => !source.stopped).length, SFX_LIMITS.voices);
  staleEnded();
  f.context.currentTime = 21;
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
  const audio = createSfxPlayer({ catalog: { player: definition(['delayed']) }, activationTarget: new EventTarget(),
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

test('a sustained source loops beyond its buffer and updates position without allocating more voices', async () => {
  const f = await setup({ catalog: { laser: definition(['loop'], { loop: true, priority: 80 }) } });
  f.audio.setLoop('beam', f.event({ type: 'laser', elapsed: .13 })); f.flush();
  const source = f.context.sources[0];
  assert(source.loop);
  assert.equal(source.arguments[1], .13);
  for (let i = 1; i < 200; i++) {
    f.context.currentTime = i * .05;
    f.audio.setLoop('beam', f.event({ type: 'laser', x: -300, elapsed: i * .05 })); f.flush();
  }
  assert.equal(f.context.sources.length, 1);
  assert.equal(source.starts, 1);
  assert.equal(source.stopAt, f.context.currentTime + SFX_LIMITS.loopLease);
  assert(source.connections[0].connections[0].pan.value < 0);
  f.audio.setLoop('beam', null); f.flush();
  assert(source.stopped && source.onended === null && source.connections.length === 0);
  f.audio.dispose();
});

test('muting/resuming a live loop works, and expired state cannot restart a stalled loop', async () => {
  const f = await setup({ catalog: { laser: definition(['loop'], { loop: true }) } });
  const beam = f.event({ type: 'laser', elapsed: .1 });
  f.audio.setLoop('beam', beam); f.flush();
  f.audio.setVolume(0);
  assert(f.context.sources[0].stopped);
  f.context.currentTime = .5;
  f.audio.setLoop('beam', { ...beam, elapsed: .6 }); f.flush();
  assert.equal(f.context.sources.length, 1);
  f.audio.setVolume(1); f.flush();
  assert.equal(f.context.sources.length, 2);
  f.context.currentTime = 3;
  f.audio.setVolume(.5); f.flush();
  assert(f.context.sources[1].stopped);
  assert.equal(f.context.sources.length, 2);
  f.audio.dispose();
});

test('loop state is bounded, inaudible loops release voices, and reset prevents restart', async () => {
  const f = await setup({ catalog: { laser: definition(['loop'], { loop: true }) } });
  for (let i = 0; i < 100; i++) f.audio.setLoop(`beam${i}`, f.event({ type: 'laser' }));
  f.flush(); assert.equal(f.context.sources.length, SFX_LIMITS.loops);
  f.audio.setLoop('beam0', f.event({ type: 'laser', x: 2000 })); f.flush();
  assert(f.context.sources[0].stopped);
  f.audio.reset(); f.audio.setVolume(.8); f.flush();
  assert(f.context.sources.every(source => source.stopped));
  assert.equal(f.context.sources.length, SFX_LIMITS.loops);
  f.audio.dispose();
});

test('catalog priority preserves a sustained world cue against low-priority shot pressure', async () => {
  const f = await setup({ catalog: { laser: definition(['loop'], { loop: true, priority: 80 }),
    shot: definition(['shot'], { minInterval: .04, priority: 20 }), hurt: definition(['hurt'], { priority: 100 }) } });
  f.audio.setLoop('beam', f.event({ type: 'laser' })); f.flush();
  const laser = f.context.sources[0];
  for (let i = 0; i < 100; i++) {
    f.context.currentTime = i * .05;
    f.audio.setLoop('beam', f.event({ type: 'laser' }));
    f.audio.enqueue(f.event({ type: 'shot' })); f.flush();
  }
  assert.equal(laser.stopped, false);
  assert(f.context.sources.filter(source => !source.stopped).length <= SFX_LIMITS.voices);
  f.audio.enqueue(f.event({ type: 'hurt', own: true })); f.flush();
  assert(f.context.sources.some(source => source.buffer.bytes === 'hurt' && !source.stopped));
  assert.equal(laser.stopped, false);
  f.audio.dispose();
});

test('an arbitrary sound bank supplies its own gain, throttle and spatial policy', async () => {
  const f = await setup({ catalog: { pickup: definition(['coin'], { gain: .6, minInterval: .5, spatial: false }) } });
  const e = f.event({ type: 'pickup', x: 9999 });
  f.audio.enqueue(e); f.flush();
  assert.equal(f.context.sources[0].connections[0].gain.value, .6);
  f.context.currentTime = .2; f.audio.enqueue(e); f.flush();
  assert.equal(f.context.sources.length, 1);
  f.context.currentTime = .6; f.audio.enqueue(e); f.flush();
  assert.equal(f.context.sources.length, 2);
  f.audio.dispose();
});
