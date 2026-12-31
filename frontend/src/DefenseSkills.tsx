import { elementals, elements, formatAmount, slowLevels, type Combo, type ComboLevel, type DefenseBalance, type Element, type GunLevel } from './defense';
import { t } from './i18n.mjs';

export const freezeChance = [2, 5, 10, 15];

export function gunInfo(level: GunLevel) {
  return t`Single target · ${level.critChance}% chance to deal ${level.critPercent}% damage.`;
}

export function goldLabel(tower: Element | Combo) {
  if (tower === 'CRUCIBLE') return t('Gold per second of burning');
  if (tower === 'ELECTROLYSIS') return t('Gold per hit');
  if (tower === 'MINT') return t('Gold per 10 deaths');
  return t('Gold on death');
}

export function slowLabel(tower: Element | Combo) {
  return tower === 'TIDE' ? t('Max slow (%)') : tower === 'STATUE' ? t('Slow per layer (%)') : t('Slow (%)');
}

export function stoneInfo(percent: number) {
  return t`Philosopher’s Stone · Hits refresh your 5s mark. If the enemy dies, you earn an extra ${percent}% of its bounty whoever kills it.`;
}

export function skillInfo(type: Combo, level: ComboLevel, balance: DefenseBalance, factor = 1, tier = 1) {
  const { tripleSkills: skills, mintPool, alchemyGold, engineerSkills } = balance;
  const slow = slowLevels(balance, type)?.[tier - 1];
  const push = engineerSkills.pushDistance[tier - 1];
  const skill = formatAmount(level.skillDamage * factor);
  const burn = formatAmount(level.burnDamage * factor);
  switch (type) {
    case 'CRUCIBLE': {
      const rate = alchemyGold.crucible[tier - 1];
      return t`Gold Rush · Burns nearby enemies for ${burn}/s. Each second adds ${rate}% of the bounty for you, up to ${rate * 10}%. Death leaves a pool that ignites enemies for ${skill}/s.`;
    }
    case 'STATUE': return t`Gilding · Each layer slows by ${slow}%. Five layers stun for 1.5s unless immune. A shattered statue pays you ${alchemyGold.statue[tier - 1]}% extra and deals ${skill} shard damage.`;
    case 'ELECTROLYSIS': {
      const rate = alchemyGold.electrolysis[tier - 1];
      return t`Metal Ionization · Lightning chains to up to 5 targets. Each hit pays you ${rate}% of the bounty, up to ${rate * 5}% per enemy. Kill rewards stay intact.`;
    }
    case 'ACID': return t`Corrosion · Acid deals ${skill} every 0.5s. Each second increases all incoming damage by 5%, up to 30%. Lasts 3s after leaving.`;
    case 'MINT': return t`Golden pool · Every 10 nearby deaths pay you ${alchemyGold.mint[tier - 1]}% of their total bounty. Waits for the nearest enemy in range, then creates a pool that deals ${formatAmount(level.damage * factor)} physical damage every ${formatAmount(mintPool.intervalSeconds)}s for ${mintPool.durationSeconds}s.`;
    case 'FLAMETHROWER': return t`Overheat · Burns for ${burn}/s. Cone damage rises by 20% each second to +100%. After 5s the barrel cools for 1.5s.`
      + ' ' + t`Napalm · Each direct hit adds +${engineerSkills.napalmPercent[tier - 1]}% incoming fire damage for ${engineerSkills.napalmSeconds}s. Max stacks: ${engineerSkills.napalmMaxStacks}.`;
    case 'CRYOCANNON': return t`Brittleness · Slows by ${slow}%. A ${freezeChance[tier - 1]}% chance to freeze for 3s. Frozen enemies take double damage. They cannot freeze again for 3s after thawing.`;
    case 'RAILGUN': return t('Electromagnetic Acceleration · Pierces the entire line. Each enemy adds 30% damage to subsequent hits, up to +300%.');
    case 'HYDROCANNON': return push
      ? t`Water Hammer · Pierces in a line. After 3s under the jet, pushes enemies back ${push} units along their route, at most once every 5s.`
      : t('Water Hammer · Pierces in a line. Pushback is disabled.');
    case 'SYNTHESIZER': return t`Elemental Resonance · Every 5s switch between mass slow (${slow}%), chain stuns, water splash (+${skill}) and burning (${burn}/s).`;
    case 'INSTABILITY': return t`Cascade Reaction · Slow by ${slow}%, burn for ${burn}/s, then charge. All three trigger a ${skill} damage blast and a 1s stun.`;
    case 'CYCLONE': return t`Ice Cyclone · A 3s moving storm slows enemies inside by ${slow}%. Each enemy adds one strike/s, up to ${skills.cycloneMaxRate}. Each strike deals ${skill}.`;
    case 'GEYSER': return t`Eruption · Electric damage or death shatters the obsidian shell, dealing ${skill} damage to nearby enemies.`;
    case 'ION': return t`Ionization · Gas deals ${skill} every ${formatAmount(skills.ionPulseTicks / 60)}s for 3s. Each death adds ${skills.ionBonusPercent}% damage and 0.5s, up to ${skills.ionMaxStacks} times.`;
    case 'THERMAL': return t`Three cold/hot pairs deal ${skill}% of max HP, halved against boss wave enemies and elementals. Hits refresh the 5s timer. Ranges cannot overlap.`;
    case 'SUPERCONDUCTOR': return t`Cryo Discharge · Slows by ${slow}% on hit. Every 4th charge deals +${skill} damage and stuns for 1.5s.`;
    case 'TIDE': return t`Permafrost · Ice slows up to ${slow}%, then briefly freezes enemies. They cannot freeze again for 3s after thawing.`;
    case 'PLASMA': return t`Overload · Every 5th hit stuns, explodes for ${skill} and ignites neighbors for ${burn}/s.`;
    case 'STORM': return t`Conductivity · Every 0.5s, lightning deals ${skill} damage and briefly stuns up to 3 wet enemies.`;
    case 'STEAM': return t`Cascade · Steam deals ${skill} damage every 0.5s and burns for ${burn}/s after exit.`;
  }
}

