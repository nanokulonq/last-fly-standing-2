import { test } from 'node:test';
import assert from 'node:assert/strict';
import { decodeFrame } from '../src/protocol.mjs';
import { FrameSection, FRAME_MAGIC } from '../src/frameSections.mjs';
import { activePath, unlocked } from '../src/metaProgress.mjs';

function fixture() {
  const b = new ArrayBuffer(496), v = new DataView(b);
  for (const [at,n] of [[4,60],[8,1],[76,2],[80,1],[140,2],[272,60],[276,FrameSection.classes],[280,2],[284,1],[288,3],[332,2],[336,2],[440,FrameSection.hits],
    [448,FrameSection.arc],[452,1],[456,1],[460,63],[464,2],[468,1]]) v.setInt32(at,n,true);
  for (const [at,n] of [[96,5],[156,5],[432,-1],[472,100],[476,200],[480,300],[484,200],[488,300],[492,200]]) v.setFloat32(at,n,true);
  return b;
}
function sectioned(b) {
  const parts=[[1,0,212],[2,212,276],[FrameSection.classes,276,412],[3,412,440],[FrameSection.hits,440,448],[FrameSection.arc,448,b.byteLength]];
  const out=new ArrayBuffer(b.byteLength+12+parts.length*12), v=new DataView(out);let at=0;
  for(const n of [FRAME_MAGIC,2,parts.length]) {v.setInt32(at,n,true);at+=4;}
  for(const [id,start,end] of parts.reverse()) {
    for(const n of [id,end-start,1]) {v.setInt32(at,n,true);at+=4;}
    new Uint8Array(out,at,end-start).set(new Uint8Array(b,start,end-start));at+=end-start;
  }
  return out;
}
test('Volt paths retain only their own ancestors and unlock at cumulative milestones',()=>{
  const state={voltFullTicks:17999,voltDashCharges:299};
  assert.ok(unlocked(state,'CAPACITOR'));assert.equal(unlocked(state,'ARC_CANNON'),false);assert.equal(unlocked(state,'STATIC_FIELD'),false);
  state.voltFullTicks=18000;state.voltDashCharges=300;
  assert.ok(unlocked(state,'ARC_CANNON'));assert.ok(unlocked(state,'STATIC_FIELD'));assert.equal(unlocked(state,'BREAKDOWN'),false);
  state.voltFullTicks=90000;state.voltDashCharges=1500;assert.ok(unlocked(state,'RETURN_CURRENT'));assert.ok(unlocked(state,'BREAKDOWN'));
  assert.deepEqual([...activePath('RETURN_CURRENT')],['RETURN_CURRENT','ARC_CANNON','CAPACITOR']);
  assert.deepEqual([...activePath('BREAKDOWN')],['BREAKDOWN','STATIC_FIELD','CAPACITOR']);
});
test('lightning, chain and return state decode in both formats and reversed sections',()=>{
  const expected=[{id:1,until:63,mode:2,powered:1,x:100,y:200,endX:300,endY:200,chainX:300,chainY:200}];
  for(const b of [fixture(),sectioned(fixture())]) assert.deepEqual(decodeFrame(b).arc,expected);
  assert.deepEqual(decodeFrame(fixture().slice(0,448)).arc,[]);
});
test('lightning rejects wrong class, duplicate or unbounded owners, invalid modes, geometry, deadlines and truncation',()=>{
  for(const [at,n,float=false] of [[452,11],[456,2],[460,60],[460,64],[464,3],[468,2],[472,-1,true],[480,Infinity,true],[488,NaN,true]]) {
    const b=fixture();new DataView(b)[float?'setFloat32':'setInt32'](at,n,true);
    assert.throws(()=>decodeFrame(b));assert.throws(()=>decodeFrame(sectioned(b)));
  }
  for(let n=449;n<496;n++) assert.throws(()=>decodeFrame(fixture().slice(0,n)));
});
