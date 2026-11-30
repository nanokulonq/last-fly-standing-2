import { useEffect, useState } from 'react';
import { send, useGame } from './store';

export type KirillSettings = {
  preparationDuration: number; interviewDuration: number; transformationDuration: number;
  bookWindup: number; bookImpactDuration: number; bookRecovery: number; bookCooldown: number; stunDuration: number;
  bodyContactInterval: number; questionInterval: number; questionLifetime: number; embarrassmentDuration: number;
  coconutInterval: number; coconutCrackDuration: number; coconutPullDuration: number; laserCooldown: number;
  bodyRadiusX: number; bodyRadiusY: number; finalChaseRadius: number; bookTriggerRadius: number; bookSwingOffset: number; bookSwingRadius: number;
  bookCloseRadius: number; questionBossPadding: number; questionHitRadius: number; keyboardHitRadius: number;
  coconutRadius: number; coconutBlastRadius: number; coconutPullRadius: number; laserRange: number;
};

type Field = [key: keyof KirillSettings, label: string, min: number, max: number, unit: 's' | 'u'];
const groups: { label: string; fields: Field[] }[] = [
  { label: 'Phases and questions', fields: [
    ['preparationDuration', 'Preparation duration', .5, 600, 's'],
    ['interviewDuration', 'Interview duration', .5, 600, 's'],
    ['transformationDuration', 'Transformation duration', .1, 30, 's'],
    ['questionInterval', 'Question spawn interval', .05, 60, 's'],
    ['questionLifetime', 'Question flight lifetime', .25, 60, 's'],
    ['embarrassmentDuration', 'Embarrassment duration', .05, 10, 's'],
    ['questionBossPadding', 'Question contact padding', 0, 100, 'u'],
    ['questionHitRadius', 'Ricochet hit radius', 5, 150, 'u'],
    ['keyboardHitRadius', 'Keyboard hit radius', 5, 150, 'u'],
  ] },
  { label: 'Book and body', fields: [
    ['stunDuration', 'Stun duration', .05, 10, 's'],
    ['bookWindup', 'Book windup', .05, 10, 's'],
    ['bookImpactDuration', 'Book hit window', .05, 5, 's'],
    ['bookRecovery', 'Book recovery', .05, 10, 's'],
    ['bookCooldown', 'Book cooldown', 0, 60, 's'],
    ['bookTriggerRadius', 'Book trigger range', 10, 500, 'u'],
    ['bookSwingOffset', 'Book strike offset', 0, 400, 'u'],
    ['bookSwingRadius', 'Book strike radius', 10, 400, 'u'],
    ['bookCloseRadius', 'Close-range hit radius', 0, 300, 'u'],
    ['bodyRadiusX', 'Body horizontal radius', 10, 200, 'u'],
    ['bodyRadiusY', 'Body vertical radius', 10, 250, 'u'],
    ['bodyContactInterval', 'Contact damage interval', .05, 30, 's'],
    ['finalChaseRadius', 'Final pursuit distance', 0, 500, 'u'],
  ] },
  { label: 'Coconuts and laser', fields: [
    ['coconutInterval', 'Coconut spawn interval', .05, 60, 's'],
    ['coconutCrackDuration', 'Coconut cracking duration', .05, 30, 's'],
    ['coconutPullDuration', 'Mock interview pull duration', .05, 10, 's'],
    ['coconutRadius', 'Coconut hit radius', 10, 150, 'u'],
    ['coconutBlastRadius', 'LinkedIn blast radius', 10, 600, 'u'],
    ['coconutPullRadius', 'Mock interview pull radius', 10, 600, 'u'],
    ['laserCooldown', 'Electric laser cooldown', .05, 60, 's'],
    ['laserRange', 'Electric laser range', 50, 2500, 'u'],
  ] },
];

export function KirillOptions({ values, disabled }: { values: KirillSettings; disabled: boolean }) {
  const [draft, setDraft] = useState<Partial<Record<keyof KirillSettings, string>>>({});
  useEffect(() => setDraft({}), [values]);
  function commit([key, label, min, max]: Field, value: string) {
    const n = Number(value);
    const settings = useGame.getState().room?.settings;
    if (!value || !Number.isFinite(n) || n < min || n > max) {
      useGame.setState({ error: `${label} must be between ${min} and ${max}.` });
      setDraft(current => ({ ...current, [key]: undefined }));
      return;
    }
    if (settings && n !== settings.kirill?.[key]) send({ type: 'settings', settings: { kirill: { [key]: n } } });
  }
  return <details className="kirill-settings">
    <summary>Kirill timings and radii</summary>
    <div className="settings-grid">
      {groups.map(group => <section className="settings-column" key={group.label}>
        <h3 className="section-label">{group.label}</h3>
        {group.fields.map(field => {
          const [key, label, min, max, unit] = field;
          return <label className="setting" key={key}>
            <span>{label}</span>
            <span className="number-wrap"><input type="number" aria-label={label} value={draft[key] ?? values[key]}
              min={min} max={max} step={unit === 's' ? .01 : 1} disabled={disabled}
              onChange={e => setDraft({ ...draft, [key]: e.target.value })}
              onBlur={e => commit(field, e.target.value)} onKeyDown={e => { if (e.key === 'Enter') e.currentTarget.blur(); }}/>
              <small>{unit}</small>
            </span>
          </label>;
        })}
      </section>)}
    </div>
  </details>;
}
