/** Idle is authoritative cancellation; never retain an old warning or hitbox for interpolation. */
export function tongueSample(current, previous, alpha) {
  const transition = previous.phase !== current.phase || previous.attackId !== current.attackId;
  return current.phase !== 0 && transition && current.time < (1 - alpha) * .05 ? previous : current;
}
