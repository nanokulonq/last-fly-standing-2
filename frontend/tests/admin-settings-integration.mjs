import assert from 'node:assert/strict';
import { base, Client } from './client.mjs';
const clients = [];
async function open(role) { const client = await new Client({ role }).open(); clients.push(client); return client; }
async function reject(client, message, pattern) {
  const count = client.messages.filter(m => m.type === 'error').length;
  client.send(message);
  await client.wait(c => c.messages.filter(m => m.type === 'error').length > count);
  assert.match(client.messages.filter(m => m.type === 'error').at(-1).message, pattern);
}
try {
  const host = await open('user'), admin = await open('admin'), guest = await open('user');
  host.send({ type: 'create' }); await host.wait(c => c.room);
  for (const client of [admin, guest]) { client.send({ type: 'join', code: host.room.code }); await client.wait(c => c.room); }
  assert.equal(host.messages[0].canEditSettings, false); assert.equal(guest.messages[0].canEditSettings, false);
  assert.equal(admin.messages[0].canEditSettings, true); assert.notEqual(admin.id, admin.room.host);
  const initial = host.room.settings;
  for (const client of [host, guest]) {
    await reject(client, { type: 'settings', role: 'admin', canEditSettings: true, settings: { playerHp: 28, classes: { aceQCooldown: 2 } } }, /permission/);
    assert.deepEqual(client.room.settings, initial);
  }
  admin.send({ type: 'settings', settings: { playerHp: 24, bossHp: 321, classes: { aceQCooldown: 2 }, damage: { coconut: 3 }, scaling: { coconut: 20 } } });
  for (const client of [host, admin, guest]) {
    await client.wait(c => c.room.settings.playerHp === 24);
    assert.equal(client.room.settings.bossHp, 321); assert.equal(client.room.settings.classes.aceQCooldown, 2);
    assert.equal(client.room.settings.damage.coconut, 3); assert.equal(client.room.settings.scaling.coconut, 20);
  }
  await reject(admin, { type: 'match', mode: 'BOSS', boss: 'KIRILL' }, /host/);
  await reject(admin, { type: 'start' }, /host/);
  host.send({ type: 'match', mode: 'BOSS', boss: 'KIRILL' }); await guest.wait(c => c.room.mode === 'BOSS');
  host.send({ type: 'start' }); await admin.wait(c => c.room.state === 'PLAYING');
  await reject(admin, { type: 'settings', settings: { playerHp: 28 } }, /locked/);
  assert.equal(admin.room.settings.playerHp, 24);
  host.send({ type: 'surrender' }); await admin.wait(c => c.room.state === 'DEFEAT');
  admin.send({ type: 'settings', settings: { playerHp: 28 } }); await host.wait(c => c.room.settings.playerHp === 28);
  host.send({ type: 'lobby' }); await guest.wait(c => c.room.state === 'LOBBY');
  host.send({ type: 'match', mode: 'WAVES', boss: 'TIMUR' }); await guest.wait(c => c.room.mode === 'WAVES');
  await admin.close(); await guest.wait(c => c.room.players.length === 2);
  await host.close(); await guest.wait(c => c.room.host === c.id);
  await reject(guest, { type: 'settings', settings: { playerHp: 30 } }, /permission/);
  guest.send({ type: 'match', mode: 'BOSS', boss: 'MENTOR' }); await guest.wait(c => c.room.selectedBoss === 'MENTOR');
  const adminHost = await open('admin'); adminHost.send({ type: 'create' }); await adminHost.wait(c => c.room);
  adminHost.send({ type: 'settings', settings: { playerHp: 32 } }); await adminHost.wait(c => c.room.settings.playerHp === 32);
  if (process.env.GAME_TEST_AUTH_URL) {
    const response = await fetch(new URL('/api/auth/local', base), { method: 'POST', headers: { Origin: new URL(base).origin } });
    assert.equal(response.status, 200);
    assert.equal((await response.json()).user.role, 'user');
    const local = new Client();
    local.cookie = response.headers.get('set-cookie').split(';', 1)[0];
    await local.open(); clients.push(local);
    local.send({ type: 'join', code: adminHost.room.code }); await local.wait(c => c.room);
    assert.equal(local.messages[0].canEditSettings, true);
    assert.notEqual(local.id, local.room.host);
    local.send({ type: 'settings', settings: { playerHp: 36 } });
    await adminHost.wait(c => c.room.settings.playerHp === 36);
    console.log('Local test account: balance edit broadcast from a non-host session passed.');
  }
  console.log('Admin settings: user host/guest rejection, forged permissions, admin host/guest edits and broadcasts, countdown lock, results editing, unchanged host mode/start rights and host migration passed.');
} finally { await Promise.all(clients.map(client => client.close())); }
