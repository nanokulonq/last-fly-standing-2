/** @typedef {{ track: string, serial: number, position: number, loop?: boolean, receivedAt?: number }} MusicState */

/**
 * Follow the room's track and monotonic playback position. Local media events never select a track.
 * @param {HTMLAudioElement} audio
 * @param {Record<string, string>} tracks
 * @param {EventTarget} activationTarget
 * @param {() => number} now
 */
export function createMusicPlayer(audio, tracks, activationTarget, now = () => performance.now()) {
  /** @type {MusicState | null} */
  let state = null;
  let key = '', failed = false, disposed = false, blocked = false;
  /** @type {Promise<void> | undefined} */
  let pending;
  audio.preload = 'metadata';

  function seek(force = false) {
    const duration = audio.duration;
    if (!state || !Number.isFinite(duration) || duration <= 0) return;
    const elapsed = Math.max(0, state.position + (now() - state.receivedAt) / 1000);
    const position = audio.loop ? elapsed % duration : Math.min(duration, elapsed);
    const drift = Math.abs(audio.currentTime - position);
    if (force || (audio.loop ? Math.min(drift, duration - drift) : drift) > .5) audio.currentTime = position;
  }

  function seekOnMetadata() { seek(true); }

  function play() {
    if (!state || failed || disposed || pending || audio.ended) return;
    seek();
    const attempt = audio.play();
    pending = attempt;
    void attempt.then(() => {
      if (pending !== attempt) return;
      pending = undefined; blocked = false;
    }, error => {
      if (pending !== attempt) return;
      pending = undefined;
      if (error.name === 'NotAllowedError' || error.name === 'AbortError') blocked = true;
      else fail();
    });
  }

  function fail() {
    failed = true; pending = undefined; audio.pause();
  }

  function activate() { blocked = false; if (audio.paused) play(); else seek(); }

  /** @param {MusicState | null | undefined} sample */
  function sync(sample) {
    if (disposed) return;
    const next = sample && typeof sample.track === 'string' && Number.isSafeInteger(sample.serial)
      && Number.isFinite(sample.position) && sample.position >= 0 && tracks[sample.track] ? sample : null;
    const nextKey = next ? `${next.serial}:${next.track}` : '';
    state = next ? { ...next, receivedAt: next.receivedAt ?? now() } : null;
    if (nextKey !== key) {
      key = nextKey; pending = undefined; failed = blocked = false;
      audio.pause();
      audio.loop = next?.loop === true;
      if (next) audio.src = tracks[next.track];
      else audio.removeAttribute('src');
      audio.load();
    }
    if (state && !failed) { seek(); if (audio.paused && !blocked) play(); }
  }

  function dispose() {
    sync(null); disposed = true;
    audio.removeEventListener('loadedmetadata', seekOnMetadata);
    audio.removeEventListener('error', fail);
    activationTarget.removeEventListener('click', activate, { capture: true });
    activationTarget.removeEventListener('keydown', activate, { capture: true });
  }

  audio.addEventListener('loadedmetadata', seekOnMetadata);
  audio.addEventListener('error', fail);
  activationTarget.addEventListener('click', activate, { capture: true });
  activationTarget.addEventListener('keydown', activate, { capture: true });
  return { sync, refresh: () => sync(state), setVolume: volume => { audio.volume = volume; }, dispose };
}
