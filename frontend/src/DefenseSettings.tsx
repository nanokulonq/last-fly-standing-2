import { useEffect, useRef, useState, type PointerEvent } from 'react';
import { moveWave, waveDrop } from './defenseWaves.mjs';
import { comboLevels, comboIds, comboTowers, type Combo, type TowerLevel, type DefenseBalance, categories, elementals, elements, enemyElements, towerArt, towerKeys, useBalance, type Element, type WaveDefinition } from './defense';
import { send, useGame } from './store';
import { t } from './i18n.mjs';

type Tab = Element | Combo | 'WAVES' | 'BOSSES';
function towerTabs(balance: DefenseBalance): { element: Element | Combo; key: string; tiers: TowerLevel[] }[] {
  return [
    ...categories.map(element => ({ element, key: towerKeys[element], tiers: balance[towerKeys[element]] })),
    ...comboIds.map(element => ({ element, key: element, tiers: comboLevels(balance, element) })),
  ];
}

const maxWaves = 128;
const models: Record<WaveDefinition['enemyType'], string> = {
  ANDREY: 'Andrey', MENTOR: 'Mentor', ALEXANDER: 'Alexander', KIRILL: 'Kirill', VLAD: 'Vlad Levchik',
  DIMA: 'Dima', TIMUR: 'Timur', YARIK: 'Yarik', GOTH: 'Goth girl', ARTHUR: 'Arthur', NIKON: 'Nikon',
};

function readWaves(data: FormData) {
  const elements = data.getAll('element');
  const counts = data.getAll('countPerDoor');
  const speeds = data.getAll('speed');
  const intervals = data.getAll('spawnIntervalSeconds');
  return data.getAll('enemyType').map((enemyType, i): WaveDefinition => ({
    enemyType: enemyType as WaveDefinition['enemyType'], element: elements[i] as WaveDefinition['element'],
    countPerDoor: Number(counts[i]), speed: Number(speeds[i]), spawnIntervalSeconds: Number(intervals[i]),
  }));
}

