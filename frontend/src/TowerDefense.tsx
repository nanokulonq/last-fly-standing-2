import { useEffect, useRef, useState, type ComponentType, type ReactNode } from 'react';
import { t } from './i18n.mjs';
import { disconnect, send, useGame } from './store';
import { enemyKey, isMercenary, categories, elements, elementals, itemKeys, itemArt, passive, untargeted, type ItemAim, enemyElements, towerArt, levelsFor, catalog, missingElement, requiredElements, comboId, comboLevels, purchaseKeys, overlapsThermal, type Combo, flies, formatAmount, goldRates, slowLevels, isInspection, type Choice, type DefenseRoom, type Element, type FlyClass, useDefense } from './defense';
import { auraInfo, basicInfo, branchName, ElementalInfo, freezeChance, goldLabel, gunInfo, skillInfo, slowLabel, stoneInfo } from './DefenseSkills';
import { DefenseChat } from './DefenseChat';
import { DefenseGuide, interestTiers } from './DefenseGuide';
import { Incoming, MercenaryList, MercenaryPicker, Tapes } from './DefenseMercenaries';
import { Inventory, RewardPicker, ExchangeReel, ArenaPicker, itemName } from './DefenseItems';
import { DefenseSettings } from './DefenseSettings';
import { mountDefense } from './DefenseArena';
import { colors, loadDefenseArt } from './DefenseArt';
import { FlyPortrait } from './Classes';
import { MutationInfo } from './DefenseMutations';
import { FishingGame } from './FishingGame';
import './defense.css';
import { TalentTree, TalentAction } from './DefenseTalentTree';
import { priceFor, towerRange } from './defenseTalents';

function unlockHint(element: Element) {
  return t`Use the ${branchName(element)} orb and defeat ${t(elementals[element].label)}`;
}

function badgeColor(element: Element | 'NONE') {
  return '#' + (element === 'NONE' ? enemyElements.NONE : elements[element]).color.toString(16);
}

function Emblem({ element }: { element: Element }) {
  return <svg viewBox="0 0 24 24" width="21" height="21" aria-hidden="true">
    <path d={elements[element].path} fill={badgeColor(element)}/>
  </svg>;
}

function ClassPicker({ flyClass }: { flyClass: FlyClass }) {
  const current = flies[flyClass];
  return <section className="td-skins">
    <div><h2>{t('Choose your class')}</h2><strong style={{ color: badgeColor(current.element) }}>{t(current.name)} · {t(elements[current.element].name)}</strong></div>
    <div role="group" aria-label={t('Choose your class')}>
      {(Object.keys(flies) as FlyClass[]).map(id => {
        const { name, skin, element } = flies[id];
        return <button key={id} type="button" aria-pressed={flyClass === id} aria-label={t(name)} title={t(name)}
          style={{ color: badgeColor(element) }}
          onClick={() => { if (flyClass !== id) send({ type: 'class', class: id }); }}>
          <FlyPortrait name={skin}/><Emblem element={element}/>
        </button>;
      })}
    </div>
    <small>{t('Start with your own element. Defeat summoned bosses to unlock more towers.')}</small>
  </section>;
}

type DefenseProps = { room: DefenseRoom; musicVolume: ReactNode };

function DefenseResults({ results, localId }: { results: NonNullable<DefenseRoom['matchResults']>; localId: number }) {
  type Metric = 'damageDealt' | 'goldEarned';
  const [sort, setSort] = useState<{ metric: Metric; descending: boolean }>({ metric: 'damageDealt', descending: true });
  const rows = [...results].sort((a, b) => (a[sort.metric] - b[sort.metric]) * (sort.descending ? -1 : 1));
  function header(metric: Metric, label: string) {
    const current = sort.metric === metric;
    return <th scope="col" aria-sort={current ? (sort.descending ? 'descending' : 'ascending') : undefined}>
      <button onClick={event => {
        setSort({ metric, descending: !current || !sort.descending });
        event.currentTarget.closest('.td-results')?.scrollTo(0, 0);
      }}>{label}<span aria-hidden="true">{current ? (sort.descending ? '↓' : '↑') : '↕'}</span></button>
    </th>;
  }
  return <div className="td-results" tabIndex={0} role="region" aria-label={t('Match statistics')}>
    <table>
      <thead><tr>
        <th scope="col">{t('Player')}</th>
        {header('damageDealt', t('Damage'))}
        {header('goldEarned', t('Gold earned'))}
        <th scope="col">{t('Fishing')}<small>{t('Caught / possible')}</small></th>
      </tr></thead>
      <tbody>{rows.map(player => <tr key={player.id} className={player.id === localId ? 'td-local' : undefined}>
        <th scope="row">{player.name}<small>{t`Team ${player.team + 1}`}{player.id === localId && <> · {t('You')}</>}</small></th>
        <td>{formatAmount(player.damageDealt)}</td>
        <td>{formatAmount(player.goldEarned)}</td>
        <td>{player.catches} / {player.fishingChances}</td>
      </tr>)}</tbody>
    </table>
  </div>;
}

