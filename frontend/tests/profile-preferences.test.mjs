import assert from 'node:assert/strict';
import { test } from 'node:test';
import { cleanUsername, usernameLength, validUsername } from '../src/username.mjs';
import { loadVolume, saveVolume } from '../src/audioPreferences.mjs';

test('usernames accept printable Unicode and reject invisible or unsafe code points', () => {
  for (const name of ['Fly', 'Муха Кирилл', '飞蝇', '🪰 Fly', '👨\u200D👩\u200D👧', '<script>', 'a'.repeat(20), ' padded ']) assert.ok(validUsername(name), name);
  for (const name of ['x', '飞', 'a'.repeat(21), 'two  spaces', 'zero\u200Bwidth', 'nul\u0000x', '\u202Eevil', 'nbsp\u00A0x', '\uD800x', 'line\nbreak', 'private\uE000', '   '])
    assert.ok(!validUsername(name), JSON.stringify(name));
  assert.equal(cleanUsername('  e\u0301 '), 'é');
  assert.equal(usernameLength('🪰🪰'), 2);
});

test('volume preferences restore bounded values and survive storage failure', () => {
  const values = new Map();
  const storage = { getItem: key => values.get(key) ?? null, setItem: (key, value) => values.set(key, value) };
  assert.equal(loadVolume('music', 5, storage), 5);
  saveVolume('music', 0, storage);
  assert.equal(loadVolume('music', 5, storage), 0);
  saveVolume('music', 73, storage);
  assert.equal(loadVolume('music', 5, storage), 73);
  values.set('music', '250'); assert.equal(loadVolume('music', 5, storage), 100);
  values.set('music', 'loud'); assert.equal(loadVolume('music', 5, storage), 5);
  values.set('music', ''); assert.equal(loadVolume('music', 5, storage), 5);
  const broken = { getItem() { throw new Error('blocked'); }, setItem() { throw new Error('blocked'); } };
  assert.equal(loadVolume('music', 5, broken), 5);
  assert.doesNotThrow(() => saveVolume('music', 10, broken));
});
