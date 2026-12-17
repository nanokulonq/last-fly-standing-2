import { useRef, useState } from 'react';
import { fireArt, useBalance, type FireLevel } from './defense';
import { send, useGame } from './store';
import { t } from './i18n.mjs';

export function DefenseSettings() {
  const allowed = useGame(s => s.canEditSettings);
  const dialog = useRef<HTMLDialogElement>(null);
  const { saved, pending, failed } = useBalance();
  const [submitted, setSubmitted] = useState(false);
  if (!allowed) return null;

  const fields: [keyof FireLevel, string, number, number][] = [
    ['damage', t('Hit damage'), 1, 1000000],
    ['burnDamage', t('Burn DPS'), 0, 1000000],
    ['range', t('Attack range'), 1, 5000],
    ['burnRadius', t('Burn radius'), 0, 5000],
    ['cost', t('Gold cost'), 0, 1000000],
  ];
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
      {saved && <form onChange={() => setSubmitted(false)} onSubmit={event => {
        event.preventDefault();
        const data = new FormData(event.currentTarget);
        const fire = saved.fire.map((_, i) => Object.fromEntries(fields.map(([key]) => [key, Number(data.get(key + i))])));
        useBalance.setState({ pending: true, failed: false });
        setSubmitted(true);
        send({ type: 'saveDefenseSettings', settings: {
          enemyHp: Number(data.get('enemyHp')), burnSeconds: Number(data.get('burnSeconds')),
          attacksPerSecond: Number(data.get('attacksPerSecond')), fire,
        } });
      }}>
        <fieldset disabled={pending}>
          <div className="td-globals">
            <label>{t('Initial enemy HP')}<input type="number" name="enemyHp" required min={1} max={1000000} defaultValue={saved.enemyHp}/></label>
            <label>{t('Fire fly attacks/s')}<input type="number" name="attacksPerSecond" required min={0.1} max={5} step={0.1} defaultValue={saved.attacksPerSecond}/></label>
            <label>{t('Burn duration (s)')}<input type="number" name="burnSeconds" required min={1} max={60} defaultValue={saved.burnSeconds}/></label>
          </div>
          <h3>{t('Fire fly')}</h3>
          <div className="td-levels">
            {saved.fire.map((level, i) => <section key={i}>
              <strong><img src={fireArt(i + 1)} alt=""/>{t`Level ${i + 1}`}</strong>
              {fields.map(([key, label, min, max]) => <label key={key}>{label}
                <input type="number" name={key + i} required min={min} max={max} defaultValue={level[key]}/>
              </label>)}
            </section>)}
          </div>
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
