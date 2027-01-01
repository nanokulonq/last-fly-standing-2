import { useRef, useState, type ReactNode } from 'react';
import { t } from './i18n.mjs';
import {
  catalog, categories, comboId, comboLevels, elementals, elements, enemyModels, itemArt, requiredElements,
  rewards, towerArt, type DefenseRoom, type Element, type WaveDefinition,
} from './defense';
import { MercenaryList } from './DefenseMercenaries';
import { MutationGuide } from './DefenseMutations';
import { itemDescription, itemKind, itemName } from './DefenseItems';
import { auraInfo, basicInfo, branchName, ElementalInfo, skillInfo } from './DefenseSkills';

type Rules = DefenseRoom['rules'];

export function interestTiers() {
  return t('The first 50,000 gold earns your full rate, the next 150,000 earns half, and any gold above 200,000 earns 20% of your rate.');
}

function Basics({ rules }: { rules: Rules }) {
  const tips = [
    [t('Build your first tower'), t('Your class unlocks one branch. Open it on the bottom bar or with Q/W/E/R/T/Y, press Q for the basic tower, then left-click a highlighted cross. Build at any distance, even during waves. Esc cancels placement.')],
    [t('Upgrade and aim'), t('Select your tower. Q upgrades it up to level 4, E sells it for 80% of your investment. T switches most towers between shooting the nearest enemy and sticking to the first target in range. Right-click to aim a Railgun or Hydrocannon.')],
    [t('Survive each wave'), t('Waves are endless. Once all enemies have spawned, the next countdown begins when any team clears its wave or 15 seconds pass. Survivors stay on the map.')],
    [t('Economy'), t('Solo defenders keep the full bounty. Teammates split each bounty equally, whoever lands the final hit. Each player starts training with 100,000 gold.')],
    [t('Interest'), t`The base rate is ${rules.interestPercent}%.` + ' ' + interestTiers()],
    [t('Talents'), t('Press Tab or click the tree by the shop. Choose different branches from your teammate, then choose a specialization. The final talent unlocks automatically. Use Q with nothing selected for active talents and Shift+Q for electricity.')],
    [t('Fishing'), t('Click the fishing spot to the right of the exit. Press Space to cast, wait for a bite, then press Space again when the needle is in the target zone. A catch earns gold. Waves keep moving.')],
    [t('Movement and camera'), t('With nothing selected, right-click to fly or hold to steer. Drag with the middle mouse button to pan, scroll to zoom and use the numbered buttons to watch other teams.')],
    [t('Pause'), t('If you are the only one defending, press P or the Pause button to stop the match. Nothing moves and no commands work until you resume.')],
    [t('Chat'), t('Press Enter to open the chat and Enter again to send. Tab switches between everyone and your team, Esc closes the field and keeps your draft. The history disappears after the match.')],
  ];
  return <>
    <div className="td-guide-intro">
      <div className="td-guide-map">
        <img src="/assets/arenas/ward_background.webp" alt={t('Tower Defense map')}/>
        <svg viewBox={`0 0 ${rules.width} ${rules.height}`} aria-hidden="true">
          {rules.paths.map((path, i) => <g key={i}>
            <polyline points={path.map(point => point.x + ',' + point.y).join(' ')}
              fill="none" stroke="#ffe093" strokeWidth="32" strokeDasharray="64 44" strokeLinejoin="round"/>
            <circle cx={path[0].x} cy={path[0].y} r="85" fill="#ff6858" stroke="#411f1c" strokeWidth="24"/>
          </g>)}
          <circle cx={rules.width / 2} cy={rules.paths[0].at(-1)!.y} r="105" fill="#abff76" stroke="#233d1b" strokeWidth="24"/>
        </svg>
      </div>
      <div>
        <h3>{t('Protect the green exit')}</h3>
        <p>{t('Play solo or in pairs. Each team defends its own map. Enemies enter through both red doors and keep attacking the exit until killed. If the exit runs out of HP, your team is out.')}</p>
        <p>{t('Try your first tower near the central corridor so it can cover both paths.')}</p>
      </div>
    </div>
    <div className="td-guide-grid">
      {tips.map(([title, body]) => <article key={title}><h3>{title}</h3><p>{body}</p></article>)}
    </div>
  </>;
}

function Entry({ art, name, detail, children }: { art: string; name: string; detail?: ReactNode; children: ReactNode }) {
  return <article className="td-guide-entry">
    <img src={art} alt=""/>
    <div><h4>{name}</h4>{detail && <div className="td-guide-detail">{detail}</div>}</div>
    <div className="td-guide-skill">{children}</div>
  </article>;
}

