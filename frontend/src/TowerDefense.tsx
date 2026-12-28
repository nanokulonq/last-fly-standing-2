import { useEffect, useRef, useState, type ComponentType, type ReactNode } from 'react';
import { t } from './i18n.mjs';
import { disconnect, send, useGame } from './store';
import { categories, elements, elementals, itemKeys, passive, towerPrice, type ItemAim, enemyElements, towerArt, levelsFor, catalog, missingElement, requiredElements, comboId, comboLevels, type DefenseBalance, purchaseKeys, overlapsThermal, type Combo, type ComboLevel, type GunLevel, flies, formatAmount, type Choice, type DefenseRoom, type Element, type FlyClass, useDefense } from './defense';
import { Inventory, RewardPicker, ArenaPicker, itemName } from './DefenseItems';
import { DefenseSettings } from './DefenseSettings';
import { mountDefense } from './DefenseArena';
import { loadDefenseArt } from './DefenseArt';
import { FlyPortrait } from './Classes';
import { FishingGame } from './FishingGame';
import './defense.css';

const freezeChance = [2, 5, 10, 15];

function gunInfo(level: GunLevel) {
  return t`Single target · ${level.critChance}% chance to deal ${level.critPercent}% damage.`;
}

function stoneInfo(tier: number) {
  return t`Philosopher’s Stone · Hits refresh your 5s mark. If the enemy dies, you earn an extra ${tier * 50}% of its bounty whoever kills it.`;
}

function skillInfo(type: Combo, level: ComboLevel, { tripleSkills: skills, mintPool }: DefenseBalance, factor = 1, tier = 1) {
  const skill = formatAmount(level.skillDamage * factor);
  const burn = formatAmount(level.burnDamage * factor);
  switch (type) {
    case 'CRUCIBLE': return t`Gold Rush · Burns nearby enemies for ${burn}/s. Each second adds 5% bounty for you, up to 50%. Death leaves a burning pool.`;
    case 'STATUE': return t`Gilding · Each layer slows by 5%. Five layers stun for 1.5s unless immune. A shattered statue pays you 50% extra and deals ${skill} shard damage.`;
    case 'ELECTROLYSIS': return t('Metal Ionization · Lightning chains to up to 5 targets. Each hit pays you 10% of the bounty, up to 50% per enemy. Kill rewards stay intact.');
    case 'ACID': return t`Corrosion · Acid deals ${skill} every 0.5s. Each second increases all incoming damage by 5%, up to 30%. Lasts 3s after leaving.`;
    case 'MINT': return t`Golden pool · Every 10 nearby deaths pay you 20% of their total bounty. Waits for the nearest enemy in range, then creates a pool that deals ${formatAmount(level.damage * factor)} physical damage every ${formatAmount(mintPool.intervalSeconds)}s for ${mintPool.durationSeconds}s.`;
    case 'FLAMETHROWER': return t`Overheat · Burns for ${burn}/s. Cone damage rises by 20% each second to +100%. After 5s the barrel cools for 1.5s.`;
    case 'CRYOCANNON': return t`Brittleness · Slows by 30%. A ${freezeChance[tier - 1]}% chance to freeze for 3s. Frozen enemies take double damage and resist freezing for 2s after thawing.`;
    case 'RAILGUN': return t('Electromagnetic Acceleration · Pierces the entire line. Each enemy adds 30% damage to subsequent hits, up to +300%.');
    case 'HYDROCANNON': return t('Water Hammer · Pierces in a line. After 3s under the jet, enemies are pushed back along their route, at most once every 5s.');
    case 'SYNTHESIZER': return t`Elemental Resonance · Every 5s switch between mass slow, chain stuns, water splash (+${skill}) and burning (${burn}/s).`;
    case 'INSTABILITY': return t`Cascade Reaction · Slow, burn for ${burn}/s, then charge. All three trigger a ${skill} damage blast and a 1s stun.`;
    case 'CYCLONE': return t`Ice Cyclone · A 3s moving storm slows enemies inside. Each enemy adds one strike/s, up to ${skills.cycloneMaxRate}. Each strike deals ${skill}.`;
    case 'GEYSER': return t`Eruption · Electric damage or death shatters the obsidian shell, dealing ${skill} damage to nearby enemies.`;
    case 'ION': return t`Ionization · Gas deals ${skill} every ${formatAmount(skills.ionPulseTicks / 60)}s for 3s. Each death adds ${skills.ionBonusPercent}% damage and 0.5s, up to ${skills.ionMaxStacks} times.`;
    case 'THERMAL': return t`Three cold/hot pairs deal ${skill}% max HP. Hits refresh the 5s timer. Ranges cannot overlap.`;
    case 'SUPERCONDUCTOR': return t`Cryo Discharge · Slows on hit. Every 4th charge deals +${skill} damage and stuns for 1.5s.`;
    case 'TIDE': return t('Permafrost · Ice slows up to 60%, then briefly freezes enemies.');
    case 'PLASMA': return t`Overload · Every 5th hit stuns, explodes for ${skill} and ignites neighbors for ${burn}/s.`;
    case 'STORM': return t`Conductivity · Every 0.5s, lightning deals ${skill} damage and briefly stuns up to 3 wet enemies.`;
    case 'STEAM': return t`Cascade · Steam deals ${skill} damage every 0.5s and burns for ${burn}/s after exit.`;
  }
}

