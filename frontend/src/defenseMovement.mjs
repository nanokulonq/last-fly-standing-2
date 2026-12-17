/** Sample the current camera projection, independently of mouse event frequency. */
export class DefenseMovement {
  constructor(camera, team, epoch, send) {
    this.camera = camera;
    this.team = team;
    this.epoch = epoch;
    this.send = send;
    this.sequence = 0;
    this.cancel();
  }

  cancel() {
    this.pointerId = null;
    this.last = null;
    this.nextAt = 0;
  }

  press(pointerId, point, now) {
    this.cancel();
    this.pointerId = pointerId;
    this.update(point, now);
  }

  update(pointer, now) {
    if (this.pointerId === null || !pointer || now < this.nextAt) return;
    this.nextAt = now + 50;
    const { x, y } = this.camera.local(this.team, pointer);
    if (x < 0 || y < 0 || x > this.camera.width || y > this.camera.height) return;
    // The server already keeps walking to the previous destination.
    if (this.last && this.last.x === x && this.last.y === y) return;
    this.last = { x, y };
    this.send({ type: 'move', epoch: this.epoch, seq: ++this.sequence, x, y });
  }

  release(point) {
    // A quick drag can start and finish between two samples.
    this.update(point, Infinity);
    this.cancel();
  }
}
