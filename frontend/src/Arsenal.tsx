import { useEffect, useState } from 'react';
import { achievementNotices } from './metaNotices';
import { request, useAuth } from './auth';
import { classNames, ClassPortrait, kits } from './Classes';
import { activePath, achievements, nodes, unlocked, type MetaNode, type MetaState } from './metaProgress.mjs';
import { errorText, getLanguage, t } from './i18n.mjs';
import './arsenal.css';

const number = (value: number) => new Intl.NumberFormat(getLanguage() === 'ru' ? 'ru-RU' : 'en-US', { maximumFractionDigits: 1 }).format(value);
function objective(node: MetaNode) {
  return node.metric === 'slowTicks' ? t('Slow enemies for {0} seconds in total.', number(node.target / 60)) : t('Apply {0} Frost stacks (Cryofly shots).', number(node.target));
}
function ProgressBar({ progress, node }: { progress: MetaState; node: MetaNode }) {
  const value = Math.min(node.target, progress[node.metric]);
  const amount = node.metric === 'slowTicks' ? value / 60 : value, target = node.metric === 'slowTicks' ? node.target / 60 : node.target;
  return <div className="achievement-progress"><progress max={node.target} value={value} aria-label={objective(node)}/><small>{number(amount)} / {number(target)} {node.metric === 'slowTicks' ? t('seconds') : t('Frost stacks')}</small></div>;
}
export function Arsenal() {
  const [tab, setTab] = useState<'abilities' | 'achievements'>('abilities');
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
    try { setProgress(await request('/api/progression/me', 'PUT', { selected: progress.selected === node.id ? node.parent ?? 'FROST' : node.id })); }
    catch (ex) { setError((ex as Error).message); }
    finally { setSaving(false); }
  }
  const path = activePath(progress?.selected ?? 'FROST');
  return <section className="arsenal">
    <nav className="arsenal-tabs" aria-label={t('Arsenal sections')}>
      <button aria-pressed={tab === 'abilities'} onClick={() => setTab('abilities')}>{t('Abilities')}</button>
      <button aria-pressed={tab === 'achievements'} onClick={() => setTab('achievements')}>{t('Achievements')}</button>
      <button disabled>{t('Items')} <small>{t('Coming soon')}</small></button>
    </nav>
    {failed ? <div className="home-status panel" role="alert"><p>{t('Could not load progression.')}</p><button className="secondary" onClick={() => retry(n => n + 1)}>{t('Try again')}</button></div> : !progress ? <p role="status">{t('Loading progression…')}</p> : <>
      {tab === 'abilities' ? <>
        <div className="arsenal-classes" aria-label={t('Choose a fly')}>{classNames.map(kind => <button key={kind} aria-pressed={kind === 'CRYO'} disabled={kind !== 'CRYO'}><ClassPortrait kind={kind}/><span>{t(kits[kind].name)}</span>{kind !== 'CRYO' && <small>🔒 {t('Coming soon')}</small>}</button>)}</div>
        <div className="arsenal-skills" aria-label={t('Choose an ability')}><button aria-pressed="true"><img src="/assets/skills/frost.png" alt=""/>{t('Passive')} · {t('Frost')}</button>{(['q', 'e'] as const).map(slot => <button disabled key={slot}><img src={`/assets/skills/${kits.CRYO[slot].icon}.png`} alt=""/>{slot.toUpperCase()} · {t(kits.CRYO[slot].name)} <span>🔒</span></button>)}</div>
        <p className="arsenal-help">{t('Complete achievements to unlock upgrades. Select one path; change it freely here between matches.')}</p>
        {error && <p role="alert" className="arsenal-error">{errorText(error)}</p>}
        <div className="ability-tree-scroll" tabIndex={0} role="region" aria-label={t('Frost upgrade tree')} aria-busy={saving}><div className="ability-tree">
          <svg className="tree-lines" viewBox="0 0 1000 540" preserveAspectRatio="none" aria-hidden="true"><path d="M190 270H310M430 270H485Q510 270 510 135H570M485 270Q510 270 510 405H570M690 135H810M690 405H810"/></svg>
          {nodes.map(node => {
            const available = unlocked(progress, node.id), active = path.has(node.id), achievement = achievements.find(a => a.id === node.achievement);
            return <button key={node.id} className={`ability-node node-${node.id}${active ? ' is-active' : ''}${!available ? ' is-locked' : ''}`} disabled={!available || saving} aria-pressed={active} onClick={() => void select(node)}>
              <span className="node-check" aria-hidden="true">{!available ? '🔒' : active ? '✓' : ''}</span><img src={`/assets/skills/${node.icon}.png`} alt=""/><strong>{t(node.name)}</strong><span className="node-description">{t(node.description)}</span>
              {node.target === 0 ? <small>{t('Available by default')}</small> : <><small className="node-achievement">{achievement && t(achievement.name)}</small>{available ? <small>{active ? t('Equipped') : t('Unlocked')}</small> : <><small>{objective(node)}</small><ProgressBar progress={progress} node={node}/>{node.metric === 'shots' && progress.slowTicks < 500 * 60 && <small>{t('Requires Ice Trail')}</small>}</>}</>}
            </button>;
          })}
        </div></div>
        <p className="arsenal-selection" role="status">{saving ? t('Saving…') : t('Selected path: {0}', nodes.filter(n => path.has(n.id)).map(n => t(n.name)).join(' → '))}</p>
      </> : <>
        <p className="arsenal-help">{t('Progress is recorded only for Cryofly and saved after a match ends. Completed counters stop at their final milestone.')}</p>
        <div className="achievement-list">{achievements.map(achievement => {
          const node = nodes.find(n => n.id === achievement.node)!, complete = progress[node.metric] >= node.target;
          return <article className={`achievement-card panel${complete ? ' is-complete' : ''}`} key={achievement.id}><img src={`/assets/skills/${node.icon}.png`} alt=""/><div><small>{t('Cryofly')} · {t('Frost')}</small><h2>{t(achievement.name)}</h2><p>{objective(node)}</p><ProgressBar progress={progress} node={node}/><small>{t('Reward: {0}', t(node.name))}{node.metric === 'shots' && <span> · {t('Requires Ice Trail')}</span>}</small></div><span className="achievement-state">{complete ? `✓ ${t('Completed')}` : t('In progress')}</span></article>;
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
