import assert from 'node:assert/strict';
import { randomBytes } from 'node:crypto';
import { WebSocket } from 'ws';
const base = process.env.GAME_URL;
const provider = process.env.GAME_TEST_AUTH_URL;
if (!base || !provider) throw new Error('Start tests/auth-server.mjs and set GAME_URL and GAME_TEST_AUTH_URL.');
const suffix = randomBytes(5).toString('hex');
async function login(subject, params = {}) {
  const url = new URL('/fixture/login', provider); url.searchParams.set('subject', subject);
  for (const [name, value] of Object.entries(params)) url.searchParams.set(name, value);
  const response = await fetch(url), body = await response.json();
  assert.equal(response.status, 200, JSON.stringify(body)); return body;
}
async function api(path, auth, method = 'GET', body, extraHeaders = {}) {
  return fetch(base + path, { method, headers: { ...(auth ? { Cookie: auth.cookie, Origin: base, 'X-CSRF-Token': auth.csrfToken } : {}),
    ...(body ? { 'Content-Type': 'application/json' } : {}), ...extraHeaders }, body: body ? JSON.stringify(body) : undefined, redirect: 'manual' });
}
async function rejectedSocket(cookie, origin, status) {
  const ws = new WebSocket(base.replace('http', 'ws') + '/ws', { origin, headers: cookie ? { Cookie: cookie } : {} });
  await new Promise((resolve, reject) => {
    const timer = setTimeout(() => { ws.terminate(); reject(new Error('Socket rejection timeout')); }, 5000);
    ws.on('unexpected-response', (request, response) => { clearTimeout(timer); response.resume(); request.destroy(); try { assert.equal(response.statusCode, status); resolve(); } catch (error) { reject(error); } });
    ws.on('open', () => { clearTimeout(timer); ws.close(); reject(new Error('Unauthorized socket opened')); }); ws.on('error', () => {});
  });
}
const clients = [];
try {
  const anonymous = await api('/api/auth/me'); assert.equal(anonymous.headers.get('cache-control'), 'no-store'); assert.equal((await anonymous.json()).user, null);
  for (const path of ['/api/statistics/me', '/api/leaderboard']) {
    const response = await api(path); assert.equal(response.status, 401); assert.equal(response.headers.get('cache-control'), 'no-store');
  }
  await rejectedSocket(null, base, 401);
  const pending = await login(`pending-${suffix}`, { pending: '1', room: 'ABCDEF' });
  assert.ok(pending.authenticated); assert.equal(pending.user.username, null); assert.equal(pending.user.role, 'user'); assert.equal(pending.location, '/?room=ABCDEF');
  await rejectedSocket(pending.cookie, base, 403);
  await rejectedSocket(pending.cookie, base.replace('http:', 'https:'), 403);
  await rejectedSocket(pending.cookie, 'https://evil.example', 403);
  assert.equal((await api('/api/profile', null, 'PUT', { username: 'Fake' }, { Origin: base })).status, 401);
  assert.equal((await api('/api/profile', pending, 'PUT', { username: 'Fake' }, { 'X-CSRF-Token': '' })).status, 403);
  assert.equal((await api('/api/profile', pending, 'PUT', { username: 'Fake' }, { Origin: 'https://evil.example' })).status, 403);
  assert.equal((await api('/api/profile', pending, 'PUT', { username: 'Fake', role: 'admin' })).status, 400);
  for (const username of ['a', 'two  spaces', 'zero\u200Bwidth', '\u202Eevil', 'a'.repeat(21)]) assert.equal((await api('/api/profile', pending, 'PUT', { username })).status, 400);
  const name = `Case_${suffix}`;
  assert.equal((await api('/api/profile', pending, 'PUT', { username: ` ${name} ` })).status, 200);
  // Completed profiles may rename, including to Unicode spellings, and then take the name back.
  const renamed = await api('/api/profile', pending, 'PUT', { username: `Муха ${suffix}` });
  assert.equal(renamed.status, 200); assert.equal((await renamed.json()).user.username, `Муха ${suffix}`);
  assert.equal((await api('/api/profile', pending, 'PUT', { username: name })).status, 200);
  const second = await login(`second-${suffix}`, { pending: '1' });
  assert.equal((await api('/api/profile', second, 'PUT', { username: name.toUpperCase() })).status, 409);
  const again = await login(`pending-${suffix}`, { pending: '1' });
  assert.equal(again.user.id, pending.user.id); assert.equal(again.user.username, name); assert.equal(again.user.role, 'user');
  const statistics = await api('/api/statistics/me', again);
  assert.equal(statistics.status, 200); assert.equal(statistics.headers.get('cache-control'), 'no-store');
  assert.deepEqual(await statistics.json(), { maxWave: 0, totalWaves: 0, damage: 0, deaths: 0, kills: 0 });
  for (const metric of ['maxWave', 'totalWaves', 'damage', 'deaths', 'kills', 'kd']) {
    const response = await api(`/api/leaderboard?metric=${metric}`, again);
    assert.equal(response.status, 200); assert.equal(response.headers.get('cache-control'), 'no-store');
    assert.ok(Array.isArray((await response.json()).entries));
  }
  assert.equal((await api('/api/leaderboard?metric=damage%20DESC', again)).status, 400);
  const defenseBefore = await api('/api/statistics/me?game=TOWER_DEFENSE', again);
  assert.equal(defenseBefore.headers.get('cache-control'), 'no-store');
  assert.deepEqual(await defenseBefore.json(), { maxWave: 0, totalWaves: 0, damage: 0, gold: 0, catches: 0, matches: 0 });
  for (const metric of ['maxWave', 'totalWaves', 'damage', 'gold', 'catches', 'matches'])
    assert.equal((await api(`/api/leaderboard?game=TOWER_DEFENSE&metric=${metric}`, again)).status, 200);
  for (const path of ['/api/leaderboard?game=TOWER_DEFENSE&metric=deaths', '/api/leaderboard?metric=gold', '/api/leaderboard?game=OTHER', '/api/statistics/me?game=OTHER'])
    assert.equal((await api(path, again)).status, 400, path);
  for (const fault of ['issuer', 'audience', 'expiry', 'nonce', 'subject', 'signature']) {
    const invalid = await login(`fault-${suffix}`, { pending: '1', fault }); assert.equal(invalid.authenticated, false, fault); assert.match(invalid.location, /authError=telegram/);
  }
  const start = await api('/api/auth/telegram?room=ABCDEF');
  const flow = start.headers.getSetCookie()[0]; assert.match(flow, /HttpOnly/i); assert.match(flow, /SameSite=Lax/i);
  const binding = flow.split(';')[0];
  const authorized = await fetch(start.headers.get('location'), { redirect: 'manual' }); const callbackUrl = authorized.headers.get('location');
  const missingBinding = await fetch(callbackUrl, { redirect: 'manual' }); assert.match(missingBinding.headers.get('location'), /authError/);
  const accepted = await fetch(callbackUrl, { redirect: 'manual', headers: { Cookie: binding } });
  assert.equal(accepted.headers.get('location'), '/?room=ABCDEF');
  const sessionCookie = accepted.headers.getSetCookie().find(value => value.startsWith('lfs-session=')); assert.match(sessionCookie, /HttpOnly/i); assert.match(sessionCookie, /Path=\//);
  const replay = await fetch(callbackUrl, { redirect: 'manual', headers: { Cookie: binding } }); assert.match(replay.headers.get('location'), /authError/);
  const { Client } = await import('./client.mjs');
  const host = new Client(); host.cookie = again.cookie; await host.open(); clients.push(host);
  host.send({ type: 'create', name: 'FORGED NAME', role: 'admin' }); await host.wait(c => c.room);
  assert.equal(host.room.players[0].name, name); assert.equal(host.room.players[0].telegram_sub, undefined);
  const duplicate = new Client(); duplicate.cookie = again.cookie; await duplicate.open(); clients.push(duplicate);
  duplicate.send({ type: 'join', code: host.room.code }); await duplicate.wait(c => c.messages.some(m => /another tab/.test(m.message ?? '')));
  host.send({ type: 'start' }); await host.wait(c => c.room?.state === 'PLAYING');
  host.send({ type: 'surrender' }); await host.wait(c => c.room?.state === 'DEFEAT');
  let saved;
  for (let i = 0; i < 50; i++) {
    saved = await (await api('/api/statistics/me', again)).json();
    if (saved.deaths === 1) break;
    await new Promise(resolve => setTimeout(resolve, 50));
  }
  assert.equal(saved.deaths, 1, 'Match completion is available through the personal statistics API');
  const leaders = (await (await api('/api/leaderboard?metric=deaths', again)).json()).entries;
  const ranked = leaders.find(entry => entry.id === again.user.id);
  assert.equal(ranked.username, name); assert.deepEqual(ranked.statistics, saved);
  assert.deepEqual(Object.keys(ranked).sort(), ['id', 'statistics', 'username']);
  // Leaving alone discards the room, so the running match must be saved first.
  const defender = new Client(); defender.cookie = again.cookie; await defender.open(); clients.push(defender);
  defender.send({ type: 'create', game: 'TOWER_DEFENSE' }); await defender.wait(c => c.room);
  defender.send({ type: 'start' }); await defender.wait(c => c.room.state === 'PLAYING');
  defender.send({ type: 'leave' });
  let defense;
  for (let i = 0; i < 50; i++) {
    defense = await (await api('/api/statistics/me?game=TOWER_DEFENSE', again)).json();
    if (defense.matches) break;
    await new Promise(resolve => setTimeout(resolve, 50));
  }
  assert.equal(defense.matches, 1, 'Leaving a solo Tower Defense match saves its result');
  const defenders = (await (await api('/api/leaderboard?game=TOWER_DEFENSE&metric=matches', again)).json()).entries;
  assert.deepEqual(defenders.find(entry => entry.id === again.user.id), { id: again.user.id, username: name, statistics: defense });
  const closed = Promise.all([host, duplicate].map(c => new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error('Logout did not close the active session socket')), 5000);
    c.ws.once('close', () => { clearTimeout(timer); resolve(); });
  })));
  assert.equal((await api('/api/auth/logout', again, 'POST')).status, 204); await closed;
  assert.equal((await (await api('/api/auth/me', again)).json()).user, null); await rejectedSocket(again.cookie, base, 401);
  assert.ok((await (await api('/api/auth/me', pending)).json()).user, 'Other sessions stay signed in');
  console.log('Auth: OIDC/PKCE, signature/claims/nonce, state binding/replay, onboarding, role protection, case-insensitive uniqueness, cookie/CSRF/origin, profile identity, logout and socket revocation passed.');
} finally { await Promise.all(clients.map(client => client.close())); }
