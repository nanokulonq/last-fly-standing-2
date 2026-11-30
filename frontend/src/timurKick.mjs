const smooth = p => p * p * (3 - 2 * p);
export const KICK_DURATION = .52;

/** Fixed hip rotation, inspired by the supplied kick reference. No target IK. */
export function timurKickPose(age, left = false) {
  if (!Number.isFinite(age) || age < 0 || age >= KICK_DURATION)
    return { active: false, leg: 0, lean: 0 };
  let leg, lean;
  if (age < .06) {
    const p = smooth(age / .06); leg = 18 * p; lean = -5 * p;
  } else if (age < .18) {
    const p = 1 - (1 - (age - .06) / .12) ** 3; leg = 18 - 80 * p; lean = -5 - 8 * p;
  } else if (age < .24) {
    leg = -62; lean = -13;
  } else {
    const p = 1 - smooth((age - .24) / .28); leg = -62 * p; lean = -13 * p;
  }
  const direction = left ? -1 : 1;
  return { active: true, leg: leg * Math.PI / 180 * direction, lean: lean * Math.PI / 180 * direction };
}
