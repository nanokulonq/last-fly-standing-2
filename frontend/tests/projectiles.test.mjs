import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ProjectileStyle, classProjectileStyle, isProjectileStyle, projectileDefinition, projectilePool, isContinuousImpact } from '../src/projectiles.mjs';

test('stable projectile definitions select effects, power and compatible sprite pools explicitly', () => {
  assert.deepEqual(ProjectileStyle, { ace: 0, queen: 1, ice: 2, volt: 3, empoweredVolt: 4, slime: 5, snow: 6, spore: 7, freezingRay: 8, arc: 9, guidedAce: 10, tracer: 11, fanTracer: 12, tracerBurst: 13, aceEcho: 14, aceDisc: 15 });
  for (const [style, effect, pool, empowered] of [[0, 'energy', 0, false], [1, 'energy', 0, false],
    [2, 'ice', 2, false], [3, 'volt', 3, false], [4, 'volt', 3, true], [5, 'slime', 4, false], [6, 'ice', 5, false], [7, 'slime', 6, false], [8, 'ice', 2, false], [9, 'volt', 3, false],
    [10, 'energy', 7, false], [11, 'energy', 7, true], [12, 'energy', 7, false], [13, 'energy', 7, false], [14, 'energy', 8, false], [15, 'energy', 0, false]]) {
    assert.ok(isProjectileStyle(style));
    assert.deepEqual(projectileDefinition(style), { effect, pool, empowered });
    assert.equal(projectilePool(0, style), pool); assert.equal(projectilePool(1, style), 1);
    assert.ok(Object.isFrozen(projectileDefinition(style)));
  }
});

test('continuous ray and parasite impacts use skill IDs without suppressing projectile hits or Deep Freeze', () => {
  for (const kind of [ProjectileStyle.slime, ProjectileStyle.spore, ProjectileStyle.freezingRay, ProjectileStyle.arc, ProjectileStyle.aceDisc]) {
    assert.ok(isContinuousImpact({ id: -7, kind }));
    assert.equal(isContinuousImpact({ id: 7, kind }), false);
  }
  for (const kind of [ProjectileStyle.ace, ProjectileStyle.ice, ProjectileStyle.volt, ProjectileStyle.tracerBurst]) assert.equal(isContinuousImpact({ id: -7, kind }), false);
});

test('a fifth class ID cannot turn into empowered Volt through class order or numeric ranges', () => {
  const fifthClass = { id: 4, projectile: ProjectileStyle.slime };
  assert.equal(classProjectileStyle(fifthClass.id), fifthClass.projectile);
  assert.equal(projectileDefinition(classProjectileStyle(fifthClass.id)).effect, 'slime');
  assert.equal(projectileDefinition(classProjectileStyle(fifthClass.id)).empowered, false);
  assert.equal(projectileDefinition(ProjectileStyle.empoweredVolt).empowered, true);
  for (const id of [-1, 16, 42, NaN, 3.5]) {
    assert.equal(isProjectileStyle(id), false); assert.throws(() => projectileDefinition(id), /style/);
  }
});
