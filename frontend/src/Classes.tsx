import { playerSettings } from './progression';
import type { Progression } from './progression';
import { defaultClassSettings, type ClassSettings } from './ClassBalanceSettings';
import { FightPhase, isBrunoActive, isCutscene } from './protocol.mjs';
import { send, useGame, world, type Actor, type ClassName } from './store';

export const classNames = ['ACE', 'QUEEN', 'CRYO', 'VOLT', 'SYMBIOTE'] as const;
export const kits = {
  SYMBIOTE: { name: 'Symbiote', role: 'Team vitality & healing', passive: 'Life Force',
    description: 'Gain weapon damage as allies lose health. Hearts heal you and nearby allies.',
    q: { name: 'Symbiosis Mark', icon: 'symbiosis-mark', cooldown: 20, description: 'Mark the boss nearest the cursor to amplify all incoming damage. Costs health.' },
    e: { name: 'Common Cause', icon: 'common-cause', cooldown: 60, description: 'Link to the nearest living ally. Each partner heals the other by dealing boss damage.' } },
  VOLT: { name: 'Volt', role: 'Electric plasma', passive: 'Capacitor',
    description: 'Dash stores permanent charges. At full charge, fire faster and deal double weapon damage. Taking damage spends charges to stun nearby enemies.',
    q: { name: 'Blink', icon: 'blink', cooldown: 6, description: 'Teleport instantly to the cursor and discharge on arrival. No charge cost.' },
    e: { name: 'Overvoltage', icon: 'overvoltage', cooldown: 60, description: 'Fill Capacitor and prevent charge consumption for 10 s. Blink cooldown becomes 2 s.' } },
  ACE: { name: 'Ace Fly', role: 'Momentum & speed', passive: 'Inertia',
    description: 'Each hit on a vulnerable boss grants +8% fire rate and +4% projectile damage, up to 10 stacks. Stacks expire after 1.5 s without a hit. Dash adds one stack and refreshes them.',
    q: { name: 'Afterburner', icon: 'afterburner', cooldown: 12, description: 'For 4 s: movement speed ×1.6, dash cost ×0.5 and stamina regeneration +50%.' },
    e: { name: 'Overload', icon: 'overload', cooldown: 20, description: 'For 4 s: fire rate ×3 and 10 Inertia stacks that cannot expire. Each boss hit adds 0.2 s, up to 8 s total from activation. Fire rate is capped at 100 shots/s.' } },
  QUEEN: { name: 'Broodmother', role: 'Swarm & firepower', passive: 'Brood',
    description: 'Start each wave with one companion. Gain one every 3 s without taking damage, up to three. Damage removes one companion. Each copies your weapon at ×0.5 damage.',
    q: { name: 'On Target!', icon: 'focus', cooldown: 12, description: 'For 6 s: companions form a line across your aim direction and deal ×2 damage.' },
    e: { name: 'Defensive Swarm', icon: 'swarm', cooldown: 40, description: 'Gain 3 charges per companion, up to 9, for up to 15 s. Companions stop shooting and destroy flypaper arrows within 85 units, spending one charge each. Tongue and lasers pass through. Requires a companion.' } },
  CRYO: { name: 'Cryofly', role: 'Frost & control · one per room', passive: 'Frost',
    description: 'Icy hits apply up to 10 Frost stacks per boss. Each stack slows movement and attacks by 3%. Without new hits, one stack melts every second. Frost and abilities multiply remaining speed. Arena hazards keep moving.',
    q: { name: 'Icy Mist', icon: 'mist', cooldown: 12, description: 'Create a 155-unit-radius mist at the cursor for 6 s. Bosses touching it move and attack 50% slower.' },
    e: { name: 'Deep Freeze', icon: 'freeze', cooldown: 25, description: 'Simultaneously consume Frost on every living vulnerable boss, regardless of cursor or distance. Each boss spends its own stacks: each deals 1% maximum HP and slows movement and attacks by 10% for 5 s. At 10 or more stacks, fully freeze. One cooldown; no eligible target means no cooldown.' } },
};