function branchName(element: Element) {
  return element === 'NEUTRAL' ? t('Alchemist') : element === 'PHYSICAL' ? t('Engineer') : t(elements[element].name);
}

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

export function DefenseLobby({ room, invite, musicVolume }: DefenseProps & { invite: ReactNode }) {
  const id = useGame(s => s.id);
  const host = id === room.host;
  const flyClass = room.players.find(p => p.id === id)!.flyClass;
  useEffect(() => { void loadDefenseArt().catch(() => {}); }, []);
  return <main className="lobby">
    <div className="page-heading lobby-heading"><h1>Tower Defense</h1>{musicVolume}</div>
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

function GoldMeter({ player }: { player: DefenseRoom['players'][number] }) {
  const elapsed = useDefense(s => (player.interestPercent ? s.tick : s.room?.frame.tick ?? 0) - player.interestStart);
  const seconds = Math.ceil((player.interestTicks - elapsed) / 60);
  return <div className="td-bank">
    <b><svg width="20" height="20" viewBox="0 0 20 20" aria-hidden="true">
      <circle cx="10" cy="10" r="9" fill="#e49a32" stroke="#ffe293" strokeWidth="1.5"/>
      <circle cx="10" cy="10" r="6.5" fill="#ffd266" stroke="#b87722"/>
      <path d="M10 5 13.5 10 10 15 6.5 10Z" fill="#aa691e"/>
    </svg>{t`${formatAmount(player.gold)} gold`}</b>
    <div className="td-interest">
      <div><span>{t('Interest')} {player.interestPercent}%</span><b>+{formatAmount(player.interest)}</b><time>{player.interestPercent ? t`${seconds}s` : t('Frozen')}</time></div>
      <progress aria-label={t('Interest')} max={player.interestTicks} value={elapsed}/>
    </div>
  </div>;
}

function Orb({ element }: { element: Element }) {
  return <span className="td-orb" style={{ color: badgeColor(element) }}><Emblem element={element}/></span>;
}

function OrbShop({ room, me, close }: { room: DefenseRoom; me: DefenseRoom['players'][number]; close: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const prices = room.rules.balance.orbCosts;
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
      <h2 id="td-shop-title">{t('Summoning orbs')}</h2>
      <b>{t`${formatAmount(me.gold)} gold`}</b>
      <button className="text-button" aria-label={t('Close')} onClick={close}>✕</button>
    </div>
    <p>{t('Press Z, X or C, then click near an entrance to summon a boss. Defeat it to unlock its towers.')}</p>
    <ol className="td-prices" aria-label={t('Orb prices by purchase order (gold)')}>
      {prices.map((price, index) => <li key={index} aria-current={index === me.orbPurchases ? 'step' : undefined}>
        <span>{t`Purchase ${index + 1}`}</span>
        <b>{index < me.orbPurchases && '✓ '}{t`${formatAmount(price)} gold`}</b>
      </li>)}
    </ol>
    {categories.map(element => {
      const { hpMultiplier, damage } = room.rules.balance.elementals[element];
      const skills = room.rules.balance.mentorSkills;
      const slot = me.inventory.indexOf(element);
      const status = me.unlocked.includes(element) ? t('Unlocked') : me.summoned.includes(element) ? t('Summoned')
        : slot >= 3 ? t('Backpack') : slot >= 0 ? t`In slot ${itemKeys[slot]}` : null;
      const boss = elementals[element];
      return <section key={element}>
        <Orb element={element}/>
        <div>
          <strong style={{ color: badgeColor(element) }}>{branchName(element)} · {t(boss.label)}</strong>
          {boss.element === 'NEUTRAL' ? <>
            <small>{t`Adaptation · Every ${skills.hits} consecutive hits of one element grant +${skills.resistancePercent}% resistance to it, up to ${skills.capPercent}%. Each hit refreshes the ${skills.resistanceSeconds}s timer. Excludes physical and neutral damage.`}</small>
            <small>{t`AI Transformation · On damage, disables towers within ${skills.pulseRadius} units for ${skills.disableSeconds}s. Cooldown ${skills.cooldownSeconds}s.`}</small>
            <small>{t`Future Mentees · On the first lethal hit, jumps ${skills.jumpTiles} tiles ahead with ${skills.revivePercent}% HP.`}</small>
          </> : <small>{t(boss.skill, formatAmount(room.rules.balance.armorPercent))}</small>}
          <small>{t`Wave HP ×${formatAmount(hpMultiplier)} · ${damage} goal damage`}</small>
        </div>
        {status ? <span role="status">{status}</span> :
          <button className="secondary" disabled={cost === undefined || me.gold < cost || !me.inventory.includes(null)}
            aria-label={t`Buy orb · ${branchName(element)}`}
            onClick={() => send({ type: 'buyOrb', epoch: room.epoch, element })}>
            {t`${formatAmount(cost)} gold`}
          </button>}
      </section>;
    })}
    <button className="primary" onClick={close}>{t('Back to battle')}</button>
  </dialog>;
}

export function DefenseMatch({ room, Confirmation, musicVolume }: DefenseProps & { Confirmation: Confirmation }) {
  const id = useGame(s => s.id);
  const connected = useGame(s => s.connected);
  const countdown = useDefense(s => s.countdown);
  const [choice, setChoice] = useState<Choice>(null);
  const [aim, setAim] = useState<ItemAim | null>(null);
  function select(choice: Choice) { setAim(null); setChoice(choice); }
  const [hovered, setHovered] = useState<Combo>();
  const category = typeof choice === 'string' ? choice : null;
  const options = category ? catalog(room.rules.towers, category) : [];
  const preview = hovered && options.find(tower => comboId(tower) === hovered);
  const selected = typeof choice === 'object' ? choice : null;
  const { strongAgainst } = room.rules;
  useEffect(() => setHovered(undefined), [category]);
  const [confirm, setConfirm] = useState(false);
  const [shop, setShop] = useState(false);
  const [fishing, setFishing] = useState(false);
  const host = room.host === id, ended = room.state !== 'PLAYING';
  const me = room.players.find(p => p.id === id)!;
  const area = room.areas[me.team];
  const active = area?.hp > 0;
  const cleared = room.spawnAt > 0 && area?.kills === area?.waveSize;
  const canvas = useRef<HTMLDivElement>(null);
  const building = area?.towers.find(b => b.cell === choice);
  const tower = building && room.rules.towers.find(t => t.id === building.type);
  const combo = tower && comboId(tower);
  const previewId = preview && comboId(preview);
  const selectedId = selected && comboId(selected);
  const balance = room.rules.balance;
  const describe = (id: Combo) => skillInfo(id, comboLevels(balance, id)[0], balance);
  const { fire, burnSeconds, floodPercent, bouncePercent } = balance;
  const levels = tower && levelsFor(balance, tower);
  const current = building && levels?.[building.level - 1];
  const next = building && levels?.[building.level];
  const blockedUpgrade = tower && next && building && (missingElement(tower, me.unlocked)
    ? t('Element locked.') : tower.dual === 'THERMAL' && overlapsThermal(room, me.team, building.cell, next.range)
      ? t('Thermal Shock ranges must not overlap.') : null);
  const enemy = room.enemy?.element;
  const matchup = (element: Element) => element === 'NEUTRAL' ? .5 : !enemy || enemy === 'NONE' || element === 'PHYSICAL' ? 1 :
    strongAgainst[element] === enemy ? 2 : strongAgainst[enemy] === element ? .5 : 1;
  const multiplier = tower ? matchup(building?.phase ?? tower.element) : 1;
  const price = (cost: number) => towerPrice(cost, me.discount);
  const speed = (building?.weakness?.factor ?? 1) * (building?.injectionUntil ? balance.items.injectionMultiplier : 1);
  const power = speed * (1 + (building?.resonance ?? 0) / 100);
  const hotPower = speed * (1 + (building?.fireResonance ?? 0) / 100);
  const stat = (base: number, factor = power) => base > 0 && base * factor < .01
    ? '<' + formatAmount(.01) : formatAmount(base * factor);
  const owned = building?.owner === id;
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
    if (!item || slot >= 3 || passive(item) || !active || ended || confirm || fishing || shop || !connected
        || me.locked?.includes(item) || (me.cooldowns?.[item] ?? 0) > useDefense.getState().tick) return;
    setChoice(null);
    setAim({ item, slot });
  }
  const controls = useRef({ blocked: false, choice, aim, focus: -1, action, useSlot: activate,
    fish: () => setFishing(true), shop: () => setShop(true) });
  controls.current.useSlot = activate;
  controls.current.aim = aim;
  useEffect(() => {
    if (aim && (me.inventory[aim.slot] !== aim.item || me.locked?.includes(aim.item))) setAim(null);
  }, [aim, me]);
  controls.current.action = action;
  controls.current.blocked = confirm || shop || fishing || ended || !connected;
  controls.current.choice = active ? choice : null;
  useEffect(() => {
    if (!active || confirm || ended || (typeof choice === 'number' && !building)) select(null);
    if (!host || ended) setConfirm(false);
    if (!active || ended || confirm) { setFishing(false); setShop(false); }
  }, [active, confirm, ended, host, choice, building]);
  useEffect(() => mountDefense(canvas.current!, id, controls.current, select), [id]);

  return <main className="match td-match" onContextMenu={e => { e.preventDefault(); setAim(null); }}>
    <div ref={canvas} className="td-canvas" aria-label={t('Tower Defense map')}/>
    {!ended && <><div className="td-top">
      <div className="td-info">
        <div className="td-stat">
          <strong>{room.spawnAt > 0 ? t`Wave ${room.wave + 1} in ${countdown}s`
            : room.waveEndsAt > 0 ? t`Wave ${room.wave} · ${countdown}s` : t`Wave ${room.wave}`}</strong>
          {area && <span className="td-life">♥ {area.hp}/{room.rules.goalHp}</span>}
        </div>
        {room.enemy && <span className="td-wave" style={{ color: badgeColor(room.enemy.element) }}>
          {room.enemy.element !== 'NONE' && <Emblem element={room.enemy.element}/>}
          {room.bossWave && <b>{t('Boss')} · </b>}{t(room.enemy.label)} · {t(enemyElements[room.enemy.element].name)}
        </span>}
        {active && <div className={'td-score' + (cleared ? ' cleared' : '')}>
          <div className="td-stat"><span>{t`Team ${me.team + 1}`} · {t('Kills')}</span><strong>{area.kills}/{area.waveSize}</strong></div>
          {cleared && <div className="td-stat"><span>{t`Wave ${room.wave} cleared`}</span></div>}
        </div>}
      </div>
      <div className="td-actions">
        {host && <button className="surrender-button" onClick={() => setConfirm(true)}>{t('Surrender')}</button>}
        {musicVolume}
      </div>
    </div>
    <div className="td-bottom">
      <nav className="td-map" aria-label={t('Team areas')}>
        {room.areas.map((a, i) => <button key={i} className={i === me.team ? 'mine' : ''} data-alive={a.hp > 0}
          title={t`Team ${i + 1} · ${a.hp} HP`} onClick={() => { controls.current.focus = i; }}>
          {i + 1}<span style={{ width: `${100 * a.hp / room.rules.goalHp}%` }}/>
        </button>)}
      </nav>
      {active ? <div className="td-tools">
        <GoldMeter player={me}/>
        <Inventory room={room} me={me} aim={aim} activate={activate} cancel={() => setAim(null)}/>
        {building && tower && <div className="td-options td-inspect">
          <div className="td-built">
            <img src={towerArt(combo ?? tower.element, building.level)} alt=""/>
            <div><strong>{t(tower.label)} · {t`Level ${building.level}`}</strong>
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
              {building.weakness && <small style={{ color: '#f2bcff' }}>{t`Nikon · Weakness ×${building.weakness.stacks}`}</small>}
              {combo === 'MINT' && current ? <small>
                {t('Max pools/s')} {stat(current.attacksPerSecond, speed)}
              </small> : tower.dual === 'THERMAL' && current ? <small>
                {t('Frost')} {stat(current.damage * multiplier)} · {t('Fire')} {stat(current.damage * matchup('FIRE'), hotPower)} · {t`${stat(current.attacksPerSecond, speed)} attacks/s`}
              </small> : <small>{t`${stat((current ?? tower).damage * multiplier)} damage · ${stat(current?.attacksPerSecond ?? 60 / tower.reloadTicks, speed)} attacks/s`}</small>}
              <small>{t('Attack range')} {(current ?? tower).range}</small>
              {combo === 'MINT' && <small>{t`Metal · ${building.metal ?? 0}/10`}</small>}
              {current && 'skillDamage' in current && combo && <>
                <small>{skillInfo(combo, current, balance, combo === 'SYNTHESIZER' ? speed : power * (combo === 'THERMAL' ? 1 : multiplier), building.level)}</small>
                {'auraRadius' in current && <small>{t`Matching towers within ${current.auraRadius} gain +${current.bonusPercent}% damage. Only the strongest aura applies. Excludes synthesizers.`}</small>}
                {current.effectRadius > 0 && <small>{t('Effect radius')} {current.effectRadius}</small>}
              </>}
              {current && !('skillDamage' in current) && <small>{'critChance' in current ? gunInfo(current) : 'burnDamage' in current
                ? t`${stat(current.burnDamage * multiplier)} burn/s · ${current.burnRadius} radius · ${burnSeconds}s`
                : !('effectRadius' in current) ? stoneInfo(building.level)
                : tower.element === 'WATER' ? t`Flood · ${floodPercent}% damage · ${current.effectRadius} radius`
                : tower.element === 'FROST' ? t`Frost · ${bouncePercent}% bounce · ${current.effectRadius} radius`
                : t`Thunderstrike · 30% damage to neighbors · 0.5s stun · ${current.effectRadius} radius`}</small>}
            </div>
            <button aria-label={t('Close')} onClick={() => select(null)}>✕</button>
          </div>
          {owned ? <>
            {blockedUpgrade && <small>{blockedUpgrade}</small>}
            {next ? <button disabled={!!blockedUpgrade || me.gold < price(next.cost)} onClick={() => action('Q')}>
              <kbd>Q</kbd><img src={towerArt(combo ?? tower.element, building.level + 1)} alt=""/>
              <span>{t`Upgrade to level ${building.level + 1}`}<small>{'burnRadius' in next
                ? t`${stat(next.damage * multiplier)} damage · ${stat(next.burnDamage * multiplier)} burn/s`
                : t`${stat(next.damage * (tower.dual === 'THERMAL' ? 1 : multiplier))} damage · ${next.range} range`}</small>
                <small>{combo === 'MINT' ? t('Max pools/s') + ' ' + stat(next.attacksPerSecond, speed) : t`${stat(next.attacksPerSecond, speed)} attacks/s`}</small>
                {'critChance' in next && <small>{t`Crit ${next.critChance}% ×${formatAmount(next.critPercent / 100)}`}</small>}
                {!combo && tower.element === 'NEUTRAL' && <small>{t('Philosopher’s Stone')} +{(building.level + 1) * 50}%</small>}
                {combo === 'CRYOCANNON' && <small>{t`Freeze chance · ${freezeChance[building.level]}%`}</small>}
                {'auraRadius' in next && <small>{t('Elemental Resonance')} +{next.bonusPercent}% · {t('Aura radius')} {next.auraRadius}</small>}</span>
              <b>{t`${formatAmount(price(next.cost))} gold`}</b>
            </button> : <small>{t('Maximum level')}</small>}
            {!aiming && combo !== 'MINT' && <button className="td-targeting" aria-pressed={building.targeting === 'FIRST'} onClick={() => action('T')}>
              <kbd>T</kbd><span>{t('Targeting')}<small>{building.targeting === 'FIRST'
                ? t('First target · until it leaves range') : t('Nearest enemy')}</small></span>
            </button>}
            <button className="td-sell" onClick={() => action('E')}>
              <kbd>E</kbd><span>{t('Sell (80%)')}</span><b>+{t`${formatAmount(building.refund)} gold`}</b>
            </button>
          </> : <small>{t('Only the owner can change this tower.')}</small>}
        </div>}
        {category && <div className="td-options td-catalog">
          <div className="td-catalog-list">{options.map((tower, i) => {
            const locked = missingElement(tower, me.unlocked);
            const id = comboId(tower);
            const others = requiredElements(tower).filter(e => e !== category);
            const skill = id && describe(id);
            return <div key={tower.id} onPointerEnter={() => setHovered(id)} onPointerLeave={() => setHovered(undefined)}
              title={locked ? unlockHint(locked) : undefined}>
              <button disabled={!!locked || me.gold < price(tower.cost)} onClick={() => select(tower)}
                onFocus={() => setHovered(id)} onBlur={() => setHovered(undefined)} aria-description={skill}>
                <kbd>{purchaseKeys[i]}</kbd><img src={towerArt(id ?? category, 1)} alt=""/>
                <span>{t(tower.label)}
                  <small>{id === 'MINT' ? t`${tower.damage} damage every ${formatAmount(balance.mintPool.intervalSeconds)}s`
                    : t`${tower.damage} damage · ${formatAmount(60 / tower.reloadTicks)} attacks/s`}</small>
                  {id && <small>{others.map(e => <span key={e} style={{ color: badgeColor(e) }}>
                    {me.unlocked.includes(e) ? '+ ' : '🔒 '}{branchName(e)} </span>)}</small>}
                </span>
                <b>{t`${price(tower.cost)} gold`}</b>
              </button>
            </div>;
          })}</div>
          {preview && previewId ? <div className="td-skill-preview">
            <small>{describe(previewId)}</small>
            {previewId === 'SYNTHESIZER' ? <small>
              {t`Matching towers within ${balance.synthesizer[0].auraRadius} gain +${balance.synthesizer[0].bonusPercent}% damage. Only the strongest aura applies. Excludes synthesizers.`}
            </small> : <small style={{ color: badgeColor(preview.element) }}>
              {t('Damage type')} · {t(elements[preview.element].name)}
              {preview.element === 'NEUTRAL' && ' ×0.5'}
              {preview.dual === 'THERMAL' && ' / ' + t('Fire')}
              {['ACID', 'CRUCIBLE', 'STEAM', 'TIDE', 'STORM', 'CYCLONE', 'ION'].includes(previewId) &&
                ' · ' + t`${comboLevels(balance, previewId)[0].effectRadius} radius · 3s`}
            </small>}
          </div> : <div className="td-skill-preview">
            {category === 'FIRE' && <small>{t`Repeat hits ignite the target and nearby enemies for ${fire[0].burnDamage} damage/s for ${burnSeconds}s.`}</small>}
            {category === 'WATER' && <small>{t`Flood hits the impact area after 0.5s for ${floodPercent}% damage.`}</small>}
            {category === 'ELECTRIC' && <small>{t('Thunderstrike stuns the target and its two nearest neighbors for 0.5s. Each neighbor takes 30% damage. Hits cannot extend the stun. Each enemy resists new stuns for 2s after it ends.')}</small>}
            {category === 'FROST' && <small>{t`Frost bounces to two neighbors for ${bouncePercent}% damage. All hits slow by 30% for 3s.`}</small>}
            {category === 'NEUTRAL' ? <><small>{stoneInfo(1)}</small><small>{t('Neutral damage · ×0.5 against all enemies')}</small></> :
              category === 'PHYSICAL' ? <><small>{gunInfo(balance.physical[0])}</small>
              <small>{t('Physical damage · ×1 against every element')}</small></> :
              <small>×2 {t(elements[strongAgainst[category]].name)} · ×0.5 {t(elements[categories.find(e => e !== 'PHYSICAL' && e !== 'NEUTRAL' && strongAgainst[e] === category)!].name)}</small>}
          </div>}
        </div>}
        {selected && selectedId && <small>{t(selected.label)} · {describe(selectedId)}</small>}
        {!building && <div className="td-categories">
          {categories.map(e => <button key={e} disabled={!me.unlocked.includes(e)}
            title={me.unlocked.includes(e) ? branchName(e) : unlockHint(e)}
            aria-pressed={category === e || !!selected && requiredElements(selected).includes(e)}
            style={{ color: badgeColor(e) }} onClick={() => select(category === e ? null : e)}>
            {me.unlocked.includes(e) ? !category && <kbd>{elements[e].key}</kbd> :
              <svg width="16" height="18" viewBox="0 0 16 18" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
                <rect x="2" y="8" width="12" height="9" rx="2"/><path d="M4 8V5a4 4 0 0 1 8 0v3M8 11v3"/>
              </svg>}<Emblem element={e}/><span>{branchName(e)}</span>
          </button>)}
        </div>}
        <small>{aim ? itemName(aim.item) + ' · ' + t('LMB to use · RMB to cancel') : aiming ? t('Right-click to aim · Esc to deselect') : building ? t('Esc or right-click to deselect') : selected ? t('Click a free cell · Esc or right-click to cancel') : category ? t('Choose a tower · Esc or right-click to cancel') : t('Click a tower to select · Hold RMB to move · Middle-drag to pan · Scroll to zoom')}</small>
      </div> : <strong className="td-watch">{area ? t('Goal destroyed · Spectating') : t('Spectating · You’ll play next match')}</strong>}
    </div></>}
    {active && !ended && !confirm && !shop && !fishing && (aim?.item === 'HANDS'
      ? <ArenaPicker room={room} me={me} aim={aim} cancel={() => setAim(null)}/>
      : me.offer?.length && !aim && <RewardPicker key={me.offer.join()} room={room} me={me}/>)}
    {shop && active && !ended && <OrbShop room={room} me={me} close={() => setShop(false)}/>}
    {fishing && active && !ended && <FishingGame room={room} charges={me.charges} onClose={() => setFishing(false)}/>}
    {confirm && host && !ended && <Confirmation onCancel={() => setConfirm(false)} onConfirm={() => {
      setConfirm(false); send({ type: 'surrender' });
    }}/>}
    {ended && <div className="results-backdrop"><section className="panel td-end">
      <h2>{t('Defeat')}</h2><p>Tower Defense · {room.training && <>{t('Training')} · </>}{t`Wave ${room.wave}`}</p>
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
