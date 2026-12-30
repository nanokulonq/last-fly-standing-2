import { useRef, useState, type CSSProperties } from 'react';
import { elements, elementals, formatAmount, isMercenary, mercenaries, isOrb, itemArt, itemKeys, passive, rewards, useDefense,
  type DefenseBalance, type DefenseRoom, type Item, type ItemAim, type Reward } from './defense';
import { t } from './i18n.mjs';
import { send } from './store';

type Player = DefenseRoom['players'][number];
type Settings = DefenseBalance['items'];

export function itemName(item: Item) {
  if (isMercenary(item)) return t(mercenaries[item].name);
  switch (item) {
    case 'BAIT': return t('Combat bait');
    case 'HONEY': return t('Armavir honey jar');
    case 'COIN': return t('Mentor’s coin');
    case 'MEDAL': return t('Goy+ medal');
    case 'ROD': return t('Zhukov’s spinning rod');
    case 'TORPEDO': return t('Mentor’s torpedo');
    case 'HANDS': return t('Shitty hands');
    case 'ORDER': return t('Teahouse order');
    case 'INJECTION': return t('TRT injection');
    case 'DEPOSITS': return t('Deposit freeze');
    case 'LOGIC': return t('Boolean logic');
    case 'KEYCLOAK': return t('Gaycloak');
    case 'STELE': return t('Stele “Lord, help us survive this deadly love”');
    case 'ROADMAP': return t('1C roadmap');
    case 'EXCHANGE': return t('IMOEX exchange');
    case 'PLATING': return t('Smart plating');
    case 'CIGAR': return t('Mentor’s cigar');
    case 'WRENCH': return t('Vlad’s wrench');
    case 'GEYSERBEAM': return t('Geyserbeam');
    default: return t`${t(elements[item].name)} orb`;
  }
}

export function itemDescription(item: Item, rules: DefenseRoom['rules']) {
  if (isMercenary(item)) return t(mercenaries[item].skill);
  const v = rules.balance.talents;
  if (item === 'BAIT') return t`Draw enemies within ${v.baitRadius} to the bait. ${v.baitHp} HP, lasts ${v.baitSeconds}s.`;
  const s = rules.balance.items;
  switch (item) {
    case 'HONEY': return t`For ${s.honeyDuration}s, slow enemies by ${s.honeySlow}% and increase damage taken by ${s.honeyVulnerability}%. Radius ${s.honeyRadius}. Cooldown ${s.honeyCooldown}s.`;
    case 'COIN': return t`Multiply interest payments by ${s.coinMultiplier}.`;
    case 'MEDAL': return t`Each of your max-level towers cuts the interest interval by ${formatAmount(s.medalSeconds)}s, up to ${formatAmount(s.medalCap)}s.`;
    case 'ROD': return t`A missed catch still pays out ${s.rodChance}% of the time.`;
    case 'TORPEDO': return t`Hit enemies within ${s.torpedoRadius} for ${s.torpedoDamage}% of their max HP. Cooldown ${s.torpedoCooldown}s.`;
    case 'HANDS': return t('Double the next wave at both doors of one opposing arena. Extra enemies give no gold or Alchemy income.');
    case 'ORDER': return t('Upgrade one of your towers by one level for free. Cannot target a max-level tower.');
    case 'INJECTION': return t`Multiply damage and attack speed of your tower by ${s.injectionMultiplier} for ${s.injectionDuration}s. Excludes the Mint. Cooldown ${s.injectionCooldown}s.`;
    case 'DEPOSITS': return t`Pause interest payments. Towers and upgrades cost ${s.discount}% less.`;
    case 'LOGIC': return t`For ${s.logicDuration}s, each shot of your tower deals ×${s.logicMultiplier} damage with a ${s.logicChance}% chance and none otherwise. Cooldown ${s.logicCooldown}s.`;
    case 'KEYCLOAK': return t`Lock the shared doors. They take no damage for ${s.keycloakDuration}s. Cooldown ${s.keycloakCooldown}s.`;
    case 'STELE': return t`Block the road until enemies destroy the stele. Up to ${rules.steleLimit} per player at a time. ${s.steleHp} HP. Cooldown ${s.steleCooldown}s.`;
    case 'ROADMAP': return t`Only one player per team can equip this for the rest of the match. Caps door HP at ${s.roadmapHp} even after repairs and multiplies the team's kill rewards by ${s.roadmapMultiplier}.`;
    case 'EXCHANGE': return t('Spin the reel and swap this item for a random unclaimed reward in your backpack.');
    case 'PLATING': return t`Restore ${s.platingHp} HP to the shared doors every ${s.platingInterval}s. With a 1C roadmap equipped, repairs stop at ${s.roadmapHp} HP.`;
    case 'CIGAR': return t`Fill your map with smoke. All enemies on it are slowed by ${s.cigarSlow}% for ${s.cigarDuration}s. Cooldown ${s.cigarCooldown}s.`;
    case 'WRENCH': return t`Move your tower to a free cell with all its upgrades. Cooldown ${s.wrenchCooldown}s.`;
    case 'GEYSERBEAM': return t`Scare enemies within ${s.geyserbeamRadius}. They run back for ${s.geyserbeamDuration}s. Cooldown ${s.geyserbeamCooldown}s.`;
    default: return t`Summon ${t(elementals[item].label)} at the entrance closest to your cursor. Defeat the boss to unlock this element.`;
  }
}

