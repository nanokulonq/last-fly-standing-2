import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { Client } from './client.mjs';
import { DefenseCamera } from '../src/defenseCamera.mjs';
import { DefenseMovement } from '../src/defenseMovement.mjs';

// The auth fixture imports this rotation instead of the designer-edited content/td/waves.json.
const fixtureWaves = JSON.parse(await readFile(new URL('./fixtures/td-waves.json', import.meta.url), 'utf8'));
const clients = [];
async function open(role = 'user') {
  const c = await new Client({ role }).open();
  clients.push(c);
  return c;
}
async function join(host) {
  const c = await open();
  c.send({ type: 'join', code: host.room.code });
  await c.wait(v => v.room);
  return c;
}
async function rejected(client, command) {
  const from = client.messages.length;
  client.send(command);
  await client.wait(c => c.messages.slice(from).some(m => m.type === 'error'));
}

async function balanceRequest(client, settings) {
  const from = client.messages.length;
  client.send(settings ? { type: 'saveDefenseSettings', settings } : { type: 'defenseSettings' });
  return client.wait(c => c.messages.slice(from).find(m => m.type === 'defenseSettings'));
}

// Only change installation-wide values on the isolated auth fixture.
async function checkTowerBalance() {
  const host = await open(), admin = await open('admin');
  host.send({ type: 'create', game: 'TOWER_DEFENSE' });
  await host.wait(c => c.room);
  admin.send({ type: 'join', code: host.room.code });
  await admin.wait(c => c.room);
  assert.equal(host.messages.find(m => m.type === 'welcome').canEditSettings, false);
  assert.equal(admin.messages.find(m => m.type === 'welcome').canEditSettings, true);
  const original = (await balanceRequest(admin)).settings;
  const { balance: draft, waves } = structuredClone(original);
  assert.deepEqual(waves.map(w => w.enemyType), fixtureWaves.map(w => w.enemyType.toUpperCase()));
  assert.equal(draft.enemyGold, 2);
  assert.ok(waves.every(w => w.hpMultiplier === 1 && w.goldMultiplier === 1));
  waves.push({ boss: false, enemyType: 'GOTH', element: 'FIRE', countPerDoor: 5, speed: 87.5, spawnIntervalSeconds: 0.25,
    hpMultiplier: 1.5, goldMultiplier: 0.75 });
  const save = balance => balanceRequest(admin, { balance, waves });
  assert.ok((await save({ ...draft, items: { ...draft.items, honeyRadius: 0 } })).failed);
  for (const bad of [{ logicChance: 101 }, { steleHp: 0 }, { roadmapHp: 101 }, { cigarSlow: 30.5 }, { wrenchCooldown: null }])
    assert.ok((await save({ ...draft, items: { ...draft.items, ...bad } })).failed);
  assert.deepEqual([draft.talents.branchWave, draft.talents.pathWave, draft.talents.ultimateWave], [10, 20, 35]);
  assert.equal(draft.talents.saveCooldownWaves, 5);
  for (const patch of [{ branchWave: 20 }, { goldChance: 51 }, { favoriteLimit: 0 }, { rewindSeconds: 100 },
    { saveCooldownWaves: 0 }, { saveCooldownWaves: 10000 }])
    assert.ok((await save({ ...draft, talents: { ...draft.talents, ...patch } })).failed);
  draft.talents.branchWave = 1;
  draft.talents.saveCooldownWaves = 3;
  assert.equal(Object.keys(draft.mercenaries).length, 12);
  for (const bad of [{ hpMultiplier: 0 }, { speed: -1 }]) {
    const invalid = structuredClone(draft);
    Object.assign(invalid.mercenaries.QUEEN, bad);
    assert.ok((await save(invalid)).failed);
  }
  draft.mercenaries.QUEEN = { hpMultiplier: 5.25, speed: 184 };
  draft.items.torpedoSpeed = 900;
  Object.assign(draft.items, { logicMultiplier: 6, steleHp: 25, geyserbeamRadius: 500 });
  draft.physical[0].range = 412;
  draft.dual.RAILGUN[3].damage = 310000;
  for (const patch of [{ napalmPercent: [1, 2, 3] }, { napalmPercent: [1, 2, 3, 101] }, { napalmMaxStacks: 0 },
    { napalmSeconds: 61 }, { pushDistance: 80 }, { pushDistance: [1, 2, 3] }, { pushDistance: [0, 0, 0, -1] }, { pushDistance: [1.5, 2, 3, 4] }])
    assert.ok((await save({ ...draft, engineerSkills: { ...draft.engineerSkills, ...patch } })).failed);
  draft.engineerSkills = { napalmPercent: [3, 5, 7, 9], napalmMaxStacks: 12, napalmSeconds: 4, pushDistance: [0, 90, 135, 200] };
  for (const FROST of [[30, 30, 30], [30, 30, 30, 101], [-1, 30, 30, 30], [30, 30, 30.5, 30], 30, undefined])
    assert.ok((await save({ ...draft, slowPercent: { ...draft.slowPercent, FROST } })).failed);
  Object.assign(draft.slowPercent, { FROST: [10, 20, 30, 40], TIDE: [40, 50, 60, 70], STATUE: [0, 5, 10, 15] });
  const invalidGun = structuredClone(draft);
  invalidGun.physical[1].critChance = 101;
  assert.ok((await save(invalidGun)).failed);
  draft.synthesizer[0].range = 510;
  draft.synthesizer[3].auraRadius = 499;
  const badAura = structuredClone(draft);
  badAura.synthesizer[1].auraRadius = -1;
  assert.ok((await save(badAura)).failed);
  assert.ok((await save({ ...draft, synthesizer: draft.synthesizer.slice(1) })).failed);
  draft.triple.GEYSER[0].range = 467;
  draft.triple.CYCLONE[3].skillDamage = 102030;
  draft.tripleSkills.cycloneMaxRate = 8;
  const incomplete = structuredClone(draft);
  incomplete.triple.ION.pop();
  assert.ok((await save(incomplete)).failed);
  assert.ok((await save({ ...draft, tripleSkills: { ...draft.tripleSkills, ionMaxStacks: 100 } })).failed);
  draft.neutral[0].damage = 37;
  for (const mint of [[10, 20, 30], [-1, 2, 3, 4], [1, 2, 3.5, 4], [1, 2, 3, 1001]])
    assert.ok((await save({ ...draft, alchemyGold: { ...draft.alchemyGold, mint } })).failed);
  draft.alchemyGold = { neutral: [0, 100, 175, 300], crucible: [1, 2, 3, 4], statue: [20, 30, 40, 50],
    electrolysis: [7, 9, 11, 13], mint: [15, 20, 25, 30] };
  draft.dual.MINT[3].damage = 70200;
  draft.mintPool = { intervalSeconds: .7, durationSeconds: 8 };
  for (const patch of [{ intervalSeconds: 0 }, { intervalSeconds: .15 }, { intervalSeconds: 9 }, { durationSeconds: 0 }, { durationSeconds: 61 }])
    assert.ok((await save({ ...draft, mintPool: { ...draft.mintPool, ...patch } })).failed);
  draft.dual.ACID[1].skillDamage = 422;
  assert.ok((await save({ ...draft, neutral: draft.neutral.slice(1) })).failed);
  draft.dual.THERMAL[0].range = 432;
  draft.dual.STEAM[3].burnDamage = 5432;
  for (const patch of [{ skillDamage: 101 }, { attacksPerSecond: 0 }, { cost: -1 }, { range: 5001 }]) {
    const invalid = structuredClone(draft);
    Object.assign(invalid.dual.THERMAL[0], patch);
    assert.ok((await save(invalid)).failed);
  }
  const missing = structuredClone(draft);
  delete missing.dual.STORM;
  assert.ok((await save(missing)).failed);
  draft.orbCosts = [77, 90, 43, 400, 505];
  for (const orbCosts of [[], [100, 200], [1, 2, 3], [1, 2, 3, 4], [1, -1, 3, 4, 5], [0, 1, 1000001, 4, 5], [1, 2.5, 3, 4, 5], [1, null, 3, 4, 5]])
    assert.ok((await save({ ...draft, orbCosts })).failed);
  draft.elementals.FROST = { damage: 8, speed: 101, hpMultiplier: 3.25 };
  draft.elementals.PHYSICAL = { damage: 6, speed: 80, hpMultiplier: 4.5 };
  draft.elementals.NEUTRAL = { damage: 3, speed: 95, hpMultiplier: 6.5 };
  draft.mentorSkills.jumpTiles = 4;
  const noMentor = structuredClone(draft);
  delete noMentor.elementals.NEUTRAL;
  assert.ok((await save(noMentor)).failed);
  for (const patch of [{ hits: 0 }, { capPercent: 101 }, { jumpTiles: 1.5 }, { cooldownSeconds: 0 }, { revivePercent: 0 }])
    assert.ok((await save({ ...draft, mentorSkills: { ...draft.mentorSkills, ...patch } })).failed);
  draft.armorPercent = 1.25;
  for (const armorPercent of [0, -1, 100.01, 1.001])
    assert.ok((await save({ ...draft, armorPercent })).failed);
  const noCombine = structuredClone(draft);
  delete noCombine.elementals.PHYSICAL;
  assert.ok((await save(noCombine)).failed);
  for (const patch of [{ speed: 0 }, { hpMultiplier: -1 }, { damage: 101 }, { cost: 77 }]) {
    const invalid = structuredClone(draft);
    Object.assign(invalid.elementals.FROST, patch);
    assert.ok((await save(invalid)).failed);
  }
  draft.enemyHp = 310;
  draft.enemyGold = 3.5;
  draft.enemyHpMultiplier = 1.275;
  draft.interestSeconds = 12;
  for (const interestSeconds of [0, -1, 1.5, 36000000])
    assert.ok((await save({ ...draft, interestSeconds })).failed);
  assert.ok(!('attacksPerSecond' in original));
  draft.fire[0].attacksPerSecond = 2.5;
  draft.fire[1].attacksPerSecond = 4;
  draft.electric[0].attacksPerSecond = 1.5;
  draft.water[2].attacksPerSecond = 0.1;
  draft.frost[3].attacksPerSecond = 5;
  draft.fire[0].cost = 80;
  draft.fire[1].cost = 120;
  draft.fire[1].range = 500;
  draft.water[2].effectRadius = 271;
  draft.electric[0].damage = 40;
  draft.electric[0].effectRadius = 725;
  draft.frost[3].cost = 6000;
  draft.floodPercent = 35;
  draft.bouncePercent = 45;
  // Stay below the non-admin frame limit to exercise the permission check itself.
  await rejected(host, { type: 'saveDefenseSettings', settings: {}, role: 'admin' });
  assert.ok((await save({ ...draft, enemyHp: 1.5 })).failed);
  for (const enemyGold of [-1, 1000001, '2', null])
    assert.ok((await save({ ...draft, enemyGold })).failed);
  for (const enemyHpMultiplier of [0.99, 1.1234, 10.001])
    assert.ok((await save({ ...draft, enemyHpMultiplier })).failed);
  for (const [type, rate] of [['water', 0], ['electric', 5.1], ['frost', 1.23], ['fire', undefined]]) {
    const invalid = structuredClone(draft);
    invalid[type][3].attacksPerSecond = rate;
    assert.ok((await save(invalid)).failed);
  }
  assert.ok((await save({ ...draft, fire: draft.fire.slice(1) })).failed);
  assert.ok((await save({ ...draft, bouncePercent: 101 })).failed);
  assert.ok((await save({ ...draft, electric: draft.electric.slice(1) })).failed);
  for (const invalid of [[], [null], Array(129).fill(waves[0]), ...[
    { countPerDoor: 257 }, { countPerDoor: 1.5 }, { enemyType: 1 }, { element: 'ICE' }, { element: 'PHYSICAL' }, { element: 'NEUTRAL' },
    { boss: 'true' }, { boss: null }, { mutation: null }, { mutation: 1 }, { speed: '120' }, { spawnIntervalSeconds: 0.001 }, { extra: true },
    { hpMultiplier: 0 }, { hpMultiplier: '2' }, { goldMultiplier: -1 }, { goldMultiplier: null },
  ].map(patch => [waves[0], { ...waves[1], ...patch }])]) {
    assert.ok((await balanceRequest(admin, { balance: draft, waves: invalid })).failed);
  }
  assert.deepEqual((await balanceRequest(admin)).settings, original);
  const editor = await open('admin');
  editor.send({ type: 'create', game: 'TOWER_DEFENSE' });
  await editor.wait(c => c.room);
  try {
    const full = { balance: draft, waves: Array(128).fill({
      ...waves[0], enemyType: 'ALEXANDER', element: 'ELECTRIC', speed: 101.23456789012345, spawnIntervalSeconds: 1 / 3,
      hpMultiplier: 2 / 3, goldMultiplier: 4 / 3,
    }) };
    assert.deepEqual((await balanceRequest(admin, full)).settings, full);
    assert.deepEqual((await save(draft)).settings.waves, waves);
    assert.deepEqual((await balanceRequest(editor)).settings.waves, waves);
    waves.shift();
    waves[0].countPerDoor = 7;
    assert.deepEqual((await save(draft)).settings, { balance: draft, waves });
    host.send({ type: 'class', class: 'PYROMANCER' });
    host.send({ type: 'start' });
    await admin.wait(c => c.room.state === 'PLAYING');
    assert.equal(admin.room.enemy.hp, draft.enemyHp);
    assert.equal(admin.room.enemy.model, 'MENTOR');
    assert.equal(admin.room.waveSize, 14);
    assert.deepEqual(admin.room.rules.balance, draft);
    assert.equal(admin.room.rules.towers.find(t => t.id === 'THERMAL').range, 432);
    assert.equal(admin.room.rules.towers.filter(t => t.dual).length, 15);
    assert.equal(admin.room.rules.towers.filter(t => t.triple).length, 4);
    assert.equal(admin.room.rules.towers.find(t => t.id === 'GEYSER').range, 467);
    assert.equal(admin.room.rules.towers.find(t => t.id === 'SYNTHESIZER').range, 510);
    assert.deepEqual(admin.room.rules.balance.triple, draft.triple);
    assert.deepEqual(admin.room.rules.balance.mintPool, draft.mintPool);
    assert.deepEqual(admin.room.rules.balance.engineerSkills, draft.engineerSkills);
    assert.deepEqual(admin.room.rules.balance.tripleSkills, draft.tripleSkills);
    assert.equal(admin.room.rules.interestTicks, 720);
    assert.equal(admin.room.rules.towers.find(t => t.id === 'ELECTRIC_BASIC').damage, 40);
    assert.equal(admin.room.rules.towers.find(t => t.id === 'ELECTRIC_BASIC').reloadTicks, 40);
    assert.equal(admin.room.rules.towers.find(t => t.id === 'FIRE_BASIC').reloadTicks, 24);
    await rejected(admin, { type: 'saveDefenseSettings', settings: original });
    assert.deepEqual((await balanceRequest(editor, original)).settings, original);
    const cell = { team: 0, cell: 0, epoch: admin.room.epoch };
    host.send({ ...cell, type: 'build', tower: 'FIRE_BASIC' });
    await admin.wait(c => c.room.areas[0].towers.length);
    assert.equal(admin.room.players[0].gold, 170);
    assert.equal(admin.room.enemy.model, 'MENTOR');
    assert.equal(admin.room.waveSize, 14);
    const upgrade = { ...cell, type: 'upgradeTower', level: 1 };
    await rejected(admin, upgrade);
    host.send(upgrade);
    await admin.wait(c => c.room.areas[0].towers[0]?.level === 2);
    assert.equal(admin.room.players[0].gold, 50);
    assert.equal(admin.room.rules.balance.fire[1].range, 500);
    assert.equal(admin.room.rules.balance.enemyHpMultiplier, draft.enemyHpMultiplier);
    await rejected(host, upgrade);
    const sell = { ...cell, type: 'sellTower', level: 2 };
    await rejected(admin, sell);
    host.send(sell);
    await admin.wait(c => !c.room.areas[0].towers.length);
    assert.equal(admin.room.players[0].gold, 210);
    const orb = { epoch: cell.epoch, element: 'FROST' };
    host.send({ type: 'buyOrb', ...orb });
    await admin.wait(c => c.room.players[0].inventory[0] === 'FROST');
    assert.equal(admin.room.players[0].gold, 133);
    host.send({ type: 'useOrb', ...orb, slot: 0 });
    const boss = await admin.wait(c => c.room.frame.enemies.find(e => e.summon));
    assert.deepEqual(boss.summon, { owner: host.id, element: 'FROST', maxHp: 310 * 3.25 });
    assert.equal(boss.route, 0);
    assert.deepEqual(admin.room.players[0].inventory, Array(24).fill(null));
    await rejected(host, { type: 'useOrb', ...orb, slot: 0 });
    assert.equal(admin.room.players[0].orbPurchases, 1);
    host.send({ type: 'buyOrb', epoch: cell.epoch, element: 'WATER' });
    await admin.wait(c => c.room.players[0].orbPurchases === 2);
    assert.equal(admin.room.players[0].gold, 43);
    host.send({ type: 'buyOrb', epoch: cell.epoch, element: 'ELECTRIC' });
    await admin.wait(c => c.room.players[0].orbPurchases === 3);
    assert.equal(admin.room.players[0].gold, 0);
    assert.equal(admin.room.players[1].orbPurchases, 0);
    admin.send({ type: 'buyOrb', epoch: cell.epoch, element: 'PHYSICAL' });
    admin.send({ type: 'useOrb', epoch: cell.epoch, element: 'PHYSICAL', slot: 0 });
    const combine = await host.wait(c => c.room.frame.enemies.find(e => e.summon?.element === 'PHYSICAL'));
    assert.deepEqual(combine.summon, { owner: admin.id, element: 'PHYSICAL', maxHp: 310 * 4.5 });
    const talent = { type: 'talent', epoch: cell.epoch, action: 'choose', value: 'DEFENSE' };
    await rejected(host, talent);
    await host.wait(c => c.room.wave === 1, 10000);
    host.send(talent);
    await admin.wait(c => c.room.players[0].talents?.branch === 'DEFENSE');
    assert.equal(admin.room.areas[0].maxHp, 125);
    await rejected(admin, talent);
    await rejected(host, { ...talent, value: 'GUARDIAN' });
    host.send({ type: 'surrender' });
    await host.wait(c => c.room.state === 'DEFEAT');
    host.send({ type: 'start' });
    await host.wait(c => c.room.epoch > cell.epoch);
    assert.equal(host.room.players[0].orbPurchases, 0);
    assert.equal(host.room.players[0].talents, undefined);
    assert.equal(host.room.enemy.hp, original.balance.enemyHp);
    assert.equal(host.room.enemy.model, original.waves[0].enemyType);
    assert.deepEqual(host.room.rules.balance, original.balance);
    // Let this room reach wave 16 while the other checks edit settings for new matches.
    const preview = await startMutationPreview(editor, original);
    await Promise.all([checkMutationForecast(preview), checkEnemyWaves(editor, original)]);
  } finally {
    await balanceRequest(editor, original);
  }
}

