import { Assets, Container, Mesh, MeshGeometry, Sprite, type Texture } from 'pixi.js';
import type { Arrow } from './store';

let cached: Promise<{ whole: Texture }> | undefined;
export function arrowTextures() {
  return cached ??= Assets.load<Texture>('/assets/flypaper.svg').then(whole => ({ whole }));
}

/** One sprite in straight flight; a pooled 18-vertex strip while bending. No tessellation or allocation per frame. */
class ArrowView extends Container {
  readonly whole: Sprite;
  readonly bend: Mesh;
  private readonly points = new Float32Array(18);
  constructor(textures: Awaited<ReturnType<typeof arrowTextures>>) {
    super(); this.eventMode = 'none';
    this.whole = new Sprite(textures.whole); this.whole.anchor.set(.5, 0); this.whole.width = 80; this.whole.height = 120;
    const uvs = new Float32Array(36), indices = new Uint32Array(48);
    for (let n = 0; n < 9; n++) { uvs.set([0,n/8,1,n/8],n*4); if (n<8) indices.set([n*2,n*2+1,n*2+2,n*2+1,n*2+3,n*2+2],n*6); }
    this.bend = new Mesh({ texture: textures.whole, geometry: new MeshGeometry({ positions: new Float32Array(36), uvs, indices }) });
    this.addChild(this.whole, this.bend);
  }
  update(a: Arrow, tick: number, extra: number, alpha: number) {
    this.whole.visible = a.mode === 0;
    this.bend.visible = a.mode !== 0;
    if (a.mode === 0) {
      const age = (tick - a.tick) / 60 + extra;
      this.whole.position.set(a.points[0] + a.vx * age, a.points[1] + a.vy * age);
      this.whole.rotation = Math.atan2(a.vy, a.vx) + Math.PI / 2;
      return;
    }
    const old = a.previous ?? a;
    const advance = old.mode === 0 ? Math.max(0, (a.tick - 3 - old.tick) / 60) : 0;
    for (let n = 0; n < 18; n++) {
      const before = old.points[n] + (n%2 ? old.vy : old.vx) * advance;
      this.points[n] = before + (a.points[n] - before) * alpha;
    }
    const positions = this.bend.geometry.positions;
    for (let n = 0; n < 9; n++) {
      let previous = Math.max(0,n-1), next = Math.min(8,n+1);
      while (previous>0 && Math.hypot(this.points[n*2]-this.points[previous*2],this.points[n*2+1]-this.points[previous*2+1])<.01) previous--;
      while (next<8 && Math.hypot(this.points[n*2]-this.points[next*2],this.points[n*2+1]-this.points[next*2+1])<.01) next++;
      const dx = this.points[next*2]-this.points[previous*2], dy = this.points[next*2+1]-this.points[previous*2+1];
      const length = Math.hypot(dx,dy), normalX = length>.001 ? dy/length*40 : 40, normalY = length>.001 ? -dx/length*40 : 0;
      positions[n*4] = this.points[n*2]-normalX; positions[n*4+1] = this.points[n*2+1]-normalY;
      positions[n*4+2] = this.points[n*2]+normalX; positions[n*4+3] = this.points[n*2+1]+normalY;
    }
    this.bend.geometry.getBuffer('aPosition').update();
  }
  override destroy(options?: Parameters<Container['destroy']>[0]) {
    const geometry = this.bend.geometry;
    super.destroy(options); geometry.destroy(true);
  }
}

export class ArrowRain {
  readonly layer = new Container();
  private readonly active = new Map<number, ArrowView>();
  private readonly free: ArrowView[] = [];
  constructor(private readonly textures: Awaited<ReturnType<typeof arrowTextures>>) { this.layer.eventMode = 'none'; }
  update(arrows: ReadonlyMap<number, Arrow>, tick: number, extra: number, alpha: number) {
    // Release before acquire, so a full-cap replacement never allocates beyond 128 views.
    for (const [id, view] of this.active) if (!arrows.has(id)) { view.visible = false; this.free.push(view); this.active.delete(id); }
    for (const [id, arrow] of arrows) {
      let view = this.active.get(id);
      if (!view) {
        if (this.active.size >= 128) break;
        view = this.free.pop() ?? new ArrowView(this.textures); this.layer.addChild(view); this.active.set(id, view); view.visible = true;
      }
      view.update(arrow, tick, extra, alpha);
    }
  }
  reset() { for (const view of this.active.values()) { view.visible = false; this.free.push(view); } this.active.clear(); }
  get stats() { return { active: this.active.size, allocated: this.active.size + this.free.length }; }
}
