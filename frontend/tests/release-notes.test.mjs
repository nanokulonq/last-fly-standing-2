import assert from 'node:assert/strict';
import { test } from 'node:test';
import { releaseNotes } from '../src/releaseNotes.mjs';

test('release history has a latest patch and unique versions in descending order', () => {
  assert.ok(releaseNotes.length > 0);
  const order = new Intl.Collator('en', { numeric: true });
  for (const [index, { version, changes }] of releaseNotes.entries()) {
    assert.match(version, /^\d+\.\d+\.\d+$/);
    if (index > 0) assert.ok(order.compare(releaseNotes[index - 1].version, version) > 0, version);
    assert.ok(changes.length > 0, version);
    for (const change of changes) assert.match(change, /\p{Script=Cyrillic}/u, version);
  }
});
