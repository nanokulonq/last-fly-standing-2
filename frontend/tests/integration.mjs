import assert from 'node:assert/strict';
import { Client } from './client.mjs';
const clients = []; let assertions = 0;
const check = (value, label) => { assert.ok(value, label); assertions++; console.log(`PASS ${label}`); };
async function open() { const c = await new Client().open(); clients.push(c); return c; }
try {
  const a = await open(); a.send({ type: 'create', name: 'Host Fly' }); await a.wait(c => c.room); const code = a.room.code;
  check(/^[A-Z2-9]{6}$/.test(code), 'six-character private room'); check(a.room.host === a.id, 'creator is host');
  const b = await open(); b.send({ type: 'join', code, name: 'Guest Fly' }); await b.wait(c => c.room?.players.length === 2); await a.wait(c => c.room.players.length === 2);
  check(a.room.players.map(p => p.id).join() === b.room.players.map(p => p.id).join(), 'synchronized lobby roster');
  b.send({ type: 'start' }); await b.wait(c => c.messages.some(m => m.type === 'error')); check(b.room.state === 'LOBBY', 'guest cannot start');
  const settings = { ...a.room.settings, bossHp: 1, playerDamage: 100, bossSpeed: 0, bossRate: 1, bossBulletSpeed: 1 };
  a.send({ type: 'settings', settings }); await b.wait(c => c.room.settings.bossHp === 1); check(true, 'settings synchronized');
  for (let i = 2; i < 8; i++) { const c = await open(); c.send({ type: 'join', code, name: `Fly ${i}` }); await c.wait(c => c.room); }
  await a.wait(c => c.room.players.length === 8); check(true, 'eight-player room');
  const extra = await open(); extra.send({ type: 'join', code, name: 'Overflow' }); await extra.wait(c => c.messages.some(m => m.type === 'error' && /full/.test(m.message))); check(true, 'full room rejected'); await extra.close();
  const missing = await open(); missing.send({ type: 'join', code: 'ZZZZZZ', name: 'Lost Fly' }); await missing.wait(c => c.messages.some(m => /not found/.test(m.message ?? ''))); check(true, 'missing room rejected'); await missing.close();
  for (let round = 0; round < 3; round++) {
    a.send({ type: 'start' }); await a.wait(c => c.room.state === 'PLAYING' && c.room.epoch === round + 1); await a.wait(c => c.frame?.epoch === round + 1);
    if (round === 0) {
      const late = await open(); late.send({ type: 'join', code, name: 'Late Fly' }); await late.wait(c => c.messages.some(m => /already started/.test(m.message ?? ''))); check(true, 'active match rejects joining'); await late.close();
      a.send({ type: 'settings', settings }); await a.wait(c => c.messages.some(m => /locked/.test(m.message ?? ''))); check(true, 'active settings locked');
      const x = a.frame.actors.find(p => p.id === a.id).x; a.input(1, 0, 960, 540, false);
      await a.wait(c => c.frame.actors.find(p => p.id === c.id).x > x + 20); check(true, 'authoritative movement');
    }
    const timer = setInterval(() => a.input(), 33);
    try { await a.wait(c => c.room.state === 'VICTORY', 5000); await b.wait(c => c.room.state === 'VICTORY'); } finally { clearInterval(timer); }
    check(a.room.epoch === b.room.epoch, `round ${round + 1}: synchronized victory and restart`);
    check(a.frame.playerBullets === 0 && a.frame.bossBullets === 0, 'finished match clears projectiles');
  }
  a.send({ type: 'lobby' }); await b.wait(c => c.room.state === 'LOBBY'); check(true, 'back to lobby');
  await a.close(); await b.wait(c => c.room.host === c.id && c.room.players.length === 7); check(true, 'host migration after disconnect');
  b.send({ type: 'settings', settings: { ...b.room.settings, playerHp: 1, bossHp: 10000, bossDamage: 100, bossRate: 1000, bossBulletSpeed: 3000 } });
  await b.wait(c => c.room.settings.bossRate === 1000); b.send({ type: 'start' }); await b.wait(c => c.room.state === 'DEFEAT', 15000); check(true, 'all-dead defeat synchronized');
  await Promise.all(clients.map(c => c.close()));
  const deleted = await open(); deleted.send({ type: 'join', code, name: 'Returning' }); await deleted.wait(c => c.messages.some(m => /not found/.test(m.message ?? ''))); check(true, 'empty room deleted');
  console.log(`Integration: ${assertions} assertions passed.`);
} finally { await Promise.all(clients.map(c => c.close())); }
