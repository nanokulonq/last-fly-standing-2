import { Sprite, type Container, type Texture } from 'pixi.js';
import type { DefenseArt } from './DefenseArt';

const SWING = 22 * Math.PI / 180, STRIDE = 66;
// Sole of either foot relative to its hip on the original 360 × 360 canvas.
const SOLE = 64, HEEL = -22, TOE = 44;

export function chepukhWalk(root: Container, art: DefenseArt['chepukh']) {
  root.pivot.set(180, 180);
  root.scale.set(.38);
  // Each cropped SVG keeps its canvas offset. Pivots use canvas coordinates.
  const part = (texture: Texture, left: number, top: number, x: number, y: number) => {
    const sprite = root.addChild(new Sprite(texture));
    sprite.pivot.set(x - left, y - top);
    sprite.position.set(x, y);
    return sprite;
  };
  const legFar = part(art.legfar, 180, 244, 209, 266), legNear = part(art.legnear, 108, 244, 140, 266);
  const armFar = part(art.armfar, 230, 160, 251, 181), torso = part(art.torso, 40, 112, 190, 260);
  const armNear = part(art.armnear, 100, 158, 135, 182), head = part(art.head, 110, 4, 197, 158);
  const upper = [armFar, torso, armNear, head].map(sprite => ({ sprite, x: sprite.x, y: sprite.y }));

  const plant = (leg: Sprite, angle: number, lift: number) => {
    leg.rotation = angle;
    // Roll over the heel and toe instead of pushing them through the floor.
    const lowest = SOLE * Math.cos(angle) + Math.max(TOE * Math.sin(angle), HEEL * Math.sin(angle));
    leg.y = 266 + SOLE - lowest - lift;
  };
  return (distance: number, moving: boolean) => {
    const phase = distance * Math.PI * 2 / STRIDE;
    const step = moving ? Math.sin(phase) : 0, pass = moving ? Math.cos(phase) : 0;
    // Positive rotation carries a foot back. Lift it only on the way forward.
    plant(legNear, step * SWING, 9 * Math.max(0, -pass));
    plant(legFar, -step * SWING, 9 * Math.max(0, pass));
    // The body rises as the legs pass and sinks at full stride. Arms and head share its sway.
    const sway = step * .047, sin = Math.sin(sway), cos = Math.cos(sway);
    for (const { sprite, x, y } of upper) {
      const dx = x - 190, dy = y - 260;
      sprite.position.set(190 + dx * cos - dy * sin, 260 + dx * sin + dy * cos - 5 * pass * pass);
    }
    torso.rotation = sway;
    armNear.rotation = sway - step * .3;
    armFar.rotation = sway + step * .3;
    head.rotation = sway * .1;
  };
}
