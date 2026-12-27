import { beforeEach, test } from 'node:test';
import assert from 'node:assert/strict';
import { readFile, readdir } from 'node:fs/promises';
import ts from 'typescript';
import ru from '../src/locales/ru.mjs';
import { applyDocumentLanguage, errorText, getLanguage, LANGUAGE_KEY, setLanguage, subscribeLanguage, t } from '../src/i18n.mjs';
import { settingsFields, settingsConstraints } from '../src/generated/settings.mjs';

beforeEach(() => setLanguage('ru'));

test('switches immediately, notifies once and preserves user values during interpolation', () => {
  let updates = 0;
  const unsubscribe = subscribeLanguage(() => updates++);
  assert.equal(t('Create a room'), 'Создать комнату');
  assert.equal(t`Selected by ${'Timur {0} <script>'}`, 'Выбрал: Timur {0} <script>');
  setLanguage('en');
  assert.equal(getLanguage(), 'en');
  assert.equal(t`Join room ${'ABCD'}`, 'Join room ABCD');
  setLanguage('en');
  setLanguage('invalid');
  assert.equal(updates, 1);
  unsubscribe();
  setLanguage('ru');
  assert.equal(updates, 1);
  assert.equal(t('Future content'), 'Future content');
  assert.equal(t('constructor'), 'constructor');
  assert.equal(t('__proto__'), '__proto__');
});

test('uses saved language, defaults to Russian and tolerates unavailable storage', async () => {
  const previous = Object.getOwnPropertyDescriptor(globalThis, 'localStorage');
  try {
    let saved = 'en';
    Object.defineProperty(globalThis, 'localStorage', { configurable: true, value: {
      getItem: key => key === LANGUAGE_KEY ? saved : null,
      setItem: (key, value) => { assert.equal(key, LANGUAGE_KEY); saved = value; },
    } });
    const restored = await import('../src/i18n.mjs?saved');
    assert.equal(restored.getLanguage(), 'en');
    restored.setLanguage('ru');
    assert.equal(saved, 'ru');
    saved = 'unsupported';
    assert.equal((await import('../src/i18n.mjs?default')).getLanguage(), 'ru');
    Object.defineProperty(globalThis, 'localStorage', { configurable: true, get() { throw new Error('Storage denied'); } });
    const denied = await import('../src/i18n.mjs?denied');
    assert.equal(denied.getLanguage(), 'ru');
    denied.setLanguage('en');
    assert.equal(denied.getLanguage(), 'en');
  } finally {
    if (previous) Object.defineProperty(globalThis, 'localStorage', previous);
    else delete globalThis.localStorage;
  }
});

test('document language and description follow the selection', () => {
  const previous = globalThis.document;
  let description;
  globalThis.document = { documentElement: { lang: '' }, querySelector: () => ({ setAttribute: (_, value) => { description = value; } }) };
  try {
    applyDocumentLanguage();
    assert.equal(document.documentElement.lang, 'ru');
    assert.match(description, /Совместная/);
    setLanguage('en');
    assert.equal(document.documentElement.lang, 'en');
    assert.equal(description, 'Classic boss battles for 1–10 players or Tower Defense for 1–12 players.');
  } finally {
    if (previous === undefined) delete globalThis.document;
    else globalThis.document = previous;
  }
});

test('localizes network and validation errors at display time', () => {
  assert.equal(errorText('Room not found. Check your invite link.'), 'Комната не найдена. Проверьте ссылку-приглашение.');
  assert.equal(errorText('Max health must be between 1 and 100.'), 'Максимальное здоровье: введите число от 1 до 100.');
  assert.match(errorText('Companion limit must be a whole number between 1 and 12.'), /Предел спутников: введите целое число от 1 до 12/);
  assert.match(errorText('CRYO is already selected by the maximum number of players.'), /Криомуха/);
  assert.equal(errorText('Discharge cost cannot exceed maximum charges.'), ru['Discharge cost cannot exceed maximum charges.']);
  assert.equal(errorText('Unknown settings field or invalid object: classes.noSuchField'), 'Неизвестное поле настроек или некорректный объект: classes.noSuchField');
  assert.equal(errorText('Unexpected server detail'), ru['Invalid message or settings.']);
  setLanguage('en');
  assert.equal(errorText('Room not found. Check your invite link.'), 'Room not found. Check your invite link.');
});

