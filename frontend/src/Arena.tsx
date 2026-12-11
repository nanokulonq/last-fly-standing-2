import { t } from './i18n.mjs';
import { useEffect, useRef } from 'react';
import { Application, Container, Graphics, Text } from 'pixi.js';
import { BrunoPhase, isCutscene, movement, dashDirection } from './protocol.mjs';
import { combatEvents, metrics, send, useGame, world } from './store';
import { playerSettings } from './progression';
import { PlayerHitVfx } from './PlayerHitVfx';
import { hitDefaults } from './hitStagger.mjs';
import type { Fly } from './Fly';
import { PlayerHealth } from './PlayerHealth';
import { classProjectileStyle, ProjectileStyle } from './projectiles.mjs';
import type { ProjectileViews } from './views/ProjectileViews';
import type { EncounterView } from './views/EncounterViews';
import type { HazardView } from './views/HazardViews';
import { classSpeed, classDashCost, type ClassView, type ClassModule } from './views/ClassViews';
import { loadGameAssets } from './GameAssets';
import { actionForCode, getBindings, keyLabel, MOVEMENT_CODES, normalizeCode } from './keyBindings.mjs';
import { useKeyBindings } from './KeyBindingSettings';
import type { ViewFrame } from './views/types';
import { ARENA_WIDTH, ARENA_HEIGHT, CENTER_X, CENTER_Y, VIEW_WIDTH, VIEW_HEIGHT, ArenaCamera, cursorWorldX, cursorWorldY, type CameraCue } from './arenaGeometry.mjs';

