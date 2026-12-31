import { useEffect, useRef, useState, type PointerEvent } from 'react';
import { moveWave, waveDrop } from './defenseWaves.mjs';
import {
  contracts, mercenaries, itemArt, bossElements, catalog, categories, comboId, comboIds, comboLevels, elementals, elements, enemyElements, enemyModels, flies,
  goldRates, nativeElement, slowLevels, requiredElements, towerArt, towerKeys, useBalance, type Combo, type DefenseBalance, type Element,
  type DefenseRoom, type EnemyGroup, type FlyClass, type Tower, type TowerLevel, type WaveDefinition,
} from './defense';
import { FlyPortrait } from './Classes';
import { send, useGame } from './store';
import { t } from './i18n.mjs';
import { TalentSettings, validateTalents } from './DefenseTalentSettings';
import { ItemSettings } from './DefenseItems';
import { goldLabel, slowLabel } from './DefenseSkills';

type Section = 'TALENTS' | 'MERCENARIES' | 'ITEMS' | 'GENERAL' | 'TOWERS' | 'BOSSES' | 'WAVES';

function MentorSettings({ skills }: { skills: DefenseBalance['mentorSkills'] }) {
  const field = (name: keyof typeof skills, label: string, max: number) =>
    <label>{label}<input type="number" name={`mentor.${name}`} required min={1} max={max} defaultValue={skills[name]}/></label>;
  return <>
    <div className="td-mentor-skill">
      <strong>{t('Adaptation')}</strong>
      {field('hits', t('Consecutive hits'), 100)}
      {field('resistancePercent', t('Resistance gain (%)'), 100)}
      {field('capPercent', t('Resistance cap (%)'), 100)}
      {field('resistanceSeconds', t('Resistance duration (s)'), 60)}
    </div>
    <div className="td-mentor-skill">
      <strong>{t('AI Transformation')}</strong>
      {field('pulseRadius', t('Pulse radius'), 5000)}
      {field('disableSeconds', t('Tower shutdown (s)'), 60)}
      {field('cooldownSeconds', t('Pulse cooldown (s)'), 60)}
    </div>
    <div className="td-mentor-skill">
      <strong>{t('Future Mentees')}</strong>
      {field('jumpTiles', t('Jump distance (tiles)'), 50)}
      {field('revivePercent', t('Restored HP (%)'), 100)}
    </div>
  </>;
}

type TowerId = Element | Combo;
type Selection = { category: Element; id: TowerId };
const towerId = (tower: Tower) => comboId(tower) ?? tower.element;

function TowerPicker({ towers, selection, select }: {
  towers: Tower[]; selection: Selection; select: (selection: Selection) => void;
}) {
  const { category, id } = selection;
  const options = catalog(towers, category);
  const groups = [t('Basic tower'), t('Two elements'), t('Three elements'), t('Four elements')]
    .map((label, index) => ({ label, items: options.filter(tower => requiredElements(tower).length === index + 1) }))
    .filter(group => group.items.length);
  return <>
    <div className="td-class-filter" role="group" aria-label={t('Classes')}>
      {Object.values(flies).map(({ element, name, skin }) =>
        <button key={element} type="button" aria-pressed={category === element}
          onClick={() => { if (element !== category) select({ category: element, id: element }); }}>
          <FlyPortrait name={skin}/>
          <span>{t(name)}<small style={{ color: '#' + elements[element].color.toString(16) }}>{t(elements[element].name)}</small></span>
        </button>)}
    </div>
    <div className="td-tower-list" role="group" aria-label={t('Towers')}>
      {groups.map(({ label, items }) => <div key={label}>
        <strong>{label}</strong>
        {items.map(tower => <button key={tower.id} type="button" aria-pressed={id === towerId(tower)}
          onClick={() => select({ category, id: towerId(tower) })}>
          <img src={towerArt(towerId(tower), 1)} alt=""/>{t(tower.label)}
        </button>)}
      </div>)}
    </div>
    <select className="td-tower-select" aria-label={t('Towers')} value={id}
      onChange={event => select({ category, id: event.target.value as TowerId })}>
      {groups.map(({ label, items }) => <optgroup key={label} label={label}>
        {items.map(tower => <option key={tower.id} value={towerId(tower)}>{t(tower.label)}</option>)}
      </optgroup>)}
    </select>
  </>;
}

