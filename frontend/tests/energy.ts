import { Application, Container } from 'pixi.js';
import { CombatVfx } from '../src/CombatVfx';
import { energyTextures } from '../src/EnergyTextures';

const app = new Application();
await app.init({ width: 360, height: 205, background: '#160e0a', antialias: true, resolution: 2 });
document.getElementById('canvas')!.appendChild(app.canvas);
const vfx = new CombatVfx(), bolt = vfx.createProjectile();
app.stage.addChild(bolt, vfx.layer);
const actor = new Container(); actor.position.set(64, 106);
const actors = new Map([[1, { body: actor }]]);
const hit = { id: 1, x: 251, y: 106, angle: 0, damage: 125, tick: 0, boss: 0, kind: 0 };
const result = document.getElementById('result')!;
let started = 0, running = false, impacted = false, previous = 0;
function replay() { vfx.reset(); started = performance.now(); previous = started; impacted = false; running = true; vfx.fire(1, 99, 106, 0); }
function draw(t: number, dt: number) {
  bolt.visible = t >= .17 && t < .42; bolt.position.set(99 + 153 * Math.max(0, Math.min(1, (t - .17) / .25)), 106);
  if (t >= .42 && !impacted) { vfx.hit(hit, t - .42, 290, 106); impacted = true; }
  vfx.update(dt, actors); result.textContent = JSON.stringify({ timeMs: Math.round(t * 1000), ...vfx.stats }, null, 2);
}
app.ticker.add(() => {
  if (!running) return;
  const now = performance.now(), t = (now - started) / 1000; draw(t, (now - previous) / 1000); previous = now;
  (document.getElementById('timeline') as HTMLInputElement).value = String(t * 1000);
  if (t >= .85) running = false;
});
document.getElementById('replay')!.onclick = replay;
document.getElementById('timeline')!.oninput = event => {
  running = false; vfx.reset(); impacted = false;
  const t = Number((event.target as HTMLInputElement).value) / 1000;
  vfx.fire(1, 99, 106, 0, t); draw(t, 0);
};
document.getElementById('stress')!.onclick = () => {
  running = false; vfx.reset(); bolt.visible = false;
  const atlas = energyTextures();
  for (let i = 0; i < 300; i++) vfx.hit(hit);
  const saturated = vfx.stats;
  vfx.update(.5, actors);
  for (let cycle = 0; cycle < 100; cycle++) { for (let i = 0; i < 300; i++) vfx.hit(hit); vfx.update(.5, actors); }
  vfx.reset();
  const fresh = new CombatVfx({ scale: .8, impactDuration: .5, maxImpacts: 64, damageNumbers: false });
  fresh.layer.destroy({ children: true, texture: false });
  const passed = saturated.impacts === 96 && vfx.stats.impactAllocated === 96 && vfx.stats.impacts === 0 && energyTextures() === atlas && !atlas.bolt.texture.destroyed;
  result.textContent = JSON.stringify({ passed, saturated, after100Cycles: vfx.stats, sharedAtlasSurvivedRemount: !atlas.bolt.texture.destroyed }, null, 2);
};
replay();
