import { createRoot } from 'react-dom/client';
import { Arena } from '../src/Arena';
import { defaultSettings } from '../src/generated/settings.mjs';
import { CENTER_X, CENTER_Y } from '../src/arenaGeometry.mjs';
import { BrunoPhase, FightPhase, KirillPhase, idleKit, idleFrost, idleKirillFinale } from '../src/protocol.mjs';
import { arrowState, useGame, world, type Room } from '../src/store';
import '../src/style.css';

const room: Room = { code: 'CAMERA', host: 1, state: 'PLAYING', epoch: 1, elapsed: 0, settings: structuredClone(defaultSettings),
  players: Array.from({ length: 8 }, (_, i) => ({ id: i + 1, name: i ? `Remote ${i}` : 'Local player', inRound: true, class: i ? 'ACE' : 'VOLT' })),
  wave: 1, mode: 'WAVES', selectedBoss: 'TIMUR', matchResults: [], bossMaxHp: 5000, brunoMaxHp: 150, encounter: 'TIMUR' };
useGame.setState({ id: 1, room });
world.bossX = world.previousBossX = CENTER_X; world.bossY = world.previousBossY = CENTER_Y; world.bossHp = 5000;
world.actors = room.players.map((p, i) => ({ ...p, x: CENTER_X + Math.cos(i * Math.PI / 4) * 400,
  y: CENTER_Y + Math.sin(i * Math.PI / 4) * 400, hp: 10, angle: Math.PI, seq: 0, tongueHitTick: -100,
  stamina: 200, dashUntil: 0, invulnerableUntil: 0, dashX: 0, dashY: 0, forcedUntil: 0, forcedVx: 0, forcedVy: 0, kit: { ...idleKit(), kind: i ? 0 : 3 } }));
