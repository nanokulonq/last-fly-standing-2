import { useState } from 'react';
import { send, useGame } from './store';

export const defaultClassSettings = {
  aceDamageMultiplier: 1, aceQCooldown: 12, aceECooldown: 20, aceMaxStacks: 10, aceStackDamagePercent: 4, aceOverloadRate: 3,
  queenDamageMultiplier: 1, queenQCooldown: 12, queenECooldown: 40, queenMaxBrood: 3, queenSpawnInterval: 3,
  queenCompanionDamageMultiplier: .5, queenFocusDamageMultiplier: 2, queenShieldCharges: 3,
  voltDamageMultiplier: 1, voltMaxCharges: 10, voltDashCharges: 1, voltDischargeCost: 2,
  voltDischargeRadius: 200, voltDischargeStunDuration: 1, voltDischargeDamage: 0,
  voltChargedDamageMultiplier: 2, voltChargedFireRate: 2, voltQCooldown: 6, voltECooldown: 60,
  voltEDuration: 10, voltOvervoltageQCooldown: 2,
  cryoDamageMultiplier: 1, cryoQCooldown: 12, cryoECooldown: 25, cryoMaxStacks: 10, cryoFreezeDamagePercent: 1,
};
export type ClassSettings = typeof defaultClassSettings;
type Field = { key: keyof ClassSettings; label: string; unit: string; min: number; max: number; step?: number };
const damage = { unit: '×', min: 0, max: 100, step: .1 };
const cooldown = { unit: 'sec', min: .1, max: 600, step: .1 };
const stacks = { unit: 'stacks', min: 1, max: 30, step: 1 };
const groups: { name: string; fields: Field[] }[] = [
  { name: 'Volt', fields: [
    { key: 'voltDamageMultiplier', label: 'Weapon damage', ...damage },
    { key: 'voltMaxCharges', label: 'Capacitor charge limit', ...stacks, unit: 'charges' },
    { key: 'voltDashCharges', label: 'Charges per dash', ...stacks, unit: 'charges' },
    { key: 'voltDischargeCost', label: 'Reactive discharge cost', ...stacks, unit: 'charges' },
    { key: 'voltDischargeRadius', label: 'Discharge radius · passive / Blink', unit: 'units', min: 0, max: 1000, step: .1 },
    { key: 'voltDischargeStunDuration', label: 'Discharge stun · passive / Blink', unit: 'sec', min: 0, max: 30, step: .1 },
    { key: 'voltDischargeDamage', label: 'Discharge damage · passive / Blink', unit: 'HP', min: 0, max: 10000, step: .1 },
    { key: 'voltChargedDamageMultiplier', label: 'Full-charge weapon damage', ...damage },
    { key: 'voltChargedFireRate', label: 'Full-charge fire rate', unit: '×', min: 1, max: 20, step: .1 },
    { key: 'voltQCooldown', label: 'Q · Blink cooldown', ...cooldown },
    { key: 'voltOvervoltageQCooldown', label: 'E · Blink cooldown while active', ...cooldown },
    { key: 'voltEDuration', label: 'E · Overvoltage duration', ...cooldown },
    { key: 'voltECooldown', label: 'E · Overvoltage cooldown', ...cooldown },
  ] },
  { name: 'Ace Fly', fields: [
    { key: 'aceDamageMultiplier', label: 'Weapon damage', ...damage },
    { key: 'aceMaxStacks', label: 'Inertia stack limit', ...stacks },
    { key: 'aceStackDamagePercent', label: 'Damage per Inertia stack', unit: '%', min: 0, max: 100, step: .1 },
    { key: 'aceQCooldown', label: 'Q · Afterburner cooldown', ...cooldown },
    { key: 'aceECooldown', label: 'E · Overload cooldown', ...cooldown },
    { key: 'aceOverloadRate', label: 'E · Overload fire rate', unit: '×', min: 1, max: 20, step: .1 },
  ] },
  { name: 'Broodmother', fields: [
    { key: 'queenDamageMultiplier', label: 'Weapon damage', ...damage },
    { key: 'queenMaxBrood', label: 'Companion limit', unit: 'units', min: 1, max: 12, step: 1 },
    { key: 'queenSpawnInterval', label: 'Companion growth interval', ...cooldown },
    { key: 'queenCompanionDamageMultiplier', label: 'Companion damage', ...damage },
    { key: 'queenFocusDamageMultiplier', label: 'Q · On Target! damage', ...damage },
    { key: 'queenQCooldown', label: 'Q · On Target! cooldown', ...cooldown },
    { key: 'queenShieldCharges', label: 'E · Charges per companion', unit: 'charges', min: 1, max: 10, step: 1 },
    { key: 'queenECooldown', label: 'E · Defensive Swarm cooldown', ...cooldown },
  ] },
  { name: 'Cryofly', fields: [
    { key: 'cryoDamageMultiplier', label: 'Weapon damage', ...damage },
    { key: 'cryoMaxStacks', label: 'Frost stack limit', ...stacks },
    { key: 'cryoQCooldown', label: 'Q · Icy Mist cooldown', ...cooldown },
    { key: 'cryoFreezeDamagePercent', label: 'E · Damage per Frost stack', unit: '% max HP', min: 0, max: 100, step: .1 },
    { key: 'cryoECooldown', label: 'E · Deep Freeze cooldown', ...cooldown },
  ] },
];

export function ClassBalanceOptions({ values, disabled }: { values: ClassSettings; disabled: boolean }) {
  const [draft, setDraft] = useState<Partial<Record<keyof ClassSettings, string>>>({});
  function commit(field: Field, text: string) {
    setDraft(current => { const next = { ...current }; delete next[field.key]; return next; });
    const value = Number(text);
    if (!text.trim() || !Number.isFinite(value) || value < field.min || value > field.max || field.step === 1 && !Number.isInteger(value)) {
      useGame.setState({ error: `${field.label} must be ${field.step === 1 ? 'a whole number ' : ''}between ${field.min} and ${field.max}.` }); return;
    }
    if (value !== values[field.key]) send({ type: 'settings', settings: { classes: { [field.key]: value } } });
  }
  return <div className="class-balance">
    <p className="settings-help">Weapon multipliers apply to the shared projectile damage. Companion damage multiplies the owner's weapon; On Target! multiplies companion damage again. Volt discharge damage applies to both the passive and Blink. A reactive discharge costs charges; Blink does not. Growth requires no damage taken.</p>
    {groups.map(group => <section className="settings-card" key={group.name}><h3>{group.name}</h3>
      {group.fields.map(field => <label className="setting" key={field.key}><span>{field.label}</span><span className="number-wrap">
        <input type="number" aria-label={`${group.name} ${field.label}`} min={field.min} max={field.max} step={field.step}
          disabled={disabled} value={draft[field.key] ?? values[field.key]}
          onChange={event => setDraft(current => ({ ...current, [field.key]: event.target.value }))}
          onBlur={event => commit(field, event.target.value)} onKeyDown={event => { if (event.key === 'Enter') event.currentTarget.blur(); }}/>
        <small>{field.unit}</small></span></label>)}
    </section>)}
  </div>;
}