async function checkEnemyWaves(editor, original) {
  for (const check of [checkMixedWave, checkArthur, checkVadim, checkRita, checkYura, checkSaid, checkZhabych,
    checkNikon, checkTriples, checkEngineer, checkAlchemy, checkGreedyMentor, checkElementalSkills, checkElementalWave])
    await check(editor, original);
}

async function startMutationPreview(editor, original) {
  const balance = structuredClone(original.balance);
  Object.assign(balance.electric[0], { range: 5000, damage: 1000000, attacksPerSecond: 5 });
  const plain = { ...original.waves[0], countPerDoor: 1 };
  const marked = { ...plain, mutation: true };
  for (const early of [1, 15])
    assert.ok((await balanceRequest(editor, { balance, waves: [...Array(early - 1).fill(plain), marked] })).failed);
  const waves = [...Array(15).fill(plain), marked, marked];
  assert.deepEqual((await balanceRequest(editor, { balance, waves })).settings.waves, waves);
  const preview = await open();
  preview.send({ type: 'create', game: 'TOWER_DEFENSE' });
  await preview.wait(c => c.room);
  preview.send({ type: 'start' });
  await preview.wait(c => c.room.state === 'PLAYING');
  assert.equal(preview.room.mutation, undefined);
  assert.equal(preview.room.nextMutation, undefined);
  preview.send({ type: 'build', epoch: preview.room.epoch, team: 0, cell: 0, tower: 'ELECTRIC_BASIC' });
  return preview;
}

