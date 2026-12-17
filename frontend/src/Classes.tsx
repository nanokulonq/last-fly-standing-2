import { getLanguage, t } from './i18n.mjs';
import { playerSettings } from './progression';
import type { Progression } from './progression';
import { nodes } from './metaProgress.mjs';
import { defaultClassSettings, type ClassSettings } from './ClassBalanceSettings';
import { FightPhase, isBrunoActive, isCutscene, queenPoisonTicks, queenShellLimit } from './protocol.mjs';
import { send, useGame, world, type Actor, type ClassName } from './store';
import { useBoundKey } from './KeyBindingSettings';

export const classNames = ['ACE', 'QUEEN', 'CRYO', 'VOLT', 'SYMBIOTE'] as const;
const swarmStrike = 'All companions dive at the nearest vulnerable enemy and explode. For 5 s, each adds 15% slow (up to 100%), 15% damage taken from all sources and 3 poison damage per second. A target already affected or being dived at cannot be hit by another swarm. Requires a companion.';
const molt = 'Sacrifice all companions. Each grants 2 s of invulnerability, double weapon damage and double fire rate. Leave a shell that attracts enemy attacks and has 20% of your maximum HP. It lasts until destroyed. Requires a companion. Up to four shells at once.';
export const kits = {
  SYMBIOTE: { name: 'Symbiote', role: 'Team vitality & healing', passive: 'Life Force',
    description: 'Gain weapon damage as allies lose health. Hearts heal you and nearby allies.',
    q: { name: 'Symbiosis Mark', icon: 'symbiosis-mark', cooldown: 20, description: 'Mark the boss nearest the cursor to amplify all incoming damage. Costs health.' },
    e: { name: 'Common Cause', icon: 'common-cause', cooldown: 60, description: 'Link to the nearest living ally. Each partner heals the other by dealing boss damage.' } },
  VOLT: { name: 'Volt', role: 'Electric plasma', passive: 'Capacitor',
    description: 'Dash stores charges. Each charge raises weapon damage and fire rate. Taking damage spends charges to stun nearby enemies.',
    q: { name: 'Blink', icon: 'blink', cooldown: 6, description: 'Teleport instantly to the cursor and discharge on arrival. No charge cost.' },
    e: { name: 'Overvoltage', icon: 'overvoltage', cooldown: 60, description: 'Fill Capacitor and prevent charge consumption for 10 s. Blink cooldown becomes 2 s.' } },
  ACE: { name: 'Ace Fly', role: 'Momentum & speed', passive: 'Inertia',
    description: 'Each hit on a vulnerable boss grants +8% fire rate and +4% projectile damage, up to 10 stacks. Stacks expire after 1.5 s without a hit. Dash adds one stack and refreshes them.',
    q: { name: 'Afterburner', icon: 'afterburner', cooldown: 12, description: 'For 4 s: movement speed ×1.6, dash cost ×0.5 and stamina regeneration +50%.' },
    e: { name: 'Overload', icon: 'overload', cooldown: 20, description: 'For 4 s: fire rate ×3 and 10 Inertia stacks that cannot expire. Each boss hit adds 0.2 s, up to 8 s total from activation. Fire rate is capped at 100 shots/s. Cooldown starts when Overload ends.' } },
  QUEEN: { name: 'Broodmother', role: 'Swarm & firepower', passive: 'Brood',
    description: 'Start each wave with one companion. Gain one every 3 s without taking damage, up to three. Damage removes one companion. Each copies your weapon at ×0.5 damage.',
    q: { name: 'Swarm Strike', icon: 'queen-swarm-strike', cooldown: defaultClassSettings.queenQCooldown, description: swarmStrike },
    e: { name: 'Molt', icon: 'queen-molt', cooldown: defaultClassSettings.queenECooldown, description: molt } },
  CRYO: { name: 'Cryofly', role: 'Frost & control · one per room', passive: 'Frost',
    description: 'Icy hits apply up to 10 Frost stacks per boss. Each stack slows movement by 3%. Without new hits, one stack melts every second. Frost and abilities multiply remaining speed. Arena hazards keep moving.',
    q: { name: 'Icy Mist', icon: 'mist', cooldown: 12, description: 'Create a 155-unit-radius mist at the cursor for 6 s. Bosses touching it move 50% slower.' },
    e: { name: 'Deep Freeze', icon: 'freeze', cooldown: 25, description: 'Simultaneously consume Frost on every living vulnerable boss, regardless of cursor or distance. Each boss spends its own stacks: each deals 1% maximum HP and slows movement by 10% for 5 s. At 10 or more stacks, fully freeze. One cooldown; no eligible target means no cooldown.' } },
};