world.previous = world.actors;
let scene = '', sceneAt = 0;
let watching = '';
let pull: { x: number; y: number; started: number } | undefined;
function place(x: number, y: number) {
  watching = ''; room.state = 'PLAYING'; world.bossHp = 5000; world.mentor = null; world.bruno.hp = 0;
  pull = undefined; world.actors[0].forcedUntil = world.actors[0].forcedVx = world.actors[0].forcedVy = 0;
  scene = ''; world.bruno.phase = BrunoPhase.dormant; world.fightPhase = FightPhase.opening; world.kirill = null;
  room.encounter = 'TIMUR'; room.epoch++; world.actors[0].x = x; world.actors[0].y = y; world.actors[0].hp = 10;
  world.previous = structuredClone(world.actors);
}
function watch(kind: string) {
  place(20, 20); watching = kind; world.actors[0].hp = 0;
  if (kind === 'bruno' || kind === 'finale') {
    world.bruno.phase = BrunoPhase.cooldown; world.bruno.hp = 150;
    if (kind === 'finale') { world.fightPhase = FightPhase.final; world.bossHp = 0; }
    world.previousBruno = { ...world.bruno };
  }
  if (kind === 'alexander') {
    room.encounter = 'MENTOR'; world.bossHp = 0;
    const eyes = () => ({ phase: 0, time: 0, target: 2, left: 0, right: 0, strikeX: 0, strikeY: 0, locked: 0 });
    world.mentor = { phase: 4, started: world.tick, assistantX: CENTER_X, assistantY: CENTER_Y, assistantHp: 150, assistantMaxHp: 150,
      assistantFacing: 1, flightTime: 0, assistantFrost: idleFrost(), assistantStun: 0, primaryStun: 0, mentorEyes: eyes(), assistantEyes: eyes(),
      beamPhase: 0, beamAxis: 0, beamTime: 0, facing: 1, walkTime: 0, count: 0, flights: [], removed: [], money: [], planes: { count: 0, flights: [], removed: [] } };
  }
}
function displace(kind: 'blink' | 'pull') {
  scene = ''; room.encounter = 'TIMUR'; world.kirill = null;
  world.bruno.phase = BrunoPhase.dormant; world.fightPhase = FightPhase.opening;
  const player = world.actors[0]; player.hp = 10;
  world.previous = structuredClone(world.actors);
  if (kind === 'blink') {
    pull = undefined; player.forcedUntil = player.forcedVx = player.forcedVy = 0;
    player.x = CENTER_X + (player.x > CENTER_X ? -450 : 450);
    player.y = CENTER_Y + (player.y > CENTER_Y ? -250 : 250);
    player.kit.blinkSerial++;
  } else {
    pull = { x: player.x, y: player.y, started: performance.now() };
    player.forcedVx = (CENTER_X - player.x) / .25; player.forcedVy = (CENTER_Y - player.y) / .25;
    player.forcedUntil = world.motionTick + 15;
  }
  world.tick += 3; world.received = performance.now();
}
function cutscene(kind: string) {
  place(3500, 1800); scene = kind; sceneAt = performance.now();
  world.bruno.time = world.fightTime = 0;
  if (kind === 'kirill') {
    room.encounter = 'KIRILL';
    world.kirill = { phase: KirillPhase.transformation, started: world.tick, embarrassedUntil: 0, bookTick: 0, bookAngle: 0, statuses: new Map(), count: 0, ...idleKirillFinale() };
  } else if (kind === 'absorption') world.fightPhase = FightPhase.absorption;
  else world.bruno.phase = BrunoPhase.intro;
}
function passives(custom = false, active = false) {
  place(CENTER_X, CENTER_Y);
  world.bossY = world.previousBossY = CENTER_Y - 300;
  const balance = room.settings.classes!;
  balance.aceMaxStacks = custom ? 30 : 10;
  balance.voltMaxCharges = custom ? 7 : 10;
  room.players.forEach((p, i) => {
    p.class = i < 4 ? 'ACE' : 'VOLT'; p.name = ['Empty', 'Building', 'Full', 'E active'][i % 4];
    p.upgrades = i === 2 && custom ? { stacks: {}, stats: {}, classes: { aceMaxStacks: 150 }, common: [], rare: [],
      commonPick: '', rarePick: '', ready: false, inertiaSeconds: 1.5, afterburnSpeedPercent: 60, overloadMaxSeconds: 8, focusSeconds: 6, shieldRadius: 85, mistSeconds: 6, freezeSeconds: 5, healingReceivedPercent: 100, pickupRadius: 42, afterburnSeconds: 4, mistRadius: 155, frostSeconds: 1,
      frostDamagePercent: 0, fallenDamagePercent: 0 } : undefined;
    const a = world.actors[i], cap = i < 4 ? i === 2 && custom ? 150 : balance.aceMaxStacks : balance.voltMaxCharges;
    a.x = CENTER_X - 450 + i % 4 * 300; a.y = CENTER_Y + 100 + Math.floor(i / 4) * 320;
    a.hp = 10; a.angle = -Math.PI / 2;
    a.kit = { ...idleKit(), kind: i < 4 ? 0 : 3, stacks: i % 4 === 0 ? 0 : i % 4 === 1 ? 3 : cap,
      eUntil: active || i % 4 === 3 ? world.motionTick + 36000 : 0 };
  });
  useGame.setState({ id: 2, room: { ...room } });
  world.previous = structuredClone(world.actors);
  mount++; render();
}
setInterval(() => {
  world.tick += 3; world.received = performance.now();
  if (watching && room.state === 'PLAYING') {
    const t = performance.now() / 1000, x = CENTER_X + Math.sin(t * .5) * 700, y = CENTER_Y + Math.cos(t * .5) * 400;
    world.previousBossX = world.bossX; world.previousBossY = world.bossY;
    world.previousBruno = { ...world.bruno };
    if (watching === 'bruno' || watching === 'finale') { world.bruno.x = x; world.bruno.y = y; }
    else if (world.mentor) { world.mentor.assistantX = x; world.mentor.assistantY = y; world.mentor.flightTime += .05; }
    else { world.bossX = x; world.bossY = y; }
    world.previous = structuredClone(world.actors);
    world.actors[1].x = x + 250; world.actors[1].y = y + 200;
  }
  if (scene) {
    const age = (performance.now() - sceneAt) / 1000;
    if (scene === 'intro') { world.bruno.time = age; if (age >= 3) { world.bruno.phase = BrunoPhase.approach; scene = ''; } }
    if (scene === 'kirill' && age >= (room.settings.kirill?.transformationDuration ?? 1)) { world.kirill!.phase = KirillPhase.final; scene = ''; }
    if (scene === 'absorption') {
      world.fightTime = age;
      if (age >= 4) { world.fightPhase = FightPhase.revival; world.bruno.phase = BrunoPhase.reviving; world.bruno.time = age - 4; }
      if (age >= 7) { world.fightPhase = FightPhase.final; world.bruno.phase = BrunoPhase.approach; scene = ''; }
    }
  } else world.motionTick += 3;
  if (pull) {
    world.previous = structuredClone(world.actors);
    const t = Math.min(1, (performance.now() - pull.started) / 250), player = world.actors[0];
    player.x = pull.x + (CENTER_X - pull.x) * t; player.y = pull.y + (CENTER_Y - pull.y) * t;
    if (t === 1) { pull = undefined; player.forcedUntil = player.forcedVx = player.forcedVy = 0; }
  }
  // An outside birth must remain hidden in the void at the top-left wall.
  arrowState.set(1, { id: 1, mode: 0, tick: world.motionTick, speed: 0, vx: 0, vy: 0,
    points: Array.from({ length: 18 }, (_, n) => n % 2 ? 200 : -150 - Math.floor(n / 2) * 15) });
}, 50);
const root = createRoot(document.getElementById('root')!); let mount = 0;
function render() { root.render(<div className="app app--match"><main className="match"><div className="arena-frame"><Arena key={mount}/></div>
  <nav aria-label="Camera scenarios" style={{ position: 'absolute', top: 8, left: 8, zIndex: 5, display: 'flex', flexWrap: 'wrap', gap: 6 }}>
    <button onClick={() => place(20, 20)}>Top left</button><button onClick={() => place(3820, 2140)}>Bottom right</button>
    <button onClick={() => place(2320, 1080)}>Eight players</button>
    <button onClick={() => passives()}>Passive meters</button><button onClick={() => passives(true)}>Custom passive caps</button>
    <button onClick={() => passives(true, true)}>Passive E states</button>
    <button onClick={() => displace('blink')}>Volt Blink</button><button onClick={() => displace('pull')}>Tongue pull</button>
    <button onClick={() => cutscene('intro')}>Timur cutscene</button>
    <button onClick={() => cutscene('absorption')}>Absorption and revival</button><button onClick={() => cutscene('kirill')}>Kirill cutscene</button>
    <button onClick={() => { world.actors[0].hp = 0; }}>Death</button><button onClick={() => { useGame.setState({ id: 99 }); }}>Spectator</button>
    <button onClick={() => watch('timur')}>Watch moving Timur</button><button onClick={() => watch('bruno')}>Watch solo Bruno</button>
    <button onClick={() => watch('finale')}>Watch surviving Bruno</button><button onClick={() => watch('alexander')}>Watch surviving Alexander</button>
    <button onClick={() => { world.actors[0].hp = 10; }}>Revive</button>
    <button onClick={() => { room.state = 'DEFEAT'; }}>Results</button>
    <button onClick={() => { useGame.setState({ id: 1 }); place(2320, 1080); }}>Reset</button>
    <button onClick={() => { mount++; render(); }}>Remount</button>
  </nav></main></div>); }
render();
