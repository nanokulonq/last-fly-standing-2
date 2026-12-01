import { useState } from 'react';
import { FlyArt } from './Art';
import { BossCombatOptions } from './BossCombatSettings';
import { ClassBalanceOptions, defaultClassSettings } from './ClassBalanceSettings';
import { send, useGame, type Settings } from './store';

const settingsGroups = [
  { group: 'player', label: 'Players', icon: <FlyArt/> },
  { group: 'classes', label: 'Classes', icon: <span>Q / E</span> },
  { group: 'combat', label: 'Boss combat', icon: <span>✦</span> },
  { group: 'boss', label: 'Timur / Kirill', icon: <img src="/assets/timur/character_idle.svg" alt=""/> },
  { group: 'bruno', label: 'Bruno', icon: <img src="/assets/bruno_blue_gem.svg" alt=""/> },
  { group: 'rain', label: 'Arrow rain', icon: <img src="/assets/flypaper.svg" alt=""/> },
  { group: 'pickup', label: 'Drops', icon: <img src="/assets/pickups/heart.svg" alt=""/> },
];

type NumericSetting = Exclude<keyof Settings, 'kirill' | 'damage' | 'scaling' | 'classes'>;
const fields: { key: NumericSetting; label: string; unit: string; min: number; max: number; step?: number }[] = [
  { key: 'pickupHeartInterval', label: 'Heart interval', unit: 'sec', min: .25, max: 600, step: .25 },
  { key: 'pickupUpgradeMinInterval', label: 'Upgrade min interval', unit: 'sec', min: .25, max: 600, step: .25 },
  { key: 'pickupUpgradeMaxInterval', label: 'Upgrade max interval', unit: 'sec', min: .25, max: 600, step: .25 },
  { key: 'pickupNukePercent', label: 'Nuke damage', unit: '% max HP', min: .1, max: 100, step: .1 },
  { key: 'playerHp', label: 'Max health', unit: 'HP', min: 1, max: 1000000, step: .1 },
  { key: 'playerDamage', label: 'Projectile damage', unit: 'HP', min: 1, max: 100000, step: .1 },
  { key: 'playerRate', label: 'Attack speed', unit: '/ sec', min: 1, max: 100 },
  { key: 'playerSpeed', label: 'Movement speed', unit: 'u / sec', min: 1, max: 1000 },
  { key: 'playerBulletSpeed', label: 'Projectile speed', unit: 'u / sec', min: 1, max: 3000 },
  { key: 'playerStamina', label: 'Max stamina', unit: 'SP', min: 1, max: 1000000 },
  { key: 'playerDashCost', label: 'Dash cost', unit: 'SP', min: 0, max: 1000000 },
  { key: 'playerStaminaRegen', label: 'Stamina regeneration', unit: 'SP / sec', min: 0, max: 100000, step: .1 },
  { key: 'playerDashSpeed', label: 'Dash speed', unit: 'u / sec', min: 1, max: 5000 },
  { key: 'bossSpeed', label: 'Movement speed', unit: 'u / sec', min: 0, max: 500 },
  { key: 'bossKickDistance', label: 'Kick distance', unit: 'u', min: 0, max: 1920 },
  { key: 'tongueCooldown', label: 'Tongue cooldown', unit: 'sec', min: 0, max: 60, step: .1 },
  { key: 'tongueExtendDuration', label: 'Lunge duration', unit: 'sec', min: .05, max: 2, step: .01 },
  { key: 'tongueChaseSpeed', label: 'Chase speed', unit: 'u / sec', min: 1, max: 5000 },
  { key: 'brunoLaserSpeed', label: 'Laser tracking speed', unit: 'u / sec', min: 1, max: 5000 },
  { key: 'rainStartInterval', label: 'Start interval', unit: 'sec', min: .04, max: 10, step: .01 },
  { key: 'rainEndInterval', label: 'Final interval', unit: 'sec', min: .04, max: 10, step: .01 },
  { key: 'rainStartSpeed', label: 'Start speed', unit: 'u / sec', min: 50, max: 3000 },
  { key: 'rainEndSpeed', label: 'Final speed', unit: 'u / sec', min: 50, max: 3000 },
  { key: 'rainRampDuration', label: 'Ramp duration', unit: 'sec', min: 0, max: 600 },
];
export function GameSettings() {
  const [category, setCategory] = useState('player');
  const room = useGame(s => s.room)!, id = useGame(s => s.id);
  const [draft, setDraft] = useState<Partial<Record<NumericSetting, string>>>({});
  function commit(key: NumericSetting, value: string) {
    setDraft(current => { const next = { ...current }; delete next[key]; return next; });
    const field = fields.find(f => f.key === key)!, n = Number(value);
    if (!value || !Number.isFinite(n) || n < field.min || n > field.max) {
      useGame.setState({ error: `${field.label} must be between ${field.min} and ${field.max}.` }); return;
    }
    const { kirill: _kirill, ...baseSettings } = room.settings;
    const next = { ...baseSettings, [key]: n };
    if (next.pickupUpgradeMinInterval > next.pickupUpgradeMaxInterval) {
      useGame.setState({ error: 'Upgrade minimum interval cannot exceed maximum interval.' }); return;
    }
    if (next.rainEndInterval > next.rainStartInterval || next.rainEndSpeed < next.rainStartSpeed) {
      useGame.setState({ error: 'Rain final interval must not exceed start interval; final speed must be at least start speed.' }); return;
    }
    if (n !== room.settings[key]) send({ type: 'settings', settings: { [key]: n } });
  }
  const disabled = id !== room.host || room.state === 'PLAYING';
  const active = settingsGroups.find(group => group.group === category)!;
  return <div className="game-settings">
    <nav className="settings-nav" aria-label="Settings categories">{settingsGroups.map(({ group, label, icon }) =>
      <button key={group} type="button" aria-pressed={category === group} onClick={() => setCategory(group)}>
        <span className="tiny-icon" aria-hidden="true">{icon}</span>{label}
      </button>)}</nav>
    <div className="settings-content">
      <div className="settings-content-heading"><h2>{active.label}</h2><span className="badge">{disabled ? 'VIEW ONLY' : 'HOST CONTROLS'}</span></div>
      <p className="settings-help">{disabled ? 'Only the host can change match settings before a match.' : 'Changes save when you leave a field or press Enter. These settings apply to the whole room.'}</p>
      <div hidden={category !== 'classes'}><ClassBalanceOptions values={room.settings.classes ?? defaultClassSettings} disabled={disabled}/></div>
      <div hidden={category !== 'combat'}><BossCombatOptions values={room.settings} disabled={disabled}/></div>
      {settingsGroups.filter(({group}) => group !== 'classes' && group !== 'combat').map(({group, label}) =>
        <section className="settings-card" key={group} hidden={category !== group} aria-label={label}>
          {fields.filter(f => f.key.startsWith(group) || group === 'boss' && f.key.startsWith('tongue')).map(f => <label className="setting" key={f.key}>
            <span>{f.label}</span><span className="number-wrap"><input type="number" aria-label={group + ' ' + f.label} value={draft[f.key] ?? room.settings[f.key]} min={f.min} max={f.max} step={f.step ?? 1} disabled={disabled} onChange={e => setDraft(current => ({ ...current, [f.key]: e.target.value }))} onBlur={e => commit(f.key, e.target.value)} onKeyDown={e => { if (e.key === 'Enter') e.currentTarget.blur(); }}/><small>{f.unit}</small></span>
          </label>)}
        </section>)}
    </div>
  </div>;
}
