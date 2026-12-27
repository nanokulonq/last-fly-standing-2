import { Application, Graphics, Sprite, Text } from 'pixi.js';
import { loadDefenseArt } from '../src/DefenseArt';
import { alchemyShot, alchemyStatus, ionArc, metalGauge } from '../src/DefenseAlchemy';
import { drawShards, drawZone } from '../src/DefenseEffects';
import { comboTowers } from '../src/defense';

const app = new Application();
await app.init({ width: 1080, height: 1014, background: 0x11201e, antialias: true });
document.body.appendChild(app.canvas);
const art = await loadDefenseArt();
const towers = ['NEUTRAL', 'CRUCIBLE', 'STATUE', 'ELECTROLYSIS', 'ACID', 'MINT'] as const;
function label(text: string, x: number, y: number) {
  const title = app.stage.addChild(new Text({ text, style: { fill: 0xd9f4e3, fontSize: 18, fontFamily: 'Arial' } }));
  title.anchor.set(.5);
  title.position.set(x, y);
}
for (let i = 0; i < 4; i++) label('Level ' + (i + 1), 88 + i * 145, 24);
label('Attack', 837, 24);
for (const [row, type] of towers.entries()) {
  const y = 110 + row * 162;
  label(type === 'NEUTRAL' ? 'Transmuter' : comboTowers[type].name, 302, y + 71);
  for (let i = 0; i < 5; i++) {
    const fly = app.stage.addChild(new Sprite(art.towers[type][Math.min(3, i)]));
    fly.anchor.set(.5);
    fly.position.set(88 + i * 145, y);
    if (i === 4) fly.rotation = Math.PI / 2;
    fly.width = fly.height = i === 4 ? 111 : 135;
  }
}
const g = app.stage.addChild(new Graphics());
app.ticker.add(() => {
  const time = performance.now() / 1000, tick = time * 60, age = time % 1;
  g.clear();
  for (const [row, type] of towers.entries()) {
    const y = 110 + row * 162, origin = { x: 668, y }, end = { x: 965, y };
    if (type === 'ACID' || type === 'CRUCIBLE')
      drawZone(g, { ...end, id: 1, type, team: 0, radius: 68, until: tick + 60 }, tick);
    if (type === 'NEUTRAL') alchemyStatus(g, end.x, y, .8, time, { marked: true });
    if (type === 'STATUE') {
      if (age < .74) alchemyStatus(g, end.x, y, .8, time, { golden: true });
      else drawShards(g, end, 76, (age - .74) / .26, true);
    }
    if (type === 'MINT') {
      metalGauge(g, origin.x, y, Math.floor(time*5) % 11);
      for (let i = 1; i <= 10; i++) alchemyShot(g, type, origin, { x: 1040, y: y + (i-5)*10 }, age, i, i%3 === 0);
    } else if (type === 'ELECTROLYSIS') {
      let from = origin;
      for (let i = 0; i < 5; i++) {
        const to = { x: 780 + 62*i, y: y + (i%2 ? 32 : -32) };
        ionArc(g, from, to, age);
        from = to;
      }
    } else alchemyShot(g, type === 'NEUTRAL' ? 'NEUTRAL_BASIC' : type, origin, end, age);
  }
});
