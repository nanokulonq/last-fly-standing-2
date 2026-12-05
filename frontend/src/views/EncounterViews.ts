import { Assets, Container, Sprite, type Texture } from 'pixi.js';
import { Timur, timurTextures } from '../Timur';
import { Bruno, brunoTexture } from '../Bruno';
import { KirillView, kirillTextures } from '../Kirill';
import { kirillBossCoordinate } from '../KirillDuo';
import { YaroslavView, yaroslavTextures } from '../Yaroslav';
import { MentorView, mentorTextures } from '../Mentor';
import { VladView, vladTextures } from '../Vlad';
import { gothTextures, gothCoordinate } from '../VladGoths';
import { vladCameraCue } from '../vladScene.mjs';
import { BossFrostVfx } from '../ClassVfx';
import { BossStunVfx } from '../VoltSkillVfx';
import { voltTextures } from '../VoltVfx';
import { BrunoPhase, DIMA_BOSS, YAROSLAV_BOSS, FightPhase, KirillFlight, KirillPhase, isBrunoActive, clipKirillMovement } from '../protocol.mjs';
import { ARENA_WIDTH, ARENA_HEIGHT, type CameraCue } from '../arenaGeometry.mjs';
import { kirillEffects, kirillFlights, type Impact } from '../store';
import type { Lifecycle, Registry, ViewFrame } from './types';
import type { ProjectileViews } from './ProjectileViews';
import { viewRegistry } from './registry.mjs';
import { energyDefaults } from '../energyMotion.mjs';
import { isContinuousImpact } from '../projectiles.mjs';
import { bossActionScale } from '../bossTime.mjs';
import { primaryCameraTarget, timurCameraTarget, mentorCameraTarget, type CameraTarget } from './spectatorCamera.mjs';

