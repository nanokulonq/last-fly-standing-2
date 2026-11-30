import { FlyArt } from './Art';
import { FightPhase, KirillPhase, isBrunoActive, isCutscene } from './protocol.mjs';
import { send, useGame, world, type Actor, type ClassName } from './store';

export const classNames = ['ACE', 'QUEEN', 'CRYO'] as const;
export const kits = {
  ACE: { name: 'Ace Fly', role: 'Momentum & speed', passive: 'Inertia',
    description: 'Each hit on a vulnerable boss grants +8% fire rate and +4% projectile damage, up to 10 stacks. Stacks expire after 1.5 s without a hit. Dash adds one stack and refreshes them.',
    q: { name: 'Afterburner', icon: 'afterburner', cooldown: 12, description: 'For 4 s: movement speed ×1.6, dash cost ×0.5 and stamina regeneration +50%.' },
    e: { name: 'Overload', icon: 'overload', cooldown: 20, description: 'For 4 s: fire rate ×3 and 10 Inertia stacks that cannot expire. Each boss hit adds 0.2 s, up to 8 s total from activation. Fire rate is capped at 100 shots/s.' } },
  QUEEN: { name: 'Broodmother', role: 'Swarm & firepower', passive: 'Brood',
    description: 'Start each round with one companion. Gain one every 3 s without taking damage, up to three. Damage removes one companion. Each copies your weapon at ×0.5 damage.',
    q: { name: 'On Target!', icon: 'focus', cooldown: 12, description: 'For 6 s: companions form a line across your aim direction and deal ×2 damage.' },
    e: { name: 'Defensive Swarm', icon: 'swarm', cooldown: 40, description: 'Gain 3 charges per companion, up to 9, for up to 15 s. Companions stop shooting and destroy nearby flypaper arrows, spending one charge each. Tongue and lasers pass through. Requires a companion.' } },
  CRYO: { name: 'Cryofly', role: 'Frost & control · one per room', passive: 'Frost',
    description: 'Icy hits apply up to 10 Frost stacks per boss. Each stack slows movement and attacks by 3%. Without new hits, one stack melts every second. Frost and abilities multiply remaining speed. Arena hazards keep moving.',
    q: { name: 'Icy Mist', icon: 'mist', cooldown: 12, description: 'Create a 155-unit-radius mist at the cursor for 6 s. Bosses touching it move and attack 50% slower.' },
    e: { name: 'Deep Freeze', icon: 'freeze', cooldown: 25, description: 'Consume Frost stacks on the eligible boss closest to the cursor. Each stack deals 1% maximum HP and slows movement and attacks by 10% for 5 s. At 10 stacks the boss and its attack stop completely. Requires Frost.' } },
};

function PassiveIcon({ kind }: { kind: ClassName }) {
  return <span className={`passive-art passive-art--${kind.toLowerCase()}`} aria-hidden="true">{kind === 'CRYO' ? '❄' : <FlyArt/>}</span>;
}
export function ClassPicker() {
  const { room, id } = useGame(); if (!room) return null;
  const selected = room.players.find(p => p.id === id)?.class ?? 'ACE', kit = kits[selected];
  const cryoOwner = room.players.find(p => p.class === 'CRYO' && p.id !== id);
  return <section className="class-picker panel" aria-label="Choose your class">
    <div className="class-picker-heading"><h2>Your class</h2><small>Choose before the next round</small></div>
    <div className="class-options">{classNames.map(kind => <button key={kind} type="button" aria-pressed={kind === selected}
      className={`class-option class-option--${kind.toLowerCase()}${kind === selected ? ' selected' : ''}`} disabled={kind === 'CRYO' && !!cryoOwner}
      onClick={() => { useGame.setState({ error: '' }); send({ type: 'class', class: kind }); }}>
      <PassiveIcon kind={kind}/><span><strong>{kits[kind].name}</strong><small>{kind === 'CRYO' && cryoOwner ? `Selected by ${cryoOwner.name}` : kits[kind].role}</small></span><b>{kind === selected ? '✓' : '+'}</b>
    </button>)}</div>
    <div className="class-descriptions">
      <article><PassiveIcon kind={selected}/><div><h3>{kit.passive}<small>Passive</small></h3><p>{kit.description}</p></div></article>
      {(['q', 'e'] as const).map(slot => <article key={slot}><img src={`/assets/skills/${kit[slot].icon}.png`} alt=""/><div><h3><kbd>{slot.toUpperCase()}</kbd>{kit[slot].name}<small>{kit[slot].cooldown} s cooldown</small></h3><p>{kit[slot].description}</p></div></article>)}
    </div>
  </section>;
}

