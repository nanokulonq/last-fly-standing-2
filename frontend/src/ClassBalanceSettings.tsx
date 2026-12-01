import { defaultSettings, type ClassSettings } from './generated/settings.mjs';
import { SettingsFields } from './SettingsFields';
export type { ClassSettings } from './generated/settings.mjs';
export const defaultClassSettings = defaultSettings.classes;

export function ClassBalanceOptions({ values, disabled }: { values: ClassSettings; disabled: boolean }) {
  return <div className="class-balance">
    <p className="settings-help">Weapon multipliers apply to the shared projectile damage. Companion damage multiplies the owner's weapon; On Target! multiplies companion damage again. Volt discharge damage applies to both the passive and Blink. A reactive discharge costs charges; Blink does not. Growth requires no damage taken.</p>
    <SettingsFields category="classes" values={{ classes: values }} disabled={disabled}/>
  </div>;
}