const displayStat = (value: number) => Number(value.toFixed(2));
const aceEchoAbilities = new Set(['KINETIC_ECHO', 'COORDINATED_VOLLEY', 'COORDINATED_VOLLEY_II', 'PARTING_GIFT']);

function balancedKits(c: ClassSettings, baseDamage: number, progress?: Progression, ability?: string) {
  const ace = kits.ACE, queen = kits.QUEEN, cryo = kits.CRYO;
  const weapon = (multiplier: number) => t(" Weapon damage: {0} HP before buffs.", (baseDamage * multiplier).toFixed(1));
  const cryoWeapon = ability === 'BEAM' || ability === 'WINTER_BEAM'
    ? t(' Ray damage: {0} HP/s before temporary effects and target modifiers.', displayStat(c.cryoBeamDps)) : weapon(c.cryoDamageMultiplier);
  const arc = ability === 'ARC_CANNON' || ability === 'RETURN_CURRENT';
  const voltWeapon = arc ? t(' Lightning: {0} HP/s, jump radius {1}. Each charge adds an equal share of the damage bonus, up to ×{2} damage at full charge.', displayStat(c.voltArcDps), progress?.arcReach ?? 500, displayStat(c.voltChargedDamageMultiplier * c.voltChargedFireRate))
    + (ability === 'RETURN_CURRENT' ? t(' With no second target, return impulse deals {0}% extra damage.', progress?.returnPercent ?? 50) : '')
    : weapon(c.voltDamageMultiplier) + (ability === 'STATIC_FIELD' || ability === 'BREAKDOWN' ? t(' Dash pulse: {0} HP; {1}', displayStat(c.voltStaticDamage), ability === 'BREAKDOWN' ? t('stuns and works at full charge.') : t('no stun; requires charge gain.')) : '');
  const leech = ability === 'LEECH' || ability === 'INSATIABLE';
  const symbioteWeapon = leech ? t(' Tendril: {0} HP/s, {1} HP/s self-healing, range {2}.', displayStat(c.symbioteLeechDps), displayStat(c.symbioteLeechHealing), displayStat(c.symbioteLeechRange))
    + (ability === 'INSATIABLE' ? t(' Insatiable increases damage and healing by up to {0}% over {1} seconds of contact.', c.symbioteInsatiableBonusPercent, displayStat(c.symbioteInsatiableSeconds)) : '')
    + t(' Each currently fallen ally adds {0}% tendril damage.', progress?.fallenDamagePercent ?? 0)
    : weapon(c.symbioteDamageMultiplier)
      + (ability === 'NUTRIENTS' || ability === 'OVERGROWTH' ? t(' Spores drain {0}% of current enemy HP per second for {1} seconds.', displayStat(progress?.sporeDamagePercent ?? 4), progress?.sporeSeconds ?? 5)
        + (ability === 'OVERGROWTH' ? t(' Spread radius: {0} units.', progress?.sporeRadius ?? 400) : '') : '');
  return {
    SYMBIOTE: { ...kits.SYMBIOTE, description: t("Gain up to +{0}% weapon damage, scaling linearly as other combatants lose health. Full bonus at {1}% combined ally HP or less. Fallen allies count as zero HP; you and waiting players are excluded. No allies means no bonus.{2} Hearts heal you for {3} HP and living allies within {4} units for {5} HP, without overhealing or revival.{6}", c.symbioteMaxDamageBonusPercent, c.symbioteFullBonusTeamHealthPercent, leech ? '' : t(' Each currently fallen ally adds {0}% of the hit boss maximum HP to each ordinary projectile.', progress?.fallenDamagePercent ?? 0), c.symbioteHeartHeal, c.symbioteHeartRadius, displayStat(c.symbioteAllyHeartHeal), symbioteWeapon),
      q: { ...kits.SYMBIOTE.q, cooldown: c.symbioteQCooldown, description: t("Mark the living vulnerable boss nearest the cursor for {0} s. All incoming damage increases by {1}%. Costs {2} HP, bypassing protection. Requires more HP than the cost. No target means no cost or cooldown. Multiple marks use the strongest bonus; marks end on boss phase change or caster death.", c.symbioteQDuration, c.symbioteQDamageBonusPercent, c.symbioteQHealthCost) },
      e: { ...kits.SYMBIOTE.e, cooldown: c.symbioteECooldown, description: t("Link to the nearest living ally for {0} s, at any distance. Your boss damage heals them and their boss damage heals you for {1}% of actual HP lost, including companions and abilities. No overhealing or revival. Death or departure breaks the link. No ally means no cooldown.", c.symbioteEDuration, c.symbioteLifestealPercent) } },
    VOLT: { ...kits.VOLT, description: t("Each successful dash stores {0} charge(s), up to {1}, without decay. Actual damage triggers a {2}-unit discharge, stunning enemies for {3} s and dealing {4} HP. It costs {5} charges and clears nearby hazards, including coconuts without detonating them. Each charge adds an equal share of the weapon bonus. At full charge: weapon damage ×{6}, fire rate ×{7} (100 shots/s maximum).{8}", c.voltDashCharges, c.voltMaxCharges, c.voltDischargeRadius, c.voltDischargeStunDuration, c.voltDischargeDamage.toFixed(1), c.voltDischargeCost, displayStat(c.voltChargedDamageMultiplier), displayStat(c.voltChargedFireRate), voltWeapon),
      q: { ...kits.VOLT.q, cooldown: c.voltQCooldown, description: t("Teleport to the cursor anywhere inside the arena and discharge on arrival: radius {0}, stun {1} s, damage {2} HP. Clears nearby hazards, including coconuts without detonating them. Costs no charges.", c.voltDischargeRadius, c.voltDischargeStunDuration, c.voltDischargeDamage.toFixed(1)) },
      e: { ...kits.VOLT.e, cooldown: c.voltECooldown, description: t("For {0} s: fill Capacitor to {1} charges and prevent charge consumption. Blink cooldown is at most {2} s, including any remaining cooldown.", c.voltEDuration, c.voltMaxCharges, displayStat(Math.min(c.voltQCooldown,c.voltOvervoltageQCooldown))) } },
    ACE: { ...ace, description: t("Boss hits and successful dashes grant Inertia, up to {0} stacks. Each adds 8% fire rate and {1}% damage. Stacks expire after {2} s without a refresh.{3}", c.aceMaxStacks, c.aceStackDamagePercent, (progress?.inertiaSeconds ?? 1.5), weapon(c.aceDamageMultiplier)),
      q: { ...ace.q, cooldown: c.aceQCooldown, description: t("For {0} s: movement speed ×{1}, dash cost ×0.5 and stamina regeneration +50%.", (progress?.afterburnSeconds ?? 4), (1 + (progress?.afterburnSpeedPercent ?? 60) / 100)) },
      e: { ...ace.e, cooldown: c.aceECooldown, description: t("For 4 s: fire rate ×{0} and {1} pinned Inertia stacks. Boss hits add 0.2 s, up to {2} s from activation. Fire rate is capped at 100 shots/s. Cooldown starts when Overload ends.", c.aceOverloadRate, c.aceMaxStacks, (progress?.overloadMaxSeconds ?? 8)) } },
    QUEEN: { ...queen, description: t("Start each wave with one companion. Gain one every {0} s without taking damage, up to {1}. Each fires at ×{2} weapon damage.{3}", displayStat(c.queenSpawnInterval), c.queenMaxBrood, displayStat(c.queenCompanionDamageMultiplier), weapon(c.queenDamageMultiplier))
      + (ability === 'IMMORTALITY' ? '' : t(' Taking damage removes one companion.')),
      q: { ...queen.q, cooldown: c.queenQCooldown, description: t(swarmStrike) },
      e: { ...queen.e, cooldown: c.queenECooldown, description: t(molt) } },
    CRYO: { ...cryo, description: t("Icy hits apply up to {0} Frost stacks per boss. Each slows movement by 3%. Without new hits, one melts every {1} s. Personal boss damage increases by {2}% per Frost stack. Frost and abilities multiply remaining speed. Arena hazards keep moving.{3}", c.cryoMaxStacks, (progress?.frostSeconds ?? 1), (progress?.frostDamagePercent ?? 0), cryoWeapon),
      q: { ...cryo.q, cooldown: c.cryoQCooldown, description: t("Create a {0}-unit-radius mist at the cursor for {1} s. Bosses touching it move 50% slower.", (progress?.mistRadius ?? 155), (progress?.mistSeconds ?? 6)) },
      e: { ...cryo.e, cooldown: c.cryoECooldown, description: t("Simultaneously consume Frost on every living vulnerable boss, regardless of cursor or distance. Each boss spends its own stacks: each deals {0}% maximum HP and slows movement by 10% for {1} s. At 10 or more stacks, fully freeze. One cooldown; no eligible target means no cooldown.", displayStat(c.cryoFreezeDamagePercent), (progress?.freezeSeconds ?? 5)) } },
  };
}

