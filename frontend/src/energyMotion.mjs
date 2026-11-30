/** Reference timing in seconds. Flight follows authoritative projectile velocity. */
export const energyDefaults = Object.freeze({
  chargeDuration: .17, chargeRamp: .08, recoilDuration: .14,
  recoilDistance: 5, recoilDegrees: 7, impactDuration: .4,
  scale: 1, particles: 10, maxImpacts: 96, maxMuzzles: 32, damageNumbers: true,
});

export function chargeAt(age, duration = .17, ramp = .08) {
  return age >= 0 && age < duration ? Math.min(1, age / ramp) : 0;
}
export function recoilAt(age, duration = .14) {
  return age >= 0 && age < duration ? Math.sin(age / duration * Math.PI) : 0;
}

/** A bounded, lazy pool. Saturation drops decoration rather than allocating. */
/** @template T */
export class EffectPool {
  /** @type {T[]} */ active = [];
  /** @type {T[]} */ free = [];
  allocated = 0;
  /** @param {number} limit @param {() => T} create */
  constructor(limit, create) { this.limit = limit; this.create = create; }
  acquire() {
    let item = this.free.pop();
    if (item === undefined) {
      if (this.allocated >= this.limit) return undefined;
      item = this.create(); this.allocated++;
    }
    this.active.push(item); return item;
  }
  /** @param {number} index */
  release(index) {
    const item = this.active[index];
    this.active[index] = this.active[this.active.length - 1]; this.active.pop();
    this.free.push(item); return item;
  }
  clear() { while (this.active.length) this.release(this.active.length - 1); }
}
