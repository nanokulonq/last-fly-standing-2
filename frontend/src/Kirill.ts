import { t, translate } from './i18n.mjs';
import { Assets, Container, Graphics, Sprite, Text, Texture } from 'pixi.js';
import questionsRu from './assets/java-core-questions.txt?raw';
import questionsEn from './assets/java-core-questions-en.txt?raw';
import { BossGait, type GaitStyle } from './BossGait';
import { AngelScene, WalkerRig, entrance, ANGEL_BEATS } from './KirillDuo';
import { ARENA_WIDTH } from './arenaGeometry.mjs';
import { sharedLoad } from './sharedLoad.mjs';
import { KirillEffect, KirillFlight, KirillPhase } from './protocol.mjs';
import type { KirillSettings } from './KirillSettings';
import type { KirillEffectSample, KirillFlightSample, KirillState } from './store';

const questions = [questionsRu, questionsEn].map(raw => raw.trim().split(/\r?\n/));
const palette = [0xf98ea2, 0xf9b563, 0xffe17a, 0xb0ef91, 0x82f4df, 0x89caff, 0xb8a1ff, 0xf9a9e9];
/** Course object art in wire variant order. */
const courseArt = ['course-skillbox', 'course-java-roadmap', 'course-yandex-practicum', 'course-chatgpt', 'course-claude'] as const;
/** Andrey's and Dima's thrown items in wire variant order. */
const andreyItemArt = ['andrey-pr', 'andrey-cap', 'andrey-resume', 'andrey-question', 'andrey-diploma', 'andrey-pipeline'] as const;
const dimaItemArt = ['dima-figure-a', 'dima-figure-b', 'dima-vodka'] as const;
const rigArt = ['andrey-leg', 'andrey-arm', 'andrey-torso', 'andrey-head', 'dima-leg', 'dima-arm', 'dima-torso', 'dima-head'] as const;
const art = ['character_idle', 'character_embarrassed', 'book-arm', 'java-metodichka', 'hawaiian-shirt',
  'keyboard', 'bottle', 'terminator', 'coconut', 'coconut-cracking', ...courseArt,
  'angel', 'heart-mama', 'money-bag', ...rigArt, ...andreyItemArt, ...dimaItemArt] as const;
type ArtName = typeof art[number];
type Textures = Record<ArtName, Texture>;
export const kirillTextures = sharedLoad(() =>
  Promise.all(art.map(async name => [name, await Assets.load<Texture>(`/assets/kirill/${name}.svg`)]))
    .then(entries => Object.fromEntries(entries) as Textures));

const headline = { fontFamily: 'system-ui, sans-serif', fontSize: 30, fontWeight: '800' as const,
  fill: 0xffffff, align: 'center' as const, stroke: { color: 0x1c1211, width: 5, join: 'round' as const } };
const questionStyle = { ...headline, fontSize: 25, wordWrap: true, wordWrapWidth: 270, lineHeight: 30 };
const codeStyle = { ...headline, fontFamily: 'monospace', fontSize: 28 };
const effectLabels = ['LinkedIn ban', 'Mock interview', 'Motivation from Said',
  'Preparation', 'Learning', 'Writing pet projects', 'Handling review'];
const mumbles = ['Welllll', 'Uhhhh', 'Errrr umm', 'Hmm...', 'Because...', 'Mehhhh', 'Probably', "I don't remember"];
const effectColors = [0xff755b, 0x78e7d0, 0xceee8d, 0xffd36e, 0x8fd3ff, 0xb9f28a, 0xf6a4ff];
const MAX_EFFECTS = 32;
const BODY_WIDTH = 130, ART_SCALE = BODY_WIDTH / 124;
const FOOT_PIVOT_Y = (175 - 184 / 2) * ART_SCALE; // Shoe soles in the centered body SVGs.
const ticks = (seconds: number) => Math.round(seconds / (1 / 60));
/** The course art's label and icon fit a circle of this fraction of the 320-unit canvas. */
const COURSE_ART_RADIUS = 140 / 320;
/** A long stride: about two steps per sway cycle at 4.4 steps per second at the default 400 u/s. */
const KIRILL_GAIT: GaitStyle = { cadence: speed => 2.2 * Math.sqrt(Math.max(0, speed) / 400), sway: 6, lift: 3.5, bounces: 2, lean: 6, stride: 250 };
const clamp = (t: number) => Math.max(0, Math.min(1, t));
function ease(t: number) { const x = clamp(t); return x * x * (3 - 2 * x); }
function sprite(texture: Texture, width: number) {
  const view = new Sprite(texture);
  view.anchor.set(.5);
  view.scale.set(width / texture.width);
  return view;
}
function title(text: string, style = headline) {
  const label = new Text({ text, style });
  label.anchor.set(.5);
  return label;
}