function skillIcon(icon: string) { return icon === 'placeholder' ? '/assets/symbiote/ability_placeholder.svg' : `/assets/skills/${icon}.png`; }
const classSkins: Record<ClassName, string> = { ACE: 'acefly', QUEEN: 'queenfly', CRYO: 'cryofly', VOLT: 'electricfly', SYMBIOTE: 'symbiotefly' };
const passiveIcons: Record<ClassName, string> = { ACE: 'inertia', QUEEN: 'brood', CRYO: 'frost', VOLT: 'capacitor', SYMBIOTE: 'lifeforce' };

export function ClassPortrait({ kind }: { kind: ClassName }) {
  return <FlyPortrait name={classSkins[kind]}/>;
}

export function FlyPortrait({ name }: { name: string }) {
  const skin = `/assets/fly/${name}`;
  return <svg className="class-portrait" viewBox="-40 -40 320 320" aria-hidden="true">
    <image href={`${skin}_body.svg`} width="240" height="240"/>
    <g transform="translate(107 115) rotate(32)"><image href={`${skin}_wing.svg`} x="-108" y="-12" width="120" height="150"/></g>
    <g transform="translate(133 115) rotate(-32) scale(-1 1)"><image href={`${skin}_wing.svg`} x="-108" y="-12" width="120" height="150"/></g>
  </svg>;
}

