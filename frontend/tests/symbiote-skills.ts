import { Application, Container } from 'pixi.js';
import { loadGameAssets } from '../src/GameAssets';
import { defaultSettings } from '../src/generated/settings.mjs';
import { world, combatEvents, type Actor, type Room } from '../src/store';
import { idleKit, idleSymbiote, idleKirillFinale, BrunoPhase, FightPhase } from '../src/protocol.mjs';
import { SymbioteSkillVfx, symbioteSkillTextures } from '../src/SymbioteSkillVfx';
import { flyTextures, Fly } from '../src/Fly';
import type { ViewFrame } from '../src/views/types';

const assets = await loadGameAssets(), art = await symbioteSkillTextures(), fly = await flyTextures();
const app = new Application(); await app.init({ width: 1100, height: 720, preference: 'webgl', background: '#251a20', antialias: true });
document.getElementById('canvas')!.appendChild(app.canvas);
const encounters = assets.encounters.map(f => f.create()), effects = new SymbioteSkillVfx(art);
for (const view of encounters) app.stage.addChild(view.body, view.afterActors, view.overlay);
app.stage.addChild(effects.layer, effects.overlay);
const actors = new Map<number, { body: Container; visual: Fly }>();
for (const [id, kind, x, y] of [[1, 4, 230, 550], [2, 2, 870, 550]]) {
  const body = new Container(), visual = new Fly(fly, kind); body.position.set(x, y); body.addChild(visual); app.stage.addChild(body); actors.set(id, { body, visual });
}
const room = { epoch: 1, encounter: 'TIMUR', state: 'PLAYING', players: [], bossMaxHp: 150, brunoMaxHp: 100, settings: defaultSettings } as unknown as Room;
const frame: ViewFrame = { room, world, actors, now: 0, dt: 1 / 60, elapsed: 1 / 60, alpha: 1, extrapolate: 0, flightExtrapolation: 0, displayMotion: 60,
  bossX: 550, bossY: 260, living: true, cinematic: false, clearingCombat: false };
