/** Flight reference: 6 wing cycles/s, radians, and seconds throughout. */
export class FlyMotion {
  time = 0;
  flap = .55;
  bob = 0;

  update(dt, flying = true) {
    this.time += dt;
    this.flap = flying ? .55 + Math.sin(this.time * 6 * Math.PI * 2) * .57 : .99;
    this.bob = flying ? Math.sin(this.time / .11) * 2.5 : 0;
  }
}
