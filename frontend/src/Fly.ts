import { Assets, Container, Sprite, type Texture } from 'pixi.js';
import { FlyMotion } from './flyMotion.mjs';

// Shared across players, epochs and Arena remounts; never destroy these textures.
type FlyTextures = { body: Texture; wing: Texture };
let cachedTextures: Promise<FlyTextures & { skins: FlyTextures[] }> | undefined;
export function flyTextures() {
  return cachedTextures ??= Promise.all(['fly', 'acefly', 'queenfly', 'cryofly'].map(async name => {
    const [body, wing] = await Promise.all([
      Assets.load<Texture>(`/assets/fly/${name}_body.svg`),
      Assets.load<Texture>(`/assets/fly/${name}_wing.svg`),
    ]);
    return { body, wing };
  })).then(([base, ...skins]) => ({ ...base, skins }));
}

const SCALE = .34;

/** Three sprites only. Parent stays at the player's simulation/prediction center. */
export class Fly extends Container {
  readonly motion = new FlyMotion();
  readonly body: Sprite;
  readonly leftWing: Sprite;
  readonly rightWing: Sprite;

  constructor(private readonly textures: Awaited<ReturnType<typeof flyTextures>>, kind = -1) {
    super();
    this.label = 'fly'; this.eventMode = 'none';
    this.body = new Sprite(textures.body); this.body.anchor.set(.5);
    this.body.width = this.body.height = 240 * SCALE;
    this.leftWing = this.wing(textures.wing, -1);
    this.rightWing = this.wing(textures.wing, 1);
    // Reference draws both wings over the thorax, at the SVG's (108,12) hinge.
    this.addChild(this.body, this.leftWing, this.rightWing);
    this.setKind(kind);
  }

  /** Snapshot kit order: ACE, QUEEN, CRYO. Helpers retain the original fly. */
  setKind(kind: number) {
    const skin = this.textures.skins[kind] ?? this.textures;
    if (this.body.texture === skin.body) return;
    this.body.texture = skin.body;
    this.leftWing.texture = this.rightWing.texture = skin.wing;
  }

  private wing(texture: Texture, side: number) {
    const wing = new Sprite(texture);
    wing.anchor.set(108 / 120, 12 / 150);
    wing.position.set(side * 13 * SCALE, -5 * SCALE);
    wing.scale.set(-side * SCALE, SCALE);
    return wing;
  }

  update(dt: number, aimAngle: number, flying: boolean, recoil = 0, recoilDistance = 0, recoilDegrees = 0) {
    this.motion.update(dt, flying);
    this.leftWing.rotation = this.motion.flap;
    // Canvas reference mirrors BEFORE rotating; Pixi rotates the mirrored sprite.
    this.rightWing.rotation = -this.motion.flap;
    this.rotation = aimAngle + Math.PI / 2 - recoilDegrees * Math.PI / 180 * recoil;
    this.position.set(-Math.cos(aimAngle) * recoilDistance * recoil, this.motion.bob - Math.sin(aimAngle) * recoilDistance * recoil);
  }

  reset() {
    this.motion.time = 0;
    this.update(0, -Math.PI / 2, true);
  }
}
