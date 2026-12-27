import { Application, Graphics, Sprite, Text } from 'pixi.js';
import { loadDefenseArt } from '../src/DefenseArt';
import { drawJet, engineerShot, frozenShell } from '../src/DefenseEngineer';
import { comboTowers } from '../src/defense';

const app = new Application();
await app.init({ width: 1080, height: 936, background: 0x11201e, antialias: true });
document.body.appendChild(app.canvas);
const art = await loadDefenseArt();
const towers = ['PHYSICAL', 'FLAMETHROWER', 'CRYOCANNON', 'RAILGUN', 'HYDROCANNON'] as const;
const label = (text: string, x: number, y: number) => {
  const title = app.stage.addChild(new Text({ text, style: { fill: 0xd9f4e3, fontSize: 18, fontFamily: 'Arial' } }));
  title.anchor.set(.5);
  title.position.set(x, y);
};
for (let i = 0; i < 4; i++) label('Level ' + (i + 1), 88 + i * 145, 26);
label('Attack', 837, 26);
for (const [row, type] of towers.entries()) {
  const y = 124 + row * 176;
  label(type === 'PHYSICAL' ? 'Machine Gun' : comboTowers[type].name, 302, y + 73);
  for (let i = 0; i < 5; i++) {
    const fly = app.stage.addChild(new Sprite(art.towers[type][Math.min(3, i)]));
    fly.anchor.set(.5);
    fly.position.set(88 + i * 145, y);
    if (i === 4) fly.rotation = Math.PI / 2;
    fly.width = fly.height = i === 4 ? 111 : 144;
  }
}
const effects = app.stage.addChild(new Graphics());
app.ticker.add(() => {
  const time = performance.now() / 1000, tick = Math.floor(time * 60) % 390;
  effects.clear();
  for (const [row, type] of towers.entries()) {
    const y = 124 + row * 176, origin = { x: 668, y };
    if (type === 'FLAMETHROWER' || type === 'HYDROCANNON') {
      const fire = type === 'FLAMETHROWER';
      drawJet(effects, origin, { team: 0, cell: row, direction: 0, heat: tick,
        cooling: fire && tick >= 300 ? 390 - tick : 0 }, 335, fire ? 80 : 35, fire, time);
    } else {
      const age = time % 1;
      if (type === 'CRYOCANNON' && age > .72) frozenShell(effects, 987, y, .8);
      engineerShot(effects, type, origin, { x: 987, y }, age, Math.floor(time) % 2 === 0);
    }
  }
});
