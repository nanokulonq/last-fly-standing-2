import { Application, Container } from 'pixi.js';
import { loadGameAssets } from '../src/GameAssets';
import { defaultSettings } from '../src/generated/settings.mjs';
import { world, type Actor, type Room } from '../src/store';
import { idleKit, BrunoPhase, FightPhase } from '../src/protocol.mjs';
import { SymbiotePassiveVfx } from '../src/SymbiotePassiveVfx';
import { flyTextures, Fly } from '../src/Fly';
import type { ViewFrame } from '../src/views/types';

const assets = await loadGameAssets();
const app = new Application(); await app.init({ width: 1100, height: 650, preference: 'webgl', background: '#332638', antialias: true });
document.getElementById('canvas')!.append(app.canvas);
const boss = assets.encounters[0].create(), effects = new SymbiotePassiveVfx();
const body = new Container(), visual = new Fly(await flyTextures(), 4); body.addChild(visual); body.position.set(260, 440);
app.stage.addChild(effects.layer, boss.body, boss.afterActors, body, boss.overlay, effects.overlay);
const actors = new Map([[1, { body, visual }]]);
const room = { epoch: 1, encounter: 'TIMUR', state: 'PLAYING', players: [], bossMaxHp: 150, brunoMaxHp: 100, settings: defaultSettings } as unknown as Room;
const frame: ViewFrame = { room, world, actors, now: 0, dt: 1 / 60, elapsed: 1 / 60, alpha: 1, extrapolate: 0, flightExtrapolation: 0, displayMotion: 0,
  bossX: 550, bossY: 300, living: true, cinematic: false, clearingCombat: false };
world.bossX = world.previousBossX = 550; world.bossY = world.previousBossY = 300; world.bossHp = 150;
world.actors = [{ id: 1, hp: 5, kit: { ...idleKit(), kind: 4 } }] as Actor[];
world.bruno = { ...world.bruno, phase: BrunoPhase.cooldown, hp: 100, x: 810, y: 300 }; world.previousBruno = { ...world.bruno };
world.fightPhase = FightPhase.final; world.frost.timur.stacks = world.frost.bruno.stacks = 0;
const state: typeof world.parasites[number] = { id: 1, until: 0, x: 280, y: 430, endX: 520, endY: 310, growth: 0, charged: 0, boss: 0, spores: [] };
world.parasites = [state];
let mode = 'leech', time = 0, started = 0;
document.getElementById('leech')!.onclick = () => { mode = 'leech'; state.charged = 0; state.spores = []; };
document.getElementById('insatiable')!.onclick = () => { mode = 'insatiable'; started = time; };
document.getElementById('charge')!.onclick = () => { mode = 'colony'; state.charged = 1; state.spores = []; };
document.getElementById('spores')!.onclick = () => {
  mode = 'colony'; state.charged = 0;
  state.spores = [{ boss: 0, until: world.motionTick + 300, x: 550, y: 300, rx: 53, ry: 105 }, { boss: 1, until: world.motionTick + 300, x: 810, y: 300, rx: 65, ry: 95 }];
};
document.getElementById('reset')!.onclick = () => { mode = 'none'; state.charged = 0; state.spores = []; effects.reset(); };
app.ticker.add(t => {
  const dt = Math.min(t.deltaMS, 50) / 1000; time += dt; world.tick = world.motionTick = Math.floor(time * 60);
  frame.displayMotion = time * 60; frame.dt = frame.elapsed = dt; frame.now = time * 1000;
  state.until = mode === 'leech' || mode === 'insatiable' ? world.motionTick + 3 : 0;
  state.growth = mode === 'insatiable' ? Math.min(1, (time - started) / 10) : 0;
  visual.update(dt, Math.atan2(-140, 290), false); boss.update(frame); effects.update(frame);
  document.getElementById('result')!.textContent = `Mode: ${mode}. Damage/healing bonus: +${Math.round(state.growth * 100)}%. Charged: ${state.charged}. Attached spores: ${state.spores.filter(s => s.until > world.motionTick).length}.`;
});
window.addEventListener('pagehide', () => { effects.reset(); app.destroy(true, { children: true, texture: false }); }, { once: true });