export function DefenseLobby({ room, invite, musicVolume }: DefenseProps & { invite: ReactNode }) {
  const id = useGame(s => s.id);
  const host = id === room.host;
  const flyClass = room.players.find(p => p.id === id)!.flyClass;
  useEffect(() => { void loadDefenseArt().catch(() => {}); }, []);
  return <main className="lobby">
    <div className="page-heading lobby-heading td-heading">
      <h1>Tower Defense</h1>
      <DefenseGuide rules={room.rules}/>
      {musicVolume}
    </div>
    <div className="lobby-layout">
      <aside className="room-panel panel td-invite">
        <div className="panel-heading"><h2>{t('Players')}</h2><span className="count">{room.players.length} / {room.areas.length * room.rules.teamSize}</span></div>
        {invite}
        <ClassPicker flyClass={flyClass}/>
        <DefenseSettings towers={room.rules.towers} flyClass={flyClass}/>
      </aside>
      <section className="setup-panel panel td-setup">
        <div className="td-team-heading">
          <h2>{t('Choose a team')}</h2>
          <button className="secondary" disabled={!host} onClick={() => send({ type: 'shuffle' })}
            title={host ? t('Shuffle players into pairs') : t('Only the host can do that.')}>
            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
              <path d="M3 6h2c5 0 9 12 14 12h2m-3-3 3 3-3 3M3 18h2c2 0 3-2 5-4m4-5c2-2 3-3 5-3h2m-3-3 3 3-3 3"/>
            </svg>
            {t('Shuffle')}
          </button>
        </div>
        <p>{t('Defend the central exit against waves from both doors. Each player has their own gold. You can start solo.')}</p>
        <div className="td-teams">
          {room.areas.map((_, team) => {
            const members = room.players.filter(p => p.team === team);
            const mine = members.some(p => p.id === id);
            return <button key={team} aria-pressed={mine} disabled={mine || members.length >= room.rules.teamSize}
              onClick={() => send({ type: 'team', team })}>
              <strong>{t`Team ${team + 1}`}</strong>
              {Array.from({ length: room.rules.teamSize }, (_, i) => {
                const p = members[i];
                return <span key={i}>{p ? <><FlyPortrait name={flies[p.flyClass].skin}/><b>{p.name}</b>{p.id === id && t('(you)')}{p.id === room.host && <small>{t('HOST')}</small>}</> : <>＋ {t('Empty slot')}</>}</span>;
              })}
            </button>;
          })}
        </div>
        <div className="start-section"><div><strong>{host ? t('Squad ready?') : t('Waiting for the host')}</strong>
          <p>{t('Right-click to move or hold to follow the cursor · Q/W/E/R/T/Y to choose towers · Middle-drag to pan · Scroll to zoom')}</p></div>
          <div className="td-start-actions">
            <button className="secondary" disabled={!host} onClick={() => send({ type: 'start', training: true })}
              title={t('Each player starts with 100,000 gold.')}>{t('Start training')}</button>
            <button className="primary" disabled={!host} onClick={() => send({ type: 'start' })}>{t('Start match ')} ▶</button>
          </div>
        </div>
      </section>
    </div>
  </main>;
}

type Confirmation = ComponentType<{ onCancel: () => void; onConfirm: () => void }>;

function Gold({ amount, compact = false }: { amount: number; compact?: boolean }) {
  const value = formatAmount(amount);
  const label = t`${value} gold`;
  return <b title={compact ? label : undefined}>
    <svg width="20" height="20" viewBox="0 0 20 20" aria-hidden="true">
      <circle cx="10" cy="10" r="9" fill="#e49a32" stroke="#ffe293" strokeWidth="1.5"/>
      <circle cx="10" cy="10" r="6.5" fill="#ffd266" stroke="#b87722"/>
      <path d="M10 5 13.5 10 10 15 6.5 10Z" fill="#aa691e"/>
    </svg>{compact ? value : label}
  </b>;
}

function GoldMeter({ player }: { player: DefenseRoom['players'][number] }) {
  const elapsed = useDefense(s => (player.interestPercent ? s.tick : s.room?.frame.tick ?? 0) - player.interestStart);
  const seconds = Math.ceil((player.interestTicks - elapsed) / 60);
  return <div className="td-bank">
    <Gold amount={player.gold}/>
    <div className="td-interest" title={interestTiers()}>
      <div><span>{t('Interest')} {player.interestPercent}%</span><b>+{formatAmount(player.interest)}</b><time>{player.interestPercent ? t`${seconds}s` : t('Frozen')}</time></div>
      <progress aria-label={t('Interest')} max={player.interestTicks} value={elapsed}/>
    </div>
  </div>;
}

function SpectatorRoster({ room, focus }: { room: DefenseRoom; focus: (team: number) => void }) {
  const [open, setOpen] = useState(() => !matchMedia('(max-width: 650px), (max-height: 530px)').matches);
  const players = room.players.filter(p => p.team >= 0).sort((a, b) => a.team - b.team);
  return <aside className="td-roster">
    <button aria-expanded={open} onClick={() => setOpen(!open)}>
      {t('Players')} · {players.length}<span aria-hidden="true">{open ? '▴' : '▾'}</span>
    </button>
    {open && <ul>{players.map(player => <li key={player.id} data-out={!room.areas[player.team].hp}>
      <button title={t`Team ${player.team + 1}`} aria-label={t`Team ${player.team + 1}`}
        style={{ color: '#' + colors[player.team].toString(16) }} onClick={() => focus(player.team)}>
        {player.team + 1}
      </button>
      <div>
        <strong title={player.name}>{player.name}</strong>
        <Gold amount={player.gold} compact/>
        {!player.online && <small>{t('Offline')}</small>}
        {!room.areas[player.team].hp && <small>{t('Goal destroyed')}</small>}
      </div>
      <div className="td-slots">{itemKeys.map((key, i) =>
        <SpectatorSlot key={key} player={player} index={i}/>)}</div>
    </li>)}</ul>}
  </aside>;
}

function SpectatorSlot({ player, index }: { player: DefenseRoom['players'][number]; index: number }) {
  const item = player.inventory[index];
  const locked = item && (player.locked?.includes(item) || player.lockedContracts?.includes(index));
  const ready = item ? player.cooldowns?.[item] ?? 0 : 0;
  const cooldown = useDefense(s => Math.max(0, Math.ceil((ready - s.tick) / 60)));
  const label = item ? itemName(item) + (locked ? ' · ' + t('Available next wave') : '') : t('Empty slot');
  return <span title={label}>
    {item ? <img draggable={false} src={itemArt(item)} alt={label}/> : <span aria-label={label}>–</span>}
    {(locked || cooldown > 0) && <em>{locked ? '⌛' : cooldown}</em>}
  </span>;
}