class FlightView {
  readonly root = new Container();
  readonly sprite = this.root.addChild(new Sprite(Texture.EMPTY));
  readonly label = this.root.addChild(title('', questionStyle));
  readonly ground = this.root.addChildAt(new Graphics(), 0);
  private questionKey = -1;
  private textKind = -1;
  private english = false;

  constructor() { this.sprite.anchor.set(.5); }

  update(f: KirillFlightSample, motion: number, english: boolean, textures: Textures, settings: KirillSettings) {
    const age = (motion - f.tick) / 60;
    this.root.position.set(f.x + age * f.vx, f.y + age * f.vy);
    this.ground.clear();
    const mumble = f.kind === KirillFlight.mumble;
    this.label.visible = mumble || f.kind === KirillFlight.question;
    this.sprite.visible = !this.label.visible;
    if (this.label.visible) {
      if (this.questionKey !== f.variant || this.textKind !== f.kind || this.english !== english) {
        const bank = mumble ? mumbles : questions[Number(english)];
        this.label.text = mumble ? translate(english ? 'en' : 'ru', bank[f.variant % bank.length]) : bank[f.variant % bank.length];
        this.label.tint = palette[Math.floor(f.variant / bank.length) % palette.length];
        this.questionKey = f.variant;
        this.textKind = f.kind;
        this.english = english;
      }
      // Mumbled phrases wobble upright; incoming questions stay level.
      this.label.rotation = mumble ? Math.sin(motion * .2 + f.id * 1.7) * .16 : 0;
      return;
    }
    if (f.kind === KirillFlight.obstacle) {
      const texture = textures[courseArt[f.variant % courseArt.length]];
      this.sprite.texture = texture;
      this.sprite.scale.set(settings.obstacleRadius / COURSE_ART_RADIUS / texture.width);
      this.sprite.rotation = Math.sin(motion * .03 + f.id) * .05;
      this.ground.circle(0, 0, settings.obstacleRadius).fill({ color: 0xffffff, alpha: .05 })
        .stroke({ color: 0xd7e4ff, alpha: .3, width: 2 });
      return;
    }
    if (f.kind === KirillFlight.andreyItem || f.kind === KirillFlight.dimaItem) {
      const andrey = f.kind === KirillFlight.andreyItem;
      const texture = textures[andrey ? andreyItemArt[f.variant % andreyItemArt.length] : dimaItemArt[f.variant % dimaItemArt.length]];
      this.sprite.texture = texture;
      this.sprite.scale.set((andrey ? 62 : 58) / texture.width);
      this.sprite.rotation = motion * (andrey ? .12 : .2) + f.id;
      return;
    }
    if (f.kind === KirillFlight.keyboard) {
      this.sprite.texture = textures.keyboard;
      this.sprite.scale.set(103 / textures.keyboard.width);
      this.sprite.rotation = motion * .16 + f.id;
      return;
    }
    const cracking = f.kind === KirillFlight.cracking;
    const heat = cracking ? clamp(1 - (f.until - motion) / ticks(settings.coconutCrackDuration)) : 0;
    const texture = cracking && heat > .28 ? textures['coconut-cracking'] : textures.coconut;
    this.sprite.texture = texture;
    const radius = settings.coconutRadius;
    this.sprite.scale.set(79 / 32 * radius / texture.width);
    this.sprite.rotation = cracking ? Math.sin(motion * (1.4 + heat * .4)) * (.12 + .24 * heat) : motion * .046 + f.id;
    if (cracking) {
      const pulse = Math.sin(motion * .4) ** 2;
      this.ground.circle(0, 0, settings.coconutBlastRadius).stroke({ color: 0xf9a362, alpha: .16 + heat * .25, width: 2.5 });
      this.ground.circle(0, 0, settings.coconutPullRadius).stroke({ color: 0xf9a362, alpha: .08 + heat * .10, width: 1.5 });
      this.ground.circle(0, 0, radius + 10 + 4 * pulse).stroke({ color: 0xffbb79, alpha: .34 + pulse * .45, width: 4 });
      for (let i = 0; i < f.variant; i++) {
        this.ground.circle((i - (f.variant - 1) / 2) * 12, radius + 19, 4).fill({ color: 0xffdf9f, alpha: .9 });
      }
    } else {
      this.ground.moveTo(0, -19).lineTo(0, -77).stroke({ color: 0xf4b877, alpha: .32, width: 9, cap: 'round' });
    }
  }
}