function TowerLevels({ element, prefix, tiers, gold, napalm, slow, push }: {
  element: TowerId; prefix: string; tiers: TowerLevel[]; gold?: number[]; napalm?: number[]; slow?: number[]; push?: number[];
}) {
  // All tiers of one tower share the same fields.
  const level = tiers[0];
  const radiusLabels = { WATER: t('Flood radius'), ELECTRIC: t('Bounce radius'), FROST: t('Bounce radius'), FIRE: t('Burn radius') };
  const field = (name: string, label: string, min = 0, max = 1000000, step = 1, values?: number[]) =>
    <div className="td-tier-row">
      <span>{label}</span>
      {tiers.map((tier: Record<string, number>, i) => <input key={i} type="number" name={`${prefix}.${i}.${name}`}
        aria-label={`${label} · ${t`Level ${i + 1}`}`} required min={min} max={max} step={step} defaultValue={values?.[i] ?? tier[name]}/>)}
    </div>;
  return <div className="td-stats">
    <div className="td-tier-row td-tier-row-heading">
      <span>{t('Stats')}</span>
      {tiers.map((_, i) => <strong key={i}><img src={towerArt(element, i + 1)} alt=""/>{t`Level ${i + 1}`}</strong>)}
    </div>
    {field('damage', element === 'MINT' ? t('Damage per pulse') : t('Hit damage'), 1)}
    {field('attacksPerSecond', element === 'MINT' ? t('Max pools/s') : t('Attacks/s'), 0.1, 5, 0.1)}
    {'critChance' in level && <>
      {field('critChance', t('Crit chance (%)'), 0, 100)}
      {field('critPercent', t('Critical damage (%)'), 100, 1000)}
    </>}
    {'skillDamage' in level && !['MINT', 'CRUCIBLE', 'ELECTROLYSIS', 'TIDE', 'CRYOCANNON', 'RAILGUN', 'HYDROCANNON', 'FLAMETHROWER'].includes(element) &&
      field('skillDamage', element === 'THERMAL' ? t('Max HP (%)') :
        element === 'SYNTHESIZER' ? t('Water splash damage') :
        element === 'GEYSER' || element === 'STATUE' ? t('Shard damage') : element === 'INSTABILITY' ? t('Explosion damage') :
        element === 'CYCLONE' ? t('Lightning damage') :
        ['ACID', 'STEAM', 'STORM', 'ION'].includes(element) ? t('Damage per pulse') : t('Bonus damage'),
        0, element === 'THERMAL' ? 100 : 1000000)}
    {('burnRadius' in level || 'burnDamage' in level && ['CRUCIBLE', 'STEAM', 'PLASMA', 'INSTABILITY', 'SYNTHESIZER', 'FLAMETHROWER'].includes(element)) && field('burnDamage', t('Burn DPS'))}
    {element === 'CRUCIBLE' && field('skillDamage', t('Pool DPS'))}
    {field('range', t('Attack range'), 1, 5000)}
    {'burnRadius' in level ? field('burnRadius', radiusLabels.FIRE, 0, 5000)
      : 'effectRadius' in level && !['THERMAL', 'SUPERCONDUCTOR', 'CRYOCANNON'].includes(element) && field('effectRadius',
        element === 'FLAMETHROWER' ? t('Cone end half-width') :
        ['HYDROCANNON', 'RAILGUN'].includes(element) ? t('Shot half-width') : 'skillDamage' in level ? t('Effect radius') : radiusLabels[element as keyof typeof radiusLabels], element === 'MINT' ? 1 : 0, 5000)}
    {'auraRadius' in level && <>
      {field('auraRadius', t('Aura radius'), 0, 5000)}
      {field('bonusPercent', t('Resonance (%)'), 0, 1000)}
    </>}
    {gold && field('goldPercent', goldLabel(element) + ' (%)', 0, 1000, 1, gold)}
    {napalm && field('napalmPercent', t('Fire damage per stack (%)'), 0, 100, 1, napalm)}
    {slow && field('slowPercent', slowLabel(element), 0, 100, 1, slow)}
    {push && field('pushDistance', t('Push distance (map units)'), 0, 5000, 1, push)}
    {field('cost', t('Gold cost'))}
  </div>;
}

