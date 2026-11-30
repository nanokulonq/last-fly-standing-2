import { Application, Container, Sprite } from 'pixi.js';
import { Fly, flyTextures } from '../src/Fly';
import { CombatVfx } from '../src/CombatVfx';

const app = new Application();
await app.init({ width: 320, height: 200, background: '#160e0a', antialias: true, resolution: 2, preference: 'webgl' });
document.getElementById('canvas')!.appendChild(app.canvas);
const textures = await flyTextures(), actor = new Container(), fly = new Fly(textures), vfx = new CombatVfx();
actor.position.set(140, 100); actor.addChild(fly); app.stage.addChild(actor, vfx.layer);
const actors = new Map([[1, { body: actor, visual: fly }]]), result = document.getElementById('result')!;
let direction = 0, flying = true;
document.getElementById('turn')!.onclick = () => { direction += Math.PI / 2; };
document.getElementById('flight')!.onclick = () => { flying = !flying; };
document.getElementById('shoot')!.onclick = () => vfx.fire(1, actor.x, actor.y, direction);
app.ticker.add(ticker => {
  const dt = ticker.deltaMS / 1000;
  fly.update(dt, direction, flying, vfx.recoilFor(1), vfx.options.recoilDistance, vfx.options.recoilDegrees);
  vfx.update(dt, actors);
});
document.getElementById('verify')!.onclick = async () => {
  const checks: Record<string, boolean> = {};
  checks.threeSprites = fly.children.length === 3 && fly.children.every(s => s instanceof Sprite);
  checks.sharedWingTexture = fly.leftWing.texture === fly.rightWing.texture;
  checks.svgTextureDimensions = textures.body.width === 240 && textures.body.height === 240
    && textures.wing.width === 120 && textures.wing.height === 150;
  checks.wingSpriteDimensions = [fly.leftWing, fly.rightWing].every(wing =>
    Math.abs(wing.width - 40.8) < 1e-9 && Math.abs(wing.height - 51) < 1e-9);
  checks.hingeAnchors = [fly.leftWing, fly.rightWing].every(w => Math.abs(w.anchor.x - .9) < 1e-9 && Math.abs(w.anchor.y - .08) < 1e-9);
  let mirrorError = 0;
  for (let frame = 0; frame < 120; frame++) {
    fly.update(1 / 120, frame / 120 * Math.PI * 2, true);
    // Matrix symmetry of the sprite tips, independent of root bob and heading.
    const lp = fly.leftWing.toGlobal({ x: -108, y: 138 }), rp = fly.rightWing.toGlobal({ x: -108, y: 138 });
    const l = fly.toLocal(lp), r = fly.toLocal(rp);
    mirrorError = Math.max(mirrorError, Math.abs(l.x + r.x), Math.abs(l.y - r.y));
    checks.finiteTransforms = Number.isFinite(l.x + l.y + r.x + r.y);
  }
  checks.mirroredWings = mirrorError < 1e-4;
  checks.facesAim = Math.abs(fly.rotation - (119 / 120 * Math.PI * 2 + Math.PI / 2)) < 1e-9;
  vfx.reset(); fly.update(0, 0, true, 1, 5, 7);
  vfx.fire(1, actor.x, actor.y, 0); vfx.update(.04, actors);
  const muzzle = vfx.layer.children.find(c => c.visible)!;
  checks.muzzleFollowsVisual = Math.abs(muzzle.x - actor.x - fly.x - 35) < 1e-4 && Math.abs(muzzle.y - actor.y - fly.y) < 1e-4;
  checks.authoritativeCenterUnchanged = actor.x === 140 && actor.y === 100 && actor.rotation === 0;
  vfx.reset(); fly.reset();
  checks.resetClearsPose = fly.rotation === 0 && fly.motion.time === 0 && fly.x === 0 && fly.y === 0;
  for (let i = 0; i < 100; i++) {
    const fresh = new Fly(await flyTextures()); fresh.destroy({ children: true, texture: false });
  }
  checks.cachedTexturesSurviveRemount = await flyTextures() === textures && !textures.body.destroyed && !textures.wing.destroyed;
  result.textContent = JSON.stringify({ passed: Object.values(checks).every(Boolean), checks, mirrorError }, null, 2);
};
result.textContent = 'Ready. Turn, shoot, toggle flight, or run verification.';
