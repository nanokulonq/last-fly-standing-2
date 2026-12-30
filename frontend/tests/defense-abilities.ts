import { Application } from 'pixi.js';
import { loadDefenseArt } from '../src/DefenseArt';
import { DefenseView } from '../src/DefenseView';
import { contracts, receiveDefense, receiveFrame, type DefenseRoom, type DefenseFrame } from '../src/defense';

const app = new Application();
const query = new URLSearchParams(location.search);
const zhabych = query.has('zhabych');
const yura = query.has('yura');
await app.init({ width: 1080, height: zhabych || yura ? 690 : 1260, antialias: true });
document.body.appendChild(app.canvas);
const art = await loadDefenseArt();
const models = ['KIRILL', 'VLAD', 'GOTH', 'ALEXANDER', 'MENTOR', 'TIMUR', 'YARIK', 'NIKON', 'ARTHUR'] as const;
const frame: DefenseFrame = { epoch: 1, tick: 0, actors: [], enemies: [], shots: [] };
const boss = { speed: 90, damage: 5, hpMultiplier: 12 };
const room: DefenseRoom = {
  music: null, host: 0, enemy: null,
  code: 'DEMO', state: 'PLAYING', epoch: 1, training: false, bossWave: false, wave: 6, waveSize: 6, spawnAt: 0, waveEndsAt: 0, fishGold: 20, frame,
  players: [], areas: [{ hp: 100, tapes: 0, mercenaryOpen: true, kills: 0, waveSize: 6, towers: [
    { cell: 0, type: 'FIRE_BASIC', level: 1, owner: 1, refund: 140 },
  ] }],
  rules: { columns: 1, width: 3920, height: 3144, goalHp: 100, interestTicks: 900, interestPercent: 2, tile: 240, teamSize: 2, steleLimit: 3,
    strongAgainst: { FIRE: 'FROST', FROST: 'ELECTRIC', ELECTRIC: 'WATER', WATER: 'FIRE' },
    balance: { mercenaries: Object.fromEntries(contracts.map(id => [id, { speed: 200, hpMultiplier: 3 }])) as DefenseRoom['rules']['balance']['mercenaries'],
      enemyHp: 75, enemyHpMultiplier: 1, enemyGold: 2, interestSeconds: 15, burnSeconds: 1, floodPercent: 0, bouncePercent: 0,
      orbCosts: [100, 200, 300, 400, 500], armorPercent: 1, elementals: { FIRE: boss, ELECTRIC: boss, WATER: boss, FROST: boss, PHYSICAL: boss, NEUTRAL: boss },
      mentorSkills: { hits: 3, resistancePercent: 15, capPercent: 60, resistanceSeconds: 10,
        pulseRadius: 240, disableSeconds: 1, cooldownSeconds: 5, jumpTiles: 3, revivePercent: 15 },
      fire: [{ cost: 175, range: 360, damage: 10, burnRadius: 180, burnDamage: 3, attacksPerSecond: 3.2 }],
      neutral: [], physical: [], synthesizer: [],
      engineerSkills: { napalmPercent: [2, 4, 6, 8], napalmMaxStacks: 20, napalmSeconds: 5, pushDistance: 80 },
      alchemyGold: { neutral: [], crucible: [], statue: [], electrolysis: [], mint: [] },
      triple: { INSTABILITY: [], CYCLONE: [], GEYSER: [], ION: [] },
      items: { honeyCooldown: 30, honeyDuration: 10, honeyRadius: 360, honeySpeed: 1400, honeySlow: 60,
        honeyVulnerability: 25, coinMultiplier: 2, medalSeconds: .5, medalCap: 5, rodChance: 50, torpedoCooldown: 30,
        torpedoRadius: 320, torpedoSpeed: 1200, torpedoDamage: 15, injectionCooldown: 45, injectionDuration: 15,
        injectionMultiplier: 4, discount: 15,
        logicCooldown: 20, logicDuration: 15, logicMultiplier: 4, logicChance: 50, keycloakCooldown: 20, keycloakDuration: 4,
        steleCooldown: 90, steleHp: 10, roadmapHp: 5, roadmapMultiplier: 2, exchangeDuration: 3, platingInterval: 10,
        platingHp: 1, cigarCooldown: 40, cigarDuration: 10, cigarSlow: 30, wrenchCooldown: 15, geyserbeamCooldown: 50,
        geyserbeamDuration: 5, geyserbeamRadius: 360 },
      mintPool: { intervalSeconds: .5, durationSeconds: 10 },
      tripleSkills: { cycloneMaxRate: 6, ionBonusPercent: 25, ionMaxStacks: 6, ionPulseTicks: 30 },
      dual: { CRUCIBLE: [], STATUE: [], ELECTROLYSIS: [], ACID: [], MINT: [],
        FLAMETHROWER: [], CRYOCANNON: [], HYDROCANNON: [], RAILGUN: [], THERMAL: [], SUPERCONDUCTOR: [], TIDE: [], PLASMA: [], STORM: [], STEAM: [] },
      water: [], electric: [], frost: [] },
    paths: [[{ x: 990, y: 274 }, { x: 990, y: 876 }, { x: 500, y: 876 }]], cells: [{ x: 2300, y: 2180 }],
    towers: [{ id: 'FIRE_BASIC', label: 'Fire fly', element: 'FIRE', cost: 175, range: 360, damage: 10, reloadTicks: 18.75 }] },
  enemyTypes: Object.fromEntries(models.map((model, i) => [i + 1,
    { model, label: model, element: model === 'YARIK' ? 'ELECTRIC' : 'NONE', hp: model === 'TIMUR' ? 150 : 75 }])),
};
if (yura) {
  document.querySelector<HTMLButtonElement>('#pulse')!.hidden = true;
  room.enemyTypes[1] = { model: 'YURA', label: 'Nerdy Yura', element: 'NONE', hp: 100 };
} else if (zhabych) {
  document.querySelector<HTMLButtonElement>('#pulse')!.hidden = true;
  room.enemyTypes[1] = { model: 'NSVI_ZHABYCH', label: 'NSVI Zhabych', element: 'NONE', hp: 750 };
  room.rules.cells = [{ x: 1780, y: 1570 }, { x: 2140, y: 1570 }];
  room.areas[0].towers.push({ ...room.areas[0].towers[0], cell: 1 });
}
receiveDefense(room);
const view = new DefenseView(room, art);
app.stage.addChild(view.root);
view.root.position.set(-1420, -1040);
const left = document.querySelector<HTMLInputElement>('#left')!;
let last = -1;
let replay = false;
document.querySelector('#pulse')!.addEventListener('click', () => { replay = true; });
app.ticker.add(clock => {
  const tick = query.has('tick') ? Number(query.get('tick')) : Math.floor(app.ticker.lastTime * .06 / 3) * 3;
  const phase = tick % 360, start = tick - phase;
  if (tick !== last) {
    const enemies: DefenseFrame['enemies'] = [];
    const shots: DefenseFrame['shots'] = [];
    if (yura) {
      const dir = left.checked ? -1 : 1;
      const actor = { team: 0, route: 0, wave: 1, hp: 100 };
      for (const side of [1, -1]) {
        enemies.push({ ...actor, id: 2 + side, x: 1960 + side * dir * (phase - 180) * 2, y: 1260 + side * 85 });
      }
      const age = phase - 120;
      for (const id of [4, 5]) {
        const stop = id === 4 ? 78 : 66;
        const dashUntil = age >= 0 && age < stop ? start + 198 : undefined;
        const stunned = id === 5 && age >= stop && age < stop + 30;
        const travel = Math.min(0, age) * 2 + Math.max(0, Math.min(age, stop) - 60) * 1200 / 18;
        const resume = Math.max(0, age - stop - (id === 5 ? 30 : 0));
        enemies.push({ ...actor, id, x: 1960 + dir * (travel - 240 + resume * 2), y: id === 4 ? 1500 : 1660,
          hp: age < 0 ? 100 : 25, invulnerable: !!dashUntil, dashUntil, stunned });
      }
    } else if (zhabych) {
      const age = tick % 720, beamAt = tick - age + 300;
      const dir = left.checked ? -1 : 1;
      const actor = { team: 0, route: 0, wave: 1, id: 1, x: 1960 + dir * (age - 360), y: 1250, hp: 750 };
      enemies.push(actor);
      if (age < 180) enemies.push({ ...actor, id: 2, x: actor.x + dir * age * 3, y: actor.y + age * .65,
        ghostUntil: tick - age + 180, invulnerable: true });
      for (const tower of room.areas[0].towers) {
        tower.beamAt = age < 660 ? beamAt : undefined;
        tower.disabledUntil = age >= 300 ? beamAt + 360 : undefined;
      }
    } else for (const [id, model] of models.entries()) {
      const x = 1600 + id % 3 * 360, y = id < 3 ? 1190 : 1480;
      const e: typeof enemies[number] = { team: 0, route: 0, wave: id + 1, id, x, y, hp: id === 5 ? 150 : 75 };
      if (model === 'NIKON') {
        const cycle = tick % 600;
        const stacks = cycle < 180 ? 0 : cycle < 300 ? 1 : 2;
        room.areas[0].towers[0].weakness = stacks ? {
          stacks, factor: .8 ** stacks, until: tick - cycle + (stacks === 1 ? 480 : 600),
        } : undefined;
        if (cycle >= 300) continue;
        e.x = 1890 + (left.checked ? -1 : 1) * (cycle - 150);
        e.y = 2180;
        if (cycle < 180) enemies.push({ ...e, id: 20, x: e.x + (left.checked ? -185 : 185) });
      }
      if (model === 'YARIK') {
        const cycle = tick % 600;
        e.driving = cycle >= 210 && cycle < 390;
        const distance = cycle + Math.min(180, Math.max(0, cycle - 210));
        e.x = 1960 + (left.checked ? -1 : 1) * (distance - 390);
        e.y = 1970;
      }
      if (model === 'ARTHUR') {
        e.x = 1960 + (left.checked ? -1 : 1) * (phase - 180) * 2;
        e.y = 1740;
        if (phase >= 180) {
          for (let i = 1; i <= 3; i++) enemies.push({ ...e, id: id + i, small: true,
            x: e.x + (i - 2) * 34, y: e.y + (i === 2 ? -46 : 32), hp: i === 1 ? 18.75 : 37.5 });
          continue;
        }
      }
      if (model === 'KIRILL' && phase >= 60) {
        e.reviveAt = start + 240;
        if (phase < 240) e.hp = 0;
      }
      if (model === 'VLAD') e.invulnerable = phase < 180;
      if (model === 'GOTH') e.hp = 35 + phase * .0875;
      if (model === 'ALEXANDER') {
        if (phase % 120 < 60) e.rewind = { x: x + 120, y, tick: tick - phase % 120 };
        else e.x += 120;
      }
      if (model === 'MENTOR' && (replay || phase % 120 >= 60)) {
        if (replay || last < tick - phase % 120 + 60) shots.push({ x, y, cell: -1, target: id, team: 0, healRadius: room.rules.tile, tick });
        replay = false;
        continue;
      }
      if (model === 'KIRILL') e.x += (left.checked ? -1 : 1) * (Math.max(0, phase - 240) + Math.min(60, phase) - 90);
      enemies.push(e);
    }
    receiveFrame({ ...frame, enemies, shots, tick });
    last = tick;
  }
  view.draw(room, 0, 1420, 1040, 1080, 1260, null, -1, clock.deltaMS / 1000, null);
});
document.querySelector('#status')!.textContent = yura ? 'Yura / mirrored walk / dash / interrupted dash.' :
  zhabych ? 'NSVI Zhabych / ghost / golden beams.' :
  'Kirill, Vlad, Goth girl / Alexander, Mentor, Timur / Arthur / Yarik / Nikon.';
