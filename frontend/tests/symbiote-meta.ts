import { Application, Container } from 'pixi.js';
import { loadGameAssets } from '../src/GameAssets';
import { defaultSettings } from '../src/generated/settings.mjs';
import { world, type Actor, type Room } from '../src/store';
import { idleKit, BrunoPhase, FightPhase } from '../src/protocol.mjs';
import { SymbiotePassiveVfx } from '../src/SymbiotePassiveVfx';
import { CryoSkillVfx } from '../src/CryoSkillVfx';
import { flyTextures, Fly } from '../src/Fly';
import type { ViewFrame } from '../src/views/types';

const assets = await loadGameAssets();
const app = new Application(); await app.init({ width: 1100, height: 650, preference: 'webgl', background: '#332638', antialias: true });
document.getElementById('canvas')!.append(app.canvas);
const boss = assets.encounters[0].create(), effects = new SymbiotePassiveVfx(), ice = new CryoSkillVfx(), impacts = assets.projectiles(app);
const body = new Container(), visual = new Fly(await flyTextures(), 4); body.addChild(visual); body.position.set(260, 440);
app.stage.addChild(effects.layer, ice.layer, boss.body, boss.afterActors, body, boss.overlay, effects.overlay); impacts.mountEffects();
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
world.cryo = [];
document.getElementById('ray')!.onclick = () => { mode = 'ray'; state.charged = 0; state.spores = []; };
const ray = { id: 1, beamUntil: 0, x: 280, y: 430, endX: 520, endY: 310, trails: [] };

document.getElementById('leech')!.onclick = () => { mode = 'leech'; state.charged = 0; state.spores = []; };
document.getElementById('insatiable')!.onclick = () => { mode = 'insatiable'; started = time; };
document.getElementById('charge')!.onclick = () => { mode = 'colony'; state.charged = 1; state.spores = []; };
document.getElementById('spores')!.onclick = () => {
  mode = 'colony'; state.charged = 0;
  state.spores = [{ boss: 0, until: world.motionTick + 300, x: 550, y: 300, rx: 53, ry: 105 }, { boss: 1, until: world.motionTick + 300, x: 810, y: 300, rx: 65, ry: 95 }];
};
document.getElementById('reset')!.onclick = () => { mode = 'none'; state.charged = 0; state.spores = []; effects.reset(); impacts.resetEffects(); };
document.getElementById('ordinary')!.onclick = () => impacts.hit({ id: 1, kind: 5, boss: 0, tick: world.tick, x: 520, y: 310, angle: 0, damage: 2 });
document.getElementById('checks')!.onclick = () => {
  const probe = assets.projectiles(app);
  for (let i = 0; i < 1000; i++) probe.hit({ id: -1, kind: [5, 7, 8][i % 3], boss: 0, tick: 0, x: 550, y: 300, angle: 0, damage: .1 });
  probe.updateEffects(.5, actors);
  const checks: Record<string, boolean> = { noDrainSplats: probe.effects(5).stats.impactAllocated === 0 && probe.effects(8).stats.impactAllocated === 0,
    oneNumberPerBoss: probe.impactStats.active === 1 && probe.impactStats.allocated === 1,
    actualDamageSummed: probe.impactStats.amounts[0] === 100 };
  for (let i = 0; i < 1000; i++) probe.hit({ id: -1, kind: 7, boss: 0, tick: 0, x: 550, y: 300, angle: 0, damage: .1 });
  probe.updateEffects(.25, actors); checks['sameLabelUntilNextWindow'] = probe.impactStats.active === 1 && probe.impactStats.amounts[0] === 100 && probe.impactStats.pending > 99;
  probe.updateEffects(.25, actors); checks['labelReused'] = probe.impactStats.allocated === 1 && probe.impactStats.pending === 0;
  probe.hit({ id: 1, kind: 5, boss: 0, tick: 0, x: 550, y: 300, angle: 0, damage: 2 });
  checks['ordinarySlimeStillSplats'] = probe.effects(5).stats.impacts === 1;
  probe.updateEffects(2, actors); checks['expired'] = probe.impactStats.active === 0 && probe.effects(5).stats.impacts === 0;
  probe.reset(); checks['resetHidesEverything'] = probe.impactStats.active === 0 && probe.impactStats.pending === 0;
  probe.destroy();
  document.getElementById('checks-result')!.textContent = Object.values(checks).every(Boolean) ? `PASS: ${JSON.stringify(checks)}` : `FAIL: ${JSON.stringify(checks)}`;
};
app.ticker.add(t => {
  const dt = Math.min(t.deltaMS, 50) / 1000; time += dt; world.tick = world.motionTick = Math.floor(time * 60);
  frame.displayMotion = time * 60; frame.dt = frame.elapsed = dt; frame.now = time * 1000;
  state.until = mode === 'leech' || mode === 'insatiable' ? world.motionTick + 3 : 0;
  state.growth = mode === 'insatiable' ? Math.min(1, (time - started) / 10) : 0;
  ray.beamUntil = mode === 'ray' ? world.motionTick + 3 : 0; world.cryo = mode === 'ray' ? [ray] : [];
  visual.setKind(mode === 'ray' ? 2 : 4);
  if (Math.floor(time * 10) > Math.floor((time - dt) * 10)) {
    if (mode === 'ray') impacts.hit({ id: -1, kind: 8, boss: 0, tick: world.tick, x: ray.endX, y: ray.endY, angle: 0, damage: .3 }, 0, 550, 300);
    if (state.until) impacts.hit({ id: -1, kind: 5, boss: 0, tick: world.tick, x: state.endX, y: state.endY, angle: 0, damage: .2 * (1 + state.growth) }, 0, 550, 300);
    for (const spore of state.spores) if (spore.until > world.motionTick)
      impacts.hit({ id: -1, kind: 7, boss: spore.boss, tick: world.tick, x: spore.x, y: spore.y, angle: 0, damage: 4 });
  }
  visual.update(dt, Math.atan2(-140, 290), false); boss.update(frame); effects.update(frame); ice.update(frame);
  impacts.updateEffects(dt, actors);
  document.getElementById('result')!.textContent = `Mode: ${mode}. Damage/healing bonus: +${Math.round(state.growth * 100)}%. Charged: ${state.charged}. Attached spores: ${state.spores.filter(s => s.until > world.motionTick).length}.`;
});
window.addEventListener('pagehide', () => { effects.reset(); impacts.destroy(); app.destroy(true, { children: true, texture: false }); }, { once: true });
