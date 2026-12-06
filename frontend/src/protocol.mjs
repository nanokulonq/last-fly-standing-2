import { ARENA_WIDTH, ARENA_HEIGHT } from './arenaGeometry.mjs';
import { frameReader, FrameSection } from './frameSections.mjs';
import { isClassId } from './classDefinitions.mjs';
import { isProjectileStyle, ProjectileStyle } from './projectiles.mjs';

export const MAX_PLAYERS = 10;
export const BrunoPhase = Object.freeze({ dormant: 0, intro: 1, approach: 2, warning: 3, firing: 4, cooldown: 5, outro: 6, complete: 7, reviving: 8 });
export const FightPhase = Object.freeze({ opening: 0, turnstiles: 1, absorption: 2, revival: 3, final: 4 });
export const KirillPhase = Object.freeze({ preparation: 0, interview: 1, transformation: 2, final: 3, angel: 4, finale: 5 });
export const CarPhase = Object.freeze({ cooldown: 0, warning: 1, driving: 2 });
export const KirillFlight = Object.freeze({ question: 0, mumble: 1, keyboard: 2, coconut: 3, cracking: 4, obstacle: 5, andreyItem: 6, dimaItem: 7 });
export const KirillEffect = Object.freeze({ ban: 0, mock: 1, motivation: 2, preparation: 3, learning: 4, petProjects: 5, review: 6 });
/** Course object variants in wire order. */
export const KIRILL_COURSE_OBJECTS = 5;
/** Andrey's PR icon, cap, resume, question marks, red diploma and red pipeline; Dima's two figurines and vodka bottle. */
export const KIRILL_ANDREY_ITEMS = 6, KIRILL_DIMA_ITEMS = 3;
/** Bounded Kirill hazard flights (KirillHazards.CAP). */
export const KIRILL_FLIGHT_CAP = 128;
export const DIMA_BOSS = 9, YAROSLAV_BOSS = 10;
const idleCar = () => ({ x: 0, y: 0, hp: 0, maxHp: 1, angle: 0, endX: 0, endY: 0, phase: 0, frost: idleFrost(), stunUntil: 0 });
/** Neutral finale fields for previews and older frames. */
export const idleKirillFinale = () => ({ dimaX: 0, dimaY: 0, dimaHp: 0, dimaMaxHp: 1, andreyMaxHp: 1, andreyFacing: 1, dimaFacing: 1,
  andreyThrowTick: 0, dimaThrowTick: 0, dimaFrost: idleFrost(), dimaStunUntil: 0, car: idleCar() });
const idleEyes = () => ({ phase: 0, time: 0, target: 0, left: 0, right: 0, strikeX: 0, strikeY: 0, locked: 0 });
export const idleVladExtras = () => ({ rageUntil: 0, revenge: false, rate: 1,
  goths: /** @type {Array<{x:number,y:number,hp:number,maxHp:number,facing:number,walkTime:number,frost:ReturnType<typeof idleFrost>,stun:number}>} */ ([]),
  kisses: {count:0,flights:/** @type {Array<{id:number,tick:number,x:number,y:number,vx:number,vy:number,angle:number,radius:number,owner:number}>} */ ([]),removed:/** @type {number[]} */ ([])},
  sword: {phase:0,age:0,angle:0,targetX:0,targetY:0}, ghosts:/** @type {Array<{id:number,x:number,y:number,angle:number,age:number}>} */ ([]),
});
export const BRUNO_Y = 190;
export const idleTimurAttacks = () => ({ spin: { phase: 0, time: 0, left: 0, right: Math.PI },
  tongues: /** @type {Array<{phase:number,time:number,target:number,attackId:number,strikeX:number,strikeY:number,tipX:number,tipY:number}>} */ ([]) });
export const isBrunoCutscene = phase => phase === BrunoPhase.intro || phase === BrunoPhase.outro || phase === BrunoPhase.reviving;
export const isCutscene = (bruno, fight, kirill = -1, mentor = -1, vlad = -1) =>
  isBrunoCutscene(bruno) || fight === FightPhase.absorption || kirill === KirillPhase.transformation || kirill === KirillPhase.angel || mentor === 1 || mentor === 3 || vlad === 1 || vlad === 3 || vlad === 5;
export const isBrunoActive = phase => phase >= BrunoPhase.approach && phase <= BrunoPhase.cooldown;
export const idleKit = () => ({ kind: 0, blinkSerial: 0, stacks: 0, brood: 0, shield: 0, qReady: 0, eReady: 0, qUntil: 0, eUntil: 0, mistX: 0, mistY: 0, mistUntil: 0 });
export const idleFrost = () => ({ stacks: 0, freezeUntil: 0, freezePower: 0, scale: 1 });
export const queenDiveTicks = 30, queenPoisonTicks = 300, queenShellLimit = 4;
export const idleQueen = () => ({
  strikes: /** @type {Array<{boss:number,owner:number,impactAt:number,brood:number,originX:number,originY:number,x:number,y:number}>} */ ([]),
  shells: /** @type {Array<{id:number,owner:number,x:number,y:number,angle:number,hp:number,maxHp:number}>} */ ([]),
});
export const idleSymbiote = () => ({
  states: /** @type {Map<number,{id:number,bonus:number,boss:number,markUntil:number,x:number,y:number,rx:number,ry:number,ally:number,linkUntil:number}>} */ (new Map()),
  heals: /** @type {Array<{source:number,recipient:number,tick:number,amount:number,kind:number}>} */ ([]),
});
export const idlePickups = () => ({ slowUntil: 0,
  drops: /** @type {Array<{id:number,kind:number,x:number,y:number,until:number}>} */ ([]),
  buffs: /** @type {Array<{id:number,flags:number,coffeeUntil:number,ghostUntil:number,decoyUntil:number,decoyX:number,decoyY:number,rewindTick:number,trailCount:number,lastKind:number,lastTick:number,trail:number[]}>} */ ([]),
  nukes: /** @type {Array<{id:number,boss:number,x:number,y:number,land:number}>} */ ([]) });

