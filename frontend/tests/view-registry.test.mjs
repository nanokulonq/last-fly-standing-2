import { test } from 'node:test';
import assert from 'node:assert/strict';
import { viewRegistry } from '../src/views/registry.mjs';
import { classDefinition, classDefinitions, isClassId } from '../src/classDefinitions.mjs';

test('registry accepts unrelated explicit IDs and isolates mount resources and lifecycle', async () => {
  const cached = {}, calls = [];
  const definition = id => ({ id, load: async () => cached, create: (resources, environment) => {
    assert.equal(resources, cached);
    return { update: frame => calls.push([id, environment, frame]), reset: () => calls.push([id, 'reset']), destroy: () => calls.push([id, 'destroy']) };
  } });
  const registry = viewRegistry([definition('TIMUR'), definition('TEST_ENCOUNTER'), definition(42)]);
  assert.throws(() => registry.get('unknown'), /Unknown view/);
  assert.throws(() => viewRegistry([definition(42), definition(42)]), /Duplicate/);
  const first = await registry.load(), second = await registry.load();
  const a = first[1].create('first'), b = second[1].create('second');
  assert.notEqual(a, b);
  a.update(123); a.reset(); a.reset(); a.destroy(); b.update(456);
  assert.deepEqual(calls, [['TEST_ENCOUNTER', 'first', 123], ['TEST_ENCOUNTER', 'reset'],
    ['TEST_ENCOUNTER', 'reset'], ['TEST_ENCOUNTER', 'destroy'], ['TEST_ENCOUNTER', 'second', 456]]);
});

test('failed resource loading creates no owned views and class metadata uses exact wire IDs', async () => {
  let created = 0;
  const registry = viewRegistry([{ id: 1, load: async () => { throw new Error('load failed'); }, create: () => created++ }]);
  await assert.rejects(registry.load(), /load failed/); assert.equal(created, 0);
  assert.deepEqual(classDefinitions.map(d => d.id), [0, 1, 2, 3, 4]);
  assert.equal(classDefinition(0).qSpeed, 1.6); assert.equal(classDefinition(0).qDashCost, .5);
  for (const id of [-1, 5, 42, 1.5, NaN]) { assert.equal(isClassId(id), false); assert.throws(() => classDefinition(id)); }
});
