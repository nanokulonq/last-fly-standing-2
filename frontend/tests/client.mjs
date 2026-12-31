import { ARENA_WIDTH, CENTER_X, CENTER_Y } from '../src/arenaGeometry.mjs';
import { WebSocket } from 'ws';
import { FightPhase, KirillPhase, decodeFrame, isBrunoActive, isCutscene } from '../src/protocol.mjs';
export const base = process.env.GAME_URL ?? 'http://localhost:8090';
/** Simulation clock multiplier of the fixture; scales game-time margins that must cover a real round trip. */
export const timeScale = Number(process.env.GAME_TEST_TIME_SCALE ?? 1);
let cookieIndex = 0;
// One session per role is always prepared in advance: a login takes long enough on a busy machine for a phase
// to end before a late observer joins, especially with an accelerated clock.
const spareLogins = new Map();
async function login(role) {
  const response = await fetch(new URL(`/fixture/login?role=${role}`, process.env.GAME_TEST_AUTH_URL));
  const body = await response.json();
  if (!response.ok || !body.cookie) throw new Error('Could not authenticate the integration client');
  return body.cookie;
}
async function takeLogin(role) {
  const spare = spareLogins.get(role);
  spareLogins.delete(role); // Claimed synchronously so parallel clients never share an account.
  const cookie = await spare ?? await login(role);
  spareLogins.set(role, login(role).catch(() => null)); // A failed spare is retried by the next client.
  return cookie;
}
export class Client {
  constructor({ role = 'admin' } = {}) { this.fixtureRole = role; this.messages = []; this.frame = null; this.bytes = 0; this.frames = 0; this.spawned = 0; this.seq = 0; this.id = 0; this.room = null; this.waiters = new Set(); }
  async open() {
    if (!this.cookie) {
      if (process.env.GAME_TEST_AUTH_URL) {
        this.cookie = await takeLogin(this.fixtureRole);
      } else {
        this.cookie = JSON.parse(process.env.GAME_SESSION_COOKIES ?? '[]')[cookieIndex++];
        if (!this.cookie) throw new Error('Authenticated integration clients require GAME_TEST_AUTH_URL or GAME_SESSION_COOKIES; see specs/verification.md.');
      }
    }
    const url = new URL('/ws', base); url.protocol = url.protocol.replace('http', 'ws');
    // Deliver one message per tick. Otherwise a delayed process handles several frames before `await wait()` resumes,
    // and the test reads a later frame than the one that satisfied its predicate.
    this.ws = new WebSocket(url, { origin: new URL(base).origin, headers: { Cookie: this.cookie }, allowSynchronousEvents: false });
    this.ws.on('message', (data, binary) => {
      this.bytes += data.length;
      if (binary) { this.previousFrame = this.frame; this.frame = decodeFrame(data.buffer.slice(data.byteOffset, data.byteOffset + data.byteLength)); if (this.frames === 0) this.initialFrame = this.frame; this.frames++; this.spawned += this.frame.spawned.length; }
      else { const m = JSON.parse(data.toString()); this.messages.push(m); if (m.type === 'welcome') this.id = m.id; if (m.type === 'room') this.room = m; }
      for (const check of this.waiters) check();
    });
    await new Promise((resolve, reject) => { this.ws.once('open', resolve); this.ws.once('error', reject); });
    const heartbeat = setInterval(() => this.send({ type: 'ping', time: performance.now() }), 2000);
    this.ws.once('close', () => clearInterval(heartbeat));
    return this;
  }
  send(m) {
    if (m.type === 'create' || m.type === 'join') m = { binaryVersion: Number(process.env.BINARY_VERSION ?? 2), ...m };
    const text = JSON.stringify(m), bytes = Buffer.byteLength(text);
    const limit = m.type === 'saveDefenseSettings' ? 48 * 1024 : 4096;
    if (bytes > limit) throw new Error(`${m.type} command is ${bytes} bytes; use partial settings patches to stay within the server limit`);
    this.ws.send(text);
  }
  // Encounter-specific regressions use real random matches and retry room setup
  // until the desired boss is first; these suites exercise endless waves independently of boss-battle selection.
  async startEncounter(encounter, peers = []) {
    const barrier = performance.now();
    this.send({ type: 'ping', time: barrier });
    await this.wait(c => c.messages.some(m => m.type === 'pong' && m.time === barrier));
    const clients = [this, ...peers];
    const settings = this.room.settings;
    const members = clients.map(c => c.room.players.find(p => p.id === c.id));
    for (let attempt = 0; attempt < 30; attempt++) {
      this.send({ type: 'start' });
      await Promise.all(clients.map(c => c.wait(v => v.frame?.epoch === v.room.epoch)));
      if (this.room.encounter === encounter) { await Promise.all(clients.map(c => c.waitForCombat())); return this.frame; }
      await Promise.all(clients.map(c => c.close()));
      for (const c of clients) {
        c.messages = []; c.frame = c.previousFrame = c.room = null; c.id = c.seq = c.spawned = 0;
        await c.open();
      }
      this.send({ type: 'create', name: members[0].name }); await this.wait(c => c.room);
      for (let i = 1; i < clients.length; i++) {
        clients[i].send({ type: 'join', name: members[i].name, code: this.room.code });
        await clients[i].wait(c => c.room);
      }
      await this.wait(c => c.room.players.length === clients.length);
      const patch = Object.fromEntries(Object.entries(settings).filter(([key, value]) =>
        JSON.stringify(value) !== JSON.stringify(this.room.settings[key])));
      this.send({ type: 'settings', settings: patch });
      for (let i = 0; i < clients.length; i++) clients[i].send({ type: 'class', class: members[i].class });
      await this.wait(c => JSON.stringify(c.room.settings) === JSON.stringify(settings)
        && clients.every((peer, i) => c.room.players.some(p => p.id === peer.id && p.class === members[i].class)));
    }
    throw new Error(`Could not create a match starting with ${encounter}`);
  }
  waitForCombat() { return this.wait(c => c.room?.startCountdown === -1 && c.frame?.epoch === c.room.epoch); }
  /** Not always the first message: a slow setup can receive a heartbeat pong before joining a room. */
  get welcome() { return this.messages.find(m => m.type === 'welcome'); }
  /** Attached to wait timeouts so that a failure shows where the match got stuck. */
  summary() {
    const { frame: f, room: r } = this, me = f?.actors?.find(actor => actor.id === this.id);
    return { state: r?.state, encounter: r?.encounter, wave: r?.wave, epoch: r?.epoch, countdown: r?.startCountdown, choosing: r?.choosingUpgrades,
      tick: f?.tick, motionTick: f?.motionTick, fightPhase: f?.fightPhase, kirillPhase: f?.kirill?.phase, bossHp: f?.bossHp, boss: f && [f.bossX, f.bossY],
      duo: f?.kirill && [f.kirill.dimaHp, f.kirill.car.hp], me: me && [me.x, me.y, me.hp], lastError: this.messages.findLast(m => m.type === 'error')?.message };
  }
  wait(predicate, timeout = 10000) {
    const timeoutError = new Error('Timed out waiting for server state');
    return new Promise((resolve, reject) => {
      const check = () => { const value = predicate(this); if (value) { clearTimeout(timer); this.waiters.delete(check); resolve(value); } };
      const timer = setTimeout(() => { this.waiters.delete(check); timeoutError.cause = this.summary(); reject(timeoutError); }, timeout);
      this.waiters.add(check); check();
    });
  }
  input(dx = 0, dy = 0, x = this.frame?.bossX ?? CENTER_X, y = this.frame?.bossY ?? CENTER_Y, fire = true) {
    this.send({ type: 'input', epoch: this.room.epoch, seq: ++this.seq, dx, dy, x, y, fire });
  }
  shootBoss(preferBruno = false) {
    if (!this.frame || isCutscene(this.frame.bruno.phase, this.frame.fightPhase, this.frame.kirill?.phase, this.frame.mentor?.phase, this.frame.vlad?.phase)) return;
    if(this.frame.vlad?.phase === 4 && this.frame.bossHp <= 0) {
      const target=this.frame.vlad.goths.find(g=>g.hp>0);
      if(target){this.input(0,0,target.x,target.y);return;}
    }
    if(this.frame.mentor && this.frame.bossHp <= 0 && this.frame.mentor.assistantHp > 0) {
      this.input(0,0,this.frame.mentor.assistantX,this.frame.mentor.assistantY); return;
    }
    const kirill = this.frame.kirill;
    if (kirill?.phase === KirillPhase.finale && this.frame.bossHp <= 0) {
      if (kirill.dimaHp > 0) { this.input(0, 0, kirill.dimaX, kirill.dimaY); return; }
      if (kirill.car.hp > 0) { this.input(0, 0, kirill.car.x, kirill.car.y); return; }
    }
    const { bruno, bossHp, bossX, bossY, actors, tick, fightPhase } = this.frame;
    if (!isBrunoActive(bruno.phase) || fightPhase === FightPhase.final && bossHp > 0 && !preferBruno) { this.input(0, 0, bossX, bossY); return; }
    const fly = actors.find(actor => actor.id === this.id);
    if (!fly) return;
    const travelTime = Math.hypot(fly.x - bruno.x, fly.y - bruno.y) / this.room.settings.playerBulletSpeed;
    const previous = this.previousFrame;
    const dt = previous && tick > previous.tick ? (tick - previous.tick) / 60 : 1;
    const moving = previous?.bruno.phase === bruno.phase;
    const aimX = Math.max(70, Math.min(ARENA_WIDTH - 70, bruno.x + (moving ? (bruno.x - previous.bruno.x) / dt * travelTime : 0)));
    const aimY = bruno.y + (moving ? (bruno.y - previous.bruno.y) / dt * travelTime : 0);
    // When Timur blocks the shot, sidestep to get a clear line to the gem.
    const cross = (bossY - fly.y) / (bruno.y - fly.y);
    const blocked = bossHp > 0 && cross > 0 && cross < 1 && Math.abs(fly.x + (aimX - fly.x) * cross - bossX) < 90;
    this.input(blocked ? (fly.x < bossX ? -1 : 1) : 0, 0, aimX, aimY, !blocked);
  }
  async chooseUpgrades() {
    await this.wait(c => c.room?.choosingUpgrades);
    const progress = this.room.players.find(p => p.id === this.id)?.upgrades;
    if (!progress) throw new Error('Missing personal upgrade state');
    for (const category of ['common', 'rare']) if (progress[category].length)
      this.send({ type: 'upgrade', epoch: this.room.epoch, wave: this.room.wave, card: progress[category][0].id });
  }
  async close() { if (this.ws.readyState >= 2) return; await new Promise(resolve => { this.ws.once('close', resolve); this.ws.close(); }); }
}