function towerTabs(balance: DefenseBalance): { element: TowerId; key: string; tiers: TowerLevel[] }[] {
  return [
    ...categories.map(element => ({ element, key: towerKeys[element], tiers: balance[towerKeys[element]] })),
    ...comboIds.map(element => ({ element, key: element, tiers: comboLevels(balance, element) })),
  ];
}

const maxWaves = 128, maxPerDoor = 256;
function readWaves(data: FormData) {
  const elements = data.getAll('element');
  const counts = data.getAll('countPerDoor');
  const speeds = data.getAll('speed');
  const intervals = data.getAll('spawnIntervalSeconds');
  const hp = data.getAll('hpMultiplier');
  const gold = data.getAll('goldMultiplier');
  const groups = data.getAll('enemyType').map((enemyType, i): EnemyGroup => ({
    enemyType: enemyType as WaveDefinition['enemyType'], element: elements[i] as WaveDefinition['element'],
    countPerDoor: Number(counts[i]), speed: Number(speeds[i]), spawnIntervalSeconds: Number(intervals[i]),
    hpMultiplier: Number(hp[i]), goldMultiplier: Number(gold[i]),
  }));
  let offset = 0;
  return data.getAll('groupCount').map((count, i): WaveDefinition => {
    const [first, ...additionalEnemies] = groups.slice(offset, offset + Number(count));
    offset += Number(count);
    return { ...first, boss: data.has('boss.' + i), mutation: data.has('mutation.' + i), ...(additionalEnemies.length ? { additionalEnemies } : {}) };
  });
}

function waveRow({ boss, mutation, additionalEnemies = [], ...first }: WaveDefinition, id: number) {
  return { id, boss, mutation, groups: [first, ...additionalEnemies].map((enemy, key) => ({ enemy, key })) };
}