export function SkillBar({ actor }: { actor?: Actor }) {
  const { room, connected } = useGame(); if (!room || !actor) return null;
  const kind = classNames[actor.kit.kind], kit = kits[kind], state = actor.kit, tick = world.motionTick;
  const kirill = world.kirill, kirillStatus = kirill?.statuses.get(actor.id);
  const canCast = connected && actor.hp > 0 && tick >= (kirillStatus?.stunnedUntil ?? 0)
    && !isCutscene(world.bruno.phase, world.fightPhase, kirill?.phase);
  const laserCooldown = Math.max(0, ((kirillStatus?.laserReady ?? 0) - tick) / 60);
  const laserMaxCooldown = room.settings.kirill?.laserCooldown ?? 3;
  const gemActive = isBrunoActive(world.bruno.phase), finale = world.fightPhase === FightPhase.final;
  const timurStacks = world.bossHp > 0 && (finale || !gemActive) ? world.frost.timur.stacks : 0;
  const brunoStacks = gemActive ? world.frost.bruno.stacks : 0;
  const both = finale && world.bossHp > 0 && gemActive;
  const frostLabel = both ? `Timur ${timurStacks}/10, Bruno ${brunoStacks}/10` : `${timurStacks + brunoStacks}/10`;
  const passive = kind === 'ACE' ? `${state.stacks}/10` : kind === 'QUEEN' ? `${state.brood}/3` : both ? `${timurStacks} · ${brunoStacks}` : frostLabel;
  const hasLaser = kirill?.phase === KirillPhase.final;
  return <div className={`skill-bar skill-bar--${kind.toLowerCase()}${hasLaser ? ' skill-bar--kirill' : ''}`} aria-label={`${kit.name} abilities`}>
    <div className="skill-slot skill-passive" tabIndex={0} aria-label={`${kit.passive}: ${kind === 'CRYO' ? frostLabel : passive}`}><PassiveIcon kind={kind}/><span className="skill-counter">{passive}</span><span className="skill-key">P</span><div className="skill-tooltip"><strong>{kit.passive}</strong>{kind === 'CRYO' && both && <p>{frostLabel}</p>}<p>{kit.description}</p></div></div>
    {(['q', 'e'] as const).map(slot => {
      const skill = kit[slot], ready = slot === 'q' ? state.qReady : state.eReady, until = slot === 'q' ? state.qUntil : state.eUntil;
      const cooldown = Math.max(0, (ready - tick) / 60), active = until > tick;
      const unavailable = slot === 'e' && (kind === 'QUEEN' && state.brood === 0 || kind === 'CRYO' && timurStacks + brunoStacks === 0);
      return <div className="skill-slot" key={slot}><button type="button" aria-label={`${skill.name} (${slot.toUpperCase()})${cooldown > 0 ? `, ${Math.ceil(cooldown)} seconds cooldown` : ''}`}
        disabled={!canCast || cooldown > 0 || unavailable}
        className={`skill-button${active ? ' active' : ''}`} onClick={() => window.dispatchEvent(new CustomEvent('cast-skill', { detail: slot.toUpperCase() }))}>
        <img src={`/assets/skills/${skill.icon}.png`} alt=""/>
        {cooldown > 0 && <span className="skill-cooldown" style={{ background: `linear-gradient(to top, #090c12cf ${cooldown / skill.cooldown * 100}%, #090c1240 0)` }}>{Math.ceil(cooldown)}</span>}
        <span className="skill-key">{slot.toUpperCase()}</span>{active && <span className="skill-active-time">{((until - tick) / 60).toFixed(1)}s</span>}
      </button><div className="skill-tooltip"><strong>{skill.name} <small>{skill.cooldown} s cooldown</small></strong><p>{skill.description}</p></div></div>;
    })}
    {hasLaser && (
      <div className="skill-slot">
        <button type="button" className="skill-button" aria-label="Electric laser (R)" disabled={!canCast || laserCooldown > 0}
          onClick={() => window.dispatchEvent(new CustomEvent('cast-skill', { detail: 'R' }))}>
          <img src="/assets/kirill/electric-laser.svg" alt=""/>
          <span className="skill-key">R</span>
          {laserCooldown > 0 && <span className="skill-cooldown" style={{ background: `linear-gradient(to top, #090c12cf ${Math.min(100, laserCooldown / laserMaxCooldown * 100)}%, #090c1240 0)` }}>{Math.ceil(laserCooldown)}</span>}
        </button>
        <div className="skill-tooltip"><strong>Electric laser <small>{laserMaxCooldown} s cooldown</small></strong><p>Aim at a coconut and press R to destroy it safely.</p></div>
      </div>
    )}
    {kind === 'QUEEN' && state.shield > 0 && <span className="swarm-charges">{state.shield} charges</span>}
  </div>;
}
