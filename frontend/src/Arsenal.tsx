import { useEffect, useState } from 'react';
import { achievementNotices } from './metaNotices';
import { request, useAuth } from './auth';
import { classNames, ClassPortrait, kits } from './Classes';
import { activePath, achievements, nodes, unlocked, type MetaNode, type MetaState } from './metaProgress.mjs';
import { errorText, getLanguage, t } from './i18n.mjs';
import './arsenal.css';

const number = (value: number) => new Intl.NumberFormat(getLanguage() === 'ru' ? 'ru-RU' : 'en-US', { maximumFractionDigits: 1 }).format(value);
function objective(node: MetaNode) {
  switch (node.metric) {
    case 'aceHits': return t('Land {0} hits as Ace Fly.', number(node.target));
    case 'aceFullTicks': return t('Spend {0} seconds at full Inertia.', number(node.target / 60));
    case 'aceFullHits': return t('Land {0} hits at full Inertia.', number(node.target));
    case 'aceDashes': return t('Dash {0} times in combat as Ace Fly.', number(node.target));
    case 'aceDashHits': return t('Land {0} hits within two seconds of a dash.', number(node.target));
    case 'aceEchoHits': return t('Land {0} hits with echoes.', number(node.target));
    case 'aceOrbitHits': return t('Land {0} hits with orbiting discs.', number(node.target));
    case 'aceLaunchHits': return t('Land {0} hits with launched discs.', number(node.target));
    case 'aceFullSalvos': return t('Hit the same enemy with all three discs in a launch {0} times.', number(node.target));
    case 'queenCompanionHits': return t('Land {0} shots on bosses with companions.', number(node.target));
    case 'queenEmptyHits': return t('Land {0} of your own shots on bosses while you have no companions.', number(node.target));
    case 'queenFullTicks': return t('Spend {0} seconds with a full brood.', number(node.target / 60));
    case 'queenSurvivedHits': return t('Survive {0} damaging hits with at least one companion before the hit.', number(node.target));
    case 'voltFullTicks': return t('Spend {0} seconds at full Capacitor charge.', number(node.target / 60));
    case 'voltDashCharges': return t('Gain {0} Capacitor charges through dashes.', number(node.target));
    case 'slowTicks': return t('Slow enemies for {0} seconds in total.', number(node.target / 60));
    case 'shots': return t('Apply {0} Frost stacks (Cryofly shots).', number(node.target));
    case 'symbioteHeartHealing': return t('Restore {0} HP to yourself with hearts.', number(node.target / 10));
    case 'symbioteHealing': return t('Restore {0} HP to yourself with hearts or a tendril.', number(node.target / 10));
    case 'symbioteHearts': return t('Collect {0} hearts that actually heal you or an ally.', number(node.target));
  }
}
function ProgressBar({ progress, node }: { progress: MetaState; node: MetaNode }) {
  const value = Math.min(node.target, progress[node.metric] ?? 0);
  const healing = node.metric === 'symbioteHeartHealing' || node.metric === 'symbioteHealing';
  const timed = node.metric === 'slowTicks' || node.metric === 'voltFullTicks' || node.metric === 'aceFullTicks' || node.metric === 'queenFullTicks';
  const divisor = timed ? 60 : healing ? 10 : 1;
  const unit = timed ? t('seconds') : node.metric === 'voltDashCharges' ? t('charges') : healing ? t('HP')
    : node.metric === 'symbioteHearts' ? t('hearts') : node.metric === 'shots' ? t('Frost stacks')
    : node.metric === 'aceDashes' ? t('dashes') : node.metric === 'aceFullSalvos' ? t('salvos') : t('hits');
  return <div className="achievement-progress"><progress max={node.target} value={value} aria-label={objective(node)}/><small>{number(value / divisor)} / {number(node.target / divisor)} {unit}</small></div>;
}
const treeSettings = {
  ACE: { selection: 'selectedAce', title: 'Inertia upgrade tree', layout: ' ability-tree--ace' },
  QUEEN: { selection: 'selectedQueen', title: 'Brood upgrade tree', layout: ' ability-tree--queen' },
  CRYO: { selection: 'selected', title: 'Frost upgrade tree', layout: '' },
  SYMBIOTE: { selection: 'selectedSymbiote', title: 'Life Force upgrade tree', layout: ' ability-tree--symbiote' },
  VOLT: { selection: 'selectedVolt', title: 'Capacitor upgrade tree', layout: ' ability-tree--symbiote ability-tree--volt' },
} as const;
const aceFork = "M190 270H250V90H310M250 270H310M250 270V450H310M430 90H555M430 270H555M430 450H555M675 90H748V49H813M748 90V136H813M675 270H748V225H813M748 270V315H813M675 450H748V404H813M748 450V491H813";
const queenFork = "M280 270H330V135H390M330 270V405H390M610 135H670V74H730M670 135V205H730M610 405H670V335H730M670 405V466H730";
const cryoFork = "M190 270H310M430 270H485Q510 270 510 135H570M485 270Q510 270 510 405H570M690 135H810M690 405H810";
const rootFork = "M280 270H320Q345 270 345 135H390M320 270Q345 270 345 405H390M620 135H730M620 405H730";

