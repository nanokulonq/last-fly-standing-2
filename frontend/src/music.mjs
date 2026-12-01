function shuffledCycle(tracks, previous) {
  const queue = [...tracks];
  for (let i = queue.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [queue[i], queue[j]] = [queue[j], queue[i]];
  }
  const first = queue.length - 1;
  if (first > 0 && queue[first] === previous) {
    const swap = Math.floor(Math.random() * first);
    [queue[first], queue[swap]] = [queue[swap], queue[first]];
  }
  return queue;
}

/** @param {HTMLAudioElement} audio @param {string[]} tracks @param {EventTarget} activationTarget */
export function createMusicPlayer(audio, tracks, activationTarget) {
  if (tracks.length === 0) return;

  const available = new Set(tracks);
  let active = false;
  let queue = [];
  let current;
  let previous;
  /** @type {Promise<void> | undefined} */
  let pending;

  function startNext() {
    if (!active) return;
    pending = undefined;
    if (queue.length === 0) queue = shuffledCycle(available, previous);
    current = queue.pop();
    if (current === undefined) {
      dispose();
      return;
    }
    previous = current;
    audio.src = current;
    audio.currentTime = 0;
    play();
  }

  function skipTrack() {
    if (current === undefined) return;
    available.delete(current);
    current = undefined;
    startNext();
  }

  function play() {
    if (!active || pending) return;
    const attempt = audio.play();
    pending = attempt;
    void attempt.then(() => {
      if (pending !== attempt) return;
      pending = undefined;
      listenForActivation(false);
    }, error => {
      if (pending !== attempt) return;
      pending = undefined;
      if (error.name === 'NotAllowedError' || error.name === 'AbortError') {
        listenForActivation(true);
      } else {
        skipTrack();
      }
    });
  }

  function listenForActivation(listen) {
    if (listen) {
      activationTarget.addEventListener('click', play, { capture: true });
      activationTarget.addEventListener('keydown', play, { capture: true });
    } else {
      activationTarget.removeEventListener('click', play, { capture: true });
      activationTarget.removeEventListener('keydown', play, { capture: true });
    }
  }

  function setActive(playing) {
    if (active === playing || (playing && available.size === 0)) return;
    active = playing;
    if (!active) {
      pending = undefined;
      listenForActivation(false);
      audio.pause();
      queue = [];
      current = undefined;
      audio.removeAttribute('src');
      audio.load();
    } else {
      startNext();
    }
  }

  function dispose() {
    setActive(false);
    audio.removeEventListener('ended', startNext);
    audio.removeEventListener('error', skipTrack);
    current = undefined;
    audio.removeAttribute('src');
    audio.load();
  }

  audio.addEventListener('ended', startNext);
  audio.addEventListener('error', skipTrack);
  return { setActive, setVolume: volume => { audio.volume = volume; }, dispose };
}