async function checkMutationForecast(preview) {
  await preview.wait(c => c.room.nextMutation, 75000);
  assert.equal(preview.room.wave, 14);
  assert.equal(preview.room.mutation, undefined);
  const forecast = preview.room.nextMutation;
  await preview.wait(c => c.room.mutation && c.room.nextMutation);
  assert.equal(preview.room.wave, 15);
  assert.equal(preview.room.mutation, forecast);
  const observer = await join(preview);
  assert.equal(observer.room.mutation, preview.room.mutation);
  assert.equal(observer.room.nextMutation, preview.room.nextMutation);
  await observer.close();
  await preview.close();
}

async function checkMixedWave(editor, original) {
  const second = { enemyType: 'DIMA', element: 'FIRE', countPerDoor: 1, speed: 200,
    spawnIntervalSeconds: .25, hpMultiplier: 3, goldMultiplier: 2 };
  const waves = [{ ...original.waves[0], countPerDoor: 1, spawnIntervalSeconds: 2, additionalEnemies: [second] }];
  assert.deepEqual((await balanceRequest(editor, { ...original, waves })).settings.waves, waves);
  assert.deepEqual((await balanceRequest(editor)).settings.waves, waves);
  const host = await open();
  host.send({ type: 'create', game: 'TOWER_DEFENSE' });
  await host.wait(c => c.room);
  host.send({ type: 'start' });
  await host.wait(c => c.room.state === 'PLAYING');
  const start = host.room.spawnAt;
  assert.equal(host.room.waveSize, 4);
  assert.equal(host.room.enemyTypes['1:1'].model, 'DIMA');
  await host.wait(c => c.room.areas[0].group === 1);
  assert.equal(host.room.waveEndsAt, start + 60 + 15 * 60);
  const spectator = await join(host);
  const { frame, enemyTypes } = spectator.room;
  assert.deepEqual(frame.enemies.map(e => e.group), [undefined, undefined, 1, 1]);
  assert.deepEqual(frame.enemies.map(e => e.hp), [75, 75, 225, 225]);
  assert.equal(enemyTypes[1].model, 'ANDREY');
  assert.equal(enemyTypes['1:1'].element, 'FIRE');
  await spectator.close();
  await host.close();
}

async function checkElementalSkills(editor, original) {
  const balance = structuredClone(original.balance);
  balance.enemyHp = 100000;
  // A slow Timur is still near the first enemies when his wave starts.
  balance.elementals.WATER.speed = 20;
  const waves = [{ ...original.waves[0], enemyType: 'DIMA', element: 'NONE', speed: 40 }];
  assert.deepEqual((await balanceRequest(editor, { balance, waves })).settings.balance, balance);
  const host = await open();
  host.send({ type: 'create', game: 'TOWER_DEFENSE' });
  await host.wait(c => c.room);
  host.send({ type: 'start', training: true });
  await host.wait(c => c.room.state === 'PLAYING');
  const { epoch } = host.room;
  // Idle towers far from both doors have only the swords to shoot at.
  for (const cell of [200, 201]) host.send({ type: 'build', epoch, team: 0, cell, tower: 'ELECTRIC_BASIC' });
  for (const element of ['FIRE', 'FROST', 'WATER']) {
    host.send({ type: 'buyOrb', epoch, element });
    host.send({ type: 'useOrb', epoch, element, slot: 0, x: 0, y: 0 });
  }
  const samples = c => c.messages.filter(m => m.type === 'defense');
  const first = await host.wait(c => samples(c).find(m => m.surges?.length), 15000);
  assert.equal(first.surges[0].radius, 200);
  const portal = await host.wait(c => c.room.areas[0].portals?.[0], 15000);
  assert.deepEqual([portal.radius, portal.until - portal.start], [200, 360]);
  const viewer = await join(host);
  assert.deepEqual(viewer.room.areas[0].portals, [portal]);
  assert.ok(viewer.room.frame.surges?.length);
  const swords = await viewer.wait(c => c.room.areas[0].swords, 15000);
  assert.deepEqual(swords.map(s => s.cell), [200, 201]);
  await viewer.wait(c => c.room.areas[0].swords?.some(s => s.hits < 10));
  await viewer.wait(c => !c.room.areas[0].portals, 15000);
  // The wave carries victims at 25 units per 50 ms frame, against 2 units on foot.
  const frames = samples(host);
  assert.ok(frames.some((m, i) => i && m.tick - frames[i - 1].tick === 3 && m.enemies.some(e => {
    const prior = !e.summon && frames[i - 1].enemies.find(p => p.id === e.id);
    return prior && Math.abs(Math.hypot(e.x - prior.x, e.y - prior.y) - 25) < .01;
  })));
  host.send({ type: 'surrender' });
}

