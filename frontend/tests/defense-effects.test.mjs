import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';
import { Graphics } from 'pixi.js';
import ts from 'typescript';

const source = await readFile(new URL('../src/DefenseEffects.ts', import.meta.url), 'utf8');
const { outputText } = ts.transpileModule(source, {
  compilerOptions: { module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2022 },
});
const { comboShot } = await import('data:text/javascript,' + encodeURIComponent(outputText));

test('Ice Tide crescents stay near the projectile after a distant stroke on the same layer', () => {
  const layer = new Graphics();
  layer.moveTo(20, 30).lineTo(30, 40).stroke({ width: 4 });
  comboShot(layer, 'TIDE', { x: 1200, y: 800 }, { x: 1400, y: 800 }, .4);
  const crescents = layer.context.instructions.slice(1);
  assert.equal(crescents.length, 3);
  for (const { data } of crescents) {
    const { minX, maxX, minY, maxY } = data.path.bounds;
    assert.ok(minX > 1200 && maxX < 1400 && minY > 770 && maxY < 830);
  }
  layer.destroy();
});
