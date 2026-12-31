import type { DefenseRoom, Tower, Element } from './defense';

export const talentGroups = {
  'Unlock waves': [
    ['branchWave', 'Branch', 1, 9999],
    ['pathWave', 'Specialization', 1, 9999],
    ['ultimateWave', 'Final talent', 1, 9999],
  ],
  'Economy': [
    ['killGold', 'Personal bounty +%', 0, 1000],
    ['refund', 'Sale refund %', 0, 100],
    ['economyOrb', 'Orb discount %', 0, 100],
  ],
  'Banker': [
    ['rate', 'Interest rate %', 0, 100],
    ['intervalReduction', 'Interest interval −%', 0, 99],
  ],
  'Financial Empire': [
    ['capitalStep', 'Gold per step', 1, 10000000],
    ['capitalPower', 'Damage per step +%', 0, 1000],
    ['capitalCap', 'Maximum damage bonus %', 0, 5000],
    ['paymentStep', 'Payments per bonus', 1, 100],
    ['paymentFactor', 'Bonus payout ×', 1, 100],
  ],
  'Entrepreneur': [
    ['buildDiscount', 'Build discount %', 0, 100],
    ['upgradeDiscount', 'Upgrade discount %', 0, 100],
  ],
  'Monopoly': [
    ['couponStep', 'Paid upgrades per coupon', 1, 100],
    ['couponDiscount', 'Coupon discount %', 0, 100],
    ['freeLevels', 'Free levels on first build', 0, 3],
  ],
  'Engineering': [
    ['engineeringSpeed', 'Attack speed +%', 0, 500],
    ['engineeringRange', 'Attack range +%', 0, 500],
    ['recovery', 'Recovery speed +%', 0, 500],
  ],
  'Gunsmith': [
    ['favoriteLimit', 'Favorite slots', 1, 20],
    ['favoriteDamage', 'Favorite damage +%', 0, 1000],
    ['disableReduction', 'Disable time −%', 0, 100],
  ],
  'Superweapon': [
    ['legendLimit', 'Assignments per wave', 1, 20],
    ['electricPower', 'Lightning damage ×', 1, 1000],
    ['electricTargets', 'Lightning targets', 1, 64],
    ['firePower', 'Fire damage ×', 1, 1000],
    ['burnPower', 'Burn damage ×', 1, 1000],
    ['deathBlast', 'Death blast % max HP', 0, 100],
    ['deathRadius', 'Death blast radius', 1, 5000],
    ['frostPower', 'Frost damage ×', 1, 1000],
    ['frostSlow', 'Frost slow %', 0, 100],
    ['frostBounces', 'Frost bounces', 0, 64],
    ['waterPower', 'Water damage ×', 1, 1000],
    ['floodCount', 'Floods per shot', 1, 12],
    ['floodDamage', 'Flood damage %', 0, 1000],
    ['floodDelay', 'Flood interval ms', 20, 5000],
    ['gunPower', 'Machine gun damage ×', 1, 1000],
    ['gunTargets', 'Machine gun targets', 1, 64],
    ['markPower', 'Transmuter gold ×', 1, 100],
    ['markTargets', 'Transmuter targets', 1, 64],
  ],
  'Mass Production': [
    ['lowLevel', 'Low tier ceiling', 1, 4],
    ['lowDiscount', 'Low tier discount %', 0, 100],
    ['massStep', 'Towers per step', 1, 288],
    ['massSpeed', 'Speed per step +%', 0, 500],
    ['massCap', 'Maximum speed bonus %', 0, 500],
  ],
  'Factory': [
    ['copyStep', 'Paid builds per copy', 1, 100],
    ['lowPower', 'Low tier damage +%', 0, 1000],
  ],
  'Magic': [
    ['burnDuration', 'Burn duration +%', 0, 500],
    ['magicSlow', 'Slow duration +%', 0, 500],
    ['advantage', 'Advantage % of base', 100, 1000],
    ['magicOrb', 'Magic orb discount %', 0, 100],
  ],
  'Element Lord': [
    ['openPower', 'Damage per unlocked element +%', 0, 500],
    ['dualDiscount', 'Dual tower discount %', 0, 100],
  ],
  'Elemental Chaos': [
    ['chaosTypes', 'Distinct damage types', 2, 6],
    ['chaosWindow', 'Reaction window (s)', 1, 60],
    ['chaosCooldown', 'Reaction cooldown (s)', 1, 300],
    ['chaosFireRadius', 'Fire blast radius', 1, 5000],
    ['chaosFire', 'Blast % of victim HP', 0, 100],
    ['chaosRadius', 'Water and ice radius', 1, 5000],
    ['chaosPush', 'Wave knockback', 0, 5000],
    ['chaosFreeze', 'Freeze duration (s)', 1, 60],
    ['chaosLightning', 'Lightning hit ×', 1, 1000],
    ['chaosDamage', 'Vulnerability +%', 0, 1000],
    ['chaosDuration', 'Vulnerability (s)', 1, 60],
    ['chaosGold', 'Instant bounty %', 0, 1000],
  ],
  'Specialist': [
    ['closedPower', 'Damage per locked element +%', 0, 500],
    ['basicSpeed', 'Basic tower speed +%', 0, 500],
  ],
  'Absolute Element': [
    ['primaryPower', 'Primary damage +%', 0, 1000],
    ['physicalCrit', 'Machine gun crit chance %', 0, 100],
    ['neutralFactor', 'Neutral damage % of base', 0, 1000],
  ],
  'Defense': [
    ['doorHp', 'Door HP bonus', 0, 10000],
    ['doorRadius', 'Exit radius', 1, 5000],
    ['doorDamage', 'Near exit damage +%', 0, 1000],
    ['repair', 'Repair per wave', 0, 1000],
  ],
  'Guardian': [
    ['guardianHp', 'Extra maximum HP', 0, 10000],
    ['shieldHp', 'Wave shield HP', 0, 10000],
    ['shieldSeconds', 'Wave shield (s)', 1, 600],
    ['doorSpeed', 'Near exit speed +%', 0, 500],
  ],
  'Impregnable Fortress': [
    ['saves', 'Saves per match', 1, 100],
    ['saveCooldownWaves', 'Save cooldown (waves)', 1, 9999],
    ['saveHp', 'Remaining HP', 1, 100],
    ['saveSeconds', 'Invulnerability (s)', 1, 600],
    ['teamDamage', 'Team damage +%', 0, 1000],
    ['teamSeconds', 'Team boost (s)', 1, 600],
    ['saveRepair', 'Emergency repair', 0, 10000],
  ],
  'Chronomancer': [
    ['chronoSlow', 'Chronomancer slow duration +%', 0, 500],
    ['corridorSlow', 'Corridor slow %', 0, 100],
    ['pushPower', 'Knockback +%', 0, 500],
  ],
  'Time Lord': [
    ['rewindSeconds', 'Rewind (s)', 1, 15],
    ['rewindCooldown', 'Rewind cooldown (s)', 1, 600],
  ],
  'Adventure': [
    ['fishBonus', 'Fishing gold +%', 0, 1000],
    ['extraChoices', 'Extra boss options', 0, 12],
    ['specialDamage', 'Elemental and mercenary damage +%', 0, 1000],
  ],
  'Angler': [
    ['extraCharges', 'Extra casts in duo', 0, 6],
    ['extraSolo', 'Extra casts solo', 0, 12],
    ['zoneBonus', 'Catch zone +%', 0, 300],
  ],
  'Lord of the Depths': [
    ['goldChance', 'Gold chance %', 0, 100],
    ['repairChance', 'Repair chance %', 0, 100],
    ['hasteChance', 'Haste chance %', 0, 100],
    ['baitChance', 'Bait chance %', 0, 100],
    ['orderChance', 'Teahouse chance %', 0, 100],
    ['exchangeChance', 'IMOEX chance %', 0, 100],
    ['fishFactor', 'Catch gold ×', 1, 100],
    ['fishRepair', 'Catch repair', 0, 1000],
    ['hasteSpeed', 'Catch speed +%', 0, 500],
    ['hasteSeconds', 'Haste (s)', 1, 600],
    ['baitRadius', 'Bait radius', 1, 5000],
    ['baitHp', 'Bait HP', 1, 10000],
    ['baitSeconds', 'Bait lifetime (s)', 1, 600],
  ],
  'Hunter': [
    ['hunterDamage', 'Hunter damage +%', 0, 1000],
    ['killPower', 'Per elemental kill +%', 0, 1000],
    ['cooldownReduction', 'Item cooldown −%', 0, 99],
  ],
  'Godslayer': [
    ['huntSeconds', 'Hunt (s)', 1, 600],
    ['huntDamage', 'Marked target damage +%', 0, 1000],
    ['huntCooldown', 'Hunt cooldown (s)', 1, 600],
    ['huntRefund', 'Cooldown refund %', 0, 100],
  ],
} as const;
export type TalentGroup = keyof typeof talentGroups;
export type TalentValues = Record<(typeof talentGroups)[TalentGroup][number][0], number>;
export const branches = [
  ['ECONOMY', 'Economy', 'Financial Literacy', '#ffcf70',
    ['BANKER', 'Banker', 'Financial Empire'], ['ENTREPRENEUR', 'Entrepreneur', 'Monopoly']],
  ['ENGINEERING', 'Engineering', 'Modernization', '#80d8f6',
    ['GUNSMITH', 'Gunsmith', 'Superweapon'], ['PRODUCTION', 'Mass Production', 'Factory']],
  ['MAGIC', 'Magic', 'Magic Academy', '#c4a0ff',
    ['ELEMENTS', 'Element Lord', 'Elemental Chaos'], ['SPECIALIST', 'Specialist', 'Absolute Element']],
  ['DEFENSE', 'Defense', 'Fortification', '#99e699',
    ['GUARDIAN', 'Guardian', 'Impregnable Fortress'], ['CHRONOMANCER', 'Chronomancer', 'Time Lord']],
  ['ADVENTURE', 'Adventure', 'Lucky Star', '#ff9c83',
    ['ANGLER', 'Angler', 'Lord of the Depths'], ['HUNTER', 'Hunter', 'Godslayer']],
] as const;
type Branch = (typeof branches)[number];
export type Talents = {
  branch: Branch[0]; path?: Branch[4 | 5][0]; ultimate?: boolean; primary?: Element;
  freeLevel?: boolean; coupon?: boolean; freeBuilds?: number; assignments?: number;
  upgrades?: number; builds?: number; payments?: number; elementalKills?: number;
  readyAt?: number; huntUntil?: number; huntTarget?: number; hasteUntil?: number;
};
export type Defender = DefenseRoom['players'][number];