async function checkElementalWave(editor, original) {
  const models = ['RAGING_VLAD', 'BRUNO', 'FROST_ALEXANDER', 'WATER_TIMUR', 'COMBINE', 'GREEDY_MENTOR'];
  const balance = structuredClone(original.balance);
  balance.enemyHp = 10000;
  Object.assign(balance.frost[0], { damage: 1, range: 3000, attacksPerSecond: 5 });
  balance.slowPercent.FROST = [100, 100, 100, 100];
  const [first, ...additionalEnemies] = models.map(enemyType => ({ enemyType, element: 'NONE', countPerDoor: 1,
    speed: 40, spawnIntervalSeconds: 1, hpMultiplier: 1, goldMultiplier: 1 }));
  const waves = [{ ...first, boss: false, additionalEnemies }];
  assert.deepEqual((await balanceRequest(editor, { balance, waves })).settings, { balance, waves });
  const host = await open();
  host.send({ type: 'create', game: 'TOWER_DEFENSE' });
  await host.wait(c => c.room);
  host.send({ type: 'class', class: 'CRYO' });
  host.send({ type: 'start', training: true });
  await host.wait(c => c.room.state === 'PLAYING');
  host.send({ type: 'build', tower: 'FROST_BASIC', team: 0, cell: 2, epoch: host.room.epoch });
  await host.wait(c => c.room.frame.enemies.length === 12, 20000);
  assert.deepEqual(models.map((_, i) => host.room.enemyTypes[i ? '1:' + i : 1].model), models);
  assert.equal(host.room.areas[0].waveSize, 12);
  const { enemies } = host.room.frame;
  assert.ok(enemies.every(e => !e.summon && e.wave === 1));
  const frames = c => c.messages.filter(m => m.type === 'defense');
  await host.wait(c => c.room.areas[0].swords?.length && c.room.areas[0].portals?.length, 15000);
  await host.wait(c => frames(c).some(m => m.surges?.length), 15000);
  await host.wait(c => frames(c).some(m => m.enemies.some(e => e.laserCell === 2)), 15000);
  // A full slow holds the target in place while it lasts.
  const samples = frames(host);
  assert.ok(samples.some((m, i) => i && m.enemies.some(e => {
    const prior = e.slowed && !e.stunned && !e.frozen && samples[i - 1].enemies.find(p => p.id === e.id && p.slowed);
    return prior && prior.x === e.x && prior.y === e.y;
  })));
  assert.deepEqual(host.room.players[0].unlocked, ['FROST']);
  await host.close();
}

async function checkGreedyMentor(editor, original) {
  const balance = structuredClone(original.balance);
  balance.enemyHp = 100;
  balance.elementals.NEUTRAL.hpMultiplier = 2;
  Object.assign(balance.mentorSkills, { hits: 1, resistancePercent: 25, capPercent: 25,
    pulseRadius: 5000, revivePercent: 25 });
  Object.assign(balance.fire[0], { range: 5000, damage: 100, attacksPerSecond: 2, burnDamage: 0 });
  const waves = [{ ...original.waves[0], enemyType: 'DIMA' }];
  assert.deepEqual((await balanceRequest(editor, { balance, waves })).settings.balance, balance);
  const host = await open();
  host.send({ type: 'create', game: 'TOWER_DEFENSE' });
  await host.wait(c => c.room);
  host.send({ type: 'class', class: 'PYROMANCER' });
  host.send({ type: 'start', training: true });
  await host.wait(c => c.room.state === 'PLAYING');
  const { epoch } = host.room;
  host.send({ type: 'build', epoch, team: 0, cell: 0, tower: 'FIRE_BASIC' });
  host.send({ type: 'buyOrb', epoch, element: 'NEUTRAL' });
  host.send({ type: 'useOrb', epoch, element: 'NEUTRAL', slot: 0 });
  await host.wait(c => c.room.areas[0].towers[0]?.disabledUntil);
  const viewer = await join(host);
  const boss = viewer.room.frame.enemies.find(e => e.summon?.element === 'NEUTRAL');
  assert.equal(boss.summon.maxHp, 200);
  assert.deepEqual(boss.resistance, { FIRE: 25 });
  const pulse = await host.wait(c => c.messages.flatMap(m => m.shots ?? []).find(s => s.cell === -1 && s.phase === 'NEUTRAL'));
  assert.equal(pulse.burst, 5000);
  assert.equal(host.room.areas[0].towers[0].disabledUntil, pulse.tick + 60);
  const jump = await viewer.wait(c => c.messages.flatMap(m => m.enemies ?? []).find(e => e.id === boss.id && e.rewind));
  assert.equal(jump.hp, 50);
  await host.wait(c => c.room.players[0].unlocked.includes('NEUTRAL'));
  host.send({ type: 'surrender' });
}

async function checkAlchemy(editor, original) {
  const balance = structuredClone(original.balance);
  balance.enemyHp = 100000;
  balance.elementals.FIRE.hpMultiplier = .00001;
  Object.assign(balance.neutral[0], { range: 5000, damage: 30 });
  Object.assign(balance.dual.CRUCIBLE[0], { range: 5000, burnDamage: 85, skillDamage: 31 });
  const waves = [{ ...original.waves[0], enemyType: 'DIMA', element: 'NONE', speed: 40 }];
  assert.deepEqual((await balanceRequest(editor, { balance, waves })).settings.balance, balance);
  const host = await open();
  host.send({ type: 'create', game: 'TOWER_DEFENSE' });
  await host.wait(c => c.room);
  const ally = await join(host);
  ally.send({ type: 'class', class: 'ALCHEMIST' });
  await host.wait(c => c.room.players[1]?.flyClass === 'ALCHEMIST');
  host.send({ type: 'class', class: 'ALCHEMIST' });
  host.send({ type: 'start', training: true });
  await host.wait(c => c.room.state === 'PLAYING');
  const { epoch } = host.room;
  assert.deepEqual(host.room.players[0].unlocked, ['NEUTRAL']);
  const build = { type: 'build', epoch, team: 0, cell: 0, tower: 'CRUCIBLE' };
  await rejected(host, build);
  host.send({ ...build, tower: 'NEUTRAL_BASIC', cell: 1 });
  host.send({ type: 'buyOrb', epoch, element: 'FIRE' });
  host.send({ type: 'useOrb', epoch, element: 'FIRE', slot: 0 });
  await host.wait(c => c.room.players[0].unlocked.includes('FIRE'));
  host.send(build);
  const sample = await host.wait(c => c.messages.flatMap(m => m.enemies ?? []).find(e => e.marked && e.burning), 10000);
  assert.equal(sample.hp, balance.enemyHp - 15 - balance.dual.CRUCIBLE[0].damage);
  assert.equal(sample.marked, 1);
  ally.send({ ...build, tower: 'NEUTRAL_BASIC', cell: 2 });
  await host.wait(c => c.messages.some(m => m.enemies?.some(e => e.id === sample.id && e.marked === 2)));
  const viewer = await join(host);
  assert.ok(viewer.room.frame.enemies.some(e => e.id === sample.id && e.marked === 2));
  assert.equal(viewer.room.rules.balance.dual.CRUCIBLE[0].skillDamage, 31);
  host.send({ type: 'surrender' });
}