const colors = [0xc9ef80, 0x87ccea, 0xe3a2ed, 0xf7c77b, 0x8ce3c1, 0xf8a8ac, 0xb8b3ff, 0xeee69c];
export function Arena({ spectator = false, inputBlocked = false }: { spectator?: boolean; inputBlocked?: boolean }) {
  const host = useRef<HTMLDivElement>(null);
  const blocked = useRef(inputBlocked);
  blocked.current = inputBlocked;
  const bindings = useKeyBindings();
  useEffect(() => {
    const app = new Application(); let disposed = false, initialized = false;
    const keys = new Set<string>(); let fire = false, aimX = CENTER_X, aimY = CENTER_Y, sequence = 0;
    const camera = new ArenaCamera();
    const spectatorTarget = { x: CENTER_X, y: CENTER_Y };
    const cameraCue: CameraCue = { key: '', age: 0, duration: 1, x: CENTER_X, y: CENTER_Y, hold: false };
    const viewport = { left: 0, top: 0, right: VIEW_WIDTH, bottom: VIEW_HEIGHT };
    let pointerX: number | undefined, pointerY: number | undefined, resetCamera = true;
    function refreshAim() {
      if (!initialized || pointerX === undefined || pointerY === undefined) return;
      const rect = app.canvas.getBoundingClientRect();
      if (!rect.width || !rect.height) return;
      aimX = cursorWorldX(pointerX, rect, camera.x);
      aimY = cursorWorldY(pointerY, rect, camera.y);
    }
    let localX = 0, localY = 0, lastTick = -1, localEpoch = -1, localRoom = '', previousFrame = performance.now(), fpsAt = previousFrame, frames = 0;
    let predictedDash: { seq: number; until: number; dx: number; dy: number } | undefined, lastRewind = -100;
    const actors = new Map<number, { body: Container; visual: Fly; name: Text; health: PlayerHealth; classView: ClassView; aura: Graphics; stun: Graphics }>();
    let projectiles: ProjectileViews | undefined, frozen = false;
    const encounters = new Map<string, EncounterView>(), hazards: HazardView[] = [];
    const classes = new Map<number, ClassModule>();
    let activeEncounter: EncounterView | undefined;
    const reset = () => { keys.clear(); fire = false; transmit(); };
    const keydown = (e: KeyboardEvent) => {
      if (e.code === 'F3') { e.preventDefault(); useGame.setState(s => ({ debug: !s.debug })); return; }
      if (blocked.current || !controlledRoom()) return;
      refreshAim();
      const code = normalizeCode(e.code), action = actionForCode(getBindings(), code);
      if (action === 'q' || action === 'e') { e.preventDefault(); if (!e.repeat) cast(action.toUpperCase()); return; }
      const dash = action === 'dash';
      if (dash || code === 'Space' || MOVEMENT_CODES.includes(code)) e.preventDefault();
      if (dash && e.repeat) return;
      const pressed = dash && !keys.has(code);
      keys.add(code);
      if (pressed) {
        const { room, id } = useGame.getState(), player = world.actors.find(p => p.id === id), now = performance.now();
        const motion = world.motionTick + (now - world.received) * .06;
        const status = world.kirill?.statuses.get(id);
        const cost = room ? playerSettings(room, id).playerDashCost * classDashCost(player, world.motionTick) : Infinity;
        if (room && player && world.motionTick >= Math.max(status?.stunnedUntil ?? 0, status?.pullUntil ?? 0)
          && player.stamina >= cost && motion >= player.dashUntil && (!predictedDash || now >= predictedDash.until)) {
          predictedDash = { ...dashDirection(movement(keys), localX, localY, aimX, aimY, player.angle), seq: sequence + 1, until: now + 500 };
        }
        transmit();
      }
    };
    const keyup = (e: KeyboardEvent) => { const code = normalizeCode(e.code); keys.delete(code); if (actionForCode(getBindings(), code) === 'dash') transmit(); };
    const aim = (e: PointerEvent) => {
      pointerX = e.clientX; pointerY = e.clientY; refreshAim();
    };
    const down = (e: PointerEvent) => {
      if (e.button !== 0 || blocked.current || !controlledRoom()) return;
      aim(e);
      const { id } = useGame.getState(), actor = actors.get(id);
      const kind = world.actors.find(p => p.id === id)?.kit.kind;
      const effect = projectiles?.effects(classProjectileStyle(kind));
      if (actor && world.motionTick >= (world.kirill?.statuses.get(id)?.stunnedUntil ?? 0))
        effect?.fire(id, actor.body.x, actor.body.y, Math.atan2(aimY - actor.body.y, aimX - actor.body.x));
      fire = true; transmit();
    };
    const up = () => { fire = false; transmit(); };
    // Chorded clicks (left + right) arrive as mousedown without pointerdown; block their selection/drag default.
    const suppressSelection = (e: MouseEvent) => {
      e.preventDefault();
      if (document.activeElement instanceof HTMLElement && document.activeElement !== document.body) document.activeElement.blur();
      window.getSelection()?.removeAllRanges();
    };
    // The native menu would capture input (stuck keys, lost pointerup); editable fields keep it.
    const suppressContextMenu = (e: MouseEvent) => {
      const target = e.target instanceof Element ? e.target : null;
      if (!target?.closest('input, textarea, [contenteditable]:not([contenteditable="false"])')) e.preventDefault();
    };
    const visibility = () => { if (document.hidden) reset(); };
    function cast(slot: string) {
      if (blocked.current) return;
      const room = controlledRoom(); if (!room) return;
      if (world.motionTick < (world.kirill?.statuses.get(useGame.getState().id)?.stunnedUntil ?? 0)) return;
      refreshAim();
      send({ type: 'skill', epoch: room.epoch, slot, x: aimX, y: aimY });
    }
    const castEvent = (event: Event) => cast((event as CustomEvent<string>).detail);
    function controlledRoom() {
      const { room, id } = useGame.getState();
      return room?.state === 'PLAYING' && (room.startCountdown ?? -1) < 0 && !room.choosingUpgrades && !isCutscene(world.bruno.phase, world.fightPhase, world.kirill?.phase, world.mentor?.phase, world.vlad?.phase)
        && world.actors.some(p => p.id === id && p.hp > 0) ? room : null;
    }
    function transmit() {
      if (blocked.current) { keys.clear(); fire = false; }
      const room = controlledRoom(); if (!room) return;
      refreshAim();
      send({ type: 'input', epoch: room.epoch, seq: ++sequence, ...movement(keys), x: aimX, y: aimY, fire, dash: keys.has(getBindings().dash) });
    }
    const interval = setInterval(transmit, 1000 / 30);
    async function initialize() {
      await app.init({ width: VIEW_WIDTH, height: VIEW_HEIGHT, background: '#080b10', antialias: true, preference: 'webgl', resolution: 1 });
      initialized = true; if (disposed) { app.destroy(true, { children: true, texture: false }); return; }
      host.current!.appendChild(app.canvas);
      const worldLayer = new Container(), arenaLayer = new Container();
      worldLayer.label = 'arena-world'; arenaLayer.label = 'arena-content';
      app.stage.addChild(worldLayer); worldLayer.addChild(arenaLayer);
      // Hide hazard births/flight outside the wall without changing simulation.
      const boundary = new Graphics().rect(0, 0, ARENA_WIDTH, ARENA_HEIGHT).fill(0xffffff);
      worldLayer.addChild(boundary); arenaLayer.mask = boundary;
      const wall = new Graphics().rect(-14, -14, ARENA_WIDTH + 28, ARENA_HEIGHT + 28).stroke({ color: 0x49392f, width: 28 })
        .rect(-3, -3, ARENA_WIDTH + 6, ARENA_HEIGHT + 6).stroke({ color: 0xba9470, width: 6 });
      worldLayer.addChild(wall);
      const { projectiles: createProjectiles, encounters: encounterFactories, hazards: hazardFactories, classes: classFactories } = await loadGameAssets();
      if (disposed) return;
      for (const factory of encounterFactories) {
        const view = factory.create(); encounters.set(factory.id, view); arenaLayer.addChild(view.background);
      }
      const mistLayer = new Container(); arenaLayer.addChild(mistLayer);
      const projectilesView = projectiles = createProjectiles(app, arenaLayer);
      for (const factory of hazardFactories) {
        const view = factory.create(); hazards.push(view);
      }
      for (const view of hazards) if (view.plane === 'ground') arenaLayer.addChild(view.layer);
      arenaLayer.addChild(projectilesView.layer);
      for (const view of hazards) if (view.plane === 'flight') arenaLayer.addChild(view.layer);
      for (const view of encounters.values()) arenaLayer.addChild(view.body);
      const actorLayer = new Container(); arenaLayer.addChild(actorLayer);
      for (const view of encounters.values()) arenaLayer.addChild(view.afterActors);
      projectilesView.mountEffects();
      const effectsFor = (style: number) => projectilesView.effects(style);
      for (const factory of classFactories) {
        const view = factory.create(); classes.set(factory.id, view); arenaLayer.addChild(view.layer);
      }
      const playerHits = new PlayerHitVfx(); arenaLayer.addChild(playerHits.layer);
      for (const view of encounters.values()) arenaLayer.addChild(view.overlay);
      for (const view of classes.values()) if (view.overlay) arenaLayer.addChild(view.overlay);
      const frame: ViewFrame = { room: useGame.getState().room!, world, actors, now: 0, dt: 0, elapsed: 0, alpha: 0,
        extrapolate: 0, flightExtrapolation: 0, displayMotion: 0, bossX: 0, bossY: 0, living: false, cinematic: false, clearingCombat: false, viewport };
      function updateCamera(x: number, y: number, encounter: EncounterView) {
        if (resetCamera) { camera.reset(x, y); if (world.tick >= 0) resetCamera = false; }
        camera.update(x, y, frame.living && frame.cinematic && encounter.camera(frame, cameraCue) ? cameraCue : null, frame.elapsed);
        worldLayer.position.set(VIEW_WIDTH / 2 - camera.x, VIEW_HEIGHT / 2 - camera.y);
        viewport.left = camera.x - VIEW_WIDTH / 2; viewport.right = camera.x + VIEW_WIDTH / 2;
        viewport.top = camera.y - VIEW_HEIGHT / 2; viewport.bottom = camera.y + VIEW_HEIGHT / 2;
        refreshAim();
      }
      app.canvas.addEventListener('pointermove', aim); app.canvas.addEventListener('pointerdown', down); app.canvas.addEventListener('mousedown', suppressSelection);
      window.addEventListener('pointerup', up); window.addEventListener('keydown', keydown); window.addEventListener('keyup', keyup); window.addEventListener('blur', reset); document.addEventListener('visibilitychange', visibility);
      window.addEventListener('cast-skill', castEvent); window.addEventListener('contextmenu', suppressContextMenu);
      app.ticker.add(() => {
        const now = performance.now(), frameMs = now - previousFrame, dt = Math.min(.05, frameMs / 1000); previousFrame = now;
        metrics.frameMs = frameMs; frames++; if (now - fpsAt >= 500) { metrics.fps = Math.round(frames * 1000 / (now - fpsAt)); frames = 0; fpsAt = now; }
        const { room, id, ping } = useGame.getState(); if (!room) return;
        const encounter = encounters.get(room.encounter);
        if (!encounter) throw new Error('Unsupported encounter view');
        if (activeEncounter !== encounter) { activeEncounter?.reset(); activeEncounter = encounter; }
        if (localEpoch !== room.epoch || localRoom !== room.code) {
          localEpoch = room.epoch; localRoom = room.code; lastTick = -1; predictedDash = undefined; lastRewind = -100; keys.clear(); fire = false;
          projectilesView.reset(); playerHits.reset(); frozen = false;
          resetCamera = true;
          for (const view of classes.values()) view.reset();
          for (const view of hazards) view.reset();
          for (const view of encounters.values()) view.reset();
          for (const entity of actors.values()) entity.classView.reset();
        }
        const alpha = Math.min(1, (now - world.received) / 50);
        const bossX = world.previousBossX + (world.bossX - world.previousBossX) * alpha, bossY = world.previousBossY + (world.bossY - world.previousBossY) * alpha;
        const living = room.state === 'PLAYING';
        const brunoPhase = world.bruno.phase, fightPhase = world.fightPhase;
        const cinematic = (room.startCountdown ?? -1) >= 0 || !!room.choosingUpgrades || isCutscene(brunoPhase, fightPhase, world.kirill?.phase, world.mentor?.phase, world.vlad?.phase);
        const clearingCombat = cinematic && brunoPhase !== BrunoPhase.intro;
        if (cinematic !== frozen) {
          frozen = cinematic;
          if (frozen) { keys.clear(); fire = false; predictedDash = undefined; }
          if (clearingCombat) { projectilesView.resetEffects(); for (const view of classes.values()) view.reset(); playerHits.reset(); for (const e of actors.values()) e.visual.stagger.reset(); encounter.reset(); }
          lastTick = -1;
        }
        const input = movement(keys);
        const displayMotion = world.motionTick + (cinematic ? 0 : Math.min(.15, (now-world.received)/1000)*60);
        frame.room = room; frame.now = now; frame.dt = dt; frame.elapsed = frameMs / 1000; frame.alpha = alpha;
        frame.extrapolate = Math.min(.15, (now - world.received) / 1000);
        frame.flightExtrapolation = cinematic ? 0 : frame.extrapolate; frame.displayMotion = displayMotion;
        frame.bossX = bossX; frame.bossY = bossY; frame.living = living; frame.cinematic = cinematic;
        frame.clearingCombat = clearingCombat;
        for (const view of hazards) view.update(frame);
        playerHits.update(cinematic ? 0 : frameMs / 1000);
        let cameraFollowed = false;
        for (const player of world.actors) {
          // Room membership can update before the next combat snapshot.
          if (!room.players.some(p => p.id === player.id)) continue;
          let entity = actors.get(player.id);
          if (!entity) {
            const body = new Container(), classView = classes.get(player.kit.kind)!.createActor(), visual = classView.visual;
            const aura = new Graphics().circle(0,0,47).fill({color:0xff394f,alpha:.15}).circle(0,0,39).stroke({color:0xff6170,width:3,alpha:.7}); aura.visible=false;body.addChild(aura,visual);
            const name = new Text({ text: room.players.find(p => p.id === player.id)?.name ?? t('Fly'), style: { fontFamily: 'system-ui', fontSize: 19, fill: colors[room.players.findIndex(p => p.id === player.id) % 8], align: 'center' } }); name.anchor.set(.5); name.y = -79;
            const health = new PlayerHealth(); health.y = -63;
            const stun = new Graphics().ellipse(0, 0, 49, 27).stroke({ color: 0xffd46a, alpha: .7, width: 3 });
            for (let i = 0; i < 3; i++) {
              const a = i * 2 * Math.PI / 3;
              stun.star(49 * Math.cos(a), 27 * Math.sin(a), 4, 9, 4).fill(0xffe192);
            }
            stun.visible = false;
            body.addChild(classView.effects.root, stun, name, health); mistLayer.addChild(classView.effects.mist);
            actorLayer.addChild(body); entity = { body, visual, name, health, classView, aura, stun }; actors.set(player.id, entity);
          }
          const old = world.previous.find(p => p.id === player.id) ?? player;
          const buff = world.pickups.buffs.find(b=>b.id===player.id);
          const status = world.kirill?.statuses.get(player.id);
          const stunned = world.motionTick < (status?.stunnedUntil ?? 0);
          const pulled = world.motionTick < (status?.pullUntil ?? 0);
          const blinked = old.kit.blinkSerial !== player.kit.blinkSerial;
          let x = blinked ? player.x : old.x + (player.x - old.x) * alpha, y = blinked ? player.y : old.y + (player.y - old.y) * alpha;
          if (blinked && player.id === id) { lastTick = -1; predictedDash = undefined; localX = player.x; localY = player.y; }
          if (player.id === id && (stunned || pulled)) {
            lastTick = -1; predictedDash = undefined; localX = x; localY = y;
          } else if (player.id === id && !cinematic && player.hp > 0) {
            if (buff && buff.rewindTick !== lastRewind && world.motionTick-buff.rewindTick<45) {
              lastRewind=buff.rewindTick;lastTick=-1;predictedDash=undefined;
            }
            if (predictedDash && player.seq >= predictedDash.seq) predictedDash = undefined;
            const motion = world.motionTick + Math.min(.15, (now - world.received) / 1000) * 60;
            const dash = predictedDash && now < predictedDash.until ? predictedDash
              : motion < player.dashUntil ? { dx: player.dashX, dy: player.dashY } : undefined;
            const speed = playerSettings(room, player.id).playerSpeed * classSpeed(player, world.motionTick, room.players.find(p => p.id === player.id)?.upgrades?.afterburnSpeedPercent ?? 60);
            const forced = !predictedDash && motion < player.forcedUntil;
            const vx = forced ? player.forcedVx : dash ? dash.dx * playerSettings(room, player.id).playerDashSpeed : input.dx * speed;
            const vy = forced ? player.forcedVy : dash ? dash.dy * playerSettings(room, player.id).playerDashSpeed : input.dy * speed;
            if (lastTick !== world.tick) {
              const lead = Math.min(.1, ping / 2000, forced ? Math.max(0, (player.forcedUntil - world.motionTick) / 60) : .1);
              const tx = player.x + vx * lead, ty = player.y + vy * lead;
              if (lastTick < 0 || Math.hypot(tx - localX, ty - localY) > 120) { localX = tx; localY = ty; }
              else { localX += (tx - localX) * .35; localY += (ty - localY) * .35; }
              lastTick = world.tick;
            }
            if (living && player.hp > 0) { localX += vx * dt; localY += vy * dt; }
            localX = Math.max(20, Math.min(ARENA_WIDTH - 20, localX)); localY = Math.max(20, Math.min(ARENA_HEIGHT - 20, localY)); x = localX; y = localY;
          }
          if (living && !cinematic && player.hp > 0) {
            const predicted = player.id === id && !stunned && !pulled && !blinked;
            const contact = encounter.clip(predicted ? player.x : x, predicted ? player.y : y, x, y, frame);
            if (contact) {
              x = contact.x; y = contact.y;
              if (predicted) { localX = x; localY = y; }
            }
          }
          entity.body.position.set(x, y); entity.body.alpha = player.hp > 0 ? 1 : .22;
          if (player.id === id) {
            // Aim and facing use the camera that will render this same frame.
            if (player.hp > 0 || !living) { updateCamera(x, y, encounter); cameraFollowed = true; }
            if (player.hp <= 0) { lastTick = -1; predictedDash = undefined; keys.clear(); fire = false; }
          }
          const protectedNow = living && player.hp > 0 && world.motionTick < player.invulnerableUntil;
          const ghost = living && !!buff && world.motionTick<buff.ghostUntil;
          const lastChance = living && player.hp>0 && player.hp<=2 && !!buff && !!(buff.flags&2);
          entity.visual.alpha = ghost ? .2+.5*Math.sin(displayMotion*.35)**2 : protectedNow ? .55 + .25 * Math.sin(now / 45) ** 2 : 1;
          const bodyTint = ghost ? 0xa8d5ff : protectedNow ? 0x80ffae : lastChance ? 0xff7885 : 0xffffff;
          entity.aura.visible=lastChance;entity.aura.alpha=.6+.4*Math.sin(displayMotion*.15)**2;
          entity.aura.scale.set(1+.08*Math.sin(displayMotion*.15));
          entity.stun.visible = living && stunned && player.hp > 0;
          entity.stun.rotation = displayMotion * .17;
          const angle = player.id === id && !cinematic ? Math.atan2(aimY - y, aimX - x) : player.angle;
          const playerEffects = effectsFor(classProjectileStyle(player.kit.kind));
          const recoil = living && player.hp > 0 ? playerEffects.recoilFor(player.id) : 0;
          let hitThisFrame = false;
          // Events retain every actual hit, including several between rendered frames.
          if (!clearingCombat) for (const hit of combatEvents.playerHits) if (hit.player === player.id) {
            const age = Math.max(0, (world.tick - hit.tick) / 60 + (now - world.received) / 1000);
            if (age < hitDefaults.duration) {
              hitThisFrame = true;
              entity.visual.hit(hit.angle, age);
              // Attach to the displayed center, preserving the authoritative surface offset.
              playerHits.hit({ ...hit, x: x + hit.x - player.x, y: y + hit.y - player.y }, age, x, y);
            }
          }
          entity.visual.update(cinematic ? 0 : dt, angle, living && player.hp > 0, recoil, playerEffects.options.recoilDistance, playerEffects.options.recoilDegrees, bodyTint,
            cinematic || hitThisFrame ? 0 : frameMs / 1000);
          entity.health.update(player.hp, playerSettings(room, player.id).playerHp);
          const balance = playerSettings(room, player.id).classes;
          entity.classView.update(player, displayMotion, cinematic ? 0 : dt, angle, living, balance?.voltMaxCharges ?? 10,
            room.players.find(p => p.id === player.id)?.upgrades?.mistRadius ?? 155, balance?.aceMaxStacks ?? 10, room.players.find(p => p.id === player.id)?.upgrades?.shieldRadius ?? 85);
        }
        for (const [key, entity] of actors) if (!room.players.some(p => p.id === key)) { entity.classView.destroy(); entity.body.destroy({ children: true }); actors.delete(key); }
        if (!cameraFollowed) {
          spectatorTarget.x = bossX; spectatorTarget.y = bossY;
          if (living) encounter.spectate(frame, spectatorTarget);
          updateCamera(spectatorTarget.x, spectatorTarget.y, encounter);
        }
        const extrapolate = Math.min(.15, (now - world.received) / 1000);
        for (const shot of combatEvents.shots) if (living && !cinematic && shot.kind !== ProjectileStyle.aceEcho && actors.has(shot.owner))
          effectsFor(shot.kind).fire(shot.owner, shot.x, shot.y, Math.atan2(shot.vy, shot.vx), (world.tick - shot.born) / 60 + extrapolate);
        if (!clearingCombat) for (const hit of combatEvents.impacts) {
          const age = (world.tick - hit.tick) / 60 + extrapolate;
          encounter.hit(hit, age, frame, projectilesView);
        }
        for (const view of classes.values()) view.update(frame);
        combatEvents.shots.length = combatEvents.impacts.length = combatEvents.playerHits.length = combatEvents.volt.length = combatEvents.heals.length = 0;
        encounter.update(frame);
        projectilesView.updateEffects(cinematic ? 0 : frameMs / 1000, actors);
        projectilesView.update(frame);
      });
    }
    initialize().catch(error => { if (!disposed) useGame.setState({ error: `WebGL could not start: ${String(error)}` }); });
    return () => {
      disposed = true; clearInterval(interval); window.removeEventListener('pointerup', up); window.removeEventListener('keydown', keydown); window.removeEventListener('keyup', keyup); window.removeEventListener('blur', reset); document.removeEventListener('visibilitychange', visibility);
      window.removeEventListener('cast-skill', castEvent); window.removeEventListener('contextmenu', suppressContextMenu);
      projectiles?.destroy();
      for (const view of encounters.values()) view.destroy();
      for (const view of hazards) view.destroy();
      for (const view of classes.values()) view.destroy();
      for (const entity of actors.values()) entity.classView.destroy();
      actors.clear();
      if (initialized) {
        app.canvas.removeEventListener('pointermove', aim); app.canvas.removeEventListener('pointerdown', down); app.canvas.removeEventListener('mousedown', suppressSelection);
        app.destroy(true, { children: true, texture: false });
      }
    };
  }, []);
  return <div className="arena-canvas" ref={host} aria-label={spectator ? t('Game arena') : t('Game arena. Move with WASD, aim with the mouse, hold left click to shoot, press {0} to dash.', t(keyLabel(bindings.dash)))}/>;
}
