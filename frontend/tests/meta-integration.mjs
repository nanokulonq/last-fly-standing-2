// Isolated auth fixture only: seed near-milestone totals to verify real match-end commits.
import assert from 'node:assert/strict';
import { DatabaseSync } from 'node:sqlite';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { Client, base } from './client.mjs';
const provider = process.env.GAME_TEST_AUTH_URL, data = process.env.GAME_TEST_DATA;
if (!provider || !data) throw new Error('Use the isolated auth-server fixture and GAME_TEST_DATA from AUTH_FIXTURE_READY.');
const relative = path.relative(fileURLToPath(new URL('../../.tools/', import.meta.url)), path.resolve(data));
if (relative.startsWith('..') || path.isAbsolute(relative) || !path.basename(data).startsWith('auth-fixture-'))
  throw new Error('GAME_TEST_DATA must name an isolated .tools/auth-fixture-* directory.');
const peers = [];
const otherClassDefaults = {
  symbioteHeartHealing: 0, symbioteHealing: 0, symbioteHearts: 0, selectedSymbiote: 'LIFE_FORCE',
  voltFullTicks: 0, voltDashCharges: 0, selectedVolt: 'CAPACITOR',
  aceHits: 0, aceFullTicks: 0, aceFullHits: 0, selectedAce: 'INERTIA', aceDashes: 0, aceDashHits: 0, aceEchoHits: 0,
  aceOrbitHits: 0, aceLaunchHits: 0, aceFullSalvos: 0,
  queenCompanionHits: 0, queenEmptyHits: 0, queenFullTicks: 0, queenSurvivedHits: 0, selectedQueen: 'BROOD',
};
async function login() { return fetch(new URL('/fixture/login?role=admin', provider)).then(r => r.json()); }
async function api(auth, method = 'GET', body, extra = {}) {
  return fetch(base + '/api/progression/me', { method, headers: { Cookie: auth.cookie, Origin: base, 'X-CSRF-Token': auth.csrfToken, 'Content-Type': 'application/json', ...extra }, body: body && JSON.stringify(body) });
}
function seed(id, slow, shots) {
  const db = new DatabaseSync(path.join(data, 'data/game.sqlite'));
  try { db.exec('PRAGMA busy_timeout=5000'); db.prepare('INSERT INTO meta_progress(user_id,slow_ticks,shots) VALUES(?,?,?) ON CONFLICT(user_id) DO UPDATE SET slow_ticks=excluded.slow_ticks,shots=excluded.shots').run(id, slow, shots); }
  finally { db.close(); }
}
async function connect(auth) { const client = new Client(); client.cookie = auth.cookie; peers.push(client); await client.open(); client.send({ type: 'create' }); await client.wait(c => c.room); return client; }
async function fight(client, overrides = {}) {
  client.send({ type: 'class', class: 'CRYO' });
  client.send({ type: 'settings', settings: { playerHp: 1000000, mentorHp: 1000000, mentorSpeed: 0, playerRate: 10, playerBulletSpeed: 3000, ...overrides } });
  await client.wait(c => c.room.settings.mentorSpeed === 0);
  client.send({ type: 'match', mode: 'BOSS', boss: 'MENTOR' });
  await client.wait(c => c.room.selectedBoss === 'MENTOR');
  client.send({ type: 'start' }); await client.waitForCombat();
}
try {
  assert.equal((await fetch(base + '/api/progression/me')).status, 401);
  const auth = await login();
  assert.deepEqual(await (await api(auth)).json(), { slowTicks: 0, shots: 0, selected: 'FROST', ...otherClassDefaults });
  assert.equal((await api(auth, 'PUT', { selected: 'BEAM' })).status, 409);
  assert.equal((await api(auth, 'PUT', { selected: 'FROST', userId: 1 })).status, 400);
  assert.equal((await api(auth, 'PUT', { selected: 'FROST' }, { 'X-CSRF-Token': '' })).status, 403);
  assert.equal((await api(auth, 'PUT', { selected: 'FROST' }, { Origin: 'https://other.example' })).status, 403);
  seed(auth.user.id, 29999, 1999);
  const host = await connect(auth); await fight(host);
  assert.equal((await api(auth, 'PUT', { selected: 'FROST' })).status, 409);
  const fire = setInterval(() => host.input(0, 0, host.frame.bossX, host.frame.bossY, true), 80);
  try { await host.wait(c => c.frame.frost.timur.stacks > 0, 10000); await new Promise(resolve => setTimeout(resolve, 300)); }
  finally { clearInterval(fire); }
  assert.deepEqual(await (await api(auth)).json(), { slowTicks: 29999, shots: 1999, selected: 'FROST', ...otherClassDefaults });
  host.send({ type: 'surrender' }); await host.wait(c => c.room.state === 'DEFEAT');
  await host.wait(c => c.messages.some(m => m.type === 'achievements' && m.completed.includes('FIRST_FROST') && m.completed.includes('SNOW_THROWER')));
  const saved = await (await api(auth)).json(); assert.ok(saved.slowTicks >= 30000); assert.ok(saved.shots >= 2000);
  assert.equal(host.messages.filter(m => m.type === 'achievements' && m.completed.length).length, 1);
  assert.equal((await api(auth, 'PUT', { selected: 'TRAIL' })).status, 409, 'Results keep the captured loadout');
  host.send({ type: 'lobby' }); await host.wait(c => c.room.state === 'LOBBY');
  assert.equal((await api(auth, 'PUT', { selected: 'TRAIL' })).status, 200, 'Lobby members may change abilities');
  await host.wait(c => c.room.players.find(p => p.id === c.id)?.ability === 'TRAIL');
  const oldCode = host.room.code;
  host.send({ type: 'leave' }); await host.wait(c => c.messages.some(m => m.type === 'left'));
  const choice = await api(auth, 'PUT', { selected: 'SNOW' });
  assert.equal(choice.status, 200);
  await host.close();
  const probeAuth = await login(), probe = new Client(); probe.cookie = probeAuth.cookie; peers.push(probe); await probe.open();
  probe.send({ type: 'join', code: oldCode }); await probe.wait(c => c.messages.some(m => m.type === 'error' && /Room not found/.test(m.message)));
  await probe.close();
  const snow = await connect(auth); await fight(snow);
  assert.equal(snow.room.players.find(p => p.id === snow.id).ability, 'SNOW');
  snow.input(0, 0, snow.frame.bossX, snow.frame.bossY, true);
  await snow.wait(c => c.frame.spawned.some(s => s.kind === 6));
  assert.ok(snow.frame.cryo.some(c => c.id === snow.id && c.trails.length));
  snow.send({ type: 'surrender' }); await snow.wait(c => c.room.state === 'DEFEAT'); await snow.close();
  const rayAuth = await login(); seed(rayAuth.user.id, 180000, 10000);
  assert.equal((await api(rayAuth, 'PUT', { selected: 'WINTER_BEAM' })).status, 200);
  const ray = await connect(rayAuth); await fight(ray, { playerDamage: 999, playerRate: 100, classes: { cryoDamageMultiplier: 100, cryoBeamDps: 3 } });
  ray.input(0, 0, ray.frame.bossX, ray.frame.bossY, true);
  await ray.wait(c => c.frame.cryo.some(s => s.beamUntil > c.frame.motionTick));
  await ray.wait(c => c.frame.impacts.some(hit => hit.id < 0 && hit.kind === 8 && hit.damage > 0));
  assert.equal(ray.frame.spawned.filter(s => s.owner === ray.id).length, 0);
  const before = { tick: ray.frame.motionTick, hp: ray.frame.bossHp };
  const sustain = setInterval(() => ray.input(0, 0, ray.frame.bossX, ray.frame.bossY, true), 80);
  try { await ray.wait(c => c.frame.motionTick >= before.tick + 60); }
  finally { clearInterval(sustain); }
  const expectedDamage = 3 * (ray.frame.motionTick - before.tick) / 60;
  assert.ok(Math.abs(before.hp - ray.frame.bossHp - expectedDamage) < .2, 'Beam must retain 3 DPS independently of projectile damage, multiplier and fire rate');
  const sweepStart = ray.frames;
  for (let i = 0; i < 120; i++) {
    const actor = ray.frame.actors.find(a => a.id === ray.id), angle = i * Math.PI / 60;
    ray.input(0, 0, actor.x + Math.cos(angle) * 2000, actor.y + Math.sin(angle) * 2000, true);
    await new Promise(resolve => setTimeout(resolve, 30));
  }
  assert.ok(ray.frames > sweepStart + 20); assert.equal(ray.ws.readyState, 1);
  ray.send({ type: 'surrender' }); await ray.wait(c => c.room.state === 'DEFEAT');
  console.log('Meta progression: protected API, match-only writes, multiple unlocks, lobby re-equip, immediate leave/unlock, room deletion, snow/ray loadouts, independent 3 DPS and full-circle ray frames passed');
} finally { await Promise.all(peers.map(c => c.close())); }