function PassiveIcon({ kind, icon }: { kind: ClassName; icon?: string }) {
  return <span className="passive-art" aria-hidden="true"><img src={skillIcon(icon ?? passiveIcons[kind])} alt=""/></span>;
}
function useSlotKeys() { return { q: useBoundKey('q'), e: useBoundKey('e') }; }
export function ClassPicker() {
  const { room, id } = useGame(), keys = useSlotKeys(); if (!room) return null;
  const member = room.players.find(p => p.id === id);
  const selected = member?.class ?? 'ACE', kit = balancedKits(room.settings.classes ?? defaultClassSettings, room.settings.playerDamage, undefined, member?.ability)[selected];
  const broodUpgrade = selected === 'QUEEN' && nodes.find(node => node.class === 'QUEEN' && node.parent && node.id === member?.ability);
  const cryoOwner = room.players.find(p => p.class === 'CRYO' && p.id !== id);
  return <section className="class-picker panel" aria-label={t("Choose your class")}>
    <div className="class-picker-heading"><h2>{t("Your class")}</h2><small>{t("Choose before the next match")}</small></div>
    <div className="class-options">{classNames.map(kind => <button key={kind} type="button" aria-pressed={kind === selected}
      className={`class-option class-option--${kind.toLowerCase()}${kind === selected ? ' selected' : ''}`} disabled={kind === 'CRYO' && !!cryoOwner}
      onClick={() => { useGame.setState({ error: '' }); send({ type: 'class', class: kind }); }}>
      <ClassPortrait kind={kind}/><span><strong>{t(kits[kind].name)}</strong><small>{kind === 'CRYO' && cryoOwner ? t`Selected by ${cryoOwner.name}` : t(kits[kind].role)}</small></span><b>{kind === selected ? '✓' : '+'}</b>
    </button>)}</div>
    <div className="class-descriptions">
      <article><PassiveIcon kind={selected} icon={broodUpgrade ? broodUpgrade.icon : undefined}/><div><h3>{t(broodUpgrade ? broodUpgrade.name : kit.passive)}<small>{t("Passive")}</small></h3><p>{kit.description}</p>{broodUpgrade && <p>{t(broodUpgrade.description)}</p>}</div></article>
      {(['q', 'e'] as const).map(slot => <article key={slot}><img src={skillIcon(kit[slot].icon)} alt=""/><div><h3><kbd>{keys[slot]}</kbd>{t(kit[slot].name)}<small>{t("{0} s cooldown", displayStat(kit[slot].cooldown))}</small></h3><p>{kit[slot].description}</p></div></article>)}
    </div>
  </section>;
}