function Orb({ element }: { element: Element }) {
  return <span className="td-orb" style={{ color: badgeColor(element) }}><Emblem element={element}/></span>;
}

function OrbShop({ room, me, close }: { room: DefenseRoom; me: DefenseRoom['players'][number]; close: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [contracts, setContracts] = useState(false);
  const s = room.rules.balance.talents;
  const discount = me.talents?.branch === 'ECONOMY' ? s.economyOrb : me.talents?.branch === 'MAGIC' ? s.magicOrb : 0;
  const prices = room.rules.balance.orbCosts.map(cost => Math.round(cost * (100 - discount) / 100));
  const cost = prices[me.orbPurchases];
  useEffect(() => { dialog.current?.showModal(); }, []);
  return <dialog ref={dialog} className="td-shop panel" aria-labelledby="td-shop-title" onCancel={close}
    onClick={event => {
      if (event.target !== event.currentTarget) return;
      const rect = event.currentTarget.getBoundingClientRect();
      if (event.clientX < rect.left || event.clientX > rect.right || event.clientY < rect.top || event.clientY > rect.bottom)
        close();
    }}>
    <div className="td-shop-title">
      <h2 id="td-shop-title">{contracts ? t('Mercenaries') : t('Summoning orbs')}</h2>
      {contracts ? <Tapes amount={room.areas[me.team].tapes}/> : <b>{t`${formatAmount(me.gold)} gold`}</b>}
      <button className="text-button" aria-label={t('Close')} onClick={close}>✕</button>
    </div>
    <div className="td-guide-nav td-shop-tabs">
      <button aria-pressed={!contracts} onClick={() => setContracts(false)}>{t('Summoning orbs')}</button>
      <button aria-pressed={contracts} onClick={() => setContracts(true)} disabled={room.wave < 5}>
        {t('Mercenaries')}{room.wave < 5 && ' · ' + t('Opens on wave 5')}
      </button>
    </div>
    {contracts ? <MercenaryList balance={room.rules.balance} shop={{ room, me }}/> : <>
    <p>{t('Press Z, X, C, 1, 2 or 3, then click near an entrance to summon a boss. Defeat it to unlock its towers.')}</p>
    <ol className="td-prices" aria-label={t('Orb prices by purchase order (gold)')}>
      {prices.map((price, index) => <li key={index} aria-current={index === me.orbPurchases ? 'step' : undefined}>
        <span>{t`Purchase ${index + 1}`}</span>
        <b>{index < me.orbPurchases && '✓ '}{t`${formatAmount(price)} gold`}</b>
      </li>)}
    </ol>
    {categories.map(element => {
      const slot = me.inventory.indexOf(element);
      const status = me.unlocked.includes(element) ? t('Unlocked') : me.summoned.includes(element) ? t('Summoned')
        : slot >= itemKeys.length ? t('Backpack') : slot >= 0 ? t`In slot ${itemKeys[slot]}` : null;
      const boss = elementals[element];
      return <section key={element}>
        <Orb element={element}/>
        <div>
          <strong style={{ color: badgeColor(element) }}>{branchName(element)} · {t(boss.label)}</strong>
          <ElementalInfo element={element} balance={room.rules.balance}/>
        </div>
        {status ? <span role="status">{status}</span> :
          <button className="secondary" disabled={cost === undefined || me.gold < cost || !me.inventory.includes(null)}
            aria-label={t`Buy orb · ${branchName(element)}`}
            onClick={() => send({ type: 'buyOrb', epoch: room.epoch, element })}>
            {t`${formatAmount(cost)} gold`}
          </button>}
      </section>;
    })}
    </>}
    <button className="primary" onClick={close}>{t('Back to battle')}</button>
  </dialog>;
}

export function DefenseMatch({ room, Confirmation, musicVolume }: DefenseProps & { Confirmation: Confirmation }) {
  const id = useGame(s => s.id);
  const connected = useGame(s => s.connected);
  const countdown = useDefense(s => s.countdown);
  const [choice, setChoice] = useState<Choice>(null);
  const [aim, setAim] = useState<ItemAim | null>(null);
  const [talents, setTalents] = useState(false);
  const [seen, setSeen] = useState(false);
  const [hunting, setHunting] = useState(false);
  const [copy, setCopy] = useState(false);
  function select(choice: Choice) {
    setAim(null);
    setHunting(false);
    if (!choice || isInspection(choice)) setCopy(false);
    if (choice && typeof choice === 'object' && !isInspection(choice)) {
      const live = useDefense.getState().room!;
      const me = live.players.find(p => p.id === id)!;
      const stats = live.rules.balance;
      const range = levelsFor(stats, choice)[me.talents?.freeLevel ? stats.talents.freeLevels : 0].range;
      choice = { ...choice, range: towerRange(live, id, range) };
    }
    setChoice(choice);
  }
  const [hovered, setHovered] = useState<Combo>();
  const category = typeof choice === 'string' ? choice : null;
  const options = category ? catalog(room.rules.towers, category) : [];
  const preview = hovered && options.find(tower => comboId(tower) === hovered);
  const selected = typeof choice === 'object' && !isInspection(choice) ? choice : null;
  useEffect(() => setHovered(undefined), [category]);
  const [confirm, setConfirm] = useState(false);
  const [shop, setShop] = useState(false);
  const [fishing, setFishing] = useState(false);
  const host = room.host === id, ended = room.state !== 'PLAYING';
  const me = room.players.find(p => p.id === id)!;
  const area = room.areas[me.team];
  const active = area?.hp > 0;
  // The server applies the same rule: one connected defender still in the match.
  const canPause = active && !ended && room.players.filter(q => q.online && room.areas[q.team]?.hp > 0).length === 1;
  const paused = !!room.paused;
  const pause = (value: boolean) => send({ type: 'pause', epoch: room.epoch, paused: value });
  const steleCount = area?.walls?.filter(w => w.owner === id).length ?? 0;
  const spinning = useDefense(s => !!me.spin && s.tick < me.spin.until);
  const cleared = room.spawnAt > 0 && area?.kills === area?.waveSize;
  const canvas = useRef<HTMLDivElement>(null);
  const inspected = isInspection(choice) ? choice : null;
  const building = inspected && room.areas[inspected.team].towers.find(b => b.cell === inspected.cell);
  const tower = building && room.rules.towers.find(t => t.id === building.type);
  const combo = tower && comboId(tower);
  const previewId = preview && comboId(preview);
  const selectedId = selected && comboId(selected);
  const balance = room.rules.balance;
  const s = balance.talents, p = me.talents;
  const free = copy && !!p?.freeBuilds;
  const hasSkill = !!p?.ultimate && (p.path === 'CHRONOMANCER' || p.path === 'HUNTER');
  function skill() {
    if (!active || !hasSkill || (p?.readyAt ?? 0) > useDefense.getState().tick) return;
    if (p?.path === 'HUNTER') setHunting(!hunting);
    else send({ type: 'talent', action: 'activate', epoch: room.epoch });
  }
  useEffect(() => { if (p?.ultimate && talents) setSeen(true); }, [p?.ultimate, talents]);
  const describe = (id: Combo) => skillInfo(id, comboLevels(balance, id)[0], balance);
  const { floodPercent, bouncePercent } = balance;
  const owner = room.players.find(player => player.id === building?.owner)?.talents;
  const burnSeconds = balance.burnSeconds * (owner?.branch === 'MAGIC' ? 1 + s.burnDuration / 100 : 1);
  const legendary = building?.legendary;
  const legendFactor = tower && legendary ? { FIRE: s.firePower, WATER: s.waterPower, ELECTRIC: s.electricPower,
    FROST: s.frostPower, PHYSICAL: s.gunPower, NEUTRAL: 1 }[tower.element] : 1;
  const levels = tower && levelsFor(balance, tower);
  const current = building && levels?.[building.level - 1];
  const next = building && levels?.[building.level];
  const gold = tower && goldRates(balance, combo ?? tower.element);
  const slow = tower && slowLevels(balance, combo ?? tower.element);
  const blockedUpgrade = active && tower && next && building && (missingElement(tower, me.unlocked)
    ? t('Element locked.') : tower.dual === 'THERMAL' && overlapsThermal(room, me.team, building.cell, towerRange(room, id, next.range))
      ? t('Thermal Shock ranges must not overlap.') : null);
  const viewedArea = active ? area : room.areas.find(a => a.hp > 0);
  const group = viewedArea?.group ?? 0;
  const normal = room.rules.strongAgainst;
  const strongAgainst = (inspected ? room.areas[inspected.team] : viewedArea)?.inverted
    ? Object.fromEntries(Object.entries(normal).map(([from, to]) => [to, from])) as typeof normal : normal;
  const waveNumber = room.spawnAt ? room.wave + 1 : room.wave;
  const currentEnemy = group ? room.enemyTypes[enemyKey(waveNumber, group)] : room.enemy;
  const enemy = currentEnemy?.element;
  const baseMatchup = (element: Element) => element === 'NEUTRAL' ? .5 : !enemy || enemy === 'NONE' || element === 'PHYSICAL' ? 1 :
    strongAgainst[element] === enemy ? 2 : strongAgainst[enemy] === element ? .5 : 1;
  const matchup = (element: Element) => {
    const base = baseMatchup(element);
    const factor = owner?.branch === 'MAGIC' && base === 2 ? s.advantage / 100 : base;
    if (owner?.primary !== element) return factor;
    return element === 'NEUTRAL' ? s.neutralFactor / 100 : Math.max(1, factor) * (1 + s.primaryPower / 100);
  };
  const multiplier = tower ? matchup(building?.phase ?? tower.element) : 1;
  const price = (cost: number) => tower && building ? priceFor(s, me, tower, cost, building.level + 1) : cost;
  const basePower = (building?.weakness?.factor ?? 1) * (building?.injectionUntil ? balance.items.injectionMultiplier : 1);
  const speed = basePower * (building?.talentSpeed ?? 1);
  const damage = basePower * (building?.talentPower ?? 1);
  const power = damage * (1 + (building?.resonance ?? 0) / 100);
  const hotPower = damage * (1 + (building?.fireResonance ?? 0) / 100);
  const stat = (base: number, factor = power) => base > 0 && base * factor < .01
    ? '<' + formatAmount(.01) : formatAmount(base * factor);
  const nextPower = owner?.ultimate && owner.path === 'PRODUCTION' && building?.level === s.lowLevel
    ? power / (1 + s.lowPower / 100) : power;
  const owned = active && building?.owner === id;
  const aiming = owned && building?.direction !== undefined;
  function action(key: 'Q' | 'E' | 'T') {
    if (!building || !owned || !active || ended || confirm || !connected) return;
    if (key === 'T') {
      if (aiming || combo === 'MINT') return;
      send({ type: 'targetTower', team: me.team, epoch: room.epoch, cell: building.cell,
        targeting: building.targeting === 'FIRST' ? 'NEAREST' : 'FIRST' });
      return;
    }
    if (key === 'Q' && (blockedUpgrade || !next || me.gold < price(next.cost))) return;
    send({ type: key === 'Q' ? 'upgradeTower' : 'sellTower', team: me.team,
      epoch: room.epoch, cell: building.cell, level: building.level });
    if (key === 'E') select(null);
  }
  function activate(slot: number) {
    const item = me.inventory[slot];
    if (!item || slot >= itemKeys.length || passive(item) || !active || ended || confirm || fishing || shop || !connected
        || (item === 'STELE' && steleCount >= room.rules.steleLimit)
        || me.lockedContracts?.includes(slot) || me.locked?.includes(item) || (me.cooldowns?.[item] ?? 0) > useDefense.getState().tick) return;
    select(null);
    if (untargeted(item)) {
      setAim(null);
      send({ type: 'useItem', epoch: room.epoch, slot, item, team: me.team });
      return;
    }
    setAim({ item, slot });
  }
  const controls = useRef({ blocked: false, choice, aim, focus: -1, action, useSlot: activate,
    setAim, talents: () => setTalents(true), hunting, skill, hasSkill, free, seen, fish: () => setFishing(true), shop: () => setShop(true) });
  Object.assign(controls.current, { hunting, skill, hasSkill, free, seen });
  controls.current.useSlot = activate;
  controls.current.aim = aim;
  useEffect(() => {
    if (aim && (me.inventory[aim.slot] !== aim.item || me.lockedContracts?.includes(aim.slot) || me.locked?.includes(aim.item))) setAim(null);
  }, [aim, me]);
  controls.current.action = action;
  controls.current.blocked = !!(aim && isMercenary(aim.item)) || confirm || shop || talents || fishing || ended || !connected || active && paused;
  controls.current.choice = active ? choice : inspected;
  function focus(team: number) {
    if (!active && inspected && inspected.team !== team) select(null);
    controls.current.focus = team;
  }
  useEffect(() => {
    if (confirm || ended || (inspected ? !building : !active)) select(null);
    if (!host || ended) setConfirm(false);
    if (!active || ended || confirm || paused) { setFishing(false); setShop(false); setTalents(false); }
  }, [active, confirm, ended, host, inspected, building, paused]);
  useEffect(() => {
    if (!canPause || !connected) return;
    const key = (event: KeyboardEvent) => {
      if (event.code !== 'KeyP' || event.repeat || event.defaultPrevented || event.ctrlKey || event.metaKey || event.altKey) return;
      if (!paused && controls.current.blocked) return;
      event.preventDefault();
      pause(!paused);
    };
    window.addEventListener('keydown', key);
    return () => window.removeEventListener('keydown', key);
  }, [canPause, connected, paused, room.epoch]);
  useEffect(() => mountDefense(canvas.current!, id, controls.current, select), [id]);

  return <main className="match td-match" data-paused={paused} onContextMenu={e => { e.preventDefault(); setAim(null); }}>
    <div ref={canvas} className="td-canvas" aria-label={t('Tower Defense map')}/>
    {!ended && <><div className="td-top">
      <div className="td-overview">
        <div className="td-info">
          <div className="td-stat">
            <strong>{room.spawnAt > 0 ? t`Wave ${room.wave + 1} in ${countdown}s`
              : room.waveEndsAt > 0 ? t`Wave ${room.wave} · ${countdown}s` : t`Wave ${room.wave}`}</strong>
            {paused && <span>{t('Paused')}</span>}
            {area && <span className="td-life">♥ {area.hp}/{area.maxHp ?? room.rules.goalHp}{!!area.shieldHp && ' 🛡 ' + area.shieldHp}</span>}
          </div>
          {currentEnemy && <span className="td-wave" style={{ color: badgeColor(currentEnemy.element) }}>
            {currentEnemy.element !== 'NONE' && <Emblem element={currentEnemy.element}/>}
            <span>{room.bossWave && <b>{t('Boss')} · </b>}
              {!!room.additionalGroups && <b>{group + 1}/{room.additionalGroups + 1} · </b>}
              {t(currentEnemy.label)} · {t(enemyElements[currentEnemy.element].name)}
            </span>
          </span>}
          {!!room.additionalGroups && room.spawnAt > 0 && <div className="td-wave-order">
            {Array.from({ length: room.additionalGroups }, (_, i) => {
              const next = room.enemyTypes[enemyKey(waveNumber, i + 1)];
              return <span key={i} style={{ color: badgeColor(next.element) }}>{i + 2}. {t(next.label)}</span>;
            })}
          </div>}
          {active && <div className={'td-score' + (cleared ? ' cleared' : '')}>
            <div className="td-stat"><span>{t`Team ${me.team + 1}`} · {t('Kills')}</span><strong>{area.kills}/{area.waveSize}</strong></div>
            {cleared && <div className="td-stat"><span>{t`Wave ${room.wave} cleared`}</span></div>}
          </div>}
          {active && <div className="td-stat"><Tapes amount={area.tapes}/></div>}
          {active && <Incoming area={area} wave={room.wave + 1}/>}
          {(room.mutation || room.nextMutation) && <>
            <MutationInfo wave={waveNumber} id={room.mutation}/>
            <MutationInfo wave={waveNumber + 1} id={room.nextMutation}/>
          </>}
        </div>
        {!active && <SpectatorRoster room={room} focus={focus}/>}
      </div>
      <div className="td-actions">
        {canPause && !paused && <button className="secondary td-pause" onClick={() => pause(true)}><kbd>P</kbd> {t('Pause')}</button>}
        {host && <button className="surrender-button" onClick={() => setConfirm(true)}>{t('Surrender')}</button>}
        {musicVolume}
      </div>
    </div>
    <div className="td-bottom">
      <div className="td-left"><nav className="td-map" aria-label={t('Team areas')}>
        {room.areas.map((a, i) => <button key={i} className={i === me.team ? 'mine' : ''} data-alive={a.hp > 0}
          title={t`Team ${i + 1} · ${a.hp} HP`} onClick={() => focus(i)}>
          {i + 1}<span style={{ width: `${100 * a.hp / (a.maxHp ?? room.rules.goalHp)}%` }}/>
        </button>)}
      </nav><DefenseChat room={room} id={id} controls={controls}/></div>
      {active || building ? <div className="td-tools">
        {active && hasSkill && !choice && !aim && <TalentAction me={me} activate={skill} aiming={hunting}/>}
        {active && <GoldMeter player={me}/>}
        {active && <Inventory room={room} me={me} steleCount={steleCount} aim={aim} activate={activate} cancel={() => setAim(null)}/>}
        {building && tower && <div className="td-options td-inspect">
          <div className="td-built">
            <img src={towerArt(combo ?? tower.element, building.level)} alt=""/>
            <div><strong>{building.legendary ? '♛ ' : building.favorite ? '★ ' : ''}{t(tower.label)} · {t`Level ${building.level}`}</strong>
              {!active && inspected && <small>{t`Team ${inspected.team + 1}`} · {room.players.find(p => p.id === building.owner)?.name}</small>}
              {combo && <small>{requiredElements(tower).map(branchName).join(' + ')}</small>}
              {(tower.triple || requiredElements(tower).some(e => e === 'PHYSICAL' || e === 'NEUTRAL')) && <small style={{ color: badgeColor(tower.element) }}>{t('Damage type')} · {t(elements[tower.element].name)}</small>}
              {tower.dual !== 'THERMAL' && multiplier !== 1 && enemy && <small style={{ color: badgeColor(enemy) }}>
                {t`Against ${t(enemyElements[enemy].name)} ×${formatAmount(multiplier)}`}
              </small>}
              {building.phase && <small style={{ color: badgeColor(building.phase) }}>
                {t('Active phase')} · {t(elements[building.phase].name)}
              </small>}
              {!!building.resonance && <small style={{ color: badgeColor(tower.element) }}>
                {t('Elemental Resonance')} · {t(elements[tower.element].name)} +{building.resonance}%
              </small>}
              {!!building.fireResonance && <small style={{ color: badgeColor('FIRE') }}>
                {t('Elemental Resonance')} · {t('Fire')} +{building.fireResonance}%
              </small>}
              {building.injectionUntil && <small style={{ color: '#81ffc4' }}>{itemName('INJECTION')} ×{balance.items.injectionMultiplier}</small>}
              {building.logicUntil && <small style={{ color: '#6dffb0' }}>{itemName('LOGIC')} ×0 / ×{balance.items.logicMultiplier}</small>}
              {building.weakness && <small style={{ color: '#f2bcff' }}>{t`Nikon · Weakness ×${building.weakness.stacks}`}</small>}
              {combo === 'MINT' && current ? <small>
                {t('Max pools/s')} {stat(current.attacksPerSecond, speed)}
              </small> : tower.dual === 'THERMAL' && current ? <small>
                {t('Frost')} {stat(current.damage * multiplier)} · {t('Fire')} {stat(current.damage * matchup('FIRE'), hotPower)} · {t`${stat(current.attacksPerSecond, speed)} attacks/s`}
              </small> : <small>{t`${stat((legendary && tower.element !== 'NEUTRAL' ? levels![3].damage * legendFactor : (current ?? tower).damage) * multiplier)} damage · ${stat(current?.attacksPerSecond ?? 60 / tower.reloadTicks, speed)} attacks/s`}</small>}
              <small>{t('Attack range')} {towerRange(room, building.owner, (current ?? tower).range)}</small>
              {combo === 'MINT' && <small>{t`Metal · ${building.metal ?? 0}/10`}</small>}
              {current && 'skillDamage' in current && combo && <>
                <small>{skillInfo(combo, current, balance, combo === 'SYNTHESIZER' ? speed : power * (combo === 'THERMAL' ? 1 : multiplier), building.level)}</small>
                {'auraRadius' in current && <small>{auraInfo(current)}</small>}
                {current.effectRadius > 0 && <small>{t('Effect radius')} {current.effectRadius}</small>}
              </>}
              {current && !('skillDamage' in current) && <small>{'critChance' in current ? gunInfo({ ...current, critChance: owner?.primary === 'PHYSICAL' ? s.physicalCrit : current.critChance }) : 'burnDamage' in current
                ? t`${stat((legendary ? balance.fire[3].burnDamage * s.burnPower : current.burnDamage) * multiplier)} burn/s · ${legendary ? balance.fire[3].burnRadius : current.burnRadius} radius · ${burnSeconds}s`
                : !('effectRadius' in current) ? stoneInfo(legendary ? balance.alchemyGold.neutral[3] * s.markPower : balance.alchemyGold.neutral[building.level - 1])
                : tower.element === 'WATER' ? t`Flood · ${legendary ? s.floodDamage : floodPercent}% damage · ${current.effectRadius} radius`
                : tower.element === 'FROST' ? t`Frost · ${bouncePercent}% bounce · ${current.effectRadius} radius`
                : legendary ? t('Map-wide lightning') : t`Thunderstrike · 30% bounce damage · ${current.effectRadius} bounce radius · 0.5s stun`}</small>}
              {!combo && !legendary && slow && <small>{slowLabel(tower.element)} · {slow[building.level - 1]}</small>}
              {legendary && <small>{t('Superweapon')} · {tower.element === 'FIRE' ?
                t`Death blast · ${s.deathBlast}% max HP · ${s.deathRadius} radius` :
                tower.element === 'FROST' ? t`${s.frostBounces} bounces · ${s.frostSlow}% slow` :
                tower.element === 'WATER' ? t`Floods · ${s.floodCount}` :
                t`Targets · ${tower.element === 'ELECTRIC' ? s.electricTargets : tower.element === 'PHYSICAL' ? s.gunTargets : s.markTargets}`}</small>}
            </div>
            <button aria-label={t('Close')} onClick={() => select(null)}>✕</button>
          </div>
          {owned ? <>
            {p?.path === 'GUNSMITH' && !building.favorite && <button className="td-designate"
              onClick={() => send({ type: 'talent', action: 'favorite', target: building.cell, epoch: room.epoch })}>★ {t('Make favorite')}</button>}
            {p?.path === 'GUNSMITH' && p.ultimate && building.favorite && !combo && !legendary &&
              <button className="td-designate" disabled={(p.assignments ?? 0) >= s.legendLimit}
                onClick={() => send({ type: 'talent', action: 'legendary', target: building.cell, epoch: room.epoch })}>♛ {t('Make legendary')}</button>}
            {p?.coupon && <small>{t('Coupon discount %')} · {s.couponDiscount}%</small>}
            {blockedUpgrade && <small>{blockedUpgrade}</small>}
            {next ? <button disabled={!!blockedUpgrade || me.gold < price(next.cost)} onClick={() => action('Q')}>
              <kbd>Q</kbd><img src={towerArt(combo ?? tower.element, building.level + 1)} alt=""/>
              <span>{t`Upgrade to level ${building.level + 1}`}<small>{'burnRadius' in next
                ? t`${stat((legendary ? levels![3].damage * legendFactor : next.damage) * multiplier, nextPower)} damage · ${stat((legendary ? balance.fire[3].burnDamage * s.burnPower : next.burnDamage) * multiplier, nextPower)} burn/s`
                : t`${stat((legendary && tower.element !== 'NEUTRAL' ? levels![3].damage * legendFactor : next.damage) * (tower.dual === 'THERMAL' ? 1 : multiplier), nextPower)} damage · ${towerRange(room, id, next.range)} range`}</small>
                <small>{combo === 'MINT' ? t('Max pools/s') + ' ' + stat(next.attacksPerSecond, speed) : t`${stat(next.attacksPerSecond, speed)} attacks/s`}</small>
                {'critChance' in next && <small>{t`Crit ${owner?.primary === 'PHYSICAL' ? s.physicalCrit : next.critChance}% ×${formatAmount(next.critPercent / 100)}`}</small>}
                {combo === 'CRUCIBLE' && 'skillDamage' in next && <small>{t('Pool DPS')} · {stat(next.skillDamage * multiplier)}</small>}
                {gold && <small>{goldLabel(combo ?? tower.element)} · {legendary ? gold[3] * s.markPower : gold[building.level]}%</small>}
                {!legendary && !combo && tower.element === 'ELECTRIC' && 'effectRadius' in next && <small>{t('Bounce radius')} {next.effectRadius}</small>}
                {slow && !legendary && <small>{slowLabel(combo ?? tower.element)} · {slow[building.level]}</small>}
                {combo === 'HYDROCANNON' && <small>{t('Push distance (map units)')} · {balance.engineerSkills.pushDistance[building.level]}</small>}
                {combo === 'CRYOCANNON' && <small>{t`Freeze chance · ${freezeChance[building.level]}%`}</small>}
                {combo === 'FLAMETHROWER' && <small>{t`Napalm · +${balance.engineerSkills.napalmPercent[building.level]}% fire damage per stack`}</small>}
                {'auraRadius' in next && <small>{t('Elemental Resonance')} +{next.bonusPercent}% · {t('Aura radius')} {next.auraRadius}</small>}</span>
              <b>{t`${formatAmount(price(next.cost))} gold`}</b>
            </button> : <small>{t('Maximum level')}</small>}
            {!aiming && combo !== 'MINT' && <button className="td-targeting" aria-pressed={building.targeting === 'FIRST'} onClick={() => action('T')}>
              <kbd>T</kbd><span>{t('Targeting')}<small>{building.targeting === 'FIRST'
                ? t('First target · until it leaves range') : t('Nearest enemy')}</small></span>
            </button>}
            <button className="td-sell" onClick={() => action('E')}>
              <kbd>E</kbd><span>{area.fullRefund ? t('Sell (100%)') : p?.branch === 'ECONOMY' ? t`Sell (${s.refund}%)` : t('Sell (80%)')}</span><b>+{t`${formatAmount(building.refund)} gold`}</b>
            </button>
          </> : active ? <small>{t('Only the owner can change this tower.')}</small> :
            building.direction === undefined && combo !== 'MINT' && <small>{t('Targeting')} · {building.targeting === 'FIRST'
              ? t('First target · until it leaves range') : t('Nearest enemy')}</small>}
        </div>}
        {category && !!p?.freeBuilds && <button className="td-copy" aria-pressed={free} onClick={() => setCopy(!free)}>
          {t('Use free build')} · {p.freeBuilds} {free && '✓'}</button>}
        {category && p?.freeLevel && <small>{t('Free levels on first build')} +{s.freeLevels}</small>}
        {category && <div className="td-options td-catalog">
          <div className="td-catalog-list">{options.map((tower, i) => {
            const locked = missingElement(tower, me.unlocked);
            const id = comboId(tower);
            const others = requiredElements(tower).filter(e => e !== category);
            const skill = id && describe(id);
            return <div key={tower.id} onPointerEnter={() => setHovered(id)} onPointerLeave={() => setHovered(undefined)}
              title={locked ? unlockHint(locked) : undefined}>
              <button disabled={!!locked || me.gold < (free ? 0 : priceFor(s, me, tower))} onClick={() => select(tower)}
                onFocus={() => setHovered(id)} onBlur={() => setHovered(undefined)} aria-description={skill}>
                <kbd>{purchaseKeys[i]}</kbd><img src={towerArt(id ?? category, 1)} alt=""/>
                <span>{t(tower.label)}
                  <small>{id === 'MINT' ? t`${tower.damage} damage every ${formatAmount(balance.mintPool.intervalSeconds)}s`
                    : t`${tower.damage} damage · ${formatAmount(60 / tower.reloadTicks)} attacks/s`}</small>
                  {id && <small>{others.map(e => <span key={e} style={{ color: badgeColor(e) }}>
                    {me.unlocked.includes(e) ? '+ ' : '🔒 '}{branchName(e)} </span>)}</small>}
                </span>
                <b>{t`${(free ? 0 : priceFor(s, me, tower))} gold`}</b>
              </button>
            </div>;
          })}</div>
          {preview && previewId ? <div className="td-skill-preview">
            <small>{describe(previewId)}</small>
            {previewId === 'SYNTHESIZER' ? <small>
              {auraInfo(balance.synthesizer[0])}
            </small> : <small style={{ color: badgeColor(preview.element) }}>
              {t('Damage type')} · {t(elements[preview.element].name)}
              {preview.element === 'NEUTRAL' && ' ×' + (p?.primary === 'NEUTRAL' ? s.neutralFactor / 100 : .5)}
              {preview.dual === 'THERMAL' && ' / ' + t('Fire')}
              {['ACID', 'CRUCIBLE', 'STEAM', 'TIDE', 'STORM', 'CYCLONE', 'ION'].includes(previewId) &&
                ' · ' + t`${comboLevels(balance, previewId)[0].effectRadius} radius · 3s`}
            </small>}
          </div> : <div className="td-skill-preview">
            <small>{basicInfo(category, balance)}</small>
            {p?.primary === category ? <small>{t('Absolute Element')} · ×{category === 'NEUTRAL' ? s.neutralFactor / 100 : 1 + s.primaryPower / 100}</small> :
              category === 'NEUTRAL' ? <small>{t('Neutral damage · ×0.5 against all enemies')}</small> :
              category === 'PHYSICAL' ? <small>{t('Physical damage · ×1 against every element')}</small> :
              <small>×{p?.branch === 'MAGIC' ? s.advantage / 100 : 2} {t(elements[strongAgainst[category]].name)} · ×{p?.primary === category ? 1 : .5} {t(elements[categories.find(e => e !== 'PHYSICAL' && e !== 'NEUTRAL' && strongAgainst[e] === category)!].name)}</small>}
          </div>}
        </div>}
        {selected && selectedId && <small>{t(selected.label)} · {describe(selectedId)}</small>}
        {!building && <div className="td-categories">
          {categories.map(e => <button key={e} disabled={!me.unlocked.includes(e)}
            title={me.unlocked.includes(e) ? branchName(e) : unlockHint(e)}
            aria-pressed={category === e || !!selected && requiredElements(selected).includes(e)}
            style={{ color: badgeColor(e) }} onClick={() => select(category === e ? null : e)}>
            {me.unlocked.includes(e) ? !category && <kbd>{hasSkill && e === 'ELECTRIC' ? '⇧Q' : elements[e].key}</kbd> :
              <svg width="16" height="18" viewBox="0 0 16 18" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
                <rect x="2" y="8" width="12" height="9" rx="2"/><path d="M4 8V5a4 4 0 0 1 8 0v3M8 11v3"/>
              </svg>}<Emblem element={e}/><span>{branchName(e)}</span>
          </button>)}
        </div>}
        <small>{hunting ? t('Select an enemy · RMB to cancel') : aim ? itemName(aim.item) + ' · ' + (aim.from ? t('Choose a free cell · RMB to cancel') : aim.item === 'WRENCH' ? t('Choose your tower · RMB to cancel')
          : t('LMB to use · RMB to cancel')) : aiming ? t('Right-click to aim · Esc to deselect') : building ? t('Esc or right-click to deselect') : selected ? t('Click a free cell · Esc or right-click to cancel') : category ? t('Choose a tower · Esc or right-click to cancel') : t('Click a tower to select · Hold RMB to move · Middle-drag to pan · Scroll to zoom')}</small>
      </div> : <div className="td-watch"><strong>{area ? t('Goal destroyed · Spectating') : t('Spectating · You’ll play next match')}</strong>
        <small>{t('Click a tower to see its stats')}</small></div>}
    </div></>}
    {active && !ended && !paused && !confirm && !talents && !shop && !fishing && (aim && isMercenary(aim.item)
      ? <MercenaryPicker room={room} me={me} aim={aim} cancel={() => setAim(null)}/>
      : aim?.item === 'HANDS'
      ? <ArenaPicker room={room} me={me} aim={aim} cancel={() => setAim(null)}/>
      : me.offer?.length && !aim && !spinning && <RewardPicker key={me.offer.join()} room={room} me={me}/>)}
    {spinning && me.spin && active && !ended && <ExchangeReel key={me.spin.until} spin={me.spin}/>}
    {talents && active && !ended && <TalentTree room={room} me={me} close={() => setTalents(false)}/>}
    {shop && active && !ended && <OrbShop room={room} me={me} close={() => setShop(false)}/>}
    {fishing && active && !ended && <FishingGame room={room} solo={room.players.filter(q => q.team === me.team).length === 1} bonus={p?.branch === 'ADVENTURE' ? s.fishBonus : 0} doubleCatch={area.doubleCatch} charges={me.charges} onClose={() => setFishing(false)}/>}
    {paused && canPause && !confirm && <div className="results-backdrop"><section className="panel td-paused" role="dialog" aria-modal="true" aria-label={t('Paused')}>
      <h2>{t('Paused')}</h2>
      <button className="primary" autoFocus onClick={() => pause(false)}><kbd>P</kbd> {t('Resume')}</button>
    </section></div>}
    {confirm && host && !ended && <Confirmation onCancel={() => setConfirm(false)} onConfirm={() => {
      setConfirm(false); send({ type: 'surrender' });
    }}/>}
    {ended && <div className="results-backdrop"><section className="panel td-end">
      <h2>{t('Defeat')}</h2><p>Tower Defense · {room.training && <>{t('Training')} · </>}{t`Wave ${room.wave}`}</p>
      {room.matchResults && <DefenseResults results={room.matchResults} localId={id}/>}
      <ClassPicker flyClass={me.flyClass}/>
      <DefenseSettings towers={room.rules.towers} flyClass={me.flyClass}/>
      {host ? <div className="result-actions">
        <button className="secondary" onClick={() => send({ type: 'lobby' })}>{t('Back to lobby')}</button>
        <button className="primary" onClick={() => send({ type: 'start', training: room.training })}>{t('Play again ')} ↻</button>
      </div> : <p>{t('Waiting for the host')}</p>}
      <div className="result-music">{musicVolume}</div>
      <button className="text-button" onClick={() => disconnect()}>{t('Leave room')}</button>
    </section></div>}
  </main>;
}
