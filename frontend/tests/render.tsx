// Development-only harness: exercises the production Arena with 10k moving sprites.
import { createRoot } from 'react-dom/client';
import { defaultSettings } from '../src/generated/settings.mjs';
import { Arena } from '../src/Arena';
import { idleKit } from '../src/protocol.mjs';
import { metrics, useGame, world, type Room } from '../src/store';
import '../src/style.css';

const settings = { ...defaultSettings, playerHp: 100, playerDamage: 10, playerRate: 100, playerSpeed: 300, playerBulletSpeed: 700, bossHp: 5000, kirillHp: 5000, bossSpeed: 100, bossKickDistance: 300, tongueDamage: 1, tongueCooldown: 3, tongueExtendDuration: .06, tongueChaseSpeed: 540, rainStartInterval: .42, rainEndInterval: .16, rainStartSpeed: 450, rainEndSpeed: 900, rainRampDuration: 120, rainDamage: 1, brunoHp: 150, brunoLaserSpeed: 600, playerStamina: 200, playerDashCost: 50, playerStaminaRegen: 10, playerDashSpeed: 800, turnstileInterval: .65, turnstileSpeed: 450, turnstileDamage: 1, pickupHeartInterval: 3, pickupUpgradeMinInterval: 7, pickupUpgradeMaxInterval: 15, pickupNukePercent: 20 };
const players = Array.from({ length: 8 }, (_, i) => ({ id: i + 1, name: `Benchmark ${i + 1}`, inRound: true, class: 'ACE' as const }));
const room: Room = { code: 'RENDER', host: 1, state: 'PLAYING', epoch: 1, elapsed: 0, settings, players, wave: 1, mode: 'WAVES', selectedBoss: 'TIMUR', matchResults: [], bossMaxHp: 5000, brunoMaxHp: 150, encounter: 'TIMUR' };
useGame.setState({ id: 1, room }); world.epoch = 1; world.bossHp = 5000;
world.actors = players.map((p, i) => ({ ...p, x: 960 + Math.cos(i * Math.PI / 4) * 400, y: 540 + Math.sin(i * Math.PI / 4) * 400, hp: 100, angle: i, seq: 0, tongueHitTick: -100, stamina: 200, dashUntil: 0, invulnerableUntil: 0, dashX: 0, dashY: 0, forcedUntil: 0, forcedVx: 0, forcedVy: 0, kit: idleKit() })); world.previous = world.actors;
for (let i = 1; i <= 10000; i++) world.shots.set(i, { id: i, team: i % 2, x: i * 137 % 1920, y: i * 89 % 1080, vx: Math.cos(i) * 60, vy: Math.sin(i) * 60, tick: 0, owner: 0, born: 0, kind: 0 });
setInterval(() => {
  world.tick += 3; world.motionTick = world.tick; world.received = performance.now();
  for (const shot of world.shots.values()) { shot.x = (shot.x + shot.vx * .05 + 1920) % 1920; shot.y = (shot.y + shot.vy * .05 + 1080) % 1080; shot.tick = world.tick; }
}, 50);
createRoot(document.getElementById('root')!).render(<div style={{ padding: 20 }}><h1 style={{ fontSize: 24 }}>Production Arena · 10,000 moving projectiles · 8 players</h1><p>5 s warmup + 20 s measurement. Keep this tab in the foreground.</p><div className="arena-frame" style={{ maxHeight: 'none', maxWidth: 1280, marginTop: 15 }}><Arena/></div><pre id="result" style={{ padding: 15 }}>Warming up…</pre></div>);
const samples: number[] = []; let began = 0, previous = 0;
function measure(now: number) {
  if (!began) began = now; const elapsed = now - began;
  if (elapsed > 5000 && previous && metrics.fps > 0) samples.push(now - previous); previous = now;
  if (elapsed < 25000) { requestAnimationFrame(measure); return; }
  samples.sort((a, b) => a - b);
  const report = { scenario: 'Production Pixi Arena, 10,000 moving sprites and 8 actors, synthetic client state', userAgent: navigator.userAgent, arenaCssWidth: document.querySelector('canvas')?.clientWidth,
    renderResolution: '1920x1080', durationSeconds: 20, measuredFrames: samples.length, meanFps: samples.length * 1000 / samples.reduce((a, b) => a + b, 0),
    meanFrameMs: samples.reduce((a, b) => a + b, 0) / samples.length, p95FrameMs: samples[Math.floor(samples.length * .95)], p99FrameMs: samples[Math.floor(samples.length * .99)], maxFrameMs: samples.at(-1), projectileCount: world.shots.size };
  document.getElementById('result')!.textContent = JSON.stringify(report, null, 2);
}
requestAnimationFrame(measure);
