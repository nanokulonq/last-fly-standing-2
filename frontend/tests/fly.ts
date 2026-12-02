import { Application, Container, Sprite, Text } from 'pixi.js';
import { Fly, flyTextures } from '../src/Fly';
import { CombatVfx } from '../src/CombatVfx';
import { VoltVfx, voltTextures } from '../src/VoltVfx';
import { SymbioteVfx, symbioteTextures } from '../src/SymbioteVfx';
import { PlayerHitVfx } from '../src/PlayerHitVfx';
import { energyTextures } from '../src/EnergyTextures';

const app = new Application();
await app.init({ width: 960, height: 240, background: '#160e0a', antialias: true, resolution: 2, preference: 'webgl' });
document.getElementById('canvas')!.appendChild(app.canvas);
const textures = await flyTextures(), vfx = new CombatVfx(), ice = new CombatVfx({}, true), volt = new VoltVfx(await voltTextures());
const slime = new SymbioteVfx(await symbioteTextures());
const hitVfx = new PlayerHitVfx();
const actors = new Map<number, { body: Container; visual: Fly }>();
for (let i = 0; i < 6; i++) {
  const body = new Container(), visual = new Fly(textures, i - 1);
  body.position.set(80 + i * 160, 110); body.addChild(visual); app.stage.addChild(body);
  actors.set(i + 1, { body, visual });
  const label = new Text({ text: ['ORIGINAL', 'ACE', 'QUEEN', 'CRYO', 'VOLT', 'SYMBIOTE'][i], style: { fontFamily: 'system-ui', fontSize: 14, fill: 0xeeeeee } });
  label.anchor.set(.5); label.position.set(body.x, 215); app.stage.addChild(label);
}
app.stage.addChild(vfx.layer, ice.layer, volt.layer, slime.layer, hitVfx.layer);
const result = document.getElementById('result')!;
let direction = -Math.PI / 2, flying = true;
let frozen = false;
function hit(age = 0) {
  for (const { body, visual } of actors.values()) {
    visual.hit(direction, age);
    hitVfx.hit({ player: 1, x: body.x - Math.cos(direction) * 20, y: body.y - Math.sin(direction) * 20, angle: direction, damage: 2.5, tick: 0 }, age, body.x, body.y);
    visual.update(0, direction, flying);
  }
  hitVfx.update(0);
}
document.getElementById('hit')!.onclick = () => { frozen = false; hit(); };
document.getElementById('timeline')!.oninput = event => {
  frozen = true; hitVfx.reset();
  const age = Number((event.target as HTMLInputElement).value) / 1000;
  for (const { visual } of actors.values()) visual.reset();
  hit(age); result.textContent = `Hit stagger: ${Math.round(age * 1000)} ms`;
};
document.getElementById('turn')!.onclick = () => { direction += Math.PI / 2; };
document.getElementById('flight')!.onclick = () => { flying = !flying; };
document.getElementById('shoot')!.onclick = () => {
  for (const [id, actor] of actors) (id === 6 ? slime : id === 5 ? volt : id === 4 ? ice : vfx).fire(id, actor.body.x, actor.body.y, direction);
};
app.ticker.add(ticker => {
  if (frozen) return;
  const dt = ticker.deltaMS / 1000;
  for (const [id, { visual }] of actors) {
    const effects = id === 6 ? slime : id === 5 ? volt : id === 4 ? ice : vfx;
    visual.update(dt, direction, flying, effects.recoilFor(id), effects.options.recoilDistance, effects.options.recoilDegrees);
  }
  vfx.update(dt, actors); ice.update(dt, actors); volt.update(dt, actors); slime.update(dt, actors); hitVfx.update(dt);
});