function readKirill(int, float, actors, hasCar) {
  const phase = int(), started = int(), embarrassedUntil = int(), bookTick = int(), bookAngle = float();
  if (phase < 0 || phase > KirillPhase.finale || started < 0 || embarrassedUntil < 0 || bookTick < 0 || bookTick > 1500
    || !Number.isFinite(bookAngle) || int() !== actors.length) throw new Error('Invalid Kirill state');
  /** @type {Map<number, {stunnedUntil:number,pullUntil:number}>} */
  const statuses = new Map();
  for (const _ of actors) {
    const id = int(), stunnedUntil = int(), pullUntil = int();
    if (statuses.has(id) || !actors.some(actor => actor.id === id) || Math.min(stunnedUntil, pullUntil) < 0)
      throw new Error('Invalid Kirill actor');
    statuses.set(id, { stunnedUntil, pullUntil });
  }
  const count = int(), updates = int(), flights = [], ids = new Set();
  if (count < 0 || count > KIRILL_FLIGHT_CAP || updates < 0 || updates > count) throw new Error('Invalid Kirill flight count');
  for (let i = 0; i < updates; i++) {
    const f = { id: int(), kind: int(), variant: int(), tick: int(), x: float(), y: float(), vx: float(), vy: float(), until: int() };
    if (f.id <= 0 || ids.has(f.id) || f.kind < 0 || f.kind > KirillFlight.dimaItem || f.variant < 0 || f.tick < 0 || f.until < 0
      || (f.kind === KirillFlight.coconut || f.kind === KirillFlight.cracking) && (f.variant < 1 || f.variant > 5)
      || f.kind === KirillFlight.obstacle && f.variant >= KIRILL_COURSE_OBJECTS
      || f.kind === KirillFlight.andreyItem && f.variant >= KIRILL_ANDREY_ITEMS
      || f.kind === KirillFlight.dimaItem && f.variant >= KIRILL_DIMA_ITEMS
      || ![f.x, f.y, f.vx, f.vy].every(Number.isFinite)) throw new Error('Invalid Kirill flight');
    ids.add(f.id);
    flights.push(f);
  }
  const removals = int(), removed = [];
  if (removals < 0 || removals > 2048) throw new Error('Invalid Kirill removal count');
  for (let i = 0; i < removals; i++) removed.push(int());
  const effectCount = int(), effects = [];
  if (effectCount < 0 || effectCount > 128) throw new Error('Invalid Kirill effect count');
  for (let i = 0; i < effectCount; i++) {
    const effect = { kind: int(), tick: int(), x: float(), y: float() };
    if (effect.kind < 0 || effect.kind > KirillEffect.review || effect.tick < 0
      || !Number.isFinite(effect.x) || !Number.isFinite(effect.y)) throw new Error('Invalid Kirill effect');
    effects.push(effect);
  }
  const duo = { dimaX: float(), dimaY: float(), dimaHp: float(), dimaMaxHp: float(), andreyMaxHp: float(),
    andreyFacing: int(), dimaFacing: int(), andreyThrowTick: int(), dimaThrowTick: int(),
    dimaFrost: { stacks: int(), freezeUntil: int(), freezePower: float(), scale: float() }, dimaStunUntil: int() };
  const frost = duo.dimaFrost;
  if (![duo.dimaX, duo.dimaY, duo.dimaHp, duo.dimaMaxHp, duo.andreyMaxHp].every(Number.isFinite) || duo.dimaX < 0 || duo.dimaX > ARENA_WIDTH || duo.dimaY < 0 || duo.dimaY > ARENA_HEIGHT || duo.dimaMaxHp <= 0 || duo.andreyMaxHp <= 0
    || duo.dimaHp < 0 || duo.dimaHp > duo.dimaMaxHp || ![-1, 1].includes(duo.andreyFacing) || ![-1, 1].includes(duo.dimaFacing)
    || duo.andreyThrowTick < 0 || duo.dimaThrowTick < 0 || duo.dimaStunUntil < 0 || frost.stacks < 0 || frost.stacks > 30 || frost.freezeUntil < 0
    || !Number.isFinite(frost.freezePower) || frost.freezePower < 0 || frost.freezePower > 1 || !Number.isFinite(frost.scale) || frost.scale < 0 || frost.scale > 1)
    throw new Error('Invalid Kirill duo state');
  const car = hasCar ? { x: float(), y: float(), hp: float(), maxHp: float(), angle: float(), endX: float(), endY: float(), phase: int(),
    frost: { stacks: int(), freezeUntil: int(), freezePower: float(), scale: float() }, stunUntil: int() } : idleCar();
  if (![car.x, car.y, car.hp, car.maxHp, car.angle, car.endX, car.endY, car.frost.freezePower, car.frost.scale].every(Number.isFinite)
    || car.x < 0 || car.x > ARENA_WIDTH || car.endX < 0 || car.endX > ARENA_WIDTH
    || car.y < 0 || car.y > ARENA_HEIGHT || car.endY < 0 || car.endY > ARENA_HEIGHT
    || car.maxHp <= 0 || car.hp < 0 || car.hp > car.maxHp || Math.abs(car.angle) > Math.fround(Math.PI)
    || car.phase < CarPhase.cooldown || car.phase > CarPhase.driving
    || phase !== KirillPhase.finale && car.hp > 0 || car.hp === 0 && car.phase !== CarPhase.cooldown
    || car.stunUntil < 0 || car.frost.freezeUntil < 0 || car.frost.stacks < 0 || car.frost.stacks > 30
    || car.frost.freezePower < 0 || car.frost.freezePower > 1 || car.frost.scale < 0 || car.frost.scale > 1)
    throw new Error('Invalid Yaroslav car state');
  return { phase, started, embarrassedUntil, bookTick, bookAngle, statuses, count, flights, removed, effects, ...duo, car };
}

