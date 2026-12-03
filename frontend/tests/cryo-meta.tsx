import { Application, Container } from 'pixi.js';
import { createRoot } from 'react-dom/client';
import { CryoSkillVfx } from '../src/CryoSkillVfx';
import { flyTextures, Fly } from '../src/Fly';
import { AchievementToast } from '../src/Arsenal';
import { notifyAchievements } from '../src/metaNotices';
import { useAuth } from '../src/auth';
import type { ViewFrame } from '../src/views/types';
import '../src/style.css';

const app = new Application(); await app.init({ width: 1100, height: 600, background: '#302a22', antialias: true });
document.getElementById('canvas')!.append(app.canvas);
app.canvas.style.maxWidth = '100%';
const effects = new CryoSkillVfx(), fly = new Fly(await flyTextures(), 2);
const actor = new Container(); actor.addChild(fly); app.stage.addChild(effects.layer, actor);
type Trail = { x: number; y: number; until: number };
let tick = 0, pathTime = 0, next = 0, moving = true;
const state = { id: 1, beamUntil: 0, x: 0, y: 0, endX: 0, endY: 0, trails: [] as Trail[] };
const frame = { clearingCombat: false, displayMotion: 0, world: { cryo: [state] } } as unknown as ViewFrame;
document.getElementById('movement')!.onclick = event => { moving = !moving; (event.target as HTMLButtonElement).textContent = moving ? 'Stop movement' : 'Resume movement'; };
document.getElementById('reset')!.onclick = () => { state.trails.length = 0; effects.reset(); next = tick + 6; };
useAuth.setState({ user: { id: 1, username: 'Preview', role: 'user' } });
createRoot(document.getElementById('toast')!).render(<AchievementToast/>);
document.getElementById('notices')!.onclick = () => notifyAchievements(['FIRST_FROST', 'SNOW_THROWER', 'WINTER_RAY']);
app.ticker.add(t => {
  const dt = Math.min(t.deltaMS, 50) / 1000; tick += dt * 60;
  if (moving) pathTime += dt;
  const a = pathTime * .85;
  actor.position.set(550 + Math.sin(a) * 350, 300 + Math.sin(2 * a) * 170);
  if (moving && tick >= next) {
    state.trails.push({ x: actor.x, y: actor.y, until: tick + 120 }); next = tick + 6;
  }
  while (state.trails[0]?.until <= tick) state.trails.shift();
  if (state.trails.length > 32) state.trails.shift();
  frame.displayMotion = tick; effects.update(frame);
  fly.update(dt, Math.atan2(340 * Math.cos(2 * a), 350 * Math.cos(a)), moving);
});
window.addEventListener('pagehide', () => { effects.reset(); app.destroy(true, { children: true, texture: false }); }, { once: true });
