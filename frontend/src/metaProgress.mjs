const cryoNodes = [
  { id: 'FROST', parent: null, name: 'Frost', icon: 'frost', description: 'Icy hits apply Frost and slow enemies.', metric: 'slowTicks', target: 0, achievement: '' },
  { id: 'TRAIL', parent: 'FROST', name: 'Ice Trail', icon: 'ice-trail', description: 'Leave ice for 2 s. Enemies touching it move 50% slower.', metric: 'slowTicks', target: 500 * 60, achievement: 'FIRST_FROST' },
  { id: 'BEAM', parent: 'TRAIL', name: 'Freezing Ray', icon: 'freezing-ray', description: 'Replace shots with a continuous freezing ray. Retains Ice Trail.', metric: 'slowTicks', target: 1000 * 60, achievement: 'FREEZING_RAY' },
  { id: 'WINTER_BEAM', parent: 'BEAM', name: 'Piercing Winter Ray', icon: 'winter-ray', description: 'The ray pierces the first enemy and deals 50% damage to the next.', metric: 'slowTicks', target: 3000 * 60, achievement: 'WINTER_RAY' },
  { id: 'SNOW', parent: 'TRAIL', name: 'Snow Thrower', icon: 'snow-thrower', description: 'Replace shots with snowballs that ricochet once to the nearest other enemy within 400 units. Retains Ice Trail.', metric: 'shots', target: 2000, achievement: 'SNOW_THROWER' },
  { id: 'SNOW_II', parent: 'SNOW', name: 'Snow Thrower Mk II', icon: 'snow-thrower-ii', description: 'Snowballs ricochet three times between enemies within 400 units, including previous targets.', metric: 'shots', target: 10000, achievement: 'SNOW_MASTER' },
];
const voltNodes = [
  { id: 'CAPACITOR', parent: null, name: 'Capacitor', icon: 'capacitor', description: 'Dash stores charges. Each charge adds an equal share of the weapon bonus. Taking damage triggers a discharge.', metric: 'voltFullTicks', target: 0, achievement: '' },
  { id: 'ARC_CANNON', parent: 'CAPACITOR', name: 'Arc Cannon', icon: 'arc-cannon', description: 'Replace shots with aimed lightning. Damage rises from 3 HP/s at zero charge to 12 HP/s at full charge. Jumps to one other enemy within 500 units.', metric: 'voltFullTicks', target: 18000, achievement: 'CHARGED_UP' },
  { id: 'RETURN_CURRENT', parent: 'ARC_CANNON', name: 'Return Current', icon: 'return-current', description: 'If no second enemy is in jump range, a 50% impulse returns to the first target.', metric: 'voltFullTicks', target: 90000, achievement: 'UNLIMITED_POWER' },
  { id: 'STATIC_FIELD', parent: 'CAPACITOR', name: 'Static Field', icon: 'static-field', description: 'A dash that gains charge releases a damaging pulse without stun. Does not trigger at full charge. Base pulse damage is zero; cards can increase it.', metric: 'voltDashCharges', target: 300, achievement: 'STATIC_BUILDUP' },
  { id: 'BREAKDOWN', parent: 'STATIC_FIELD', name: 'Breakdown', icon: 'breakdown', description: 'Dash pulses also stun enemies and can trigger at full charge.', metric: 'voltDashCharges', target: 1500, achievement: 'BREAKTHROUGH' },
];
const aceNodes = [
  { id: 'INERTIA', parent: null, name: 'Inertia', icon: 'inertia', description: 'Hits and dashes build Inertia, increasing fire rate and damage.', metric: 'aceHits', target: 0, achievement: '' },
  { id: 'AUTO_AIM', parent: 'INERTIA', name: 'Auto Aim', icon: 'ace-auto-aim', description: 'At full Inertia, shots gently turn toward nearby enemies close to their flight path.', metric: 'aceHits', target: 2000, achievement: 'HOLD_THE_TRIGGER' },
  { id: 'TRACER_BELT', parent: 'AUTO_AIM', name: 'Tracer Belt', icon: 'ace-tracer-belt', description: 'At full Inertia, each shot has a 2% chance to fire a bright tracer for 10× weapon damage.', metric: 'aceFullTicks', target: 300 * 60, achievement: 'OPERATING_TEMPERATURE' },
  { id: 'ZEROED_TARGET', parent: 'TRACER_BELT', name: 'Zeroed Target', icon: 'ace-zeroed-target', description: 'At full Inertia, tracers apply separate 5-second marks. Three ordinary hits at full Inertia detonate each mark for 10% of current enemy HP.', metric: 'aceFullHits', target: 10000, achievement: 'PINPOINT' },
  { id: 'WIDE_FRONT', parent: 'TRACER_BELT', name: 'Wide Front', icon: 'ace-wide-front', description: 'At full Inertia, a tracer becomes five pellets, each dealing 5% of current enemy HP. Two or more hits from one fan apply a 5-second mark. Land three ordinary hits per pellet at full Inertia to detonate it for 3% of current enemy HP.', metric: 'aceFullTicks', target: 1500 * 60, achievement: 'CURTAIN_OF_FIRE' },
  { id: 'KINETIC_ECHO', parent: 'INERTIA', name: 'Kinetic Echo', icon: 'ace-kinetic-echo', description: 'Dashing leaves a 3-second echo at the start of the dash. It shoots the nearest boss using your base fire rate, current Inertia and cards. Each shot deals a share of your shot damage. A new dash replaces it.', metric: 'aceDashes', target: 150, achievement: 'ELUSIVE' },
  { id: 'COORDINATED_VOLLEY', parent: 'KINETIC_ECHO', name: 'Coordinated Volley I', icon: 'ace-coordinated-volley', description: 'Dashes leave new echoes while earlier echoes remain active. You can have up to 4 echoes at once.', metric: 'aceDashHits', target: 1000, achievement: 'FLYBY_FIRE' },
  { id: 'COORDINATED_VOLLEY_II', parent: 'COORDINATED_VOLLEY', name: 'Coordinated Volley II', icon: 'ace-coordinated-volley-ii', description: 'Each damaging hit by you or your echo has a 10% chance to create an echo at your position. Up to 10 echoes at once.', metric: 'aceEchoHits', target: 2000, achievement: 'TWO_POSITIONS' },
  { id: 'PARTING_GIFT', parent: 'COORDINATED_VOLLEY', name: 'Parting Gift', icon: 'ace-parting-gift', description: 'Your echoes draw boss attacks like decoys. Each has 10% of your maximum HP and lasts until destroyed. Up to 4 echoes at once.', metric: 'aceDashes', target: 1000, achievement: 'CHANGE_POSITION' },
  { id: 'KINETIC_DISCS', parent: 'INERTIA', name: 'Kinetic Discs', icon: 'ace-kinetic-discs', description: 'Every 5 weapon hits create an orbiting disc, up to 3. Each deals 200% of current shot damage on contact and spins faster with more Inertia.', metric: 'aceHits', target: 1000, achievement: 'FLYWHEEL' },
  { id: 'LAUNCH_CIRCUIT', parent: 'KINETIC_DISCS', name: 'Launch Circuit', icon: 'ace-launch-circuit', description: 'Dashing launches orbiting discs toward your aim. Each pierces enemies for 1000% of current shot damage per hit. New discs can form once every launched disc is gone or back on orbit.', metric: 'aceOrbitHits', target: 500, achievement: 'SPIN_UP' },
  { id: 'RETURN_TRAJECTORY', parent: 'LAUNCH_CIRCUIT', name: 'Return Trajectory', icon: 'ace-return-trajectory', description: 'After 1,000 units or reaching the arena edge, launched discs fly back to your current position, hit enemies again and rejoin your orbit.', metric: 'aceLaunchHits', target: 1000, achievement: 'RETURN_TRIP' },
  { id: 'CIRCULAR_SAW', parent: 'LAUNCH_CIRCUIT', name: 'Circular Saw', icon: 'ace-circular-saw', description: 'Each launched disc embeds in the first enemy it hits and deals 700% of current shot damage per second for 3 seconds, then breaks. Multiple discs can cut the same enemy.', metric: 'aceFullSalvos', target: 150, achievement: 'FULL_LOADOUT' },
];
const queenNodes = [
  { id: 'BROOD', parent: null, name: 'Brood', icon: 'brood', description: 'Grow a brood of orbiting companions that copy your shots. Taking damage restarts growth and costs one companion.', metric: 'queenFullTicks', target: 0, achievement: '' },
  { id: 'FOCUS_FIRE', parent: 'BROOD', name: 'Focus Fire', branch: 'Swarm Offense', icon: 'queen-focus-fire', description: 'Companion shots steer toward vulnerable bosses near their flight path.', metric: 'queenCompanionHits', target: 2000, achievement: 'SWARM_VOLLEY' },
  { id: 'LOCKED_IN', parent: 'FOCUS_FIRE', name: 'Locked in', icon: 'queen-locked-in', description: 'Companions fire at the nearest vulnerable boss on their own. Hold the fire button to direct their guided shots with your aim.', metric: 'queenCompanionHits', target: 10000, achievement: 'RELENTLESS_SWARM' },
  { id: 'REPLACEMENT', parent: 'FOCUS_FIRE', name: 'Replacement', icon: 'queen-replacement', description: 'With an empty brood, your next damaging projectile hit on a boss immediately brings out one companion. Retains Focus Fire.', metric: 'queenEmptyHits', target: 100, achievement: 'QUEEN_ALONE' },
  { id: 'LIVING_ARMOR', parent: 'BROOD', name: 'Living Armor', branch: 'Swarm Defense', icon: 'queen-living-armor', description: 'Each companion reduces the remaining incoming damage by 10%.', metric: 'queenFullTicks', target: 300 * 60, achievement: 'ROYAL_GUARD' },
  { id: 'LAST_STAND', parent: 'LIVING_ARMOR', name: 'Last Stand', icon: 'queen-last-stand', description: 'After Living Armor, lethal damage sacrifices one companion, preserves your HP and grants 1 s of invulnerability.', metric: 'queenSurvivedHits', target: 250, achievement: 'SHARED_BURDEN' },
  { id: 'IMMORTALITY', parent: 'LIVING_ARMOR', name: 'Immortality', icon: 'queen-immortality', description: 'Taking damage leaves all companions intact. Retains Living Armor.', metric: 'queenFullTicks', target: 1500 * 60, achievement: 'ENDURING_BROOD' },
];
export const nodes = [...aceNodes.map(node => ({ ...node, class: 'ACE' })), ...queenNodes.map(node => ({ ...node, class: 'QUEEN' })), ...voltNodes.map(node => ({ ...node, class: 'VOLT' })),...cryoNodes.map(node => ({ ...node, class: 'CRYO' })),
  { id: 'LIFE_FORCE', parent: null, class: 'SYMBIOTE', name: 'Life Force', icon: 'lifeforce', description: 'Gain weapon damage as allies lose health. Hearts heal you and nearby allies.', metric: 'symbioteHealing', target: 0, achievement: '' },
  { id: 'LEECH', parent: 'LIFE_FORCE', class: 'SYMBIOTE', name: 'Leech', icon: 'leech', description: 'Replace shots with a short organic tendril. Hold an enemy in range to damage it and heal yourself. Retains Life Force.', metric: 'symbioteHeartHealing', target: 10000, achievement: 'SELF_NOURISHMENT' },
  { id: 'INSATIABLE', parent: 'LEECH', class: 'SYMBIOTE', name: 'Insatiable', icon: 'insatiable', description: 'Sustained contact with the same enemy increases tendril damage and healing. Breaking contact resets the bonus.', metric: 'symbioteHealing', target: 50000, achievement: 'INSATIABLE_APPETITE' },
  { id: 'NUTRIENTS', parent: 'LIFE_FORCE', class: 'SYMBIOTE', name: 'Nutrient Reserve', icon: 'nutrient-reserve', description: 'Actual self-healing from a heart charges one spore for your next attack. It attaches for 5 seconds and drains 4% of current enemy HP per second. New spores refresh the duration.', metric: 'symbioteHearts', target: 100, achievement: 'NOURISHING_COLONY' },
  { id: 'OVERGROWTH', parent: 'NUTRIENTS', class: 'SYMBIOTE', name: 'Overgrowth', icon: 'overgrowth', description: 'Spore impact infects every eligible enemy within 400 units of the original target.', metric: 'symbioteHearts', target: 500, achievement: 'THRIVING_COLONY' },
];
export const achievements = [
  { id: 'HOLD_THE_TRIGGER', name: 'Hold the Trigger', node: 'AUTO_AIM' },
  { id: 'OPERATING_TEMPERATURE', name: 'Operating Temperature', node: 'TRACER_BELT' },
  { id: 'PINPOINT', name: 'Pinpoint', node: 'ZEROED_TARGET' },
  { id: 'CURTAIN_OF_FIRE', name: 'Curtain of Fire', node: 'WIDE_FRONT' },
  { id: 'ELUSIVE', name: 'Elusive', node: 'KINETIC_ECHO' },
  { id: 'FLYBY_FIRE', name: 'Flyby Fire', node: 'COORDINATED_VOLLEY' },
  { id: 'TWO_POSITIONS', name: 'From Two Positions', node: 'COORDINATED_VOLLEY_II' },
  { id: 'CHANGE_POSITION', name: 'Change Position', node: 'PARTING_GIFT' },
  { id: 'FLYWHEEL', name: 'Flywheel', node: 'KINETIC_DISCS' },
  { id: 'SPIN_UP', name: 'Spin Up', node: 'LAUNCH_CIRCUIT' },
  { id: 'RETURN_TRIP', name: 'Return Trip', node: 'RETURN_TRAJECTORY' },
  { id: 'FULL_LOADOUT', name: 'Full Loadout', node: 'CIRCULAR_SAW' },
  { id: 'SWARM_VOLLEY', name: 'Swarm Volley', node: 'FOCUS_FIRE' },
  { id: 'RELENTLESS_SWARM', name: 'Relentless Swarm', node: 'LOCKED_IN' },
  { id: 'QUEEN_ALONE', name: 'Queen Alone', node: 'REPLACEMENT' },
  { id: 'ROYAL_GUARD', name: 'Royal Guard', node: 'LIVING_ARMOR' },
  { id: 'SHARED_BURDEN', name: 'Shared Burden', node: 'LAST_STAND' },
  { id: 'ENDURING_BROOD', name: 'Enduring Brood', node: 'IMMORTALITY' },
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
