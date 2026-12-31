import assert from 'node:assert/strict';
import { test } from 'node:test';
import { setLanguage } from '../src/i18n.mjs';
import { formatStatistic, killDeathRatio, parseRoomCode, statisticValue } from '../src/statistics.mjs';

test('K/D uses one as the denominator for zero deaths and keeps fractional ratios', () => {
  assert.equal(killDeathRatio({ kills: 12, deaths: 0 }), 12);
  assert.equal(killDeathRatio({ kills: 12, deaths: 1 }), 12);
  assert.equal(killDeathRatio({ kills: 5, deaths: 2 }), 2.5);
  assert.equal(killDeathRatio({ kills: 0, deaths: 0 }), 0);
  assert.equal(statisticValue({ kills: 8, deaths: 3 }, 'kd'), 8 / 3);
});

test('large lifetime totals are localized, compact and available in full without scientific notation', () => {
  for (const language of ['ru', 'en']) {
    setLanguage(language);
    const compact = formatStatistic(1_234_567_890.1, 'damage');
    const full = formatStatistic(1_234_567_890.1, 'damage', false);
    assert.ok(compact.length < full.length);
    assert.ok(!full.includes('e+'));
    assert.match(full.replace(/[^0-9]/g, ''), /^12345678901$/);
    assert.equal(formatStatistic(12345, 'kills').replace(/[^0-9]/g, ''), '12345');
    assert.match(formatStatistic(5 / 2, 'kd'), language === 'ru' ? /2,50/ : /2\.50/);
    assert.equal(formatStatistic(0, 'damage'), '0');
    assert.match(formatStatistic(12.5, 'gold'), /^12[.,]5$/);
  }
});

test('room joining accepts codes and links but never navigates to a pasted origin', () => {
  assert.equal(parseRoomCode(' abc123 '), 'ABC123');
  assert.equal(parseRoomCode('https://game.example/?room=aBcDef'), 'ABCDEF');
  assert.equal(parseRoomCode('http://localhost:8090/?room=ABCDEF&anything=1'), 'ABCDEF');
  for (const input of ['', 'ABCDE', 'ABCDEFG', 'ABC DEF', 'https://game.example/', 'https://%', 'javascript:alert(1)']) assert.equal(parseRoomCode(input), null);
});
