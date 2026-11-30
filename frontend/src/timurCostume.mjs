/** Boss HP arrives as float32, so compare against thresholds at the same precision. */
export function timurDirtLevel(hp, maxHp) {
  if (hp <= Math.fround(maxHp * .2)) return 4;
  if (hp <= Math.fround(maxHp * .4)) return 3;
  if (hp <= Math.fround(maxHp * .6)) return 2;
  if (hp <= Math.fround(maxHp * .8)) return 1;
  return 0;
}