export function SkillBar({ actor }: { actor?: Actor }) {
  const { room, connected } = useGame(), keys = useSlotKeys(); if (!room || !actor) return null;
  const personal = playerSettings(room, actor.id);
  const balance = personal.classes ?? defaultClassSettings;
  const member = room.players.find(p => p.id === actor.id);
  const kind = classNames[actor.kit.kind], kit = balancedKits(balance, personal.playerDamage, member?.upgrades, member?.ability)[kind], state = actor.kit, tick = world.motionTick;
  const kirill = world.kirill, kirillStatus = kirill?.statuses.get(actor.id);
  const canCast = connected && (room.startCountdown ?? -1) < 0 && !room.choosingUpgrades && actor.hp > 0 && tick >= (kirillStatus?.stunnedUntil ?? 0)
    && !isCutscene(world.bruno.phase, world.fightPhase, kirill?.phase, world.mentor?.phase, world.vlad?.phase);
  const gemActive = isBrunoActive(world.bruno.phase) && world.bruno.hp > 0, finale = world.fightPhase === FightPhase.final;
  const timurStacks = world.bossHp > 0 && (finale || !gemActive) ? world.frost.timur.stacks : 0;
  const brunoStacks = world.mentor && world.mentor.assistantHp > 0 && ![0,1,3].includes(world.mentor.phase) ? world.mentor.assistantFrost.stacks : gemActive ? world.frost.bruno.stacks : 0;
  const both = world.bossHp > 0 && (finale && gemActive || !!world.mentor && world.mentor.assistantHp > 0 && [2,4].includes(world.mentor.phase));
  const frostLabel = both ? `${t(world.mentor ? "IT Mentor" : "Timur")} ${timurStacks}/${balance.cryoMaxStacks}, ${t(world.mentor ? "Alexander" : "Bruno")} ${brunoStacks}/${balance.cryoMaxStacks}` : `${timurStacks + brunoStacks}/${balance.cryoMaxStacks}`;
  const parasite = world.parasites.find(state => state.id === actor.id);
  const symbioteCounter = member?.ability === 'INSATIABLE' ? `+${Math.round((parasite?.growth ?? 0) * 100)}%`
    : member?.ability === 'LEECH' ? parasite && parasite.boss >= 0 ? t('Feeding') : t('Ready')
    : member?.ability === 'NUTRIENTS' || member?.ability === 'OVERGROWTH' ? `${parasite?.charged ?? 0} / 1`
    : `+${Math.round((world.symbiote.states.get(actor.id)?.bonus ?? 0) * 100)}%`;
  const passive = kind === 'SYMBIOTE' ? symbioteCounter : kind === 'VOLT' ? `${state.stacks}/${balance.voltMaxCharges}` : kind === 'ACE' ? `${state.stacks}/${balance.aceMaxStacks}` : kind === 'QUEEN' ? `${state.brood}/${balance.queenMaxBrood}` : both ? `${timurStacks} · ${brunoStacks}` : frostLabel;
  const node = nodes.find(n => n.class === kind && n.id === member?.ability);
  const passiveName = node?.name ?? kit.passive;
  const swarmUntil = kind === 'QUEEN' ? world.queen.strikes.reduce((end, strike) => strike.owner === actor.id
    ? Math.max(end, strike.impactAt + queenPoisonTicks) : end, 0) : 0;
  const shellCount = kind === 'QUEEN' ? world.queen.shells.filter(shell => shell.owner === actor.id).length : 0;
  const { aceGuideRange, aceTracerChancePercent, aceFanMarkSeconds, aceDiscOrbitRadius, aceDiscLaunchDamagePercent, aceDiscReturnRange, aceDiscSawDamagePercent } = member?.upgrades ?? {};
  const { queenGuideRange, queenAutoRate, queenArmorPercent, queenLastStandSeconds } = member?.upgrades ?? {};
  const aceReady = kind === 'ACE' && aceGuideRange !== undefined && state.stacks >= balance.aceMaxStacks && canCast;
  const formatPassiveStat = (value: number) => value.toLocaleString(getLanguage(), { maximumFractionDigits: 2 });
  const nodeDescription = node?.id === 'TRACER_BELT' && aceTracerChancePercent !== undefined
    ? t('At full Inertia, each shot has a {0}% chance to fire a bright tracer for 10× weapon damage.', formatPassiveStat(aceTracerChancePercent))
    : node?.id === 'WIDE_FRONT' && aceFanMarkSeconds !== undefined
    ? t('At full Inertia, a tracer becomes five pellets, each dealing 5% of current enemy HP. Two or more hits from one fan apply a mark for {0} s. Land three ordinary hits per pellet at full Inertia to detonate it for 3% of current enemy HP.', formatPassiveStat(aceFanMarkSeconds))
    : node?.id === 'LAUNCH_CIRCUIT' && aceDiscLaunchDamagePercent !== undefined
    ? t('Dashing launches orbiting discs toward your aim. Each pierces enemies for {0}% of current shot damage per hit. New discs can form once every launched disc is gone or back on orbit.', formatPassiveStat(aceDiscLaunchDamagePercent))
    : node?.id === 'RETURN_TRAJECTORY' && aceDiscReturnRange !== undefined
    ? t('After {0} units or reaching the arena edge, launched discs fly back to your current position, hit enemies again and rejoin your orbit.', formatPassiveStat(aceDiscReturnRange))
    : node?.id === 'CIRCULAR_SAW' && aceDiscSawDamagePercent !== undefined
    ? t('Each launched disc embeds in the first enemy it hits and deals {0}% of current shot damage per second for 3 seconds, then breaks. Multiple discs can cut the same enemy.', formatPassiveStat(aceDiscSawDamagePercent))
    : node?.id === 'LIVING_ARMOR' && queenArmorPercent !== undefined
    ? t('Each companion reduces the remaining incoming damage by {0}%.', formatPassiveStat(queenArmorPercent))
    : node?.id === 'LAST_STAND' && queenLastStandSeconds !== undefined
    ? t('After Living Armor, lethal damage sacrifices one companion, preserves your HP and grants {0} s of invulnerability.', formatPassiveStat(queenLastStandSeconds))
    : node?.id === 'ARC_CANNON' ? t('Lightning replaces shots and jumps to one other enemy in range.')
    : node?.id === 'RETURN_CURRENT' ? t(' With no second target, return impulse deals {0}% extra damage.', member?.upgrades?.returnPercent ?? 50)
    : node?.id === 'WINTER_BEAM'
    ? t('The ray pierces the first enemy and deals {0}% damage to the next.', Math.min(100, 50 + 10 * (member?.upgrades?.stacks.STRONG_PIERCING ?? 0)))
    : node?.id === 'NUTRIENTS' ? t('Actual self-healing from a heart charges one spore for your next attack. Repeat hits refresh the infection without stacking it.')
    : node?.id === 'OVERGROWTH' ? t('Spore impact infects every eligible enemy in the spread radius around the original target. Spread is guaranteed and non-recursive.')
    : node ? t(node.description) : '';
  return <div className={`skill-bar skill-bar--${kind.toLowerCase()}`} aria-label={t`${t(kit.name)} abilities`}>
    <div className={`skill-slot skill-passive${aceReady ? ' skill-passive--inertia-full' : ''}`} tabIndex={0} aria-label={`${t(passiveName)}: ${kind === 'CRYO' ? frostLabel : passive}`}><PassiveIcon kind={kind} icon={node?.icon}/><span className="skill-counter">{passive}</span><div className="skill-tooltip"><strong>{t(passiveName)}</strong>{kind === 'CRYO' && both && <p>{frostLabel}</p>}<p>{kit.description}</p>{node && node.parent && <p>{nodeDescription}</p>}
      {node?.class === 'ACE' && node.parent && aceGuideRange !== undefined && <p>{t('Auto Aim range: {0} units.', formatPassiveStat(aceGuideRange))}</p>}
      {(node?.id === 'ZEROED_TARGET' || node?.id === 'WIDE_FRONT') && aceTracerChancePercent !== undefined && <p>{t('Tracer chance at full Inertia: {0}%.', formatPassiveStat(aceTracerChancePercent))}</p>}
      {node && aceEchoAbilities.has(node.id) && <p>{t('Echo deals {0}% of your shot damage.', formatPassiveStat(balance.aceEchoDamagePercent))}</p>}
      {aceDiscOrbitRadius !== undefined && <p>{t('Disc orbit radius: {0} units.', formatPassiveStat(aceDiscOrbitRadius))}</p>}
      {queenGuideRange !== undefined && <p>{t('Companion guidance range: {0} units.', formatPassiveStat(queenGuideRange))}</p>}
      {queenAutoRate !== undefined && <p>{t('Automatic companion fire rate: {0} volleys/s before temporary effects.', formatPassiveStat(queenAutoRate))}</p>}
      {queenArmorPercent !== undefined && node?.id !== 'LIVING_ARMOR' && <p>{t('Each companion reduces the remaining incoming damage by {0}%.', formatPassiveStat(queenArmorPercent))}</p>}
    </div></div>
    {(['q', 'e'] as const).map(slot => {
      const skill = { ...kit[slot], cooldown: kind === 'VOLT' && slot === 'q' && state.eUntil > tick ? Math.min(balance.voltQCooldown,balance.voltOvervoltageQCooldown) : kit[slot].cooldown }, ready = slot === 'q' ? state.qReady : state.eReady;
      const symbiote = world.symbiote.states.get(actor.id);
      const until = kind === 'SYMBIOTE' ? slot === 'q' ? symbiote?.markUntil ?? 0 : symbiote?.linkUntil ?? 0
        : slot === 'q' ? kind === 'QUEEN' ? swarmUntil : state.qUntil : state.eUntil;
      const active = until > tick, pendingCooldown = active && kind === 'ACE' && slot === 'e';
      const cooldown = pendingCooldown ? 0 : Math.max(0, (ready - tick) / 60);
      const unavailable = kind === 'SYMBIOTE' ? slot === 'q' ? actor.hp <= balance.symbioteQHealthCost || !world.bossHp && !gemActive : !world.actors.some(a => a.id !== actor.id && a.hp > 0)
        : kind === 'QUEEN' ? state.brood === 0 || slot === 'e' && shellCount >= queenShellLimit
        : slot === 'e' && kind === 'CRYO' && timurStacks + brunoStacks === 0;
      return <div className="skill-slot" key={slot}><button type="button" aria-label={`${t(skill.name)} (${keys[slot]})${cooldown > 0 ? t`, ${Math.ceil(cooldown)} seconds cooldown` : ''}`}
        disabled={!canCast || ready > tick || unavailable}
        className={`skill-button${active ? ' active' : ''}`} onClick={() => window.dispatchEvent(new CustomEvent('cast-skill', { detail: slot.toUpperCase() }))}>
        <img src={skillIcon(skill.icon)} alt=""/>
        {cooldown > 0 && <span className="skill-cooldown" style={{ background: `linear-gradient(to top, #090c12cf ${cooldown / skill.cooldown * 100}%, #090c1240 0)` }}>{Math.ceil(cooldown)}</span>}
        <span className="skill-key">{keys[slot]}</span>{active && <span className="skill-active-time">{t("{0}s", ((until - tick) / 60).toFixed(1))}</span>}
      </button><div className="skill-tooltip"><strong>{t(skill.name)} <small>{t("{0} s cooldown", displayStat(skill.cooldown))}</small></strong><p>{skill.description}</p></div></div>;
    })}
  </div>;
}