const displayStat = (value: number) => Number(value.toFixed(2));

function balancedKits(c: ClassSettings, baseDamage: number, progress?: Progression) {
  const ace = kits.ACE, queen = kits.QUEEN, cryo = kits.CRYO;
  const weapon = (multiplier: number) => ' Weapon damage: ' + (baseDamage * multiplier).toFixed(1) + ' HP before buffs.';
  return {
    SYMBIOTE: { ...kits.SYMBIOTE, description: 'Gain up to +' + c.symbioteMaxDamageBonusPercent + '% weapon damage, scaling linearly as other combatants lose health. Full bonus at ' + c.symbioteFullBonusTeamHealthPercent + '% combined ally HP or less. Fallen allies count as zero HP; you and waiting players are excluded. No allies means no bonus. Each currently fallen ally also adds ' + (progress?.fallenDamagePercent ?? 0) + '% of the hit boss maximum HP to each ordinary projectile. Hearts heal you for ' + c.symbioteHeartHeal + ' HP and living allies within ' + c.symbioteHeartRadius + ' units for ' + displayStat(c.symbioteAllyHeartHeal) + ' HP, without overhealing or revival.' + weapon(c.symbioteDamageMultiplier),
      q: { ...kits.SYMBIOTE.q, cooldown: c.symbioteQCooldown, description: 'Mark the living vulnerable boss nearest the cursor for ' + c.symbioteQDuration + ' s. All incoming damage increases by ' + c.symbioteQDamageBonusPercent + '%. Costs ' + c.symbioteQHealthCost + ' HP, bypassing protection. Requires more HP than the cost. No target means no cost or cooldown. Multiple marks use the strongest bonus; marks end on boss phase change or caster death.' },
      e: { ...kits.SYMBIOTE.e, cooldown: c.symbioteECooldown, description: 'Link to the nearest living ally for ' + c.symbioteEDuration + ' s, at any distance. Your boss damage heals them and their boss damage heals you for ' + c.symbioteLifestealPercent + '% of actual HP lost, including companions and abilities. No overhealing or revival. Death or departure breaks the link. No ally means no cooldown.' } },
    VOLT: { ...kits.VOLT, description: 'Each successful dash stores ' + c.voltDashCharges + ' charge(s), up to ' + c.voltMaxCharges + ', without decay. Actual damage triggers a ' + c.voltDischargeRadius + '-unit discharge, stunning enemies for ' + c.voltDischargeStunDuration + ' s and dealing ' + c.voltDischargeDamage.toFixed(1) + ' HP. It costs ' + c.voltDischargeCost + ' charges and clears nearby hazards, including coconuts without detonating them. At full charge: weapon damage ×' + displayStat(c.voltChargedDamageMultiplier) + ', fire rate ×' + displayStat(c.voltChargedFireRate) + ' (100 shots/s maximum).' + weapon(c.voltDamageMultiplier),
      q: { ...kits.VOLT.q, cooldown: c.voltQCooldown, description: 'Teleport to the cursor anywhere inside the arena and discharge on arrival: radius ' + c.voltDischargeRadius + ', stun ' + c.voltDischargeStunDuration + ' s, damage ' + c.voltDischargeDamage.toFixed(1) + ' HP. Clears nearby hazards, including coconuts without detonating them. Costs no charges.' },
      e: { ...kits.VOLT.e, cooldown: c.voltECooldown, description: 'For ' + c.voltEDuration + ' s: fill Capacitor to ' + c.voltMaxCharges + ' charges and prevent charge consumption. Blink cooldown is at most ' + displayStat(Math.min(c.voltQCooldown,c.voltOvervoltageQCooldown)) + ' s, including any remaining cooldown.' } },
    ACE: { ...ace, description: 'Boss hits and successful dashes grant Inertia, up to ' + c.aceMaxStacks + ' stacks. Each adds 8% fire rate and ' + c.aceStackDamagePercent + '% damage. Stacks expire after ' + (progress?.inertiaSeconds ?? 1.5) + ' s without a refresh.' + weapon(c.aceDamageMultiplier),
      q: { ...ace.q, cooldown: c.aceQCooldown, description: 'For ' + (progress?.afterburnSeconds ?? 4) + ' s: movement speed ×' + (1 + (progress?.afterburnSpeedPercent ?? 60) / 100) + ', dash cost ×0.5 and stamina regeneration +50%.' },
      e: { ...ace.e, cooldown: c.aceECooldown, description: 'For 4 s: fire rate ×' + c.aceOverloadRate + ' and ' + c.aceMaxStacks + ' pinned Inertia stacks. Boss hits add 0.2 s, up to ' + (progress?.overloadMaxSeconds ?? 8) + ' s from activation. Fire rate is capped at 100 shots/s.' } },
    QUEEN: { ...queen, description: 'Start each wave with one companion. Gain one every ' + displayStat(c.queenSpawnInterval) + ' s without taking damage, up to ' + c.queenMaxBrood + '. Damage removes one. Each copies your weapon at ×' + displayStat(c.queenCompanionDamageMultiplier) + ' damage.' + weapon(c.queenDamageMultiplier),
      q: { ...queen.q, cooldown: c.queenQCooldown, description: 'For ' + (progress?.focusSeconds ?? 6) + ' s: companions form a line across your aim direction and deal ×' + displayStat(c.queenFocusDamageMultiplier) + ' companion damage.' },
      e: { ...queen.e, cooldown: c.queenECooldown, description: 'Gain ' + c.queenShieldCharges + ' charges per companion, up to ' + c.queenShieldCharges * c.queenMaxBrood + ', for up to 15 s. Companions stop shooting and destroy flypaper arrows within ' + (progress?.shieldRadius ?? 85) + ' units, spending one charge each. Tongue and lasers pass through. Requires a companion.' } },
    CRYO: { ...cryo, description: 'Icy hits apply up to ' + c.cryoMaxStacks + ' Frost stacks per boss. Each slows movement and attacks by 3%. Without new hits, one melts every ' + (progress?.frostSeconds ?? 1) + ' s. Personal boss damage increases by ' + (progress?.frostDamagePercent ?? 0) + '% per Frost stack. Frost and abilities multiply remaining speed. Arena hazards keep moving.' + weapon(c.cryoDamageMultiplier),
      q: { ...cryo.q, cooldown: c.cryoQCooldown, description: 'Create a ' + (progress?.mistRadius ?? 155) + '-unit-radius mist at the cursor for ' + (progress?.mistSeconds ?? 6) + ' s. Bosses touching it move and attack 50% slower.' },
      e: { ...cryo.e, cooldown: c.cryoECooldown, description: 'Simultaneously consume Frost on every living vulnerable boss, regardless of cursor or distance. Each boss spends its own stacks: each deals ' + displayStat(c.cryoFreezeDamagePercent) + '% maximum HP and slows movement and attacks by 10% for ' + (progress?.freezeSeconds ?? 5) + ' s. At 10 or more stacks, fully freeze. One cooldown; no eligible target means no cooldown.' } },
  };
}

