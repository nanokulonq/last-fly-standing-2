import type { Container } from 'pixi.js';
import type { Room, world } from '../store';
import type { Fly } from '../Fly';

export interface Lifecycle<C> {
  update(context: C): void;
  reset(): void;
  destroy(): void;
}
export type DisplayActor = { body: Container; visual: Fly };
/** Reused for every rendered frame. Modules must not retain a frame's room/state separately. */
export type ViewFrame = {
  room: Room; world: typeof world; actors: ReadonlyMap<number, DisplayActor>;
  now: number; dt: number; elapsed: number; alpha: number; extrapolate: number;
  flightExtrapolation: number; displayMotion: number; bossX: number; bossY: number;
  living: boolean; cinematic: boolean; clearingCombat: boolean;
  viewport?: { left: number; top: number; right: number; bottom: number };
};
export type Registry<K, E, V> = {
  get(id: K): { readonly id: K }; has(id: K): boolean;
  load(): Promise<{ id: K; create(environment: E): V }[]>;
};
