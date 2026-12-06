import { defaultProjectile } from './classDefinitions.mjs';
// Stable projectile IDs mirror Projectiles.java, independently of actor class IDs.
export const ProjectileStyle = Object.freeze({ ace: 0, queen: 1, ice: 2, volt: 3, empoweredVolt: 4, slime: 5, snow: 6, spore: 7, freezingRay: 8, arc: 9, guidedAce: 10, tracer: 11, fanTracer: 12, tracerBurst: 13, aceEcho: 14, aceDisc: 15 });
/** @type {Map<number, Readonly<{effect: 'energy' | 'ice' | 'volt' | 'slime', pool: number, empowered: boolean}>>} */
const definitions = new Map([
  [ProjectileStyle.arc, Object.freeze({ effect: 'volt', pool: 3, empowered: false })],
  [ProjectileStyle.ace, Object.freeze({ effect: 'energy', pool: 0, empowered: false })],
  [ProjectileStyle.queen, Object.freeze({ effect: 'energy', pool: 0, empowered: false })],
  [ProjectileStyle.ice, Object.freeze({ effect: 'ice', pool: 2, empowered: false })],
  [ProjectileStyle.volt, Object.freeze({ effect: 'volt', pool: 3, empowered: false })],
  [ProjectileStyle.empoweredVolt, Object.freeze({ effect: 'volt', pool: 3, empowered: true })],
  [ProjectileStyle.slime, Object.freeze({ effect: 'slime', pool: 4, empowered: false })],
  [ProjectileStyle.snow, Object.freeze({ effect: 'ice', pool: 5, empowered: false })],
  [ProjectileStyle.freezingRay, Object.freeze({ effect: 'ice', pool: 2, empowered: false })],
  [ProjectileStyle.spore, Object.freeze({ effect: 'slime', pool: 6, empowered: false })],
  [ProjectileStyle.guidedAce, Object.freeze({ effect: 'energy', pool: 7, empowered: false })],
  [ProjectileStyle.tracer, Object.freeze({ effect: 'energy', pool: 7, empowered: true })],
  [ProjectileStyle.fanTracer, Object.freeze({ effect: 'energy', pool: 7, empowered: false })],
  [ProjectileStyle.tracerBurst, Object.freeze({ effect: 'energy', pool: 7, empowered: false })],
  [ProjectileStyle.aceEcho, Object.freeze({ effect: 'energy', pool: 8, empowered: false })],
  [ProjectileStyle.aceDisc, Object.freeze({ effect: 'energy', pool: 0, empowered: false })],
]);

export const isProjectileStyle = id => definitions.has(id);
export function projectileDefinition(id) {
  const definition = definitions.get(id);
  if (!definition) throw new Error('Invalid projectile style');
  return definition;
}
export const projectilePool = (team, style) => team ? 1 : projectileDefinition(style).pool;

// Used only for predicted muzzle/recoil presentation. Confirmed shots use their birth style.
export const classProjectileStyle = defaultProjectile;

/** Negative IDs identify skill damage; positive slime IDs are ordinary projectile hits. */
export const isContinuousImpact = hit => hit.id < 0 && (hit.kind === ProjectileStyle.slime || hit.kind === ProjectileStyle.spore || hit.kind === ProjectileStyle.freezingRay || hit.kind === ProjectileStyle.arc || hit.kind === ProjectileStyle.aceDisc);