export function decodeFrame(buffer) {
  const reader = frameReader(buffer);
  const { int, float } = reader;
  reader.select(FrameSection.core);
  /** @type {Array<{id:number,x:number,y:number,angle:number,hp:number,seq:number,tongueHitTick:number,stamina:number,dashUntil:number,invulnerableUntil:number,dashX:number,dashY:number,forcedUntil:number,forcedVx:number,forcedVy:number,kit:ReturnType<typeof idleKit>}>} */
  const actors = [];
  /** @type {Array<{id:number,team:number,x:number,y:number,vx:number,vy:number,tick:number,owner:number,born:number,kind:number}>} */
  const shots = [];
  /** @type {Array<{id:number,x:number,y:number,angle:number,damage:number,tick:number,boss:number,kind:number}>} */
  const impacts = [];
  /** @type {number[]} */
  const removedIds = [];
  const frame = { epoch: int(), tick: int(), state: int(), elapsed: float(), bossX: float(), bossY: float(), bossAngle: float(), bossHp: float(), tickMs: float(), playerBullets: int(), bossBullets: int(), actors, spawned: shots, removed: removedIds };
  const tongue = { phase: int(), time: float(), target: int(), attackId: int(), strikeX: float(), strikeY: float(), tipX: float(), tipY: float() };
  const count = int();
  if (count < 0 || count > MAX_PLAYERS) throw new Error('Invalid actor count');
  for (let i = 0; i < count; i++) frame.actors.push({ id: int(), x: float(), y: float(), angle: float(), hp: float(), seq: int(), tongueHitTick: int(), stamina: float(), dashUntil: int(), invulnerableUntil: int(), dashX: float(), dashY: float(), forcedUntil: int(), forcedVx: float(), forcedVy: float(), kit: idleKit() });
  const spawned = int();
  if (spawned < 0 || spawned > 20000) throw new Error("Invalid projectile count");
  for (let i = 0; i < spawned; i++) {
    const id = int(), team = reader.byte();
    frame.spawned.push({ id, team, x: float(), y: float(), vx: float(), vy: float(), tick: int(), owner: int(), born: int(), kind: 0 });
  }
  const removed = int(); if (removed < 0 || removed > 20000) throw new Error("Invalid projectile removal count"); for (let i = 0; i < removed; i++) frame.removed.push(int());
  const hits = int();
  if (hits < 0 || hits > 20000) throw new Error("Invalid impact count");
  for (let i = 0; i < hits; i++) impacts.push({ id: int(), x: float(), y: float(), angle: float(), damage: float(), tick: int(), boss: int(), kind: 0 });
  reader.select(FrameSection.flight);
  const mouthOpenUntil = int(), swallowedTick = int(), arrowCount = int(), arrowUpdates = int();
  /** @type {Array<{id:number,mode:number,tick:number,speed:number,vx:number,vy:number,points:number[]}>} */
  const arrows = [];
  if (arrowCount < 0 || arrowCount > 128 || arrowUpdates < 0 || arrowUpdates > 128) throw new Error('Invalid arrow count');
  for (let i = 0; i < arrowUpdates; i++) {
    const id = int(), mode = int(), tick = int(), speed = float(), vx = float(), vy = float(), points = [];
    if (mode < 0 || mode > 2) throw new Error('Invalid arrow mode');
    for (let n = 0; n < 18; n++) points.push(float());
    arrows.push({ id, mode, tick, speed, vx, vy, points });
  }
  const arrowRemovals = int(), removedArrows = [];
  if (arrowRemovals < 0 || arrowRemovals > 2048) throw new Error('Invalid arrow removal count');
  for (let i = 0; i < arrowRemovals; i++) removedArrows.push(int());
  const bruno = { phase: int(), time: float(), x: float(), y: BRUNO_Y, hp: float(), target: int(), leftAngle: float(), rightAngle: float(), strikeX: float(), strikeY: float(), locked: int() !== 0 };
  const motionTick = int();
  if (bruno.phase < BrunoPhase.dormant || bruno.phase > BrunoPhase.reviving) throw new Error('Invalid Bruno phase');
  reader.select(FrameSection.classes);
  if (int() !== 0x434c5331 || int() !== count) throw new Error('Invalid class section');
  const seen = new Set();
  for (let i = 0; i < count; i++) {
    const id = int(), actor = actors.find(a => a.id === id);
    const kit = { ...idleKit(), kind: int(), stacks: int(), brood: int(), shield: int(), qReady: int(), eReady: int(), qUntil: int(), eUntil: int(), mistX: float(), mistY: float(), mistUntil: int() };
    if (!actor || seen.has(id) || !isClassId(kit.kind) || kit.stacks < 0 || kit.stacks > (kit.kind === 0 ? 10030 : 30) || kit.brood < 0 || kit.brood > 10012 || kit.shield < 0 || kit.shield > 100220120) throw new Error('Invalid class state');
    actor.kit = kit; seen.add(id);
  }
  const frostState = () => {
    const f = { stacks: int(), freezeUntil: int(), freezePower: float(), scale: float() };
    if (f.stacks < 0 || f.stacks > 30 || !Number.isFinite(f.scale) || f.scale < 0 || f.scale > 1 || !Number.isFinite(f.freezePower) || f.freezePower < 0 || f.freezePower > 1) throw new Error('Invalid frost state');
    return f;
  };
  const frost = { timur: frostState(), bruno: frostState() };
  for (const shot of shots) {
    shot.kind = int();
    if (!isProjectileStyle(shot.kind) || shot.kind === ProjectileStyle.aceDisc) throw new Error('Invalid projectile style');
  }
  for (const hit of impacts) {
    hit.kind = int();
    if (!isProjectileStyle(hit.kind) || hit.boss < 0 || hit.boss > YAROSLAV_BOSS) throw new Error('Invalid impact style or boss');
  }
  reader.select(FrameSection.phase);
  const fightPhase = int(), fightTime = float(), turnstileCount = int(), turnstileUpdates = int();
  /** @type {Array<{id:number,tick:number,x:number,y:number,vx:number,vy:number,angle:number,scale:number}>} */
  const turnstiles = [];
  if (fightPhase < FightPhase.opening || fightPhase > FightPhase.final) throw new Error('Invalid fight phase');
  if (turnstileCount < 0 || turnstileCount > 128 || turnstileUpdates < 0 || turnstileUpdates > turnstileCount) throw new Error('Invalid turnstile count');
  for (let i = 0; i < turnstileUpdates; i++) turnstiles.push({ id: int(), tick: int(), x: float(), y: float(), vx: float(), vy: float(), angle: float(), scale: float() });
  const turnstileRemovals = int(), removedTurnstiles = [];
  if (turnstileRemovals < 0 || turnstileRemovals > 2048) throw new Error('Invalid turnstile removal count');
  for (let i = 0; i < turnstileRemovals; i++) removedTurnstiles.push(int());
  const kickTime = float();
  if (!Number.isFinite(kickTime) || kickTime !== -1 && (kickTime < 0 || kickTime > 1)) throw new Error('Invalid kick time');
  const kickLeft = int();
  if (kickLeft !== 0 && kickLeft !== 1) throw new Error('Invalid kick side');
  reader.select(FrameSection.hits);
  if (int() !== 0x48555231) throw new Error('Invalid player hit section');
  const hurtCount = int();
  if (hurtCount < 0 || hurtCount > 256 || hurtCount * 24 > reader.remaining()) throw new Error('Invalid player hit count');
  /** @type {Array<{player:number,x:number,y:number,angle:number,damage:number,tick:number}>} */
  const playerHits = [];
  for (let i = 0; i < hurtCount; i++) {
    const hit = { player: int(), x: float(), y: float(), angle: float(), damage: float(), tick: int() };
    if (hit.player <= 0 || ![hit.x, hit.y, hit.angle, hit.damage].every(Number.isFinite)
      || hit.damage <= 0 || hit.tick < 0 || hit.tick > frame.tick) throw new Error('Invalid player hit');
    playerHits.push(hit);
  }
  const pickups = idlePickups();
  if (reader.optional(0x50555031)) {
    if (int() !== FrameSection.pickups) throw new Error('Invalid pickup section');
    pickups.slowUntil = int();
    const drops = int(); if (drops < 0 || drops > 48) throw new Error('Invalid pickup count');
    for (let n=0;n<drops;n++) {
      const d = { id:int(),kind:int(),x:float(),y:float(),until:int() };
      if (d.kind < 0 || d.kind > 9 || !Number.isFinite(d.x+d.y) || d.x < 0 || d.x > ARENA_WIDTH || d.y < 0 || d.y > ARENA_HEIGHT) throw new Error('Invalid pickup');
      pickups.drops.push(d);
    }
    const buffs = int(), seenBuffs = new Set(); if (buffs < 0 || buffs > MAX_PLAYERS) throw new Error('Invalid pickup actors');
    for (let n=0;n<buffs;n++) {
      const b = { id:int(),flags:int(),coffeeUntil:int(),ghostUntil:int(),decoyUntil:int(),decoyX:float(),decoyY:float(),rewindTick:int(),trailCount:int(),lastKind:int(),lastTick:int(),trail:[] };
      if (!actors.some(a=>a.id===b.id) || seenBuffs.has(b.id) || b.flags < 0 || b.flags > 7 || b.trailCount < 0 || b.trailCount > 6 || b.lastKind < 0 || b.lastKind > 9) throw new Error('Invalid pickup buff');
      seenBuffs.add(b.id);
      for (let p=0;p<12;p++) b.trail.push(float());
      if (![b.decoyX,b.decoyY,...b.trail].every(Number.isFinite)) throw new Error('Invalid pickup position');
      pickups.buffs.push(b);
    }
    const nukes = int(); if (nukes < 0 || nukes > 16) throw new Error('Invalid nuke count');
    for (let n=0;n<nukes;n++) {
      const bomb = { id:int(),boss:int(),x:float(),y:float(),land:int() };
      if (bomb.boss < 0 || bomb.boss > YAROSLAV_BOSS || !Number.isFinite(bomb.x+bomb.y)) throw new Error('Invalid nuke');
      pickups.nukes.push(bomb);
    }
  }
  if (reader.optional(FrameSection.brunoPosition)) {
    if (int() !== FrameSection.brunoPosition) throw new Error('Invalid Bruno position section');
    bruno.y = float();
    if (!Number.isFinite(bruno.y) || bruno.y < 0 || bruno.y > ARENA_HEIGHT) throw new Error('Invalid Bruno position');
  }
  const timurAttacks = idleTimurAttacks();
  if (reader.optional(FrameSection.timurAttacks)) {
    if (int() !== FrameSection.timurAttacks) throw new Error('Invalid Timur attack section');
    bruno.y = float();
    const spin = timurAttacks.spin;
    spin.phase = int(); spin.time = float(); spin.left = float(); spin.right = float();
    if (bruno.y < 0 || bruno.y > ARENA_HEIGHT || spin.phase < 0 || spin.phase > 2 || spin.time < 0
      || spin.phase === 1 && spin.time > .6 || spin.phase === 2 && spin.time > 3)
      throw new Error('Invalid Timur spin state');
    const count = int(), targets = new Set();
    if (count < 0 || count > MAX_PLAYERS) throw new Error('Invalid Timur tongue count');
    for (let i = 0; i < count; i++) {
      const t = { phase: int(), time: float(), target: int(), attackId: int(), strikeX: float(), strikeY: float(), tipX: float(), tipY: float() };
      if (t.phase < 1 || t.phase > 4 || t.time < 0 || t.time > 2 || t.target <= 0 || targets.has(t.target) || t.attackId <= 0
        || [t.strikeX, t.tipX].some(x => x < 0 || x > ARENA_WIDTH) || [t.strikeY, t.tipY].some(y => y < 0 || y > ARENA_HEIGHT))
        throw new Error('Invalid Timur tongue state');
      targets.add(t.target); timurAttacks.tongues.push(t);
    }
  }
  let kirill = null;
  const kirillFinale = reader.optional(FrameSection.kirillFinale);
  if (kirillFinale || reader.optional(FrameSection.kirill)) {
    if (int() !== (kirillFinale ? FrameSection.kirillFinale : FrameSection.kirill)) throw new Error('Invalid Kirill section');
    kirill = readKirill(int, float, actors, kirillFinale);
  }
  let mentor = null;
  const mentorFinal = reader.optional(FrameSection.mentorFinal);
  if (mentorFinal || reader.optional(FrameSection.mentor)) {
    if (int() !== (mentorFinal ? FrameSection.mentorFinal : FrameSection.mentor)) throw new Error('Invalid Mentor section');
    mentor = { phase: 0, started: 0, assistantX: 180, assistantY: 180, assistantHp: 0, assistantMaxHp: 150, assistantFacing: 1, flightTime: 0,
      assistantFrost: idleFrost(), assistantStun: 0, primaryStun: 0, mentorEyes: idleEyes(), assistantEyes: idleEyes(),
      planes: { count: 0, flights: /** @type {Array<{id:number,tick:number,x:number,y:number,vx:number,vy:number,target:number,angle:number}>} */ ([]), removed: /** @type {number[]} */ ([]) }, beamPhase: int(), beamAxis: int(), beamTime: float(), facing: int(), walkTime: float(), count: int(),
      flights: /** @type {Array<{id:number,tick:number,x:number,y:number,vx:number,vy:number,target:number,angle:number}>} */ ([]),
      removed: /** @type {number[]} */ ([]), money: /** @type {Array<{player:number,tick:number,x:number,y:number}>} */ ([]) };
    if (mentor.beamPhase < 0 || mentor.beamPhase > 2 || mentor.beamAxis < 0 || mentor.beamAxis > 1 || mentor.beamTime < 0
      || ![-1, 1].includes(mentor.facing) || mentor.walkTime < 0 || mentor.count < 0 || mentor.count > 128) throw new Error('Invalid Mentor state');
    const updates = int(), seen = new Set();
    if (updates < 0 || updates > mentor.count || updates * 32 > reader.remaining()) throw new Error('Invalid torpedo count');
    for (let i = 0; i < updates; i++) {
      const f = { id: int(), tick: int(), x: float(), y: float(), vx: float(), vy: float(), target: int(), angle: float() };
      if (f.id <= 0 || seen.has(f.id) || f.tick < 0 || f.tick > motionTick || f.target < 0 && (f.target >= -(2 ** 30) || f.target === -(2 ** 31)) || Math.abs(f.vx) > 2001 || Math.abs(f.vy) > 2001
        || f.x < -20 || f.x > ARENA_WIDTH + 20 || f.y < -20 || f.y > ARENA_HEIGHT + 20) throw new Error('Invalid torpedo');
      seen.add(f.id); mentor.flights.push(f);
    }
    const removals = int();
    if (removals < 0 || removals > 2048 || removals * 4 > reader.remaining()) throw new Error('Invalid torpedo removals');
    const removed = new Set();
    for (let i = 0; i < removals; i++) {
      const id = int(); if (id <= 0 || removed.has(id) || seen.has(id)) throw new Error('Invalid torpedo removal');
      removed.add(id); mentor.removed.push(id);
    }
    const count = int();
    if (count < 0 || count > 128 || count * 16 > reader.remaining()) throw new Error('Invalid money events');
    for (let i = 0; i < count; i++) {
      const m = { player: int(), tick: int(), x: float(), y: float() };
      if (m.player <= 0 || m.tick < 0 || m.tick > motionTick || m.x < 0 || m.x > ARENA_WIDTH || m.y < 0 || m.y > ARENA_HEIGHT) throw new Error('Invalid money event');
      mentor.money.push(m);
    }
  }
  if (mentorFinal && mentor) {
    mentor.phase = int(); mentor.started = int(); mentor.assistantX = float(); mentor.assistantY = float();
    mentor.assistantHp = float(); mentor.assistantMaxHp = float(); mentor.assistantFacing = int(); mentor.flightTime = float();
    mentor.assistantFrost = frostState(); mentor.assistantStun = int(); mentor.primaryStun = int();
    if (mentor.phase < 0 || mentor.phase > 4 || mentor.started < 0 || mentor.started > frame.tick
      || mentor.assistantX < 0 || mentor.assistantX > ARENA_WIDTH || mentor.assistantY < 0 || mentor.assistantY > ARENA_HEIGHT
      || mentor.assistantHp < 0 || mentor.assistantMaxHp <= 0 || mentor.assistantHp > mentor.assistantMaxHp
      || ![-1,1].includes(mentor.assistantFacing) || mentor.flightTime < 0 || mentor.assistantStun < 0 || mentor.primaryStun < 0) throw new Error('Invalid Alexander state');
    for (const key of /** @type {const} */ (['mentorEyes', 'assistantEyes'])) {
      const eyes = { phase: int(), time: float(), target: int(), left: float(), right: float(), strikeX: float(), strikeY: float(), locked: int() };
      if (eyes.phase < 0 || eyes.phase > 2 || eyes.time < 0 || ![0,1].includes(eyes.locked)
        || eyes.strikeX < 0 || eyes.strikeX > ARENA_WIDTH || eyes.strikeY < 0 || eyes.strikeY > ARENA_HEIGHT) throw new Error('Invalid Mentor eye lasers');
      mentor[key] = eyes;
    }
    const planes = mentor.planes, seen = new Set(); planes.count = int(); const updates = int();
    if (planes.count < 0 || planes.count > 128 || updates < 0 || updates > planes.count || updates * 32 > reader.remaining()) throw new Error('Invalid plane count');
    for (let i=0;i<updates;i++) {
      const f = { id:int(), tick:int(), x:float(), y:float(), vx:float(), vy:float(), target:int(), angle:float() };
      if (f.id <= 0 || seen.has(f.id) || f.tick < 0 || f.tick > motionTick || f.target !== 0 || Math.abs(f.vx)>2001 || Math.abs(f.vy)>2001
        || f.x < -20 || f.x > ARENA_WIDTH+20 || f.y < -20 || f.y > ARENA_HEIGHT+20) throw new Error('Invalid wood plane');
      seen.add(f.id); planes.flights.push(f);
    }
    const count = int(), removed = new Set();
    if (count < 0 || count > 2048 || count * 4 > reader.remaining()) throw new Error('Invalid plane removals');
    for (let i=0;i<count;i++) { const id=int(); if(id<=0 || seen.has(id) || removed.has(id)) throw new Error('Invalid plane removal'); removed.add(id); planes.removed.push(id); }
  }
  let vlad = null;
  const vladFinal = reader.optional(FrameSection.vladFinal);
  if (vladFinal || reader.optional(FrameSection.vlad)) {
    if (int() !== (vladFinal ? FrameSection.vladFinal : FrameSection.vlad)) throw new Error('Invalid Vlad section');
    const phase = int(), started = int(), facing = int(), walkTime = float(), strikeTime = float(), size = float();
    if (phase < 0 || phase > (vladFinal ? 6 : 2) || started < 0 || started > frame.tick || ![-1, 1].includes(facing)
      || walkTime < 0 || strikeTime < -1 || size < 1 || size > 3) throw new Error('Invalid Vlad state');
    const flights = (kisses = false) => {
      const count = int(), updates = int();
      const flights = /** @type {Array<{id:number,tick:number,x:number,y:number,vx:number,vy:number,angle:number,radius:number,owner:number}>} */ ([]);
      const removed = /** @type {number[]} */ ([]), seen = new Set();
      if (count < 0 || count > 128 || updates < 0 || updates > count || updates * (kisses ? 36 : 32) > reader.remaining()) throw new Error('Invalid Vlad flights');
      for (let i = 0; i < updates; i++) {
        const f = { id: int(), tick: int(), x: float(), y: float(), vx: float(), vy: float(), angle: float(), radius: float(), owner: kisses ? int() : -1 };
        if (f.id <= 0 || seen.has(f.id) || f.tick < 0 || f.tick > motionTick || kisses && (f.owner < 0 || f.owner > 2 || f.radius > 50) || f.radius < 4 || f.radius > 320
          || Math.abs(f.vx) > 6001 || Math.abs(f.vy) > 6001 || f.x < -640 || f.x > ARENA_WIDTH + 640
          || f.y < -640 || f.y > ARENA_HEIGHT + 640) throw new Error('Invalid Vlad flight');
        seen.add(f.id); flights.push(f);
      }
      const removals = int(), gone = new Set();
      if (removals < 0 || removals > 2048 || removals * 4 > reader.remaining()) throw new Error('Invalid Vlad removals');
      for (let i = 0; i < removals; i++) {
        const id = int(); if (id <= 0 || seen.has(id) || gone.has(id)) throw new Error('Invalid Vlad removal');
        gone.add(id); removed.push(id);
      }
      return { count, flights, removed };
    };
    vlad = { phase, started, facing, walkTime, strikeTime, size, keys: flights(), combines: flights(), ...idleVladExtras() };
    if (vladFinal) {
      vlad.rageUntil = int(); const revenge = int(); vlad.rate = float(); vlad.revenge = revenge === 1;
      if (vlad.rageUntil < 0 || ![0,1].includes(revenge) || vlad.rate < 1 || vlad.rate > 3) throw new Error('Invalid Vlad rage');
      for (let i=0;i<3;i++) {
        const g = { x:float(), y:float(), hp:float(), maxHp:float(), facing:int(), walkTime:float(), frost:frostState(), stun:int() };
        if (g.x < 0 || g.x > ARENA_WIDTH || g.y < 0 || g.y > ARENA_HEIGHT || g.hp < 0 || g.maxHp <= 0 || g.hp > g.maxHp
          || ![-1,1].includes(g.facing) || g.walkTime < 0 || g.stun < 0) throw new Error('Invalid Goth state');
        vlad.goths.push(g);
      }
      vlad.kisses = flights(true);
      vlad.sword = { phase:int(), age:float(), angle:float(), targetX:float(), targetY:float() };
      const sword = vlad.sword;
      if (sword.phase < 0 || sword.phase > 3 || sword.age < 0 || sword.targetX < 0 || sword.targetX > ARENA_WIDTH || sword.targetY < 0 || sword.targetY > ARENA_HEIGHT) throw new Error('Invalid sword state');
      const count = int(), seen = new Set();
      if (count < 0 || count > 16 || count * 20 > reader.remaining()) throw new Error('Invalid phantom count');
      for (let i=0;i<count;i++) {
        const ghost = {id:int(),x:float(),y:float(),angle:float(),age:float()};
        if (ghost.id <= 0 || seen.has(ghost.id) || ghost.x < 0 || ghost.x > ARENA_WIDTH || ghost.y < 0 || ghost.y > ARENA_HEIGHT || ghost.age < 0 || ghost.age > 5) throw new Error('Invalid phantom');
        seen.add(ghost.id); vlad.ghosts.push(ghost);
      }
    }
  }
  if (Number(!!kirill) + Number(!!mentor) + Number(!!vlad) > 1 || !kirill && pickups.nukes.some(nuke => nuke.boss === 2 || nuke.boss === DIMA_BOSS || nuke.boss === YAROSLAV_BOSS)
    || !mentor && pickups.nukes.some(nuke => (nuke.boss === 3 || nuke.boss === 4))
    || !vlad && pickups.nukes.some(nuke => nuke.boss >= 5 && nuke.boss <= 8)) throw new Error('Invalid encounter target');
  const volt = { primaryStunUntil: 0, brunoStunUntil: 0, effects: /** @type {Array<{owner:number,kind:number,tick:number,x:number,y:number,fromX:number,fromY:number,radius:number}>} */ ([]) };
  if (reader.optional(0x564c5431)) {
    if (int() !== FrameSection.volt) throw new Error('Invalid Volt section');
    volt.primaryStunUntil = int(); volt.brunoStunUntil = int();
    const count = int(), seen = new Set();
    if (volt.primaryStunUntil < 0 || volt.brunoStunUntil < 0 || count < 0 || count > MAX_PLAYERS) throw new Error('Invalid Volt state');
    for (let i = 0; i < count; i++) {
      const id = int(), serial = int(), actor = actors.find(a => a.id === id);
      if (!actor || actor.kit.kind !== 3 || seen.has(id) || serial < 0) throw new Error('Invalid Volt actor');
      actor.kit.blinkSerial = serial; seen.add(id);
    }
    if (count !== actors.filter(a => a.kit.kind === 3).length) throw new Error('Invalid Volt actor count');
    const countEffects = int();
    if (countEffects < 0 || countEffects > 128 || countEffects * 32 > reader.remaining()) throw new Error('Invalid Volt effect count');
    for (let i = 0; i < countEffects; i++) {
      const event = { owner: int(), kind: int(), tick: int(), x: float(), y: float(), fromX: float(), fromY: float(), radius: float() };
      if (event.owner <= 0 || event.kind < 0 || event.kind > 4 || event.tick < 0 || event.tick > frame.tick
          || ![event.x,event.y,event.fromX,event.fromY,event.radius].every(Number.isFinite)
          || event.x < 0 || event.x > ARENA_WIDTH || event.y < 0 || event.y > ARENA_HEIGHT || event.fromX < 0 || event.fromX > ARENA_WIDTH
          || event.fromY < 0 || event.fromY > ARENA_HEIGHT || event.radius < 0 || event.radius > 1001000) throw new Error('Invalid Volt effect');
      volt.effects.push(event);
    }
  }
  const symbiote = idleSymbiote();
  if (reader.optional(FrameSection.symbiote)) {
    if (int() !== FrameSection.symbiote) throw new Error('Invalid Symbiote section');
    const count = int();
    if (count < 0 || count > MAX_PLAYERS || count * 40 > reader.remaining()) throw new Error('Invalid Symbiote actor count');
    for (let i = 0; i < count; i++) {
      const state = { id: int(), bonus: float(), boss: int(), markUntil: int(), x: float(), y: float(), rx: float(), ry: float(), ally: int(), linkUntil: int() };
      const actor = actors.find(a => a.id === state.id), ally = actors.find(a => a.id === state.ally);
      if (!actor || actor.kit.kind !== 4 || symbiote.states.has(state.id) || !Number.isFinite(state.bonus) || state.bonus < 0 || state.bonus > 2010
        || state.boss < -1 || state.boss > YAROSLAV_BOSS || state.markUntil < 0 || state.linkUntil < 0
        || ![state.x, state.y, state.rx, state.ry].every(Number.isFinite)
        || state.x < 0 || state.x > ARENA_WIDTH || state.y < 0 || state.y > ARENA_HEIGHT || state.rx < 0 || state.ry < 0 || state.rx > ARENA_WIDTH || state.ry > ARENA_HEIGHT
        || (state.boss === -1 ? state.markUntil !== 0 || state.rx !== 0 || state.ry !== 0 : actor.hp <= 0 || state.markUntil <= motionTick || state.rx <= 0 || state.ry <= 0)
        || (state.ally === 0 ? state.linkUntil !== 0 : !ally || ally.id === actor.id || ally.hp <= 0 || actor.hp <= 0 || state.linkUntil <= motionTick)) throw new Error('Invalid Symbiote state');
      symbiote.states.set(state.id, state);
    }
    if (count !== actors.filter(a => a.kit.kind === 4).length) throw new Error('Invalid Symbiote actor count');
    const countHeals = int();
    if (countHeals < 0 || countHeals > 128 || countHeals * 20 > reader.remaining()) throw new Error('Invalid Symbiote heal count');
    for (let i = 0; i < countHeals; i++) {
      const heal = { source: int(), recipient: int(), tick: int(), amount: float(), kind: int() };
      if (heal.source <= 0 || heal.recipient <= 0 || heal.tick < 0 || heal.tick > frame.tick || heal.kind < 0 || heal.kind > 2
        || !Number.isFinite(heal.amount) || heal.amount < 0 || heal.amount === 0 && heal.kind !== 0) throw new Error('Invalid Symbiote heal');
      symbiote.heals.push(heal);
    }
  }
  const cryo = /** @type {Array<{id:number,beamUntil:number,x:number,y:number,endX:number,endY:number,trails:Array<{x:number,y:number,until:number}>}>} */ ([]);
  if (reader.optional(FrameSection.cryo)) {
    if (int() !== FrameSection.cryo) throw new Error('Invalid Cryo section');
    const count = int(), seen = new Set();
    if (count < 0 || count > MAX_PLAYERS) throw new Error('Invalid Cryo count');
    for (let i = 0; i < count; i++) {
      const state = { id: int(), beamUntil: int(), x: float(), y: float(), endX: float(), endY: float(), trails: /** @type {Array<{x:number,y:number,until:number}>} */ ([]) };
      const actor = actors.find(a => a.id === state.id), trails = int();
      const point = (x, y) => x >= 0 && x <= ARENA_WIDTH && y >= 0 && y <= ARENA_HEIGHT;
      if (!actor || actor.kit.kind !== 2 || seen.has(state.id) || state.beamUntil < 0 || state.beamUntil > motionTick + 6003
        || state.beamUntil !== 0 && state.beamUntil <= motionTick || !point(state.x, state.y) || !point(state.endX, state.endY)
        || trails < 0 || trails > 32 || trails * 12 > reader.remaining()) throw new Error('Invalid Cryo state');
      seen.add(state.id);
      for (let j = 0; j < trails; j++) {
        const trail = { x: float(), y: float(), until: int() };
        if (!point(trail.x, trail.y) || trail.until <= motionTick || trail.until > motionTick + 120) throw new Error('Invalid ice trail');
        state.trails.push(trail);
      }
      cryo.push(state);
    }
    if (count !== actors.filter(a => a.kit.kind === 2).length) throw new Error('Invalid Cryo count');
  }
  const parasites = /** @type {Array<{id:number,until:number,x:number,y:number,endX:number,endY:number,growth:number,charged:number,boss:number,spores:Array<{boss:number,until:number,x:number,y:number,rx:number,ry:number}>}>} */ ([]);
  if (reader.optional(FrameSection.parasites)) {
    if (int() !== FrameSection.parasites) throw new Error('Invalid parasite section');
    const count = int(), seen = new Set();
    if (count < 0 || count > MAX_PLAYERS || count * 40 > reader.remaining()) throw new Error('Invalid parasite count');
    const point = (x, y) => x >= 0 && x <= ARENA_WIDTH && y >= 0 && y <= ARENA_HEIGHT;
    for (let i = 0; i < count; i++) {
      const state = { id: int(), until: int(), x: float(), y: float(), endX: float(), endY: float(), growth: float(), charged: int(), boss: int(), spores: /** @type {Array<{boss:number,until:number,x:number,y:number,rx:number,ry:number}>} */ ([]) };
      const size = int(), actor = actors.find(a => a.id === state.id);
      if (!actor || actor.kit.kind !== 4 || seen.has(state.id) || state.until < 0 || state.until > motionTick + 3
          || state.until !== 0 && (state.until <= motionTick || actor.hp <= 0) || !point(state.x, state.y) || !point(state.endX, state.endY)
          || state.growth < 0 || state.growth > 10 || state.charged < 0 || state.charged > 1 || state.boss < -1 || state.boss > YAROSLAV_BOSS
          || state.until === 0 && (state.boss !== -1 || state.growth !== 0) || size < 0 || size > 16 || size * 24 > reader.remaining()) throw new Error('Invalid parasite state');
      seen.add(state.id); const bosses = new Set();
      for (let j = 0; j < size; j++) {
        const spore = { boss: int(), until: int(), x: float(), y: float(), rx: float(), ry: float() };
        if (spore.boss < 0 || spore.boss > YAROSLAV_BOSS || bosses.has(spore.boss) || spore.until <= motionTick || spore.until > motionTick + 900
            || !point(spore.x, spore.y) || spore.rx <= 0 || spore.ry <= 0 || spore.rx > ARENA_WIDTH || spore.ry > ARENA_HEIGHT) throw new Error('Invalid attached spore');
        bosses.add(spore.boss); state.spores.push(spore);
      }
      parasites.push(state);
    }
    if (count !== actors.filter(a => a.kit.kind === 4).length) throw new Error('Invalid parasite owner count');
  }
  const arc = /** @type {Array<{id:number,until:number,mode:number,powered:number,x:number,y:number,endX:number,endY:number,chainX:number,chainY:number}>} */ ([]);
  if (reader.optional(FrameSection.arc)) {
    if (int() !== FrameSection.arc) throw new Error('Invalid arc section');
    const count = int(), seen = new Set();
    if (count < 0 || count > MAX_PLAYERS || count * 40 > reader.remaining()) throw new Error('Invalid arc count');
    const point = (x, y) => x >= 0 && x <= ARENA_WIDTH && y >= 0 && y <= ARENA_HEIGHT;
    for (let i = 0; i < count; i++) {
      const state = { id: int(), until: int(), mode: int(), powered: int(), x: float(), y: float(), endX: float(), endY: float(), chainX: float(), chainY: float() };
      const actor = actors.find(a => a.id === state.id);
      if (!actor || actor.kit.kind !== 3 || seen.has(state.id) || state.until < 0 || state.until > motionTick + 3
          || state.until !== 0 && (state.until <= motionTick || actor.hp <= 0) || state.mode < 0 || state.mode > 2
          || state.until === 0 && state.mode !== 0 || state.powered < 0 || state.powered > 1
          || !point(state.x, state.y) || !point(state.endX, state.endY) || !point(state.chainX, state.chainY)) throw new Error('Invalid arc state');
      seen.add(state.id); arc.push(state);
    }
    if (count !== actors.filter(a => a.kit.kind === 3).length) throw new Error('Invalid arc owner count');
  }
  const aceMarks = /** @type {Array<{id:number,volley:number,boss:number,until:number,hits:number,required:number,x:number,y:number,radius:number}>} */ ([]);
  if (reader.optional(FrameSection.aceMarks)) {
    if (int() !== FrameSection.aceMarks) throw new Error('Invalid Ace mark section');
    const count = int(), seen = new Set(), ownerCounts = new Map();
    if (count < 1 || count > MAX_PLAYERS * 32 || count * 36 > reader.remaining()) throw new Error('Invalid Ace mark count');
    for (let i = 0; i < count; i++) {
      const mark = { id: int(), volley: int(), boss: int(), until: int(), hits: int(), required: int(), x: float(), y: float(), radius: float() };
      const actor = actors.find(a => a.id === mark.id), key = `${mark.volley}:${mark.boss}`;
      const owned = (ownerCounts.get(mark.id) ?? 0) + 1;
      if (!actor || actor.kit.kind !== 0 || actor.hp <= 0 || owned > 32 || seen.has(key) || mark.volley <= 0 || mark.boss < 0 || mark.boss > YAROSLAV_BOSS
          || mark.until <= motionTick || mark.until > motionTick + (mark.required === 3 ? 300 : 390) || mark.hits < 0 || mark.hits >= mark.required
          || mark.required < 3 || mark.required > 15 || mark.required % 3 !== 0
          || mark.x < 0 || mark.x > ARENA_WIDTH || mark.y < 0 || mark.y > ARENA_HEIGHT || mark.radius <= 0 || mark.radius > ARENA_WIDTH)
        throw new Error('Invalid Ace mark state');
      ownerCounts.set(mark.id, owned); seen.add(key); aceMarks.push(mark);
    }
  }
  const aceEchoes = /** @type {Array<{id:number,owner:number,until:number,lastShot:number,x:number,y:number,angle:number,hp:number,maxHp:number}>} */ ([]);
  if (reader.optional(FrameSection.aceEchoes)) {
    if (int() !== FrameSection.aceEchoes) throw new Error('Invalid Ace echo section');
    const count = int(), seen = new Set(), ownerCounts = new Map();
    if (count < 1 || count > MAX_PLAYERS * 10 || count * 36 > reader.remaining()) throw new Error('Invalid Ace echo count');
    for (let i = 0; i < count; i++) {
      const echo = { id: int(), owner: int(), until: int(), lastShot: int(), x: float(), y: float(), angle: float(), hp: float(), maxHp: float() };
      const actor = actors.find(a => a.id === echo.owner), owned = (ownerCounts.get(echo.owner) ?? 0) + 1;
      const decoy = echo.maxHp > 0;
      if (!actor || actor.kit.kind !== 0 || actor.hp <= 0 || owned > 10 || seen.has(echo.id) || echo.id <= 0 || echo.id >= 2 ** 30
          || (decoy ? echo.until !== 0 : echo.until <= motionTick || echo.until > motionTick + 180)
          || echo.lastShot < -1 || echo.lastShot > motionTick
          || !decoy && echo.lastShot !== -1 && echo.lastShot < echo.until - 180
          || echo.x < 0 || echo.x > ARENA_WIDTH || echo.y < 0 || echo.y > ARENA_HEIGHT || Math.abs(echo.angle) > Math.PI + .000001
          || echo.maxHp < 0 || echo.maxHp > 100000000 || echo.hp < 0 || echo.hp > echo.maxHp || decoy && echo.hp === 0)
        throw new Error('Invalid Ace echo state');
      ownerCounts.set(echo.owner, owned); seen.add(echo.id); aceEchoes.push(echo);
    }
  }
  const queen = idleQueen();
  if (reader.optional(FrameSection.queen)) {
    if (int() !== FrameSection.queen) throw new Error('Invalid Queen section');
    const inArena = (x, y) => x >= 0 && x <= ARENA_WIDTH && y >= 0 && y <= ARENA_HEIGHT;
    const count = int(), bosses = new Set();
    if (count < 0 || count > 16 || count * 32 + 4 > reader.remaining()) throw new Error('Invalid Swarm Strike count');
    for (let i = 0; i < count; i++) {
      const strike = { boss: int(), owner: int(), impactAt: int(), brood: int(), originX: float(), originY: float(), x: float(), y: float() };
      if (strike.boss < 0 || strike.boss > YAROSLAV_BOSS || bosses.has(strike.boss) || strike.owner <= 0
          || strike.impactAt < queenDiveTicks || strike.impactAt > motionTick + queenDiveTicks || strike.impactAt + queenPoisonTicks <= motionTick
          || strike.brood < 1 || strike.brood > 10012 || !inArena(strike.originX, strike.originY)
          || !inArena(strike.x, strike.y)) throw new Error('Invalid Swarm Strike state');
      bosses.add(strike.boss);
      queen.strikes.push(strike);
    }
    const shells = int(), ids = new Set(), ownerCounts = new Map();
    if (shells < 0 || shells > MAX_PLAYERS * queenShellLimit || shells * 28 > reader.remaining() || count + shells === 0)
      throw new Error('Invalid Molt shell count');
    for (let i = 0; i < shells; i++) {
      const shell = { id: int(), owner: int(), x: float(), y: float(), angle: float(), hp: float(), maxHp: float() };
      const actor = actors.find(a => a.id === shell.owner), owned = (ownerCounts.get(shell.owner) ?? 0) + 1;
      if (!actor || actor.kit.kind !== 1 || owned > queenShellLimit || ids.has(shell.id) || shell.id <= 0
          || !inArena(shell.x, shell.y) || Math.abs(shell.angle) > Math.PI + .000001
          || shell.hp <= 0 || shell.hp > shell.maxHp || shell.maxHp > 100000000) throw new Error('Invalid Molt shell state');
      ids.add(shell.id);
      ownerCounts.set(shell.owner, owned);
      queen.shells.push(shell);
    }
  }
  const aceDiscs = /** @type {Array<{owner:number,slot:number,mode:number,x:number,y:number,angle:number}>} */ ([]);
  if (reader.optional(FrameSection.aceDiscs)) {
    if (int() !== FrameSection.aceDiscs) throw new Error('Invalid Ace disc section');
    const count = int(), seen = new Set();
    if (count < 1 || count > MAX_PLAYERS * 3 || count * 24 > reader.remaining()) throw new Error('Invalid Ace disc count');
    for (let i = 0; i < count; i++) {
      const disc = { owner: int(), slot: int(), mode: int(), x: float(), y: float(), angle: float() };
      const actor = actors.find(a => a.id === disc.owner), key = `${disc.owner}:${disc.slot}`;
      if (!actor || actor.kit.kind !== 0 || actor.hp <= 0 || seen.has(key) || disc.slot < 0 || disc.slot > 2
          || disc.mode < 1 || disc.mode > 4 || disc.x < 0 || disc.x > ARENA_WIDTH || disc.y < 0 || disc.y > ARENA_HEIGHT
          || Math.abs(disc.angle) > Math.PI + .000001) throw new Error('Invalid Ace disc state');
      seen.add(key); aceDiscs.push(disc);
    }
  }
  reader.finish();
  return { ...frame, tongue, timurAttacks, impacts, playerHits, mouthOpenUntil, swallowedTick, arrowCount, arrows, removedArrows, bruno, motionTick, frost, fightPhase, fightTime, turnstileCount, turnstiles, removedTurnstiles, kickTime, kickLeft: kickLeft === 1, pickups, kirill, mentor, vlad, volt, symbiote, cryo, parasites, arc, aceMarks, aceEchoes, queen, aceDiscs };
}
export function movement(keys) {
  let dx = Number(keys.has('KeyD') || keys.has('ArrowRight')) - Number(keys.has('KeyA') || keys.has('ArrowLeft'));
  let dy = Number(keys.has('KeyS') || keys.has('ArrowDown')) - Number(keys.has('KeyW') || keys.has('ArrowUp'));
  const length = Math.max(1, Math.hypot(dx, dy)); return { dx: dx / length, dy: dy / length };
}
export function dashDirection(input, x, y, aimX, aimY, angle = 0) {
  let dx = input.dx, dy = input.dy;
  if (!Math.hypot(dx, dy)) { dx = aimX - x; dy = aimY - y; }
  const length = Math.hypot(dx, dy);
  return length ? { dx: dx / length, dy: dy / length } : { dx: Math.cos(angle), dy: Math.sin(angle) };
}