class EffectView {
  readonly root = new Container();
  readonly icon = this.root.addChild(new Graphics());
  readonly label = this.root.addChild(title(''));
  event!: KirillEffectSample;

  start(effect: KirillEffectSample) {
    this.event = effect;
    this.root.position.set(effect.x, effect.y);
    this.root.visible = true;
    this.label.text = t(effectLabels[effect.kind]);
    this.label.tint = effectColors[effect.kind];
  }

  update(motion: number, settings: KirillSettings) {
    const { kind, tick, x, y } = this.event;
    const age = Math.max(0, motion - tick);
    const pullTicks = ticks(settings.coconutPullDuration);
    const duration = kind === KirillEffect.mock ? Math.max(83, pullTicks + 35) : 83;
    if (age >= duration) return false;
    const t = age / duration;
    this.icon.clear();
    this.label.position.set(Math.max(190, Math.min(1730, x)) - x, Math.max(66, y - 60 - 44 * t) - y);
    this.label.alpha = clamp((1 - t) * 3);
    if (kind === KirillEffect.ban) {
      const wave = clamp(age / 26), color = effectColors[kind];
      if (wave < 1) {
        const start = Math.min(16, settings.coconutBlastRadius);
        const r = start + (settings.coconutBlastRadius - start) * ease(wave);
        this.icon.circle(0, 0, r).fill({ color, alpha: (1 - wave) * .22 })
          .circle(0, 0, r).stroke({ color, alpha: 1 - wave, width: 9 * (1 - wave) + 2 });
        for (let i = 0; i < 12; i++) {
          const a = i * Math.PI / 6 + .18, d = r * (.52 + (i % 3) * .13);
          this.icon.circle(Math.cos(a) * d, Math.sin(a) * d, 4 + (i % 3) * 2).fill({ color: 0xffdc9b, alpha: 1 - wave });
        }
      }
    } else if (kind === KirillEffect.mock) {
      const pull = clamp(age / pullTicks), color = effectColors[kind];
      if (pull < 1) for (let i = 0; i < 4; i++) {
        const r = (1 - pull) * settings.coconutPullRadius * (1 - .16 * i);
        const a = pull * 5 + i * 1.7;
        this.icon.arc(0, 0, r, a, a + 4.8).stroke({ color, width: 4, alpha: (1 - pull) * .9 });
      }
    } else if (kind === KirillEffect.motivation) {
      const color = effectColors[kind], pulse = clamp(age / 39);
      if (pulse < 1) this.icon.circle(0, 58, 29 + 62 * pulse).stroke({ color, alpha: 1 - pulse, width: 5 });
      this.label.position.y = Math.max(66, y + 11 - 58 * t) - y;
    } else {
      // Course labels start just above the struck object and float upward.
      this.label.position.y = Math.max(66, y - 24 - 50 * t) - y;
    }
    return true;
  }
}

export class KirillView {
  readonly flights = new Container();
  readonly fighter = new Container();
  readonly effects = new Container();
  /** The angel and, after she leaves with Kirill, Andrey and Dima. */
  readonly cast = new Container();
  private readonly angel: AngelScene;
  private readonly andrey: WalkerRig;
  private readonly dima: WalkerRig;
  private readonly walk = this.fighter.addChild(new Container());
  private readonly rig = this.walk.addChild(new Container());
  private readonly gait = new BossGait(KIRILL_GAIT);
  private readonly marker = this.fighter.addChildAt(new Graphics(), 0);
  private readonly outline = this.fighter.addChildAt(new Graphics(), 0);
  private readonly body: Sprite;
  private readonly shirt: Sprite;
  private readonly bookGrip = new Container();
  private readonly book: Sprite;
  private readonly keyboard: Sprite;
  private readonly hands = new Graphics();
  private readonly bottle: Sprite;
  private readonly terminator: Sprite;
  private readonly notice = title(t('We will get back to you'));
  private readonly code = [title('log.info()', codeStyle), title('sout', codeStyle)];
  private readonly flightViews = new Map<number, FlightView>();
  private readonly flightPool: FlightView[] = [];
  private readonly effectViews: EffectView[] = [];
  private readonly effectPool: EffectView[] = [];

