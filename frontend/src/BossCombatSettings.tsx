import { t } from './i18n.mjs';
import { type Settings } from './generated/settings.mjs';
import { SettingsFields } from './SettingsFields';
export type { BossDamageSettings, WaveScalingSettings } from './generated/settings.mjs';

export function BossCombatOptions({ values, disabled }: { values: Settings; disabled: boolean }) {
  return <div className="combat-settings">
    <p>{t("Base values apply to wave 1. Growth compounds every wave: 100 → 110 → 121 at 10%. Set growth to 0% to keep a value constant.")}</p>
    <SettingsFields category="combat" values={values} disabled={disabled}/>
  </div>;
}
