import { test } from 'node:test';
import assert from 'node:assert/strict';
import { decodeFrame } from '../src/protocol.mjs';
import { FrameSection, FRAME_MAGIC } from '../src/frameSections.mjs';

function fixture() {
  const buffer = new ArrayBuffer(520), v = new DataView(buffer);
  for (const [at, n] of [[4,60],[8,1],[76,2],[80,1],[140,2],[272,60],[276,FrameSection.classes],[280,2],[284,1],[288,4],[332,2],[336,2],[440,FrameSection.hits],
    [448,FrameSection.parasites],[452,1],[456,1],[460,63],[484,1],[488,0],[492,1],[496,0],[500,360]]) v.setInt32(at,n,true);
  for (const [at,n] of [[96,5],[156,5],[432,-1],[464,100],[468,200],[472,300],[476,200],[480,.5],[504,300],[508,200],[512,53],[516,105]]) v.setFloat32(at,n,true);
  return buffer;
}
function sectioned(buffer) {
  const parts=[[1,0,212],[2,212,276],[FrameSection.classes,276,412],[3,412,440],[FrameSection.hits,440,448],[FrameSection.parasites,448,buffer.byteLength]];
  const out=new ArrayBuffer(buffer.byteLength+12+parts.length*12), v=new DataView(out); let at=0;
  for(const n of [FRAME_MAGIC,2,parts.length]) {v.setInt32(at,n,true);at+=4;}
  for(const [id,start,end] of parts.reverse()) {
    for(const n of [id,end-start,1]) {v.setInt32(at,n,true);at+=4;}
    new Uint8Array(out,at,end-start).set(new Uint8Array(buffer,start,end-start));at+=end-start;
  }
  return out;
}
test('parasite charge, tendril and attached spores decode in both formats and reversed sections',()=>{
  const expected=[{id:1,until:63,x:100,y:200,endX:300,endY:200,growth:.5,charged:1,boss:0,spores:[{boss:0,until:360,x:300,y:200,rx:53,ry:105}]}];
  for(const buffer of [fixture(),sectioned(fixture())]) assert.deepEqual(decodeFrame(buffer).parasites,expected);
  assert.deepEqual(decodeFrame(fixture().slice(0,448)).parasites,[]);
});

test('upgraded spores allow the full fifteen-second duration in both formats',()=>{
  const b=fixture(); new DataView(b).setInt32(500,960,true);
  for(const buffer of [b,sectioned(b)]) assert.equal(decodeFrame(buffer).parasites[0].spores[0].until,960);
});
test('parasites reject malformed owners, deadlines, growth, charge, geometry and truncation',()=>{
  for(const [at,n,float=false] of [[452,9],[456,2],[460,60],[460,64],[464,-1,true],[472,Infinity,true],[480,NaN,true],[480,10.1,true],[484,2],[488,10],[492,17],[496,10],[500,60],[500,961],[512,0,true],[516,Infinity,true]]) {
    const b=fixture();new DataView(b)[float?'setFloat32':'setInt32'](at,n,true);assert.throws(()=>decodeFrame(b),undefined,`${at}=${n}`);
  }
  for(let n=449;n<520;n++) assert.throws(()=>decodeFrame(fixture().slice(0,n)));
});
