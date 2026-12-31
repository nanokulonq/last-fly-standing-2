import assert from 'node:assert/strict';
import { test } from 'node:test';
import { appendChat, chatHotkey, recentChat } from '../src/chatLines.mjs';

test('history is bounded, keeps unique keys and shows only fresh lines while closed', () => {
  let lines = [];
  for (let i = 0; i < 250; i++) lines = appendChat(lines, { text: String(i) }, i * 1000);
  assert.equal(lines.length, 100);
  assert.equal(lines[0].text, '150');
  assert.equal(new Set(lines.map(l => l.key)).size, 100);
  assert.deepEqual(recentChat(lines, 249_000).map(l => l.text), ['244', '245', '246', '247', '248', '249']);
  assert.deepEqual(recentChat(lines, 257_500).map(l => l.text), ['248', '249']);
  assert.deepEqual(recentChat(lines, 259_000), []);
});

test('Enter opens the chat from the map and clicked buttons but not from other text fields', () => {
  const target = tag => ({ matches: selector => tag === 'text' && selector.startsWith('input') });
  const press = (patch = {}) => chatHotkey({ key: 'Enter', target: target('button'), ...patch });
  assert.ok(press());
  assert.ok(!press({ target: target('text') }));
  for (const patch of [{ key: 'q' }, { repeat: true }, { ctrlKey: true }, { altKey: true }, { isComposing: true }, { defaultPrevented: true }])
    assert.ok(!press(patch), JSON.stringify(patch));
});
