import { Assets, Container, Graphics, Sprite, Texture, type Application } from 'pixi.js';
import { CombatVfx } from '../CombatVfx';
import { VoltVfx, voltTextures } from '../VoltVfx';
import { SymbioteVfx, symbioteTextures } from '../SymbioteVfx';
import { energyTextures, frostTextures } from '../EnergyTextures';
import { projectileDefinition, projectilePool, ProjectileStyle, isContinuousImpact } from '../projectiles.mjs';
import { ContinuousHitVfx } from '../ContinuousHitVfx';
import { aceBolt, AceTracerVfx } from '../AceTracerVfx';
import { AceDiscVfx } from '../AceDiscVfx';
import type { Shot, Impact } from '../store';
import type { DisplayActor, Lifecycle, Registry, ViewFrame } from './types';
import { viewRegistry } from './registry.mjs';

type Effects = CombatVfx | VoltVfx | SymbioteVfx;
interface ProjectileView extends Lifecycle<void> {
  effects?: Effects;
  create(): Container;
  place(sprite: Container, shot: Shot, age: number): void;
}
let bulletTexture: Promise<Texture> | undefined;
function hostileTexture() {
  return bulletTexture ??= Assets.load<Texture>('/assets/projectile.png').catch(() => {
    // Independent of a mount's renderer: an in-flight load may finish after unmount.
    const canvas = document.createElement('canvas'); canvas.width = canvas.height = 12;
    const context = canvas.getContext('2d')!;
    context.fillStyle = '#fff'; context.beginPath(); context.arc(6, 6, 5, 0, Math.PI * 2); context.fill();
    return Texture.from(canvas);
  });
}
const noop = () => {};
function ordinary(effects: Effects): ProjectileView {
  let destroyed = false;
  return { effects, create: () => effects.createProjectile(), place: noop, update: noop,
    reset: () => { if (!destroyed) effects.reset(); }, destroy: () => {
      if (destroyed) return; destroyed = true;
      effects.reset(); effects.layer.destroy({ children: true, texture: false });
    } };
}
// Pool compatibility is separate from style ID: Queen/Ace and the two Volt styles share rigs.
export const projectileViews: Registry<string, Application, ProjectileView> = viewRegistry([
  { id: 'energy', load: async () => energyTextures(), create: () => ordinary(new CombatVfx()) },
  { id: 'ice', load: async () => frostTextures(), create: () => ordinary(new CombatVfx({}, true)) },
  { id: 'volt', load: voltTextures, create: (art: Awaited<ReturnType<typeof voltTextures>>) => {
    const effects = new VoltVfx(art), view = ordinary(effects);
    view.place = (sprite, shot, age) => effects.updateProjectile(sprite, age, Math.hypot(shot.vx, shot.vy), projectileDefinition(shot.kind).empowered);
    return view;
  } },
  { id: 'slime', load: symbioteTextures, create: (art: Awaited<ReturnType<typeof symbioteTextures>>) => {
    const effects = new SymbioteVfx(art), view = ordinary(effects);
    view.place = (sprite, shot, age) => effects.updateProjectile(sprite, age, Math.hypot(shot.vx, shot.vy));
    return view;
  } },
]);