  constructor(private readonly textures: Textures) {
    this.body = this.rig.addChild(sprite(textures.character_idle, BODY_WIDTH));
    this.shirt = this.rig.addChild(sprite(textures['hawaiian-shirt'], BODY_WIDTH));
    this.bookGrip.position.set(27, 1);
    const arm = sprite(textures['book-arm'], 30.4);
    arm.anchor.set(9 / 29, 10 / 53);
    const book = this.book = sprite(textures['java-metodichka'], 64);
    book.position.set(14, 5);
    book.rotation = -.279;
    const grip = new Graphics().ellipse(5, 32, 6, 5).fill(0xe9ad83).stroke({ color: 0x52342e, width: 2 });
    this.bookGrip.addChild(arm, book, grip);
    this.rig.addChild(this.bookGrip);
    this.bottle = this.rig.addChild(sprite(textures.bottle, 32));
    this.keyboard = this.fighter.addChild(sprite(textures.keyboard, 108));
    this.keyboard.position.y = 30;
    this.fighter.addChild(this.hands);
    this.terminator = this.fighter.addChild(sprite(textures.terminator, 284));
    this.fighter.addChild(this.notice, ...this.code);
    this.andrey = new WalkerRig({ leg: textures['andrey-leg'], arm: textures['andrey-arm'], torso: textures['andrey-torso'], head: textures['andrey-head'] });
    this.dima = new WalkerRig({ leg: textures['dima-leg'], arm: textures['dima-arm'], torso: textures['dima-torso'], head: textures['dima-head'] });
    this.angel = new AngelScene({ angel: textures.angel, heart: textures['heart-mama'], bag: textures['money-bag'] });
    this.cast.addChild(this.andrey.root, this.dima.root, this.angel.root);
    for (const layer of [this.flights, this.fighter, this.effects, this.cast]) {
      layer.eventMode = 'none';
      layer.visible = false;
    }
  }

  reset() {
    this.gait.reset();
    this.andrey.reset();
    this.dima.reset();
    for (const view of this.flightViews.values()) {
      view.root.visible = false;
      this.flightPool.push(view);
    }
    this.flightViews.clear();
    this.clearEffects();
  }

  private clearEffects() {
    for (const view of this.effectViews) {
      view.root.visible = false;
      this.effectPool.push(view);
    }
    this.effectViews.length = 0;
  }

  update(state: KirillState | null, settings: KirillSettings | undefined, flights: ReadonlyMap<number, KirillFlightSample>, events: KirillEffectSample[],
         x: number, y: number, angle: number, motion: number, tick: number, bossScale: number, flightLead: number, dt: number, bossHp = 1, dima?: { x: number; y: number }) {
    const active = !!state && !!settings;
    this.flights.visible = this.fighter.visible = this.effects.visible = this.cast.visible = active;
    if (!state || !settings) {
      this.reset();
      events.length = 0;
      return;
    }
    // Questions and mumbled answers follow the fight, not the interface: Russian before the client, English at «Выход на ВУ».
    const english = state.phase === KirillPhase.final;
    const transforming = state.phase === KirillPhase.transformation || state.phase === KirillPhase.angel;
    this.pose(state, settings, x, y, angle, motion, tick, bossScale, flightLead, dt);
    this.stage(state, settings, x, y, motion, tick, dt, bossHp, dima?.x ?? state.dimaX, dima?.y ?? state.dimaY);
    for (const [id, view] of this.flightViews) if (!flights.has(id)) {
      view.root.visible = false;
      this.flightPool.push(view);
      this.flightViews.delete(id);
    }
    for (const [id, flight] of flights) {
      let view = this.flightViews.get(id);
      if (!view) {
        view = this.flightPool.pop() ?? new FlightView();
        if (!view.root.parent) this.flights.addChild(view.root);
        view.root.visible = true;
        this.flightViews.set(id, view);
      }
      view.update(flight, motion, english, this.textures, settings);
    }
    if (transforming) this.clearEffects();
    else for (const event of events) {
      const view = this.effectPool.pop() ?? (this.effectViews.length >= MAX_EFFECTS ? this.effectViews.shift()! : new EffectView());
      if (!view.root.parent) this.effects.addChild(view.root);
      view.start(event);
      this.effectViews.push(view);
    }
    events.length = 0;
    for (let i = this.effectViews.length - 1; i >= 0; i--) {
      const view = this.effectViews[i];
      if (view.update(motion, settings)) continue;
      view.root.visible = false;
      this.effectPool.push(view);
      this.effectViews.splice(i, 1);
    }
  }

