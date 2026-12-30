import { Application } from 'pixi.js';
import { loadDefenseArt } from '../src/DefenseArt';
import { DefenseView } from '../src/DefenseView';
import { itemName } from '../src/DefenseItems';
import { itemArt, receiveDefense, receiveFrame, rewards, type DefenseFrame, type DefenseRoom } from '../src/defense';

// A looping eight-second scene with every boss reward that changes the map.
const icons = document.querySelector('#icons')!;
for (const item of rewards) {
  const figure = icons.appendChild(document.createElement('figure'));
  figure.appendChild(document.createElement('img')).src = itemArt(item);
  figure.append(itemName(item));
}
const app = new Application();
await app.init({ width: 1400, height: 1123, antialias: true });
document.body.appendChild(app.canvas);
const art = await loadDefenseArt();
const tier = { cost: 175, range: 360, damage: 10, burnRadius: 180, burnDamage: 3, attacksPerSecond: 3.2 };
const frame: DefenseFrame = { epoch: 1, tick: 0, actors: [], enemies: [], shots: [] };
const cells = [{ x: 1300, y: 1000 }, { x: 1300, y: 1500 }, { x: 2600, y: 1500 }];
const left = [{ x: 994, y: 274 }, { x: 994, y: 876 }, { x: 501, y: 876 }];
const area: DefenseRoom['areas'][number] = { hp: 5, tapes: 0, mercenaryOpen: true, kills: 0, waveSize: 6, towers: [] };
const player = { id: 1, name: 'Fly', online: true, team: 0, gold: 0, interest: 0, flyClass: 'VOLT', charges: 0, orbPurchases: 0,
  unlocked: [], summoned: [], inventory: ['PLATING', 'ROADMAP', 'LOGIC'], interestStart: 0, interestTicks: 900,
  interestPercent: 2, discount: 0 } satisfies DefenseRoom['players'][number];
const room = {
  music: null, host: 1, enemy: null, code: 'DEMO', state: 'PLAYING', epoch: 1, training: false, bossWave: false,
  wave: 1, waveSize: 6, spawnAt: 0, waveEndsAt: 0, fishGold: 20, frame, players: [player], areas: [area],
  rules: { columns: 1, width: 3920, height: 3144, goalHp: 100, interestTicks: 900, interestPercent: 2, tile: 240, teamSize: 2, steleLimit: 3,
    strongAgainst: { FIRE: 'FROST', FROST: 'ELECTRIC', ELECTRIC: 'WATER', WATER: 'FIRE' },
    balance: { fire: [tier], items: { injectionMultiplier: 4 }, mintPool: { intervalSeconds: .5, durationSeconds: 10 } },
    paths: [left, left.map(p => ({ x: 3917 - p.x, y: p.y }))], cells,
    towers: [{ id: 'FIRE_BASIC', label: 'Fire fly', element: 'FIRE', cost: 175, range: 360, damage: 10, reloadTicks: 18.75 }] },
  enemyTypes: { 1: { model: 'ANDREY', label: 'Andrey', element: 'NONE', hp: 75 } },
} as unknown as DefenseRoom;
receiveDefense(room);
const view = new DefenseView(room, art);
app.stage.addChild(view.root);
view.root.scale.set(1400 / 3920);
// Append ?tick=130 to hold one frame.
const held = Number(new URLSearchParams(location.search).get('tick') ?? NaN);
let last = -1;
app.ticker.add(clock => {
  const tick = held >= 0 ? held : Math.floor(app.ticker.lastTime * .06 / 3) * 3;
  if (tick !== last) {
    const phase = tick % 480, start = tick - phase;
    const scared = phase >= 120 && phase < 300;
    const walked = phase < 120 ? phase * 2 : phase < 300 ? 480 - phase * 2 : phase * 2 - 720;
    const enemies = [0, 1, 2].map(id => ({ team: 0, id, wave: 1, route: 0, hp: 60, x: 994, y: 420 + walked - id * 80, scared }));
    const hp = 10 - Math.floor(phase / 40);
    room.areas = [{ ...area, lockUntil: start + 240, smokeUntil: start + 470,
      walls: hp > 0 ? [{ id: start, owner: 1, x: 1958, y: 1500, hp, maxHp: 10 }] : [],
      casts: phase >= 120 && phase < 166 ? [{ item: 'GEYSERBEAM', owner: 1, fromX: 1500, fromY: 900, x: 994, y: 600,
        radius: 360, start: start + 120, impact: start + 121, until: start + 166 }] : [],
      towers: [{ cell: 0, type: 'FIRE_BASIC', level: 1, owner: 1, refund: 1, logicUntil: start + 480 },
        { cell: phase < 240 ? 1 : 2, type: 'FIRE_BASIC', level: 1, owner: 1, refund: 1, movedAt: phase < 240 ? start : start + 240 }] }];
    receiveFrame({ ...frame, tick, actors: [{ id: 1, x: 1500, y: 900 }], enemies,
      shots: phase % 30 ? [] : [{ team: 0, cell: 0, target: 0, x: 994, y: enemies[0].y, tick, logic: phase % 60 ? 4 : 0 }] });
    last = tick;
  }
  view.draw(room, 1, 0, 0, 3920, 3144, null, -1, clock.deltaMS / 1000, null);
});