async function checkEngineer(editor, original) {
  const balance = structuredClone(original.balance);
  balance.enemyHp = 100000;
  for (const element of ['FIRE', 'WATER', 'ELECTRIC']) balance.elementals[element].hpMultiplier = .00001;
  Object.assign(balance.physical[0], { range: 5000, critChance: 100 });
  const waves = [{ ...original.waves[0], enemyType: 'DIMA', element: 'FROST', speed: 40 }];
  assert.deepEqual((await balanceRequest(editor, { balance, waves })).settings.balance, balance);
  const host = await open();
  host.send({ type: 'create', game: 'TOWER_DEFENSE' });
  await host.wait(c => c.room);
  host.send({ type: 'class', class: 'ENGINEER' });
  host.send({ type: 'start', training: true });
  await host.wait(c => c.room.state === 'PLAYING');
  const { epoch, rules } = host.room;
  assert.deepEqual(host.room.players[0].unlocked, ['PHYSICAL']);
  const door = rules.paths[0][0];
  const cell = rules.cells.findIndex(p => Math.hypot(p.x - door.x, p.y - door.y) < 280);
  const build = { type: 'build', epoch, team: 0, cell, tower: 'FLAMETHROWER' };
  await rejected(host, build);
  host.send({ ...build, cell: cell + 1, tower: 'PHYSICAL_BASIC' });
  host.send({ type: 'buyOrb', epoch, element: 'FIRE' });
  host.send({ type: 'useOrb', epoch, element: 'FIRE', slot: 0 });
  await host.wait(c => c.room.players[0].unlocked.includes('FIRE'));
  const shot = await host.wait(c => c.messages.flatMap(m => m.shots ?? []).find(s => s.critical));
  assert.ok(shot.target >= 0);
  for (const element of ['WATER', 'ELECTRIC']) {
    host.send({ type: 'buyOrb', epoch, element });
    host.send({ type: 'useOrb', epoch, element, slot: 0 });
    await host.wait(c => c.room.players[0].unlocked.includes(element));
  }
  const aim = { type: 'aimTower', epoch, team: 0, cell: cell + 2, direction: 0 };
  await rejected(host, { ...aim, cell: cell + 1 });
  host.send({ ...build, tower: 'RAILGUN', cell: cell + 2 });
  host.send({ ...build, tower: 'HYDROCANNON', cell: cell + 3 });
  const built = (c, offset) => c.room.areas[0].towers.find(t => t.cell === cell + offset);
  await host.wait(c => built(c, 3));
  assert.equal(built(host, 2).direction, -Math.PI / 2);
  assert.equal(built(host, 3).direction, -Math.PI / 2);
  await rejected(host, { ...aim, direction: 'invalid' });
  host.send(aim);
  host.send({ ...aim, cell: cell + 3, direction: Math.PI / 4 });
  await host.wait(c => built(c, 3).direction === Math.PI / 4);
  assert.equal(built(host, 2).direction, 0);
  host.send(build);
  await host.wait(c => c.messages.some(m => m.jets?.some(j => j.cell === cell)), 10000);
  await host.wait(c => c.messages.some(m => m.enemies?.some(e => e.napalm >= 2)));
  const spectator = await join(host);
  assert.ok(spectator.room.frame.enemies.some(e => e.napalm >= 2));
  assert.ok(spectator.room.frame.jets.some(j => j.cell === cell));
  assert.equal(built(spectator, 2).direction, 0);
  assert.ok(spectator.room.frame.jets.some(j => j.cell === cell + 3 && j.direction === Math.PI / 4));
  await rejected(spectator, { ...aim, direction: Math.PI });
  host.send({ type: 'surrender' });
}

async function checkTriples(editor, original) {
  const balance = structuredClone(original.balance);
  balance.enemyHp = 10000;
  Object.assign(balance.electric[0], { range: 5000, damage: 1000000 });
  const waves = [{ ...original.waves[0], enemyType: 'DIMA', element: 'NONE', speed: 50 }];
  assert.deepEqual((await balanceRequest(editor, { balance, waves })).settings.balance, balance);
  const host = await open();
  host.send({ type: 'create', game: 'TOWER_DEFENSE' });
  await host.wait(c => c.room);
  host.send({ type: 'start', training: true });
  await host.wait(c => c.room.state === 'PLAYING');
  const epoch = host.room.epoch;
  const { cells, paths } = host.room.rules;
  const door = paths[0][0];
  const nearby = cells.map((p, cell) => ({ cell, distance: Math.hypot(p.x - door.x, p.y - door.y) }))
    .filter(p => p.distance < 400).map(p => p.cell);
  const build = { type: 'build', epoch, team: 0, cell: nearby[0] };
  await rejected(host, { ...build, tower: 'INSTABILITY' });
  await rejected(host, { ...build, tower: 'SYNTHESIZER' });
  host.send({ ...build, tower: 'ELECTRIC_BASIC' });
  for (const element of ['FIRE', 'FROST', 'WATER']) {
    host.send({ type: 'buyOrb', epoch, element });
    host.send({ type: 'useOrb', epoch, element, slot: 0 });
  }
  await host.wait(c => c.room.players[0].unlocked.length === 4);
  host.send({ ...build, type: 'sellTower', level: 1 });
  for (const [i, tower] of ['GEYSER', 'INSTABILITY', 'CYCLONE', 'ION'].entries())
    host.send({ ...build, cell: nearby[i], tower });
  await host.wait(c => c.room.areas[0].towers.length === 4);
  const frame = await host.wait(c => c.messages.find(m => m.type === 'defense' && m.zones?.length === 2), 10000);
  assert.deepEqual(frame.zones.map(z => z.type).sort(), ['CYCLONE', 'ION']);
  assert.ok(frame.shots.some(s => s.shardRadius === balance.triple.GEYSER[0].effectRadius));
  assert.ok(frame.shots.some(s => s.stage === 1));
  const spectator = await join(host);
  assert.ok(spectator.room.frame.zones.some(z => z.type === 'CYCLONE'));
  const cyclone = cells[nearby[2]];
  const cell = nearby.slice(4).find(i => Math.hypot(cells[i].x - cyclone.x, cells[i].y - cyclone.y) < 380);
  const tower = (client, type) => client.room.areas[0].towers.find(t => t.type === type);
  host.send({ ...build, cell, tower: 'SYNTHESIZER' });
  await spectator.wait(c => tower(c, 'SYNTHESIZER')?.phase === 'FROST');
  assert.equal(tower(spectator, 'CYCLONE').resonance, 25);
  const until = tower(spectator, 'SYNTHESIZER').phaseUntil;
  host.send({ ...build, cell, type: 'upgradeTower', level: 1 });
  await spectator.wait(c => tower(c, 'CYCLONE').resonance === 50);
  assert.equal(tower(spectator, 'SYNTHESIZER').phaseUntil, until);
  await spectator.wait(c => c.messages.some(m => m.shots?.some(s => s.phase === 'FROST')));
  await spectator.wait(c => tower(c, 'SYNTHESIZER').phase === 'ELECTRIC');
  assert.equal(tower(spectator, 'CYCLONE').resonance, undefined);
  assert.equal(tower(spectator, 'SYNTHESIZER').phaseUntil, until + 300);
}

async function checkVadim(editor, original) {
  const waves = [{ ...original.waves[0], enemyType: 'VADIM_UA', countPerDoor: 1, speed: 120, hpMultiplier: 3 }];
  assert.deepEqual((await balanceRequest(editor, { ...original, waves })).settings.waves, waves);
  const host = await open();
  host.send({ type: 'create', game: 'TOWER_DEFENSE' });
  await host.wait(c => c.room);
  host.send({ type: 'start' });
  await host.wait(c => c.room.state === 'PLAYING');
  const first = unit => host.wait(c => c.messages.find(m =>
    m.type === 'defense' && m.enemies.some(e => e.unit === unit)));
  const launch = await first('DRONE');
  const drones = launch.enemies.filter(e => e.unit === 'DRONE');
  assert.deepEqual(drones.map(e => e.route), [0, 1]);
  assert.ok(drones.every(e => e.hp === host.room.enemy.hp * .01));
  const eggs = (await first('EGG')).enemies.filter(e => e.unit === 'EGG');
  const spectator = await join(host);
  assert.deepEqual(spectator.room.frame.enemies.filter(e => e.unit === 'EGG'), eggs);
  const minis = (await first('MINI')).enemies.filter(e => e.unit === 'MINI');
  assert.deepEqual(minis.map(e => e.id), eggs.map(e => e.id));
  assert.ok(minis.every(e => e.hp === host.room.enemy.hp * .1));
  assert.equal(host.room.areas[0].hp, host.room.rules.goalHp - 2);
  assert.equal(host.room.areas[0].kills, 0);
  assert.equal(host.room.waveSize, 2);
  await host.close();
  await spectator.close();
}

async function checkRita(editor, original) {
  const balance = structuredClone(original.balance);
  balance.enemyHp = 100;
  balance.floodPercent = 0;
  Object.assign(balance.water[0], { damage: 5, range: 800, attacksPerSecond: 1 });
  const waves = [{ ...original.waves[0], enemyType: 'RITA', element: 'NONE', countPerDoor: 1, speed: 40 }];
  assert.deepEqual((await balanceRequest(editor, { balance, waves })).settings.waves, waves);
  const host = await open();
  host.send({ type: 'create', game: 'TOWER_DEFENSE' });
  await host.wait(c => c.room);
  host.send({ type: 'class', class: 'AQUARIUS' });
  host.send({ type: 'start' });
  await host.wait(c => c.room.state === 'PLAYING');
  const { cells, paths } = host.room.rules;
  const door = paths[0][0];
  const cell = cells.findIndex(p => Math.hypot(p.x - door.x, p.y - door.y) < 300);
  host.send({ type: 'build', tower: 'WATER_BASIC', team: 0, cell, epoch: host.room.epoch });
  const flights = await host.wait(c => c.room.areas[0].beer, 20000);
  assert.deepEqual(flights.map(b => b.cell), [cell, cell]);
  const { impact, until } = flights[0];
  const cry = host.room.frame.enemies[0].screamUntil;
  assert.ok(cry > until);
  await host.wait(c => c.messages.some(m => m.type === 'defense' && m.tick > impact));
  const spectator = await join(host);
  assert.deepEqual(spectator.room.areas[0].beer, [flights[1]]);
  assert.equal(spectator.room.frame.enemies[0].screamUntil, cry);
  await host.close();
  await spectator.close();
}

