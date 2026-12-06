import { Container } from 'pixi.js';
import { Fly, flyTextures } from '../Fly';
import { ClassVfx } from '../ClassVfx';
import { CryoSkillVfx } from '../CryoSkillVfx';
import { AceEchoVfx } from '../AceEchoVfx';
import { QueenVfx } from '../QueenVfx';
import { SymbiotePassiveVfx } from '../SymbiotePassiveVfx';
import { combatEvents, type Actor } from '../store';
import { VoltSkillVfx } from '../VoltSkillVfx';
import { VoltArcVfx } from '../VoltArcVfx';
import { voltTextures } from '../VoltVfx';
import { SymbioteSkillVfx, symbioteSkillTextures } from '../SymbioteSkillVfx';
import type { Lifecycle, Registry, ViewFrame } from './types';
import { viewRegistry } from './registry.mjs';
import { classDefinition, classDefinitions } from '../classDefinitions.mjs';

type Art = Awaited<ReturnType<typeof flyTextures>>;
export class ClassView {
  readonly visual: Fly;
  readonly effects: ClassVfx;
  private destroyed = false;
  constructor(art: Art, kind: number) { this.visual = new Fly(art, kind); this.effects = new ClassVfx(art); }
  update(actor: Actor, tick: number, dt: number, angle: number, playing: boolean, voltMax: number, mistRadius = 155, aceMax = 10) {
    this.visual.setKind(classDefinition(actor.kit.kind).skin);
    this.effects.update(actor, tick, dt, angle, playing, voltMax, mistRadius, aceMax);
  }
  reset() { this.visual.reset(); this.effects.reset(); }
  destroy() {
    if (this.destroyed) return; this.destroyed = true;
    this.visual.destroy({ children: true, texture: false });
    this.effects.root.destroy({ children: true, texture: false });
    this.effects.mist.destroy({ children: true, texture: false });
  }
}
export interface ClassModule extends Lifecycle<ViewFrame> {
  layer: Container;
  overlay?: Container;
  createActor(): ClassView;
}
// Global skill decoration has one bounded pool per arena, independent of actor count.
const skillModules = new Map([[3, {
  load: voltTextures,
  create: (art: Awaited<ReturnType<typeof voltTextures>>) => new VoltSkillVfx(art),
}]]);
export const classViews: Registry<number, void, ClassModule> = viewRegistry(classDefinitions.map(definition => {
  const skills = skillModules.get(definition.id);
  return {
    id: definition.id,
    load: () => Promise.all([flyTextures(), skills?.load(), definition.id === 4 ? symbioteSkillTextures() : undefined]),
    create: ([art, skillArt, symbioteArt]: [Art, Awaited<ReturnType<typeof voltTextures>> | undefined, Awaited<ReturnType<typeof symbioteSkillTextures>> | undefined]): ClassModule => {
      const effects = skills && skillArt ? skills.create(skillArt) : undefined;
      const arc = effects ? new VoltArcVfx() : undefined;
      if (effects && arc) effects.layer.addChild(arc.layer);
      const symbiote = symbioteArt ? new SymbioteSkillVfx(symbioteArt) : undefined;
      const parasites = symbiote ? new SymbiotePassiveVfx() : undefined;
      if (symbiote && parasites) { symbiote.layer.addChild(parasites.layer); symbiote.overlay.addChild(parasites.overlay); }
      const cryo = definition.id === 2 ? new CryoSkillVfx() : undefined;
      const echoes = definition.id === 0 ? new AceEchoVfx(art) : undefined;
      const queen = definition.id === 1 ? new QueenVfx(art) : undefined;
      const layer = symbiote?.layer ?? effects?.layer ?? cryo?.layer ?? echoes?.layer ?? queen?.layer ?? new Container();
      let destroyed = false;
      return { layer, overlay: symbiote?.overlay, createActor: () => new ClassView(art, definition.skin),
        update: c => {
          symbiote?.update(c);
          parasites?.update(c);
          cryo?.update(c);
          arc?.update(c);
          echoes?.update(c);
          queen?.update(c);
          if (!effects) return;
          if (!c.clearingCombat) for (const event of combatEvents.volt)
            effects.trigger(event, Math.max(0, (c.world.tick - event.tick) / 60 + c.extrapolate));
          effects.update(c.cinematic ? 0 : c.elapsed);
        },
        reset: () => { effects?.reset(); arc?.reset(); symbiote?.reset(); cryo?.reset(); parasites?.reset(); echoes?.reset(); queen?.reset(); },
        destroy: () => {
          if (destroyed) return; destroyed = true;
          effects?.reset(); symbiote?.reset(); layer.destroy({ children: true, texture: false });
          symbiote?.overlay.destroy({ children: true, texture: false });
        },
      };
    },
  };
}));
// Lookup modifiers through the same explicit class ID, including before resources finish loading.
export function classSpeed(actor: Actor, tick: number, afterburnSpeedPercent = 60) {
  const base = classDefinition(actor.kit.kind).qSpeed;
  return tick < actor.kit.qUntil ? base > 1 ? 1 + afterburnSpeedPercent / 100 : base : 1;
}
export function classDashCost(actor: Actor | undefined, tick: number) {
  return actor && tick < actor.kit.qUntil ? classDefinition(actor.kit.kind).qDashCost : 1;
}