document.getElementById('verify')!.onclick = async () => {
  const checks: Record<string, boolean> = {};
  let mirrorError = 0;
  for (let kind = -1; kind < 5; kind++) {
    const skin = textures.skins[kind] ?? textures, actor = new Container(), fly = new Fly(textures, kind);
    actor.position.set(140, 100); actor.addChild(fly); app.stage.addChild(actor);
    const prefix = ['original', 'ace', 'queen', 'cryo', 'volt', 'symbiote'][kind + 1];
    checks[`${prefix}.threeSprites`] = fly.children.length === 3 && fly.children.every(s => s instanceof Sprite);
    checks[`${prefix}.correctSkin`] = fly.body.texture === skin.body && fly.leftWing.texture === skin.wing && fly.rightWing.texture === skin.wing;
    checks[`${prefix}.svgDimensions`] = skin.body.width === 240 && skin.body.height === 240 && skin.wing.width === 120 && skin.wing.height === 150;
    checks[`${prefix}.wingDimensions`] = [fly.leftWing, fly.rightWing].every(w => Math.abs(w.width - 40.8) < 1e-9 && Math.abs(w.height - 51) < 1e-9);
    checks[`${prefix}.hinges`] = [fly.leftWing, fly.rightWing].every(w => Math.abs(w.anchor.x - .9) < 1e-9 && Math.abs(w.anchor.y - .08) < 1e-9);
    // Aim must turn immediately, including with a paused clock, after death and across the angle seam.
    checks[`${prefix}.immediateAimFacing`] = true;
    for (const flying of [true, false]) for (const angle of [0, Math.PI, -Math.PI + .1, -Math.PI / 2]) {
      fly.update(0, angle, flying, .5, 5, 7);
      checks[`${prefix}.immediateAimFacing`] &&= Math.abs(fly.rotation - (angle + Math.PI / 2 - 7 * Math.PI / 180 * .5)) < 1e-9;
    }
    for (let frame = 0; frame < 120; frame++) {
      fly.update(1 / 120, frame / 120 * Math.PI * 2, true, .5, 5, 7);
      const lp = fly.leftWing.toGlobal({ x: -108, y: 138 }), rp = fly.rightWing.toGlobal({ x: -108, y: 138 });
      const l = fly.toLocal(lp), r = fly.toLocal(rp);
      mirrorError = Math.max(mirrorError, Math.abs(l.x + r.x), Math.abs(l.y - r.y));
    }
    const effect = kind === 4 ? new SymbioteVfx(await symbioteTextures()) : kind === 3 ? new VoltVfx(await voltTextures()) : new CombatVfx({}, kind === 2);
    fly.update(0, 0, true, 1, 5, 7);
    // A real hit stagger composes with recoil while the muzzle retains shot aim.
    fly.hit(Math.PI); fly.update(.04, 0, true, 1, 5, 7);
    effect.fire(1, actor.x, actor.y, 0); effect.update(.04, new Map([[1, { body: actor, visual: fly }]]));
    const muzzle = effect.layer.children.find(c => c.visible)!;
    checks[`${prefix}.muzzleFollowsVisualAndAim`] = Math.abs(muzzle.x - actor.x - fly.x - 35) < 1e-4 && Math.abs(muzzle.y - actor.y - fly.y) < 1e-4 && muzzle.rotation === 0;
    checks[`${prefix}.actorCenterUnchanged`] = actor.x === 140 && actor.y === 100 && actor.rotation === 0;
    fly.hit(Math.PI);
    fly.update(.04, .5, true, .5, 5, 7, 0x80ffae);
    checks[`${prefix}.staggerComposesWithFlightAndRecoil`] = fly.stagger.x < 0 && fly.body.scale.x < .34 && fly.body.scale.y > .34
      && Math.abs(fly.rotation - (.5 + Math.PI / 2 - 7 * Math.PI / 180 * .5 + fly.stagger.rotation)) < 1e-9
      && fly.body.tint !== 0x80ffae && fly.leftWing.rotation === -fly.rightWing.rotation && actor.x === 140 && actor.y === 100;
    const bodyTint = 0x80ffae;
    for (let i = 0; i < 100; i++) { fly.hit(i % 2 ? Math.PI : 0); fly.update(.02, 0, true); }
    checks[`${prefix}.repeatedHitsAreBounded`] = Math.hypot(fly.x, fly.y - fly.motion.bob) <= 14;
    fly.update(.5, 0, true, 0, 0, 0, bodyTint);
    checks[`${prefix}.staggerRestoresBaseTintAndScale`] = fly.body.tint === bodyTint && fly.leftWing.tint === 0xffffff
      && fly.rightWing.tint === 0xffffff && fly.scale.x === 1 && fly.scale.y === 1 && fly.stagger.x === 0;
    effect.layer.destroy({ children: true, texture: false }); fly.reset();
    checks[`${prefix}.resetClearsPose`] = fly.rotation === 0 && fly.motion.time === 0 && fly.x === 0 && fly.y === 0
      && fly.scale.x === 1 && fly.scale.y === 1 && fly.body.tint === 0xffffff && fly.stagger.flash === 0;
    const children = [...fly.children]; fly.setKind((kind + 1) % 5);
    checks[`${prefix}.skinSwapReusesSprites`] = children.every((s, i) => s === fly.children[i]);
    fly.scale.set(.4); fly.hit(0); fly.update(.04, 0, true, 0, 0, 0, 0xffc56c);
    checks[`${prefix}.callerScaleSurvivesStagger`] = fly.scale.x === .4 && fly.scale.y === .4;
    fly.update(.5, 0, true, 0, 0, 0, 0xffc56c);
    checks[`${prefix}.helperScaleAndTintSurviveRecovery`] = fly.scale.x === .4 && fly.scale.y === .4 && fly.body.tint === 0xffc56c;
    actor.destroy({ children: true, texture: false });
  }
  checks.mirroredWings = Number.isFinite(mirrorError) && mirrorError < 1e-4;
  for (let i = 0; i < 100; i++) {
    for (let kind = -1; kind < 5; kind++) new Fly(textures, kind).destroy({ children: true, texture: false });
  }
  checks.cachedTexturesSurviveRemount = await flyTextures() === textures && [textures, ...textures.skins].every(s =>
    !s.body.destroyed && !s.wing.destroyed && !s.body.source.destroyed && !s.wing.source.destroyed);
  const pool = new PlayerHitVfx(), atlas = energyTextures();
  const damage = { player: 1, x: 40, y: 80, angle: 0, damage: .5, tick: 0 };
  for (let cycle = 0; cycle < 100; cycle++) {
    for (let i = 0; i < 300; i++) pool.hit(damage);
    checks.hitPoolBounded = pool.stats.active === 64 && pool.stats.allocated === 64;
    pool.update(.5);
  }
  checks.hitPoolReusedAndExpired = pool.stats.active === 0 && pool.stats.allocated === 64;
  pool.hit(damage); pool.reset(); checks.hitPoolReset = pool.stats.active === 0;
  pool.layer.destroy({ children: true, texture: false });
  for (let i = 0; i < 20; i++) {
    const fresh = new PlayerHitVfx(); fresh.hit(damage); fresh.layer.destroy({ children: true, texture: false });
  }
  checks.hitAtlasSurvivesRemount = energyTextures() === atlas && !atlas.hitStar.texture.destroyed && !atlas.hurtGlyphs.get('0')!.texture.source.destroyed;
  result.textContent = JSON.stringify({ passed: Object.values(checks).every(Boolean), checks, mirrorError }, null, 2);
};
result.textContent = 'Ready. Compare all class skins, turn aim, shoot, or run verification.';
