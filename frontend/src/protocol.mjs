export const BrunoPhase = Object.freeze({ dormant: 0, intro: 1, approach: 2, warning: 3, firing: 4, cooldown: 5, outro: 6, complete: 7, reviving: 8 });
export const FightPhase = Object.freeze({ opening: 0, turnstiles: 1, absorption: 2, revival: 3, final: 4 });
export const BRUNO_Y = 190;
export const isBrunoCutscene = phase => phase === BrunoPhase.intro || phase === BrunoPhase.outro || phase === BrunoPhase.reviving;
export const isCutscene = (bruno, fight) => isBrunoCutscene(bruno) || fight === FightPhase.absorption;
export const isBrunoActive = phase => phase >= BrunoPhase.approach && phase <= BrunoPhase.cooldown;
export const idleKit = () => ({ kind: 0, stacks: 0, brood: 0, shield: 0, qReady: 0, eReady: 0, qUntil: 0, eUntil: 0, mistX: 0, mistY: 0, mistUntil: 0 });
export const idleFrost = () => ({ stacks: 0, freezeUntil: 0, freezePower: 0, scale: 1 });
export const idlePickups = () => ({ slowUntil: 0,
  drops: /** @type {Array<{id:number,kind:number,x:number,y:number,until:number}>} */ ([]),
  buffs: /** @type {Array<{id:number,flags:number,coffeeUntil:number,ghostUntil:number,decoyUntil:number,decoyX:number,decoyY:number,rewindTick:number,trailCount:number,lastKind:number,lastTick:number,trail:number[]}>} */ ([]),
  nukes: /** @type {Array<{id:number,boss:number,x:number,y:number,land:number}>} */ ([]) });

