import { Assets, Container, Graphics, Sprite, Text, Texture } from 'pixi.js';
import questionsRu from './assets/java-core-questions.txt?raw';
import questionsEn from './assets/java-core-questions-en.txt?raw';
import { KirillEffect, KirillFlight, KirillPhase } from './protocol.mjs';
import type { KirillEffectSample, KirillFlightSample, KirillState } from './store';

const questions = [questionsRu, questionsEn].map(raw => raw.trim().split(/\r?\n/));
const palette = [0xf98ea2, 0xf9b563, 0xffe17a, 0xb0ef91, 0x82f4df, 0x89caff, 0xb8a1ff, 0xf9a9e9];
const art = ['character_idle', 'character_embarrassed', 'book-arm', 'java-metodichka', 'hawaiian-shirt',
  'keyboard', 'bottle', 'terminator', 'coconut', 'coconut-cracking'] as const;
type ArtName = typeof art[number];
type Textures = Record<ArtName, Texture>;
let cached: Promise<Textures> | undefined;
export function kirillTextures() {
  return cached ??= Promise.all(art.map(async name => [name, await Assets.load<Texture>(`/assets/kirill/${name}.svg`)]))
    .then(entries => Object.fromEntries(entries) as Textures);
}

const headline = { fontFamily: 'system-ui, sans-serif', fontSize: 30, fontWeight: '800' as const,
  fill: 0xffffff, align: 'center' as const, stroke: { color: 0x1c1211, width: 5, join: 'round' as const } };
