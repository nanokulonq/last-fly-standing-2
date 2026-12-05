import { t } from './i18n.mjs';
import { useState } from 'react';
import { FlyArt } from './Art';
import { BossCombatOptions } from './BossCombatSettings';
import { ClassBalanceOptions, defaultClassSettings } from './ClassBalanceSettings';
import { useGame } from './store';
import { SettingsFields } from './SettingsFields';

const settingsGroups = [
  { group: 'player', label: 'Players', icon: <FlyArt/> },
  { group: 'classes', label: 'Classes', icon: <span>Q / E</span> },
  { group: 'combat', label: 'Boss combat', icon: <span>✦</span> },
  { group: 'boss', label: 'Timur', icon: <img src="/assets/timur/character_idle.svg" alt=""/> },
  { group: 'kirill', label: 'Kirill Zhukov', icon: <img src="/assets/kirill/character_idle.svg" alt=""/> },
  { group: 'bruno', label: 'Bruno', icon: <img src="/assets/bruno_blue_gem.svg" alt=""/> },
  { group: 'vlad', label: 'Vlad Levchik', icon: <img src="/assets/vlad/character.svg" alt=""/> },
  { group: 'mentor', label: 'IT Mentor', icon: <img src="/assets/mentor/character.svg" alt=""/> },
  { group: 'rain', label: 'Arrow rain', icon: <img src="/assets/flypaper.svg" alt=""/> },
  { group: 'pickup', label: 'Drops', icon: <img src="/assets/pickups/heart.svg" alt=""/> },
];

export function GameSettings() {
  const [category, setCategory] = useState('player');
  const room = useGame(s => s.room)!, canEditSettings = useGame(s => s.canEditSettings);
  const disabled = !canEditSettings || room.state === 'PLAYING';
  const active = settingsGroups.find(group => group.group === category)!;
  return <div className="game-settings">
    <nav className="settings-nav" aria-label={t("Settings categories")}>{settingsGroups.map(({ group, label, icon }) =>
      <button key={group} type="button" aria-pressed={category === group} onClick={() => setCategory(group)}>
        <span className="tiny-icon" aria-hidden="true">{icon}</span>{t(label)}
      </button>)}</nav>
    <div className="settings-content">
      <div className="settings-content-heading"><h2>{t(active.label)}</h2><span className="badge">{disabled ? t("VIEW ONLY") : t("ADMIN CONTROLS")}</span></div>
      <p className="settings-help">{!canEditSettings ? t("Only admins can change match settings before a match.") : room.state === 'PLAYING' ? t("Settings are locked during a match.") : t("Changes save when you leave a field or press Enter. These settings apply to the whole room.")}</p>
      <div hidden={category !== 'classes'}><ClassBalanceOptions values={room.settings.classes ?? defaultClassSettings} disabled={disabled}/></div>
      <div hidden={category !== 'combat'}><BossCombatOptions values={room.settings} disabled={disabled}/></div>
      {settingsGroups.filter(({group}) => group !== 'classes' && group !== 'combat').map(({group, label}) =>
        <div key={group} hidden={category !== group} aria-label={t(label)}>
          <SettingsFields category={group} values={room.settings} disabled={disabled}/>
        </div>)}
    </div>
  </div>;
}
