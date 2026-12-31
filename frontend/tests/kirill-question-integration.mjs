import assert from 'node:assert/strict';
import { ARENA_WIDTH, ARENA_HEIGHT } from '../src/arenaGeometry.mjs';
import { Client, timeScale } from './client.mjs';

const host=await new Client().open(), guest=await new Client().open();
let late;
const damage=[], removed=[];
try {
  host.send({type:'create',name:'Question target'});await host.wait(c=>c.room);
  guest.send({type:'join',name:'Question observer',code:host.room.code});await guest.wait(c=>c.room);
  host.send({type:'class',class:'VOLT'});
  // Use Blink only to position the fly on the incoming path; its discharge must not clear the question.
  host.send({type:'settings',settings:{bossSpeed:0,kirill:{speed:0,obstacleCount:0},classes:{voltDischargeRadius:0,voltDischargeStunDuration:0}}});
  await host.wait(c=>c.room.players.find(p=>p.id===c.id).class==='VOLT'&&c.room.settings.classes.voltDischargeRadius===0);
  await host.startEncounter('KIRILL',[guest]);
  const question=await host.wait(c=>c.frame.kirill?.flights.find(f=>f.kind===0));
  let lead=.6+.2*(timeScale-1); // Game seconds that cover the real round trip of the Blink command.
  for(const [position,velocity,min,max] of [[question.x,question.vx,80,ARENA_WIDTH-80],[question.y,question.vy,80,ARENA_HEIGHT-80]]) {
    if(position<min&&velocity>0) lead=Math.max(lead,(min-position)/velocity);
    if(position>max&&velocity<0) lead=Math.max(lead,(max-position)/velocity);
  }
  const x=question.x+question.vx*lead,y=question.y+question.vy*lead;
  guest.ws.on('message',(_,binary)=>{
    if(binary) { damage.push(...guest.frame.playerHits);removed.push(...(guest.frame.kirill?.removed??[])); }
  });
  host.send({type:'skill',epoch:host.room.epoch,slot:'Q',x,y});
  await host.wait(c=>c.frame.actors.find(a=>a.id===c.id)?.hp===9);
  const hit=await guest.wait(()=>damage.find(hit=>hit.player===host.id&&hit.damage===1));
  await guest.wait(c=>c.frame.tick>=hit.tick+12);
  assert.ok(!removed.includes(question.id),'Player contact must not remove the question');
  late=await new Client().open();
  late.send({type:'join',name:'Question snapshot',code:host.room.code});
  const flight=await late.wait(c=>c.frame?.kirill?.flights.find(f=>f.id===question.id));
  assert.ok((flight.x-x)*question.vx+(flight.y-y)*question.vy>0,'Question must continue past the fly');
  assert.equal(host.frame.actors.find(a=>a.id===host.id).hp,9);
  assert.equal(guest.frame.kirill.phase,0);
  console.log('Incoming Kirill question: 1 HP before Kirill contact, continued flight, confirmed damage and late snapshot passed.');
} finally { await Promise.all([host.close(),guest.close(),late?.close()]); }
