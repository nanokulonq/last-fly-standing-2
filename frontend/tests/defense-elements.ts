import { Application, Text } from 'pixi.js';
import { loadDefenseArt } from '../src/DefenseArt';
import { DefenseEnemy } from '../src/DefenseEnemies';
import { DefenseWalk } from '../src/defenseWalk.mjs';
import { Fly } from '../src/Fly';
import { elements, flies, type FlyClass } from '../src/defense';

const models = ['TIMUR', 'MENTOR', 'ALEXANDER', 'KIRILL', 'VLAD', 'DIMA', 'ANDREY', 'YARIK', 'GOTH', 'ARTHUR', 'NIKON', 'VADIM_UA', 'RITA', 'NIKON_CHEPUKH', 'ILYA', 'NSVI_ZHABYCH', 'YURA', 'SAID',
  'RAGING_VLAD', 'BRUNO', 'FROST_ALEXANDER', 'WATER_TIMUR', 'COMBINE', 'GREEDY_MENTOR'] as const;
const app = new Application();
await app.init({ width: 1110, height: 150 + models.length * 137, antialias: true, background: '#192321' });
document.body.appendChild(app.canvas);
const art = await loadDefenseArt();
const actors: Fly[] = [], enemies: DefenseEnemy[] = [];
const walk = new DefenseWalk(0, 0, 1);
for (const [col, id] of (Object.keys(flies) as FlyClass[]).entries()) {
  const x = 92 + col * 185, { element, name } = flies[id];
  const pilot = app.stage.addChild(new Fly(art.flies[id]));
  pilot.scale.set(1.18);
  actors.push(pilot);
  const title = app.stage.addChild(new Text({ text: name, style: { fill: elements[element].color, fontSize: 20 } }));
  title.anchor.set(.5);
  title.position.set(x, 120);
  for (const [row, model] of models.entries()) {
    const definition = { element: element === 'PHYSICAL' || element === 'NEUTRAL' ? 'NONE' as const : element, model, label: model, hp: 75 };
    const rig = app.stage.addChild(new DefenseEnemy(art, definition));
    rig.position.set(x, 207 + row * 137);
    enemies.push(rig);
  }
}
app.ticker.add(clock => {
  actors.forEach((fly, col) => {
    fly.update(clock.deltaMS / 1000, -Math.PI / 2, true);
    fly.position.set(92 + col * 185, 54 + fly.motion.bob);
  });
  const time = performance.now() / 1000;
  const attacking = document.querySelector<HTMLInputElement>('#attacking')!.checked;
  const flash = Math.max(0, 1 - (time % 1) * 2.8);
  if (!attacking) {
    const direction = document.querySelector<HTMLInputElement>('#left')!.checked ? -1 : 1;
    walk.move(walk.x + direction * clock.deltaMS * .1, 0);
  }
  for (const enemy of enemies) enemy.update(time, walk, false, 100, attacking, flash, { knives: 3 });
});
document.querySelector('#status')!.textContent = 'The Engineer and Alchemist columns show enemies without an element. Other columns show the four elements.';