// Presentation-only sweep against Kirill's ellipse with the fly radius included.
export function clipKirillMovement(x, y, nx, ny, bossX, bossY, radiusX, radiusY) {
  const rx = radiusX + 20, ry = radiusY + 20;
  const sx = (x - bossX) / rx, sy = (y - bossY) / ry;
  const endX = (nx - bossX) / rx, endY = (ny - bossY) / ry;
  const dx = endX - sx, dy = endY - sy;
  const c = sx * sx + sy * sy - 1;
  let entry = 0;
  if (c > 0) {
    const a = dx * dx + dy * dy, b = sx * dx + sy * dy, discriminant = b * b - a * c;
    if (a === 0 || b >= 0 || discriminant < 0) return null;
    entry = (-b - Math.sqrt(discriminant)) / a;
    if (entry > 1) return null;
  }
  let cx = sx + dx * entry, cy = sy + dy * entry;
  if (cx === 0 && cy === 0) cx = 1;
  const length = Math.hypot(cx, cy);
  cx /= length;
  cy /= length;
  const push = Math.max(0, 1 + .01 / Math.min(rx, ry) - cx * endX - cy * endY);
  return { x: Math.max(20, Math.min(ARENA_WIDTH - 20, bossX + (endX + cx * push) * rx)),
    y: Math.max(20, Math.min(ARENA_HEIGHT - 20, bossY + (endY + cy * push) * ry)) };
}
