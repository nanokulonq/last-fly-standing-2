// Stable actor wire IDs and presentation defaults. Never derive them from registry order.
export const classDefinitions = Object.freeze([
  Object.freeze({ id: 0, skin: 0, projectile: 0, qSpeed: 1.6, qDashCost: .5 }),
  Object.freeze({ id: 1, skin: 1, projectile: 1, qSpeed: 1, qDashCost: 1 }),
  Object.freeze({ id: 2, skin: 2, projectile: 2, qSpeed: 1, qDashCost: 1 }),
  Object.freeze({ id: 3, skin: 3, projectile: 3, qSpeed: 1, qDashCost: 1 }),
  Object.freeze({ id: 4, skin: 4, projectile: 5, qSpeed: 1, qDashCost: 1 }),
]);
const definitions = new Map(classDefinitions.map(definition => [definition.id, definition]));
export const isClassId = id => definitions.has(id);
export function classDefinition(id) {
  const definition = definitions.get(id);
  if (!definition) throw new Error('Invalid class ID');
  return definition;
}
export const defaultProjectile = id => definitions.get(id)?.projectile ?? 0;
