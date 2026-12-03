import { t } from './i18n.mjs';
import { defaultSettings, type ClassSettings } from './generated/settings.mjs';
import { SettingsFields } from './SettingsFields';
export type { ClassSettings } from './generated/settings.mjs';
export const defaultClassSettings = defaultSettings.classes;

export function ClassBalanceOptions({ values, disabled }: { values: ClassSettings; disabled: boolean }) {
  return <div className="class-balance">
    <p className="settings-help">{t("Weapon multipliers apply to shared projectile damage. Companion damage multiplies the owner's weapon; On Target! multiplies it again. Volt discharge damage applies to the passive and Blink. Symbiote's Life Force uses other combatants' combined HP, including fallen allies; its mark amplifies all boss damage and Common Cause heals from actual damage. Growth requires no damage taken.")}</p>
    <SettingsFields category="classes" values={{ classes: values }} disabled={disabled}/>
  </div>;
}