export interface EncounterView extends Lifecycle<ViewFrame> {
  background: Sprite; body: Container; afterActors: Container; overlay: Container;
  camera(c: ViewFrame, cue: CameraCue): boolean;
  spectate(c: ViewFrame, target: CameraTarget): void;
  hit(hit: Impact, age: number, c: ViewFrame, projectiles: ProjectileViews): void;
  clip(x: number, y: number, nx: number, ny: number, c: ViewFrame): { x: number; y: number } | null;
}
type VoltArt = Awaited<ReturnType<typeof voltTextures>>;
function cameraCue(cue: CameraCue, key: string, age: number, duration: number, x: number, y: number, hold = false) {
  cue.key = key; cue.age = age; cue.duration = duration; cue.x = x; cue.y = y; cue.hold = hold;
  return true;
}
function status(art: VoltArt, overlay: Container) {
  const frost = new BossFrostVfx(), stun = new BossStunVfx(art);
  overlay.addChild(frost.root, stun.root);
  return { frost, stun };
}
function layers(texture: Texture) {
  const background = new Sprite(texture);
  background.width = ARENA_WIDTH; background.height = ARENA_HEIGHT;
  return { background, body: new Container(), afterActors: new Container(), overlay: new Container() };
}
function release(view: ReturnType<typeof layers>) {
  for (const layer of [view.background, view.body, view.afterActors, view.overlay]) layer.destroy({ children: true, texture: false });
}
type TimurArt = [Awaited<ReturnType<typeof timurTextures>>, Awaited<ReturnType<typeof brunoTexture>>, VoltArt, Texture];
const timurModule = {
  id: 'TIMUR', load: () => Promise.all([timurTextures(), brunoTexture(), voltTextures(), Assets.load<Texture>('/assets/arenas/timur_background.webp')]),
  create: ([art, gem, volt, background]: TimurArt): EncounterView => {
    const view = layers(background), boss = new Timur(art), bruno = new Bruno(gem);
    view.body.addChild(boss, bruno); view.afterActors.addChild(boss.impacts);
    const primary = status(volt, view.overlay), secondary = status(volt, view.overlay);
    let bossHitAt = -Infinity, brunoHitAt = -Infinity, destroyed = false;
    const reset = () => {
      boss.reset(); bruno.visible = false; bossHitAt = brunoHitAt = -Infinity;
      view.background.visible = view.body.visible = view.afterActors.visible = view.overlay.visible = false;
    };
    reset();
    return { ...view, reset, spectate: timurCameraTarget,
      camera: (c, cue) => {
        const w = c.world, phase = w.bruno.phase;
        if (w.fightPhase === FightPhase.absorption)
          return cameraCue(cue, 'absorption', w.fightTime + c.extrapolate, 4, c.bossX, c.bossY, true);
        if (phase === BrunoPhase.reviving)
          return cameraCue(cue, 'revival', w.bruno.time + c.extrapolate, 3, w.bruno.x, w.bruno.y);
        if (phase === BrunoPhase.intro || phase === BrunoPhase.outro)
          return cameraCue(cue, phase === BrunoPhase.intro ? 'intro' : 'outro', w.bruno.time + c.extrapolate,
            phase === BrunoPhase.intro ? 3 : 4, c.bossX, c.bossY);
        return false;
      },
      clip: () => null,
      hit: (hit, age, c, projectiles) => {
        const secondary = hit.boss === 1;
        projectiles.hit(hit, age, secondary ? c.world.bruno.x : c.bossX, secondary ? c.world.bruno.y : c.bossY);
        if (isContinuousImpact(hit)) return;
        if (secondary) brunoHitAt = Math.max(brunoHitAt, c.now - age * 1000);
        else if (hit.damage > 0) bossHitAt = Math.max(bossHitAt, c.now - age * 1000);
      },
      update: c => {
        const w = c.world, phase = w.bruno.phase, phaseTime = w.bruno.time + c.extrapolate;
        const gemActive = isBrunoActive(phase), finale = w.fightPhase === FightPhase.final;
        view.background.visible = view.body.visible = view.afterActors.visible = view.overlay.visible = w.tick >= 0;
        boss.visible = w.tick >= 0 && (!finale || w.bossHp > 0);
        const speaking = phase === BrunoPhase.outro || phase === BrunoPhase.reviving || phase === BrunoPhase.intro && phaseTime < 1.55;
        const mouthOpen = w.fightPhase === FightPhase.absorption || (speaking ? Math.sin(phaseTime * 30) > -.3 : c.living && !c.cinematic && w.mouthOpenUntil >= w.motionTick);
        const fighting = c.living && !c.cinematic && w.bossHp > 0 && (finale || !gemActive);
        boss.update(c.bossX, c.bossY, c.dt, c.room.epoch, w.bossHp, c.room.bossMaxHp, fighting, w.tongue, w.previousTongue, c.alpha, c.room.settings.tongueExtendDuration,
          w.tongue.target < 0 ? 'Decoy' : c.room.players.find(p => p.id === w.tongue.target)?.name ?? '', c.actors.get(w.tongue.target)?.body.position,
          mouthOpen, w.kickTime < 0 ? -1 : w.kickTime + c.extrapolate * bossActionScale(w.frost.timur.scale, w.pickups.slowUntil, w.motionTick), w.kickLeft, c.viewport, w.timurAttacks.tongues, w.previousTimurAttacks.tongues);
        boss.energyHit((c.now - bossHitAt) / 1000, energyDefaults.impactDuration);
        const writing = gemActive && !finale ? 1 : phase === BrunoPhase.intro ? Math.max(0, Math.min(1, (phaseTime - 1.4) / .8))
          : phase === BrunoPhase.outro ? Math.max(0, 1 - phaseTime / .4) : 0;
        boss.write(writing, phaseTime);
        primary.frost.update(w.frost.timur, w.motionTick, c.bossX, c.bossY, fighting, w.volt.primaryStunUntil > w.motionTick);
        secondary.frost.update(w.frost.bruno, w.motionTick, w.bruno.x, w.bruno.y, c.living && gemActive, w.volt.brunoStunUntil > w.motionTick);
        primary.stun.update(w.volt.primaryStunUntil, c.displayMotion, c.bossX, c.bossY, c.living && fighting);
        secondary.stun.update(w.volt.brunoStunUntil, c.displayMotion, w.bruno.x, w.bruno.y, c.living && gemActive);
        bruno.update(w.bruno, w.previousBruno, c.alpha, c.actors.get(w.bruno.target)?.body.position, c.now - brunoHitAt < 85, w.timurAttacks.spin, w.previousTimurAttacks.spin);
      },
      destroy: () => { if (!destroyed) { destroyed = true; reset(); release(view); } },
    };
  },
};
type KirillArt = [Awaited<ReturnType<typeof kirillTextures>>, VoltArt, Texture, Awaited<ReturnType<typeof yaroslavTextures>>];
const kirillModule = {
  id: 'KIRILL', load: () => Promise.all([kirillTextures(), voltTextures(), Assets.load<Texture>('/assets/arenas/kirill_background.webp'), yaroslavTextures()]),
  create: ([art, volt, background, carArt]: KirillArt): EncounterView => {
    const view = layers(background), kirill = new KirillView(art), car = new YaroslavView(carArt);
    view.body.addChild(car.route, kirill.flights, kirill.fighter, kirill.cast, car.root);
    const primary = status(volt, view.overlay), dima = status(volt, view.overlay), yaroslav = status(volt, view.overlay);
    view.overlay.addChild(kirill.effects);
    const dimaShown = { x: 0, y: 0 };
    let destroyed = false;
    const reset = () => {
      kirill.reset();
      car.reset();
      view.background.visible = view.body.visible = view.afterActors.visible = view.overlay.visible = false;
    };
    reset();
    return { ...view, reset, spectate: (c, target) => {
      const k = c.world.kirill;
      if (c.world.bossHp > 0 || k?.phase !== KirillPhase.finale || k.dimaHp <= 0 && k.car.hp <= 0)
        return primaryCameraTarget(c, target);
      const boss = k.dimaHp > 0 ? DIMA_BOSS : YAROSLAV_BOSS;
      target.x = kirillBossCoordinate(c, boss, 'x');
      target.y = kirillBossCoordinate(c, boss, 'y');
    },
      camera: (c, cue) => {
        const k = c.world.kirill, settings = c.room.settings.kirill;
        if (!settings || !k) return false;
        const age = (c.world.tick - k.started) / 60 + c.extrapolate;
        if (k.phase === KirillPhase.angel) return cameraCue(cue, 'kirill-angel', age, settings.angelDuration, c.bossX, c.bossY);
        return k.phase === KirillPhase.transformation && cameraCue(cue, 'transformation', age, settings.transformationDuration, c.bossX, c.bossY);
      },
      clip: (x, y, nx, ny, c) => {
        const settings = c.world.kirill ? c.room.settings.kirill : undefined;
        if (!settings) return null;
        // Only Kirill's body blocks flies.
        let contact = c.world.kirill?.phase === KirillPhase.finale ? null
          : clipKirillMovement(x, y, nx, ny, c.bossX, c.bossY, settings.bodyRadiusX, settings.bodyRadiusY);
        // Course objects are solid too; predict against their extrapolated drift.
        for (const f of kirillFlights.values()) if (f.kind === KirillFlight.obstacle) {
          const age = (c.displayMotion - f.tick) / 60, end = contact ?? { x: nx, y: ny };
          const hit = clipKirillMovement(x, y, end.x, end.y, f.x + age * f.vx, f.y + age * f.vy, settings.obstacleRadius, settings.obstacleRadius);
          if (hit) contact = hit;
        }
        return contact;
      },
      hit: (hit, age, c, projectiles) => projectiles.hit(hit, age,
        kirillBossCoordinate(c, hit.boss, 'x'), kirillBossCoordinate(c, hit.boss, 'y')),
      update: c => {
        const w = c.world;
        view.background.visible = view.body.visible = view.overlay.visible = w.tick >= 0;
        dimaShown.x = kirillBossCoordinate(c, DIMA_BOSS, 'x');
        dimaShown.y = kirillBossCoordinate(c, DIMA_BOSS, 'y');
        kirill.update(c.living ? w.kirill : null, c.room.settings.kirill, kirillFlights, kirillEffects, c.bossX, c.bossY, w.bossAngle,
          c.displayMotion, w.tick + c.extrapolate * 60, bossActionScale(w.frost.timur.scale, w.pickups.slowUntil, w.motionTick), c.flightExtrapolation * 60, c.dt, w.bossHp, dimaShown);
        const k = w.kirill, dimaActive = c.living && !c.cinematic && k?.phase === KirillPhase.finale && k.dimaHp > 0;
        const carX = kirillBossCoordinate(c, YAROSLAV_BOSS, 'x'), carY = kirillBossCoordinate(c, YAROSLAV_BOSS, 'y');
        const carState = k?.car, carActive = c.living && !!carState && carState.hp > 0;
        car.update(c.living ? k : null, c.room.settings.kirill, carX, carY, w.tick + c.extrapolate * 60, c.displayMotion, c.dt);
        yaroslav.frost.update(carState?.frost ?? w.frost.bruno, w.motionTick, carX, carY, carActive, (carState?.stunUntil ?? 0) > w.motionTick);
        yaroslav.stun.update(carState?.stunUntil ?? 0, c.displayMotion, carX, carY, carActive);
        dima.frost.update(k?.dimaFrost ?? w.frost.bruno, w.motionTick, dimaShown.x, dimaShown.y, dimaActive, (k?.dimaStunUntil ?? 0) > w.motionTick);
        dima.stun.update(k?.dimaStunUntil ?? 0, c.displayMotion, dimaShown.x, dimaShown.y, dimaActive);
        const fighting = c.living && !c.cinematic && w.bossHp > 0;
        primary.frost.update(w.frost.timur, w.motionTick, c.bossX, c.bossY, fighting, w.volt.primaryStunUntil > w.motionTick);
        primary.stun.update(w.volt.primaryStunUntil, c.displayMotion, c.bossX, c.bossY, c.living);
      },
      destroy: () => { if (!destroyed) { destroyed = true; reset(); release(view); } },
    };
  },
};
type MentorArt = [Awaited<ReturnType<typeof mentorTextures>>, VoltArt, Texture];
const mentorModule = {
  id: 'MENTOR', load: () => Promise.all([mentorTextures(), voltTextures(), Assets.load<Texture>('/assets/arenas/mentor_background.webp')]),
  create: ([art, volt, background]: MentorArt): EncounterView => {
    const view = layers(background), mentor = new MentorView(art);
    view.body.addChild(mentor.ground, mentor.flights, mentor.finale.flights, mentor.fighter, mentor.finale.body); view.afterActors.addChild(mentor.effects, mentor.finale.effects);
    const primary = status(volt, view.overlay), secondary = status(volt, view.overlay);
    let destroyed = false;
    const reset = () => {
      mentor.reset();
      view.background.visible = view.body.visible = view.afterActors.visible = view.overlay.visible = false;
    };
    reset();
    return { ...view, reset, spectate: mentorCameraTarget, camera: (c, cue) => {
        const s = c.world.mentor; if (!s || ![1, 3].includes(s.phase)) return false;
        const age = (c.world.tick - s.started) / 60 + c.extrapolate;
        if (s.phase === 1) return cameraCue(cue, 'mentor-arrival', age, 9.5,
          age < 4.5 ? s.assistantX : c.bossX, age < 4.5 ? s.assistantY : c.bossY);
        return cameraCue(cue, 'mentor-ghosts', age, 9, age < 6 ? c.bossX : s.assistantX, age < 6 ? c.bossY : s.assistantY);
      }, clip: () => null,
      hit: (hit, age, c, projectiles) => projectiles.hit(hit, age,
        hit.boss === 4 ? c.world.mentor?.assistantX ?? c.bossX : c.bossX,
        hit.boss === 4 ? c.world.mentor?.assistantY ?? c.bossY : c.bossY),
      update: c => {
        const w = c.world;
        view.background.visible = view.body.visible = view.afterActors.visible = view.overlay.visible = w.tick >= 0;
        mentor.update(c);
        const s = w.mentor, primaryStun = Math.max(w.volt.primaryStunUntil, w.mentor?.primaryStun ?? 0), fighting = c.living && !c.cinematic && w.bossHp > 0;
        if (s) {
          const assistantActive = c.living && !c.cinematic && s.assistantHp > 0;
          secondary.frost.update(s.assistantFrost, w.motionTick, s.assistantX, s.assistantY, assistantActive, s.assistantStun > w.motionTick);
          secondary.stun.update(s.assistantStun, c.displayMotion, s.assistantX, s.assistantY, assistantActive);
        }
        primary.frost.update(w.frost.timur, w.motionTick, c.bossX, c.bossY, fighting, primaryStun > w.motionTick);
        primary.stun.update(primaryStun, c.displayMotion, c.bossX, c.bossY, fighting);
      },
      destroy: () => { if (!destroyed) { destroyed = true; reset(); release(view); } },
    };
  },
};
type VladArt = [Awaited<ReturnType<typeof vladTextures>>, VoltArt, Texture, Awaited<ReturnType<typeof gothTextures>>];
const vladModule = {
  id: 'VLAD', load: () => Promise.all([vladTextures(), voltTextures(), Assets.load<Texture>('/assets/arenas/vlad_background.webp'), gothTextures()]),
  create: ([art, volt, background, gothArt]: VladArt): EncounterView => {
    const view = layers(background), vlad = new VladView(art,gothArt), primary = status(volt, view.overlay);
    const gothStatus = Array.from({length:3},()=>status(volt,view.overlay));
    view.body.addChild(vlad.combines.root, vlad.keys.root, vlad.fighter);
    view.body.addChild(vlad.goths.ground,vlad.goths.bodies,vlad.kisses.root,vlad.phantoms,vlad.weapons,vlad.goths.overlay);
    view.overlay.addChild(vlad.effects);
    let destroyed = false;
    const reset = () => { vlad.reset(); view.background.visible = view.body.visible = view.afterActors.visible = view.overlay.visible = false; };
    reset();
    return { ...view, reset, spectate: (c,target) => {
        const index=c.world.vlad?.goths.findIndex(g=>g.hp>0)??-1; const goth=c.world.vlad?.goths[index];
        if(c.world.bossHp<=0 && c.world.vlad?.phase===4 && goth){target.x=gothCoordinate(c,index,'x');target.y=gothCoordinate(c,index,'y');}else primaryCameraTarget(c,target);
      }, clip: () => null,
      camera: (c, cue) => vladCameraCue(cue, c.world.vlad, c.bossX, c.bossY,
        c.world.tick, c.extrapolate, c.room.settings),
      hit: (hit, age, c, projectiles) => {
        const g=hit.boss>=6?c.world.vlad?.goths[hit.boss-6]:undefined;
        projectiles.hit(hit,age,g?gothCoordinate(c,hit.boss-6,'x'):c.bossX,g?gothCoordinate(c,hit.boss-6,'y'):c.bossY);
      },
      update: c => {
        view.background.visible = view.body.visible = view.overlay.visible = c.world.tick >= 0;
        vlad.update(c);
        const active = c.living && !c.cinematic && c.world.bossHp > 0;
        primary.frost.update(c.world.frost.timur, c.world.motionTick, c.bossX, c.bossY, active, c.world.volt.primaryStunUntil > c.world.motionTick);
        primary.stun.update(c.world.volt.primaryStunUntil, c.displayMotion, c.bossX, c.bossY, active);
        for(let i=0;i<3;i++){
          const g=c.world.vlad?.goths[i],show=c.living&&!c.cinematic&&c.world.vlad?.phase===4&&!!g&&g.hp>0;
          gothStatus[i].frost.update(g?.frost??c.world.frost.bruno,c.world.motionTick,gothCoordinate(c,i,'x'),gothCoordinate(c,i,'y'),show,(g?.stun??0)>c.world.motionTick);
          gothStatus[i].stun.update(g?.stun??0,c.displayMotion,g?.x??0,g?.y??0,show);
        }
      },
      destroy: () => { if (!destroyed) { destroyed = true; reset(); release(view); } },
    };
  },
};
export const encounterViews: Registry<string, void, EncounterView> = viewRegistry([timurModule, kirillModule, mentorModule, vladModule]);