export function decodeFrame(buffer) {
  const view = new DataView(buffer); let offset = 0;
  /** @type {Array<{id:number,x:number,y:number,angle:number,hp:number,seq:number,tongueHitTick:number,stamina:number,dashUntil:number,invulnerableUntil:number,dashX:number,dashY:number,forcedUntil:number,forcedVx:number,forcedVy:number,kit:ReturnType<typeof idleKit>}>} */
  const actors = [];
  /** @type {Array<{id:number,team:number,x:number,y:number,vx:number,vy:number,tick:number,owner:number,born:number,kind:number}>} */
  const shots = [];
  /** @type {Array<{id:number,x:number,y:number,angle:number,damage:number,tick:number,boss:number,kind:number}>} */
  const impacts = [];
  /** @type {number[]} */
  const removedIds = [];
  const int = () => { const v = view.getInt32(offset, true); offset += 4; return v; };
  const float = () => { const v = view.getFloat32(offset, true); offset += 4; return v; };
  const frame = { epoch: int(), tick: int(), state: int(), elapsed: float(), bossX: float(), bossY: float(), bossAngle: float(), bossHp: float(), tickMs: float(), playerBullets: int(), bossBullets: int(), actors, spawned: shots, removed: removedIds };
  const tongue = { phase: int(), time: float(), target: int(), attackId: int(), strikeX: float(), strikeY: float(), tipX: float(), tipY: float() };
  const count = int();
  if (count < 0 || count > 8) throw new Error('Invalid actor count');
  for (let i = 0; i < count; i++) frame.actors.push({ id: int(), x: float(), y: float(), angle: float(), hp: float(), seq: int(), tongueHitTick: int(), stamina: float(), dashUntil: int(), invulnerableUntil: int(), dashX: float(), dashY: float(), forcedUntil: int(), forcedVx: float(), forcedVy: float(), kit: idleKit() });
  const spawned = int();
  for (let i = 0; i < spawned; i++) {
    const id = int(), team = view.getUint8(offset++);
    frame.spawned.push({ id, team, x: float(), y: float(), vx: float(), vy: float(), tick: int(), owner: int(), born: int(), kind: 0 });
  }
  const removed = int(); for (let i = 0; i < removed; i++) frame.removed.push(int());
  const hits = int();
  for (let i = 0; i < hits; i++) impacts.push({ id: int(), x: float(), y: float(), angle: float(), damage: float(), tick: int(), boss: int(), kind: 0 });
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
  const bruno = { phase: int(), time: float(), x: float(), hp: float(), target: int(), leftAngle: float(), rightAngle: float(), strikeX: float(), strikeY: float(), locked: int() !== 0 };
  const motionTick = int();
  if (bruno.phase < BrunoPhase.dormant || bruno.phase > BrunoPhase.reviving) throw new Error('Invalid Bruno phase');
  if (int() !== 0x434c5331 || int() !== count) throw new Error('Invalid class section');
  const seen = new Set();
  for (let i = 0; i < count; i++) {
    const id = int(), actor = actors.find(a => a.id === id);
    const kit = { kind: int(), stacks: int(), brood: int(), shield: int(), qReady: int(), eReady: int(), qUntil: int(), eUntil: int(), mistX: float(), mistY: float(), mistUntil: int() };
    if (!actor || seen.has(id) || kit.kind < 0 || kit.kind > 2 || kit.stacks < 0 || kit.stacks > 10 || kit.brood < 0 || kit.brood > 3 || kit.shield < 0 || kit.shield > 9) throw new Error('Invalid class state');
    actor.kit = kit; seen.add(id);
  }
  const frostState = () => {
    const f = { stacks: int(), freezeUntil: int(), freezePower: float(), scale: float() };
    if (f.stacks < 0 || f.stacks > 10 || !Number.isFinite(f.scale) || f.scale < 0 || f.scale > 1 || !Number.isFinite(f.freezePower) || f.freezePower < 0 || f.freezePower > 1) throw new Error('Invalid frost state');
    return f;
  };
  const frost = { timur: frostState(), bruno: frostState() };
  for (const shot of shots) { shot.kind = int(); if (shot.kind < 0 || shot.kind > 2) throw new Error('Invalid projectile class'); }
  for (const hit of impacts) { hit.kind = int(); if (hit.kind < 0 || hit.kind > 2) throw new Error('Invalid impact class'); }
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
  if (int() !== 0x48555231) throw new Error('Invalid player hit section');
  const hurtCount = int();
  if (hurtCount < 0 || hurtCount > 256 || offset + hurtCount * 24 > buffer.byteLength) throw new Error('Invalid player hit count');
  /** @type {Array<{player:number,x:number,y:number,angle:number,damage:number,tick:number}>} */
  const playerHits = [];
  for (let i = 0; i < hurtCount; i++) {
    const hit = { player: int(), x: float(), y: float(), angle: float(), damage: float(), tick: int() };
    if (hit.player <= 0 || ![hit.x, hit.y, hit.angle, hit.damage].every(Number.isFinite)
      || hit.damage <= 0 || hit.tick < 0 || hit.tick > frame.tick) throw new Error('Invalid player hit');
    playerHits.push(hit);
  }
  const pickups = idlePickups();
  if (offset < buffer.byteLength) {
    if (buffer.byteLength-offset < 20 || int() !== 0x50555031) throw new Error('Invalid frame length or pickup section');
    pickups.slowUntil = int();
    const drops = int(); if (drops < 0 || drops > 48) throw new Error('Invalid pickup count');
    for (let n=0;n<drops;n++) {
      const d = { id:int(),kind:int(),x:float(),y:float(),until:int() };
      if (d.kind < 0 || d.kind > 9 || !Number.isFinite(d.x+d.y) || d.x < 0 || d.x > 1920 || d.y < 0 || d.y > 1080) throw new Error('Invalid pickup');
      pickups.drops.push(d);
    }
    const buffs = int(), seenBuffs = new Set(); if (buffs < 0 || buffs > 8) throw new Error('Invalid pickup actors');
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
      if (bomb.boss < 0 || bomb.boss > 1 || !Number.isFinite(bomb.x+bomb.y)) throw new Error('Invalid nuke');
      pickups.nukes.push(bomb);
    }
  }
  if (offset !== buffer.byteLength) throw new Error('Invalid frame length');
  return { ...frame, tongue, impacts, playerHits, mouthOpenUntil, swallowedTick, arrowCount, arrows, removedArrows, bruno, motionTick, frost, fightPhase, fightTime, turnstileCount, turnstiles, removedTurnstiles, kickTime, kickLeft: kickLeft === 1, pickups };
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
