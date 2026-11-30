/** Presentation only: one replaceable impulse, seconds and world-space direction. */
export const hitDefaults = Object.freeze({ duration: .4, distance: 14, degrees: 15, squash: .12, particles: 8, maxBursts: 64 });

export class HitStagger {
  age = hitDefaults.duration;
  angle = 0;
  x = 0; y = 0; rotation = 0; squash = 0; flash = 0; wingPhase = 0;
  hit(angle, age = 0) {
    this.angle = angle;
    this.age = Math.max(0, age);
    this.update(0);
  }
  update(dt) {
    const start = this.age;
    this.age = Math.min(hitDefaults.duration, this.age + Math.max(0, dt));
    const t = this.age, active = t < hitDefaults.duration;
    if (start < hitDefaults.duration) {
      const integral = a => a - a * a / (2 * hitDefaults.duration);
      this.wingPhase = (this.wingPhase + Math.PI * 2 * 8 * (integral(t) - integral(start))) % (Math.PI * 2);
    }
    // Both endpoints are at rest; repeated hits replace rather than add offsets.
    const recoil = active ? hitDefaults.distance * Math.sin(Math.PI * Math.min(1, t / .28)) * Math.exp(-t / .4) : 0;
    this.x = Math.cos(this.angle) * recoil; this.y = Math.sin(this.angle) * recoil;
    this.rotation = active ? hitDefaults.degrees * Math.PI / 180 * Math.sin(t / .03) * Math.exp(-t / .18) * Math.min(1, (hitDefaults.duration - t) / .12) : 0;
    this.squash = active ? Math.sin(Math.PI * Math.min(1, t / .16)) * hitDefaults.squash : 0;
    this.flash = active ? Math.max(0, 1 - t / .1) : 0;
  }
  reset() { this.age = hitDefaults.duration; this.wingPhase = 0; this.update(0); }
}
