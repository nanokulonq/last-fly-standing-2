import { CENTER_X, CENTER_Y } from '../src/arenaGeometry.mjs';
import { writeFile, mkdir } from 'node:fs/promises';
import { Client } from './client.mjs';
const clients = []; let timer;
const seconds = Number(process.env.LOAD_SECONDS ?? 30);
try {
  const host = await new Client().open(); clients.push(host); host.send({ type: 'create', name: 'Load 0' }); await host.wait(c => c.room);
  for (let i = 1; i < 8; i++) { const c = await new Client().open(); clients.push(c); c.send({ type: 'join', code: host.room.code, name: `Load ${i}` }); await c.wait(c => c.room); }
  await host.wait(c => c.room.players.length === 8);
  host.send({ type: 'settings', settings: { ...host.room.settings, playerHp: 1000000, playerDamage: 1, playerRate: 100, playerBulletSpeed: 100, bossHp: 10000000, bossSpeed: 0, tongueDamage: 1, tongueCooldown: 3 } });
  await host.wait(c => c.room.settings.playerRate === 100); host.send({ type: 'start' }); await host.wait(c => c.frame?.tick > 0);
  const ticks = []; let maxProjectiles = 0, inputMessages = 0, maxTick = 0;
  timer = setInterval(() => {
    for (const c of clients) { const p = c.frame?.actors.find(p => p.id === c.id); if (p) { c.input(0, 0, p.x + (p.x - CENTER_X), p.y + (p.y - CENTER_Y)); inputMessages++; } }
    const f = host.frame; ticks.push(f.tickMs); maxProjectiles = Math.max(maxProjectiles, f.playerBullets + f.bossBullets); maxTick = Math.max(maxTick, f.tick);
  }, 1000 / 30);
  const startTick = host.frame.tick, begin = performance.now(), startBytes = clients.map(c => c.bytes), startFrames = host.frames, startSpawned = host.spawned;
  await new Promise(resolve => setTimeout(resolve, seconds * 1000)); clearInterval(timer);
  const duration = (performance.now() - begin) / 1000; ticks.sort((a, b) => a - b);
  const kbps = clients.map((c, i) => (c.bytes - startBytes[i]) / duration / 1024);
  const report = { scenario: '8 real WebSocket clients, 100 shots/s each + Timur tongue', durationSeconds: duration, actualTickRate: (maxTick - startTick) / duration,
    snapshotRate: (host.frames - startFrames) / duration, actualProjectilesPerSecond: (host.spawned - startSpawned) / duration, peakProjectiles: maxProjectiles, meanTickMs: ticks.reduce((a, b) => a + b, 0) / ticks.length,
    p95TickMs: ticks[Math.floor(ticks.length * .95)], p99TickMs: ticks[Math.floor(ticks.length * .99)], maxTickMs: ticks.at(-1),
    perClientKiBps: kbps, aggregateKiBps: kbps.reduce((a, b) => a + b, 0), inputMessages, finalState: host.room.state };
  await mkdir('../docs', { recursive: true }); await writeFile('../docs/benchmark-network.json', JSON.stringify(report, null, 2) + '\n'); console.log(JSON.stringify(report, null, 2));
  if (report.actualTickRate < 58 || report.p99TickMs > 16.667 || report.finalState !== 'PLAYING') throw new Error('Network benchmark failed its stability budget');
} finally { clearInterval(timer); await Promise.all(clients.map(c => c.close())); }
