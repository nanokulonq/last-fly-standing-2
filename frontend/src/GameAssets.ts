import { heartTextures } from './PlayerHealth';
import { sharedLoad } from './sharedLoad.mjs';
import { classViews } from './views/ClassViews';
import { encounterViews } from './views/EncounterViews';
import { hazardViews } from './views/HazardViews';
import { ProjectileViews } from './views/ProjectileViews';

/** Shared graphics only: no renderer, display objects or arena-owned pools. */
export const loadGameAssets = sharedLoad(async () => {
  const [projectiles, encounters, hazards, classes] = await Promise.all([
    ProjectileViews.loadResources(), encounterViews.load(), hazardViews.load(), classViews.load(),
  ]);
  heartTextures();
  return { projectiles, encounters, hazards, classes };
});
