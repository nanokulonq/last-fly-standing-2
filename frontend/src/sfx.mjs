// AudioBufferSourceNodes are one-shot; only buffers and voice gain/panner chains are reused.
export const SFX_LIMITS = Object.freeze({ voices: 16, queue: 16, loops: 4, radius: 1200, loopLease: 1 });

export function spatialMix(event, definition) {
  if (event.own || definition.spatial === false) return { gain: definition.gain, pan: 0 };
  const dx = event.x - event.listenerX, dy = event.y - event.listenerY;
  const distance = Math.min(1, Math.hypot(dx, dy) / SFX_LIMITS.radius);
  return { gain: definition.gain * definition.worldGain * (1 - distance) ** 2,
    pan: Math.max(-1, Math.min(1, dx / (SFX_LIMITS.radius / 2))) };
}

// Personal audio always outranks world audio; within each channel preserve higher-priority cues.
function weaker(a, b) {
  if (a.own !== b.own) return !a.own;
  return a.priority < b.priority || a.priority === b.priority && (a.level < b.level || a.level === b.level && a.started < b.started);
}

/** Injectable browser dependencies keep loading, scheduling and voice arbitration testable. */
export function createSfxPlayer({ catalog, activationTarget, createContext = () => new AudioContext(),
  fetchAudio = (url, options) => fetch(url, options), random = Math.random, schedule = queueMicrotask }) {
  let context, master, loading, disposed = false, active = false, scheduled = false, queued = 0, volume = 1;
  const abort = new AbortController();
  const buffers = new Map(), pendingLoads = new Map(), lastType = new Map(), lastSample = new Map(), loops = new Map();
  const voices = [], queue = new Array(SFX_LIMITS.queue);
  const urls = [...new Set(Object.values(catalog).flatMap(definition => definition.files))];

  function requestFlush() {
    if (!scheduled && !disposed) { scheduled = true; schedule(flush); }
  }

  function initialize() {
    if (context || disposed) return;
    context = createContext();
    master = context.createGain();
    master.gain.setValueAtTime(volume, context.currentTime);
    master.connect(context.destination);
    for (let i = 0; i < SFX_LIMITS.voices; i++) {
      const gain = context.createGain(), panner = context.createStereoPanner();
      gain.connect(panner); panner.connect(master);
      voices.push({ gain, panner, source: null, own: false, level: 0, priority: 0, started: 0, key: null, type: '' });
    }
  }

  function preload() {
    if (disposed || context && buffers.size === urls.length) return Promise.resolve();
    if (loading) return loading;
    try { initialize(); } catch { return Promise.resolve(); }
    loading = Promise.allSettled(urls.map(url => {
      if (buffers.has(url)) return Promise.resolve();
      if (pendingLoads.has(url)) return pendingLoads.get(url);
      const task = (async () => {
        const response = await fetchAudio(url, { signal: abort.signal });
        if (!response.ok) throw new Error('SFX unavailable');
        const bytes = await response.arrayBuffer();
        if (disposed) return;
        const buffer = await context.decodeAudioData(bytes);
        if (!disposed) buffers.set(url, buffer);
      })().finally(() => pendingLoads.delete(url));
      pendingLoads.set(url, task);
      return task;
    })).then(() => { loading = undefined; requestFlush(); });
    return loading;
  }

  function activate() {
    if (disposed) return;
    if (!context || buffers.size < urls.length) void preload();
    if (context && context.state !== 'running' && context.state !== 'closed') {
      void context.resume().then(requestFlush, () => {});
    }
  }

  function release(voice) {
    const source = voice.source;
    voice.source = null; voice.key = null;
    if (!source) return;
    source.onended = null;
    source.stop(); source.disconnect();
  }

  function start(event, key = null) {
    const definition = catalog[event.type], now = context.currentTime;
    const channel = event.own ? 'self' : 'world', typeKey = `${event.type}:${channel}`;
    if (!key && now - (lastType.get(typeKey) ?? -Infinity) < definition.minInterval) return;
    const available = definition.files.filter(url => buffers.has(url));
    if (!available.length) return;
    const url = available[Math.min(available.length - 1, Math.floor(random() * available.length))];
    const sampleKey = `${url}:${channel}`;
    if (!key && now - (lastSample.get(sampleKey) ?? -Infinity) < definition.sampleInterval) return;
    let voice = voices.find(slot => !slot.source);
    if (!voice) {
      voice = voices.reduce((a, b) => weaker(a, b) ? a : b);
      const incoming = { own: event.own, priority: definition.priority, level: event.gain, started: now };
      if (weaker(incoming, voice)) return;
      release(voice);
    }
    const source = context.createBufferSource();
    source.buffer = buffers.get(url); source.loop = key !== null;
    voice.gain.gain.setValueAtTime(event.gain, now);
    voice.panner.pan.setValueAtTime(event.pan, now);
    Object.assign(voice, { source, own: event.own, level: event.gain, priority: definition.priority, started: now, key, type: event.type });
    source.connect(voice.gain);
    source.onended = () => {
      source.onended = null; source.disconnect();
      if (voice.source === source) { voice.source = null; voice.key = null; }
    };
    if (!key) { lastType.set(typeKey, now); lastSample.set(sampleKey, now); }
    source.start(0, key ? Math.max(0, event.elapsed ?? 0) % source.buffer.duration : 0);
    if (key) source.stop(event.expires);
    return voice;
  }

  function flush() {
    scheduled = false;
    const ready = !disposed && active && volume > 0 && context?.state === 'running';
    if (ready) for (const [key, event] of loops) if (event.expires <= context.currentTime) loops.delete(key);
    for (const voice of voices) if (voice.key && (!ready || !loops.has(voice.key))) release(voice);
    if (ready) for (const [key, event] of loops) {
      const mix = spatialMix(event, catalog[event.type]);
      let voice = voices.find(slot => slot.key === key);
      if (mix.gain <= .001 || voice && voice.type !== event.type) { if (voice) release(voice); voice = undefined; }
      if (mix.gain <= .001) continue;
      if (!voice) start({ ...event, ...mix }, key);
      else {
        voice.level = mix.gain;
        voice.gain.gain.setValueAtTime(mix.gain, context.currentTime);
        voice.panner.pan.setValueAtTime(mix.pan, context.currentTime);
        // A missing frame stream cannot leave a permanent laser humming after transport stalls.
        voice.source.stop(event.expires);
      }
    }
    const count = queued; queued = 0;
    for (let i = 0; i < count; i++) {
      const event = queue[i]; queue[i] = undefined;
      if (ready) start(event);
    }
  }

  function enqueue(event) {
    const definition = catalog[event.type];
    // Drop old one-shots while loading/unlocking. Sustained sounds are reconciled separately.
    if (disposed || !active || volume === 0 || context?.state !== 'running' || !definition || definition.loop) return;
    const mix = spatialMix(event, definition);
    if (!(mix.gain > .001)) return;
    for (let i = 0; i < queued; i++) {
      if (queue[i].type !== event.type || queue[i].own !== event.own) continue;
      if (mix.gain > queue[i].gain) queue[i] = { ...queue[i], ...event, ...mix, level: mix.gain };
      return;
    }
    const next = { ...event, ...mix, priority: definition.priority, level: mix.gain, started: context.currentTime };
    if (queued < queue.length) queue[queued++] = next;
    else {
      let candidate = 0;
      for (let i = 1; i < queued; i++) if (weaker(queue[i], queue[candidate])) candidate = i;
      if (weaker(next, queue[candidate])) return;
      queue[candidate] = next;
    }
    requestFlush();
  }

  function setLoop(key, event) {
    if (disposed || !active) return;
    if (event === null) loops.delete(key);
    else {
      if (!key || !catalog[event.type]?.loop || !loops.has(key) && loops.size >= SFX_LIMITS.loops) return;
      loops.set(key, { ...event, expires: (context?.currentTime ?? 0) + SFX_LIMITS.loopLease });
    }
    requestFlush();
  }

  function reset() {
    queue.fill(undefined); queued = 0; loops.clear();
    lastType.clear(); lastSample.clear();
    for (const voice of voices) release(voice);
  }

  function setActive(value) {
    if (active === value) return;
    active = value;
    if (!active) reset();
  }

  function setVolume(value) {
    if (!Number.isFinite(value)) return;
    volume = Math.max(0, Math.min(1, value));
    if (master && !disposed) master.gain.setValueAtTime(volume, context.currentTime);
    if (volume === 0) {
      queue.fill(undefined); queued = 0;
      lastType.clear(); lastSample.clear();
      for (const voice of voices) release(voice);
    } else requestFlush();
  }

  function dispose() {
    if (disposed) return;
    disposed = true; active = false; abort.abort(); reset();
    for (const kind of ['pointerdown', 'keydown']) activationTarget.removeEventListener(kind, activate, true);
    for (const voice of voices) { voice.gain.disconnect(); voice.panner.disconnect(); }
    master?.disconnect();
    buffers.clear(); pendingLoads.clear();
    if (context) void context.close().catch(() => {});
  }

  for (const kind of ['pointerdown', 'keydown']) activationTarget.addEventListener(kind, activate, true);
  return { preload, enqueue, setLoop, reset, setActive, setVolume, dispose };
}
