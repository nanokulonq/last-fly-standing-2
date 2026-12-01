import { useEffect, useRef } from 'react';
import { Application, Assets, Container, Graphics, Sprite, Text, Texture } from 'pixi.js';
import { BrunoPhase, BRUNO_Y, FightPhase, isBrunoActive, isCutscene, movement, dashDirection, clipKirillMovement } from './protocol.mjs';
import { arrowState, combatEvents, kirillEffects, kirillFlights, metrics, send, turnstileState, useGame, world } from './store';
import { Timur, timurTextures } from './Timur';
import { CombatVfx } from './CombatVfx';
import { VoltVfx, voltTextures } from './VoltVfx';
import { BossStunVfx, VoltSkillVfx } from './VoltSkillVfx';
import { PlayerHitVfx } from './PlayerHitVfx';
import { hitDefaults } from './hitStagger.mjs';
import { Fly, flyTextures } from './Fly';
import { ArrowRain, arrowTextures } from './ArrowRain';
import { Turnstiles, turnstileTexture } from './Turnstiles';
import { PlayerHealth } from './PlayerHealth';
import { Bruno, brunoTexture } from './Bruno';
import { ClassVfx, BossFrostVfx } from './ClassVfx';
import { PickupVfx, pickupTextures } from './PickupVfx';
import { classProjectileStyle, projectileDefinition, projectilePool } from './projectiles.mjs';