function skillIcon(icon: string) { return icon === 'placeholder' ? '/assets/symbiote/ability_placeholder.svg' : `/assets/skills/${icon}.png`; }
const classSkins: Record<ClassName, string> = { ACE: 'acefly', QUEEN: 'queenfly', CRYO: 'cryofly', VOLT: 'electricfly', SYMBIOTE: 'symbiotefly' };
const passiveIcons: Record<ClassName, string> = { ACE: 'inertia', QUEEN: 'brood', CRYO: 'frost', VOLT: 'capacitor', SYMBIOTE: 'lifeforce' };

function ClassPortrait({ kind }: { kind: ClassName }) {
  const skin = `/assets/fly/${classSkins[kind]}`;
  return <svg className="class-portrait" viewBox="-40 -40 320 320" aria-hidden="true">
    <image href={`${skin}_body.svg`} width="240" height="240"/>
    <g transform="translate(107 115) rotate(32)"><image href={`${skin}_wing.svg`} x="-108" y="-12" width="120" height="150"/></g>
    <g transform="translate(133 115) rotate(-32) scale(-1 1)"><image href={`${skin}_wing.svg`} x="-108" y="-12" width="120" height="150"/></g>
  </svg>;
}

function PassiveIcon({ kind }: { kind: ClassName }) {
  return <span className="passive-art" aria-hidden="true"><img src={skillIcon(passiveIcons[kind])} alt=""/></span>;
}
export function ClassPicker() {
  const { room, id } = useGame(); if (!room) return null;
  const selected = room.players.find(p => p.id === id)?.class ?? 'ACE', kit = balancedKits(room.settings.classes ?? defaultClassSettings, room.settings.playerDamage)[selected];
  const cryoOwner = room.players.find(p => p.class === 'CRYO' && p.id !== id);
  return <section className="class-picker panel" aria-label="Choose your class">
    <div className="class-picker-heading"><h2>Your class</h2><small>Choose before the next match</small></div>
    <div className="class-options">{classNames.map(kind => <button key={kind} type="button" aria-pressed={kind === selected}
      className={`class-option class-option--${kind.toLowerCase()}${kind === selected ? ' selected' : ''}`} disabled={kind === 'CRYO' && !!cryoOwner}
      onClick={() => { useGame.setState({ error: '' }); send({ type: 'class', class: kind }); }}>
      <ClassPortrait kind={kind}/><span><strong>{kits[kind].name}</strong><small>{kind === 'CRYO' && cryoOwner ? `Selected by ${cryoOwner.name}` : kits[kind].role}</small></span><b>{kind === selected ? '✓' : '+'}</b>
    </button>)}</div>
    <div className="class-descriptions">
      <article><PassiveIcon kind={selected}/><div><h3>{kit.passive}<small>Passive</small></h3><p>{kit.description}</p></div></article>
      {(['q', 'e'] as const).map(slot => <article key={slot}><img src={skillIcon(kit[slot].icon)} alt=""/><div><h3><kbd>{slot.toUpperCase()}</kbd>{kit[slot].name}<small>{displayStat(kit[slot].cooldown) + ' s cooldown'}</small></h3><p>{kit[slot].description}</p></div></article>)}
    </div>
  </section>;
}