export function branchName(element: Element) {
  return element === 'NEUTRAL' ? t('Alchemist') : element === 'PHYSICAL' ? t('Engineer') : t(elements[element].name);
}

export function basicInfo(element: Element, balance: DefenseBalance) {
  const { fire, burnSeconds, floodPercent, bouncePercent } = balance;
  switch (element) {
    case 'FIRE': return t`Repeat hits ignite the target and nearby enemies for ${fire[0].burnDamage} damage/s for ${burnSeconds}s.`;
    case 'WATER': return t`Flood hits the impact area after 0.5s for ${floodPercent}% damage.`;
    case 'ELECTRIC': return t`Thunderstrike bounces to the two nearest enemies within ${balance.electric[0].effectRadius} units of the target for 30% damage each. All hits stun for 0.5s. Stuns cannot be extended and grant 2s of immunity when they end.`;
    case 'FROST': return t`Frost bounces to two neighbors for ${bouncePercent}% damage. All hits slow by ${balance.slowPercent.FROST[0]}% for 3s.`;
    case 'NEUTRAL': return stoneInfo(balance.alchemyGold.neutral[0]);
    case 'PHYSICAL': return gunInfo(balance.physical[0]);
  }
}

export function auraInfo(level: DefenseBalance['synthesizer'][number]) {
  return t`Matching towers within ${level.auraRadius} gain +${level.bonusPercent}% damage. Only the strongest aura applies. Excludes synthesizers.`;
}

export function ElementalInfo({ element, balance }: { element: Element; balance: DefenseBalance }) {
  const boss = elementals[element];
  const skills = balance.mentorSkills;
  const { hpMultiplier, damage } = balance.elementals[element];
  return <>
    {boss.element === 'NEUTRAL' ? <>
      <small>{t`Adaptation · Every ${skills.hits} consecutive hits of one element grant +${skills.resistancePercent}% resistance to it, up to ${skills.capPercent}%. Each hit refreshes the ${skills.resistanceSeconds}s timer. Excludes physical and neutral damage.`}</small>
      <small>{t`AI Transformation · On damage, disables towers within ${skills.pulseRadius} units for ${skills.disableSeconds}s. Cooldown ${skills.cooldownSeconds}s.`}</small>
      <small>{t`Future Mentees · On the first lethal hit, jumps ${skills.jumpTiles} tiles ahead with ${skills.revivePercent}% HP.`}</small>
    </> : <small>{t(boss.skill, formatAmount(balance.armorPercent))}</small>}
    {'extra' in boss && <small>{t(boss.extra)}</small>}
    <small>{t`Wave HP ×${formatAmount(hpMultiplier)} · ${damage} goal damage`}</small>
  </>;
}