const colors = [0xc9ef80, 0x87ccea, 0xe3a2ed, 0xf7c77b, 0x8ce3c1, 0xf8a8ac, 0xb8b3ff, 0xeee69c];
export function Arena({ spectator = false }: { spectator?: boolean }) {
  const host = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const app = new Application(); let disposed = false, initialized = false;
    const keys = new Set<string>(); let fire = false, aimX = 960, aimY = 540, sequence = 0;
    let localX = 0, localY = 0, lastTick = -1, localEpoch = -1, localRoom = '', previousFrame = performance.now(), fpsAt = previousFrame, frames = 0;
    let predictedDash: { seq: number; until: number; dx: number; dy: number } | undefined, lastRewind = -100;
    const actors = new Map<number, { body: Container; visual: Fly; name: Text; health: PlayerHealth; classVfx: ClassVfx; aura: Graphics; stun: Graphics }>();
    const shots = new Map<number, { sprite: Container; team: number; kind: number }>(); const unused: Container[][] = [[], [], [], []];
    let vfx: CombatVfx | undefined, iceVfx: CombatVfx | undefined, bossHitAt = -Infinity, brunoHitAt = -Infinity, frozen = false;
    let voltVfx: VoltVfx | undefined;
    const poolIndex = projectilePool;
    let gates: Turnstiles | undefined;
    const reset = () => { keys.clear(); fire = false; transmit(); };
    const keydown = (e: KeyboardEvent) => {
      if (e.code === 'F3') { e.preventDefault(); useGame.setState(s => ({ debug: !s.debug })); return; }
      if (!controlledRoom()) return;
      if (e.code === 'KeyQ' || e.code === 'KeyE') { e.preventDefault(); if (!e.repeat) cast(e.code === 'KeyQ' ? 'Q' : 'E'); return; }
      if (['KeyW', 'KeyA', 'KeyS', 'KeyD', 'ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight', 'Space', 'ShiftLeft', 'ShiftRight'].includes(e.code)) e.preventDefault();
      const shift = e.code === 'ShiftLeft' || e.code === 'ShiftRight';
      if (shift && e.repeat) return;
      const pressed = shift && !e.repeat && !keys.has('ShiftLeft') && !keys.has('ShiftRight');
      keys.add(e.code);
      if (pressed) {
        const { room, id } = useGame.getState(), player = world.actors.find(p => p.id === id), now = performance.now();
        const motion = world.motionTick + (now - world.received) * .06;
        const status = world.kirill?.statuses.get(id);
        const cost = room ? room.settings.playerDashCost * (player?.kit.kind === 0 && world.motionTick < player.kit.qUntil ? .5 : 1) : Infinity;
        if (room && player && world.motionTick >= Math.max(status?.stunnedUntil ?? 0, status?.pullUntil ?? 0)
          && player.stamina >= cost && motion >= player.dashUntil && (!predictedDash || now >= predictedDash.until)) {
          predictedDash = { ...dashDirection(movement(keys), localX, localY, aimX, aimY, player.angle), seq: sequence + 1, until: now + 500 };
        }
        transmit();
      }
    };
    const keyup = (e: KeyboardEvent) => { keys.delete(e.code); if (e.code === 'ShiftLeft' || e.code === 'ShiftRight') transmit(); };
    const aim = (e: PointerEvent) => {
      const rect = app.canvas.getBoundingClientRect(); aimX = Math.max(0, Math.min(1920, (e.clientX - rect.left) / rect.width * 1920)); aimY = Math.max(0, Math.min(1080, (e.clientY - rect.top) / rect.height * 1080));
    };
    const down = (e: PointerEvent) => {
      if (e.button !== 0 || !controlledRoom()) return;
      aim(e);
      const { id } = useGame.getState(), actor = actors.get(id);
      const kind = world.actors.find(p => p.id === id)?.kit.kind;
      const family = projectileDefinition(classProjectileStyle(kind)).effect;
      const effect = family === 'volt' ? voltVfx : family === 'ice' ? iceVfx : vfx;
      if (actor && world.motionTick >= (world.kirill?.statuses.get(id)?.stunnedUntil ?? 0))
        effect?.fire(id, actor.body.x, actor.body.y, Math.atan2(aimY - actor.body.y, aimX - actor.body.x));
      fire = true; transmit();
    };
    const up = () => { fire = false; transmit(); };
    const visibility = () => { if (document.hidden) reset(); };
    function cast(slot: string) {
      const room = controlledRoom(); if (!room) return;
      if (world.motionTick < (world.kirill?.statuses.get(useGame.getState().id)?.stunnedUntil ?? 0)) return;
      send({ type: 'skill', epoch: room.epoch, slot, x: aimX, y: aimY });
    }
    const castEvent = (event: Event) => cast((event as CustomEvent<string>).detail);
    function controlledRoom() {
      const { room, id } = useGame.getState();
      return room?.state === 'PLAYING' && !isCutscene(world.bruno.phase, world.fightPhase, world.kirill?.phase)
        && world.actors.some(p => p.id === id && p.hp > 0) ? room : null;
    }
    function transmit() {
      const room = controlledRoom(); if (!room) return;
      send({ type: 'input', epoch: room.epoch, seq: ++sequence, ...movement(keys), x: aimX, y: aimY, fire, dash: keys.has('ShiftLeft') || keys.has('ShiftRight') });
    }
    const interval = setInterval(transmit, 1000 / 30);
    async function initialize() {
      await app.init({ width: 1920, height: 1080, background: '#160e0a', antialias: true, preference: 'webgl', resolution: 1 });
      initialized = true; if (disposed) { app.destroy(true, { children: true, texture: false }); return; }
      host.current!.appendChild(app.canvas);
      const grid = new Graphics();
      for (let x = 0; x <= 1920; x += 120) for (let y = 0; y <= 1080; y += 120) grid.circle(x, y, 1.7).fill({ color: 0x9e8068, alpha: .12 });
      grid.roundRect(8, 8, 1904, 1064, 18).stroke({ color: 0x74543e, width: 2, alpha: .3 }); app.stage.addChild(grid);
      const bulletShape = new Graphics().circle(6, 6, 5).fill(0xffffff);
      const bulletTexture = await Assets.load<Texture>('/assets/projectile.png').catch(() => app.renderer.generateTexture(bulletShape)); bulletShape.destroy();
      const [fly, timur, arrows, gem, gateTexture, pickupIcons, kirillArt, voltArt] = await Promise.all([
        flyTextures(),
        timurTextures(),
        arrowTextures(),
        brunoTexture(),
        turnstileTexture(),
        pickupTextures(),
        import('./Kirill').then(async ({ KirillView, kirillTextures }) => ({ KirillView, textures: await kirillTextures() })),
        voltTextures(),
      ]);
      if (disposed) return;
      const mistLayer = new Container(); app.stage.addChild(mistLayer);
      const pickups = new PickupVfx(pickupIcons,fly); app.stage.addChild(pickups.layer);
      const bulletLayer = new Container(); app.stage.addChild(bulletLayer);
      const rain = new ArrowRain(arrows); app.stage.addChild(rain.layer);
      const turnstiles = gates = new Turnstiles(gateTexture); app.stage.addChild(turnstiles.layer);
      const boss = new Timur(timur); boss.visible = false; app.stage.addChild(boss);
      const bruno = new Bruno(gem); app.stage.addChild(bruno);
      const kirillView = kirillArt ? new kirillArt.KirillView(kirillArt.textures) : null;
      if (kirillView) app.stage.addChild(kirillView.flights, kirillView.fighter);
      const actorLayer = new Container(); app.stage.addChild(actorLayer, boss.impacts);
      const effects = vfx = new CombatVfx(); app.stage.addChild(effects.layer);
      const ice = iceVfx = new CombatVfx({}, true); app.stage.addChild(ice.layer);
      const volt = voltVfx = new VoltVfx(voltArt); app.stage.addChild(volt.layer);
      const voltSkills = new VoltSkillVfx(voltArt); app.stage.addChild(voltSkills.layer);
      const primaryStun = new BossStunVfx(voltArt), gemStun = new BossStunVfx(voltArt); app.stage.addChild(primaryStun.root, gemStun.root);
      const effectsFor = (style: number) => {
        const family = projectileDefinition(style).effect;
        return family === 'volt' ? volt : family === 'ice' ? ice : effects;
      };
      const playerHits = new PlayerHitVfx(); app.stage.addChild(playerHits.layer);
      const timurFrost = new BossFrostVfx(), brunoFrost = new BossFrostVfx(); app.stage.addChild(timurFrost.root, brunoFrost.root);
      if (kirillView) app.stage.addChild(kirillView.effects);
      app.canvas.addEventListener('pointermove', aim); app.canvas.addEventListener('pointerdown', down);
      window.addEventListener('pointerup', up); window.addEventListener('keydown', keydown); window.addEventListener('keyup', keyup); window.addEventListener('blur', reset); document.addEventListener('visibilitychange', visibility);
      window.addEventListener('cast-skill', castEvent);
      app.ticker.add(() => {
        const now = performance.now(), frameMs = now - previousFrame, dt = Math.min(.05, frameMs / 1000); previousFrame = now;
        metrics.frameMs = frameMs; frames++; if (now - fpsAt >= 500) { metrics.fps = Math.round(frames * 1000 / (now - fpsAt)); frames = 0; fpsAt = now; }
        const { room, id, ping } = useGame.getState(); if (!room) return;
        const kirill = room.encounter === 'KIRILL' ? kirillView : null;
        if (localEpoch !== room.epoch || localRoom !== room.code) {
          localEpoch = room.epoch; localRoom = room.code; lastTick = -1; predictedDash = undefined; lastRewind = -100; keys.clear(); fire = false;
          for (const { sprite, team, kind } of shots.values()) { sprite.visible = false; unused[poolIndex(team, kind)].push(sprite); } shots.clear();
          effects.reset(); ice.reset(); volt.reset(); voltSkills.reset(); playerHits.reset(); bossHitAt = brunoHitAt = -Infinity; frozen = false;
          rain.reset();
          kirillView?.reset();
          for (const entity of actors.values()) entity.visual.reset();
        }
        const alpha = Math.min(1, (now - world.received) / 50);
        const bossX = world.previousBossX + (world.bossX - world.previousBossX) * alpha, bossY = world.previousBossY + (world.bossY - world.previousBossY) * alpha;
        const living = room.state === 'PLAYING';
        const brunoPhase = world.bruno.phase, fightPhase = world.fightPhase;
        const cinematic = isCutscene(brunoPhase, fightPhase, world.kirill?.phase), gemActive = isBrunoActive(brunoPhase);
        const kirillSettings = kirill && world.kirill ? room.settings.kirill : undefined;
        const absorbing = fightPhase === FightPhase.absorption, finale = fightPhase === FightPhase.final;
        const clearingCombat = cinematic && brunoPhase !== BrunoPhase.intro;
        if (cinematic !== frozen) {
          frozen = cinematic;
          if (frozen) { keys.clear(); fire = false; predictedDash = undefined; }
          if (clearingCombat) { effects.reset(); ice.reset(); volt.reset(); voltSkills.reset(); playerHits.reset(); for (const e of actors.values()) e.visual.stagger.reset(); bossHitAt = brunoHitAt = -Infinity; }
          lastTick = -1;
        }
        const input = movement(keys);
        const displayMotion = world.motionTick + (cinematic ? 0 : Math.min(.15, (now-world.received)/1000)*60);
        pickups.update(displayMotion,cinematic?0:dt);
        playerHits.update(cinematic ? 0 : frameMs / 1000);
        for (const player of world.actors) {
          // Room membership can update before the next combat snapshot.
          if (!room.players.some(p => p.id === player.id)) continue;
          let entity = actors.get(player.id);
          if (!entity) {
            const body = new Container(), visual = new Fly(fly, player.kit.kind);
            const aura = new Graphics().circle(0,0,47).fill({color:0xff394f,alpha:.15}).circle(0,0,39).stroke({color:0xff6170,width:3,alpha:.7}); aura.visible=false;body.addChild(aura,visual);
            const name = new Text({ text: room.players.find(p => p.id === player.id)?.name ?? 'Fly', style: { fontFamily: 'system-ui', fontSize: 19, fill: colors[room.players.findIndex(p => p.id === player.id) % 8], align: 'center' } }); name.anchor.set(.5); name.y = -79;
            const health = new PlayerHealth(); health.y = -63;
            const stun = new Graphics().ellipse(0, 0, 49, 27).stroke({ color: 0xffd46a, alpha: .7, width: 3 });
            for (let i = 0; i < 3; i++) {
              const a = i * 2 * Math.PI / 3;
              stun.star(49 * Math.cos(a), 27 * Math.sin(a), 4, 9, 4).fill(0xffe192);
            }
            stun.visible = false;
            const classVfx = new ClassVfx(fly); body.addChild(classVfx.root, stun, name, health); mistLayer.addChild(classVfx.mist);
            actorLayer.addChild(body); entity = { body, visual, name, health, classVfx, aura, stun }; actors.set(player.id, entity);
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
          } else if (player.id === id && !cinematic) {
            if (buff && buff.rewindTick !== lastRewind && world.motionTick-buff.rewindTick<45) {
              lastRewind=buff.rewindTick;lastTick=-1;predictedDash=undefined;
            }
            if (predictedDash && player.seq >= predictedDash.seq) predictedDash = undefined;
            const motion = world.motionTick + Math.min(.15, (now - world.received) / 1000) * 60;
            const dash = predictedDash && now < predictedDash.until ? predictedDash
              : motion < player.dashUntil ? { dx: player.dashX, dy: player.dashY } : undefined;
            const speed = room.settings.playerSpeed * (player.kit.kind === 0 && world.motionTick < player.kit.qUntil ? 1.6 : 1);
            const forced = !predictedDash && motion < player.forcedUntil;
            const vx = forced ? player.forcedVx : dash ? dash.dx * room.settings.playerDashSpeed : input.dx * speed;
            const vy = forced ? player.forcedVy : dash ? dash.dy * room.settings.playerDashSpeed : input.dy * speed;
            if (lastTick !== world.tick) {
              const lead = Math.min(.1, ping / 2000, forced ? Math.max(0, (player.forcedUntil - world.motionTick) / 60) : .1);
              const tx = player.x + vx * lead, ty = player.y + vy * lead;
              if (lastTick < 0 || Math.hypot(tx - localX, ty - localY) > 120) { localX = tx; localY = ty; }
              else { localX += (tx - localX) * .35; localY += (ty - localY) * .35; }
              lastTick = world.tick;
            }
            if (living && player.hp > 0) { localX += vx * dt; localY += vy * dt; }
            localX = Math.max(20, Math.min(1900, localX)); localY = Math.max(20, Math.min(1060, localY)); x = localX; y = localY;
          }
          if (living && !cinematic && kirillSettings && player.hp > 0) {
            const predicted = player.id === id && !stunned && !pulled && !blinked;
            const contact = clipKirillMovement(predicted ? player.x : x, predicted ? player.y : y, x, y,
              bossX, bossY, kirillSettings.bodyRadiusX, kirillSettings.bodyRadiusY);
            if (contact) {
              x = contact.x; y = contact.y;
              if (predicted) { localX = x; localY = y; }
            }
          }
          entity.body.position.set(x, y); entity.body.alpha = player.hp > 0 ? 1 : .22;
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
          entity.visual.setKind(player.kit.kind);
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
          entity.health.update(player.hp, room.settings.playerHp);
          entity.classVfx.update(player, displayMotion, cinematic ? 0 : dt, angle, living, room.settings.classes?.voltMaxCharges ?? 10);
        }
        for (const [key, entity] of actors) if (!room.players.some(p => p.id === key)) { entity.classVfx.mist.destroy({ children: true }); entity.body.destroy({ children: true }); actors.delete(key); }
        const extrapolate = Math.min(.15, (now - world.received) / 1000);
        const flightExtrapolation = cinematic ? 0 : extrapolate;
        rain.update(arrowState, world.motionTick, flightExtrapolation, alpha);
        turnstiles.update(turnstileState, world.motionTick, flightExtrapolation, alpha, absorbing);
        for (const shot of combatEvents.shots) if (living && !cinematic && actors.has(shot.owner))
          effectsFor(shot.kind).fire(shot.owner, shot.x, shot.y, Math.atan2(shot.vy, shot.vx), (world.tick - shot.born) / 60 + extrapolate);
        if (!clearingCombat) for (const hit of combatEvents.impacts) {
          const age = (world.tick - hit.tick) / 60 + extrapolate;
          const hitEffects = effectsFor(hit.kind);
          if (hit.boss === 1) {
            hitEffects.hit(hit, age, world.bruno.x, BRUNO_Y);
            brunoHitAt = Math.max(brunoHitAt, now - age * 1000);
          } else {
            hitEffects.hit(hit, age, bossX, bossY);
            if (hit.damage > 0) bossHitAt = Math.max(bossHitAt, now - age * 1000);
          }
        }
        if (!clearingCombat) for (const event of combatEvents.volt) voltSkills.trigger(event, Math.max(0, (world.tick - event.tick) / 60 + extrapolate));
        voltSkills.update(cinematic ? 0 : frameMs / 1000);
        combatEvents.shots.length = combatEvents.impacts.length = combatEvents.playerHits.length = combatEvents.volt.length = 0;
        // Late joins know the room's maximum HP before they receive the boss's current HP.
        boss.visible = !kirill && world.tick >= 0 && (!finale || world.bossHp > 0);
        kirillView?.update(kirill && living ? world.kirill : null, kirillSettings, kirillFlights, kirillEffects, bossX, bossY, world.bossAngle, displayMotion,
          world.tick + extrapolate * 60, world.frost.timur.scale, flightExtrapolation * 60, dt);
        const phaseTime = world.bruno.time + extrapolate;
        const speaking = brunoPhase === BrunoPhase.outro || brunoPhase === BrunoPhase.reviving
          || brunoPhase === BrunoPhase.intro && phaseTime < 1.55;
        const mouthOpen = absorbing || (speaking ? Math.sin(phaseTime * 30) > -.3 : living && !cinematic && world.mouthOpenUntil >= world.motionTick);
        const primaryFighting = living && !cinematic && world.bossHp > 0 && (finale || !gemActive);
        if (!kirill) {
          boss.update(bossX, bossY, dt, room.epoch, world.bossHp, room.bossMaxHp, primaryFighting, world.tongue, world.previousTongue, alpha, room.settings.tongueExtendDuration,
            world.tongue.target<0 ? 'Decoy' : room.players.find(p => p.id === world.tongue.target)?.name ?? '', actors.get(world.tongue.target)?.body.position,
            mouthOpen, world.kickTime < 0 ? -1 : world.kickTime + extrapolate * world.frost.timur.scale, world.kickLeft);
          boss.energyHit((now - bossHitAt) / 1000, effects.options.impactDuration);
          const writing = gemActive && !finale ? 1 : brunoPhase === BrunoPhase.intro ? Math.max(0, Math.min(1, (phaseTime - 1.4) / .8))
            : brunoPhase === BrunoPhase.outro ? Math.max(0, 1 - phaseTime / .4) : 0;
          boss.write(writing, phaseTime);
        }
        timurFrost.update(world.frost.timur, world.motionTick, bossX, bossY, primaryFighting, world.volt.primaryStunUntil > world.motionTick);
        brunoFrost.update(world.frost.bruno, world.motionTick, world.bruno.x, BRUNO_Y, living && gemActive, world.volt.brunoStunUntil > world.motionTick);
        primaryStun.update(world.volt.primaryStunUntil, displayMotion, bossX, bossY, living && (primaryFighting || !!kirill));
        gemStun.update(world.volt.brunoStunUntil, displayMotion, world.bruno.x, BRUNO_Y, living && gemActive);
        bruno.update(world.bruno, world.previousBruno, alpha, actors.get(world.bruno.target)?.body.position, now - brunoHitAt < 85);
        effects.update(cinematic ? 0 : frameMs / 1000, actors); ice.update(cinematic ? 0 : frameMs / 1000, actors); volt.update(cinematic ? 0 : frameMs / 1000, actors);
        for (const [key, shot] of world.shots) {
          let entry = shots.get(key);
          if (!entry) {
            const sprite = unused[poolIndex(shot.team, shot.kind)].pop() ?? (shot.team ? new Sprite(bulletTexture) : effectsFor(shot.kind).createProjectile());
            if (shot.team && sprite instanceof Sprite) { sprite.anchor.set(.5); sprite.tint = 0xff6c62; sprite.width = sprite.height = 14; }
            else sprite.scale.set(effects.options.scale);
            sprite.visible = true; bulletLayer.addChild(sprite); entry = { sprite, team: shot.team, kind: shot.kind }; shots.set(key, entry);
          }
          const { sprite } = entry; sprite.rotation = shot.team ? 0 : Math.atan2(shot.vy, shot.vx);
          const age = (world.motionTick - shot.tick) / 60 + flightExtrapolation; sprite.position.set(shot.x + shot.vx * age, shot.y + shot.vy * age);
          const definition = projectileDefinition(shot.kind);
          if (!shot.team && definition.effect === 'volt') volt.updateProjectile(sprite, (world.motionTick - shot.born) / 60 + flightExtrapolation, Math.hypot(shot.vx, shot.vy), definition.empowered);
        }
        for (const [key, { sprite, team, kind }] of shots) if (!world.shots.has(key)) { sprite.visible = false; unused[poolIndex(team, kind)].push(sprite); shots.delete(key); }
      });
    }
    initialize().catch(error => { if (!disposed) useGame.setState({ error: `WebGL could not start: ${String(error)}` }); });
    return () => {
      disposed = true; clearInterval(interval); window.removeEventListener('pointerup', up); window.removeEventListener('keydown', keydown); window.removeEventListener('keyup', keyup); window.removeEventListener('blur', reset); document.removeEventListener('visibilitychange', visibility);
      window.removeEventListener('cast-skill', castEvent);
      gates?.destroy();
      if (initialized) app.destroy(true, { children: true, texture: false });
    };
  }, []);
  return <div className="arena-canvas" ref={host} aria-label={spectator ? 'Game arena' : 'Game arena. Move with WASD, aim with the mouse, hold left click to shoot, press Shift to dash.'}/>;
}