async function checkYura(editor, original) {
  const balance = structuredClone(original.balance);
  balance.enemyHp = 100;
  balance.floodPercent = 0;
  Object.assign(balance.water[0], { damage: 75, range: 450, attacksPerSecond: 4 });
  const waves = [{ ...original.waves[0], enemyType: 'YURA', element: 'NONE', countPerDoor: 1, speed: 120 }];
  assert.deepEqual((await balanceRequest(editor, { balance, waves })).settings.waves, waves);
  const host = await open();
  const spectator = await open(); // Signed in early: a slow login could outlast the short dash.
  host.send({ type: 'create', game: 'TOWER_DEFENSE' });
  await host.wait(c => c.room);
  host.send({ type: 'class', class: 'AQUARIUS' });
  host.send({ type: 'start', training: true });
  await host.wait(c => c.room.state === 'PLAYING');
  const { cells, paths } = host.room.rules;
  const door = paths[0][0];
  const cell = cells.findIndex(p => Math.hypot(p.x - door.x, p.y - door.y) < 300);
  host.send({ type: 'build', tower: 'WATER_BASIC', team: 0, cell, epoch: host.room.epoch });
  const sample = m => m.type === 'defense' && m.enemies.find(e => e.route === 0);
  const held = await host.wait(c => c.messages.map(sample).find(e => e?.dashUntil));
  assert.equal(held.hp, 25);
  spectator.send({ type: 'join', code: host.room.code });
  await spectator.wait(c => c.room);
  const joined = spectator.room.frame.enemies.find(e => e.route === 0);
  assert.equal(joined.dashUntil, held.dashUntil);
  assert.ok(joined.invulnerable);
  const dash = await host.wait(c => c.messages.map(sample).find(e => e?.dashUntil && e.y > held.y + 100));
  assert.ok(dash.invulnerable);
  assert.equal(dash.hp, 25);
  await host.wait(c => c.messages.some(m => m.tick >= held.dashUntil && sample(m) && !sample(m).invulnerable && !sample(m).dashUntil));
  await spectator.close();
  await host.close();
}

async function checkSaid(editor, original) {
  const balance = structuredClone(original.balance);
  balance.enemyHp = 100;
  balance.floodPercent = 0;
  Object.assign(balance.water[0], { damage: 40, range: 450, attacksPerSecond: 2 });
  const waves = [{ ...original.waves[0], enemyType: 'SAID', element: 'NONE', countPerDoor: 2, spawnIntervalSeconds: 0.25, speed: 100 }];
  assert.deepEqual((await balanceRequest(editor, { balance, waves })).settings.waves, waves);
  const host = await open();
  host.send({ type: 'create', game: 'TOWER_DEFENSE' });
  await host.wait(c => c.room);
  host.send({ type: 'class', class: 'AQUARIUS' });
  host.send({ type: 'start', training: true });
  await host.wait(c => c.room.state === 'PLAYING');
  const { cells, paths } = host.room.rules;
  const door = paths[0][0];
  const cell = cells.findIndex(p => Math.hypot(p.x - door.x, p.y - door.y) < 300);
  host.send({ type: 'build', tower: 'WATER_BASIC', team: 0, cell, epoch: host.room.epoch });
  const fed = await host.wait(c => c.messages.filter(m => m.type === 'defense').flatMap(m => m.enemies).find(e => e.absorbed));
  assert.equal(fed.absorbed, 1);
  assert.ok(Math.abs(fed.maxHp - 110) < 1e-9);
  await host.close();
}

async function checkZhabych(editor, original) {
  const balance = structuredClone(original.balance);
  balance.enemyHp = 10000;
  Object.assign(balance.water[0], { damage: 1, range: 800, attacksPerSecond: 3 });
  const waves = [{ ...original.waves[0], enemyType: 'NSVI_ZHABYCH', element: 'NONE', countPerDoor: 1, speed: 10 }];
  assert.deepEqual((await balanceRequest(editor, { balance, waves })).settings.waves, waves);
  const host = await open();
  host.send({ type: 'create', game: 'TOWER_DEFENSE' });
  await host.wait(c => c.room);
  host.send({ type: 'class', class: 'AQUARIUS' });
  host.send({ type: 'start', training: true });
  await host.wait(c => c.room.state === 'PLAYING');
  for (const cell of [2, 3])
    host.send({ type: 'build', tower: 'WATER_BASIC', team: 0, cell, epoch: host.room.epoch });
  const beamAt = await host.wait(c => c.room.areas[0].towers[0]?.beamAt, 32000);
  const spectator = await join(host);
  const towers = c => c.room.areas[0].towers;
  assert.deepEqual(towers(spectator).map(t => t.beamAt), [beamAt, beamAt]);
  const ghosts = spectator.room.frame.enemies.filter(e => e.ghostUntil);
  assert.equal(ghosts.length, 2);
  assert.ok(ghosts.every(e => e.invulnerable && e.ghostUntil === beamAt - 120));
  const casters = spectator.room.frame.enemies.filter(e => e.wave === 1 && !e.ghostUntil);
  assert.ok(casters.length === 2 && casters.every(e => e.warded && e.rushing));
  await spectator.wait(c => c.messages.some(m => m.type === 'defense' &&
    m.shots.some(s => s.cell >= 0 && s.target === ghosts[0].id)));
  await spectator.wait(c => towers(c)[0].disabledUntil);
  assert.deepEqual(towers(spectator).map(t => t.disabledUntil), [beamAt + 360, beamAt + 360]);
  assert.ok(!spectator.room.frame.enemies.some(e => e.ghostUntil || e.warded || e.rushing));
  await host.close();
  await spectator.close();
}

async function checkNikon(editor, original) {
  const balance = structuredClone(original.balance);
  balance.floodPercent = 0;
  balance.water[0].damage = 1000;
  const waves = [{ ...original.waves[0], enemyType: 'NIKON', countPerDoor: 2, spawnIntervalSeconds: 1 }];
  assert.deepEqual((await balanceRequest(editor, { balance, waves })).settings.waves, waves);
  const host = await open();
  host.send({ type: 'create', game: 'TOWER_DEFENSE' });
  await host.wait(c => c.room);
  host.send({ type: 'class', class: 'AQUARIUS' });
  host.send({ type: 'start' });
  await host.wait(c => c.room.state === 'PLAYING');
  const { cells, paths } = host.room.rules;
  const door = paths[0][0];
  const cell = cells.findIndex(p => Math.hypot(p.x - door.x, p.y - door.y) < balance.water[0].range);
  host.send({ type: 'build', tower: 'WATER_BASIC', team: 0, cell, epoch: host.room.epoch });
  const effect = c => c.room.areas[0].towers[0]?.weakness;
  await host.wait(c => effect(c)?.stacks === 2, 10000);
  const stacked = effect(host);
  assert.ok(Math.abs(stacked.factor - .64) < 1e-12);
  const spectator = await join(host);
  assert.deepEqual(effect(spectator), stacked);
  await spectator.wait(c => c.room.frame.tick >= stacked.until && !effect(c), 8000);
}