  /** Angel cutscene and the Andrey/Dima duo; Kirill's own rig is hidden once he has left. */
  private stage(state: KirillState, settings: KirillSettings, x: number, y: number, motion: number, tick: number, dt: number, bossHp: number, shownDimaX: number, shownDimaY: number) {
    const angel = state.phase === KirillPhase.angel, duo = state.phase === KirillPhase.finale;
    const progress = angel ? Math.max(0, tick - state.started) / ticks(settings.angelDuration) : -1;
    this.angel.update(progress, x, y, motion);
    this.fighter.visible = !duo && !(angel && progress >= ANGEL_BEATS.leave);
    if (angel) this.fighter.y += this.angel.rise;
    const entering = angel && progress >= ANGEL_BEATS.leave;
    const andreyX = entering ? entrance(progress, -160, x) : x;
    const dimaX = entering ? entrance(progress, ARENA_WIDTH + 160, shownDimaX) : shownDimaX;
    const throwing = (at: number) => { const t = (motion - at) / 20; return at > 0 && t >= 0 && t < 1 ? t : 0; };
    this.andrey.root.visible = entering || duo && bossHp > 0;
    this.dima.root.visible = entering || duo && state.dimaHp > 0;
    if (this.andrey.root.visible) this.andrey.update(andreyX, y, dt, entering ? 1 : state.andreyFacing, duo ? throwing(state.andreyThrowTick) : 0, settings.bodyRadiusX, settings.bodyRadiusY);
    else this.andrey.reset();
    if (this.dima.root.visible) this.dima.update(dimaX, shownDimaY, dt, entering ? -1 : state.dimaFacing, duo ? throwing(state.dimaThrowTick) : 0, settings.bodyRadiusX, settings.bodyRadiusY);
    else this.dima.reset();
  }

