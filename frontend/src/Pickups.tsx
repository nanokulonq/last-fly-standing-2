import { t } from './i18n.mjs';
import { playerSettings } from './progression';
import { useGame, world, type Actor } from './store';

export const pickupKinds = [
  { name: 'Heart', icon: 'heart', description: 'Restore 1 HP, up to maximum health. Full-health flies leave hearts for teammates.' },
  { name: 'Acceleration', icon: 'acceleration', description: 'For this match, projectile damage grows with distance travelled, reaching ×2 at the arena edge in the firing direction.' },
  { name: 'Nuke', icon: 'nuke', description: 'At collection, choose one active, vulnerable, living boss with equal probability. Track that boss for 0.75 s, then deal the configured percentage of its maximum HP. The bomb stays bound to that target and cannot carry into another life or encounter phase.' },
  { name: 'Slow Time', icon: 'slow_time', description: 'For a random 5–7 s, enemy projectile, arrow and turnstile flight, and boss movement and attacks run at half speed for the whole team. Players keep normal speed; turnstiles keep their rotation.' },
  { name: 'Revival', icon: 'revive', description: 'Rare: revive a random fallen teammate with one full heart (2 HP), full stamina and 1 s of protection. Appears only while a teammate is dead.' },
  { name: 'Coffee', icon: 'coffee', description: 'Immediately refill stamina and double stamina regeneration for 12 s.' },
  { name: 'Ghost Fly', icon: 'ghost_fly', description: 'Ignore all damage for 8 s. Each weapon volley spends 0.25 s of remaining protection, including companion fire in that volley.' },
  { name: 'Decoy', icon: 'decoy', description: 'Leave a fly copy for 6 s. New directed boss attacks prefer decoys; an attack already in progress keeps its target. On expiry, clear enemy projectiles, arrow shafts and turnstile bars within 220 units.' },
  { name: 'Last Chance', icon: 'last_chance', description: 'For this match, gain damage as health falls: ×1 at full HP, approaching ×3 near zero. Glow red at one full heart (2 HP) or less.' },
  { name: 'Rewind', icon: 'rewind', description: 'Block one lethal hit and return to your position and HP from 3 s ago (or the earliest available moment), with 1 s of protection. Leaves a short trail. One stored charge.' },
];
export const pickupIcon = (kind: number) => `/assets/pickups/${pickupKinds[kind].icon}.svg`;

export function PickupGuide() {
  return <details className="pickup-guide"><summary>{t("Hearts & upgrades")}</summary><p>{t("Touch a drop to collect it. Hearts last 5 s; upgrades last 30 s and can be combined. Repeat copies refresh timed effects; match upgrades do not stack. Temporary effects reset between waves. Acceleration, Last Chance and an unspent Rewind charge last until the match ends.")}</p>
    <div>{pickupKinds.map((p,kind)=><article key={p.icon}><img src={pickupIcon(kind)} alt=""/><div><strong>{t(p.name)}</strong><p>{t(p.description)}</p></div></article>)}</div>
  </details>;
}

export function PickupStatus({ actor }: { actor?: Actor }) {
  const { id, room } = useGame(), tick=world.motionTick, buff=world.pickups.buffs.find(b=>b.id===id);
  const entries: { kind:number; value:string }[]=[];
  if (world.pickups.slowUntil > tick) entries.push({kind:3,value:t`${((world.pickups.slowUntil-tick)/60).toFixed(1)}s · team`});
  if (buff && actor && actor.hp>0) {
    if (buff.flags&1) entries.push({kind:1,value:'×1–2'});
    if (buff.flags&2) entries.push({kind:8,value:`×${(1+2*(1-actor.hp/(room ? playerSettings(room, id).playerHp : 10))).toFixed(2)}`});
    if (buff.flags&4) entries.push({kind:9,value:t('1 charge')});
    for (const [kind,until] of [[5,buff.coffeeUntil],[6,buff.ghostUntil],[7,buff.decoyUntil]])
      if (until>tick) entries.push({kind,value:t`${((until-tick)/60).toFixed(1)}s`});
  }
  return <div className="pickup-status">
    <div className="pickup-effects" aria-label={t("Active upgrades")}>{entries.map(({kind,value})=><div className="pickup-effect" key={kind} tabIndex={0} aria-label={`${t(pickupKinds[kind].name)}: ${value}. ${t(pickupKinds[kind].description)}`}>
      <img src={pickupIcon(kind)} alt=""/><span>{value}</span><div className="pickup-tooltip"><strong>{t(pickupKinds[kind].name)}</strong><p>{t(pickupKinds[kind].description)}</p></div>
    </div>)}</div>
  </div>;
}