export function SkillBar({ actor }: { actor?: Actor }) {
  const { room, connected } = useGame(); if (!room || !actor) return null;
  const personal = playerSettings(room, actor.id);
  const balance = personal.classes ?? defaultClassSettings;
  const kind = classNames[actor.kit.kind], kit = balancedKits(balance, personal.playerDamage, room.players.find(p => p.id === actor.id)?.upgrades)[kind], state = actor.kit, tick = world.motionTick;
  const kirill = world.kirill, kirillStatus = kirill?.statuses.get(actor.id);
  const canCast = connected && !room.choosingUpgrades && actor.hp > 0 && tick >= (kirillStatus?.stunnedUntil ?? 0)
    && !isCutscene(world.bruno.phase, world.fightPhase, kirill?.phase, world.mentor?.phase);
  const gemActive = isBrunoActive(world.bruno.phase) && world.bruno.hp > 0, finale = world.fightPhase === FightPhase.final;
  const timurStacks = world.bossHp > 0 && (finale || !gemActive) ? world.frost.timur.stacks : 0;
  const brunoStacks = world.mentor && world.mentor.assistantHp > 0 && ![0,1,3].includes(world.mentor.phase) ? world.mentor.assistantFrost.stacks : gemActive ? world.frost.bruno.stacks : 0;
  const both = world.bossHp > 0 && (finale && gemActive || !!world.mentor && world.mentor.assistantHp > 0 && [2,4].includes(world.mentor.phase));
  const frostLabel = both ? `${world.mentor ? "Mentor" : "Timur"} ${timurStacks}/${balance.cryoMaxStacks}, ${world.mentor ? "Alexander" : "Bruno"} ${brunoStacks}/${balance.cryoMaxStacks}` : `${timurStacks + brunoStacks}/${balance.cryoMaxStacks}`;
  const passive = kind === 'SYMBIOTE' ? `+${Math.round((world.symbiote.states.get(actor.id)?.bonus ?? 0) * 100)}%` : kind === 'VOLT' ? `${state.stacks}/${balance.voltMaxCharges}` : kind === 'ACE' ? `${state.stacks}/${balance.aceMaxStacks}` : kind === 'QUEEN' ? `${state.brood}/${balance.queenMaxBrood}` : both ? `${timurStacks} · ${brunoStacks}` : frostLabel;
  return <div className={`skill-bar skill-bar--${kind.toLowerCase()}`} aria-label={`${kit.name} abilities`}>
    <div className="skill-slot skill-passive" tabIndex={0} aria-label={`${kit.passive}: ${kind === 'CRYO' ? frostLabel : passive}`}><PassiveIcon kind={kind}/><span className="skill-counter">{passive}</span><span className="skill-key">P</span><div className="skill-tooltip"><strong>{kit.passive}</strong>{kind === 'CRYO' && both && <p>{frostLabel}</p>}<p>{kit.description}</p></div></div>
    {(['q', 'e'] as const).map(slot => {
      const skill = { ...kit[slot], cooldown: kind === 'VOLT' && slot === 'q' && state.eUntil > tick ? Math.min(balance.voltQCooldown,balance.voltOvervoltageQCooldown) : kit[slot].cooldown }, ready = slot === 'q' ? state.qReady : state.eReady;
      const symbiote = world.symbiote.states.get(actor.id);
      const until = kind === 'SYMBIOTE' ? slot === 'q' ? symbiote?.markUntil ?? 0 : symbiote?.linkUntil ?? 0 : slot === 'q' ? state.qUntil : state.eUntil;
      const cooldown = Math.max(0, (ready - tick) / 60), active = until > tick;
      const unavailable = kind === 'SYMBIOTE' ? slot === 'q' ? actor.hp <= balance.symbioteQHealthCost || !world.bossHp && !gemActive : !world.actors.some(a => a.id !== actor.id && a.hp > 0)
        : slot === 'e' && (kind === 'QUEEN' && state.brood === 0 || kind === 'CRYO' && timurStacks + brunoStacks === 0);
      return <div className="skill-slot" key={slot}><button type="button" aria-label={`${skill.name} (${slot.toUpperCase()})${cooldown > 0 ? `, ${Math.ceil(cooldown)} seconds cooldown` : ''}`}
        disabled={!canCast || cooldown > 0 || unavailable}
        className={`skill-button${active ? ' active' : ''}`} onClick={() => window.dispatchEvent(new CustomEvent('cast-skill', { detail: slot.toUpperCase() }))}>
        <img src={skillIcon(skill.icon)} alt=""/>
        {cooldown > 0 && <span className="skill-cooldown" style={{ background: `linear-gradient(to top, #090c12cf ${cooldown / skill.cooldown * 100}%, #090c1240 0)` }}>{Math.ceil(cooldown)}</span>}
        <span className="skill-key">{slot.toUpperCase()}</span>{active && <span className="skill-active-time">{((until - tick) / 60).toFixed(1)}s</span>}
      </button><div className="skill-tooltip"><strong>{skill.name} <small>{displayStat(skill.cooldown) + ' s cooldown'}</small></strong><p>{skill.description}</p></div></div>;
    })}
    {kind === 'QUEEN' && state.shield > 0 && <span className="swarm-charges">{state.shield} charges</span>}
  </div>;
}
