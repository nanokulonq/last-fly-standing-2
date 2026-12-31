import { useEffect, useRef, useState, type CSSProperties } from 'react';
import { branches, talentGroups, type Defender, type TalentGroup } from './defenseTalents';
import { elements, useDefense, type DefenseRoom, type Element } from './defense';
import { t } from './i18n.mjs';
import { send } from './store';
import './talents.css';

const descriptions: Partial<Record<TalentGroup, string>> = {
  'Economy': 'Earn more from your share of kills. Refunds use only the gold actually spent.',
  'Banker': 'Stacks with Mentor’s coin and the Goy+ medal.',
  'Financial Empire': 'Unspent gold empowers your towers. Thermal Shock’s percentage damage is unchanged.',
  'Entrepreneur': 'Discounts multiply with items and sales.',
  'Monopoly': 'The next paid upgrade uses the coupon. Each wave your first tower starts upgraded. Free levels add no refund or coupon progress.',
  'Engineering': 'Improves all your towers, including existing ones.',
  'Gunsmith': 'Choose favorites in the tower panel. When full, the oldest favorite is replaced.',
  'Superweapon': 'Promote a favorite single-element tower of any level. Multipliers use level four. Burning enemies explode on death. Lightning bounces across the map. Transmuter hits keep their damage.',
  'Mass Production': 'More towers increase the attack speed of every tower you own.',
  'Factory': 'Spend free builds in the catalog. Only paid upgrades increase their sale value. Free builds never earn copies.',
  'Magic': 'Extends burns and slows from your towers and improves favorable matchups.',
  'Element Lord': 'Every unlocked element increases the damage of all your towers.',
  'Elemental Chaos': 'Hit a target with different elements. The last one triggers ignition, pushback, freeze, map-wide lightning, physical vulnerability to all hits or a one-time Alchemy payout.',
  'Specialist': 'Keep elements locked to increase tower damage. Single-element towers shoot faster.',
  'Absolute Element': 'Choose an unlocked element permanently. Ignore its disadvantage. Physical damage gains machine gun criticals. Alchemy replaces the neutral multiplier.',
  'Defense': 'Adds current and maximum door HP. Your towers near the exit deal more damage.',
  'Guardian': 'Each wave grants a temporary shield. Your towers near the exit fire faster.',
  'Impregnable Fortress': 'On lethal damage, save the doors, push enemies back to the corridor entrance and empower the whole team.',
  'Chronomancer': 'Slows the central corridor and strengthens your Hydrocannon.',
  'Time Lord': 'Press Q to rewind enemy positions. Health and negative effects stay unchanged.',
  'Adventure': 'Improves fishing, boss rewards and attacks on summoned elementals and mercenaries.',
  'Angler': 'More attempts per wave and a wider catch zone.',
  'Lord of the Depths': 'Every catch rolls an extra prize. Combat bait draws nearby enemies until destroyed or expired.',
  'Hunter': 'Bonus against elementals, mercenaries and boss waves. Each summoned elemental defeated here permanently strengthens your towers.',
  'Godslayer': 'Press Q and click an enemy. Team towers prioritize the mark and deal extra damage. A kill refunds part of the cooldown.',
};

const symbols = [
  'M12 2a10 10 0 1 0 0 20 10 10 0 1 0 0-20M15 8H10a2 2 0 0 0 0 4h4a2 2 0 0 1 0 4H9m3-10v2m0 8v2',
  'M14 4a6 6 0 0 0-7 7L2 17l5 5 6-6a6 6 0 0 0 7-7l-4 4-5-5z',
  'M12 2l3 7 7 3-7 3-3 7-3-7-7-3 7-3z',
  'M12 2l9 4v5q0 7-9 11Q3 18 3 11V6zM8 11l3 3 5-6',
  'M12 2a10 10 0 1 0 0 20 10 10 0 1 0 0-20M17 7l-3 7-7 3 3-7z',
];

