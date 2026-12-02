import { Application, Container } from 'pixi.js';
import { Fly, flyTextures } from '../src/Fly';
import { SymbioteVfx, symbioteTextures } from '../src/SymbioteVfx';

const app = new Application(); await app.init({ width: 900, height: 360, background: '#160e0a', antialias: true, preference: 'webgl' });
document.getElementById('canvas')!.appendChild(app.canvas);
const art = await symbioteTextures(), effects = new SymbioteVfx(art);
const body = new Container(), visual = new Fly(await flyTextures(), 4);
body.position.set(130, 180); body.addChild(visual);
const actors = new Map([[1, { body, visual }]]), bolt = effects.createProjectile(); bolt.visible = false;
app.stage.addChild(body, bolt, effects.layer);
const impact = { id: 1, x: 680, y: 180, angle: 0, damage: 2.4, tick: 0, boss: 0, kind: 5 };
let elapsed = 2, hit = false, paused = false;
function render(dt: number) {
  visual.update(dt, 0, true, effects.recoilFor(1), effects.options.recoilDistance, effects.options.recoilDegrees);
  bolt.visible = elapsed >= 0 && elapsed < .46;
  if (bolt.visible) { bolt.position.set(165 + elapsed * 1120, 180); effects.updateProjectile(bolt, elapsed, 1120); }
  if (!hit && elapsed >= .46 && elapsed < 1) { hit = true; effects.hit(impact, elapsed - .46); }
  effects.update(dt, actors);
}
document.getElementById('fire')!.onclick = () => { elapsed = 0; hit = false; paused = false; effects.reset(); effects.fire(1, body.x, body.y, 0); };
document.getElementById('timeline')!.oninput = event => {
  paused = true; elapsed = Number((event.target as HTMLInputElement).value) / 1000; hit = true;
  effects.reset(); effects.fire(1, body.x, body.y, 0); effects.update(elapsed, actors);
  if (elapsed >= .46) effects.hit(impact, elapsed - .46);
  render(0);
};
app.ticker.add(t => { if (!paused) { const dt = t.deltaMS / 1000; elapsed += dt; render(dt); } });
document.getElementById('checks')!.onclick = async () => {
  const checks: Record<string, boolean> = {}, probe = new SymbioteVfx(art);
  for (let i = 0; i < 150; i++) probe.hit(impact);
  checks.impactsBounded = probe.stats.impacts === 96 && probe.stats.impactAllocated === 96;
  for (let id = 1; id <= 50; id++) probe.fire(id, 0, 0, 0);
  checks.muzzlesBounded = probe.stats.muzzles === 32 && probe.stats.muzzleAllocated === 32;
  probe.reset(); probe.fire(1, 0, 0, 0); probe.fire(1, 0, 0, 0);
  checks.coalesced = probe.stats.muzzles === 1;
  visual.hit(Math.PI); visual.update(.04, 0, true); probe.update(.1, actors);
  const muzzle = probe.layer.children.find(c => c.visible)!;
  checks.attached = Math.abs(muzzle.x - body.x - visual.x - 35) < .001 && Math.abs(muzzle.y - body.y - visual.y) < .001;
  probe.update(.14, actors); checks.recoilStartsAfterCharge = probe.stats.muzzles === 0 && probe.recoilFor(1) > 0;
  probe.update(1, actors); checks.recoilExpires = probe.recoilFor(1) === 0;
  probe.fire(1, 0, 0, 0); probe.update(.01, new Map()); checks.departedOwnerClears = probe.stats.muzzles === 0;
  for (let cycle = 0; cycle < 30; cycle++) { for (let i = 0; i < 150; i++) probe.hit(impact); probe.update(1, actors); }
  checks.reusedAndExpired = probe.stats.impactAllocated === 96 && probe.stats.impacts === 0;
  probe.hit(impact); probe.update(.12, actors);
  const burst = probe.layer.children.find(c => c.visible)!;
  checks.puddleAndSplat = burst.children[0].alpha > 0 && burst.children[1].alpha > 0 && burst.children.length === 15;
  probe.reset(); checks.resetHidesEverything = probe.layer.children.every(c => !c.visible);
  const shot = probe.createProjectile(); shot.position.set(500, 100); shot.rotation = .8;
  probe.updateProjectile(shot, .1, 1000); checks.wobbleKeepsAuthoritativeCenter = shot.x === 500 && shot.y === 100 && shot.rotation === .8 && shot.children.length === 8;
  probe.updateProjectile(shot, 0, 1000); checks.trailsResetOnReuse = shot.children.slice(1).every(s => s.alpha === 0);
  shot.destroy({ children: true, texture: false }); probe.layer.destroy({ children: true, texture: false });
  for (let i = 0; i < 20; i++) {
    const remount = new SymbioteVfx(await symbioteTextures()), projectile = remount.createProjectile();
    projectile.destroy({ children: true, texture: false }); remount.layer.destroy({ children: true, texture: false });
  }
  checks.cachedAtlasSurvives = await symbioteTextures() === art && Object.values(art).every(t => !t.destroyed && !t.source.destroyed);
  document.getElementById('result')!.textContent = JSON.stringify({ passed: Object.values(checks).every(Boolean), checks }, null, 2);
};
document.getElementById('result')!.textContent = 'Ready';
