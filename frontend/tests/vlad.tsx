import { useState } from 'react';
import { createRoot } from 'react-dom/client';
import { Arena } from '../src/Arena';
import { defaultSettings } from '../src/generated/settings.mjs';
import { idleKit, idleVladExtras, idleFrost } from '../src/protocol.mjs';
import { vladKeys, vladCombines, vladKisses, useGame, world, type VladFrame, type Room } from '../src/store';
import '../src/style.css';
const state: VladFrame = { ...idleVladExtras(), phase:0,started:0,facing:1,walkTime:0,strikeTime:-1,size:1,keys:{count:0,flights:[],removed:[]},combines:{count:0,flights:[],removed:[]} };
const room = { code:'PREVIEW',host:1,state:'PLAYING',epoch:1,elapsed:0,wave:1,mode:'BOSS',selectedBoss:'VLAD',encounter:'VLAD',
  settings:structuredClone(defaultSettings),matchResults:[],bossMaxHp:180,brunoMaxHp:150,
  players:[{id:1,name:'Target',inRound:true,class:'ACE'}] } as Room;
world.bossX = world.previousBossX = 1920; world.bossY = world.previousBossY = 1080; world.bossHp = 180; world.vlad = state;
world.actors = [{id:1,x:1920,y:1450,hp:10,angle:0,seq:0,tongueHitTick:-100,stamina:200,dashUntil:0,invulnerableUntil:0,dashX:0,dashY:0,forcedUntil:0,forcedVx:0,forcedVy:0,kit:idleKit()}];
world.previous = world.actors; useGame.setState({room,id:99});
let time = 0, mode = 'walk', paused = false;
function goths() {
  state.goths=Array.from({length:3},(_,i)=>({x:1920+Math.cos(i*Math.PI*2/3)*300,y:1080+Math.sin(i*Math.PI*2/3)*300,hp:100,maxHp:100,facing:i===0?-1:1,walkTime:0,frost:idleFrost(),stun:0}));
}
goths();
setInterval(() => {
  if (paused) return;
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
  if(state.phase===3){const t=Math.min(1,(world.tick-state.started)/60/(room.settings.vladGothArrivalDuration*.55));state.goths.forEach((g,i)=>{const a=i*Math.PI*2/3;g.x=1920+Math.cos(a)*(900-600*t);g.y=1080+Math.sin(a)*(900-600*t);g.walkTime+=.08;});if(t===1&&time-state.started/60>6)state.phase=4;}
  if(state.phase===4&&mode==='linked')state.goths.forEach(g=>{g.walkTime+=.05;});
  if(state.phase===5&&time-state.started/60>3){state.phase=6;state.size=2;mode='sword';}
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
    if(next==='rage'){state.rageUntil=world.motionTick+600;state.goths[0].hp=0;}
    if(next === 'second') mode = 'walk'; update(v=>v+1);
  };
  return <main className="match"><div className="arena-frame"><Arena spectator/><div className="hud"><div className="panel"><strong>Влад Левчик</strong><br/>
    {['walk','idle','strike','injection','second','arrival','linked','rage','fallen','finale','guard','sword','ghosts'].map(name=><button key={name} onClick={()=>select(name)}>{name}</button>)}
    <button onClick={()=>{for(let i=0;i<12;i++)vladKisses.set(i+1,{id:i+1,tick:world.motionTick,x:state.goths[i%3].x,y:state.goths[i%3].y,vx:Math.cos(i)*140,vy:Math.sin(i)*140,angle:i,radius:14,owner:i%3});}}>Kisses</button>
    <button onClick={()=>{state.facing *= -1;}}>Mirror</button><button onClick={()=>{paused=!paused;}}>Pause</button><button onClick={()=>{state.phase=1;state.started=world.tick-150;paused=true;update(v=>v+1);}}>Injection midpoint</button><button onClick={flights}>Keys + combines</button>
    {state.phase===1 && <p>ААААААА, МНЕ НУЖНО ГЗТ</p>}</div></div></div></main>;
}
createRoot(document.getElementById('root')!).render(<Preview/>);