export function itemKind(item: Item) {
  if (item === 'ROADMAP') return t('Special item');
  return passive(item) ? t('Passive item') : isOrb(item) || isMercenary(item) || item === 'BAIT' || item === 'ORDER' || item === 'HANDS' || item === 'EXCHANGE'
    ? t('Single use') : t('Active item');
}

type Props = { room: DefenseRoom; me: Player; aim: ItemAim | null; cancel: () => void };
function teamHasRoadmap(room: DefenseRoom, team: number) {
  return room.players.some(p => p.team === team && p.inventory.slice(0, itemKeys.length).includes('ROADMAP'));
}

export function Inventory({ room, me, steleCount, aim, cancel, activate }: Props & { steleCount: number; activate: (slot: number) => void }) {
  const drag = useRef<{ slot: number; item: Item } | null>(null);
  const [over, setOver] = useState(-1);
  const [hover, setHover] = useState(-1);
  const tick = useDefense(s => s.tick);
  const hovered = me.inventory[hover];
  const roadmapActive = teamHasRoadmap(room, me.team);
  const spinning = me.spin && tick < me.spin.until ? me.spin.item : null;
  function slotButton(stored: Item | null, i: number) {
    // Keep the prize secret and in place until the reel stops.
    const secret = stored !== null && stored === spinning;
    const item = secret ? null : stored;
    const fixed = secret || item === 'ROADMAP' && i < itemKeys.length;
    function canDrop(source: typeof drag.current) {
      if (!source || fixed || source.slot === i) return false;
      return !roadmapActive || !(source.item === 'ROADMAP' && i < itemKeys.length || item === 'ROADMAP' && source.slot < itemKeys.length);
    }
    const key = itemKeys[i];
    const locked = item && (me.locked?.includes(item) || me.lockedContracts?.includes(i));
    const atLimit = item === 'STELE' && steleCount >= room.rules.steleLimit;
    const cooldown = item ? Math.ceil(((me.cooldowns?.[item] ?? 0) - tick) / 60) : 0;
    const label = item ? itemName(item) : t('Empty slot');
    return <button key={i} aria-label={(key || t('Backpack') + ' ' + (i + 1 - itemKeys.length)) + ' · ' + label}
      aria-pressed={aim?.slot === i} data-over={over === i} data-locked={!!locked || atLimit} draggable={!!item && !fixed}
      onMouseEnter={() => setHover(i)} onMouseLeave={() => setHover(-1)} onFocus={() => setHover(i)} onBlur={() => setHover(-1)}
      onDragStart={e => {
        if (!item || fixed) return;
        cancel();
        drag.current = { slot: i, item };
        e.dataTransfer.effectAllowed = 'move';
        e.dataTransfer.setData('text/plain', item);
        setHover(-1);
      }}
      onDragOver={e => { if (canDrop(drag.current)) { e.preventDefault(); setOver(i); } }}
      onDragLeave={() => setOver(-1)}
      onDragEnd={() => { drag.current = null; setOver(-1); }}
      onDrop={e => {
        e.preventDefault();
        const source = drag.current;
        if (source && canDrop(source))
          send({ type: 'moveItem', epoch: room.epoch, ...source, to: i, other: item ?? '' });
        setOver(-1);
      }}
      onClick={() => { if (key) activate(i); }}>
      {item ? <img draggable={false} src={itemArt(item)} alt=""/> : secret ? <i>?</i> : <span/>}
      {key && <kbd>{key}</kbd>}
      {key && (locked || cooldown > 0 ? <b>{locked ? '⌛' : cooldown}</b>
        : item === 'STELE' && <b>{steleCount}/{room.rules.steleLimit}</b>)}
    </button>;
  }
  return <div className="td-inventory">
    <div className="td-equipped"><div role="group" aria-label={t('Inventory')}>{me.inventory.slice(0, itemKeys.length).map(slotButton)}</div>
      <small>{t('Drag to swap · Ready next wave')}</small></div>
    <div className="td-pack">
      <div role="group" aria-label={t('Backpack')}>{me.inventory.slice(itemKeys.length).map((item, i) => slotButton(item, i + itemKeys.length))}</div>
      <small>{t('Backpack')}</small>
    </div>
    {hovered && hovered !== spinning && !drag.current && <div role="tooltip" className="td-item-tip">
      <strong>{itemName(hovered)} · {itemKind(hovered)}</strong>
      {itemDescription(hovered, room.rules)}
      {hovered === 'ROADMAP' ? hover >= itemKeys.length && <em>{roadmapActive ? t('Your team already has a 1C roadmap equipped.')
        : t('Drag to Z, X, C, 1, 2 or 3 to apply. This cannot be undone.')}</em>
        : hover >= itemKeys.length ? <em>{t('In backpack · Equip to use next wave.')}</em>
        : (me.locked?.includes(hovered) || me.lockedContracts?.includes(hover)) && <em>{t('Available next wave')}</em>}
    </div>}
  </div>;
}

