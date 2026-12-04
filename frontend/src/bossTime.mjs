/** Frost records carry movement speed. Only stun/full freeze and team time affect actions. */
export function bossActionScale(movementScale, slowUntil, motionTick) {
  return movementScale > 0 ? (slowUntil > motionTick ? .5 : 1) : 0;
}
