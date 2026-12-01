// Stable projectile IDs mirror Projectiles.java, independently of actor class IDs.
export const ProjectileStyle = Object.freeze({ ace: 0, queen: 1, ice: 2, volt: 3, empoweredVolt: 4 });
/** @type {Map<number, Readonly<{effect: 'energy' | 'ice' | 'volt', pool: number, empowered: boolean}>>} */
const definitions = new Map([
  [ProjectileStyle.ace, Object.freeze({ effect: 'energy', pool: 0, empowered: false })],
  [ProjectileStyle.queen, Object.freeze({ effect: 'energy', pool: 0, empowered: false })],
  [ProjectileStyle.ice, Object.freeze({ effect: 'ice', pool: 2, empowered: false })],
  [ProjectileStyle.volt, Object.freeze({ effect: 'volt', pool: 3, empowered: false })],
  [ProjectileStyle.empoweredVolt, Object.freeze({ effect: 'volt', pool: 3, empowered: true })],
]);

export const isProjectileStyle = id => definitions.has(id);
export function projectileDefinition(id) {
  const definition = definitions.get(id);
  if (!definition) throw new Error('Invalid projectile style');
  return definition;
}
export const projectilePool = (team, style) => team ? 1 : projectileDefinition(style).pool;

// Used only for predicted muzzle/recoil presentation. Confirmed shots use their birth style.
const classProjectiles = new Map([[0, ProjectileStyle.ace], [1, ProjectileStyle.queen], [2, ProjectileStyle.ice], [3, ProjectileStyle.volt]]);
export const classProjectileStyle = classId => classProjectiles.get(classId) ?? ProjectileStyle.ace;
