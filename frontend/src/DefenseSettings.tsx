import { useRef, useState } from 'react';
import { categories, elements, towerArt, towerKeys, useBalance, type Element } from './defense';
import { send, useGame } from './store';
import { t } from './i18n.mjs';

export function DefenseSettings() {
  const allowed = useGame(s => s.canEditSettings);
  const dialog = useRef<HTMLDialogElement>(null);
  const { saved, pending, failed } = useBalance();
  const [submitted, setSubmitted] = useState(false);
  const [active, setActive] = useState<Element>('FIRE');
  if (!allowed) return null;

  const radiusLabels = { WATER: t('Flood radius'), ELECTRIC: t('Stun radius'), FROST: t('Bounce radius'), FIRE: t('Burn radius') };
  function open() {
    setSubmitted(false);
    useBalance.setState({ saved: null, pending: true, failed: false });
    send({ type: 'defenseSettings' });
    dialog.current?.showModal();
  }
  return <>
    <button className="secondary td-config" disabled={pending} onClick={open}>{t('Defense settings')}</button>
    <dialog className="panel td-editor" ref={dialog} aria-labelledby="td-settings-title">
      <header><h2 id="td-settings-title">{t('Defense settings')}</h2>
        <button className="text-button" aria-label={t('Close')} onClick={() => dialog.current?.close()}>✕</button>
      </header>
      <p>{t('Saved settings apply to new matches in all rooms. Current matches keep their settings.')}</p>
      {saved && <form noValidate onChange={() => setSubmitted(false)} onSubmit={event => {
        event.preventDefault();
        const invalid = event.currentTarget.querySelector<HTMLInputElement>('input:invalid');
        if (invalid) {
          const element = invalid.closest<HTMLElement>('[data-element]')?.dataset.element;
          if (element) setActive(element as Element);
          requestAnimationFrame(() => invalid.reportValidity());
          return;
        }
        const data = new FormData(event.currentTarget);
        const settings = structuredClone(saved);
        for (const key of ['enemyHp', 'enemyHpMultiplier', 'burnSeconds', 'attacksPerSecond', 'floodPercent', 'bouncePercent'] as const)
          settings[key] = Number(data.get(key));
        for (const key of Object.values(towerKeys)) settings[key].forEach((level, i) => {
          for (const field of Object.keys(level)) {
            Object.assign(level, { [field]: Number(data.get(`${key}.${i}.${field}`)) });
          }
        });
        useBalance.setState({ pending: true, failed: false });
        setSubmitted(true);
        send({ type: 'saveDefenseSettings', settings });
      }}>
        <fieldset disabled={pending}>
          <div className="td-tabs">
            {categories.map(element => <button type="button" key={element} aria-pressed={active === element}
              style={{ color: '#' + elements[element].color.toString(16) }} onClick={() => setActive(element)}>
              <img src={towerArt(element, 1)} alt=""/>{t(elements[element].name)}
            </button>)}
          </div>
          <div className="td-globals">
            <label>{t('Initial enemy HP')}<input type="number" name="enemyHp" required min={1} max={1000000} defaultValue={saved.enemyHp}/></label>
            <label>{t('HP multiplier per wave')}<input type="number" name="enemyHpMultiplier" required min={1} max={10} step={0.001} defaultValue={saved.enemyHpMultiplier}/></label>
            <label hidden={active !== 'FIRE'} data-element="FIRE">{t('Fire fly attacks/s')}<input type="number" name="attacksPerSecond" required min={0.1} max={5} step={0.1} defaultValue={saved.attacksPerSecond}/></label>
            <label hidden={active !== 'FIRE'} data-element="FIRE">{t('Burn duration (s)')}<input type="number" name="burnSeconds" required min={1} max={60} defaultValue={saved.burnSeconds}/></label>
            <label hidden={active !== 'WATER'} data-element="WATER">{t('Flood damage (%)')}<input type="number" name="floodPercent" required min={0} max={100} defaultValue={saved.floodPercent}/></label>
            <label hidden={active !== 'FROST'} data-element="FROST">{t('Bounce damage (%)')}<input type="number" name="bouncePercent" required min={0} max={100} defaultValue={saved.bouncePercent}/></label>
          </div>
          {categories.map(element => {
            const key = towerKeys[element];
            return <div key={element} hidden={active !== element} data-element={element} className="td-levels">
              {saved[key].map((level, i) => {
                const field = (name: string, label: string, value: number, min = 0, max = 1000000) =>
                  <label>{label}<input type="number" name={`${key}.${i}.${name}`} required min={min} max={max} defaultValue={value}/></label>;
                return <section key={i}>
                  <strong><img src={towerArt(element, i + 1)} alt=""/>{t`Level ${i + 1}`}</strong>
                  {field('damage', t('Hit damage'), level.damage, 1)}
                  {'burnDamage' in level && field('burnDamage', t('Burn DPS'), level.burnDamage)}
                  {field('range', t('Attack range'), level.range, 1, 5000)}
                  {'burnRadius' in level ? field('burnRadius', radiusLabels[element], level.burnRadius, 0, 5000)
                    : field('effectRadius', radiusLabels[element], level.effectRadius, 0, 5000)}
                  {field('cost', t('Gold cost'), level.cost)}
                </section>;
              })}
            </div>;
          })}
          <footer>
            <span role="status">{submitted && !pending && !failed && t('Saved')}</span>
            <button type="button" className="secondary" onClick={() => dialog.current?.close()}>{t('Close')}</button>
            <button className="primary" type="submit">{t('Save')}</button>
          </footer>
        </fieldset>
      </form>}
      {pending && <p role="status">{t('Please wait…')}</p>}
      {failed && <p role="alert">{saved ? t('Could not save defense settings.') : t('Could not load defense settings.')}</p>}
    </dialog>
  </>;
}
