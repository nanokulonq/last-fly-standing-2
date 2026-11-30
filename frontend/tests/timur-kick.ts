import { Application, Text } from 'pixi.js';
import { Timur, timurTextures } from '../src/Timur';
import { KICK_DURATION } from '../src/timurKick.mjs';
import type { Tongue } from '../src/store';

const app = new Application(); await app.init({width:1000,height:480,background:'#160e0a',antialias:true});
document.querySelector('#canvas')!.appendChild(app.canvas);
const textures = await timurTextures(), bosses: Timur[] = [];
for (let i=0;i<4;i++) {
  const boss = new Timur(textures); boss.scale.set(1.7); app.stage.addChild(boss); bosses.push(boss);
  const label = new Text({text:['Rest','Backswing · 18°','Kick · 62°','Return'][i],style:{fontFamily:'system-ui',fontSize:19,fill:0xffe6be}});
  label.anchor.set(.5); label.position.set(125+i*250,440); app.stage.addChild(label);
}
let costume = 0, tongue = false, left = false, started = -1;
const idle: Tongue = {phase:0,time:10,target:1,attackId:1,strikeX:120,strikeY:50,tipX:120,tipY:50};
function render() {
  const elapsed = started < 0 ? -1 : (performance.now()-started)/1000;
  for (let i=0;i<4;i++) {
    const sample = {...idle,phase:tongue?3:0};
    const age = elapsed >= 0 && elapsed < KICK_DURATION ? elapsed : [-1,.06,.19,.38][i];
    bosses[i].update(125+i*250,230,0,1,[150,120,90,60,30][costume],150,true,sample,sample,1,.1,'',undefined,false,age,left);
  }
}
document.querySelector<HTMLSelectElement>('#costume')!.onchange = e => { costume = Number((e.target as HTMLSelectElement).value); };
document.querySelector<HTMLSelectElement>('#side')!.onchange = e => { left = (e.target as HTMLSelectElement).value === 'left'; };
document.querySelector<HTMLButtonElement>('#animate')!.onclick = () => { started = performance.now(); };
document.querySelector<HTMLButtonElement>('#tongue')!.onclick = () => { tongue = !tongue; };
document.querySelector<HTMLButtonElement>('#verify')!.onclick = async () => {
  const check = (condition: boolean, message: string) => { if (!condition) throw new Error(message); };
  for (const costume of textures) for (const [source, parts] of [[costume.idle,costume.idleParts],[costume.attack,costume.attackParts]] as const) {
    check(Object.values(parts).every(part => part.source === source.source), 'Cropped parts lost their shared source');
    check(parts.upper.height + parts.right.height === source.height, 'Hip seam does not match the original artwork');
    check(parts.left.width + parts.right.width === source.width, 'Leg partition does not match the original artwork');
  }
  for (let i=0;i<40;i++) {
    const boss = new Timur(textures); app.stage.addChild(boss);
    boss.update(0,0,0,1,30,150,true,idle,idle,1,.1,'',undefined,false,.19,i%2===0);
    boss.destroy({children:true});
  }
  check(await timurTextures() === textures, 'Remount replaced the shared costume cache');
  check(textures.every(c => c.idle.source.resource !== null && c.attack.source.resource !== null), 'Remount destroyed shared artwork');
  document.querySelector('#result')!.textContent = 'PASS: all five costumes and both mouth poses share original texture sources; hip and leg partitions match; 40 kick remounts preserve the cache.';
};
app.ticker.add(render); render();
document.querySelector('#result')!.textContent = 'Four fixed-angle poses using the production Timur rig. Play the animation, switch dirt levels, or combine it with the tongue.';
