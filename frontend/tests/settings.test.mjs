import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtemp, readFile, writeFile, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { pathToFileURL } from 'node:url';
import ts from 'typescript';
import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
import { compileSchema, generate, loadModules, root, run } from '../../scripts/generate-settings.mjs';
import { settingsFields, defaultSettings } from '../src/generated/settings.mjs';
import { createSettingsAccess, settingError } from '../src/settingsValues.mjs';

test('checked-in outputs match canonical modules and generation is deterministic', async () => {
  const schema = await run({ check: true });
  const compatibility = JSON.parse(await readFile(join(root, 'scripts/settings-compatibility.json'), 'utf8'));
  assert.deepEqual(generate(schema, compatibility), generate(compileSchema(await loadModules(join(root, 'content/settings'))), compatibility));
  assert.equal(settingsFields.some(f => f.path.includes('probe')), false);
  assert.equal(defaultSettings.classes.voltMaxCharges, 10);
});

test('schema rejects duplicates, invalid paths/defaults and broken coupled constraints', async () => {
  const modules = await loadModules(join(root, 'content/settings'));
  assert.throws(() => compileSchema([...modules, modules[0]]), /Duplicate/);
  const field = { ...modules.find(m => m.fields.length).fields[0] };
  for (const change of [{ path: 'classes.deep.field' }, { path: 'classes.missing', default: Infinity },
    { path: 'classes.missing', integer: true, default: 1.5 }, { path: 'classes.missing', label: '' }])
    assert.throws(() => compileSchema([...modules, { fields: [{ ...field, ...change }] }]), /Invalid|Missing/);
  assert.throws(() => compileSchema([...modules, { constraints: [{ left: 'missing', right: 'playerHp' }] }]), /Invalid/);
});

test('client validation distinguishes integer counts from decimal fields and uses merged relations', () => {
  const field = path => settingsFields.find(f => f.path === path);
  assert.match(settingError(field('classes.voltMaxCharges'), '2.5', defaultSettings), /whole number/);
  assert.match(settingError(field('classes.voltMaxCharges'), '1', defaultSettings), /Discharge cost/);
  assert.equal(settingError(field('playerRate'), '2.5', defaultSettings), null);
  assert.match(settingError(field('rainEndSpeed'), '100', defaultSettings), /Rain final speed/);
  for (const text of ['', ' ', 'NaN', 'Infinity']) assert.ok(settingError(field('playerHp'), text, defaultSettings));
});

test('test-only definition generates typed defaults, UI, patches and per-boss combat fields without production registrations', async () => {
  const destination = await mkdtemp(join(tmpdir(), 'lfs-settings-'));
  try {
    const schema = await run({ destination, fixture: join(root, 'backend/src/test/resources/settings/probe.json') });
    const directory = join(destination, 'frontend/src');
    const generated = await import(pathToFileURL(join(directory, 'generated/settings.mjs')).href);
    const access = createSettingsAccess(generated.defaultSettings, generated.settingsConstraints);
    const probe = schema.byPath.get('classes.probeLimit');
    assert.equal(access.settingValue({}, probe.path), 5);
    assert.deepEqual(access.settingPatch(probe.path, 8), { classes: { probeLimit: 8 } });
    assert.equal(access.settingError(probe, '8', {}), null);
    assert.match(access.settingError(probe, '1', {}), /Test cost/);
    assert.match(access.settingError(probe, '2.5', {}), /whole number/);
    const code = "import { defaultSettings, type Settings } from './generated/settings.mjs';\nconst s: Settings = defaultSettings;\nconst n: number = s.classes!.probeLimit + s.damage!.probeAttack + s.scaling!.probeAttack + s.probeHp;\n";
    const typeFile = join(directory, 'check.mts');
    await writeFile(typeFile, code);
    const program = ts.createProgram([typeFile], { noEmit: true, strict: true, skipLibCheck: true, types: [], module: ts.ModuleKind.NodeNext, moduleResolution: ts.ModuleResolutionKind.NodeNext, target: ts.ScriptTarget.ES2022 });
    assert.deepEqual(ts.getPreEmitDiagnostics(program).map(d => ts.flattenDiagnosticMessageText(d.messageText, '\n')), []);

    // Render the production component against fixture descriptors; only network/store effects are stubbed.
    let renderer = ts.transpileModule(await readFile(join(root, 'frontend/src/SettingsFields.tsx'), 'utf8'), {
      compilerOptions: { jsx: ts.JsxEmit.ReactJSX, module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2022 }
    }).outputText;
    renderer = renderer.replaceAll("'./store'", "'./store.mjs'");
    renderer = renderer.replaceAll("'./i18n.mjs'", JSON.stringify(pathToFileURL(join(root, 'frontend/src/i18n.mjs')).href));
    renderer = renderer.replace(/(['"])(react(?:\/jsx-runtime)?)\1/g, (_, q, name) => JSON.stringify(pathToFileURL(join(root, 'frontend/node_modules', name === 'react' ? 'react/index.js' : 'react/jsx-runtime.js')).href));
    await writeFile(join(directory, 'SettingsFields.mjs'), renderer);
    await writeFile(join(directory, 'settingsValues.mjs'), await readFile(join(root, 'frontend/src/settingsValues.mjs'), 'utf8'));
    await writeFile(join(directory, 'store.mjs'), 'export const send = () => {}; export const useGame = { setState() {} };');
    const { SettingsFields } = await import(pathToFileURL(join(directory, 'SettingsFields.mjs')).href);
    const markup = category => renderToStaticMarkup(createElement(SettingsFields, { category, values: generated.defaultSettings, disabled: true }));
    assert.match(markup('classes'), /Resource limit/);
    assert.match(markup('classes'), /min="1" max="9" step="1" disabled="" value="5"/);
    // Boss stats render in their module's own category as one HP and damage card.
    assert.match(markup('probe'), /class="settings-card combat-card"/);
    assert.match(markup('probe'), /Test boss HP/);
    assert.match(markup('probe'), /Test attack/);
    assert.doesNotMatch(markup('classes'), /Test boss HP|Test attack/);
    assert.doesNotMatch(markup('classes') + markup('probe'), /probeFixed/);
  } finally { await rm(destination, { recursive: true, force: true }); }
});
