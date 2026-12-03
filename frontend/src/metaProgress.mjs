export const nodes = [
  { id: 'FROST', parent: null, name: 'Frost', icon: 'frost', description: 'Icy hits apply Frost and slow enemies.', metric: 'slowTicks', target: 0, achievement: '' },
  { id: 'TRAIL', parent: 'FROST', name: 'Ice Trail', icon: 'ice-trail', description: 'Leave ice for 2 s. Enemies touching it move and attack 50% slower.', metric: 'slowTicks', target: 500 * 60, achievement: 'FIRST_FROST' },
  { id: 'BEAM', parent: 'TRAIL', name: 'Freezing Ray', icon: 'freezing-ray', description: 'Replace shots with a continuous freezing ray. Retains Ice Trail.', metric: 'slowTicks', target: 1000 * 60, achievement: 'FREEZING_RAY' },
  { id: 'WINTER_BEAM', parent: 'BEAM', name: 'Piercing Winter Ray', icon: 'winter-ray', description: 'The ray pierces the first enemy and deals 50% damage to the next.', metric: 'slowTicks', target: 3000 * 60, achievement: 'WINTER_RAY' },
  { id: 'SNOW', parent: 'TRAIL', name: 'Snow Thrower', icon: 'snow-thrower', description: 'Replace shots with snowballs that ricochet once to the nearest other enemy within 400 units. Retains Ice Trail.', metric: 'shots', target: 2000, achievement: 'SNOW_THROWER' },
  { id: 'SNOW_II', parent: 'SNOW', name: 'Snow Thrower Mk II', icon: 'snow-thrower-ii', description: 'Snowballs ricochet three times between enemies within 400 units, including previous targets.', metric: 'shots', target: 10000, achievement: 'SNOW_MASTER' },
];
export const achievements = [
  { id: 'FIRST_FROST', name: 'First Frosts', node: 'TRAIL' },
  { id: 'FREEZING_RAY', name: 'Winter Is Coming', node: 'BEAM' },
  { id: 'WINTER_RAY', name: 'Eternal Winter', node: 'WINTER_BEAM' },
  { id: 'SNOW_THROWER', name: 'Snowball Fight', node: 'SNOW' },
  { id: 'SNOW_MASTER', name: 'Snowstorm', node: 'SNOW_II' },
];
export function unlocked(progress, id) {
  const node = nodes.find(n => n.id === id);
  return !!node && progress[node.metric] >= node.target && (!node.parent || unlocked(progress, node.parent));
}
export function activePath(selected) {
  const path = new Set();
  for (let node = nodes.find(n => n.id === selected); node; node = nodes.find(n => n.id === node.parent)) path.add(node.id);
  return path;
}