export function RewardPicker({ room, me }: Pick<Props, 'room' | 'me'>) {
  const [hidden, setHidden] = useState(false);
  const full = !me.inventory.includes(null);
  const packed = !me.inventory.slice(itemKeys.length).includes(null);
  return <section className="td-rewards" data-folded={hidden}>
    <button className="td-reward-title" onClick={() => setHidden(!hidden)} aria-expanded={!hidden}>
      {t('Choose a reward')} {hidden ? '▾' : '▴'}
    </button>
    {!hidden && <>
      {full && <p>{t('Free a slot to claim your reward.')}</p>}
      <div>{me.offer?.map(item => <button key={item} disabled={full || item === 'ROADMAP' && packed}
        onClick={() => send({ type: 'chooseItem', item, epoch: room.epoch })}>
        <img src={itemArt(item)} alt=""/><span>{itemKind(item)}</span><strong>{itemName(item)}</strong>
        <small>{item === 'ROADMAP' && teamHasRoadmap(room, me.team) ? t('Your team already has a 1C roadmap equipped.')
          : itemDescription(item, room.rules)}</small>
      </button>)}</div>
    </>}
  </section>;
}

/** The server has already drawn the prize. The strip only reveals it. */
export function ExchangeReel({ spin }: { spin: NonNullable<Player['spin']> }) {
  const others = rewards.filter(item => item !== spin.item && item !== 'EXCHANGE');
  const strip = [...Array.from({ length: 24 }, (_, i) => others[(i * 7 + spin.start) % others.length]), spin.item];
  return <section className="td-reel panel" role="status" aria-label={itemName('EXCHANGE')}
    style={{ '--spin': `${(spin.until - spin.start) / 60}s`, '--cells': strip.length - 1 } as CSSProperties}>
    <strong>IMOEX</strong>
    <svg viewBox="0 0 300 40" aria-hidden="true"><path d="M0 30 25 22 45 33 70 12 95 25 120 8 150 28 175 15 200 32 230 10 260 20 300 4"/></svg>
    <div><ul>{strip.map((item, i) => <li key={i}><img src={itemArt(item)} alt=""/></li>)}</ul></div>
  </section>;
}

