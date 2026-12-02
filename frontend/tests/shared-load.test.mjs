import { test } from 'node:test';
import assert from 'node:assert/strict';
import { sharedLoad } from '../src/sharedLoad.mjs';

test('preload and arena share pending work and retain the successful resource', async () => {
  let finish, calls = 0;
  const resource = {};
  const load = sharedLoad(() => {
    calls++;
    return new Promise(resolve => { finish = resolve; });
  });
  const preload = load(), arena = load();
  assert.equal(preload, arena);
  await Promise.resolve();
  assert.equal(calls, 1);
  finish(resource);
  assert.equal(await arena, resource);
  assert.equal(load(), preload);
  assert.equal(await load(), resource);
  assert.equal(calls, 1);
});

test('a failed preload can retry without reloading successful sibling resources', async () => {
  let stableCalls = 0, flakyCalls = 0;
  const stable = sharedLoad(async () => { stableCalls++; return {}; });
  const flaky = sharedLoad(async () => {
    if (++flakyCalls === 1) throw new Error('Temporary asset failure');
    return {};
  });
  const graphics = sharedLoad(() => Promise.all([stable(), flaky()]));
  const preload = graphics();
  assert.equal(graphics(), preload);
  await assert.rejects(preload, /Temporary asset failure/);
  const retry = graphics();
  assert.notEqual(retry, preload);
  assert.equal(graphics(), retry);
  const resources = await retry;
  assert.equal(await graphics(), resources);
  assert.equal(resources[0], await stable());
  assert.equal(stableCalls, 1);
  assert.equal(flakyCalls, 2);
});

test('synchronous loader errors reject the shared promise and permit retry', async () => {
  let attempts = 0;
  const load = sharedLoad(() => {
    if (++attempts === 1) throw new Error('Decode failed');
    return Promise.resolve('decoded');
  });
  await assert.rejects(load(), /Decode failed/);
  assert.equal(await load(), 'decoded');
  assert.equal(attempts, 2);
});