  private pose(state: KirillState, settings: KirillSettings, x: number, y: number, angle: number, motion: number, tick: number,
               bossScale: number, flightLead: number, dt: number) {
    const preparation = state.phase === KirillPhase.preparation, interview = state.phase === KirillPhase.interview;
    const transforming = state.phase === KirillPhase.transformation;
    const elapsed = Math.max(0, tick - state.started) / 60;
    const swing = state.bookTick > 0 ? state.bookTick - 1 + Math.min(3, flightLead) * bossScale : -1;
    const aim = swing >= 0 ? state.bookAngle : angle;
    const facing = Math.cos(aim) < 0 ? -1 : 1;
    this.fighter.position.set(x, y);
    const planted = interview || transforming || state.phase === KirillPhase.angel || swing >= 0;
    const scaleY = settings.bodyRadiusY / 91;
    this.gait.update(x, y, dt, !planted && bossScale > 0, planted);
    this.walk.pivot.y = FOOT_PIVOT_Y * scaleY;
    this.walk.y = this.walk.pivot.y - this.gait.lift * ART_SCALE * scaleY;
    this.walk.rotation = this.gait.rotation + facing * this.gait.lean;
    this.rig.scale.set(facing * settings.bodyRadiusX / 51, scaleY);
    this.rig.position.set(0, 0);
    this.rig.rotation = 0;
    const transformation = clamp((tick - state.started) / ticks(settings.transformationDuration));
    this.rig.alpha = transforming ? Math.max(0, 1 - transformation * 3) * .55 : 1;
    this.body.texture = motion < state.embarrassedUntil ? this.textures.character_embarrassed : this.textures.character_idle;
    this.shirt.visible = state.phase === KirillPhase.final || state.phase === KirillPhase.angel;
    this.marker.clear();
    this.outline.clear();
    if (!transforming && state.phase !== KirillPhase.angel) this.outline.ellipse(0, 0, settings.bodyRadiusX, settings.bodyRadiusY)
      .fill({ color: 0xd98662, alpha: .065 }).stroke({ color: 0xd98662, alpha: .36, width: 2.5 });
    this.bookGrip.visible = preparation;
    this.bookGrip.rotation = 0;
    this.book.scale.x = facing * Math.abs(this.book.scale.x);
    if (swing >= 0) {
      const windup = ticks(settings.bookWindup), cocked = windup * .66;
      const impactEnd = windup + ticks(settings.bookImpactDuration);
      const windback = ease(swing / cocked), swingForward = ease((swing - cocked) / (windup - cocked));
      const recover = 1 - ease((swing - impactEnd) / ticks(settings.bookRecovery));
      const degrees = swing < cocked ? 125 * windback : swing < windup ? 125 - 213 * swingForward : -88 * recover;
      const follow = swing < cocked ? -8 * windback : swing < windup ? -8 + 48 * swingForward : 40 * recover;
      this.bookGrip.rotation = Math.atan2(Math.sin(aim), Math.abs(Math.cos(aim))) + degrees * Math.PI / 180;
      this.rig.position.set(Math.cos(aim) * follow * .62, Math.sin(aim) * follow * .62);
      this.rig.rotation = follow * .004 * facing;
      const danger = swing < windup ? .25 + .5 * ease(swing / windup) : .75 * recover;
      const hit = swing >= windup && swing < impactEnd;
      const color = hit ? 0xffd38a : 0xf6a05e;
      this.marker.circle(Math.cos(aim) * settings.bookSwingOffset, Math.sin(aim) * settings.bookSwingOffset, settings.bookSwingRadius)
        .fill({ color, alpha: danger * (hit ? .28 : .16) }).stroke({ color, alpha: danger, width: 3 });
      if (settings.bookCloseRadius > 0) this.marker.circle(0, 0, settings.bookCloseRadius)
        .stroke({ color, alpha: danger * .65, width: 2 });
    }

    const drinkProgress = elapsed / Math.min(1.03, settings.interviewDuration / 2);
    const drinking = interview && drinkProgress < 1;
    this.bottle.visible = drinking;
    this.keyboard.visible = interview && !drinking;
    this.hands.clear();
    if (drinking) {
      const lift = ease(drinkProgress / .31) * (1 - ease((drinkProgress - .68) / .31));
      this.bottle.position.set(38 - lift * 20, 28 - lift * 42);
      this.bottle.rotation = -.12 - lift * 1.18;
      this.rig.rotation = -facing * lift * .07;
      this.bottle.alpha = clamp(drinkProgress * 12) * clamp((1 - drinkProgress) * 18);
    } else if (interview) {
      for (let i = 0; i < 2; i++) {
        this.hands.ellipse(i ? 25 : -25, 26 + 7 * Math.sin(elapsed * 32 + i * 2.7), 10, 6)
          .fill(0xe9ad83).stroke({ color: 0x52342e, width: 2 });
      }
    }
    const labelDistance = settings.bodyRadiusY + 32;
    const labelY = y < labelDistance + 63 ? labelDistance : -labelDistance;
    this.notice.visible = preparation && state.started > 0 && elapsed < 2.6;
    this.notice.position.set(Math.max(225, Math.min(1695, x)) - x, labelY);
    this.notice.alpha = clamp((2.6 - elapsed) * 3);
    for (let i = 0; i < 2; i++) {
      const label = this.code[i];
      const cycle = (elapsed + i * .44) % .88 / .88;
      label.visible = interview;
      label.tint = i === 0 ? 0xb3f6ca : 0xa3deff;
      label.position.set(Math.max(120, Math.min(1800, x)) - x + (i ? 46 : -44), Math.max(56, y - labelDistance - 38 * cycle) - y);
      label.alpha = clamp(cycle * 9) * clamp((1 - cycle) * 4.5);
    }

    this.terminator.visible = transforming;
    this.terminator.position.set(Math.max(142, Math.min(1778, x)) - x, Math.max(142, Math.min(938, y)) - y);
    this.terminator.alpha = clamp(transformation * 14) * clamp((1 - transformation) * 18);
    this.terminator.scale.set((.78 + .22 * ease(transformation * 3.4)) * 284 / this.textures.terminator.width);
  }
}