function Towers({ rules: { towers, balance } }: { rules: Rules }) {
  const [filter, setFilter] = useState<Element | null>(null);
  const visible = filter ? catalog(towers, filter) : towers;
  return <>
    <p>{t('Unlock all listed branches yourself to build a tower. Defeat elementals to open new branches. Stats are shown for level 1.')}</p>
    <div className="td-guide-filter" role="group" aria-label={t('Element')}>
      <button aria-pressed={!filter} onClick={() => setFilter(null)}>{t('All')}</button>
      {categories.map(element => <button key={element} aria-pressed={filter === element}
        onClick={() => setFilter(element)}>{branchName(element)}</button>)}
    </div>
    {[t('Basic towers'), t('Two elements'), t('Three elements'), t('Four elements')].map((title, index) => {
      const group = visible.filter(tower => requiredElements(tower).length === index + 1);
      return group.length > 0 && <section key={title}>
        <h3>{title}</h3>
        <div className="td-guide-grid">
          {group.map(tower => {
            const id = comboId(tower);
            return <Entry key={tower.id} name={t(tower.label)} art={towerArt(id ?? tower.element, 1)}
              detail={requiredElements(tower).map(branchName).join(' + ')}>
              {id ? skillInfo(id, comboLevels(balance, id)[0], balance) : basicInfo(tower.element, balance)}
              {id === 'SYNTHESIZER' && <p>{auraInfo(balance.synthesizer[0])}</p>}
            </Entry>;
          })}
        </div>
      </section>;
    })}
  </>;
}

function Enemies({ rules }: { rules: Rules }) {
  type Model = WaveDefinition['enemyType'];
  // Elementals have their own section.
  const enemies: { [K in Model]?: [string, string] } = {
    ANDREY: ['kirill/andrey-head', t('Walks to the exit and attacks it. No special ability.')],
    TIMUR: ['timur/character_idle', t('Has twice the normal HP for his wave.')],
    MENTOR: ['mentor/character', t('On death, heals allies within one tile for 20% of their maximum HP.')],
    KIRILL: ['kirill/character_idle', t('Leaves an untargetable grave on his first death. Revives there at full HP after 3s.')],
    ALEXANDER: ['alexander/character', t('At 10% HP or less, rewinds his position and HP by 5s if he had more HP then. Can undo a lethal hit. Takes 20s to charge, including at spawn.')],
    VLAD: ['vlad/character', t(elementals.FIRE.skill)],
    DIMA: ['kirill/dima-head', t('The first time he survives a hit below half HP, he clears all debuffs. For 3s he moves 50% faster and ignores stuns, freezes and slows.')],
    YURA: ['td/yura/character', t('The first time a hit leaves him alive below 30% HP, he stops for 1s, then dashes 5 tiles forward. He takes no damage until the dash ends. A stun cancels both the dash and the protection.')],
    YARIK: ['kirill/yaroslav-driver', t('Every 10s he drives at double speed for 3s. Slows and stuns still work.')],
    GOTH: ['vlad/goth/character', t('Regenerates 7% of her maximum HP every second.')],
    ARTHUR: ['td/arthur/head', t('Splits into three small Arthurs on death. Each has half his max HP. Kill all three to clear the wave. They give no gold.')],
    NIKON: ['td/nikon/head', t('On death, cuts the damage and attack speed of towers within 500 units by 20% for 5s. Each death stacks the effect and refreshes the timer.')],
    RITA: ['td/rita/character', t('Every 10s she throws a beer bottle at the nearest tower. For 5s, towers within 300 units of the splash aim at random enemies and miss 50% of shots. At half HP she screams once for 2s. From that moment she takes half damage and moves 50% faster for 15s.')],
    NIKON_CHEPUKH: ['td/chepukh/character', t('Takes full damage from the front, 35% less from the sides and 75% less from behind. Burning ignores the shell.')],
    ILYA: ['td/ilya/character', t('Three knives circle him. Each blocks one projectile or lightning strike and disappears. Knives do not stop puddles, burning, area damage, the Flamethrower or the Hydrocannon.')],
    NSVI_ZHABYCH: ['td/zhabych/monk', t('Every 20s he marks the two most expensive towers he has never marked. He skips active marks and their effects. After 5s a beam disables each tower for 6s. Every 10s an invulnerable ghost flies straight to the exit for 3s. All towers in range prioritize it. It deals no damage. Each launch clears all his debuffs. For 3s he ignores new ones and moves 30% faster.')],
    SAID: ['td/said/character', t('Absorbs the remains of enemies that die within 500 units. Each gives him +10% max HP, heals the same amount and adds 10% damage to the exit and 10% size. Up to 10 times.')],
    VADIM_UA: ['td/vadim/head', t('Every 3s he launches a drone that flies straight to the exit and deals 1 damage on impact. Every 5s he lays an untargetable egg. After 3s a small Vadim hatches and runs at double speed. Neither gives gold or counts toward the wave. Each 10% of max HP he loses clears all his debuffs and speeds him up by 30% for 3s.')],
  };
  return <>
    <p>{t('The enemy’s name tells you its ability. Its element changes the damage it takes. Each arrow means double damage in that direction and half in reverse.')}</p>
    <div className="td-guide-cycle">
      {Object.entries(rules.strongAgainst).map(([from, to]) => <strong key={from} style={{ color: '#' + elements[from as Element].color.toString(16) }}>
        {branchName(from as Element)} → {branchName(to)}
      </strong>)}
    </div>
    <p>{t('Other pairs deal normal damage. Physical damage always deals ×1 and neutral damage always deals ×0.5.')}</p>
    <p><strong>{t('Elite enemies')}</strong> {t('A gold health bar frame marks enemies with twice the HP, 10% more speed and a 50% higher bounty. Stuns, freezes, fear and timed slows last 30% less.')}</p>
    <p>{t('Starting on wave 26, 5% of ordinary enemies at each door are elite. The share rises by 5 percentage points every 10 waves, reaching 25% on wave 66. Round up per door. Boss waves and elementals are exempt.')}</p>
    <div className="td-guide-grid">
      {(Object.entries(enemies) as [Model, [string, string]][]).map(([model, [art, skill]]) =>
        <Entry key={model} art={'/assets/' + art + '.svg'} name={t(enemyModels[model])}>{skill}</Entry>)}
    </div>
  </>;
}

