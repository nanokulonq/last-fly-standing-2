import {test} from 'node:test';
import assert from 'node:assert/strict';
import {swordArmPose,injectionArmPose} from '../src/vladArmPose.mjs';
const rotate=(x,y,a)=>[x*Math.cos(a)-y*Math.sin(a),x*Math.sin(a)+y*Math.cos(a)];
function actualHand(p){
  const u=rotate(-10,34,p.shoulder),f=rotate(3,26,p.shoulder+p.elbow);
  return [140+u[0]+f[0],126+u[1]+f[1]];
}
test('the articulated hand and blade grip stay welded through every aim, phase and mirror',()=>{
  for(const facing of [-1,1])for(let n=0;n<24;n++)for(const age of [0,.06,.12,.15,.18,.21,.24,.35,.46]){
    const aim=n*Math.PI/12,p=swordArmPose({},aim,age,3,facing,.12,.12,.22),hand=actualHand(p);
    const local=rotate(hand[0]-180,hand[1]-198,p.lean);
    assert.ok(Math.abs(local[0]-p.x)<1e-8);assert.ok(Math.abs(local[1]+48-p.y)<1e-8);
    const vector=rotate(0,-1,p.shoulder+p.elbow+p.wrist+p.lean);
    const theta=Math.atan2(vector[1],vector[0]*facing);
    assert.ok(Math.abs(Math.atan2(Math.sin(theta-p.heading),Math.cos(theta-p.heading)))<1e-8);
    assert.ok(Math.hypot(hand[0]-140,hand[1]-126)<=Math.hypot(-10,34)+Math.hypot(3,26)+1e-8);
  }
});
test('the syringe hand follows a continuous connected lift and points its needle into the torso',()=>{
  let previous;
  for(let n=0;n<=100;n++){
    const p=injectionArmPose({},.27+n*.004),hand=actualHand(p);
    assert.ok(Math.hypot(hand[0]-p.x,hand[1]-p.y)<1e-7);
    if(previous)assert.ok(Math.hypot(hand[0]-previous[0],hand[1]-previous[1])<2);
    const direction=rotate(0,-1,p.shoulder+p.elbow+p.wrist),toBody=[176-hand[0],142-hand[1]];
    assert.ok(direction[0]*toBody[0]+direction[1]*toBody[1]>0);previous=hand;
  }
});
test('the active sword grip matches authoritative collision reference coordinates',()=>{
  for(const [aim,x,y]of [[0,-5.034538629868567,14.40979772774134],[Math.PI,5.034538629868567,14.409797727741351],[Math.PI/2,-106.56979772774132,18.00546137013145]]){
    const face=Math.cos(aim)<0?-1:1,p=swordArmPose({},aim,.18,3,face,.12,.12,.22);
    assert.ok(Math.abs(p.x*1.44*face-x)<1e-8);assert.ok(Math.abs(p.y*1.44-y)<1e-8);
  }
});
test('idle, warning, dash and recovered sword poses hold the blade upward for every aim',()=>{
  for(const facing of [-1,1])for(let n=0;n<24;n++)for(const [phase,age]of [[0,0],[1,.2],[2,.1],[3,.46]]){
    const p=swordArmPose({},n*Math.PI/12,age,phase,facing,.12,.12,.22);
    assert.ok(Math.sin(p.heading)<-.8,'The guard must keep the sword tip above the hand');
  }
});