function WaveEditor({ initial, onEdit }: { initial: WaveDefinition[]; onEdit: () => void }) {
  // Keep unsaved input values attached to their row across moves and deletions.
  const [rows, setRows] = useState(() => initial.map((wave, id) => ({ wave, id })));
  const nextId = useRef(initial.length);
  const list = useRef<HTMLDivElement>(null);
  const [drag, setDrag] = useState<{ from: number; to: number } | null>(null);
  const cancelDrag = useRef<() => void>(null);
  useEffect(() => () => cancelDrag.current?.(), []);

  function move(from: number, to: number, handle: HTMLButtonElement) {
    const next = moveWave(rows, from, to);
    if (next === rows) return;
    setRows(next);
    onEdit();
    requestAnimationFrame(() => {
      handle.focus({ preventScroll: true });
      handle.scrollIntoView({ block: 'nearest' });
    });
  }
  function startDrag(event: PointerEvent<HTMLButtonElement>, from: number) {
    if (!event.isPrimary || event.button !== 0 || cancelDrag.current || event.currentTarget.matches(':disabled')) return;
    const handle: HTMLButtonElement = event.currentTarget;
    const container = list.current!;
    const header = container.firstElementChild!, first = header.nextElementSibling!;
    const { pointerId, clientY: startY } = event;
    let x = event.clientX, y = startY, to = from, frame = 0, moved = false;
    const drop = () => waveDrop(x, y, container.getBoundingClientRect(),
      header.getBoundingClientRect().height, first.getBoundingClientRect(), rows.length);
    function update() {
      const { index, scroll } = drop();
      if (index !== to) {
        to = index;
        setDrag({ from, to });
      }
      frame = 0;
      if (scroll && (scroll < 0 ? container.scrollTop > 0 : container.scrollTop + container.clientHeight < container.scrollHeight)) {
        container.scrollTop += Math.sign(scroll) * Math.ceil(Math.abs(scroll) / 4);
        frame = requestAnimationFrame(update);
      }
    }
    const listeners = new AbortController();
    const options = { signal: listeners.signal };
    function cancel() {
      listeners.abort();
      cancelAnimationFrame(frame);
      cancelDrag.current = null;
      setDrag(null);
      if (handle.hasPointerCapture(pointerId)) handle.releasePointerCapture(pointerId);
    }
    handle.setPointerCapture(pointerId);
    cancelDrag.current = cancel;
    handle.addEventListener('pointermove', e => {
      if (e.pointerId !== pointerId) return;
      x = e.clientX;
      y = e.clientY;
      moved ||= Math.abs(y - startY) > 3;
      if (moved && !frame) frame = requestAnimationFrame(update);
    }, options);
    handle.addEventListener('pointerup', e => {
      if (e.pointerId !== pointerId) return;
      x = e.clientX;
      y = e.clientY;
      cancel();
      if (moved) move(from, drop().index, handle);
    }, options);
    handle.addEventListener('lostpointercapture', cancel, options);
    handle.addEventListener('pointercancel', cancel, options);
    window.addEventListener('blur', cancel, options);
    window.addEventListener('keydown', e => {
      if (e.key === 'Escape') e.preventDefault();
      cancel();
    }, options);
    setDrag({ from, to });
  }
  const headings = [t('Enemy'), t('Element'), t('Per door'), t('Speed'), t('Interval (s)')];
  return <>
    <div className="td-wave-toolbar">
      <span>{drag && drag.to >= 0 ? `${drag.from + 1} → ${drag.to + 1}` : `${t('Waves')} · ${rows.length} / ${maxWaves}`}</span>
      <button className="secondary" type="button" disabled={rows.length >= maxWaves} onClick={event => {
        const last = readWaves(new FormData(event.currentTarget.form!)).at(-1)!;
        setRows([...rows, { id: nextId.current++, wave: last }]);
        onEdit();
      }}>+ {t('Add wave')}</button>
    </div>
    <div className="td-wave-list" ref={list}>
      <div className="td-wave-head" aria-hidden="true"><span>#</span>{headings.map(label => <span key={label}>{label}</span>)}</div>
      {rows.map(({ wave, id }, i) => <div key={id} role="group" aria-label={t`Wave ${i + 1}`} className="td-wave-row"
        data-drag={drag?.from === i ? 'source' : drag?.to === i ? (i < drag.from ? 'before' : 'after') : undefined}>
        <button type="button" className="td-wave-handle" disabled={rows.length === 1}
          aria-label={t`Move wave ${i + 1}`} title={t('Drag or use ↑ and ↓ to move the wave')}
          onPointerDown={event => startDrag(event, i)} onKeyDown={event => {
            if (event.key !== 'ArrowUp' && event.key !== 'ArrowDown') return;
            event.preventDefault();
            move(i, i + (event.key === 'ArrowUp' ? -1 : 1), event.currentTarget);
          }}>
          <svg width="10" height="16" viewBox="0 0 10 16" fill="currentColor" aria-hidden="true">
            {[3, 8, 13].map(y => <g key={y}><circle cx="2" cy={y} r="1.5"/><circle cx="8" cy={y} r="1.5"/></g>)}
          </svg>{i + 1}
        </button>
        <label><span>{headings[0]}</span>
          <select name="enemyType" aria-label={headings[0]} defaultValue={wave.enemyType} autoFocus={id >= initial.length}>
            {Object.entries(models).map(([key, name]) => <option key={key} value={key}>{t(name)}</option>)}
          </select>
        </label>
        <label><span>{headings[1]}</span>
          <select name="element" aria-label={headings[1]} defaultValue={wave.element}>
            {Object.entries(enemyElements).map(([key, element]) => <option key={key} value={key}>{t(element.name)}</option>)}
          </select>
        </label>
        <label><span>{headings[2]}</span><input aria-label={headings[2]} type="number" name="countPerDoor" required min={1} max={256} defaultValue={wave.countPerDoor}/></label>
        <label><span>{headings[3]}</span><input aria-label={headings[3]} type="number" name="speed" required min={Number.MIN_VALUE} step="any" defaultValue={wave.speed}/></label>
        <label><span>{headings[4]}</span><input aria-label={headings[4]} type="number" name="spawnIntervalSeconds" required min={1 / 60} step="any" defaultValue={wave.spawnIntervalSeconds}/></label>
        <button type="button" aria-label={t`Delete wave ${i + 1}`} title={t`Delete wave ${i + 1}`} disabled={rows.length === 1}
          onClick={() => { setRows(rows.filter(row => row.id !== id)); onEdit(); }}>
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" aria-hidden="true">
            <path d="M3 6h18M9 6V3h6v3m-10 0 1 15h12l1-15M10 10v7m4-7v7"/>
          </svg>
        </button>
      </div>)}
    </div>
  </>;
}