function Elementals({ rules }: { rules: Rules }) {
  return <>
    <p>{t('Buy an orb from the shop left of the exit. Press Z, X, C, 1, 2 or 3 and click near the door you want the boss to enter through. Only the summoner unlocks the branch, even if a teammate lands the final hit.')}</p>
    <p>{t('Orb prices depend on purchase order. Boss HP scales with the current wave. Summons give no gold and do not count toward clearing the wave.')}</p>
    <p>{t('Waves can also bring elementals with the same abilities. They give gold like ordinary enemies and must be killed to clear the wave, but do not unlock branches.')}</p>
    <div className="td-guide-grid">
      {categories.map(element => <Entry key={element} name={t(elementals[element].label)}
        art={itemArt(element)} detail={branchName(element)}>
        <ElementalInfo element={element} balance={rules.balance}/>
      </Entry>)}
    </div>
  </>;
}

function Items({ rules }: { rules: Rules }) {
  return <>
    <p>{t('Clear a boss wave on your map to choose one reward per player. Each reward can be claimed once per match. Buy summoning orbs in the shop.')}</p>
    <p>{t('Only the six equipped slots work. Press Z, X, C, 1, 2 or 3 and select a target. Drag items to swap with the 18-slot backpack. Moved items become usable when the next wave arrives.')}</p>
    {[rewards, categories].map((group, i) => <section key={i}>
      <h3>{i === 0 ? t('Boss rewards') : t('Summoning orbs')}</h3>
      <div className="td-guide-grid">
        {group.map(item => <Entry key={item} name={itemName(item)} art={itemArt(item)} detail={itemKind(item)}>
          {itemDescription(item, rules)}
        </Entry>)}
      </div>
    </section>)}
  </>;
}

export function DefenseGuide({ rules }: { rules: Rules }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [section, setSection] = useState<number | null>(null);
  const sections = [
    { title: t('Basics'), content: <Basics rules={rules}/> },
    { title: t('Towers'), content: <Towers rules={rules}/>, preview: true },
    { title: t('Enemies'), content: <Enemies rules={rules}/> },
    { title: t('Mutations'), content: <MutationGuide odds={rules.mutationOdds}/> },
    { title: t('Elementals'), content: <Elementals rules={rules}/>, preview: true },
    { title: t('Mercenaries'), content: <MercenaryList balance={rules.balance}/>, preview: true },
    { title: t('Items'), content: <Items rules={rules}/>, preview: true },
  ];
  const current = section === null ? null : sections[section];
  return <>
    <button className="secondary td-guide-open" aria-haspopup="dialog" onClick={() => {
      setSection(0);
      dialog.current?.showModal();
    }}>
      <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinejoin="round" aria-hidden="true">
        <path d="M12 6Q7 3 2 5v14q5-2 10 1 5-3 10-1V5q-5-2-10 1v14"/>
      </svg>
      {t('How to play')}
    </button>
    <dialog ref={dialog} className="td-guide panel" aria-labelledby="td-guide-title" onClose={() => setSection(null)}
      onClick={event => {
        if (event.target !== event.currentTarget) return;
        const rect = event.currentTarget.getBoundingClientRect();
        if (event.clientX < rect.left || event.clientX > rect.right || event.clientY < rect.top || event.clientY > rect.bottom)
          event.currentTarget.close();
      }}>
      <div className="td-guide-title">
        <h2 id="td-guide-title">{t('How to play')} <span>· Tower Defense</span></h2>
        <button className="text-button" aria-label={t('Close')} onClick={() => dialog.current?.close()}>✕</button>
      </div>
      <div className="td-guide-nav" role="group" aria-labelledby="td-guide-title">
        {sections.map(({ title }, i) => <button key={title} aria-pressed={section === i} onClick={() => setSection(i)}>{title}</button>)}
      </div>
      {current && <div key={section} className="td-guide-body" role="region" aria-label={current.title} tabIndex={0}>
        {current.content}
      </div>}
      {current?.preview && <small className="td-guide-note">{t('Lobby values are a preview. The match uses the settings saved at start.')}</small>}
    </dialog>
  </>;
}