export function TalentTree({ room, me, close }: { room: DefenseRoom; me: Defender; close: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const p = me.talents, settings = room.rules.balance.talents;
  const [focus, setFocus] = useState<TalentGroup>(() => {
    const b = branches.find(b => b[0] === p?.branch);
    if (!b) return 'Economy';
    const path = b[4][0] === p?.path ? b[4] : b[5];
    return p?.path ? path[p.ultimate ? 2 : 1] : room.wave >= settings.pathWave ? b[4][1] : b[1];
  });
  const [primary, setPrimary] = useState<Element>();
  useEffect(() => { dialog.current?.showModal(); }, []);
  const branch = branches.find(b => b[1] === focus || b[4][1] === focus || b[5][1] === focus ||
    b[4][2] === focus || b[5][2] === focus)!;
  const path = [branch[4], branch[5]].find(a => a[1] === focus || a[2] === focus);
  const final = path?.[2] === focus;
  const other = room.players.find(a => a.team === me.team && a.id !== me.id)?.talents?.branch;
  const chosen = p?.branch === branch[0] && (!path || p.path === path[0] && (!final || p.ultimate));
  const required = final ? settings.ultimateWave : path ? settings.pathWave : settings.branchWave;
  const absolute = chosen && focus === 'Absolute Element';
  const area = room.areas[me.team];
  const unavailable = branch[0] === other || (p && branch[0] !== p.branch) || (p?.path && path && p.path !== path[0]);
  const canChoose = !unavailable && room.wave >= required && (absolute ? !p.primary && primary :
    !final && (path ? p && !p.path : !p));
  const progress = chosen && p ? (
    focus === 'Financial Empire' ? t`Payments · ${p.payments ?? 0}/${settings.paymentStep}` :
    focus === 'Monopoly' ? t`Paid upgrades · ${p.upgrades ?? 0}/${settings.couponStep}` :
    focus === 'Factory' ? t`Paid builds · ${p.builds ?? 0}/${settings.copyStep}` :
    focus === 'Hunter' ? t`Elementals defeated · ${p.elementalKills ?? 0}` :
    focus === 'Superweapon' ? t`Assignments · ${p.assignments ?? 0}/${settings.legendLimit}` :
    focus === 'Impregnable Fortress' ? <>{t`Saves used · ${area.savesUsed ?? 0}/${settings.saves}`}
      {area.nextSaveWave && <><br/>{t`Next save available on wave ${area.nextSaveWave}`}</>}</> : null
  ) : null;
  const submit = () => {
    if (canChoose) send({ type: 'talent', epoch: room.epoch, action: 'choose', value: absolute ? primary : path?.[0] ?? branch[0] });
  };
  const button = (name: TalentGroup, active: boolean, blocked: boolean, index?: number) =>
    <button key={name} data-active={active} data-locked={blocked} aria-pressed={focus === name}
      onClick={() => setFocus(name)}>
      {index !== undefined && <svg viewBox="0 0 24 24" aria-hidden="true"><path d={symbols[index]}/></svg>}
      <span>{t(name)}{index !== undefined && <small>{other === branches[index][0] ? t('Taken by teammate') : t(branches[index][2])}</small>}</span>
      {active && <b>✓</b>}
    </button>;
  return <dialog className="td-talents panel" ref={dialog} onCancel={close} aria-labelledby="talent-title"
    onKeyDown={e => { if (e.key === 'Tab' && !e.repeat && !e.shiftKey) { e.preventDefault(); e.stopPropagation(); close(); } }}
    onClick={e => { if (e.target === e.currentTarget) close(); }}>
    <div>
      <div className="td-shop-title"><h2 id="talent-title">{t('Talents')}</h2>
        <b>{room.wave ? t`Wave ${room.wave}` : t('Preparation')}</b><button className="text-button" aria-label={t('Close')} onClick={close}>✕</button>
      </div>
      <p>{t('One branch per teammate. Choices are permanent until the match ends.')}</p>
      <div className="talent-layout">
        <div className="talent-grid">
          <div className="talent-head">{[settings.branchWave, settings.pathWave, settings.ultimateWave].map(n =>
            <strong key={n}>{t`Wave ${n}`}</strong>)}</div>
          {branches.map(([id, name, , color, left, right], index) => {
            const blocked = id === other || !!p && p.branch !== id;
            return <div key={id} style={{ '--accent': color } as CSSProperties} className="talent-row">
              {button(name, p?.branch === id, blocked, index)}
              {[left, right].map(([key, spec, end]) =>
                <div key={key} className="talent-path">
                  {button(spec, p?.path === key, blocked || !!p?.path && p.path !== key)}
                  {button(end, p?.path === key && !!p.ultimate, blocked || !!p?.path && p.path !== key)}
                </div>)}
            </div>;
          })}
        </div>
        <aside style={{ '--accent': branch[3] } as CSSProperties}>
          <div className="talent-details" key={focus}>
            <h3>{t(path ? focus : branch[2])}</h3>
            <p>{t(descriptions[focus]!)}</p>
            {progress && <p><b>{progress}</b></p>}
            {absolute && <div className="talent-elements">{me.unlocked.map(element =>
              <button key={element} disabled={!!p.primary} aria-pressed={(p.primary ?? primary) === element}
                onClick={() => setPrimary(element)}>{t(elements[element].name)}</button>)}</div>}
            <dl>{talentGroups[focus].map(([key,label]) =>
              <div key={key}><dt>{t(label).replace(/ [−+]?[%×]$/, '')}</dt>
                <dd>{label.endsWith('×') ? '×' : label.endsWith('+%') ? '+' : label.endsWith('−%') ? '−' : ''}
                  {settings[key]}{label.endsWith('%') && '%'}</dd></div>)}</dl>
          </div>
          <button disabled={!canChoose} onClick={submit}>{unavailable ? t('Unavailable') :
            absolute && !p.primary ? t('Choose primary element') : chosen ? t('Active') :
            final ? t`Automatic on wave ${required}` : room.wave < required ? t`Wave ${required}` :
            path && !p ? t('Choose a branch first') : t('Confirm choice')}</button>
        </aside>
      </div>
    </div>
  </dialog>;
}

export function TalentAction({ me, activate, aiming }: { me: Defender; activate: () => void; aiming: boolean }) {
  const tick = useDefense(s => s.tick);
  const left = Math.ceil(((me.talents?.readyAt ?? 0) - tick) / 60);
  return <button className="td-talent-action" disabled={left > 0} onClick={activate} aria-pressed={aiming}>
    <kbd>Q</kbd>{me.talents?.path === 'HUNTER' ? t('Declare hunt') : t('Time Lord')}
    {left > 0 && <b>{t`${left}s`}</b>}
  </button>;
}
