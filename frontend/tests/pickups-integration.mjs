import assert from 'node:assert/strict';
import { Client } from './client.mjs';
const clients=[],timers=[];
const open=async(role='admin')=>{const c=await new Client({role}).open();clients.push(c);return c;};
try {
  const host=await open(),guest=await open('user');host.send({type:'create',name:'Collector'});await host.wait(c=>c.room);
  guest.send({type:'join',name:'Teammate',code:host.room.code});await guest.wait(c=>c.room);
  assert.equal(host.room.settings.pickupHeartInterval,3);assert.equal(host.room.settings.pickupUpgradeMinInterval,7);assert.equal(host.room.settings.pickupUpgradeMaxInterval,15);assert.equal(host.room.settings.pickupNukePercent,20);
  for(const changes of [{pickupHeartInterval:0},{pickupUpgradeMinInterval:16,pickupUpgradeMaxInterval:15},{pickupNukePercent:101}]) {
    const count=host.messages.filter(m=>m.type==='error').length;
    host.send({type:'settings',settings:{...host.room.settings,...changes}});await host.wait(c=>c.messages.filter(m=>m.type==='error').length>count);
  }
  guest.send({type:'settings',settings:{...guest.room.settings,pickupHeartInterval:.25}});await guest.wait(c=>c.messages.some(m=>m.type==='error'&&m.message.includes('admins')));
  host.send({type:'settings',settings:{...host.room.settings,pickupHeartInterval:.5,pickupUpgradeMinInterval:.5,pickupUpgradeMaxInterval:.5,pickupNukePercent:25,playerHp:1000,playerSpeed:1000,bossSpeed:0,tongueCooldown:60,rainStartInterval:10,rainEndInterval:10,rainStartSpeed:50,rainEndSpeed:50}});
  await guest.wait(c=>c.room.settings.pickupNukePercent===25);host.send({type:'start'});await host.wait(c=>c.frame?.pickups.drops.some(d=>d.kind!==0));
  const first=host.frame.pickups.drops.find(d=>d.kind!==0);assert.notEqual(first.kind,4);
  await guest.wait(c=>c.frame?.pickups.drops.some(d=>d.id===first.id));
  const peer=guest.frame.pickups.drops.find(d=>d.id===first.id);assert.equal(peer.kind,first.kind);assert.equal(peer.x,first.x);assert.equal(peer.y,first.y);
  // A waiting peer receives current drops immediately and cannot collect by forged movement.
  const late=await open();late.send({type:'join',name:'Observer',code:host.room.code});await late.wait(c=>c.frame);
  assert.ok(late.frame.pickups.drops.some(d=>d.id===first.id));assert.ok(!late.frame.actors.some(p=>p.id===late.id));
  late.input(1,1,first.x,first.y,false);late.send({type:'pickup',id:first.id});
  const drive=setInterval(()=>{
    const me=host.frame.actors.find(p=>p.id===host.id),dx=first.x-me.x,dy=first.y-me.y,length=Math.hypot(dx,dy);
    host.input(length>10?dx/length:0,length>10?dy/length:0,first.x,first.y,false);
  },33);timers.push(drive);
  await host.wait(c=>c.frame.pickups.buffs.some(b=>b.id===host.id&&b.lastKind===first.kind&&b.lastTick>0),8000);clearInterval(drive);host.input(0,0,960,540,false);
  const buff=host.frame.pickups.buffs.find(b=>b.id===host.id);
  await guest.wait(c=>c.frame.pickups.buffs.some(b=>b.id===host.id&&b.lastTick===buff.lastTick));
  assert.ok(!guest.frame.pickups.drops.some(d=>d.id===first.id));assert.ok(!guest.frame.pickups.drops.some(d=>d.kind===4));
  const observer=await open();observer.send({type:'join',name:'Effect observer',code:host.room.code});await observer.wait(c=>c.frame);
  assert.equal(observer.frame.pickups.buffs.find(b=>b.id===host.id).lastKind,first.kind);
  const old=host.room.settings.pickupHeartInterval;host.send({type:'settings',settings:{...host.room.settings,pickupHeartInterval:1}});
  await host.wait(c=>c.messages.some(m=>m.type==='error'&&m.message.includes('locked')));assert.equal(host.room.settings.pickupHeartInterval,old);
  console.log('Pickups integration: defaults and validation, admin permissions, synchronized drops and collection, rare-revival eligibility, late snapshots and waiting-player rejection passed.');
} finally {for(const timer of timers)clearInterval(timer);await Promise.all(clients.map(c=>c.close()));}