async function checkArthur(editor, original) {
  const balance = structuredClone(original.balance);
  balance.floodPercent = 100;
  balance.enemyGold = 10;
  const tower = balance.water[0];
  tower.damage = balance.enemyHp * 2;
  const waves = [{ ...original.waves[0], enemyType: 'ARTHUR', boss: true, countPerDoor: 1, hpMultiplier: 2, goldMultiplier: 2 }];
  assert.deepEqual((await balanceRequest(editor, { balance, waves })).settings.waves, waves);
  const host = await open();
  host.send({ type: 'create', game: 'TOWER_DEFENSE' });
  await host.wait(c => c.room);
  host.send({ type: 'class', class: 'AQUARIUS' });
  host.send({ type: 'start' });
  await host.wait(c => c.room.state === 'PLAYING');
  const { cells, paths } = host.room.rules;
  for (const [door] of paths) {
    const cell = cells.findIndex(p => Math.hypot(p.x - door.x, p.y - door.y) < tower.range);
    host.send({ type: 'build', tower: 'WATER_BASIC', team: 0, cell, epoch: host.room.epoch });
  }
  const split = await host.wait(c => c.messages.find(m => m.type === 'defense' && m.enemies.length === 6));
  assert.deepEqual(split.enemies.map(e => e.route).sort(), [0, 0, 0, 1, 1, 1]);
  assert.equal(host.room.enemy.hp, balance.enemyHp * 2);
  assert.ok(split.enemies.every(e => e.small && e.hp === balance.enemyHp));
  assert.deepEqual(split.shots.map(s => s.bounty), [20, 20]);
  // Both delayed floods clear the children without extra gold or floating amounts.
  await host.wait(c => c.room.areas[0].kills === 8 && c.messages.some(m =>
    m.type === 'defense' && m.shots.some(s => s.floodRadius)));
  assert.equal(host.room.waveSize, 8);
  assert.equal(host.room.bossWave, true);
  const { epoch } = host.room;
  const { offer } = host.room.players[0];
  assert.equal(new Set(offer).size, 3);
  // The roadmap skips the active slots. Moved orders and exchanges lock by slot instead of by item.
  const item = offer.find(option => !['ROADMAP', 'ORDER', 'EXCHANGE'].includes(option)) ?? 'ORDER';
  await rejected(host, { type: 'chooseItem', epoch, item: 'FIRE' });
  host.send({ type: 'chooseItem', epoch, item });
  await host.wait(c => c.room.players[0].inventory[0] === item);
  await rejected(host, { type: 'chooseItem', epoch, item });
  host.send({ type: 'moveItem', epoch, slot: 0, to: 23, item, other: '' });
  await host.wait(c => c.room.players[0].inventory[23] === item);
  const { locked, lockedContracts } = host.room.players[0];
  if (item === 'ORDER') assert.deepEqual(lockedContracts, [23]);
  else assert.deepEqual(locked, [item]);
  await rejected(host, { type: 'useItem', epoch, team: 0, slot: 23, item, x: 100, y: 100 });
  assert.ok(host.room.spawnAt > 0);
  assert.equal(host.room.players[0].gold, 500 - 2 * tower.cost + 40);
  assert.equal(host.messages.filter(m => m.type === 'defense').flatMap(m => m.shots).filter(s => s.bounty).length, 2);
}

