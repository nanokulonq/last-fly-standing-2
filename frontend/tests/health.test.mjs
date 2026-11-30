import { test } from 'node:test';
import assert from 'node:assert/strict';
import { healthDisplay } from '../src/healthDisplay.mjs';

test('one HP is half a heart, with empty slots retained and no more than five hearts', () => {
  for (let maximum=1;maximum<=10;maximum++) for (let hp=0;hp<=maximum;hp++) {
    const display = healthDisplay(hp,maximum);
    assert.equal(display.numeric,false); assert.equal(display.fills.length,Math.ceil(maximum/2));
    assert.ok(display.fills.length<=5); assert.equal(display.fills.reduce((a,b)=>a+b,0)*2,hp);
  }
  assert.deepEqual(healthDisplay(7,10).fills,[1,1,1,.5,0]);
  assert.deepEqual(healthDisplay(1,1).fills,[.5]);
});

test('numeric fallback follows maximum HP even after current HP drops below ten', () => {
  for (const hp of [14,12,10,1,0]) {
    const display = healthDisplay(hp,14);
    assert.equal(display.numeric,true); assert.equal(display.fills.length,1); assert.equal(display.label,`${hp.toFixed(1)}/14.0 HP`);
  }
  assert.equal(healthDisplay(1000000,1000000).fills.length,1);
});

test('health presentation clamps out-of-range values and preserves fractional health', () => {
  assert.deepEqual(healthDisplay(-3,4).fills,[0,0]);
  assert.deepEqual(healthDisplay(99,4).fills,[1,1]);
  assert.deepEqual(healthDisplay(.5,2).fills,[.25]);
  assert.equal(healthDisplay(12.5,14).label,'12.5/14.0 HP');
  assert.equal(healthDisplay(12.549,14).label,'12.5/14.0 HP');
  assert.equal(healthDisplay(12.551,14).label,'12.6/14.0 HP');
});