export function ArenaPicker({ room, me, aim, cancel }: Props) {
  const targets = room.areas.flatMap((area, team) => area.hp > 0 && team !== me.team && !area.doubleNext ? [team] : []);
  return <div className="td-arenas" onClick={event => { if (event.target === event.currentTarget) cancel(); }}>
    <section className="panel" role="dialog" aria-label={t('Choose an enemy arena')}>
      <strong><img src={itemArt('HANDS')} alt=""/>{t('Choose an enemy arena')}</strong>
      {targets.map(team => <button className="secondary" key={team} onClick={() => {
        send({ type: 'useItem', epoch: room.epoch, team, ...aim });
        cancel();
      }}>
        {t`Team ${team + 1}`} · {room.players.filter(p => p.team === team).map(p => p.name).join(' + ')}
      </button>)}
      {!targets.length && <p>{t('No eligible enemy arenas')}</p>}
      <button className="text-button" onClick={cancel}>{t('Cancel')}</button>
    </section>
  </div>;
}

export function ItemSettings({ saved }: { saved: Settings }) {
  const field = (name: keyof Settings, label: string, max: number, min = 1, step = 1) =>
    <label key={name}>{label}<input type="number" name={`item.${name}`} required
      min={min} max={max} step={step} defaultValue={saved[name]}/></label>;
  const group = (item: Reward, ...fields: React.ReactNode[]) =>
    <section className="td-general td-item-settings"><strong><img src={itemArt(item)} alt=""/>{itemName(item)}</strong>
      <div>{fields}</div></section>;
  return <>
    {group('HONEY', field('honeyCooldown', t('Cooldown (s)'), 600), field('honeyDuration', t('Duration (s)'), 60),
      field('honeyRadius', t('Effect radius'), 5000), field('honeySpeed', t('Flight speed'), 10000, 100),
      field('honeySlow', t('Slow (%)'), 100, 0), field('honeyVulnerability', t('Extra damage taken (%)'), 500, 0))}
    {group('TORPEDO', field('torpedoCooldown', t('Cooldown (s)'), 600), field('torpedoRadius', t('Effect radius'), 5000),
      field('torpedoSpeed', t('Flight speed'), 10000, 100), field('torpedoDamage', t('Damage (% max HP)'), 100))}
    {group('INJECTION', field('injectionCooldown', t('Cooldown (s)'), 600), field('injectionDuration', t('Duration (s)'), 600),
      field('injectionMultiplier', t('Damage and attack speed ×'), 12))}
    {group('LOGIC', field('logicCooldown', t('Cooldown (s)'), 600), field('logicDuration', t('Duration (s)'), 600),
      field('logicMultiplier', t('Damage ×'), 100), field('logicChance', t('Chance of a boosted shot (%)'), 100, 0))}
    {group('KEYCLOAK', field('keycloakCooldown', t('Cooldown (s)'), 600), field('keycloakDuration', t('Duration (s)'), 600))}
    {group('STELE', field('steleCooldown', t('Cooldown (s)'), 600), field('steleHp', t('Stele HP'), 10000))}
    {group('GEYSERBEAM', field('geyserbeamCooldown', t('Cooldown (s)'), 600), field('geyserbeamDuration', t('Duration (s)'), 60),
      field('geyserbeamRadius', t('Effect radius'), 5000))}
    {group('CIGAR', field('cigarCooldown', t('Cooldown (s)'), 600), field('cigarDuration', t('Duration (s)'), 600),
      field('cigarSlow', t('Slow (%)'), 100, 0))}
    {group('WRENCH', field('wrenchCooldown', t('Cooldown (s)'), 600))}
    {group('EXCHANGE', field('exchangeDuration', t('Reel duration (s)'), 10))}
    {group('PLATING', field('platingInterval', t('Repair interval (s)'), 600), field('platingHp', t('HP restored'), 100))}
    {group('ROADMAP', field('roadmapHp', t('Doors HP left'), 100), field('roadmapMultiplier', t('Kill gold ×'), 10))}
    {group('COIN', field('coinMultiplier', t('Interest ×'), 10))}
    {group('MEDAL', field('medalSeconds', t('Reduction per tower (s)'), 60, .1, .1),
      field('medalCap', t('Maximum reduction (s)'), 60, .1, .1))}
    {group('ROD', field('rodChance', t('Payout on miss (%)'), 100, 0))}
    {group('DEPOSITS', field('discount', t('Discount (%)'), 100, 0))}
  </>;
}
