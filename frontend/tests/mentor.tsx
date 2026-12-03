import { useState } from 'react';
import { createRoot } from 'react-dom/client';
import { Arena } from '../src/Arena';
import { defaultSettings } from '../src/generated/settings.mjs';
import { idleFrost, idleKit } from '../src/protocol.mjs';
import { mentorPlanes, useGame, world, type MentorFrame, type Room } from '../src/store';
import '../src/style.css';

const eyes = () => ({ phase: 0, time: 0, target: 1, left: Math.PI / 2, right: Math.PI / 2, strikeX: 1920, strikeY: 1450, locked: 1 });
const stage: MentorFrame = {
  phase: 1, started: 1000, assistantX: 180, assistantY: 180, assistantHp: 150, assistantMaxHp: 150, assistantFacing: 1, flightTime: 0,
  assistantFrost: idleFrost(), assistantStun: 0, primaryStun: 0, mentorEyes: eyes(), assistantEyes: eyes(),
  beamPhase: 0, beamAxis: 0, beamTime: 0, facing: 1, walkTime: 0, count: 0, flights: [], removed: [], money: [], planes: { count: 0, flights: [], removed: [] },
};
const room: Room = {
  code: 'MENTOR', host: 1, state: 'PLAYING', epoch: 1, elapsed: 0, wave: 1, mode: 'BOSS', selectedBoss: 'MENTOR', encounter: 'MENTOR',
  settings: structuredClone(defaultSettings), matchResults: [], bossMaxHp: 150, brunoMaxHp: 150,
  players: [{ id: 1, name: 'Target', inRound: true, class: 'ACE' }],
};
world.bossX = world.previousBossX = 1920; world.bossY = world.previousBossY = 1080; world.bossHp = 0;
world.mentor = stage;
world.actors = [{ id: 1, x: 1920, y: 1450, hp: 10, angle: -Math.PI / 2, seq: 0, tongueHitTick: -100,
  stamina: 200, dashUntil: 0, invulnerableUntil: 0, dashX: 0, dashY: 0, forcedUntil: 0, forcedVx: 0, forcedVy: 0, kit: idleKit() }];
world.previous = world.actors;
useGame.setState({ room, id: 99 });
let sceneTime = 0, playing = false;
function sample() {
  world.tick = 1000 + Math.round(sceneTime * 60); world.received = performance.now();
  if (stage.phase === 1) {
    stage.assistantHp = 150;
    let t = Math.max(0, Math.min(1, (sceneTime - 1.5) / 3)); t = t * t * (3 - 2 * t);
    stage.assistantX = 180 + (1700 - 180) * t; stage.assistantY = 180 + 900 * t;
    world.bossHp = 150 * Math.max(0, Math.min(1, (sceneTime - 4.5) / 2));
  } else {
    stage.assistantX = 1700; stage.assistantY = 1080;
    world.bossHp = stage.phase === 3 && sceneTime < 6 ? 0 : 150;
    stage.assistantHp = stage.phase === 3 && sceneTime < 7.5 ? 0 : 150;
  }
  stage.flightTime = sceneTime;
  stage.mentorEyes.phase = stage.assistantEyes.phase = stage.phase === 4 ? 2 : 0;
  stage.mentorEyes.time = stage.assistantEyes.time = sceneTime;
}
setInterval(() => {
  if (playing) sceneTime = (sceneTime + .05) % (stage.phase === 1 ? 9.5 : 9);
  if (stage.phase === 2 || stage.phase === 4) world.motionTick += 3;
  sample();
}, 50);
function Preview() {
  const [revision, update] = useState(0); void revision;
  const select = (phase: number, time = 0) => {
    stage.phase = phase; sceneTime = time; mentorPlanes.clear();
    if (phase === 4) for (let id = 1; id <= 8; id++) mentorPlanes.set(id, { id, tick: world.motionTick, x: 1700, y: 1080, vx: Math.cos(id) * 100, vy: Math.sin(id) * 100, target: 0, angle: id });
    sample(); update(v => v + 1);
  };
  return <main className="match"><div className="arena-frame"><Arena spectator/>
    <div style={{ position: 'fixed', left: 16, top: 16, zIndex: 20, display: 'flex', flexWrap: 'wrap', gap: 8 }}>
      <button onClick={() => select(1)}>Arrival</button><button onClick={() => select(1, 5.5)}>Life transfer</button>
      <button onClick={() => select(2)}>Duo</button><button onClick={() => select(3, .7)}>Ghosts</button>
      <button onClick={() => select(3, 6.7)}>Timur spirit</button><button onClick={() => select(4)}>Final lasers</button>
      <button onClick={() => { playing = !playing; update(v => v + 1); }}>{playing ? 'Pause' : 'Play'}</button>
      <label>Scene time <input type="range" min="0" max="9.4" step="0.1" defaultValue="0" onChange={event => { sceneTime = Number(event.target.value); sample(); }}/></label>
    </div>
  </div></main>;
}
sample(); createRoot(document.getElementById('root')!).render(<Preview/>);