test('catalog covers UI templates, content descriptors, drops and every server upgrade', async () => {
  const keys = new Set();
  for (const name of await readdir(new URL('../src/', import.meta.url))) {
    if (!/\.(tsx?|mjs)$/.test(name) || name.endsWith('.d.mts')) continue;
    const source = await readFile(new URL(`../src/${name}`, import.meta.url), 'utf8');
    const tree = ts.createSourceFile(name, source, ts.ScriptTarget.Latest, true);
    function visit(node) {
      if (ts.isCallExpression(node) && ['t', 'translate'].includes(node.expression.getText(tree)) && ts.isStringLiteral(node.arguments[0])) keys.add(node.arguments[0].text);
      if (ts.isTaggedTemplateExpression(node) && ['t', 'translate'].includes(node.tag.getText(tree))) {
        const template = node.template;
        keys.add(ts.isNoSubstitutionTemplateLiteral(template) ? template.text : template.head.text + template.templateSpans.map((span, i) => `{${i}}${span.literal.text}`).join(''));
      }
      if (name === 'Pickups.tsx' && ts.isPropertyAssignment(node) && ['name', 'description'].includes(node.name.getText(tree)) && ts.isStringLiteral(node.initializer)) keys.add(node.initializer.text);
      if (name === 'Classes.tsx' && ts.isPropertyAssignment(node) && ['name', 'role', 'passive'].includes(node.name.getText(tree)) && ts.isStringLiteral(node.initializer)) keys.add(node.initializer.text);
      if (name === 'defense.ts' && ts.isPropertyAssignment(node) && ['name', 'label', 'skill'].includes(node.name.getText(tree)) && ts.isStringLiteral(node.initializer)) keys.add(node.initializer.text);
      if (name === 'GameSettings.tsx' && ts.isPropertyAssignment(node) && node.name.getText(tree) === 'label' && ts.isStringLiteral(node.initializer)) keys.add(node.initializer.text);
      ts.forEachChild(node, visit);
    }
    visit(tree);
  }
  for (const field of settingsFields.filter(field => !field.fixed)) for (const property of ['label', 'unit', 'section', 'stat']) if (field[property]) keys.add(field[property]);
  for (const constraint of settingsConstraints) keys.add(constraint.message);
  const defense = await readFile(new URL('../../backend/src/main/java/game/DefenseContent.java', import.meta.url), 'utf8');
  for (const match of defense.matchAll(/basic\(Element\.\w+, "([^"]+)"/g)) keys.add(match[1]);
  const enemyLabels = defense.split('enum EnemyType')[1].split('return new Enemy')[0];
  for (const [, name] of enemyLabels.matchAll(/\w+\("([^"]+)"\)/g)) {
    for (const label of [name, `AI ${name}`, `Frostbitten ${name}`, `Hot ${name}`, `${name} the Diver`]) keys.add(label);
  }
  const upgrades = (await readFile(new URL('../../backend/src/main/java/game/Upgrades.java', import.meta.url), 'utf8')).split('final String owner')[0];
  for (const match of upgrades.matchAll(/\w+\((?:null|"[A-Z]+"), "([^"]+)", "([^"]+)", "([^"]+)"\)/g)) for (const key of match.slice(1)) keys.add(key);
  assert.deepEqual([...keys].filter(key => key && !Object.hasOwn(ru, key)), []);
  for (const [source, translated] of Object.entries(ru)) {
    assert.ok(translated.trim(), source);
    const placeholders = value => (value.match(/\{\d+\}/g) ?? []).sort();
    assert.deepEqual(placeholders(translated), placeholders(source), source);
  }
});
