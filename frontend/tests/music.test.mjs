import { strict as assert } from 'node:assert';
import { test } from 'node:test';
import { startMusic } from '../src/music.mjs';

class TestAudio extends EventTarget {
  src = '';
  played = [];
  failure;

  async play() {
    this.played.push(this.src);
    if (this.failure) {
      const failure = this.failure;
      this.failure = undefined;
      throw failure;
    }
  }

  pause() {}
  load() {}
  removeAttribute() { this.src = ''; }
}

test('an empty playlist leaves audio idle', () => {
  const audio = new TestAudio(), page = new EventTarget();
  startMusic(audio, [], page);
  page.dispatchEvent(new Event('click'));
  assert.deepEqual(audio.played, []);
  assert.equal(audio.src, '');
});

test('playback starts on interaction and cycles through every track', () => {
  const audio = new TestAudio(), page = new EventTarget();
  const tracks = ['a.mp3', 'b.ogg', 'c.wav'];
  const stop = startMusic(audio, tracks, page);
  assert.deepEqual(audio.played, []);
  page.dispatchEvent(new Event('keydown'));
  page.dispatchEvent(new Event('click'));
  assert.equal(audio.played.length, 1);

  for (let i = 1; i < 12; i++) audio.dispatchEvent(new Event('ended'));
  for (let i = 0; i < audio.played.length; i += tracks.length) {
    assert.deepEqual(audio.played.slice(i, i + tracks.length).sort(), tracks);
    if (i > 0) assert.notEqual(audio.played[i - 1], audio.played[i]);
  }

  stop();
  page.dispatchEvent(new Event('click'));
  audio.dispatchEvent(new Event('ended'));
  assert.equal(audio.played.length, 12);
  assert.equal(audio.src, '');
});

test('blocked playback retries on interaction and unreadable tracks are skipped', async () => {
  const audio = new TestAudio(), page = new EventTarget();
  audio.failure = new DOMException('User interaction required', 'NotAllowedError');
  const stop = startMusic(audio, ['a.mp3', 'b.mp3'], page);
  page.dispatchEvent(new Event('click'));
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
  stop();
});