export function Arsenal() {
  const [tab, setTab] = useState<'abilities' | 'achievements'>('abilities');
  const [kind, setKind] = useState<keyof typeof treeSettings>('CRYO');
  const [progress, setProgress] = useState<MetaState>();
  const [failed, setFailed] = useState(false), [attempt, retry] = useState(0), [saving, setSaving] = useState(false), [error, setError] = useState('');
  useEffect(() => {
    const controller = new AbortController(); setFailed(false);
    void request('/api/progression/me', 'GET', undefined, controller.signal).then(setProgress).catch(() => { if (!controller.signal.aborted) setFailed(true); });
    return () => controller.abort();
  }, [attempt]);
  async function select(node: MetaNode) {
    if (!progress || saving || !unlocked(progress, node.id)) return;
    setSaving(true); setError('');
    const selected = progress[treeSettings[node.class].selection];
    try { setProgress(await request('/api/progression/me', 'PUT', { selected: selected === node.id ? node.parent ?? node.id : node.id })); }
    catch (ex) { setError((ex as Error).message); }
    finally { setSaving(false); }
  }
  const tree = nodes.filter(node => node.class === kind), root = tree[0];
  const settings = treeSettings[kind], path = activePath(progress?.[settings.selection] ?? root.id);
  return <section className="arsenal">
    <nav className="arsenal-tabs" aria-label={t('Arsenal sections')}>
      <button aria-pressed={tab === 'abilities'} onClick={() => setTab('abilities')}>{t('Abilities')}</button>
      <button aria-pressed={tab === 'achievements'} onClick={() => setTab('achievements')}>{t('Achievements')}</button>
      <button disabled>{t('Items')} <small>{t('Coming soon')}</small></button>
    </nav>
    {failed ? <div className="home-status panel" role="alert"><p>{t('Could not load progression.')}</p><button className="secondary" onClick={() => retry(n => n + 1)}>{t('Try again')}</button></div> : !progress ? <p role="status">{t('Loading progression…')}</p> : <>
      {tab === 'abilities' ? <>
        <div className="arsenal-classes" aria-label={t('Choose a fly')}>{classNames.map(fly => <button key={fly} aria-pressed={fly === kind} onClick={() => setKind(fly)}><ClassPortrait kind={fly}/><span>{t(kits[fly].name)}</span></button>)}</div>
        <div className="arsenal-skills" aria-label={t('Choose an ability')}><button aria-pressed="true"><img src={`/assets/skills/${root.icon}.png`} alt=""/>{t('Passive')} · {t(root.name)}</button>{(['q', 'e'] as const).map(slot => <button disabled key={slot}><img src={`/assets/skills/${kits[kind][slot].icon}.png`} alt=""/>{slot.toUpperCase()} · {t(kits[kind][slot].name)} <span>🔒</span></button>)}</div>
        <p className="arsenal-help">{t('Complete achievements to unlock upgrades. Select one path; change it freely here between matches.')}</p>
        {error && <p role="alert" className="arsenal-error">{errorText(error)}</p>}
        <div className="ability-tree-scroll" tabIndex={0} role="region" aria-label={t(settings.title)} aria-busy={saving}><div className={`ability-tree${settings.layout}`}>
          <svg className="tree-lines" viewBox="0 0 1000 540" preserveAspectRatio="none" aria-hidden="true"><path d={kind === 'ACE' ? aceFork : kind === 'QUEEN' ? queenFork : kind === 'CRYO' ? cryoFork : rootFork}/></svg>
          {tree.map(node => {
            const available = unlocked(progress, node.id), active = path.has(node.id), achievement = achievements.find(a => a.id === node.achievement);
            const prerequisite = (kind === 'ACE' || kind === 'QUEEN') && node.parent && !unlocked(progress, node.parent) ? tree.find(parent => parent.id === node.parent) : undefined;
            return <button key={node.id} className={`ability-node node-${node.id}${active ? ' is-active' : ''}${!available ? ' is-locked' : ''}`} disabled={!available || saving} aria-pressed={active} onClick={() => void select(node)}>
              <span className="node-check" aria-hidden="true">{!available ? '🔒' : active ? '✓' : ''}</span><img src={`/assets/skills/${node.icon}.png`} alt=""/>{node.branch && <small className="node-branch">{t(node.branch)}</small>}<strong>{t(node.name)}</strong><span className="node-description">{t(node.description)}</span>
              {node.target === 0 ? <small>{t('Available by default')}</small> : <><small className="node-achievement">{achievement && t(achievement.name)}</small>{available ? <small>{active ? t('Equipped') : t('Unlocked')}</small> : <><small>{objective(node)}</small><ProgressBar progress={progress} node={node}/>{node.metric === 'shots' && progress.slowTicks < 500 * 60 && <small>{t('Requires Ice Trail')}</small>}{prerequisite && <small>{t('Requires {0}', t(prerequisite.name))}</small>}</>}</>}
            </button>;
          })}
        </div></div>
        <p className="arsenal-selection" role="status">{saving ? t('Saving…') : t('Selected path: {0}', nodes.filter(n => path.has(n.id)).map(n => t(n.name)).join(' → '))}</p>
      </> : <>
        <p className="arsenal-help">{t('Progress is recorded only for your selected class and saved after a match ends. Completed counters stop at their final milestone.')}</p>
        <div className="achievement-list">{achievements.map(achievement => {
          const node = nodes.find(n => n.id === achievement.node)!, complete = progress[node.metric] >= node.target;
          const prerequisite = (node.class === 'QUEEN' || node.class === 'ACE') && nodes.find(parent => parent.id === node.parent && parent.target > 0);
          return <article className={`achievement-card panel${complete ? ' is-complete' : ''}`} key={achievement.id}><img src={`/assets/skills/${node.icon}.png`} alt=""/><div><small>{t(kits[node.class].name)} · {t(kits[node.class].passive)}</small><h2>{t(achievement.name)}</h2><p>{objective(node)}</p><ProgressBar progress={progress} node={node}/><small>{t('Reward: {0}', t(node.name))}{node.metric === 'shots' && <span> · {t('Requires Ice Trail')}</span>}{node.id === 'INSATIABLE' && <span> · {t('Requires Leech')}</span>}{prerequisite && <span> · {t('Requires {0}', t(prerequisite.name))}</span>}</small></div><span className="achievement-state">{complete ? `✓ ${t('Completed')}` : t('In progress')}</span></article>;
        })}</div>
      </>}
    </>}
  </section>;
}

export function AchievementToast() {
  const { owner, pending } = achievementNotices(), userId = useAuth(s => s.user?.id), id = pending[0];
  useEffect(() => {
    if (!id) return;
    const timeout = setTimeout(() => achievementNotices.setState(s => ({ pending: s.pending.slice(1) })), 6500);
    return () => clearTimeout(timeout);
  }, [id]);
  useEffect(() => { if (owner !== userId) achievementNotices.setState({ owner: userId ?? 0, pending: [] }); }, [owner, userId]);
  const achievement = achievements.find(a => a.id === id), node = nodes.find(n => n.id === achievement?.node);
  if (!achievement || !node || owner !== userId) return null;
  return <aside className="achievement-toast" role="status" aria-live="polite"><img src={`/assets/skills/${node.icon}.png`} alt=""/><div><small>{t('Achievement completed!')}</small><strong>{t(achievement.name)}</strong><span>{t('Reward: {0}', t(node.name))}</span></div><button aria-label={t('Dismiss notification')} onClick={() => achievementNotices.setState(s => ({ pending: s.pending.slice(1) }))}>×</button></aside>;
}
