import { useState } from 'react';
import { send, useGame, type Settings } from './store';

export type BossDamageSettings = Record<'kick' | 'laser' | 'book' | 'contact' | 'question' | 'keyboard' | 'coconut', number>;
export type WaveScalingSettings = Record<'timurHp' | 'kirillHp' | 'brunoHp' | 'tongue' | 'kick' | 'rain' | 'turnstile' | keyof BossDamageSettings, number>;
type BaseKey = 'bossHp' | 'kirillHp' | 'brunoHp' | 'tongueDamage' | 'rainDamage' | 'turnstileDamage';
type Stat = { label: string; growth: keyof WaveScalingSettings; base: BaseKey | keyof BossDamageSettings; health?: boolean; nested?: boolean };
const groups: { name: string; stats: Stat[] }[] = [
  { name: 'Timur', stats: [
    { label: 'Timur HP', growth: 'timurHp', base: 'bossHp', health: true },
    { label: 'Tongue', growth: 'tongue', base: 'tongueDamage' },
    { label: 'Kick', growth: 'kick', base: 'kick', nested: true },
    { label: 'Sticky tapes', growth: 'rain', base: 'rainDamage' },
    { label: 'Turnstiles', growth: 'turnstile', base: 'turnstileDamage' },
  ] },
  { name: 'Bruno · part of Timur', stats: [
    { label: 'Bruno HP', growth: 'brunoHp', base: 'brunoHp', health: true },
    { label: 'Lasers', growth: 'laser', base: 'laser', nested: true },
  ] },
  { name: 'Kirill Zhukov', stats: [
    { label: 'Kirill HP', growth: 'kirillHp', base: 'kirillHp', health: true },
    { label: 'Book', growth: 'book', base: 'book', nested: true },
    { label: 'Body contact', growth: 'contact', base: 'contact', nested: true },
    { label: 'Reflected questions', growth: 'question', base: 'question', nested: true },
    { label: 'Keyboards', growth: 'keyboard', base: 'keyboard', nested: true },
    { label: 'Coconut blast', growth: 'coconut', base: 'coconut', nested: true },
  ] },
];
const defaults: BossDamageSettings = { kick: 1, laser: 1, book: 2, contact: 1, question: 1, keyboard: 2, coconut: 4 };

export function BossCombatOptions({ values, disabled }: { values: Settings; disabled: boolean }) {
  const [draft, setDraft] = useState<Record<string, string>>({});
  function commit(stat: Stat, growth: boolean, text: string) {
    const value = Number(text), min = growth || !stat.health ? 0 : 1;
    const max = growth ? 1000 : stat.health ? 10_000_000 : 100_000;
    const key = `${stat.growth}.${growth ? 'growth' : 'base'}`;
    setDraft(current => { const next = { ...current }; delete next[key]; return next; });
    if (!text || !Number.isFinite(value) || value < min || value > max) {
      useGame.setState({ error: `${stat.label} must be between ${min} and ${max}.` });
      return;
    }
    send({ type: 'settings', settings: growth ? { scaling: { [stat.growth]: value } }
      : stat.nested ? { damage: { [stat.base]: value } } : { [stat.base]: value } });
  }
  return <details className="kirill-settings combat-settings">
    <summary>Boss HP, damage & wave growth</summary>
    <p>Base values apply to wave 1. Growth compounds every wave: 100 → 110 → 121 at 10%. Set growth to 0% to keep a value constant.</p>
    {groups.map(group => <section key={group.name}>
      <h3>{group.name}</h3>
      {group.stats.map(stat => <div className="combat-stat" key={stat.growth}>
        <strong>{stat.label}</strong>
        {[false, true].map(growth => {
          const key = `${stat.growth}.${growth ? 'growth' : 'base'}`;
          const value = growth ? values.scaling?.[stat.growth] ?? 10
            : stat.nested ? values.damage?.[stat.base as keyof BossDamageSettings] ?? defaults[stat.base as keyof BossDamageSettings]
              : values[stat.base as BaseKey];
          return <label key={key}>
            <span>{growth ? 'Growth / wave' : stat.health ? 'Base HP' : 'Base damage'}</span>
            <span className="number-wrap"><input type="number" aria-label={`${stat.label} ${growth ? 'growth per wave' : 'base'}`}
              min={growth || !stat.health ? 0 : 1} max={growth ? 1000 : stat.health ? 10_000_000 : 100_000} step="0.1"
              disabled={disabled} value={draft[key] ?? value}
              onChange={event => setDraft(current => ({ ...current, [key]: event.target.value }))}
              onBlur={event => commit(stat, growth, event.target.value)} onKeyDown={event => { if (event.key === 'Enter') event.currentTarget.blur(); }}/>
              <small>{growth ? '%' : 'HP'}</small></span>
          </label>;
        })}
      </div>)}
    </section>)}
  </details>;
}
