import { test } from 'node:test';
import assert from 'node:assert/strict';
import { actionForCode, assignBinding, DEFAULT_BINDINGS, isBindable, KEY_BINDINGS_KEY, keyLabel, loadBindings, saveBindings }
  from '../src/keyBindings.mjs';

function memoryStorage(initial) {
  const values = new Map(initial === undefined ? [] : [[KEY_BINDINGS_KEY, initial]]);
  return { getItem: key => values.get(key) ?? null, setItem: (key, value) => values.set(key, value), values };
}

test('defaults match either Shift and Q/E', () => {
  const bindings = loadBindings(memoryStorage());
  assert.deepEqual(bindings, DEFAULT_BINDINGS);
  assert.equal(actionForCode(bindings, 'ShiftLeft'), 'dash');
  assert.equal(actionForCode(bindings, 'ShiftRight'), 'dash');
  assert.equal(actionForCode(bindings, 'KeyQ'), 'q');
  assert.equal(actionForCode(bindings, 'KeyE'), 'e');
  assert.equal(actionForCode(bindings, 'KeyW'), undefined);
});

test('assigning a used key swaps actions and reserved keys are rejected', () => {
  const swapped = assignBinding(DEFAULT_BINDINGS, 'q', 'KeyE');
  assert.deepEqual(swapped, { dash: 'Shift', q: 'KeyE', e: 'KeyQ' });
  assert.deepEqual(assignBinding(DEFAULT_BINDINGS, 'dash', 'Space'), { ...DEFAULT_BINDINGS, dash: 'Space' });
  for (const code of ['KeyW', 'ArrowLeft', 'F3', 'Escape', 'Tab', 'ControlLeft', 'MetaRight', 'Unidentified', ''])
    assert.equal(assignBinding(DEFAULT_BINDINGS, 'e', code), DEFAULT_BINDINGS, code);
  assert.ok(isBindable('AltLeft') && isBindable('Digit1') && isBindable('Numpad0'));
});

test('persists valid bindings and falls back on corrupt, duplicate or unreadable storage', () => {
  const storage = memoryStorage();
  saveBindings({ dash: 'Space', q: 'KeyR', e: 'KeyF' }, storage);
  assert.deepEqual(loadBindings(storage), { dash: 'Space', q: 'KeyR', e: 'KeyF' });
  for (const stored of ['{', '{"dash":"KeyQ"}', '{"q":"KeyW"}', '{"q":"ShiftLeft"}', 'null'])
    assert.deepEqual(loadBindings(memoryStorage(stored)), DEFAULT_BINDINGS, stored);
  assert.deepEqual(loadBindings(memoryStorage('{"q":"KeyR"}')), { ...DEFAULT_BINDINGS, q: 'KeyR' });
  assert.deepEqual(loadBindings({ getItem() { throw new Error('denied'); } }), DEFAULT_BINDINGS);
  assert.doesNotThrow(() => saveBindings(DEFAULT_BINDINGS, { setItem() { throw new Error('full'); } }));
});

test('labels physical keys compactly', () => {
  assert.deepEqual(['KeyQ', 'Digit3', 'Numpad7', 'Shift', 'Space', 'Backquote', 'F5'].map(keyLabel), ['Q', '3', 'Num 7', 'Shift', 'Space', '`', 'F5']);
});
