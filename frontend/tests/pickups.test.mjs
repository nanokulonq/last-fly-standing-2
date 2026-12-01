import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ARENA_WIDTH, ARENA_HEIGHT } from '../src/arenaGeometry.mjs';
import { decodeFrame, idlePickups } from '../src/protocol.mjs';

function fixture() {
  const data=new ArrayBuffer(492),v=new DataView(data);let at=0;
  const i=n=>{v.setInt32(at,n,true);at+=4;},f=n=>{v.setFloat32(at,n,true);at+=4;};
  // Valid baseline with one actor and the class extension.
  v.setInt32(76,1,true);v.setInt32(80,7,true);v.setInt32(216,0x434c5331,true);v.setInt32(220,1,true);v.setInt32(224,7,true);
  at=332;i(0x48555231);i(0);i(0x50555031);i(420);i(1);i(11);i(4);f(400);f(600);i(1800);
  i(1);i(7);i(7);i(720);i(480);i(360);f(300);f(400);i(120);i(6);i(9);i(125);
  for(let n=0;n<12;n++) f(n*50);
  i(1);i(12);i(1);f(960);f(190);i(165);
  assert.equal(at,data.byteLength);return data;
}

test('pickups in the expanded area decode while outside-wall drops are rejected', () => {
  const buffer = fixture(), view = new DataView(buffer);
  view.setFloat32(360, ARENA_WIDTH - 48, true); view.setFloat32(364, ARENA_HEIGHT - 48, true);
  assert.equal(decodeFrame(buffer).pickups.drops[0].x, ARENA_WIDTH - 48);
  assert.equal(decodeFrame(buffer).pickups.drops[0].y, ARENA_HEIGHT - 48);
  for (const [offset, value] of [[360, ARENA_WIDTH + 1], [364, ARENA_HEIGHT + 1]]) {
    const invalid = buffer.slice(0); new DataView(invalid).setFloat32(offset, value, true);
    assert.throws(() => decodeFrame(invalid), /pickup/i);
  }
});
test('pickup extension decodes all persistent buffs, drops, rewind trail and pending nuke',()=>{
  const f=decodeFrame(fixture());assert.equal(f.pickups.slowUntil,420);
  assert.deepEqual(f.pickups.drops,[{id:11,kind:4,x:400,y:600,until:1800}]);
  assert.deepEqual(f.pickups.buffs,[{id:7,flags:7,coffeeUntil:720,ghostUntil:480,decoyUntil:360,decoyX:300,decoyY:400,rewindTick:120,trailCount:6,lastKind:9,lastTick:125,trail:Array.from({length:12},(_,n)=>n*50)}]);
  assert.deepEqual(f.pickups.nukes,[{id:12,boss:1,x:960,y:190,land:165}]);
});
test('pickup extension rejects invalid lengths, counts, kinds, actor identity and non-finite positions',()=>{
  for(const [offset,value] of [[292,0],[300,49],[308,10],[324,9],[328,8],[332,8],[360,7],[364,10],[420,17],[428,2]]) {
    const data=fixture();new DataView(data).setInt32(offset+48,value,true);assert.throws(()=>decodeFrame(data),undefined,`offset ${offset}`);
  }
  const data=fixture();new DataView(data).setFloat32(360,NaN,true);assert.throws(()=>decodeFrame(data));
  for(const length of [341,368,408,488,491]) assert.throws(()=>decodeFrame(fixture().slice(0,length)));
  const extra=new Uint8Array(496);extra.set(new Uint8Array(fixture()));assert.throws(()=>decodeFrame(extra.buffer));
});
test('frames without active drops or buffs clear pickup presentation',()=>{
  const data=fixture().slice(0,340);assert.deepEqual(decodeFrame(data).pickups,idlePickups());
});
