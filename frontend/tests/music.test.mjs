import { strict as assert } from 'node:assert';
import { test } from 'node:test';
import { createMusicPlayer } from '../src/music.mjs';

class TestAudio extends EventTarget {
  src = '';
  volume = 1;
  currentTime = 0;
  paused = true;
  ended = false;
  played = [];
  failure;

  async play() {
    this.played.push(this.src);
    if (this.failure) {
      const failure = this.failure;
      this.failure = undefined;
      throw failure;
    }
    this.paused = false;
  }

  pause() { this.paused = true; }
  load() { this.currentTime = 0; this.ended = false; }
  removeAttribute() { this.src = ''; }
}

test('an empty playlist leaves audio idle', () => {
  const audio = new TestAudio(), page = new EventTarget();
  createMusicPlayer(audio, [], page)?.setActive(true);
  page.dispatchEvent(new Event('click'));
  assert.deepEqual(audio.played, []);
  assert.equal(audio.src, '');
});

test('only an active match starts playback and cycles through every track', () => {
  const audio = new TestAudio(), page = new EventTarget();
  const tracks = ['a.mp3', 'b.ogg', 'c.wav'];
  const music = createMusicPlayer(audio, tracks, page);
  page.dispatchEvent(new Event('keydown'));
  page.dispatchEvent(new Event('click'));
  assert.deepEqual(audio.played, []);
  music.setActive(true);
  music.setActive(true);
  assert.equal(audio.played.length, 1);

  for (let i = 1; i < 12; i++) audio.dispatchEvent(new Event('ended'));
  for (let i = 0; i < audio.played.length; i += tracks.length) {
    assert.deepEqual(audio.played.slice(i, i + tracks.length).sort(), tracks);
    if (i > 0) assert.notEqual(audio.played[i - 1], audio.played[i]);
  }

  music.dispose();
  page.dispatchEvent(new Event('click'));
  audio.dispatchEvent(new Event('ended'));
  assert.equal(audio.played.length, 12);
  assert.equal(audio.src, '');
});

test('volume changes and repeated active updates leave playback in place', async () => {
  const audio = new TestAudio(), page = new EventTarget();
  const music = createMusicPlayer(audio, ['a.mp3', 'b.mp3'], page);
  music.setVolume(.05);
  music.setActive(true);
  await Promise.resolve();
  const first = audio.src;
  audio.currentTime = 12;

  music.setVolume(0);
  music.setActive(true);
  assert.equal(audio.volume, 0);
  assert.deepEqual(audio.played, [first]);
  music.setVolume(.42);
  assert.equal(audio.paused, false);
  assert.equal(audio.volume, .42);
  assert.equal(audio.currentTime, 12);
  assert.deepEqual(audio.played, [first]);
  music.dispose();
});

test('a new match discards the old queue and position and reshuffles all tracks', t => {
  t.mock.method(Math, 'random', () => .999);
  const audio = new TestAudio(), page = new EventTarget();
  const tracks = ['a.mp3', 'b.mp3', 'c.mp3', 'd.mp3', 'e.mp3'];
  const music = createMusicPlayer(audio, tracks, page);
  music.setActive(true);
  const track = audio.src;
  assert.equal(track, 'e.mp3');
  audio.currentTime = 12;

  music.setActive(false);
  assert.equal(audio.paused, true);
  assert.equal(audio.src, '');
  assert.equal(audio.currentTime, 0);
  page.dispatchEvent(new Event('click'));
  audio.dispatchEvent(new Event('ended'));
  assert.deepEqual(audio.played, [track]);

  Math.random.mock.mockImplementation(() => 0);
  music.setActive(true);
  assert.equal(audio.currentTime, 0);
  assert.equal(audio.src, 'a.mp3');
  for (let i = 1; i < 10; i++) audio.dispatchEvent(new Event('ended'));
  for (let i = 1; i < audio.played.length; i += tracks.length) {
    assert.deepEqual(audio.played.slice(i, i + tracks.length).sort(), tracks);
    assert.notEqual(audio.played[i - 1], audio.played[i]);
  }
  music.dispose();
});

test('a single track repeats from time zero and restarts from time zero in a new match', async () => {
  const audio = new TestAudio(), page = new EventTarget();
  const music = createMusicPlayer(audio, ['only.mp3'], page);
  music.setActive(true);
  audio.currentTime = 30;
  audio.dispatchEvent(new Event('ended'));
  assert.equal(audio.currentTime, 0);
  await Promise.resolve();
  audio.currentTime = 12;
  music.setActive(false);
  music.setActive(true);
  assert.equal(audio.currentTime, 0);
  assert.deepEqual(audio.played, ['only.mp3', 'only.mp3', 'only.mp3']);
  music.dispose();
});

test('late playback rejection from a previous match cannot skip the new track', async () => {
  const audio = new TestAudio(), page = new EventTarget();
  audio.failure = new DOMException('Old playback aborted', 'NotSupportedError');
  const music = createMusicPlayer(audio, ['a.mp3', 'b.mp3'], page);
  music.setActive(true);
  const first = audio.src;
  music.setActive(false);
  music.setActive(true);
  const next = audio.src;
  assert.notEqual(next, first);
  await Promise.resolve();
  assert.deepEqual(audio.played, [first, next]);
  assert.equal(audio.src, next);
  music.dispose();
});

test('blocked playback retries on interaction and unreadable tracks are skipped', async () => {
  const audio = new TestAudio(), page = new EventTarget();
  audio.failure = new DOMException('User interaction required', 'NotAllowedError');
  const music = createMusicPlayer(audio, ['a.mp3', 'b.mp3'], page);
  music.setActive(true);
  const first = audio.src;
  await Promise.resolve();
  assert.deepEqual(audio.played, [first]);

  audio.failure = new DOMException('Cannot decode audio', 'NotSupportedError');
  page.dispatchEvent(new Event('click'));
  await Promise.resolve();
  const second = audio.src;
  assert.notEqual(first, second);
  audio.dispatchEvent(new Event('ended'));
  assert.deepEqual(audio.played, [first, first, second, second]);

  audio.dispatchEvent(new Event('error'));
  page.dispatchEvent(new Event('click'));
  assert.equal(audio.played.length, 4);
  assert.equal(audio.src, '');
  music.dispose();
});
