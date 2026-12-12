import { strict as assert } from 'node:assert';
import { test } from 'node:test';
import { createMusicPlayer } from '../src/music.mjs';

class TestAudio extends EventTarget {
  src = ''; volume = 1; currentTime = 0; duration = NaN; paused = true; ended = false; played = []; failure;
  async play() {
    this.played.push(this.src);
    if (this.failure) { const failure = this.failure; this.failure = undefined; throw failure; }
    this.paused = false;
  }
  pause() { this.paused = true; }
  load() { this.currentTime = 0; this.ended = false; this.duration = NaN; }
  removeAttribute() { this.src = ''; }
  metadata(duration = 120) { this.duration = duration; this.dispatchEvent(new Event('loadedmetadata')); }
}
const sample = (position = 0, serial = 1, track = 'a') => ({ track, serial, position });
function setup(tracks = { a: 'a.mp3', b: 'b.ogg' }) {
  const audio = new TestAudio(), page = new EventTarget(); let time = 0;
  const music = createMusicPlayer(audio, tracks, page, () => time);
  return { audio, page, music, advance: ms => { time += ms; } };
}

test('silence outside a match, with an empty playlist or an unavailable track', () => {
  const { audio, page, music } = setup({});
  music.sync(null); music.sync(sample()); page.dispatchEvent(new Event('click'));
  assert.deepEqual(audio.played, []); assert.equal(audio.src, ''); music.dispose();
});

test('peers and late joins follow the same authoritative track and position', () => {
  const host = setup(), guest = setup();
  host.music.sync(sample()); host.audio.metadata(); host.advance(17000); host.music.refresh();
  guest.music.sync(sample(17)); guest.audio.metadata();
  assert.equal(host.audio.src, guest.audio.src); assert.equal(host.audio.currentTime, 17); assert.equal(guest.audio.currentTime, 17);
  for (const peer of [host, guest]) { peer.music.sync(sample(0, 2, 'b')); assert.equal(peer.audio.src, 'b.ogg'); peer.music.dispose(); }
});

test('boss themes loop at the shared position and reset for a new wave', () => {
  const { audio, music, advance } = setup();
  music.sync({ ...sample(243), loop: true });
  audio.metadata();
  assert.equal(audio.loop, true);
  assert.equal(audio.currentTime, 3);
  advance(120000);
  music.refresh();
  assert.equal(audio.currentTime, 3);
  assert.equal(audio.played.length, 1);
  music.sync({ ...sample(0, 2), loop: true });
  audio.metadata();
  assert.equal(audio.loop, true);
  assert.equal(audio.currentTime, 0);
  music.sync(sample(0, 3, 'b'));
  assert.equal(audio.loop, false);
  assert.equal(audio.src, 'b.ogg');
  music.dispose();
});

test('volume and clock samples preserve playback; drift and stalled tabs catch up', async () => {
  const { audio, music, advance } = setup(); music.sync(sample(12)); audio.metadata(); await Promise.resolve();
  music.setVolume(.05); music.sync(sample(12)); assert.equal(audio.currentTime, 12); assert.equal(audio.played.length, 1);
  audio.currentTime = 12.2; music.refresh(); assert.equal(audio.currentTime, 12.2);
  advance(9000); music.refresh(); assert.equal(audio.currentTime, 21);
  music.setVolume(0); assert.equal(audio.volume, 0); assert.equal(audio.currentTime, 21); assert.equal(audio.paused, false); music.dispose();
});

test('ended and unreadable tracks never choose a different song locally', async () => {
  const { audio, music, page } = setup(); music.sync(sample()); audio.metadata(); await Promise.resolve();
  audio.ended = true; audio.paused = true; audio.dispatchEvent(new Event('ended')); music.refresh();
  assert.equal(audio.src, 'a.mp3'); assert.equal(audio.played.length, 1);
  audio.dispatchEvent(new Event('error')); page.dispatchEvent(new Event('click')); music.refresh(); assert.equal(audio.played.length, 1);
  music.sync(sample(0, 2, 'b')); assert.equal(audio.src, 'b.ogg'); assert.equal(audio.played.length, 2); music.dispose();
});

test('blocked playback catches up on activation instead of restarting the track', async () => {
  const { audio, page, music, advance } = setup(); audio.failure = new DOMException('Blocked', 'NotAllowedError');
  music.sync(sample(5)); audio.metadata(); await Promise.resolve(); advance(8000); music.refresh();
  assert.equal(audio.played.length, 1); page.dispatchEvent(new Event('click')); assert.equal(audio.currentTime, 13);
  await Promise.resolve(); assert.equal(audio.paused, false); music.dispose();
});

test('restart and single-track repeats use the new serial and reset position', () => {
  const { audio, music } = setup(); music.sync(sample(20)); audio.metadata();
  music.sync(null); assert.equal(audio.src, ''); assert.equal(audio.paused, true);
  music.sync(sample(0, 2)); audio.metadata(); assert.equal(audio.currentTime, 0);
  audio.currentTime = 90; music.sync(sample(0, 3)); audio.metadata(); assert.equal(audio.currentTime, 0); music.dispose();
});

test('a stale play rejection cannot silence a newer track; teardown removes activation', async () => {
  const { audio, page, music } = setup(); audio.failure = new DOMException('Old error', 'NotSupportedError');
  music.sync(sample()); music.sync(sample(0, 2, 'b')); await Promise.resolve();
  assert.equal(audio.src, 'b.ogg'); assert.equal(audio.paused, false);
  music.dispose(); page.dispatchEvent(new Event('click')); audio.dispatchEvent(new Event('error'));
  assert.equal(audio.src, ''); assert.equal(audio.played.length, 2);
});
