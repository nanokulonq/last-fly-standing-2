import { Container, Graphics, Text } from 'pixi.js';

/** Upright resource badge, outside the fly's rotating rig. Geometry is built once. */
export class PassiveMeter extends Container {
  private readonly frame = new Graphics().roundRect(-45, -16, 90, 32, 9).stroke({ color: 0xffffff, width: 1 });
  private readonly activeFrame = new Graphics().roundRect(-46, -17, 92, 34, 10).stroke({ color: 0xffffff, width: 2 });
  private readonly chevrons = new Graphics()
    .poly([-36, -10, -31, -5, -36, 0]).stroke({ color: 0xffffff, width: 2.5 })
    .poly([-29, -10, -24, -5, -29, 0]).stroke({ color: 0xffffff, width: 2.5 });
  private readonly bolt = new Graphics().poly([-29, -12, -36, -3, -30, -3, -33, 3, -23, -6, -29, -6]).fill(0xffffff);
  private readonly count = new Text({ text: '', style: { fontFamily: 'system-ui', fontSize: 13, fontWeight: 'bold', fill: 0xf1f6fa } });
  private readonly segments = Array.from({ length: 10 }, (_, i) => {
    const root = new Container(); root.position.set(-37 + i * 7.6, 7);
    const track = new Graphics().rect(0, 0, 5.6, 3).fill({ color: 0xffffff, alpha: .13 });
    const fill = new Graphics().rect(0, 0, 5.6, 3).fill(0xffffff);
    root.addChild(track, fill); return { root, fill };
  });

  constructor() {
    super(); this.label = 'passive-meter'; this.eventMode = 'none'; this.y = 74; this.visible = false;
    this.count.anchor.set(.5); this.count.position.set(9, -5);
    this.addChild(new Graphics().roundRect(-46, -14, 92, 33, 10).fill({ color: 0x000000, alpha: .22 }),
      new Graphics().roundRect(-45, -16, 90, 32, 9).fill({ color: 0x101a24, alpha: .94 }),
      this.frame, this.activeFrame, this.chevrons, this.bolt, this.count, ...this.segments.map(s => s.root));
  }

  update(kind: number, stacks: number, cap: number, active: boolean, tick: number) {
    this.visible = kind === 0 || kind === 3;
    if (!this.visible) return;
    const full = stacks >= cap, color = kind === 0 ? 0xffcb70 : full || active ? 0xffe477 : 0x78dfff;
    this.chevrons.visible = kind === 0; this.bolt.visible = kind === 3;
    this.chevrons.tint = this.bolt.tint = this.frame.tint = this.activeFrame.tint = color;
    this.frame.alpha = full || active ? .8 : .35;
    this.activeFrame.visible = active;
    this.activeFrame.alpha = .25 + .2 * Math.sin(tick * .1) ** 2;
    const label = `${stacks}/${cap}`;
    if (this.count.text !== label) {
      this.count.text = label; this.count.scale.set(1);
      this.count.scale.set(Math.min(1, 60 / this.count.width));
    }
    const level = Math.min(1, Math.max(0, stacks / Math.max(1, cap))) * this.segments.length;
    for (let i = 0; i < this.segments.length; i++) {
      const fill = this.segments[i].fill;
      fill.scale.x = Math.min(1, Math.max(0, level - i)); fill.tint = color;
    }
  }
}
