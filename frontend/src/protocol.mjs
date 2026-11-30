export function decodeFrame(buffer) {
  const view = new DataView(buffer); let offset = 0;
  /** @type {Array<{id:number,x:number,y:number,angle:number,hp:number,seq:number,tongueHitTick:number}>} */
  const actors = [];
  /** @type {Array<{id:number,team:number,x:number,y:number,vx:number,vy:number,tick:number,owner:number,born:number}>} */
  const shots = [];
  /** @type {Array<{id:number,x:number,y:number,angle:number,damage:number,tick:number}>} */
  const impacts = [];
  /** @type {number[]} */
  const removedIds = [];
  const int = () => { const v = view.getInt32(offset, true); offset += 4; return v; };
  const float = () => { const v = view.getFloat32(offset, true); offset += 4; return v; };
  const frame = { epoch: int(), tick: int(), state: int(), elapsed: float(), bossX: float(), bossY: float(), bossAngle: float(), bossHp: float(), tickMs: float(), playerBullets: int(), bossBullets: int(), actors, spawned: shots, removed: removedIds };
  const tongue = { phase: int(), time: float(), target: int(), attackId: int(), strikeX: float(), strikeY: float(), tipX: float(), tipY: float() };
  const count = int();
  for (let i = 0; i < count; i++) frame.actors.push({ id: int(), x: float(), y: float(), angle: float(), hp: float(), seq: int(), tongueHitTick: int() });
  const spawned = int();
  for (let i = 0; i < spawned; i++) {
    const id = int(), team = view.getUint8(offset++);
    frame.spawned.push({ id, team, x: float(), y: float(), vx: float(), vy: float(), tick: int(), owner: int(), born: int() });
  }
  const removed = int(); for (let i = 0; i < removed; i++) frame.removed.push(int());
  const hits = int();
  for (let i = 0; i < hits; i++) impacts.push({ id: int(), x: float(), y: float(), angle: float(), damage: float(), tick: int() });
  if (offset !== buffer.byteLength) throw new Error('Invalid frame length');
  return { ...frame, tongue, impacts };
}
export function movement(keys) {
  let dx = Number(keys.has('KeyD') || keys.has('ArrowRight')) - Number(keys.has('KeyA') || keys.has('ArrowLeft'));
  let dy = Number(keys.has('KeyS') || keys.has('ArrowDown')) - Number(keys.has('KeyW') || keys.has('ArrowUp'));
  const length = Math.max(1, Math.hypot(dx, dy)); return { dx: dx / length, dy: dy / length };
}
