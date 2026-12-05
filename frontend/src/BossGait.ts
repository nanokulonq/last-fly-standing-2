/** Gait tuning: cadence in cycles per second for a displayed speed, plus amplitudes at full stride. */
export type GaitStyle = {
  cadence(speed: number): number;
  /** Sway amplitude in degrees. */
  sway: number;
  /** Bounce height in art units. */
  lift: number;
  /** Bounces per sway cycle: 1 for a waddle, 2 for one bounce per step. */
  bounces: number;
  /** Forward lean in degrees at `stride` speed and above. */
  lean: number;
  /** Speed at which sway, bounce and lean reach full amplitude. */
  stride: number;
};

/** The original linear shuffle used by Timur's slow walk. */
export const SHUFFLE_GAIT: GaitStyle = { cadence: speed => speed / 40, sway: 5, lift: 5, bounces: 1, lean: 0, stride: 1 };

/** Foot-pivot sway and lift driven by the displayed boss displacement. */
export class BossGait {
  rotation = 0;
  lift = 0;
  /** Unsigned forward lean in radians; the caller applies the facing direction. */
  lean = 0;
  private phase = 0;
  private weight = 0;
  private speed = 0;
  private lastX = 0;
  private lastY = 0;
  private sampled = false;

  constructor(private readonly style: GaitStyle = SHUFFLE_GAIT) { }

  reset() {
    this.rotation = this.lift = this.lean = this.phase = this.weight = this.speed = 0;
    this.sampled = false;
  }

  update(x: number, y: number, dt: number, moving: boolean, planted: boolean) {
    const velocity = moving && this.sampled && dt > 0 ? Math.hypot(x - this.lastX, y - this.lastY) / dt : 0;
    this.lastX = x;
    this.lastY = y;
    this.sampled = true;
    const blend = 1 - Math.exp(-dt / .08);
    this.speed += (velocity - this.speed) * blend;
    this.phase += this.style.cadence(this.speed) * Math.PI * 2 * dt;
    this.weight += ((velocity > 1 ? 1 : 0) - this.weight) * blend;
    if (planted || this.weight < .001) this.weight = 0;
    const stride = Math.min(1, this.speed / this.style.stride) * this.weight;
    const wave = Math.cos(this.phase);
    this.rotation = -this.style.sway * Math.PI / 180 * wave * stride;
    this.lift = this.style.lift * (1 - Math.cos(this.phase * this.style.bounces)) * stride;
    this.lean = this.style.lean * Math.PI / 180 * stride;
  }
}
