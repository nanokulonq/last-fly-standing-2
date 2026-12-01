import { Container } from 'pixi.js';
import { ArrowRain, arrowTextures } from '../ArrowRain';
import { Turnstiles, turnstileTexture } from '../Turnstiles';
import { PickupVfx, pickupTextures } from '../PickupVfx';
import { flyTextures } from '../Fly';
import { arrowState, turnstileState } from '../store';
import { FightPhase } from '../protocol.mjs';
import type { Lifecycle, Registry, ViewFrame } from './types';
import { viewRegistry } from './registry.mjs';

export interface HazardView extends Lifecycle<ViewFrame> { layer: Container; plane: 'ground' | 'flight' }
function own(layer: Container, plane: HazardView['plane'], update: (c: ViewFrame) => void, reset: () => void): HazardView {
  let destroyed = false;
  return { layer, plane, update, reset, destroy: () => {
    if (destroyed) return; destroyed = true; reset(); layer.destroy({ children: true, texture: false });
  } };
}
// IDs identify client render sources; their wire payload sections are specified separately.
export const hazardViews: Registry<string, void, HazardView> = viewRegistry([
  { id: 'pickups', load: () => Promise.all([pickupTextures(), flyTextures()]),
    create: ([icons, fly]: [Awaited<ReturnType<typeof pickupTextures>>, Awaited<ReturnType<typeof flyTextures>>]) => {
      const view = new PickupVfx(icons, fly);
      return own(view.layer, 'ground', c => view.update(c.displayMotion, c.cinematic ? 0 : c.dt), () => view.reset());
    } },
  { id: 'rain', load: arrowTextures, create: (art: Awaited<ReturnType<typeof arrowTextures>>) => {
    const view = new ArrowRain(art);
    return own(view.layer, 'flight', c => view.update(arrowState, c.world.motionTick, c.flightExtrapolation, c.alpha), () => view.reset());
  } },
  { id: 'turnstiles', load: turnstileTexture, create: (art: Awaited<ReturnType<typeof turnstileTexture>>) => {
    const view = new Turnstiles(art);
    return own(view.layer, 'flight', c => view.update(turnstileState, c.world.motionTick, c.flightExtrapolation, c.alpha,
      c.world.fightPhase === FightPhase.absorption), () => view.reset());
  } },
]);
