import { useState } from 'react';
import { createRoot } from 'react-dom/client';
import { Arena } from '../src/Arena';
import { defaultSettings } from '../src/generated/settings.mjs';
import { idleKit } from '../src/protocol.mjs';
import { vladKeys, vladCombines, useGame, world, type VladFrame, type Room } from '../src/store';
import '../src/style.css';
const state: VladFrame = { phase:0,started:0,facing:1,walkTime:0,strikeTime:-1,size:1,keys:{count:0,flights:[],removed:[]},combines:{count:0,flights:[],removed:[]} };
const room = { code:'PREVIEW',host:1,state:'PLAYING',epoch:1,elapsed:0,wave:1,mode:'BOSS',selectedBoss:'VLAD',encounter:'VLAD',
  settings:structuredClone(defaultSettings),matchResults:[],bossMaxHp:180,brunoMaxHp:150,
  players:[{id:1,name:'Target',inRound:true,class:'ACE'}] } as Room;
world.bossX = world.previousBossX = 1920; world.bossY = world.previousBossY = 1080; world.bossHp = 180; world.vlad = state;
world.actors = [{id:1,x:1920,y:1450,hp:10,angle:0,seq:0,tongueHitTick:-100,stamina:200,dashUntil:0,invulnerableUntil:0,dashX:0,dashY:0,forcedUntil:0,forcedVx:0,forcedVy:0,kit:idleKit()}];
world.previous = world.actors; useGame.setState({room,id:99});
let time = 0, mode = 'walk', paused = false;
setInterval(() => {
  if (paused) return;
  time += .05; world.tick = Math.round(time * 60); world.received = performance.now();
  if (state.phase !== 1) world.motionTick += 3;
  state.walkTime = mode === 'walk' ? time : state.walkTime;
  state.strikeTime = mode === 'strike' ? time % 1.3 : -1;
  if (state.phase === 1) {
    const age = (world.tick - state.started) / 60;
    world.bossHp = 180 * Math.max(0, Math.min(1, (age - 2.5) / 2.5));
    if (age >= 5) { state.phase = 2; state.size = 2; mode = 'walk'; }
  }
}, 50);
function flights() {
  vladKeys.clear(); vladCombines.clear();
  for (let id=1; id<=3; id++) { const angle = (id - 2) * Math.PI / 4;
    vladKeys.set(id,{id,tick:world.motionTick,x:1920,y:1080,vx:Math.cos(angle)*150,vy:Math.sin(angle)*150,angle,radius:12*state.size}); }
  for(let id=1;id<=8;id++){const angle=id*Math.PI/4;vladCombines.set(id,{id,tick:world.motionTick,x:1920-Math.cos(angle)*650,y:1080-Math.sin(angle)*650,vx:Math.cos(angle)*80,vy:Math.sin(angle)*80,angle,radius:180});}
}
function Preview() {
  const [, update] = useState(0);
  const select = (next: string) => {
    paused = false; mode = next; state.phase = next === 'injection' ? 1 : next === 'second' ? 2 : 0; state.size = state.phase === 2 ? 2 : 1;
    state.started = world.tick; world.bossHp = state.phase === 1 ? 0 : 180; vladKeys.clear(); vladCombines.clear();
    if(next === 'second') mode = 'walk'; update(v=>v+1);
  };
  return <main className="match"><div className="arena-frame"><Arena spectator/><div className="hud"><div className="panel"><strong>Влад Левчик</strong><br/>
    {['walk','idle','strike','injection','second'].map(name=><button key={name} onClick={()=>select(name)}>{name}</button>)}
    <button onClick={()=>{state.facing *= -1;}}>Mirror</button><button onClick={()=>{paused=!paused;}}>Pause</button><button onClick={()=>{state.phase=1;state.started=world.tick-150;paused=true;update(v=>v+1);}}>Injection midpoint</button><button onClick={flights}>Keys + combines</button>
    {state.phase===1 && <p>ААААААА, МНЕ НУЖНО ГЗТ</p>}</div></div></div></main>;
}
createRoot(document.getElementById('root')!).render(<Preview/>);
