import { WebSocket } from 'ws';
import { decodeFrame } from '../src/protocol.mjs';
export const base = process.env.GAME_URL ?? 'http://localhost:8090';
export class Client {
  constructor() { this.messages = []; this.frame = null; this.bytes = 0; this.frames = 0; this.spawned = 0; this.seq = 0; this.id = 0; this.room = null; this.waiters = new Set(); }
  async open() {
    const url = new URL('/ws', base); url.protocol = url.protocol.replace('http', 'ws');
    this.ws = new WebSocket(url, { origin: new URL(base).origin });
    this.ws.on('message', (data, binary) => {
      this.bytes += data.length;
      if (binary) { this.frame = decodeFrame(data.buffer.slice(data.byteOffset, data.byteOffset + data.byteLength)); this.frames++; this.spawned += this.frame.spawned.length; }
      else { const m = JSON.parse(data.toString()); this.messages.push(m); if (m.type === 'welcome') this.id = m.id; if (m.type === 'room') this.room = m; }
      for (const check of this.waiters) check();
    });
    await new Promise((resolve, reject) => { this.ws.once('open', resolve); this.ws.once('error', reject); });
    return this;
  }
  send(m) { this.ws.send(JSON.stringify(m)); }
  wait(predicate, timeout = 6000) {
    return new Promise((resolve, reject) => {
      const check = () => { const value = predicate(this); if (value) { clearTimeout(timer); this.waiters.delete(check); resolve(value); } };
      const timer = setTimeout(() => { this.waiters.delete(check); reject(new Error('Timed out waiting for server state')); }, timeout);
      this.waiters.add(check); check();
    });
  }
  input(dx = 0, dy = 0, x = 960, y = 540, fire = true) {
    this.send({ type: 'input', epoch: this.room.epoch, seq: ++this.seq, dx, dy, x, y, fire });
  }
  async close() { if (this.ws.readyState >= 2) return; await new Promise(resolve => { this.ws.once('close', resolve); this.ws.close(); }); }
}
