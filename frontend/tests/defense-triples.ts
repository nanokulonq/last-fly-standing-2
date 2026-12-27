import { Application, Graphics, Sprite, Text } from 'pixi.js';
import { loadDefenseArt } from '../src/DefenseArt';
import { comboShot, drawShards, drawZone, obsidianShell, synthShot, phaseRing } from '../src/DefenseEffects';
import { comboTowers, elements, type Triple } from '../src/defense';

const app = new Application();
await app.init({ width: 1080, height: 936, background: 0x11201e, antialias: true });
document.body.appendChild(app.canvas);
const art = await loadDefenseArt();
const towers: (Triple | 'SYNTHESIZER')[] = ['INSTABILITY', 'CYCLONE', 'GEYSER', 'ION', 'SYNTHESIZER'];
const effects = app.stage.addChild(new Graphics());
const label = (text: string, x: number, y: number) => {
  const title = app.stage.addChild(new Text({ text, style: { fill: 0xd9f4e3, fontSize: 18, fontFamily: 'Arial' } }));
  title.anchor.set(.5);
  title.position.set(x, y);
};
for (let i = 0; i < 4; i++) label('Level ' + (i + 1), 88 + i * 158, 26);
label('Projectile and impact', 858, 26);
for (const [row, type] of towers.entries()) {
  const y = 124 + row * 176;
  label(comboTowers[type].name, 325, y + 73);
  for (let i = 0; i < 4; i++) {
    const fly = app.stage.addChild(new Sprite(art.towers[type][i]));
    fly.anchor.set(.5);
    fly.position.set(88 + i * 158, y);
    fly.width = fly.height = 144;
  }
}
app.ticker.add(() => {
  const time = performance.now() / 1200, age = time % 1;
  effects.clear();
  for (const [row, type] of towers.entries()) {
    const y = 124 + row * 176, x = 952 + (type === 'CYCLONE' ? 45 * Math.sin(time) : 0);
    if (type === 'SYNTHESIZER') {
      const phase = (['FROST', 'ELECTRIC', 'WATER', 'FIRE'] as const)[Math.floor(time) % 4];
      const color = elements[phase].color;
      phaseRing(effects, x, y, color, 1 - age);
      if (phase !== 'ELECTRIC') synthShot(effects, { x: 640, y }, { x, y }, age, phase, color, 76);
      continue;
    }
    const stage = Math.floor(time) % 3 + 1;
    if (type === 'CYCLONE' || type === 'ION') drawZone(effects, {
      x, y, radius: 76, id: row, team: 0, type, until: 1e9, stacks: Math.floor(time) % 7,
    }, time * 72);
    if (type === 'GEYSER') {
      if (age < .74) obsidianShell(effects, x, y, .8);
      else drawShards(effects, { x, y }, 76, (age - .74) / .26);
    }
    comboShot(effects, type, { x: 640, y }, { x, y }, age, false,
      type === 'INSTABILITY' && stage === 3 ? 73 : 0, type === 'INSTABILITY' ? stage : 0);
  }
});