export function DefenseSettings() {
  const allowed = useGame(s => s.canEditSettings);
  const dialog = useRef<HTMLDialogElement>(null);
  const { saved: snapshot, pending, failed } = useBalance();
  const saved = snapshot?.balance;
  const [submitted, setSubmitted] = useState(false);
  const [active, setActive] = useState<Tab>('FIRE');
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
          if (element) setActive(element as Tab);
          requestAnimationFrame(() => invalid.reportValidity());
          return;
        }
        const data = new FormData(event.currentTarget);
        const settings = structuredClone(saved);
        for (const key of ['enemyHp', 'enemyHpMultiplier', 'interestSeconds', 'burnSeconds', 'floodPercent', 'bouncePercent'] as const)
          settings[key] = Number(data.get(key));
        for (const key of Object.keys(settings.tripleSkills) as (keyof DefenseBalance['tripleSkills'])[])
          settings.tripleSkills[key] = Number(data.get(key));
        settings.orbCosts = data.getAll('orbCost').map(Number);
        settings.armorPercent = Number(data.get('armorPercent'));
        for (const element of categories) {
          const boss = settings.elementals[element];
          for (const field of Object.keys(boss) as (keyof typeof boss)[])
            boss[field] = Number(data.get(`boss.${element}.${field}`));
        }
        for (const { key, tiers } of towerTabs(settings)) {
          tiers.forEach((level, i) => {
            for (const field of Object.keys(level)) {
              const input = data.get(`${key}.${i}.${field}`);
              if (input !== null) Object.assign(level, { [field]: Number(input) });
            }
          });
        }
        useBalance.setState({ pending: true, failed: false });
        setSubmitted(true);
        send({ type: 'saveDefenseSettings', settings: { balance: settings, waves: readWaves(data) } });
      }}>
        <fieldset disabled={pending}>
          <div className="td-tabs">
            {categories.map(element => <button type="button" key={element} aria-pressed={active === element}
              style={{ color: '#' + elements[element].color.toString(16) }} onClick={() => setActive(element)}>
              <img src={towerArt(element, 1)} alt=""/>{t(elements[element].name)}
            </button>)}
            <button type="button" aria-pressed={active === 'BOSSES'} onClick={() => setActive('BOSSES')}>
              {t('Elementals')}
            </button>
            <button type="button" aria-pressed={active === 'WAVES'} onClick={() => setActive('WAVES')}>
              <svg width="26" height="26" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" aria-hidden="true">
                {[6, 12, 18].map(y => <path key={y} d={`M2 ${y}q2.5 -3 5 0t5 0t5 0t5 0`}/>)}
              </svg>{t('Waves')}
            </button>
          </div>
          {(['dual', 'triple'] as const).map(group =>
            <div className={'td-tabs td-combo-tabs ' + group} key={group}>
              {comboIds.filter(id => id in saved[group]).map(id =>
                <button type="button" key={id} aria-pressed={active === id} onClick={() => setActive(id)}>
                  <img src={towerArt(id, 1)} alt=""/>{t(comboTowers[id].name)}
                </button>)}
            </div>)}

          <div className="td-tabs td-synth-tab">
            <button type="button" aria-pressed={active === 'SYNTHESIZER'} onClick={() => setActive('SYNTHESIZER')}>
              <img src={towerArt('SYNTHESIZER', 1)} alt=""/>{t(comboTowers.SYNTHESIZER.name)}
            </button>
          </div>
          <div className="td-globals">
            <label>{t('Initial enemy HP')}<input type="number" name="enemyHp" required min={1} max={1000000} defaultValue={saved.enemyHp}/></label>
            <label>{t('HP multiplier per wave')}<input type="number" name="enemyHpMultiplier" required min={1} max={10} step={0.001} defaultValue={saved.enemyHpMultiplier}/></label>
            <label>{t('Interest interval (s)')}<input type="number" name="interestSeconds" required min={1} max={Math.floor(2147483647 / 60)} defaultValue={saved.interestSeconds}/></label>
            <label hidden={active !== 'FIRE'} data-element="FIRE">{t('Burn duration (s)')}<input type="number" name="burnSeconds" required min={1} max={60} defaultValue={saved.burnSeconds}/></label>
            <label hidden={active !== 'WATER'} data-element="WATER">{t('Flood damage (%)')}<input type="number" name="floodPercent" required min={0} max={100} defaultValue={saved.floodPercent}/></label>
            <label hidden={active !== 'FROST'} data-element="FROST">{t('Bounce damage (%)')}<input type="number" name="bouncePercent" required min={0} max={100} defaultValue={saved.bouncePercent}/></label>
            <label hidden={active !== 'CYCLONE'} data-element="CYCLONE">{t('Max strikes/s')}<input type="number" name="cycloneMaxRate" required min={1} max={20} defaultValue={saved.tripleSkills.cycloneMaxRate}/></label>
          </div>
          <div className="td-globals" hidden={active !== 'ION'} data-element="ION">
            <label>{t('Damage per death (%)')}<input type="number" name="ionBonusPercent" required min={1} max={1000} defaultValue={saved.tripleSkills.ionBonusPercent}/></label>
            <label>{t('Max stacks')}<input type="number" name="ionMaxStacks" required min={1} max={10} defaultValue={saved.tripleSkills.ionMaxStacks}/></label>
            <label>{t('Pulse interval (60 ticks/s)')}<input type="number" name="ionPulseTicks" required min={6} max={180} defaultValue={saved.tripleSkills.ionPulseTicks}/></label>
          </div>
          {towerTabs(saved).map(({ element, key, tiers }) => {
            return <div key={element} hidden={active !== element} data-element={element} className="td-levels">
              {tiers.map((level, i) => {
                const field = (name: string, label: string, value: number, min = 0, max = 1000000, step = 1) =>
                  <label>{label}<input type="number" name={`${key}.${i}.${name}`} required min={min} max={max} step={step} defaultValue={value}/></label>;
                return <section key={i}>
                  <strong><img src={towerArt(element, i + 1)} alt=""/>{t`Level ${i + 1}`}</strong>
                  {field('damage', t('Hit damage'), level.damage, 1)}
                  {field('attacksPerSecond', t('Attacks/s'), level.attacksPerSecond, 0.1, 5, 0.1)}
                  {'critChance' in level && <>
                    {field('critChance', t('Crit chance (%)'), level.critChance, 0, 100)}
                    {field('critPercent', t('Critical damage (%)'), level.critPercent, 100, 1000)}
                  </>}
                  {'skillDamage' in level && !['TIDE', 'CRYOCANNON', 'RAILGUN', 'HYDROCANNON', 'FLAMETHROWER'].includes(element) &&
                    field('skillDamage', element === 'THERMAL' ? t('Max HP (%)') :
                      element === 'SYNTHESIZER' ? t('Water splash damage') :
                      element === 'GEYSER' ? t('Shard damage') : element === 'INSTABILITY' ? t('Explosion damage') :
                      element === 'CYCLONE' ? t('Lightning damage') :
                      ['STEAM', 'STORM', 'ION'].includes(element) ? t('Damage per pulse') : t('Bonus damage'),
                      level.skillDamage, 0, element === 'THERMAL' ? 100 : 1000000)}
                  {('burnRadius' in level || 'burnDamage' in level && ['STEAM', 'PLASMA', 'INSTABILITY', 'SYNTHESIZER', 'FLAMETHROWER'].includes(element)) && field('burnDamage', t('Burn DPS'), level.burnDamage)}
                  {field('range', t('Attack range'), level.range, 1, 5000)}
                  {'burnRadius' in level ? field('burnRadius', radiusLabels.FIRE, level.burnRadius, 0, 5000)
                    : 'effectRadius' in level && !['THERMAL', 'SUPERCONDUCTOR', 'CRYOCANNON'].includes(element) && field('effectRadius',
                      element === 'FLAMETHROWER' ? t('Cone end half-width') :
                      ['HYDROCANNON', 'RAILGUN'].includes(element) ? t('Shot half-width') : 'skillDamage' in level ? t('Effect radius') : radiusLabels[element as keyof typeof radiusLabels], level.effectRadius, 0, 5000)}
                  {'auraRadius' in level && <>
                    {field('auraRadius', t('Aura radius'), level.auraRadius, 0, 5000)}
                    {field('bonusPercent', t('Resonance (%)'), level.bonusPercent, 0, 1000)}
                  </>}
                  {field('cost', t('Gold cost'), level.cost)}
                </section>;
              })}
            </div>;
          })}
          <fieldset hidden={active !== 'BOSSES'} data-element="BOSSES" className="td-orb-costs">
            <legend>{t('Orb prices by purchase order (gold)')}</legend>
            <div className="td-globals">
              {saved.orbCosts.map((cost, index) => <label key={index}>
                {t`Purchase ${index + 1}`}
                <input type="number" name="orbCost" required min={0} max={1000000} defaultValue={cost}/>
              </label>)}
            </div>
          </fieldset>
          <div hidden={active !== 'BOSSES'} data-element="BOSSES" className="td-levels">
            {categories.map(element => {
              const boss = saved.elementals[element];
              const field = (name: keyof typeof boss, label: string, min: number, max: number, step: number | 'any' = 1) =>
                <label>{label}<input type="number" name={`boss.${element}.${name}`} required min={min} max={max}
                  step={step} defaultValue={boss[name]}/></label>;
              return <section key={element} className={element === 'PHYSICAL' ? 'td-combine' : undefined}>
                <strong style={{ color: '#' + elements[element].color.toString(16) }}>{t(elementals[element].label)}</strong>
                {field('speed', t('Speed'), Number.MIN_VALUE, 5000, 'any')}
                {field('damage', t('Goal damage'), 1, 100)}
                {field('hpMultiplier', t('Wave HP multiplier'), Number.MIN_VALUE, 10000, 'any')}
                {element === 'PHYSICAL' && <label>{t('Armor · max HP per hit (%)')}
                  <input type="number" name="armorPercent" required min={0.01} max={100} step="0.01"
                    defaultValue={saved.armorPercent}/></label>}
              </section>;
            })}
          </div>
          <div hidden={active !== 'WAVES'} data-element="WAVES">
            <WaveEditor initial={snapshot.waves} onEdit={() => setSubmitted(false)}/>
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
