/** Foot-pivot sway and lift driven by the displayed boss displacement. */
export class BossGait {
  rotation = 0;
  lift = 0;
  private phase = 0;
  private weight = 0;
  private speed = 0;
  private lastX = 0;
  private lastY = 0;
  private sampled = false;

  reset() {
    this.rotation = this.lift = this.phase = this.weight = this.speed = 0;
    this.sampled = false;
  }

  update(x: number, y: number, dt: number, moving: boolean, planted: boolean) {
    const velocity = moving && this.sampled && dt > 0 ? Math.hypot(x - this.lastX, y - this.lastY) / dt : 0;
    this.lastX = x;
    this.lastY = y;
    this.sampled = true;
    const blend = 1 - Math.exp(-dt / .08);
    this.speed += (velocity - this.speed) * blend;
    this.phase += this.speed / 100 * (Math.PI * 2 / .4) * dt;
    this.weight += ((velocity > 1 ? 1 : 0) - this.weight) * blend;
    if (planted || this.weight < .001) this.weight = 0;
    const wave = Math.cos(this.phase);
    this.rotation = -5 * Math.PI / 180 * wave * this.weight;
    this.lift = 5 * (1 - wave) * this.weight;
  }
}