const questionStyle = { ...headline, fontSize: 25, wordWrap: true, wordWrapWidth: 270, lineHeight: 30 };
const codeStyle = { ...headline, fontFamily: 'monospace', fontSize: 28 };
const effectLabels = ['бан LinkedIn', 'Мок-собеседование', 'Мотивация от Саида'];
const effectColors = [0xff755b, 0x78e7d0, 0xceee8d];
const CRACK_TICKS = 90, BAN_RADIUS = 175, MOCK_RADIUS = 255, MAX_EFFECTS = 32;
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
  private english = false;

  constructor() { this.sprite.anchor.set(.5); }

  update(f: KirillFlightSample, motion: number, english: boolean, textures: Textures) {
    const age = (motion - f.tick) / 60;
    this.root.position.set(f.x + age * f.vx, f.y + age * f.vy);
    this.ground.clear();
    this.label.visible = f.kind === KirillFlight.question || f.kind === KirillFlight.ricochet;
    this.sprite.visible = !this.label.visible;
    if (this.label.visible) {
      if (this.questionKey !== f.variant || this.english !== english) {
        const bank = questions[Number(english)];
        this.label.text = bank[f.variant % bank.length];
        this.label.tint = palette[Math.floor(f.variant / bank.length) % palette.length];
        this.questionKey = f.variant;
        this.english = english;
      }
      const direction = f.id % 2 ? 1 : -1;
      this.label.rotation = direction * (motion * .036 + f.id * 1.51);
      return;
    }
    if (f.kind === KirillFlight.keyboard) {
      this.sprite.texture = textures.keyboard;
      this.sprite.scale.set(103 / textures.keyboard.width);
      this.sprite.rotation = motion * .16 + f.id;
      return;
    }
    const cracking = f.kind === KirillFlight.cracking;
    const heat = cracking ? clamp(1 - (f.until - motion) / CRACK_TICKS) : 0;
    const texture = cracking && heat > .28 ? textures['coconut-cracking'] : textures.coconut;
    this.sprite.texture = texture;
    this.sprite.scale.set(79 / texture.width);
    this.sprite.rotation = cracking ? Math.sin(motion * (1.4 + heat * .4)) * (.12 + .24 * heat) : motion * .046 + f.id;
    if (cracking) {
      const pulse = Math.sin(motion * .4) ** 2;
      this.ground.circle(0, 0, BAN_RADIUS).stroke({ color: 0xf9a362, alpha: .16 + heat * .25, width: 2.5 });
      this.ground.circle(0, 0, MOCK_RADIUS).stroke({ color: 0xf9a362, alpha: .08 + heat * .10, width: 1.5 });
      this.ground.circle(0, 0, 42 + 4 * pulse).stroke({ color: 0xffbb79, alpha: .34 + pulse * .45, width: 4 });
      for (let i = 0; i < f.variant; i++) {
        this.ground.circle((i - (f.variant - 1) / 2) * 12, 51, 4).fill({ color: 0xffdf9f, alpha: .9 });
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
    this.label.visible = effect.kind !== KirillEffect.laser;
    if (this.label.visible) {
      this.label.text = effectLabels[effect.kind];
      this.label.tint = effectColors[effect.kind];
    }
  }

  update(motion: number) {
    const { kind, tick, x, y, endX, endY } = this.event;
    const age = Math.max(0, motion - tick);
    const duration = kind === KirillEffect.laser ? 17 : 83;
    if (age >= duration) return false;
    const t = age / duration;
    this.icon.clear();
    this.label.position.set(Math.max(190, Math.min(1730, x)) - x, Math.max(66, y - 60 - 44 * t) - y);
    this.label.alpha = clamp((1 - t) * 3);
    if (kind === KirillEffect.laser) {
      const dx = endX - x, dy = endY - y, length = Math.max(1, Math.hypot(dx, dy));
      this.icon.moveTo(0, 0).lineTo(dx, dy).stroke({ color: 0x55ceff, alpha: (1 - t) * .55, width: 21 });
      this.icon.moveTo(0, 0);
      for (let i = 1; i < 12; i++) {
        const offset = Math.sin(i * 4 + age * .8) * 18 * (1 - t);
        this.icon.lineTo(dx * i / 12 - dy / length * offset, dy * i / 12 + dx / length * offset);
      }
      this.icon.lineTo(dx, dy).stroke({ color: 0xd0ffff, alpha: 1 - t, width: 5, join: 'round' });
      this.icon.circle(dx, dy, 12 + 17 * t).stroke({ color: 0x9cecff, alpha: 1 - t, width: 3 });
    } else if (kind === KirillEffect.ban) {
      const wave = clamp(age / 26), color = effectColors[kind];
      if (wave < 1) {
        const r = 16 + (BAN_RADIUS - 16) * ease(wave);
        this.icon.circle(0, 0, r).fill({ color, alpha: (1 - wave) * .22 })
          .circle(0, 0, r).stroke({ color, alpha: 1 - wave, width: 9 * (1 - wave) + 2 });
        for (let i = 0; i < 12; i++) {
          const a = i * Math.PI / 6 + .18, d = r * (.52 + (i % 3) * .13);
          this.icon.circle(Math.cos(a) * d, Math.sin(a) * d, 4 + (i % 3) * 2).fill({ color: 0xffdc9b, alpha: 1 - wave });
        }
      }
    } else if (kind === KirillEffect.mock) {
      const pull = clamp(age / 37), color = effectColors[kind];
      if (pull < 1) for (let i = 0; i < 4; i++) {
        const r = (1 - pull) * (MOCK_RADIUS - 42 * i);
        const a = pull * 5 + i * 1.7;
        this.icon.arc(0, 0, r, a, a + 4.8).stroke({ color, width: 4, alpha: (1 - pull) * .9 });
      }
    } else {
      const color = effectColors[kind], pulse = clamp(age / 39);
      if (pulse < 1) this.icon.circle(0, 58, 29 + 62 * pulse).stroke({ color, alpha: 1 - pulse, width: 5 });
      this.label.position.y = Math.max(66, y + 11 - 58 * t) - y;
    }
    return true;
  }
}

export class KirillView {
  readonly flights = new Container();
  readonly fighter = new Container();
  readonly effects = new Container();
  private readonly rig = this.fighter.addChild(new Container());
  private readonly marker = this.fighter.addChildAt(new Graphics(), 0);
  private readonly body: Sprite;
  private readonly shirt: Sprite;
  private readonly bookGrip = new Container();
  private readonly book: Sprite;
  private readonly keyboard: Sprite;
  private readonly hands = new Graphics();
  private readonly bottle: Sprite;
  private readonly terminator: Sprite;
  private readonly notice = title('Мы напишем вам позже');
  private readonly code = [title('log.info()', codeStyle), title('sout', codeStyle)];
  private readonly flightViews = new Map<number, FlightView>();
  private readonly flightPool: FlightView[] = [];
  private readonly effectViews: EffectView[] = [];
  private readonly effectPool: EffectView[] = [];

  constructor(private readonly textures: Textures) {
    this.body = this.rig.addChild(sprite(textures.character_idle, 130));
    this.shirt = this.rig.addChild(sprite(textures['hawaiian-shirt'], 130));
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
    for (const layer of [this.flights, this.fighter, this.effects]) {
      layer.eventMode = 'none';
      layer.visible = false;
    }
  }

  reset() {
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

  update(state: KirillState | null, flights: ReadonlyMap<number, KirillFlightSample>, events: KirillEffectSample[],
         x: number, y: number, angle: number, motion: number, tick: number, bossScale: number, flightLead: number) {
    const active = !!state;
    this.flights.visible = this.fighter.visible = this.effects.visible = active;
    if (!state) {
      this.reset();
      events.length = 0;
      return;
    }
    const final = state.phase === KirillPhase.final;
    const transforming = state.phase === KirillPhase.transformation;
    this.pose(state, x, y, angle, motion, tick, bossScale, flightLead);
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
      view.update(flight, motion, final, this.textures);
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
      if (view.update(motion)) continue;
      view.root.visible = false;
      this.effectPool.push(view);
      this.effectViews.splice(i, 1);
    }
  }

  private pose(state: KirillState, x: number, y: number, angle: number, motion: number, tick: number,
               bossScale: number, flightLead: number) {
    const preparation = state.phase === KirillPhase.preparation, interview = state.phase === KirillPhase.interview;
    const transforming = state.phase === KirillPhase.transformation;
    const elapsed = Math.max(0, tick - state.started) / 60;
    const swing = state.bookTick > 0 ? (state.bookTick - 1 + Math.min(3, flightLead) * bossScale) / 60 : -1;
    const aim = swing >= 0 ? state.bookAngle : angle;
    const facing = Math.cos(aim) < 0 ? -1 : 1;
    this.fighter.position.set(x, y);
    this.rig.scale.set(facing, 1);
    this.rig.position.set(0, 0);
    this.rig.rotation = 0;
    this.rig.alpha = transforming ? Math.max(0, 1 - elapsed * 3) * .55 : 1;
    this.body.texture = motion < state.embarrassedUntil ? this.textures.character_embarrassed : this.textures.character_idle;
    this.shirt.visible = state.phase === KirillPhase.final;
    this.marker.clear();
    this.bookGrip.visible = preparation;
    this.bookGrip.rotation = 0;
    this.book.scale.x = facing * Math.abs(this.book.scale.x);
    if (swing >= 0) {
      const degrees = swing < .23 ? 125 * ease(swing / .23)
        : swing < .35 ? 125 - 213 * ease((swing - .23) / .12)
        : -88 * (1 - ease((swing - .44) / .32));
      const follow = swing < .23 ? -8 * ease(swing / .23)
        : swing < .35 ? -8 + 48 * ease((swing - .23) / .12) : 40 * (1 - ease((swing - .44) / .32));
      this.bookGrip.rotation = Math.atan2(Math.sin(aim), Math.abs(Math.cos(aim))) + degrees * Math.PI / 180;
      this.rig.position.set(Math.cos(aim) * follow * .62, Math.sin(aim) * follow * .62);
      this.rig.rotation = follow * .004 * facing;
      const danger = swing < .35 ? .25 + .5 * ease(swing / .35) : .75 * (1 - clamp((swing - .35) / .14));
      this.marker.circle(Math.cos(aim) * 88, Math.sin(aim) * 88, 64)
        .fill({ color: 0xf6a05e, alpha: danger * .16 }).stroke({ color: 0xf6a05e, alpha: danger, width: 3 });
      this.marker.circle(0, 0, 48).stroke({ color: 0xf6a05e, alpha: danger * .65, width: 2 });
    }

    const drinking = interview && elapsed < 1.03;
    this.bottle.visible = drinking;
    this.keyboard.visible = interview && !drinking;
    this.hands.clear();
    if (drinking) {
      const lift = ease(elapsed / .32) * (1 - ease((elapsed - .70) / .32));
      this.bottle.position.set(38 - lift * 20, 28 - lift * 42);
      this.bottle.rotation = -.12 - lift * 1.18;
      this.rig.rotation = -facing * lift * .07;
      this.bottle.alpha = clamp(elapsed * 12) * clamp((1.03 - elapsed) * 18);
    } else if (interview) {
      for (let i = 0; i < 2; i++) {
        this.hands.ellipse(i ? 25 : -25, 26 + 7 * Math.sin(elapsed * 32 + i * 2.7), 10, 6)
          .fill(0xe9ad83).stroke({ color: 0x52342e, width: 2 });
      }
    }
    const labelY = y < 185 ? 120 : -122;
    this.notice.visible = preparation && state.started > 0 && elapsed < 2.6;
    this.notice.position.set(Math.max(225, Math.min(1695, x)) - x, labelY);
    this.notice.alpha = clamp((2.6 - elapsed) * 3);
    for (let i = 0; i < 2; i++) {
      const label = this.code[i];
      const cycle = (elapsed + i * .44) % .88 / .88;
      label.visible = interview;
      label.tint = i === 0 ? 0xb3f6ca : 0xa3deff;
      label.position.set(Math.max(120, Math.min(1800, x)) - x + (i ? 46 : -44), Math.max(56, y - 122 - 38 * cycle) - y);
      label.alpha = clamp(cycle * 9) * clamp((1 - cycle) * 4.5);
    }

    this.terminator.visible = transforming;
    this.terminator.position.set(Math.max(142, Math.min(1778, x)) - x, Math.max(142, Math.min(938, y)) - y);
    this.terminator.alpha = clamp(elapsed * 14) * clamp((1 - elapsed) * 18);
    this.terminator.scale.set((.78 + .22 * ease(elapsed * 3.4)) * 284 / this.textures.terminator.width);
  }
}
