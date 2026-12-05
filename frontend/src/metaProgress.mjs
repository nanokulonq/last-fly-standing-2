const cryoNodes = [
  { id: 'FROST', parent: null, name: 'Frost', icon: 'frost', description: 'Icy hits apply Frost and slow enemies.', metric: 'slowTicks', target: 0, achievement: '' },
  { id: 'TRAIL', parent: 'FROST', name: 'Ice Trail', icon: 'ice-trail', description: 'Leave ice for 2 s. Enemies touching it move 50% slower.', metric: 'slowTicks', target: 500 * 60, achievement: 'FIRST_FROST' },
  { id: 'BEAM', parent: 'TRAIL', name: 'Freezing Ray', icon: 'freezing-ray', description: 'Replace shots with a continuous freezing ray. Retains Ice Trail.', metric: 'slowTicks', target: 1000 * 60, achievement: 'FREEZING_RAY' },
  { id: 'WINTER_BEAM', parent: 'BEAM', name: 'Piercing Winter Ray', icon: 'winter-ray', description: 'The ray pierces the first enemy and deals 50% damage to the next.', metric: 'slowTicks', target: 3000 * 60, achievement: 'WINTER_RAY' },
  { id: 'SNOW', parent: 'TRAIL', name: 'Snow Thrower', icon: 'snow-thrower', description: 'Replace shots with snowballs that ricochet once to the nearest other enemy within 400 units. Retains Ice Trail.', metric: 'shots', target: 2000, achievement: 'SNOW_THROWER' },
  { id: 'SNOW_II', parent: 'SNOW', name: 'Snow Thrower Mk II', icon: 'snow-thrower-ii', description: 'Snowballs ricochet three times between enemies within 400 units, including previous targets.', metric: 'shots', target: 10000, achievement: 'SNOW_MASTER' },
];
const voltNodes = [
  { id: 'CAPACITOR', parent: null, name: 'Capacitor', icon: 'capacitor', description: 'Dash stores charges. Full charge empowers your weapon. Taking damage triggers a discharge.', metric: 'voltFullTicks', target: 0, achievement: '' },
  { id: 'ARC_CANNON', parent: 'CAPACITOR', name: 'Arc Cannon', icon: 'arc-cannon', description: 'Replace shots with aimed lightning: 3 HP/s, quadrupled at full charge. Jumps to one other enemy within 500 units.', metric: 'voltFullTicks', target: 18000, achievement: 'CHARGED_UP' },
  { id: 'RETURN_CURRENT', parent: 'ARC_CANNON', name: 'Return Current', icon: 'return-current', description: 'If no second enemy is in jump range, a 50% impulse returns to the first target.', metric: 'voltFullTicks', target: 90000, achievement: 'UNLIMITED_POWER' },
  { id: 'STATIC_FIELD', parent: 'CAPACITOR', name: 'Static Field', icon: 'static-field', description: 'A dash that gains charge releases a damaging pulse without stun. Does not trigger at full charge. Base pulse damage is zero; cards can increase it.', metric: 'voltDashCharges', target: 300, achievement: 'STATIC_BUILDUP' },
  { id: 'BREAKDOWN', parent: 'STATIC_FIELD', name: 'Breakdown', icon: 'breakdown', description: 'Dash pulses also stun enemies and can trigger at full charge.', metric: 'voltDashCharges', target: 1500, achievement: 'BREAKTHROUGH' },
];
export const nodes = [...voltNodes.map(node => ({ ...node, class: 'VOLT' })),...cryoNodes.map(node => ({ ...node, class: 'CRYO' })),
  { id: 'LIFE_FORCE', parent: null, class: 'SYMBIOTE', name: 'Life Force', icon: 'lifeforce', description: 'Gain weapon damage as allies lose health. Hearts heal you and nearby allies.', metric: 'symbioteHealing', target: 0, achievement: '' },
  { id: 'LEECH', parent: 'LIFE_FORCE', class: 'SYMBIOTE', name: 'Leech', icon: 'leech', description: 'Replace shots with a short organic tendril. Hold an enemy in range to damage it and heal yourself. Retains Life Force.', metric: 'symbioteHeartHealing', target: 10000, achievement: 'SELF_NOURISHMENT' },
  { id: 'INSATIABLE', parent: 'LEECH', class: 'SYMBIOTE', name: 'Insatiable', icon: 'insatiable', description: 'Sustained contact with the same enemy increases tendril damage and healing. Breaking contact resets the bonus.', metric: 'symbioteHealing', target: 50000, achievement: 'INSATIABLE_APPETITE' },
  { id: 'NUTRIENTS', parent: 'LIFE_FORCE', class: 'SYMBIOTE', name: 'Nutrient Reserve', icon: 'nutrient-reserve', description: 'Actual self-healing from a heart charges one spore for your next attack. It attaches for 5 seconds and drains 4% of current enemy HP per second. New spores refresh the duration.', metric: 'symbioteHearts', target: 100, achievement: 'NOURISHING_COLONY' },
  { id: 'OVERGROWTH', parent: 'NUTRIENTS', class: 'SYMBIOTE', name: 'Overgrowth', icon: 'overgrowth', description: 'Spore impact infects every eligible enemy within 400 units of the original target.', metric: 'symbioteHearts', target: 500, achievement: 'THRIVING_COLONY' },
];
export const achievements = [
  { id: 'CHARGED_UP', name: 'Charged Up', node: 'ARC_CANNON' },
  { id: 'UNLIMITED_POWER', name: 'Unlimited Power', node: 'RETURN_CURRENT' },
  { id: 'STATIC_BUILDUP', name: 'Static Buildup', node: 'STATIC_FIELD' },
  { id: 'BREAKTHROUGH', name: 'Breakthrough', node: 'BREAKDOWN' },
  { id: 'FIRST_FROST', name: 'First Frosts', node: 'TRAIL' },
  { id: 'FREEZING_RAY', name: 'Winter Is Coming', node: 'BEAM' },
  { id: 'WINTER_RAY', name: 'Eternal Winter', node: 'WINTER_BEAM' },
  { id: 'SNOW_THROWER', name: 'Snowball Fight', node: 'SNOW' },
  { id: 'SNOW_MASTER', name: 'Snowstorm', node: 'SNOW_II' },
  { id: 'SELF_NOURISHMENT', name: 'Self Nourishment', node: 'LEECH' },
  { id: 'INSATIABLE_APPETITE', name: 'Insatiable Appetite', node: 'INSATIABLE' },
  { id: 'NOURISHING_COLONY', name: 'Nourishing Colony', node: 'NUTRIENTS' },
  { id: 'THRIVING_COLONY', name: 'Thriving Colony', node: 'OVERGROWTH' },
];
export function unlocked(progress, id) {
  const node = nodes.find(n => n.id === id);
  return !!node && (progress[node.metric] ?? 0) >= node.target && (!node.parent || unlocked(progress, node.parent));
}
export function activePath(selected) {
  const path = new Set();
  for (let node = nodes.find(n => n.id === selected); node; node = nodes.find(n => n.id === node.parent)) path.add(node.id);
  return path;
}