export function needsChoice(room: DefenseRoom, me: Defender) {
  const s = room.rules.balance.talents, p = me.talents;
  return !p ? room.wave >= s.branchWave : !p.path ? room.wave >= s.pathWave :
    p.ultimate && p.path === 'SPECIALIST' && !p.primary;
}

export function priceFor(s: TalentValues, me: Defender, tower: Tower, cost = tower.cost, level = 1) {
  let factor = (100 - me.discount) / 100;
  const p = me.talents;
  if (p?.path === 'ENTREPRENEUR') factor *= 1 - (level === 1 ? s.buildDiscount : s.upgradeDiscount) / 100;
  if (p?.path === 'PRODUCTION' && level <= s.lowLevel) factor *= 1 - s.lowDiscount / 100;
  if (p?.path === 'ELEMENTS' && tower.dual) factor *= 1 - s.dualDiscount / 100;
  if (level > 1 && p?.coupon) factor *= 1 - s.couponDiscount / 100;
  return Math.round(cost * factor + 1e-9);
}

export function towerRange(room: DefenseRoom, owner: number, range: number) {
  return room.players.find(p => p.id === owner)?.talents?.branch === 'ENGINEERING'
    ? Math.round(range * (1 + room.rules.balance.talents.engineeringRange / 100)) : range;
}

export function talentSpot(rules: DefenseRoom['rules']) {
  return { x: rules.width * 500 / 1400, y: rules.height * 62 / 1123, radius: 85 };
}
