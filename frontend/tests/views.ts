import { Application, Container, Text, type Texture } from 'pixi.js';
import { loadGameAssets } from '../src/GameAssets';
import type { ViewFrame } from '../src/views/types';
import { world, arrowState, turnstileState, kirillFlights, mentorFlights, mentorPlanes, mentorMoney, vladKeys, vladCombines, vladKisses, type Actor, type Room } from '../src/store';
import { defaultSettings } from '../src/generated/settings.mjs';
import { vladTextures } from '../src/Vlad';
import { gothTextures } from '../src/VladGoths';
import { mentorTextures } from '../src/Mentor';
import { flyTextures } from '../src/Fly';
import { timurTextures } from '../src/Timur';
import { voltTextures } from '../src/VoltVfx';
import { symbioteTextures } from '../src/SymbioteVfx';
import { idleVladExtras, idleKit, idleKirillFinale, BrunoPhase, FightPhase, KirillPhase, BRUNO_Y } from '../src/protocol.mjs';
import type { CameraCue } from '../src/arenaGeometry.mjs';
import { ARENA_WIDTH, ARENA_HEIGHT } from '../src/arenaGeometry.mjs';
import { PassiveMeter } from '../src/PassiveMeter';

const check = (condition: boolean, message: string) => { if (!condition) throw new Error(message); };
async function run() {
  const preload = loadGameAssets();
  check(preload === loadGameAssets(), 'Preload and arena did not share pending graphics');
  const assets = await preload;
  check(await loadGameAssets() === assets, 'Successful graphics preload was not retained');
  check(document.querySelector('canvas') === null, 'Preloading attached an arena canvas');
  const { encounters: encounterFactories, hazards: hazardFactories, classes: classFactories } = assets;
  const [fly, timur, volt] = await Promise.all([flyTextures(), timurTextures(), voltTextures()]);
  const room = { epoch: 1, encounter: 'TIMUR', state: 'PLAYING', players: [], bossMaxHp: 5000,
    settings: { ...defaultSettings, tongueExtendDuration: .06, kirill: { bodyRadiusX: 51, bodyRadiusY: 91, bookSwingOffset: 88,
      bookSwingRadius: 64, bookCloseRadius: 48, bookWindup: .35, bookImpactDuration: .1, bookRecovery: .32,
      coconutRadius: 32, coconutBlastRadius: 175, coconutPullRadius: 255, transformationDuration: 1 } },
  } as unknown as Room;
  world.tick = world.motionTick = 0; world.bossHp = 5000;
  world.mentor = { phase:0, started:0, assistantX:180, assistantY:180, assistantHp:0, assistantMaxHp:150, assistantFacing:1, flightTime:0,
    assistantFrost:{stacks:0,freezeUntil:0,freezePower:0,scale:1},assistantStun:0,primaryStun:0,
    mentorEyes:{phase:0,time:0,target:0,left:0,right:0,strikeX:0,strikeY:0,locked:0},assistantEyes:{phase:0,time:0,target:0,left:0,right:0,strikeX:0,strikeY:0,locked:0},
    planes:{count:0,flights:[],removed:[]}, beamPhase: 2, beamAxis: 0, beamTime: 1, facing: 1, walkTime: 1, count: 128, flights: [], removed: [], money: [] };
  world.vlad = { ...idleVladExtras(), phase: 0, started: 0, facing: 1, walkTime: 1, strikeTime: -1, size: 1, keys: {count:0,flights:[],removed:[]}, combines: {count:0,flights:[],removed:[]} };
  world.kirill = { phase: 0, started: 0, embarrassedUntil: 0, bookTick: 0, bookAngle: 0, statuses: new Map(), count: 1, ...idleKirillFinale() };
  for (let i = 1; i <= 128; i++) {
    arrowState.set(i, { id: i, mode: 0, tick: 0, speed: 500, vx: 0, vy: 500,
      points: Array.from({ length: 18 }, (_, n) => n % 2 ? 40 + i * 5 + Math.floor(n / 2) * 10 : 80 + i * 10) });
    turnstileState.set(i, { id: i, tick: 0, x: i * 13, y: 600, vx: 60, vy: 0, angle: .5, scale: 1 });
  }
  kirillFlights.set(1, { id: 1, kind: 0, variant: 42, tick: 0, x: 900, y: 350, vx: 30, vy: 0, until: 600 });
  for (let i = 1; i <= 1000; i++) world.shots.set(i, {
    id: i, team: i % 7 === 0 ? 1 : 0, kind: i % 6, x: i * 19 % 1920, y: i * 13 % 1080, vx: 100, vy: 0, owner: 1, tick: 0, born: 0,
  });
  let backgroundTextures: Texture[] | undefined;
  for (let mount = 0; mount < 2; mount++) {
    const app = new Application();
    await app.init({ width: 1920, height: 1080, preference: 'webgl', background: '#160e0a' });
    document.getElementById('canvas')!.appendChild(app.canvas);
    const worldLayer = new Container(); app.stage.addChild(worldLayer);
    const projectiles = assets.projectiles(app, worldLayer); worldLayer.addChild(projectiles.layer); projectiles.mountEffects();
    for (const style of [0, 1, 2, 3, 4, 5]) check(projectiles.effects(style).layer.parent === worldLayer, 'Projectile effects escaped the camera container');
    const encounters = encounterFactories.map(f => f.create()), hazards = hazardFactories.map(f => f.create()), classes = classFactories.map(f => f.create());
    for (const view of encounters) {
      check(view.background.x === 0 && view.background.y === 0 && view.background.width === ARENA_WIDTH && view.background.height === ARENA_HEIGHT,
        'Background does not cover the arena at world origin');
      check(!view.background.visible, 'Inactive background was visible before its first frame');
      app.stage.addChildAt(view.background, 0);
    }
    check(new Set(encounters.map(v => v.background.texture)).size === encounters.length, 'Boss backgrounds must have independent asset identities');
    if (backgroundTextures) check(encounters.every((v, i) => v.background.texture === backgroundTextures![i]), 'Background texture cache changed across remounts');
    else backgroundTextures = encounters.map(v => v.background.texture);
    for (const view of encounters) app.stage.addChild(view.body, view.afterActors, view.overlay);
    for (const view of hazards) app.stage.addChild(view.layer);
    for (const view of classes) app.stage.addChild(view.layer);
    for (const view of classes) if (view.overlay) {
      app.stage.addChild(view.overlay);
      check(encounters.every(e => app.stage.getChildIndex(view.overlay!) > app.stage.getChildIndex(e.overlay)), 'Class mark overlay is below boss statuses');
    }
    const actors = new Map<number, { body: Container; visual: ReturnType<typeof classes[number]['createActor']>['visual'] }>();
    const classActors = classes.map((view, i) => {
      const actor = view.createActor(), body = new Container();
      body.addChild(actor.visual, actor.effects.root); app.stage.addChild(body, actor.effects.mist);
      body.position.set(200 + i * 250, 850); actors.set(i + 1, { body, visual: actor.visual }); return actor;
    });
    const frame: ViewFrame = { room, world, actors, now: 0, dt: 1 / 60, elapsed: 1 / 60, alpha: .5,
      extrapolate: .05, flightExtrapolation: .05, displayMotion: 3, bossX: 960, bossY: 540,
      living: true, cinematic: false, clearingCombat: false };
    const cue: CameraCue = { key: '', age: 0, duration: 0, x: 0, y: 0, hold: false };
    world.bruno.phase = BrunoPhase.intro; world.bruno.time = 1;
    check(encounters[0].camera(frame, cue) && cue.x === frame.bossX && cue.duration === 3 && !cue.hold, 'Intro camera focus/timing changed');
    world.fightPhase = FightPhase.absorption; world.fightTime = 3.9;
    check(encounters[0].camera(frame, cue) && cue.hold && cue.duration === 4, 'Absorption returned before revival');
    world.fightPhase = FightPhase.revival; world.bruno.phase = BrunoPhase.reviving;
    check(encounters[0].camera(frame, cue) && cue.y === BRUNO_Y && cue.duration === 3 && !cue.hold, 'Revival did not focus Bruno and return');
    world.kirill!.phase = KirillPhase.transformation;
    check(encounters[1].camera(frame, cue) && cue.x === frame.bossX && cue.duration === 1 && !cue.hold, 'Kirill camera ignored transformation timing');
    world.kirill!.phase = KirillPhase.preparation; world.bruno.phase = BrunoPhase.dormant; world.fightPhase = FightPhase.opening;
    check(!encounters[0].camera(frame, cue) && !encounters[1].camera(frame, cue), 'Combat retained a cinematic camera');
    let shotViews = 0;
    for (let wave = 0; wave < encounters.length * 2; wave++) {
      for (const view of encounters) view.reset();
      const encounter = encounters[wave % encounters.length]; encounter.update(frame);
      check(encounters.every(view => view.body.visible === (view === encounter)), 'Inactive encounter leaked');
      check(encounters.every(view => view.background.visible === (view === encounter)), 'Encounter switch leaked a background');
      for (const view of hazards) view.update(frame);
      for (let i = 0; i < classActors.length; i++) {
        const actor = { id: i + 1, hp: 100, kit: { ...idleKit(), kind: i, stacks: 3, brood: 3, shield: 3 } } as Actor;
        const view = classActors[i], meter = view.effects.root.getChildByLabel('passive-meter') as PassiveMeter;
        const capacity = meter.children.length;
        for (const [stacks, cap] of [[0, 1], [3, 7], [29, 30], [150, 150], [10010, 10010]]) {
          actor.kit.stacks = stacks;
          view.update(actor, 3, .016, 0, true, cap, 155, cap);
          check(meter.visible === (i === 0 || i === 3), 'Passive meter leaked into another class');
          if (meter.visible) {
            const label = meter.children.find(c => c instanceof Text) as Text;
            check(label.text === `${stacks}/${cap}`, 'Passive meter lost exact personal resource count');
            check(label.width <= 60.01, 'Upgraded passive count escaped its badge');
            const fill = meter.children.slice(-10).reduce((sum, segment) => sum + segment.children[1].scale.x, 0);
            check(Math.abs(fill - stacks / cap * 10) < .001, 'Passive meter misrepresented a custom cap');
          }
          check(meter.children.length === capacity, 'Passive meter allocated more display objects');
        }
        actor.hp = 0; view.update(actor, 3, .016, 0, true, 10);
        check(!view.effects.root.visible, 'Dead actor retained class decoration');
        actor.hp = 10; view.update(actor, 3, .016, 0, false, 10);
        check(!view.effects.root.visible, 'Inactive play retained class decoration');
        view.reset(); check(!meter.visible, 'Reset retained passive meter');
      }
      projectiles.update(frame); projectiles.updateEffects(.016, actors);
      if (!shotViews) shotViews = projectiles.layer.children.length;
      check(projectiles.layer.children.length === shotViews, 'Projectile pool grew after wave reset');
      projectiles.reset();
      check(projectiles.layer.children.every(view => !view.visible), 'Projectile reset left visible shots');
      for (const view of hazards) { view.reset(); view.reset(); }
      app.renderer.render(app.stage);
    }
    const vladView = encounters[3];
    let vladCapacity = 0;
    for (let cycle = 0; cycle < 3; cycle++) {
      world.vlad!.phase = 2; world.vlad!.size = 2;
      for (let id = 1; id <= 128; id++) {
        vladKeys.set(id, {id,tick:0,x:900,y:500,vx:1000,vy:0,angle:0,radius:24,owner:-1});
        vladCombines.set(id, {id,tick:0,x:900,y:500,vx:750,vy:0,angle:0,radius:180,owner:-1});
      }
      frame.cinematic = false; vladView.update(frame);
      const [combines, keys, rig] = vladView.body.children as Container[];
      check(combines.children.length === 128 && keys.children.length === 128, 'Vlad flight pools exceeded capacity');
      check(Math.abs(combines.children[0].rotation - Math.PI / 2) < .001, 'Combine cutter does not face travel');
      check(Math.abs(rig.scale.x - 1.44) < .001, 'Vlad second phase did not double the rig');
      world.vlad!.facing = -1; vladView.update(frame); check(rig.scale.x < 0, 'Vlad walking did not mirror');
      const capacity = combines.children.length + keys.children.length;
      if (vladCapacity) check(capacity === vladCapacity, 'Vlad pool grew after reset'); vladCapacity = capacity;
      world.vlad!.phase = 1; frame.cinematic = true; vladView.update(frame);
      check(vladView.camera(frame, cue) && cue.duration === room.settings.vladTransformationDuration, 'Vlad cinematic camera missing');
      check(!combines.visible && !keys.visible, 'Vlad cutscene retained active hazards');
      vladView.reset(); vladView.reset(); vladKeys.clear(); vladCombines.clear();
      check(!vladView.body.visible && keys.children.every(s => !s.visible), 'Vlad reset leaked flights');
      world.vlad!.phase = 0; world.vlad!.size = 1; world.vlad!.facing = 1; frame.cinematic = false;
    }
    for(let cycle=0;cycle<3;cycle++){
      const state=world.vlad!;state.phase=4;state.size=1;state.rageUntil=600;state.rate=2;
      state.goths=Array.from({length:3},(_,i)=>({x:700+i*200,y:500,hp:i===0?0:100,maxHp:100,facing:1,walkTime:1,frost:{stacks:0,freezeUntil:0,freezePower:0,scale:1},stun:0}));
      for(let id=1;id<=128;id++)vladKisses.set(id,{id,tick:0,x:700,y:500,vx:450,vy:0,angle:0,radius:14,owner:id%3});
      vladView.update(frame);
      const bodies=vladView.body.getChildByLabel('goth-bodies')!,overhead=vladView.body.getChildByLabel('goth-overhead')!,kisses=vladView.body.getChildByLabel('goth-kisses')!;
      check(bodies.children.filter(c=>c.visible).length===2,'Dead Goth remained visible');
      check(overhead.children.filter(c=>c.label==='goth-health'&&c.visible).length===2,'Goth health was not attached above living rigs');
      check(kisses.children.length===128,'Kiss pool exceeded its bound');
      state.phase=6;state.size=2;state.sword={phase:3,age:.18,angle:0,targetX:1200,targetY:500};
      state.ghosts=Array.from({length:16},(_,i)=>({id:i+1,x:500+i*40,y:600,angle:0,age:.6}));
      vladView.update(frame);
      const ghosts=vladView.body.getChildByLabel('vlad-phantoms')!;
      check(ghosts.children.length===32,'Phantom rig capacity changed');
      check(!bodies.visible&&!overhead.visible,'Goths leaked into the sword finale');
      vladView.reset();vladView.reset();vladKisses.clear();state.ghosts=[];state.goths=[];state.phase=0;state.size=1;state.rageUntil=0;state.rate=1;
      check(ghosts.children.every(c=>!c.visible),'Reset retained a phantom');
    }
    const mentorView = encounters[2];
    let flightCapacity = 0, moneyCapacity = 0;
    for (let pass = 0; pass < 3; pass++) {
      for (let id = 1; id <= 128; id++) {
        mentorFlights.set(id, { id, tick: 0, x: 100 + id * 20, y: 100, vx: 270, vy: 0, angle: 0, target: 0 });
        mentorMoney.push({ player: 1, tick: 0, x: 500, y: 500 });
      }
      mentorView.update(frame);
      const flights = mentorView.body.children[1] as Container, fighter = mentorView.body.children[3] as Container;
      const money = mentorView.afterActors.children[0] as Container;
      check(flights.children.length === 128 && money.children.length === 96, 'Mentor pools exceeded or missed their bounds');
      if (!pass) { flightCapacity = flights.children.length; moneyCapacity = money.children.length; }
      check(flights.children.length === flightCapacity && money.children.length === moneyCapacity, 'Mentor pools grew after reset');
      world.mentor!.facing = -1; world.mentor!.beamAxis = 1; mentorView.update(frame);
      check(fighter.scale.x < 0 && fighter.scale.y > 0, 'Mentor did not mirror the complete walking rig');
      const ground = mentorView.body.children[0] as Container;
      const beams = ground.children.slice(2);
      for (const axis of [0, 1]) {
        world.mentor!.beamAxis = axis; mentorView.update(frame);
        check(beams.length === 7 && beams.every(beam => beam.visible && beam.rotation === (axis === 0 ? 0 : Math.PI / 2)),
          'Mentor must project exactly seven beams using only the selected axis');
        check(beams.every((beam, i) => Math.abs((axis === 0 ? beam.position.y / ARENA_HEIGHT : beam.position.x / ARENA_WIDTH) - (i + 1) / 8) < .001),
          'Mentor beam positions must agree with the authoritative hitboxes');
      }
      check((flights.children[0] as Container).children[1].width > 100, 'Torpedo body did not grow to fly size');
      frame.displayMotion = 60; mentorView.update(frame);
      check(Math.abs(Math.min(...flights.children.filter(v => v.visible).map(v => v.position.x)) - 390) < .001, 'Straight torpedo stopped extrapolating after its birth sample');
      frame.displayMotion = 3;
      mentorView.reset(); mentorView.reset();
      check(!mentorView.body.visible && flights.children.every(v => !v.visible) && money.children.every(v => !v.visible), 'Mentor reset leaked decoration');
      mentorFlights.clear(); mentorMoney.length = 0;
    }
    // Both revived targets, cinematic cues and the new bounded projectile pool survive remounts.
    const stage = world.mentor!, assistantBody = mentorView.body.children[4] as Container;
    const planeLayer = mentorView.body.children[2] as Container;
    for (let pass = 0; pass < 3; pass++) {
      stage.phase = 4; stage.assistantHp = 150; stage.assistantX = 900; stage.assistantY = 500;
      stage.mentorEyes.phase = stage.assistantEyes.phase = 2;
      stage.assistantEyes.left = stage.assistantEyes.right = Math.PI / 2;
      for (let id = 1; id <= 128; id++) mentorPlanes.set(id, { id, tick: 0, x: 900, y: 500, vx: 300, vy: 0, target: 0, angle: 0 });
      frame.cinematic = false; mentorView.update(frame);
      check(assistantBody.visible && planeLayer.children.length === 128, 'Assistant or bounded wood plane pool missing');
      const craft = assistantBody.children[0] as Container;
      const eye = craft.toGlobal({ x: 231, y: 64 });
      const bodyCenter = assistantBody.toGlobal({ x: 0, y: 0 });
      check(Math.abs(eye.x - bodyCenter.x + 12.35 * stage.assistantFacing) < .001 && Math.abs(eye.y - bodyCenter.y + 62.4) < .001,
        'Assistant laser origin no longer matches the neutral supplied rig');
      for (const phase of [1, 3]) {
        stage.phase = phase; frame.cinematic = true; world.tick = stage.started + 330;
        mentorView.update(frame);
        const cue = {} as CameraCue;
        check(mentorView.camera(frame, cue) && cue.duration === (phase === 1 ? 9.5 : 9), 'Mentor cutscene camera cue missing');
      }
      mentorView.reset(); mentorView.reset(); mentorPlanes.clear();
      check(!assistantBody.visible && planeLayer.children.every(s => !s.visible), 'Assistant reset leaked decoration');
    }
    stage.phase = 0; stage.assistantHp = 0; stage.mentorEyes.phase = stage.assistantEyes.phase = 0; frame.cinematic = false;
    // Authoritative idle/cooldown must remove old attack geometry even before interpolation advances.
    const timurView = encounters[0], timurRig = timurView.body.children[0] as Container;
    const brunoRig = timurView.body.children[1] as Container;
    for (const phase of [1, 3]) {
      world.tongue = { phase, time: .2, target: 1, attackId: 7, strikeX: 1200, strikeY: 700, tipX: 1200, tipY: 700 };
      world.previousTongue = world.tongue; frame.alpha = 0;
      world.bruno.phase = 0;
      timurView.update(frame);
      check(timurRig.children[phase === 1 ? 3 : 2].getLocalBounds().width > 0, 'Attack fixture has no geometry');
      world.previousTongue = world.tongue;
      world.tongue = { ...world.tongue, phase: 0, time: 0, target: 0 };
      timurView.update(frame);
      check(timurRig.children[2].getLocalBounds().width === 0 && timurRig.children[3].getLocalBounds().width === 0,
        'Cancelled tongue retained geometry during interpolation');
    }
    for (const phase of [3, 4]) {
      world.bruno = { ...world.bruno, phase, hp: 100, x: 960, target: 1, strikeX: 1200, strikeY: 700, locked: true };
      world.previousBruno = world.bruno;
      timurView.update(frame);
      check(brunoRig.children[1].getLocalBounds().width > 0, 'Laser fixture has no geometry');
      world.previousBruno = world.bruno;
      world.bruno = { ...world.bruno, phase: 5, target: 0, locked: false };
      timurView.update(frame);
      check(brunoRig.children[1].getLocalBounds().width === 0 && !brunoRig.children[2].visible,
        'Cancelled lasers retained warning/beam geometry');
    }
    // Both styles must reuse the same compatible Volt rig, restoring its ordinary appearance.
    const powered = projectiles.effects(4), ordinary = projectiles.effects(3);
    check(powered === ordinary, 'Volt styles no longer share an effect pool');
    projectiles.destroy(); projectiles.destroy();
    for (const view of [...encounters, ...hazards, ...classes, ...classActors]) { view.destroy(); view.destroy(); }
    app.destroy(true, { children: true, texture: false });
    check(backgroundTextures.every(texture => !texture.destroyed && texture.source.resource !== null), 'Shared background texture was destroyed');
    check(!fly.body.destroyed && fly.body.source.resource !== null, 'Shared fly texture was destroyed');
  }
  check(await flyTextures() === fly && await timurTextures() === timur && await voltTextures() === volt, 'Texture cache changed across mounts');
  check(Object.values(await symbioteTextures()).every(t => !t.destroyed && !t.source.destroyed), 'Slime atlas destroyed across mounts');
  check(Object.values(await mentorTextures()).every(t => !t.destroyed && !t.source.destroyed), 'Mentor art destroyed across mounts');
  check(Object.values(await vladTextures()).every(t => !t.destroyed && !t.source.destroyed), 'Vlad art destroyed across mounts');
  check(Object.values(await gothTextures()).every(t=>!t.destroyed&&!t.source.destroyed),'Goth art destroyed across mounts');
  document.getElementById('result')!.textContent = 'PASS: shared graphics preload before renderer creation; independent arena backgrounds and cached texture survival; cinematic camera cues and world effect parenting; immediate tongue/laser cancellation; two WebGL mounts; all four encounters; Vlad mirrored gait, doubled rig, forward combines, 256 pooled flights and cinematic/reset lifecycle; five classes; all six projectile styles; 1,000 pooled shots; 128 rain and 128 gate views; 128 torpedoes, 128 wood planes and 96 money effects; Alexander eye alignment and cutscene/reset lifecycle; mirrored Mentor gait and both beam axes; repeated wave reset/destroy; shared texture identity.';
}
run().catch(error => { document.getElementById('result')!.textContent = `FAIL: ${error.stack ?? error}`; throw error; });
