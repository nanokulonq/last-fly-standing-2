import { t } from './i18n.mjs';

const categories = {
  common: () => t('Common mutation'),
  rare: () => t('Rare mutation'),
  legendary: () => t('Legendary mutation'),
  positive: () => t('Positive mutation'),
};

const mutations = {
  ADRENALINE: ['common', () => t('Adrenaline'), () => t('+0.7% speed per 1% HP lost.')],
  PACK: ['common', () => t('Pack'), () => t('−5% damage taken per ally within 300, up to 35%.')],
  LONER: ['common', () => t('Loner'), () => t('No allies within 300 grants +50% speed and 25% damage resistance.')],
  SECOND_WIND: ['common', () => t('Second Wind'), () => t('Below 20% HP, cleanses debuffs and heals 20% of max HP once.')],
  THICK_HIDE: ['common', () => t('Thick Hide'), () => t('The first 3 hits deal 80% less damage.')],
  BERSERK: ['common', () => t('Berserk'), () => t('Double damage to doors.')],
  HASTE: ['common', () => t('Haste'), () => t('Double speed for the first 5s after spawning.')],
  REBOUND: ['common', () => t('Rebound'), () => t('Double speed for 2s after a stun ends.')],
  HEAVYWEIGHT: ['common', () => t('Heavyweight'), () => t('+50% HP, −50% speed. Immune to slows, stuns, knockback and freezing.')],
  KINSHIP: ['rare', () => t('Blood Ties'), () => t('Each death within 400 grants +5% speed and +5% base HP, up to 10 times.')],
  MATRYOSHKA: ['rare', () => t('Matryoshka'), () => t('Final death spawns 2 copies with 25% HP, 150% speed, no skills or bounty.')],
  PHASE: ['rare', () => t('Phase Shift'), () => t('Every 6s, untargetable and immune to damage for 1.5s until reaching the doors.')],
  EMP: ['rare', () => t('Electromagnetic Pulse'), () => t('Deaths charge the nearest tower. At 5 charges it shuts down for 3s, then resists charges for 5s.')],
  LINK: ['rare', () => t('Immortal Bond'), () => t('Kill both partners within 6s or the first revives once with 50% HP.')],
  ADAPTATION: ['rare', () => t('Adaptation'), () => t('Every 3 consecutive hits of one element grant 15% resistance, up to 60%. Hits refresh it for 10s.')],
  ONE_FOR_ALL: ['legendary', () => t('One for All'), () => t('Other living enemies of this wave share half of each hit.')],
  INVERSION: ['legendary', () => t('Upside Down'), () => t('Elemental strengths and weaknesses reverse until this wave is cleared.')],
  ESCORT: ['legendary', () => t('Escort'), () => t('Each General Zhukov has 10× HP and halves damage to enemies from his entrance.')],
  WEALTH_TAX: ['legendary', () => t('Wealth Tax'), (wave: number) => t`At spawn, +5% HP as a shield per ${wave < 20 ? 1000 : wave < 40 ? 5000 : wave <= 60 ? 10000 : 25000} team gold, up to 100%.`],
  APOCALYPSE: ['legendary', () => t('Apocalypse'), () => t('Each enemy rolls a random common mutation at spawn.')],
  GOLD_RUSH: ['positive', () => t('Gold Rush'), () => t('Double kill bounties.')],
  FISHING: ['positive', () => t('Fishing Day'), () => t('Double fishing rewards.')],
  SALE: ['positive', () => t('Sale'), () => t('Towers cost 20% less to build and upgrade.')],
  BLACK_FRIDAY: ['positive', () => t('Black Friday'), () => t('Selling a tower returns 100% of the gold spent.')],
  EMPLOYER: ['positive', () => t('Generous Employer'), () => t('Each defender gets an extra item choice for clearing the wave.')],
} as const;

export type Mutation = keyof typeof mutations;

export function MutationInfo({ id, wave }: { id?: Mutation; wave: number }) {
  const details = id && mutations[id];
  if (!details) return <div className="td-mutation">{t`Wave ${wave}`} · {t('No mutation')}</div>;
  const [category, name, description] = details;
  return <div className="td-mutation" data-kind={category}>
    <span>{t`Wave ${wave}`} · {categories[category]()}</span>
    <strong>{name()}</strong>
    {description(wave)}
  </div>;
}
