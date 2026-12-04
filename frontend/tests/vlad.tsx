import { useState } from 'react';
import { createRoot } from 'react-dom/client';
import { Arena } from '../src/Arena';
import { defaultSettings } from '../src/generated/settings.mjs';
import { idleKit, idleVladExtras, idleFrost } from '../src/protocol.mjs';
import { vladKeys, vladCombines, vladKisses, useGame, world, type VladFrame, type Room } from '../src/store';
import '../src/style.css';
const state: VladFrame = { ...idleVladExtras(), phase:0,started:0,facing:1,walkTime:0,strikeTime:-1,size:1,keys:{count:0,flights:[],removed:[]},combines:{count:0,flights:[],removed:[]} };
const query = new URLSearchParams(location.search);
const room = { code:'PREVIEW',host:1,state:'PLAYING',epoch:1,elapsed:0,wave:1,mode:'BOSS',selectedBoss:'VLAD',encounter:'VLAD',
  settings:structuredClone(defaultSettings),matchResults:[],bossMaxHp:180,brunoMaxHp:150,
  players:[{id:1,name:'Target',inRound:true,class:'ACE'}] } as Room;
world.bossX = world.previousBossX = 1920; world.bossY = world.previousBossY = 1080; world.bossHp = 180; world.vlad = state;
if (query.has('corner')) {
  world.bossX = world.previousBossX = query.get('corner')?.includes('right') ? 3750 : 90;
  world.bossY = world.previousBossY = query.get('corner')?.includes('bottom') ? 1960 : 200;
}
world.actors = [{id:1,x:1920,y:1450,hp:10,angle:0,seq:0,tongueHitTick:-100,stamina:200,dashUntil:0,invulnerableUntil:0,dashX:0,dashY:0,forcedUntil:0,forcedVx:0,forcedVy:0,kit:idleKit()}];
world.previous = world.actors; useGame.setState({room,id:99});
let time = 0, mode = 'walk', paused = false;
let revealHp = 0;
const arrivalPaths: { x: number; y: number; endX: number; endY: number }[] = [];
function beginArrival() {
  const clamp = (n: number, min: number, max: number) => Math.max(min, Math.min(max, n));
  const x = world.bossX, y = world.bossY, focusX = clamp(x, 860, 2980), focusY = clamp(y, 440, 1720);
  const side = x < 1920 ? -1 : 1;
  const radius = room.settings.vladGothArrivalRadius;
  const minX = Math.max(40, focusX - 780), maxX = Math.min(3800, focusX + 780);
  const minY = Math.max(100, focusY - 300), maxY = Math.min(2060, focusY + 300);
  const inwardX = x - radius < minX || x + radius > maxX ? (x <= focusX ? 1 : -1) : 0;
  const inwardY = y - radius < minY || y + radius > maxY ? (y <= focusY ? 1 : -1) : 0;
  const edge = inwardX !== 0 || inwardY !== 0, heading = Math.atan2(inwardY, inwardX);
  const spread = inwardX !== 0 && inwardY !== 0 ? Math.PI / 4 : Math.PI / 2;
  arrivalPaths.length = 0;
  state.goths.forEach((g, i) => {
    const angle = edge ? heading + (i - 1) * spread : -Math.PI / 2 + i * Math.PI * 2 / 3;
    g.x = focusX + (i === 1 ? 780 : -780) * side; g.y = focusY + (i === 2 ? 300 : -300);
    const endX = clamp(x + Math.cos(angle) * radius, minX, maxX);
    const endY = clamp(y + Math.sin(angle) * radius, minY, maxY);
    g.facing = endX < g.x ? -1 : 1;
    arrivalPaths.push({ x: g.x, y: g.y, endX, endY });
  });
}
function arrival(age: number) {
  const duration = room.settings.vladGothArrivalDuration;
  let t = Math.max(0, Math.min(1, (age - .4) / (duration * .55 - .4))); t = t * t * (3 - 2 * t);
  state.goths.forEach((g, i) => {
    const path = arrivalPaths[i], x = path.x + (path.endX - path.x) * t, y = path.y + (path.endY - path.y) * t;
    g.walkTime += Math.hypot(x - g.x, y - g.y) / 270; g.x = x; g.y = y;
  });
  world.bossHp = 180 * Math.max(0, Math.min(1, (age / duration - .55) / .45));
  if (age >= duration) state.phase = 4;
}
function goths() {
  state.goths=Array.from({length:3},(_,i)=>({x:1920+Math.cos(i*Math.PI*2/3)*300,y:1080+Math.sin(i*Math.PI*2/3)*300,hp:100,maxHp:100,facing:i===0?-1:1,walkTime:0,frost:idleFrost(),stun:0}));
}
goths();
if (query.has('arrival')) {
  mode = 'arrival'; state.phase = 3; beginArrival();
  if (query.has('age')) {
    time = Number(query.get('age')); world.tick = Math.round(time * 60); arrival(time); paused = true;
  }
  world.previousVlad = structuredClone(state);
}
setInterval(() => {
  if (paused) return;
  world.previousVlad = structuredClone(state);
  time += .05; world.tick = Math.round(time * 60); world.received = performance.now();
  if (![1,3,5].includes(state.phase)) world.motionTick += 3;
  state.rate=state.rageUntil>world.motionTick?2:1;
  state.walkTime = mode === 'walk' ? time : state.walkTime;
  state.strikeTime = mode === 'strike' ? time % 1.3 : -1;
  if (state.phase === 1) {
    const age = (world.tick - state.started) / 60;
    world.bossHp = 180 * Math.max(0, Math.min(1, (age - 2.5) / 2.5));
    if (age >= 5) { state.phase = 2; state.size = 2; mode = 'walk'; }
  }
  if(state.phase===3)arrival((world.tick-state.started)/60);
  if(state.phase===4&&mode==='linked')state.goths.forEach(g=>{g.walkTime+=.05;});
  if(state.phase===5){const age=(world.tick-state.started)/60;world.bossHp=revealHp+(180-revealHp)*Math.max(0,Math.min(1,(age/3-.5)*2));if(age>=3){state.phase=6;state.size=2;mode='sword';}}
  if(state.phase===6){
    const t=time%3,windup=room.settings.vladSwordWindup;
    state.sword.phase=t<.35?1:t<.65?2:t<1.12?3:0;state.sword.age=t<.35?t:t<.65?t-.35:t<1.12?t-.65:0;
    state.sword.angle=Math.PI/2;state.sword.targetX=1920;state.sword.targetY=1450;
    if(mode==='ghosts')state.ghosts=Array.from({length:8},(_,i)=>({id:i+1,x:1920+Math.cos(i*Math.PI/4)*270,y:1080+Math.sin(i*Math.PI/4)*270,angle:i*Math.PI/4+Math.PI,age:time%.9}));
    else state.ghosts=[];
    if(mode==='guard'){state.sword.phase=0;state.sword.age=0;}
    void windup;
  }
}, 50);
function flights() {
  vladKeys.clear(); vladCombines.clear();
  for (let id=1; id<=3; id++) { const angle = (id - 2) * Math.PI / 4;
    vladKeys.set(id,{id,tick:world.motionTick,x:1920,y:1080,vx:Math.cos(angle)*150,vy:Math.sin(angle)*150,angle,radius:12*state.size,owner:-1}); }
  for(let id=1;id<=8;id++){const angle=id*Math.PI/4;vladCombines.set(id,{id,tick:world.motionTick,x:1920-Math.cos(angle)*650,y:1080-Math.sin(angle)*650,vx:Math.cos(angle)*80,vy:Math.sin(angle)*80,angle,radius:180,owner:-1});}
}
function Preview() {
  const [, update] = useState(0);
  const select = (next: string) => {
    paused = false; mode = next; state.phase = next === 'injection' ? 1 : next === 'second' ? 2 : next==='arrival'?3: ['linked','rage','fallen'].includes(next)?4:next==='finale'?5:['sword','ghosts','guard'].includes(next)?6:0; state.size = state.phase === 2 || state.phase>=5 ? 2 : 1;
    state.started = world.tick; state.revenge=next==='finale';world.bossHp = ['injection','fallen'].includes(next) ? 0 : 180; vladKeys.clear(); vladCombines.clear();vladKisses.clear();goths();state.ghosts=[];state.rageUntil=0;
    if(next==='arrival')beginArrival();
    if(next==='finale'){revealHp=world.bossHp=0;}
    if(next==='living-finale'){state.phase=5;state.size=2;state.revenge=false;revealHp=world.bossHp=73;}
    if(next==='rage'){state.rageUntil=world.motionTick+600;state.goths[0].hp=0;}
    if(next === 'second') mode = 'walk'; update(v=>v+1);
  };
  return <main className="match"><div className="arena-frame"><Arena spectator/><div style={{position:'fixed',left:16,top:16,zIndex:20,maxWidth:'min(700px, 90vw)'}}><div className="panel"><strong>Влад Левчик</strong><br/>
    {['walk','idle','strike','injection','second','arrival','linked','rage','fallen','finale','living-finale','guard','sword','ghosts'].map(name=><button key={name} onClick={()=>select(name)}>{name}</button>)}
    <button onClick={()=>{for(let i=0;i<12;i++)vladKisses.set(i+1,{id:i+1,tick:world.motionTick,x:state.goths[i%3].x,y:state.goths[i%3].y,vx:Math.cos(i)*140,vy:Math.sin(i)*140,angle:i,radius:14,owner:i%3});}}>Kisses</button>
    <button onClick={()=>{state.facing *= -1;}}>Mirror</button><button onClick={()=>{paused=!paused;}}>Pause</button><button onClick={()=>{state.phase=1;state.started=world.tick-150;paused=true;update(v=>v+1);}}>Injection midpoint</button><button onClick={flights}>Keys + combines</button>
    {state.phase===1 && <p>ААААААА, МНЕ НУЖНО ГЗТ</p>}</div></div></div></main>;
}
createRoot(document.getElementById('root')!).render(<Preview/>);
