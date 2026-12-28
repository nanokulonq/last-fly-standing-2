import { useRef, useState } from 'react';
import { elements, elementals, formatAmount, isOrb, itemArt, itemKeys, passive, useDefense,
  type DefenseBalance, type DefenseRoom, type Item, type ItemAim, type Reward } from './defense';
import { t } from './i18n.mjs';
import { send } from './store';

type Player = DefenseRoom['players'][number];
type Settings = DefenseBalance['items'];

export function itemName(item: Item) {
  switch (item) {
    case 'HONEY': return t('Armavir honey jar');
    case 'COIN': return t('Mentor’s coin');
    case 'MEDAL': return t('Goy+ medal');
    case 'ROD': return t('Zhukov’s spinning rod');
    case 'TORPEDO': return t('Mentor’s torpedo');
    case 'HANDS': return t('Shitty hands');
    case 'ORDER': return t('Teahouse order');
    case 'INJECTION': return t('TRT injection');
    case 'DEPOSITS': return t('Deposit freeze');
    default: return t`${t(elements[item].name)} orb`;
  }
}

export function itemDescription(item: Item, s: Settings) {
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
    default: return t`Summon ${t(elementals[item].label)} at the entrance closest to your cursor. Defeat the boss to unlock this element.`;
  }
}

export function itemKind(item: Item) {
  return passive(item) ? t('Passive item') : isOrb(item) || item === 'ORDER' || item === 'HANDS'
    ? t('Single use') : t('Active item');
}

type Props = { room: DefenseRoom; me: Player; aim: ItemAim | null; cancel: () => void };
export function Inventory({ room, me, aim, cancel, activate }: Props & { activate: (slot: number) => void }) {
  const drag = useRef<{ slot: number; item: Item } | null>(null);
  const [over, setOver] = useState(-1);
  const [hover, setHover] = useState(-1);
  const tick = useDefense(s => s.tick);
  const hovered = me.inventory[hover];
  function slotButton(item: Item | null, i: number) {
    const key = itemKeys[i];
    const locked = item && me.locked?.includes(item);
    const cooldown = item ? Math.ceil(((me.cooldowns?.[item] ?? 0) - tick) / 60) : 0;
    const label = item ? itemName(item) : t('Empty slot');
    return <button key={i} aria-label={(key || t('Backpack') + ' ' + (i - 2)) + ' · ' + label}
      aria-pressed={aim?.slot === i} data-over={over === i} data-locked={!!locked} draggable={!!item}
      onMouseEnter={() => setHover(i)} onMouseLeave={() => setHover(-1)} onFocus={() => setHover(i)} onBlur={() => setHover(-1)}
      onDragStart={e => {
        if (!item) return;
        cancel();
        drag.current = { slot: i, item };
        e.dataTransfer.effectAllowed = 'move';
        e.dataTransfer.setData('text/plain', item);
        setHover(-1);
      }}
      onDragOver={e => { if (drag.current) { e.preventDefault(); setOver(i); } }}
      onDragLeave={() => setOver(-1)}
      onDragEnd={() => { drag.current = null; setOver(-1); }}
      onDrop={e => {
        e.preventDefault();
        const source = drag.current;
        if (source && source.slot !== i)
          send({ type: 'moveItem', epoch: room.epoch, ...source, to: i, other: item ?? '' });
        setOver(-1);
      }}
      onClick={() => { if (key) activate(i); }}>
      {item ? <img draggable={false} src={itemArt(item)} alt=""/> : <span/>}
      {key && <kbd>{key}</kbd>}
      {key && (locked || cooldown > 0) && <b>{locked ? '⌛' : cooldown}</b>}
    </button>;
  }
  return <div className="td-inventory">
    <div className="td-equipped"><div role="group" aria-label={t('Inventory')}>{me.inventory.slice(0, 3).map(slotButton)}</div>
      <small>{t('Drag to swap · Ready next wave')}</small></div>
    <div className="td-pack">
      <div role="group" aria-label={t('Backpack')}>{me.inventory.slice(3).map((item, i) => slotButton(item, i + 3))}</div>
      <small>{t('Backpack')}</small>
    </div>
    {hovered && !drag.current && <div role="tooltip" className="td-item-tip">
      <strong>{itemName(hovered)} · {itemKind(hovered)}</strong>
      {itemDescription(hovered, room.rules.balance.items)}
      {hover >= 3 ? <em>{t('In backpack · Equip to use next wave.')}</em>
        : me.locked?.includes(hovered) && <em>{t('Available next wave')}</em>}
    </div>}
  </div>;
}

export function RewardPicker({ room, me }: Pick<Props, 'room' | 'me'>) {
  const [hidden, setHidden] = useState(false);
  const full = !me.inventory.includes(null);
  return <section className="td-rewards" data-folded={hidden}>
    <button className="td-reward-title" onClick={() => setHidden(!hidden)} aria-expanded={!hidden}>
      {t('Choose a reward')} {hidden ? '▾' : '▴'}
    </button>
    {!hidden && <>
      {full && <p>{t('Free a slot to claim your reward.')}</p>}
      <div>{me.offer?.map(item => <button key={item} disabled={full}
        onClick={() => send({ type: 'chooseItem', item, epoch: room.epoch })}>
        <img src={itemArt(item)} alt=""/><span>{itemKind(item)}</span><strong>{itemName(item)}</strong>
        <small>{itemDescription(item, room.rules.balance.items)}</small>
      </button>)}</div>
    </>}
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
    {group('COIN', field('coinMultiplier', t('Interest ×'), 10))}
    {group('MEDAL', field('medalSeconds', t('Reduction per tower (s)'), 60, .1, .1),
      field('medalCap', t('Maximum reduction (s)'), 60, .1, .1))}
    {group('ROD', field('rodChance', t('Payout on miss (%)'), 100, 0))}
    {group('DEPOSITS', field('discount', t('Discount (%)'), 100, 0))}
  </>;
}