export class ProjectileViews implements Lifecycle<ViewFrame> {
  readonly layer = new Container();
  private readonly continuousHits = new ContinuousHitVfx();
  private readonly ace = new AceTracerVfx();
  private readonly discs = new AceDiscVfx();
  private readonly active = new Map<number, { sprite: Container; view: ProjectileView; pool: number }>();
  private readonly unused: Container[][] = [[], [], [], [], [], [], [], [], []];
  private readonly styles = new Map<number, ProjectileView>();
  private readonly modules: ProjectileView[] = [];
  private readonly hostile: ProjectileView;
  private destroyed = false;
  private constructor(private readonly stage: Container, texture: Texture) {
    this.hostile = { create: () => {
      const sprite = new Sprite(texture); sprite.anchor.set(.5); sprite.tint = 0xff6c62; sprite.width = sprite.height = 14; return sprite;
    }, place: noop, update: noop, reset: noop, destroy: noop };
  }
  static async load(app: Application, stage: Container = app.stage) {
    const create = await ProjectileViews.loadResources();
    return () => create(app, stage);
  }
  static async loadResources() {
    const [definitions, texture] = await Promise.all([projectileViews.load(), hostileTexture()]);
    return (app: Application, stage: Container = app.stage) => {
      const session = new ProjectileViews(stage, texture);
      for (const definition of definitions) session.modules.push(definition.create(app));
      for (const style of Object.values(ProjectileStyle)) {
        const family = projectileDefinition(style);
        // Explicit registry key is carried by the birth definition, never a numeric range.
        const key = family.effect;
        const index = definitions.findIndex(d => d.id === key);
        if (index < 0) throw new Error('Missing projectile view');
        session.styles.set(style, style === ProjectileStyle.snow ? {
          effects: session.modules[index].effects,
          create: () => new Graphics().circle(0, 0, 12).fill(0x74cce8).circle(-2, -2, 9).fill(0xf1fcff).circle(-4, -4, 3).fill(0xffffff),
          place: sprite => { sprite.scale.set(1); }, update: noop, reset: noop, destroy: noop,
        } : style === ProjectileStyle.spore ? {
          effects: session.modules[index].effects,
          create: () => new Graphics().circle(0, 0, 13).fill({ color: 0xb94fda, alpha: .4 }).circle(0, 0, 8).fill(0xa34bba)
            .circle(1, -2, 4).fill(0xff9bdb).circle(-7, 5, 3).fill(0xd77deb).circle(6, 6, 3).fill(0xdb92e6),
          place: (sprite, _shot, age) => { sprite.scale.set(1 + .12 * Math.sin(age * 19)); sprite.rotation = age * 3; },
          update: noop, reset: noop, destroy: noop,
        } : style === ProjectileStyle.aceEcho ? {
          effects: session.modules[index].effects,
          create: () => new Graphics().poly([-54, 0, -23, -8, 5, -5, 15, 0, 5, 5, -23, 8]).fill({ color: 0x9575ff, alpha: .48 })
            .poly([-39, 0, -17, -4, 5, -4, 12, 0, 5, 4, -17, 4]).fill(0x8fe8ff).ellipse(5, 0, 6, 2.2).fill(0xf6f1ff),
          place: (sprite, _shot, age) => { sprite.alpha = .85 + .15 * Math.sin(age * 45); },
          update: noop, reset: noop, destroy: noop,
        } : style === ProjectileStyle.guidedAce || style === ProjectileStyle.tracer || style === ProjectileStyle.fanTracer ? {
          effects: session.modules[index].effects,
          create: aceBolt,
          place: (sprite, shot, age) => {
            const scale = shot.kind === ProjectileStyle.tracer ? 1.55 : shot.kind === ProjectileStyle.fanTracer ? .7 : .79;
            sprite.scale.set(scale * (1 + .075 * Math.sin(age * 36)), scale);
          },
          update: noop, reset: noop, destroy: noop,
        } : session.modules[index]);
      }
      return session;
    };
  }
  mountEffects() {
    for (const module of this.modules) this.stage.addChild(module.effects!.layer);
    this.stage.addChild(this.continuousHits.layer, this.ace.layer, this.discs.layer, this.ace.overlay);
  }
  hit(hit: Impact, age = 0, x = hit.x, y = hit.y) {
    if (isContinuousImpact(hit)) this.continuousHits.hit(hit, age, x, y);
    else this.effects(hit.kind).hit(hit, age, x, y);
    if (hit.kind === ProjectileStyle.aceDisc) this.discs.hit(hit, age);
    if (hit.kind === ProjectileStyle.tracer || hit.kind === ProjectileStyle.fanTracer || hit.kind === ProjectileStyle.tracerBurst)
      this.ace.hit(hit, age);
  }
  get impactStats() { return this.continuousHits.stats; }
  effects(style: number): Effects {
    const view = this.styles.get(style);
    if (!view?.effects) throw new Error('Unknown projectile view');
    return view.effects;
  }
  updateEffects(dt: number, actors: ReadonlyMap<number, DisplayActor>) {
    this.continuousHits.update(dt);
    this.ace.updateBursts(dt);
    for (const module of this.modules) module.effects!.update(dt, actors);
  }
  update(c: ViewFrame) {
    this.ace.updateMarks(c);
    this.discs.update(c);
    for (const [id, shot] of c.world.shots) {
      let entry = this.active.get(id);
      if (!entry) {
        const pool = projectilePool(shot.team, shot.kind), view = shot.team ? this.hostile : this.styles.get(shot.kind)!;
        const sprite = this.unused[pool].pop() ?? view.create();
        if (!shot.team) sprite.scale.set(view.effects?.options.scale ?? 1);
        sprite.visible = true; this.layer.addChild(sprite);
        entry = { sprite, view, pool }; this.active.set(id, entry);
      }
      const { sprite, view } = entry;
      sprite.rotation = shot.team ? 0 : Math.atan2(shot.vy, shot.vx);
      const age = (c.world.motionTick - shot.tick) / 60 + c.flightExtrapolation;
      sprite.position.set(shot.x + shot.vx * age, shot.y + shot.vy * age);
      view.place(sprite, shot, (c.world.motionTick - shot.born) / 60 + c.flightExtrapolation);
    }
    for (const [id, entry] of this.active) if (!c.world.shots.has(id)) {
      entry.sprite.visible = false; this.unused[entry.pool].push(entry.sprite); this.active.delete(id);
    }
  }
  reset() {
    for (const entry of this.active.values()) { entry.sprite.visible = false; this.unused[entry.pool].push(entry.sprite); }
    this.active.clear(); this.resetEffects();
  }
  resetEffects() { for (const module of this.modules) module.reset(); this.continuousHits.reset(); this.ace.reset(); this.discs.reset(); }
  destroy() {
    if (this.destroyed) return; this.destroyed = true;
    this.reset(); for (const module of this.modules) module.destroy();
    this.layer.destroy({ children: true, texture: false });
    this.continuousHits.layer.destroy({ children: true, texture: false });
    this.ace.destroy();
    this.discs.layer.destroy({ children: true });
  }
}