world.tick = world.motionTick = 60; world.bossHp = 150; world.bossX = 550; world.bossY = 260;
world.actors = [{ id: 1, hp: 5, kit: { ...idleKit(), kind: 4 } }, { id: 2, hp: 5, kit: { ...idleKit(), kind: 2 } }] as Actor[];
world.bruno = { ...world.bruno, phase: BrunoPhase.dormant, hp: 0 };
world.fightPhase = FightPhase.opening;
world.kirill = { phase: 0, started: 0, embarrassedUntil: 0, bookTick: 0, bookAngle: 0, statuses: new Map(), count: 2, ...idleKirillFinale() };
world.symbiote = idleSymbiote();
world.symbiote.states.set(1, { id: 1, bonus: 1, boss: 0, markUntil: 999999, x: 550, y: 260, rx: 53, ry: 105, ally: 2, linkUntil: 999999 });
let boss = 0, time = 0;
function frost(freeze = false, stun = false) {
  world.frost.timur = { stacks: 10, freezeUntil: freeze ? 999999 : 0, freezePower: freeze ? 1 : 0, scale: freeze ? 0 : .7 };
  world.volt.primaryStunUntil = stun ? 999999 : 0;
}
frost();
document.getElementById('frost')!.onclick = () => frost();
document.getElementById('freeze')!.onclick = () => frost(true);
document.getElementById('stun')!.onclick = () => frost(true, true);
document.getElementById('boss')!.onclick = () => {
  boss = (boss + 1) % 3; for (const e of encounters) e.reset();
  room.encounter = boss === 1 ? 'KIRILL' : 'TIMUR';
  world.symbiote.states.get(1)!.boss = boss === 2 ? 1 : boss === 1 ? 2 : 0;
  world.bruno.phase = boss === 2 ? BrunoPhase.cooldown : BrunoPhase.dormant;
  world.bruno.hp = boss === 2 ? 100 : 0; world.bruno.x = 550; world.bruno.y = 260;
  world.previousBruno = { ...world.bruno };
  world.frost.bruno = world.frost.timur; world.volt.brunoStunUntil = world.volt.primaryStunUntil;
};
document.getElementById('heal')!.onclick = () => {
  effects.trigger({ source: 1, recipient: 1, tick: world.tick, amount: 2, kind: 0 });
  effects.trigger({ source: 1, recipient: 2, tick: world.tick, amount: 1, kind: 1 });
};
app.ticker.add(t => {
  const dt = t.deltaMS / 1000; time += dt; frame.now = time * 1000; frame.dt = frame.elapsed = dt; frame.displayMotion = 60 + time * 60;
  const encounter = encounters[boss === 1 ? 1 : 0]; encounter.update(frame);
  for (const a of actors.values()) a.visual.update(dt, -Math.PI / 2, true);
  effects.update(frame);
});
document.getElementById('checks')!.onclick = async () => {
  const checks: Record<string, boolean> = {}, probe = new SymbioteSkillVfx(art);
  app.stage.addChild(probe.layer, probe.overlay); frame.elapsed = .016;
  const state = world.symbiote.states.get(1)!;
  for (const encounter of encounters) app.stage.addChild(encounter.overlay);
  app.stage.addChild(probe.overlay);
  for (const [freeze, stun] of [[false, false], [true, false], [true, true]]) {
    frost(freeze, stun); encounters[boss === 1 ? 1 : 0].update(frame); probe.update(frame);
    checks[`eyeWithFreeze${freeze}Stun${stun}`] = probe.stats.marks === 1;
    checks.eyeAboveBossStatuses = encounters.every(e => app.stage.getChildIndex(probe.overlay) > app.stage.getChildIndex(e.overlay));
  }
  checks.linkVisible = probe.stats.links === 1;
  const eyeRoot = probe.overlay.children[0] as Container;
  checks.eyeUsesGeneratedTexture = (eyeRoot.children[1] as import('pixi.js').Sprite).texture === art.eye;
  state.ally = 0; state.linkUntil = 0; probe.update(frame); checks.linkDisappearsOnBreak = probe.stats.links === 0;
  state.ally = 2; state.linkUntil = 999999;
  for (let cycle = 0; cycle < 30; cycle++) {
    for (let i = 0; i < 80; i++) probe.trigger({ source: 1, recipient: 2, tick: world.tick, amount: .5, kind: 2 });
    checks.healingBounded = probe.stats.heals === 48 && probe.stats.allocated === 48;
    frame.elapsed = .8; probe.update(frame); checks.healingExpires = probe.stats.heals === 0;
  }
  frame.elapsed = .016; probe.trigger({ source: 1, recipient: 2, tick: world.tick, amount: 1, kind: 2 });
  frame.cinematic = true; probe.update(frame); probe.update(frame); checks.cutscenePausesHealing = probe.stats.heals === 1;
  frame.cinematic = false; frame.clearingCombat = true; probe.update(frame); checks.resetClearsAll = probe.stats.heals === 0 && probe.stats.links === 0 && probe.stats.marks === 0;
  frame.clearingCombat = false; probe.layer.destroy({ children: true, texture: false }); probe.overlay.destroy({ children: true, texture: false });
  for (let i = 0; i < 20; i++) {
    const remount = new SymbioteSkillVfx(await symbioteSkillTextures()); remount.reset();
    remount.layer.destroy({ children: true, texture: false }); remount.overlay.destroy({ children: true, texture: false });
  }
  checks.cachedTexturesSurvive = await symbioteSkillTextures() === art && Object.values(art).every(t => !t.destroyed && !t.source.destroyed);
  app.stage.addChild(effects.overlay); combatEvents.heals.length = 0;
  document.getElementById('result')!.textContent = JSON.stringify({ passed: Object.values(checks).every(Boolean), checks }, null, 2);
};
document.getElementById('result')!.textContent = 'Ready';
