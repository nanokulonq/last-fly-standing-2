import { Application } from 'pixi.js';
import { ArrowRain, arrowTextures } from '../src/ArrowRain';
import { Fly, flyTextures } from '../src/Fly';
import type { Arrow } from '../src/store';

const app = new Application();
await app.init({ width: 640, height: 240, background: '#160e0a', antialias: true, resolution: 2, preference: 'webgl' });
document.getElementById('canvas')!.appendChild(app.canvas);
const textures = await arrowTextures(), rain = new ArrowRain(textures), fly = new Fly(await flyTextures());
fly.update(0,-Math.PI/2,true); fly.position.set(80,120); app.stage.addChild(rain.layer,fly);
const arrows = new Map<number, Arrow>();
function sample(id: number, mode = 0): Arrow {
  const points = Array.from({ length: 18 }, (_, i) => {
    const n = Math.floor(i/2); return i%2 ? 120 + (mode ? Math.sin(n/8*Math.PI)*40 : 0) : 240+(id-1)*150-n*15;
  });
  return { id, mode, points, tick: 0, vx: 450, vy: 0, speed: 450 };
}
function show() { arrows.clear(); arrows.set(1,sample(1)); arrows.set(2,sample(2,1)); arrows.set(3,sample(3,2)); rain.update(arrows,0,0,1); }
show();
document.getElementById('stress')!.onclick = async () => {
  rain.reset(); arrows.clear();
  for (let id=1;id<=128;id++) arrows.set(id,sample(id,id%3));
  rain.update(arrows,0,0,1); const saturated = rain.stats;
  for (let cycle=0;cycle<100;cycle++) { rain.reset(); rain.update(arrows,cycle,0,1); }
  const after100Cycles = rain.stats;
  const straight = rain.layer.children[0], bent = rain.layer.children[1];
  // Each view retains one whole sprite and one fixed-topology mesh; only one is visible.
  const visibleCounts = rain.layer.children.map(view => view.children.filter(s => s.visible).length);
  const representations = visibleCounts.every(n => n === 1) && straight.children.length === 2 && bent.children.length === 2;
  const fresh = new ArrowRain(await arrowTextures()); fresh.update(new Map([[1,sample(1,1)]]),0,0,1);
  fresh.layer.destroy({ children: true, texture: false });
  const texturesSurvived = textures === await arrowTextures() && !textures.whole.destroyed;
  show();
  document.getElementById('result')!.textContent = JSON.stringify({ passed: saturated.allocated === 128 && after100Cycles.allocated === 128 && representations && texturesSurvived,
    saturated, after100Cycles, representations, texturesSurvived },null,2);
};
document.getElementById('result')!.textContent = 'Ready. Run pool verification.';