try {
  const host = await open();
  host.send({ type: 'create', game: 'TOWER_DEFENSE' });
  await host.wait(c => c.room?.game === 'TOWER_DEFENSE');
  const guest = await join(host);
  guest.send({ type: 'team', team: 5 });
  await host.wait(c => c.room.players[1]?.team === 5);
  await rejected(guest, { type: 'shuffle' });
  await rejected(guest, { type: 'start' });
  await rejected(guest, { type: 'start', training: true });
  await rejected(host, { type: 'class', class: 'ACE' });
  await rejected(host, { type: 'skin', skin: 42 });
  host.send({ type: 'class', class: 'AQUARIUS' });
  guest.send({ type: 'class', class: 'AQUARIUS' });
  await guest.wait(c => c.room.players.every(p => p.flyClass === 'AQUARIUS'));
  host.send({ type: 'start' });
  await host.wait(c => c.room.state === 'PLAYING');
  const epoch = host.room.epoch;
  // Fishing charges arrive only when a wave begins.
  assert.ok(host.room.players.every(p => p.charges === 0));
  await rejected(host, { type: 'fishCast', epoch });
  assert.equal(host.room.waveSize, 60);
  assert.equal(host.room.waveEndsAt, 0);
  assert.ok(host.room.areas.every(a => !('waveGold' in a)));
  assert.equal(host.room.rules.interestTicks, 900);
  assert.equal(host.room.rules.interestPercent, 2);
  assert.ok(host.room.players.every(p => p.gold === 500 && p.interest === 10));
  const { cells, paths } = host.room.rules;
  assert.equal(cells.length, 288);
  assert.equal(paths.length, 2);
  const [path, right] = paths;
  // Keep the first neutral enemy closest until the second direct hit.
  const cell = cells.findIndex(p => p.y > path[0].y + 300 && Math.hypot(p.x - path[0].x, p.y - path[0].y) < 390);
  const build = { type: 'build', tower: 'WATER_BASIC', team: 0, cell, epoch };
  await rejected(host, { ...build, tower: 'FIRE_BASIC' });
  host.send(build);
  const rightCell = cells.findIndex(p => p.y === cells[cell].y && p.x - right[0].x === path[0].x - cells[cell].x);
  guest.send({ ...build, team: 5, cell: rightCell });
  await guest.wait(c => c.room.players.every(p => p.gold === 325 && p.interest === 6.5));
  await rejected(host, { ...build, cell: .1 });
  await rejected(guest, { ...build, cell: 1 });
  const spectator = await join(host);
  assert.deepEqual(spectator.room.players.map(p => p.flyClass), ['AQUARIUS', 'AQUARIUS', 'VOLT']);
  await rejected(host, { type: 'class', class: 'AQUARIUS' });
  await rejected(spectator, { type: 'class', class: 'CRYO' });
  assert.equal(spectator.room.players.at(-1).team, -1);
  assert.equal(spectator.room.frame.actors.length, 2);
  assert.equal(spectator.room.areas[5].towers.length, 1);
  await rejected(spectator, { ...build, cell: 2 });
  await rejected(spectator, { type: 'team', team: 1 });
  await rejected(host, { type: 'shuffle' });
  const heard = (client, text) => client.messages.some(m => m.type === 'chat' && m.text === text);
  host.send({ type: 'chat', epoch, scope: 'TEAM', text: 'team only' });
  await host.wait(c => heard(c, 'team only'));
  spectator.send({ type: 'chat', epoch, scope: 'ALL', text: 'to everyone' });
  await Promise.all([host, guest, spectator].map(c => c.wait(v => heard(v, 'to everyone'))));
  assert.ok(!heard(guest, 'team only') && !heard(spectator, 'team only'));
  await rejected(spectator, { type: 'chat', epoch, scope: 'TEAM', text: 'no team' });
  const camera = new DefenseCamera(host.room.rules, host.room.areas.length, 0);
  camera.update({ width: 1600, height: 900 }, .016);
  const movement = new DefenseMovement(camera, 0, epoch, order => host.send(order));
  const startX = host.room.frame.actors[0].x;
  movement.press(1, { x: 320, y: 480 }, 0);
  await spectator.wait(c => c.messages.some(m => m.type === 'defense' && m.actors[0].x < startX));
  const target = { x: (1200 - camera.left) * camera.scale, y: (600 - camera.top) * camera.scale };
  movement.update(target, 100);
  movement.release(target);
  await spectator.wait(c => c.messages.some(m => m.type === 'defense' && Math.abs(m.actors[0].x - 1200) < .01 && Math.abs(m.actors[0].y - 600) < .01));
  await spectator.wait(c => c.messages.some(m => m.type === 'defense' && m.shots.length));
  const { shots } = spectator.messages.find(m => m.type === 'defense' && m.shots.length);
  assert.deepEqual(shots.map(s => [s.team, s.cell, s.target, s.x]),
    [[0, cell, 0, path[0].x], [5, rightCell, 1, right[0].x]]);
  assert.ok(shots.every(s => s.y > path[0].y));
  assert.equal(spectator.room.frame.enemies[0].y, path[0].y);
  assert.deepEqual(spectator.room.frame.enemies.map(e => [e.team, e.route, e.x]),
    [[0, 0, path[0].x], [0, 1, right[0].x], [5, 0, path[0].x], [5, 1, right[0].x]]);
  assert.equal(spectator.room.enemy.model, 'ANDREY');
  assert.equal(spectator.room.enemy.element, 'NONE');
  assert.equal(spectator.room.enemy.label, 'Andrey');
  assert.equal(spectator.room.waveEndsAt, 0);
  assert.equal(spectator.room.waveEndsAt, host.room.waveEndsAt);
  assert.ok(spectator.room.frame.enemies.every(e => e.wave === 1));
  assert.deepEqual(spectator.room.enemyTypes[1], spectator.room.enemy);
  assert.equal(spectator.room.enemy.hp, 75);
  assert.deepEqual(spectator.room.players.map(p => p.charges), [3, 3, 0]);
  assert.equal(spectator.room.fishGold, 20);
  await rejected(spectator, { type: 'fishCast', epoch });
  host.send({ type: 'fishCast', epoch });
  const offer = await host.wait(c => c.messages.find(m => m.type === 'fishing'));
  assert.equal(offer.speeds.length * offer.segmentMs, 4000);
  // Striking before the bite scares the fish away and still spends the charge.
  host.send({ type: 'fishHook', attempt: offer.attempt, elapsed: -1 });
  const miss = await host.wait(c => c.messages.find(m => m.type === 'fishingResult'));
  assert.deepEqual([miss.attempt, miss.caught, miss.gold], [offer.attempt, false, 0]);
  await rejected(host, { type: 'fishHook', attempt: offer.attempt, elapsed: 0 });
  await spectator.wait(c => c.room.players[0].charges === 2);
  assert.equal(spectator.messages.find(m => m.type === 'defense' && m.shots.length).enemies[0].hp, 40);
  const flood = await spectator.wait(c => c.messages.find(m => m.type === 'defense' && m.shots.some(s => s.floodRadius)));
  assert.equal(flood.enemies[0].hp, 22.5);
  assert.equal(flood.shots[0].tick, shots[0].tick + 30);
  assert.equal(flood.shots[0].y, shots[0].y);
  await spectator.wait(c => c.room.players.slice(0, 2).every(p => p.gold === 327));
  assert.equal(spectator.room.areas[0].kills, 1);
  assert.equal(spectator.room.areas[5].kills, 1);
  assert.deepEqual(spectator.room.frame.shots, []);
  await spectator.wait(c => c.messages.some(m => m.type === 'defense' && m.shots.some(s => s.bounty)));
  const paid = spectator.messages.filter(m => m.type === 'defense').flatMap(m => m.shots).filter(s => s.bounty);
  assert.deepEqual(paid.map(s => [s.team, s.target, s.bounty]), [[0, 0, 2], [5, 1, 2]]);
  await spectator.wait(c => c.messages.some(m => m.type === 'defense' && m.enemies.some(e => e.id === 3)));
  const next = spectator.messages.find(m => m.type === 'defense' && m.enemies.some(e => e.id === 3));
  assert.deepEqual(next.enemies.filter(e => e.team === 0).map(e => e.id), [1, 2, 3]);
  const originalId = host.id;
  await host.close();
  await guest.wait(c => c.room.host === guest.id && c.room.players[0].online === false);
  assert.equal(guest.room.areas[0].towers[0].owner, originalId);
  assert.ok(guest.room.areas[0].hp > 0);
  await spectator.wait(c => c.room.frame.tick >= c.room.rules.interestTicks, 15000);
  assert.equal(spectator.room.players[2].interest, 0);
  for (const player of spectator.room.players.slice(0, 2)) {
    const balance = 325 + 2 * spectator.room.areas[player.team].kills;
    assert.equal(player.gold, Math.floor(balance * 1.02));
    assert.ok(Math.abs(player.interest - balance * 1.02 * .02) < 1e-8);
  }
  assert.equal(host.frames, 0);
  host.room = null;
  host.messages = [];
  await host.open();
  host.send({ type: 'join', code: guest.room.code });
  await host.wait(c => c.room);
  assert.equal(host.id, originalId);
  assert.equal(host.room.host, guest.id);
  assert.equal(host.room.epoch, epoch);
  assert.equal(host.room.players.length, 3);
  const restored = host.room.players[0];
  assert.equal(restored.online, true);
  assert.equal(restored.team, 0);
  assert.equal(restored.flyClass, 'AQUARIUS');
  assert.ok(restored.gold >= spectator.room.players[0].gold);
  assert.equal(restored.charges, 2);
  assert.equal(host.room.frame.actors[0].x, 1200);
  host.send({ type: 'move', epoch, seq: 1, x: 1300, y: 600 });
  await host.wait(c => c.messages.some(m => m.type === 'defense' && m.actors[0].x > 1200));
  host.send({ type: 'sellTower', team: 0, cell, level: 1, epoch });
  await guest.wait(c => c.room.areas[0].towers.length === 0);
  await host.close();
  await guest.wait(c => !c.room.players[0].online);
  await rejected(spectator, { type: 'pause', epoch, paused: true });
  guest.send({ type: 'pause', epoch, paused: true });
  await spectator.wait(c => c.room.paused);
  const pausedTick = spectator.room.frame.tick, received = spectator.messages.length;
  await new Promise(resolve => setTimeout(resolve, 300));
  assert.ok(!spectator.messages.slice(received).some(m => m.type === 'defense'));
  await rejected(guest, { type: 'fishCast', epoch });
  guest.send({ type: 'pause', epoch, paused: false });
  await spectator.wait(c => !('paused' in c.room) && c.messages.some(m => m.type === 'defense' && m.tick > pausedTick && m.tick <= pausedTick + 3));
  guest.send({ type: 'surrender' });
  await spectator.wait(c => c.room.state === 'DEFEAT');
  const matchResults = spectator.room.matchResults;
  assert.deepEqual(matchResults.map(p => p.id), [originalId, guest.id]);
  assert.ok(matchResults.every(p => p.damageDealt > 0 && p.goldEarned > 0 && p.catches === 0 && p.fishingChances === 3));
  spectator.send({ type: 'class', class: 'AQUARIUS' });
  await guest.wait(c => c.room.state === 'DEFEAT' && c.room.players.find(p => p.id === spectator.id)?.flyClass === 'AQUARIUS');
  assert.deepEqual(guest.room.matchResults, matchResults);
  guest.send({ type: 'start' });
  await spectator.wait(c => c.room.epoch > epoch);
  assert.ok(!('matchResults' in spectator.room));
  assert.equal(spectator.room.areas[0].kills, 0);
  assert.ok(spectator.room.players.every(p => p.gold === 500));
  assert.equal(spectator.room.frame.actors.length, 2);
  assert.equal(spectator.room.players[1].team, 0);
  assert.equal(spectator.room.players[1].flyClass, 'AQUARIUS');
  assert.ok(spectator.room.areas.every(a => !a.towers.length));
  guest.send({ type: 'surrender' });
  guest.send({ type: 'lobby' });
  await guest.wait(c => c.room.state === 'LOBBY');
  for (let size = 3; size <= 12; size++) {
    await join(guest);
    if (size !== 6 && size !== 7) continue;
    await guest.wait(c => c.room.players.length === size);
    const before = guest.room;
    guest.send({ type: 'shuffle' });
    await guest.wait(c => c.room !== before);
    await spectator.wait(c => JSON.stringify(c.room.players) === JSON.stringify(guest.room.players));
    const teams = spectator.room.players.map(p => p.team).sort();
    assert.deepEqual(teams, Array.from({ length: size }, (_, i) => Math.floor(i / 2)));
  }
  await guest.wait(c => c.room.players.length === 12);
  await rejected(await open(), { type: 'join', code: guest.room.code });
  guest.send({ type: 'start', training: true });
  await spectator.wait(c => c.room.state === 'PLAYING' && c.room.training);
  assert.ok(spectator.room.players.every(p => p.gold === 100_000 && p.interest === 1_500));
  await rejected(guest, { type: 'start', training: true });
  guest.send({ type: 'surrender' });
  await spectator.wait(c => c.room.state === 'DEFEAT');
  guest.send({ type: 'start' });
  await spectator.wait(c => c.room.state === 'PLAYING' && !c.room.training && c.room.frame.actors.length === 12);
  assert.equal(spectator.room.areas.filter(a => a.hp > 0).length, 6);
  assert.ok(spectator.room.players.every(p => p.gold === 250 && p.interest === 5));
  const team = spectator.room.players.find(p => p.id === guest.id).team;
  guest.send({ ...build, team, epoch: spectator.room.epoch });
  await spectator.wait(c => c.room.areas[team].kills === 1);
  for (const p of spectator.room.players) {
    const spent = p.id === guest.id ? 175 : 0;
    assert.equal(p.gold, 250 - spent + (p.team === team ? 1 : 0));
  }
  await spectator.wait(c => c.messages.some(m => m.type === 'defense' && m.epoch === c.room.epoch
    && m.shots.some(s => s.team === team && s.bounty === 1)));
  if (process.env.GAME_TEST_AUTH_URL) await checkTowerBalance();
  console.log('Tower Defense room, shuffle, movement, construction, fishing, spectating, reconnect, host migration, restart and capacity passed');
} finally {
  await Promise.all(clients.map(c => c.close()));
}