function WaveEditor({ initial, firstMutation, onEdit }: { initial: WaveDefinition[]; firstMutation: number; onEdit: () => void }) {
  // Keep unsaved input values attached to their row across moves and deletions.
  const [rows, setRows] = useState(() => initial.map(waveRow));
  const nextId = useRef(initial.length);
  const nextGroup = useRef(maxPerDoor);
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
    const header = container.firstElementChild!;
    const waves = Array.from(container.querySelectorAll('.td-wave-row'));
    const { pointerId, clientY: startY } = event;
    let x = event.clientX, y = startY, to = from, frame = 0, moved = false;
    const drop = () => waveDrop(x, y, container.getBoundingClientRect(),
      header.getBoundingClientRect().height, waves.map(row => row.getBoundingClientRect().bottom));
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
  const headings = [t('Enemy'), t('Element'), t('Per door'), t('Speed'), t('Interval (s)'), t('HP ×'), t('Gold ×')];
  return <>
    <div className="td-wave-toolbar">
      <span>{drag && drag.to >= 0 ? `${drag.from + 1} → ${drag.to + 1}` : `${t('Waves')} · ${rows.length} / ${maxWaves}`}</span>
      <small>{t`Mutations unlock on wave ${firstMutation}.`}</small>
      <button className="secondary" type="button" disabled={rows.length >= maxWaves} onClick={event => {
        const last = readWaves(new FormData(event.currentTarget.form!)).at(-1)!;
        setRows([...rows, waveRow(last, nextId.current++)]);
        onEdit();
      }}>+ {t('Add wave')}</button>
    </div>
    <div className="td-wave-list" ref={list}>
      <div className="td-wave-head" aria-hidden="true">{headings.map(label => <span key={label}>{label}</span>)}</div>
      {rows.map(({ groups, boss, mutation, id }, i) => <div key={id} role="group" aria-label={t`Wave ${i + 1}`} className="td-wave-row"
        data-drag={drag?.from === i ? 'source' : drag?.to === i ? (i < drag.from ? 'before' : 'after') : undefined}>
        <input type="hidden" name="groupCount" value={groups.length}/>
        <div className="td-wave-title">
          <button type="button" className="td-wave-handle" disabled={rows.length === 1}
            aria-label={t`Move wave ${i + 1}`} title={t('Drag or use ↑ and ↓ to move the wave')}
            onPointerDown={event => startDrag(event, i)} onKeyDown={event => {
              if (event.key !== 'ArrowUp' && event.key !== 'ArrowDown') return;
              event.preventDefault();
              move(i, i + (event.key === 'ArrowUp' ? -1 : 1), event.currentTarget);
            }}>
            <svg width="10" height="16" viewBox="0 0 10 16" fill="currentColor" aria-hidden="true">
              {[3, 8, 13].map(y => <g key={y}><circle cx="2" cy={y} r="1.5"/><circle cx="8" cy={y} r="1.5"/></g>)}
            </svg>{t`Wave ${i + 1}`}
          </button>
          <label className="td-boss-toggle"><input type="checkbox" name={'boss.' + i} defaultChecked={boss}/>{t('Boss')}</label>
          <label className="td-boss-toggle">
            <input type="checkbox" name={'mutation.' + i} disabled={i + 1 < firstMutation}
              checked={i + 1 >= firstMutation && !!mutation} onChange={event => {
                setRows(rows.map(row => row.id === id ? { ...row, mutation: event.target.checked } : row));
              }}/>{t('Mutation')}
          </label>
          <button type="button" aria-label={t`Delete wave ${i + 1}`} title={t`Delete wave ${i + 1}`} disabled={rows.length === 1}
            onClick={() => { setRows(rows.filter(row => row.id !== id)); onEdit(); }}>
            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" aria-hidden="true">
              <path d="M3 6h18M9 6V3h6v3m-10 0 1 15h12l1-15M10 10v7m4-7v7"/>
            </svg>
          </button>
        </div>
        {groups.map(({ enemy, key }, j) => <div key={key} className="td-wave-enemy" role="group" aria-label={t`Enemy ${j + 1}`}>
          <label><span>{headings[0]}</span>
            <select name="enemyType" aria-label={headings[0]} defaultValue={enemy.enemyType} autoFocus={key >= maxPerDoor || (id >= initial.length && j === 0)}
              onChange={event => {
                const element = nativeElement(event.target.value as EnemyGroup['enemyType']);
                const matchup = event.target.closest('.td-wave-enemy')!.querySelector<HTMLSelectElement>('select[name=element]')!;
                if (element) matchup.value = element;
              }}>
              {Object.entries(enemyModels).map(([key, name]) => <option key={key} value={key}>{t(name)}</option>)}
            </select>
          </label>
          <label><span>{headings[1]}</span>
            <select name="element" aria-label={headings[1]} defaultValue={enemy.element}>
              {Object.entries(enemyElements).map(([key, element]) => <option key={key} value={key}>{t(element.name)}</option>)}
            </select>
          </label>
          <label><span>{headings[2]}</span><input aria-label={headings[2]} type="number" name="countPerDoor" required min={1} max={maxPerDoor} defaultValue={enemy.countPerDoor}/></label>
          <label><span>{headings[3]}</span><input aria-label={headings[3]} type="number" name="speed" required min={Number.MIN_VALUE} step="any" defaultValue={enemy.speed}/></label>
          <label><span>{headings[4]}</span><input aria-label={headings[4]} type="number" name="spawnIntervalSeconds" required min={1 / 60} step="any" defaultValue={enemy.spawnIntervalSeconds}/></label>
          <label><span>{headings[5]}</span><input aria-label={t('Enemy HP multiplier')} type="number" name="hpMultiplier" required min={Number.MIN_VALUE} max={10000} step="any" defaultValue={enemy.hpMultiplier}/></label>
          <label><span>{headings[6]}</span><input aria-label={t('Kill gold multiplier')} type="number" name="goldMultiplier" required min={0} max={10000} step="any" defaultValue={enemy.goldMultiplier}/></label>
          {groups.length > 1 && <button type="button" aria-label={t`Remove enemy ${j + 1}`} title={t('Remove enemy')}
            onClick={() => {
              setRows(rows.map(row => row.id === id ? { ...row, groups: groups.filter(g => g.key !== key) } : row));
              onEdit();
            }}>✕</button>}
        </div>)}
        <div className="td-wave-add">
          <button type="button" disabled={groups.length >= maxPerDoor} onClick={event => {
            const { additionalEnemies = [], boss: _, mutation: _mutation, ...first } = readWaves(new FormData(event.currentTarget.form!))[i];
            const current = [first, ...additionalEnemies];
            const last = current.at(-1)!;
            const remaining = maxPerDoor - current.reduce((sum, group) => sum + group.countPerDoor, 0);
            const enemyType = (Object.keys(enemyModels) as EnemyGroup['enemyType'][]).find(
              model => !current.some(group => group.enemyType === model)) ?? last.enemyType;
            const enemy = { ...last, enemyType, element: nativeElement(enemyType) ?? last.element, countPerDoor: Math.max(1, Math.min(remaining, last.countPerDoor)) };
            const added = { key: nextGroup.current++, enemy };
            setRows(rows.map(row => row.id === id ? { ...row, groups: [...groups, added] } : row));
            onEdit();
          }}>+ {t('Add enemy')}</button>
          {groups.length > 1 && <small>{t('1s between groups')}</small>}
        </div>
      </div>)}
    </div>
  </>;
}

