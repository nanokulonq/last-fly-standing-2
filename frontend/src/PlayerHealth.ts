import { t, getLanguage } from './i18n.mjs';
import { CanvasSource, Container, Rectangle, Sprite, Text, Texture } from 'pixi.js';
import { HEART_EMPTY, HEART_FULL, HEART_OUTLINE, HEART_PATH, healthDisplay } from './healthDisplay.mjs';

let cached: { full: Texture; empty: Texture } | undefined;
/** One tiny atlas shared across all players and Arena remounts. */
export function heartTextures() {
  if (cached) return cached;
  const canvas = document.createElement('canvas'); canvas.width = 96; canvas.height = 48;
  const ctx = canvas.getContext('2d')!; ctx.scale(2,2);
  for (const [i, fill] of [HEART_FULL, HEART_EMPTY].entries()) {
    ctx.save(); ctx.translate(i*24,0); ctx.fillStyle = fill; ctx.strokeStyle = HEART_OUTLINE; ctx.lineWidth = 1.5;
    const path = new Path2D(HEART_PATH); ctx.fill(path); ctx.stroke(path); ctx.restore();
  }
  const source = new CanvasSource({ resource: canvas, resolution: 2 });
  cached = { full: new Texture({ source, frame: new Rectangle(0,0,24,24) }), empty: new Texture({ source, frame: new Rectangle(24,0,24,24) }) };
  return cached;
}

/** Fixed sprite capacity; change clipped UVs/text only when health changes. */
export class PlayerHealth extends Container {
  private readonly hearts: { root: Container; fill: Sprite; texture: Texture }[] = [];
  private readonly value = new Text({ text: '', style: { fontFamily: 'system-ui', fontSize: 16, fontWeight: 'bold', fill: 0xf7d8d7, stroke: { color: 0x160e0a, width: 3 } } });
  private hp = NaN;
  private maximum = NaN;
  private language = '';
  constructor() {
    super(); this.eventMode = 'none';
    const textures = heartTextures();
    for (let i=0;i<5;i++) {
      const root = new Container(), background = new Sprite(textures.empty);
      const texture = new Texture({ source: textures.full.source, frame: new Rectangle(0,0,24,24), dynamic: true });
      const fill = new Sprite(texture); root.addChild(background,fill); root.scale.set(16/24);
      this.addChild(root); this.hearts.push({ root, fill, texture });
    }
    this.value.y = -1; this.addChild(this.value);
  }
  update(hp: number, maxHp: number) {
    const language = getLanguage();
    if (hp === this.hp && maxHp === this.maximum && language === this.language) return;
    this.language = language;
    this.hp = hp; this.maximum = maxHp;
    const { fills, numeric, label } = healthDisplay(hp,maxHp);
    for (let i=0;i<5;i++) {
      const heart = this.hearts[i]; heart.root.visible = i<fills.length;
      if (!heart.root.visible) continue;
      heart.root.x = numeric ? 0 : i*18;
      heart.fill.visible = fills[i]>0;
      if (heart.fill.visible) { heart.texture.frame.width = 24*fills[i]; heart.texture.update(); }
    }
    this.value.visible = numeric;
    if (numeric) { this.value.text = label.replace(/HP$/, t("HP")); this.value.x = 22; }
    const width = numeric ? 22+this.value.width : Math.max(0,fills.length*18-2);
    this.pivot.x = width/2;
  }
  override destroy(options?: Parameters<Container['destroy']>[0]) {
    super.destroy(options);
    for (const heart of this.hearts) heart.texture.destroy(false);
  }
}
