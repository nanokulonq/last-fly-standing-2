import { t } from './i18n.mjs';
import { useState } from 'react';
import { settingsFields, type Settings, type SettingsField } from './generated/settings.mjs';
import { settingError, settingPatch, settingValue } from './settingsValues.mjs';
import { send, useGame } from './store';

/** All repeated controls consume the same generated descriptors as server validation. */
export function SettingsFields({ category, values, disabled }: { category: string; values: Partial<Settings>; disabled: boolean }) {
  const [draft, setDraft] = useState<Record<string, string>>({});
  const fields = settingsFields.filter(field => field.category === category && !field.fixed);
  const sections = [...new Set(fields.map(field => field.section))];
  function commit(field: SettingsField, text: string) {
    setDraft(current => { const next = { ...current }; delete next[field.path]; return next; });
    if (disabled) return;
    const error = settingError(field, text, values);
    if (error) { useGame.setState({ error }); return; }
    const value = Number(text);
    if (value !== settingValue(values, field.path)) send({ type: 'settings', settings: settingPatch(field.path, value) });
  }
  function input(field: SettingsField) {
    return <label className={category === 'combat' ? undefined : 'setting'} key={field.path}><span>{t(field.label ?? "")}</span><span className="number-wrap">
      <input type="number" aria-label={`${t(field.stat ?? field.section ?? "")} ${t(field.label ?? "")}`} min={field.min} max={field.max} step={field.step}
        disabled={disabled} value={draft[field.path] ?? settingValue(values, field.path)}
        onChange={event => setDraft(current => ({ ...current, [field.path]: event.target.value }))}
        onBlur={event => commit(field, event.target.value)} onKeyDown={event => { if (event.key === 'Enter') event.currentTarget.blur(); }}/>
      <small>{t(field.unit ?? "")}</small></span></label>;
  }
  return <>{sections.map(section => {
    const members = fields.filter(field => field.section === section);
    return <section className="settings-card" key={section}><h3>{t(section ?? "")}</h3>
      {category === 'combat' ? [...new Set(members.map(field => field.stat))].map(stat =>
        <div className="combat-stat" key={stat}><strong>{t(stat ?? "")}</strong>{members.filter(field => field.stat === stat).map(input)}</div>) : members.map(input)}
    </section>;
  })}</>;
}
