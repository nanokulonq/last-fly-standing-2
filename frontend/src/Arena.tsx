import { useEffect, useRef } from 'react';
import { Application, Assets, Container, Graphics, Sprite, Text, Texture } from 'pixi.js';
import { movement } from './protocol.mjs';
import { combatEvents, metrics, send, useGame, world } from './store';
import { Timur } from './Timur';
import { CombatVfx } from './CombatVfx';

const colors = [0xc9ef80, 0x87ccea, 0xe3a2ed, 0xf7c77b, 0x8ce3c1, 0xf8a8ac, 0xb8b3ff, 0xeee69c];
export function Arena() {
  const host = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const app = new Application(); let disposed = false, initialized = false;
    const keys = new Set<string>(); let fire = false, aimX = 960, aimY = 540, sequence = 0;
    let localX = 0, localY = 0, lastTick = -1, localEpoch = -1, previousFrame = performance.now(), fpsAt = previousFrame, frames = 0;
    const actors = new Map<number, { body: Container; name: Text; health: Graphics }>();
    const shots = new Map<number, { sprite: Sprite; team: number }>(); const unused: Sprite[][] = [[], []];
    let vfx: CombatVfx | undefined, bossHitAt = -Infinity;
    const reset = () => { keys.clear(); fire = false; transmit(); };
    const keydown = (e: KeyboardEvent) => {
      if (e.code === 'F3') { e.preventDefault(); useGame.setState(s => ({ debug: !s.debug })); return; }
      if (['KeyW', 'KeyA', 'KeyS', 'KeyD', 'ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight', 'Space'].includes(e.code)) e.preventDefault();
      keys.add(e.code);
    };
    const keyup = (e: KeyboardEvent) => keys.delete(e.code);
    const aim = (e: PointerEvent) => {
      const rect = app.canvas.getBoundingClientRect(); aimX = Math.max(0, Math.min(1920, (e.clientX - rect.left) / rect.width * 1920)); aimY = Math.max(0, Math.min(1080, (e.clientY - rect.top) / rect.height * 1080));
    };
    const down = (e: PointerEvent) => {
      aim(e); if (e.button !== 0) return;
      const { room, id } = useGame.getState(), actor = actors.get(id);
      if (room?.state === 'PLAYING' && actor && world.actors.some(p => p.id === id && p.hp > 0))
        vfx?.fire(id, actor.body.x, actor.body.y, Math.atan2(aimY - actor.body.y, aimX - actor.body.x));
      fire = true; transmit();
    };
    const up = () => { fire = false; transmit(); };
    const visibility = () => { if (document.hidden) reset(); };
    function transmit() {
      const { room } = useGame.getState(); if (room?.state !== 'PLAYING') return;
      send({ type: 'input', epoch: room.epoch, seq: ++sequence, ...movement(keys), x: aimX, y: aimY, fire });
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
      function flyTexture(): Texture {
        const g = new Graphics();
        g.ellipse(-20, -8, 14, 25).fill(0xdeebce).stroke({ color: 0x111910, width: 3 });
        g.ellipse(20, -8, 14, 25).fill(0xdeebce).stroke({ color: 0x111910, width: 3 });
        for (const side of [-1, 1]) for (let i = 0; i < 3; i++) g.moveTo(side * 9, i * 8).lineTo(side * 25, i * 13).stroke({ color: 0x10160f, width: 3 });
        g.ellipse(0, 10, 13, 22).fill(0x5b7049).stroke({ color: 0x111910, width: 3 });
        g.ellipse(0, -10, 18, 14).fill(0x7f9b5f).stroke({ color: 0x111910, width: 3 });
        for (const side of [-1, 1]) { g.ellipse(side * 10, -15, 8, 10).fill(0xe0efb1).stroke({ color: 0x111910, width: 2 }); g.ellipse(side * 10, -17, 2, 4).fill(0x111910); }
        const texture = app.renderer.generateTexture(g); g.destroy(); return texture;
      }
      const [fly, timurIdle, timurAttack] = await Promise.all([
        Assets.load<Texture>('/assets/player.png').catch(() => flyTexture()),
        Assets.load<Texture>('/assets/timur/character_idle.svg'),
        Assets.load<Texture>('/assets/timur/character_attack.svg'),
      ]);
      if (disposed) return;
      const bulletLayer = new Container(); app.stage.addChild(bulletLayer);
      const boss = new Timur(timurIdle, timurAttack); app.stage.addChild(boss);
      const actorLayer = new Container(); app.stage.addChild(actorLayer, boss.impacts);
      const effects = vfx = new CombatVfx(); app.stage.addChild(effects.layer);
      app.canvas.addEventListener('pointermove', aim); app.canvas.addEventListener('pointerdown', down);
      window.addEventListener('pointerup', up); window.addEventListener('keydown', keydown); window.addEventListener('keyup', keyup); window.addEventListener('blur', reset); document.addEventListener('visibilitychange', visibility);
      app.ticker.add(() => {
        const now = performance.now(), frameMs = now - previousFrame, dt = Math.min(.05, frameMs / 1000); previousFrame = now;
        metrics.frameMs = frameMs; frames++; if (now - fpsAt >= 500) { metrics.fps = Math.round(frames * 1000 / (now - fpsAt)); frames = 0; fpsAt = now; }
        const { room, id, ping } = useGame.getState(); if (!room) return;
        if (localEpoch !== room.epoch) {
          localEpoch = room.epoch; lastTick = -1;
          for (const { sprite, team } of shots.values()) { sprite.visible = false; unused[team].push(sprite); } shots.clear();
          effects.reset(); bossHitAt = -Infinity;
        }
        const alpha = Math.min(1, (now - world.received) / 50);
        const bossX = world.previousBossX + (world.bossX - world.previousBossX) * alpha, bossY = world.previousBossY + (world.bossY - world.previousBossY) * alpha;
        const living = room.state === 'PLAYING'; const input = movement(keys);
        for (const player of world.actors) {
          // Room membership can update before the next combat snapshot.
          if (!room.players.some(p => p.id === player.id)) continue;
          let entity = actors.get(player.id);
          if (!entity) {
            const body = new Container(), sprite = new Sprite(fly); sprite.anchor.set(.5); sprite.width = 65; sprite.height = 81; sprite.label = 'fly'; body.addChild(sprite);
            const name = new Text({ text: room.players.find(p => p.id === player.id)?.name ?? 'Fly', style: { fontFamily: 'system-ui', fontSize: 19, fill: colors[room.players.findIndex(p => p.id === player.id) % 8], align: 'center' } }); name.anchor.set(.5); name.y = -62;
            const health = new Graphics(); body.addChild(name, health); actorLayer.addChild(body); entity = { body, name, health }; actors.set(player.id, entity);
          }
          const old = world.previous.find(p => p.id === player.id) ?? player;
          let x = old.x + (player.x - old.x) * alpha, y = old.y + (player.y - old.y) * alpha;
          if (player.id === id) {
            if (lastTick !== world.tick) {
              const tx = player.x + input.dx * room.settings.playerSpeed * Math.min(.1, ping / 2000), ty = player.y + input.dy * room.settings.playerSpeed * Math.min(.1, ping / 2000);
              if (lastTick < 0 || Math.hypot(tx - localX, ty - localY) > 120) { localX = tx; localY = ty; }
              else { localX += (tx - localX) * .35; localY += (ty - localY) * .35; }
              lastTick = world.tick;
            }
            if (living && player.hp > 0) { localX += input.dx * room.settings.playerSpeed * dt; localY += input.dy * room.settings.playerSpeed * dt; }
            localX = Math.max(20, Math.min(1900, localX)); localY = Math.max(20, Math.min(1060, localY)); x = localX; y = localY;
          }
          entity.body.position.set(x, y); entity.body.alpha = player.hp > 0 ? 1 : .22;
          const flySprite = entity.body.getChildByLabel('fly')!, angle = player.id === id ? Math.atan2(aimY - y, aimX - x) : player.angle;
          const recoil = living && player.hp > 0 ? effects.recoilFor(player.id) : 0;
          flySprite.rotation = angle + Math.PI / 2 - effects.options.recoilDegrees * Math.PI / 180 * recoil;
          flySprite.position.set(-Math.cos(angle) * effects.options.recoilDistance * recoil, -Math.sin(angle) * effects.options.recoilDistance * recoil);
          entity.health.clear().roundRect(-27, -47, 54, 5, 2).fill(0x34432d).roundRect(-27, -47, 54 * player.hp / room.settings.playerHp, 5, 2).fill(colors[room.players.findIndex(p => p.id === player.id) % 8]);
        }
        for (const [key, entity] of actors) if (!room.players.some(p => p.id === key)) { entity.body.destroy({ children: true }); actors.delete(key); }
        const extrapolate = Math.min(.15, (now - world.received) / 1000);
        for (const shot of combatEvents.shots) if (living && actors.has(shot.owner))
          effects.fire(shot.owner, shot.x, shot.y, Math.atan2(shot.vy, shot.vx), (world.tick - shot.born) / 60 + extrapolate);
        for (const hit of combatEvents.impacts) {
          const age = (world.tick - hit.tick) / 60 + extrapolate;
          effects.hit(hit, age, bossX, bossY); bossHitAt = Math.max(bossHitAt, now - age * 1000);
        }
        combatEvents.shots.length = combatEvents.impacts.length = 0;
        effects.update(frameMs / 1000, actors);
        boss.update(bossX, bossY, dt, room.epoch, world.bossHp, living, world.tongue, world.previousTongue, alpha, room.settings.tongueExtendDuration,
          room.players.find(p => p.id === world.tongue.target)?.name ?? '', actors.get(world.tongue.target)?.body.position);
        boss.energyHit((now - bossHitAt) / 1000, effects.options.impactDuration);
        if (living) for (const player of world.actors) {
          const age = (world.tick - player.tongueHitTick) / 60 + extrapolate - .05;
          const entity = actors.get(player.id); if (!entity) continue;
          const angle = Math.atan2(entity.body.y - (bossY - 26.4), entity.body.x - (bossX + 1.2));
          if (age >= 0 && age < .1) {
            const kick = 6 * (1 - age / .1); entity.body.x += Math.cos(angle) * kick; entity.body.y += Math.sin(angle) * kick;
            boss.impact(entity.body.x, entity.body.y, angle, age);
          }
        }
        for (const [key, shot] of world.shots) {
          let entry = shots.get(key);
          if (!entry) {
            const sprite = unused[shot.team].pop() ?? (shot.team ? new Sprite(bulletTexture) : effects.createProjectile());
            if (shot.team) { sprite.anchor.set(.5); sprite.tint = 0xff6c62; sprite.width = sprite.height = 14; }
            else sprite.scale.set(effects.options.scale);
            sprite.visible = true; bulletLayer.addChild(sprite); entry = { sprite, team: shot.team }; shots.set(key, entry);
          }
          const { sprite } = entry; sprite.rotation = shot.team ? 0 : Math.atan2(shot.vy, shot.vx);
          const age = (world.tick - shot.tick) / 60 + extrapolate; sprite.position.set(shot.x + shot.vx * age, shot.y + shot.vy * age);
        }
        for (const [key, { sprite, team }] of shots) if (!world.shots.has(key)) { sprite.visible = false; unused[team].push(sprite); shots.delete(key); }
      });
    }
    initialize().catch(error => { if (!disposed) useGame.setState({ error: `WebGL could not start: ${String(error)}` }); });
    return () => {
      disposed = true; clearInterval(interval); window.removeEventListener('pointerup', up); window.removeEventListener('keydown', keydown); window.removeEventListener('keyup', keyup); window.removeEventListener('blur', reset); document.removeEventListener('visibilitychange', visibility);
      if (initialized) app.destroy(true, { children: true, texture: false });
    };
  }, []);
  return <div className="arena-canvas" ref={host} aria-label="Game arena. Move with WASD, aim with the mouse, hold left click to shoot."/>;
}
