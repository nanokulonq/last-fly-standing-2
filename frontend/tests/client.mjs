import { WebSocket } from 'ws';
import { BrunoPhase, BRUNO_Y, FightPhase, decodeFrame, isBrunoActive, isCutscene } from '../src/protocol.mjs';
export const base = process.env.GAME_URL ?? 'http://localhost:8090';
export class Client {
  constructor() { this.messages = []; this.frame = null; this.bytes = 0; this.frames = 0; this.spawned = 0; this.seq = 0; this.id = 0; this.room = null; this.waiters = new Set(); }
  async open() {
    const url = new URL('/ws', base); url.protocol = url.protocol.replace('http', 'ws');
    this.ws = new WebSocket(url, { origin: new URL(base).origin });
    this.ws.on('message', (data, binary) => {
      this.bytes += data.length;
      if (binary) { this.previousFrame = this.frame; this.frame = decodeFrame(data.buffer.slice(data.byteOffset, data.byteOffset + data.byteLength)); this.frames++; this.spawned += this.frame.spawned.length; }
      else { const m = JSON.parse(data.toString()); this.messages.push(m); if (m.type === 'welcome') this.id = m.id; if (m.type === 'room') this.room = m; }
      for (const check of this.waiters) check();
    });
    await new Promise((resolve, reject) => { this.ws.once('open', resolve); this.ws.once('error', reject); });
    const heartbeat = setInterval(() => this.send({ type: 'ping', time: performance.now() }), 2000);
    this.ws.once('close', () => clearInterval(heartbeat));
    return this;
  }
  send(m) { this.ws.send(JSON.stringify(m)); }
  wait(predicate, timeout = 6000) {
    const timeoutError = new Error('Timed out waiting for server state');
    return new Promise((resolve, reject) => {
      const check = () => { const value = predicate(this); if (value) { clearTimeout(timer); this.waiters.delete(check); resolve(value); } };
      const timer = setTimeout(() => { this.waiters.delete(check); reject(timeoutError); }, timeout);
      this.waiters.add(check); check();
    });
  }
  input(dx = 0, dy = 0, x = 960, y = 540, fire = true) {
    this.send({ type: 'input', epoch: this.room.epoch, seq: ++this.seq, dx, dy, x, y, fire });
  }
  shootBoss(preferBruno = false) {
    if (!this.frame || isCutscene(this.frame.bruno.phase, this.frame.fightPhase, this.frame.kirill?.phase)) return;
    const { bruno, bossHp, bossX, bossY, actors, tick, fightPhase } = this.frame;
    if (!isBrunoActive(bruno.phase) || fightPhase === FightPhase.final && bossHp > 0 && !preferBruno) { this.input(0, 0, bossX, bossY); return; }
    const fly = actors.find(actor => actor.id === this.id);
    if (!fly) return;
    const travelTime = Math.hypot(fly.x - bruno.x, fly.y - BRUNO_Y) / this.room.settings.playerBulletSpeed;
    const previous = this.previousFrame;
    const velocity = previous?.bruno.phase === bruno.phase ? (bruno.x - previous.bruno.x) * 60 / (tick - previous.tick) : 0;
    const predicted = bruno.x + travelTime * velocity;
    const aimX = bruno.phase === BrunoPhase.approach && velocity ? (velocity > 0 ? Math.min(960, predicted) : Math.max(960, predicted)) : Math.max(160, Math.min(1760, predicted));
    // When Timur blocks the shot, sidestep to get a clear line to the gem.
    const cross = (bossY - fly.y) / (BRUNO_Y - fly.y);
    const blocked = bossHp > 0 && cross > 0 && cross < 1 && Math.abs(fly.x + (aimX - fly.x) * cross - bossX) < 90;
    this.input(blocked ? (fly.x < bossX ? -1 : 1) : 0, 0, aimX, BRUNO_Y, !blocked);
  }
  async close() { if (this.ws.readyState >= 2) return; await new Promise(resolve => { this.ws.once('close', resolve); this.ws.close(); }); }
}
