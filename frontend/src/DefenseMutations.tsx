import { t } from './i18n.mjs';
import type { DefenseRoom } from './defense';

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

// Rules that do not fit the in-match panel.
const notes: { [K in Mutation]?: () => string } = {
  KINSHIP: () => t('The bonus lasts until the enemy dies.'),
  MATRYOSHKA: () => t('Kill the copies to clear the wave. Never appears on waves with Arthur.'),
  LINK: () => t('Partners enter together through opposite doors. A revival breaks the bond.'),
  ADAPTATION: () => t('Physical and neutral hits ignore this resistance and break the streak.'),
  INVERSION: () => t('Physical and neutral damage do not change.'),
  ESCORT: () => t('One general comes through each door with the first enemies. Kill both to clear the wave. They give no gold.'),
  WEALTH_TAX: () => t('The step grows to 5,000 gold from wave 20, 10,000 from wave 40 and 25,000 from wave 61.'),
  FISHING: () => t('Applies to casts made before this wave is cleared.'),
  SALE: () => t('Multiplies with your personal discount.'),
  EMPLOYER: () => t('Never appears on boss waves.'),
};

export function MutationGuide({ odds }: { odds: DefenseRoom['rules']['mutationOdds'] }) {
  const groups = [
    ['common', t('Common mutations')], ['rare', t('Rare mutations')],
    ['legendary', t('Legendary mutations')], ['positive', t('Positive mutations')],
  ] as const;
  return <>
    <p>{t('A mutation changes a whole wave and is the same for every team. Waves that can mutate are marked in Defense settings. Each marked wave gets one random mutation, including boss waves.')}</p>
    <p>{t('The panel in the upper-left corner shows the mutations of the current and next waves, so you can prepare in advance.')}</p>
    <p>{t('Survivors keep their mutation on later waves. Upside Down, Fishing Day, Sale and Black Friday work on your map from the start of the wave until your team kills all its enemies. Mercenaries and summoned elementals do not mutate.')}</p>
    <p>{t('The wave number determines the category chances. Each available mutation in that category is equally likely.')}</p>
    <div className="td-guide-odds">
      <table>
        <thead><tr><th scope="col">{t('Waves')}</th>{groups.map(([kind, title]) =>
          <th key={kind} scope="col" data-kind={kind}>{title}</th>)}</tr></thead>
        <tbody>
          <tr><th scope="row">1–{odds[0].fromWave - 1}</th><td colSpan={groups.length}>{t('No mutation')}</td></tr>
          {odds.map((row, i) => <tr key={row.fromWave}>
            <th scope="row">{row.fromWave}{odds[i + 1] ? '–' + (odds[i + 1].fromWave - 1) : '+'}</th>
            {groups.map(([kind]) => <td key={kind}>{row[kind]}%</td>)}
          </tr>)}
        </tbody>
      </table>
    </div>
    {groups.map(([kind, title]) => <section key={kind}>
      <h3>{title}</h3>
      <div className="td-guide-grid">
        {(Object.keys(mutations) as Mutation[]).filter(id => mutations[id][0] === kind).map(id => {
          const [, name, description] = mutations[id];
          return <article key={id} className="td-guide-mutation" data-kind={kind}>
            <h4>{name()}</h4>
            <p>{description(1)}</p>
            {notes[id] && <p>{notes[id]()}</p>}
          </article>;
        })}
      </div>
    </section>)}
  </>;
}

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