export function DefenseSettings({ rules: { towers, mutationOdds }, flyClass }: { rules: DefenseRoom['rules']; flyClass: FlyClass }) {
  const allowed = useGame(s => s.canEditSettings);
  const dialog = useRef<HTMLDialogElement>(null);
  const details = useRef<HTMLDivElement>(null);
  const { saved: snapshot, pending, failed } = useBalance();
  const saved = snapshot?.balance;
  const [tooLarge, setTooLarge] = useState(false);
  const [submitted, setSubmitted] = useState(false);
  const [section, setSection] = useState<Section>('TOWERS');
  const initial = flies[flyClass].element;
  const [selection, select] = useState<Selection>({ category: initial, id: initial });
  if (!allowed) return null;

  const sections = { GENERAL: t('General'), TOWERS: t('Towers'), BOSSES: t('Elementals'), ITEMS: t('Items'), MERCENARIES: t('Mercenaries'), TALENTS: t('Talents'), WAVES: t('Waves') };
  const selected = towers.find(tower => towerId(tower) === selection.id)!;
  function open() {
    setTooLarge(false);
    setSubmitted(false);
    setSection('TOWERS');
    select({ category: initial, id: initial });
    useBalance.setState({ saved: null, pending: true, failed: false });
    send({ type: 'defenseSettings' });
    dialog.current?.showModal();
  }
  function reveal(invalid: HTMLInputElement) {
    setSection(invalid.closest<HTMLElement>('[data-section]')!.dataset.section as Section);
    const id = invalid.closest<HTMLElement>('[data-element]')?.dataset.element as TowerId | undefined;
    if (id) {
      const tower = towers.find(item => towerId(item) === id)!;
      const category = requiredElements(tower).includes(selection.category) ? selection.category : tower.element;
      select({ category, id });
    }
    requestAnimationFrame(() => invalid.reportValidity());
  }
  return <>
    <button className="secondary td-config" disabled={pending} onClick={open}>{t('Defense settings')}</button>
    <dialog className="panel td-editor" ref={dialog} aria-labelledby="td-settings-title">
      <header>
        <div><h2 id="td-settings-title">{t('Defense settings')}</h2>
          <p>{t('Changes apply only to new matches in all rooms.')}</p>
        </div>
        <button className="text-button" aria-label={t('Close')} onClick={() => dialog.current?.close()}>✕</button>
      </header>
      {saved && <form noValidate onChange={event => {
        if (event.target.name) { setSubmitted(false); setTooLarge(false); }
      }} onSubmit={event => {
        event.preventDefault();
        for (const row of event.currentTarget.querySelectorAll('.td-wave-row')) {
          const counts = row.querySelectorAll<HTMLInputElement>('input[name=countPerDoor]');
          const total = Array.from(counts).reduce((sum, input) => sum + input.valueAsNumber, 0);
          counts[0].setCustomValidity(total > maxPerDoor ? t`Maximum ${maxPerDoor} enemies per door across all groups.` : '');
        }
        validateTalents(event.currentTarget);
        const invalid = event.currentTarget.querySelector<HTMLInputElement>('input:invalid');
        if (invalid) return reveal(invalid);
        const data = new FormData(event.currentTarget);
        const settings = structuredClone(saved);
        for (const key of ['enemyHp', 'enemyHpMultiplier', 'enemyGold', 'interestSeconds', 'burnSeconds', 'floodPercent', 'bouncePercent'] as const)
          settings[key] = Number(data.get(key));
        for (const key of Object.keys(settings.tripleSkills) as (keyof DefenseBalance['tripleSkills'])[])
          settings.tripleSkills[key] = Number(data.get(key));
        settings.mintPool.intervalSeconds = Number(data.get('mintInterval'));
        settings.mintPool.durationSeconds = Number(data.get('mintDuration'));
        for (const key of ['napalmMaxStacks', 'napalmSeconds'] as const)
          settings.engineerSkills[key] = Number(data.get(key));
        for (const key of Object.keys(settings.talents) as (keyof DefenseBalance['talents'])[])
          settings.talents[key] = Number(data.get('talent.' + key));
        for (const key of Object.keys(settings.items) as (keyof DefenseBalance['items'])[])
          settings.items[key] = Number(data.get('item.' + key));
        for (const id of contracts) {
          for (const key of ['speed', 'hpMultiplier'] as const)
            settings.mercenaries[id][key] = Number(data.get(`merc.${id}.${key}`));
        }
        settings.orbCosts = data.getAll('orbCost').map(Number);
        settings.armorPercent = Number(data.get('armorPercent'));
        for (const key of Object.keys(settings.mentorSkills) as (keyof DefenseBalance['mentorSkills'])[])
          settings.mentorSkills[key] = Number(data.get(`mentor.${key}`));
        for (const element of bossElements) {
          const boss = settings.elementals[element];
          for (const field of Object.keys(boss) as (keyof typeof boss)[])
            boss[field] = Number(data.get(`boss.${element}.${field}`));
        }
        for (const { element, key, tiers } of towerTabs(settings)) {
          const gold = goldRates(settings, element);
          const slow = slowLevels(settings, element);
          tiers.forEach((level, i) => {
            if (gold) gold[i] = Number(data.get(`${key}.${i}.goldPercent`));
            if (slow) slow[i] = Number(data.get(`${key}.${i}.slowPercent`));
            if (element === 'HYDROCANNON') settings.engineerSkills.pushDistance[i] = Number(data.get(`${key}.${i}.pushDistance`));
            if (element === 'FLAMETHROWER') settings.engineerSkills.napalmPercent[i] = Number(data.get(`${key}.${i}.napalmPercent`));
            for (const field of Object.keys(level)) {
              const input = data.get(`${key}.${i}.${field}`);
              if (input !== null) Object.assign(level, { [field]: Number(input) });
            }
          });
        }
        const command = { type: 'saveDefenseSettings', settings: { balance: settings, waves: readWaves(data) } };
        // The socket closes on oversized admin messages. Settings contain only ASCII keys and values.
        if (JSON.stringify(command).length > 48 * 1024) {
          setSection('WAVES');
          setTooLarge(true);
          return;
        }
        setTooLarge(false);
        useBalance.setState({ pending: true, failed: false });
        setSubmitted(true);
        send(command);
      }}>
        <fieldset disabled={pending}>
          <div className="td-sections" role="group" aria-label={t('Defense settings')}>
            {(Object.keys(sections) as Section[]).map(key =>
              <button key={key} type="button" aria-pressed={section === key} onClick={() => setSection(key)}>
                {sections[key]}
              </button>)}
          </div>
          <div className="td-editor-body">
            <div data-section="GENERAL" hidden={section !== 'GENERAL'}>
              <section className="td-general">
                <h3>{t('Enemy health')}</h3>
                <div className="td-globals">
                  <label>{t('Initial enemy HP')}<input type="number" name="enemyHp" required min={1} max={1000000} defaultValue={saved.enemyHp}/></label>
                  <label>{t('HP multiplier per wave')}<input type="number" name="enemyHpMultiplier" required min={1} max={10} step={0.001} defaultValue={saved.enemyHpMultiplier}/></label>
                </div>
              </section>
              <section className="td-general">
                <h3>{t('Economy')}</h3>
                <div className="td-globals">
                  <label>{t('Base gold per kill')}<input type="number" name="enemyGold" required min={0} max={1000000} step="any" defaultValue={saved.enemyGold}/></label>
                  <label>{t('Interest interval (s)')}<input type="number" name="interestSeconds" required min={1} max={Math.floor(2147483647 / 60)} defaultValue={saved.interestSeconds}/></label>
                </div>
                <fieldset className="td-orb-costs">
                  <legend>{t('Orb prices by purchase order (gold)')}</legend>
                  <div className="td-globals">
                    {saved.orbCosts.map((cost, index) => <label key={index}>
                      {t`Purchase ${index + 1}`}
                      <input type="number" name="orbCost" required min={0} max={1000000} defaultValue={cost}/>
                    </label>)}
                  </div>
                </fieldset>
              </section>
            </div>
            <div className="td-towers" data-section="TOWERS" hidden={section !== 'TOWERS'}>
              <TowerPicker towers={towers} selection={selection} select={next => {
                details.current?.scrollTo(0, 0);
                select(next);
              }}/>
              <div ref={details} className="td-tower-details">
                <h3>{t(selected.label)}</h3>
                <div className="td-recipe">
                  {requiredElements(selected).map(element => <span key={element} style={{ color: '#' + elements[element].color.toString(16) }}>
                    <svg width="15" height="15" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d={elements[element].path}/></svg>
                    {t(elements[element].name)}
                  </span>)}
                </div>
                {towerTabs(saved).map(({ element, key, tiers }) =>
                  <div key={element} hidden={selection.id !== element} data-element={element}>
                    <TowerLevels element={element} prefix={key} tiers={tiers} gold={goldRates(saved, element)}
                      slow={slowLevels(saved, element)} push={element === 'HYDROCANNON' ? saved.engineerSkills.pushDistance : undefined}
                      napalm={element === 'FLAMETHROWER' ? saved.engineerSkills.napalmPercent : undefined}/>
                  </div>)}
                <div className="td-globals">
                  <label hidden={selection.id !== 'FIRE'} data-element="FIRE">{t('Burn duration (s)')}<input type="number" name="burnSeconds" required min={1} max={60} defaultValue={saved.burnSeconds}/></label>
                  <label hidden={selection.id !== 'WATER'} data-element="WATER">{t('Flood damage (%)')}<input type="number" name="floodPercent" required min={0} max={100} defaultValue={saved.floodPercent}/></label>
                  <label hidden={selection.id !== 'FROST'} data-element="FROST">{t('Bounce damage (%)')}<input type="number" name="bouncePercent" required min={0} max={100} defaultValue={saved.bouncePercent}/></label>
                  <label hidden={selection.id !== 'CYCLONE'} data-element="CYCLONE">{t('Max strikes/s')}<input type="number" name="cycloneMaxRate" required min={1} max={20} defaultValue={saved.tripleSkills.cycloneMaxRate}/></label>
                </div>
                <div className="td-globals" hidden={selection.id !== 'FLAMETHROWER'} data-element="FLAMETHROWER">
                  <label>{t('Max napalm stacks')}<input type="number" name="napalmMaxStacks" required min={1} max={100} defaultValue={saved.engineerSkills.napalmMaxStacks}/></label>
                  <label>{t('Stack duration (s)')}<input type="number" name="napalmSeconds" required min={1} max={60} defaultValue={saved.engineerSkills.napalmSeconds}/></label>
                </div>
                <div className="td-globals" hidden={selection.id !== 'MINT'} data-element="MINT">
                  <label>{t('Damage interval (s)')}<input type="number" name="mintInterval" required min={0.1} step={0.1}
                    max={saved.mintPool.durationSeconds} defaultValue={saved.mintPool.intervalSeconds}/></label>
                  <label>{t('Pool duration (s)')}<input type="number" name="mintDuration" required min={1} max={60}
                    defaultValue={saved.mintPool.durationSeconds} onChange={event => {
                      const interval = event.currentTarget.form!.elements.namedItem('mintInterval') as HTMLInputElement;
                      interval.max = event.currentTarget.value;
                    }}/></label>
                </div>
                <div className="td-globals" hidden={selection.id !== 'ION'} data-element="ION">
                  <label>{t('Damage per death (%)')}<input type="number" name="ionBonusPercent" required min={1} max={1000} defaultValue={saved.tripleSkills.ionBonusPercent}/></label>
                  <label>{t('Max stacks')}<input type="number" name="ionMaxStacks" required min={1} max={10} defaultValue={saved.tripleSkills.ionMaxStacks}/></label>
                  <label>{t('Pulse interval (60 ticks/s)')}<input type="number" name="ionPulseTicks" required min={6} max={180} defaultValue={saved.tripleSkills.ionPulseTicks}/></label>
                </div>
              </div>
            </div>
            <div data-section="BOSSES" hidden={section !== 'BOSSES'}>
              {bossElements.map(element => {
                const boss = saved.elementals[element];
                const field = (name: keyof typeof boss, label: string, min: number, max: number, step: number | 'any' = 1) =>
                  <label>{label}<input type="number" name={`boss.${element}.${name}`} required min={min} max={max}
                    step={step} defaultValue={boss[name]}/></label>;
                return <section key={element} className="td-boss">
                  <strong style={{ color: '#' + elements[element].color.toString(16) }}>
                    <svg width="20" height="20" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d={elements[element].path}/></svg>
                    {t(elementals[element].label)}</strong>
                  {field('speed', t('Speed'), Number.MIN_VALUE, 5000, 'any')}
                  {field('damage', t('Goal damage'), 1, 100)}
                  {field('hpMultiplier', t('Wave HP multiplier'), Number.MIN_VALUE, 10000, 'any')}
                  {element === 'PHYSICAL' && <label>{t('Armor · max HP per hit (%)')}
                    <input type="number" name="armorPercent" required min={0.01} max={100} step="0.01"
                      defaultValue={saved.armorPercent}/></label>}
                  {element === 'NEUTRAL' && <MentorSettings skills={saved.mentorSkills}/>}
                </section>;
              })}
            </div>
            <div data-section="MERCENARIES" hidden={section !== 'MERCENARIES'}>
              {contracts.map(id => <section key={id} className="td-boss">
                <strong><img width="36" height="40" src={itemArt(id)} alt=""/>{t(mercenaries[id].name)}</strong>
                {(['hpMultiplier', 'speed'] as const).map(key => <label key={key}>
                  {key === 'speed' ? t('Speed') : t('Wave HP multiplier')}
                  <input type="number" name={`merc.${id}.${key}`} required min={Number.MIN_VALUE}
                    max={key === 'speed' ? 5000 : 10000} step="any" defaultValue={saved.mercenaries[id][key]}/>
                </label>)}
              </section>)}
            </div>
            <div data-section="TALENTS" hidden={section !== 'TALENTS'}><TalentSettings saved={saved.talents}/></div>
            <div data-section="ITEMS" hidden={section !== 'ITEMS'}><ItemSettings saved={saved.items}/></div>
            <div className="td-waves" hidden={section !== 'WAVES'} data-section="WAVES">
              <WaveEditor initial={snapshot.waves} firstMutation={mutationOdds[0].fromWave}
                onEdit={() => { setSubmitted(false); setTooLarge(false); }}/>
            </div>
          </div>
          <footer>
            {tooLarge ? <span role="alert">{t('Settings are too large. Remove a group or wave to save.')}</span> :
              failed ? <span role="alert">{t('Could not save defense settings.')}</span> :
              <span role="status">{pending ? t('Please wait…') : submitted && t('Saved')}</span>}
            <button type="button" className="secondary" onClick={() => dialog.current?.close()}>{t('Close')}</button>
            <button className="primary" type="submit">{t('Save')}</button>
          </footer>
        </fieldset>
      </form>}
      {!saved && pending && <p role="status">{t('Please wait…')}</p>}
      {!saved && failed && <p role="alert">{t('Could not load defense settings.')}</p>}
    </dialog>
  </>;
}
