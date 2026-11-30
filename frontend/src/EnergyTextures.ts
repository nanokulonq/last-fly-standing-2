import { CanvasSource, Rectangle, Texture } from 'pixi.js';

type Tile = { texture: Texture; width: number; height: number };
let cached: ReturnType<typeof bake> | undefined;
let frostCached: ReturnType<typeof bake> | undefined;
/** One CPU rasterization/upload source for all arenas; never destroy on remount. */
export function energyTextures() { return cached ??= bake(); }
export function frostTextures() { return frostCached ??= bake(true); }

function bake(ice = false) {
  const canvas = document.createElement('canvas'); canvas.width = 1024; canvas.height = 2048;
  const ctx = canvas.getContext('2d')!; ctx.scale(2, 2);
  const source = new CanvasSource({ resource: canvas, resolution: 2 });
  let x = 2, y = 2, row = 0;
  function tile(width: number, height: number, draw: () => void): Tile {
    if (x + width + 2 > 512) { x = 2; y += row + 4; row = 0; }
    if (y + height > 1024) throw new Error('Energy atlas overflow');
    ctx.save(); ctx.translate(x + width / 2, y + height / 2); draw(); ctx.restore();
    const texture = new Texture({ source, frame: new Rectangle(x, y, width, height) });
    x += width + 4; row = Math.max(row, height); return { texture, width, height };
  }
  function path(d: string, fill: string, stroke?: string, width = 2) {
    const p = new Path2D(d); ctx.fillStyle = fill; ctx.fill(p);
    if (stroke) { ctx.strokeStyle = stroke; ctx.lineWidth = width; ctx.stroke(p); }
  }
  function ellipse(rx: number, ry: number, fill: string, cx = 0) {
    ctx.beginPath(); ctx.ellipse(cx, 0, rx, ry, 0, 0, Math.PI * 2); ctx.fillStyle = fill; ctx.fill();
  }
  // Original energy_shot.html paths and normal alpha compositing (no added glow).
  const bolt = tile(ice ? 100 : 72, ice ? 40 : 30, () => {
    ctx.translate(23, 0);
    if (ice) {
      ctx.globalAlpha = .22; path('M-62 0Q-32 -18 -3 -16Q17 -10 26 0Q17 10 -3 16Q-32 18 -62 0Z', '#69d4ff'); ctx.globalAlpha = 1;
      path('M-46 0Q-19 -12 2 -11Q18 -6 26 0Q18 6 2 11Q-19 12 -46 0Z', '#5ac8f3', '#2d84b0');
      path('M-29 0Q-11 -6 5 -6Q15 -3 20 0Q15 3 5 6Q-11 6 -29 0Z', '#effcff');
      ctx.strokeStyle = '#dff9ff'; ctx.lineWidth = 2.5; ctx.stroke(new Path2D('M-52 -8L-36 -8M-56 7L-38 6')); return;
    }
    ctx.globalAlpha = .38; path('M-56 0Q-26 -13 0 -12Q17 0 0 12Q-28 10 -56 0Z', '#0284c7'); ctx.globalAlpha = 1;
    path('M-36 0Q-10 -10 3 -8Q16 0 3 8Q-12 8 -36 0Z', '#38bdf8', '#0369a1');
    ellipse(9, 5, '#ecfeff', 3);
  });
  const charge = tile(50, 50, () => {
    ctx.globalAlpha = .18; ellipse(19, 19, '#38bdf8'); ctx.globalAlpha = 1;
    ellipse(11, 11, ice ? '#dff9ff' : '#0284c7'); ctx.strokeStyle = '#7dd3fc'; ctx.lineWidth = 2; ctx.stroke();
    ellipse(6, 6, '#ecfeff'); ctx.strokeStyle = '#38bdf8'; ctx.lineWidth = 2.5;
    ctx.stroke(new Path2D('M-23 0H-14M14 0H23M0 -23V-14M0 14V23'));
  });
  const star = tile(74, 74, () => {
    if (ice) { ctx.globalAlpha = .27; ellipse(24,24,'#8bdfff'); ctx.translate(-12,-7); ellipse(13,13,'#a8e8ff'); ctx.translate(23,12); ellipse(15,15,'#a8e8ff'); ctx.globalAlpha = 1; }
    else path('M-30 -17L-9 -6 -15 -33 1 -12 18 -25 12 -5 33 0 12 9 23 25 0 15 -13 30 -9 10 -34 13Z', '#38bdf8', '#0369a1');
  });
  const core = tile(28, 28, () => {
    if (ice) { ctx.globalAlpha=.8; ellipse(12,12,'#e9fbff'); ctx.globalAlpha=1; ellipse(6,6,'#ffffff'); }
    else path('M-12 0L0 -12 12 0 0 12Z', '#ecfeff');
  });
  const hitStar = tile(74, 74, () => path('M-29 -13L-8 -7 -14 -31 2 -12 19 -23 12 -4 32 3 12 10 20 29 0 14 -18 27 -12 9 -33 12Z', '#ffad47', '#d84c32'));
  const particle = tile(ice ? 26 : 16, ice ? 26 : 8, () => {
    if (!ice) { path('M-4 0L0 -2 7 0 0 2Z', '#ffffff'); return; }
    for (const [color,width] of [['#55b6df',2.5],['#effcff',1.25]] as const) {
      ctx.strokeStyle = color; ctx.lineWidth = width; ctx.lineCap = 'round';
      for (let i=0;i<6;i++) { ctx.save(); ctx.rotate(i*Math.PI/3); ctx.stroke(new Path2D('M0 0V-10M-3.2 -7L0 -4.5 3.2 -7')); ctx.restore(); }
    }
  });
  const frostParticle = tile(10, 8, () => { ellipse(3.8,2.1,'#8cdef8'); ellipse(2,1.1,'#effcff',.5); });
  const timurFlash = tile(100, 180, () => {
    ctx.translate(-70, -85);
    path('M48 72Q24 78 28 111L40 120 44 131 96 131 101 120 110 112Q115 80 91 72Z', '#fff5ed', '#292c20', 3);
  });
  // Prebaked radii preserve the original 3-unit stroke while the ring expands.
  const rings = Array.from({ length: 32 }, (_, i) => {
    const radius = 13 + 40 * i / 31, size = Math.ceil(radius * 2 + 6);
    return tile(size, size, () => {
      ctx.beginPath(); ctx.arc(0, 0, radius, 0, Math.PI * 2);
      ctx.strokeStyle = ice ? '#86dbff' : '#38bdf8'; ctx.lineWidth = ice ? 1.7 : 3; ctx.stroke();
    });
  });
  const glyphs = new Map<string, Tile>();
  for (const char of '0123456789−.') glyphs.set(char, tile(26, 34, () => {
    ctx.font = '900 24px system-ui'; ctx.textAlign = 'center'; ctx.textBaseline = 'alphabetic';
    ctx.strokeStyle = ice ? '#255b7c' : '#493219'; ctx.lineWidth = 3; ctx.fillStyle = ice ? '#eafcff' : '#f0a52e';
    ctx.strokeText(char, 0, 9); ctx.fillText(char, 0, 9);
  }));
  const hurtGlyphs = new Map<string, Tile>();
  for (const char of '0123456789−.') hurtGlyphs.set(char, tile(26, 34, () => {
    ctx.font = '900 24px system-ui'; ctx.textAlign = 'center'; ctx.textBaseline = 'alphabetic';
    ctx.strokeStyle = '#301c24'; ctx.lineWidth = 3; ctx.fillStyle = '#ff6868';
    ctx.strokeText(char, 0, 9); ctx.fillText(char, 0, 9);
  }));
  source.update();
  return { bolt, charge, star, core, hitStar, particle, frostParticle, rings, glyphs, hurtGlyphs, timurFlash };
}
