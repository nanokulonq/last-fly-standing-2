import { useEffect, useRef, useState } from 'react';
import { FlyArt } from './Art';
import { Arsenal } from './Arsenal';
import { chooseUsername, loadAuth, loginLocal, request, useAuth } from './auth';
import { connect, useGame } from './store';
import { t } from './i18n.mjs';
import { releaseNotes } from './releaseNotes.mjs';
import { formatStatistic, parseRoomCode, statisticValue } from './statistics.mjs';
import type { DefenseStatistics, Statistics, StatisticMetric } from './statistics.mjs';
import { cleanUsername, USERNAME_MAX, usernameLength, validUsername } from './username.mjs';

type Screen = 'home' | 'play' | 'statistics' | 'leaderboard' | 'arsenal' | 'releases';
type GameMode = 'CLASSIC' | 'TOWER_DEFENSE';
type PlayerStatistics = Statistics | DefenseStatistics;
type Leader = { id: number; username: string; statistics: PlayerStatistics };
const modeMetrics: Record<GameMode, StatisticMetric[]> = {
  CLASSIC: ['maxWave', 'totalWaves', 'damage', 'deaths', 'kills', 'kd'],
  TOWER_DEFENSE: ['maxWave', 'totalWaves', 'damage', 'gold', 'catches', 'matches'],
};
function metricLabel(metric: StatisticMetric) {
  switch (metric) {
    case 'maxWave': return t('Best wave');
    case 'totalWaves': return t('Total waves');
    case 'damage': return t('Lifetime damage');
    case 'deaths': return t('Deaths');
    case 'kills': return t('Kills');
    case 'kd': return t('K/D');
    case 'gold': return t('Lifetime gold');
    case 'catches': return t('Fish caught');
    case 'matches': return t('Matches played');
  }
}
function metricHint(metric: StatisticMetric, defense: boolean) {
  switch (metric) {
    case 'maxWave': return defense ? t('Most waves survived in one match') : t('Highest wave cleared');
    case 'totalWaves': return defense ? t('Survived across all matches') : t('All cleared waves');
    case 'damage': return defense ? t('Damage dealt to enemies') : t('Damage dealt to bosses');
    case 'deaths': return t('All recorded deaths');
    case 'kills': return t('Waves cleared while alive');
    case 'kd': return t('Kills per death');
    case 'gold': return t('Kills, interest and fishing');
    case 'catches': return t('Successful catches across all matches');
    case 'matches': return t('Completed matches without training');
  }
}

function MenuIcon({ kind }: { kind: 'play' | 'arsenal' | 'shop' | 'statistics' | 'leaderboard' }) {
  return <svg viewBox="0 0 32 32" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    {kind === 'play' ? <path d="m12 7 14 9-14 9V7Z"/> : kind === 'arsenal' ? <><path d="m6 24 18-18 3 3L9 27l-3-3ZM5 18l9 9M18 5l9 9"/><path d="m5 5 7 7M22 22l5 5"/></> : kind === 'shop' ? <><path d="M6 12h20l-2 15H8L6 12ZM11 12V9a5 5 0 0 1 10 0v3"/><path d="M12 18v3M20 18v3"/></> : kind === 'statistics' ? <><path d="M5 27h23M8 22v-7h4v7M16 22V6h4v16M24 22v-11h4v11"/></> : <><path d="M10 5h12v8a6 6 0 0 1-12 0V5ZM10 8H5v4a5 5 0 0 0 6 5M22 8h5v4a5 5 0 0 1-6 5M16 19v7M11 27h10"/></>}
  </svg>;
}

function useResource<T>(path: string) {
  const [attempt, retry] = useState(0);
  const [result, setResult] = useState<{ path: string; data?: T; failed?: boolean }>({ path: '' });
  useEffect(() => {
    const controller = new AbortController();
    setResult({ path });
    void request(path, 'GET', undefined, controller.signal).then(data => {
      if (!controller.signal.aborted) setResult({ path, data });
    }).catch(() => {
      if (!controller.signal.aborted) setResult({ path, failed: true });
    });
    return () => controller.abort();
  }, [path, attempt]);
  return { data: result.path === path ? result.data : undefined, failed: result.path === path && result.failed, retry: () => retry(value => value + 1) };
}

function MetricNumber({ stats, metric }: { stats: PlayerStatistics; metric: StatisticMetric }) {
  const value = statisticValue(stats, metric);
  const full = formatStatistic(value, metric, false);
  return <span className="metric-number" title={full} aria-label={full}>{formatStatistic(value, metric)}</span>;
}

export function StatisticsView({ leaderboard, userId }: { leaderboard: boolean; userId: number }) {
  const [mode, setMode] = useState<GameMode>('CLASSIC');
  const [metric, setMetric] = useState<StatisticMetric>('maxWave');
  const defense = mode === 'TOWER_DEFENSE';
  const metrics = modeMetrics[mode];
  const path = leaderboard ? `/api/leaderboard?game=${mode}&metric=${metric}` : `/api/statistics/me?game=${mode}`;
  const { data, failed, retry } = useResource<PlayerStatistics | { entries: Leader[] }>(path);
  const entries = data && 'entries' in data ? data.entries : undefined;
  const columns = [metric, ...metrics.filter(key => key !== metric)];
  function selectMode(next: GameMode) {
    setMode(next);
    if (!modeMetrics[next].includes(metric)) setMetric('maxWave');
  }
  return <>
    <div className="statistics-modes" role="group" aria-label={t('Game mode')}>
      <button aria-pressed={!defense} onClick={() => selectMode('CLASSIC')}>Classic</button>
      <button aria-pressed={defense} onClick={() => selectMode('TOWER_DEFENSE')}>Tower Defense</button>
    </div>
    <div className="statistics-intro"><p>{leaderboard ? t('Top 100 players · Choose a ranking') : t('Your lifetime results across all completed matches.')}</p></div>
    {leaderboard && <div className="ranking-filters" role="group" aria-label={t('Rank by')}>{metrics.map(key => <button key={key} aria-pressed={metric === key} onClick={() => setMetric(key)}>{metricLabel(key)}</button>)}</div>}
    <p className="statistics-note">{defense ? t('Statistics update after a match ends. Training does not count.') : t('Statistics update after a match ends. K/D = kills / max(deaths, 1).')}</p>
    {failed ? <div className="home-status panel" role="alert"><p>{t('Could not load statistics. Please try again.')}</p><button className="secondary" onClick={retry}>{t('Try again')}</button></div> : !data ? <div className="home-status panel" role="status">{t('Loading statistics…')}</div> : entries ? entries.length === 0 ?
      <div className="home-status panel"><MenuIcon kind="leaderboard"/><h2>{t('The leaderboard is waiting for its first players')}</h2><p>{t('Complete a match to appear here.')}</p></div> :
      <div className="leaderboard-scroll panel" tabIndex={0} role="region" aria-label={t('Leaderboard')}><table className="leaderboard-table"><caption>{t('Top 100 players')} · {defense ? 'Tower Defense' : 'Classic'} · {metricLabel(metric)}</caption><thead><tr><th scope="col">{t('Rank')}</th><th scope="col">{t('Player')}</th>{columns.map(key => <th scope="col" key={key} aria-sort={key === metric ? 'descending' : undefined} className={key === metric ? 'sorted' : ''}>{metricLabel(key)}</th>)}</tr></thead><tbody>{entries.map(entry => {
        // Competition ranks share a place for equal values; the server orders ties by account ID.
        const value = statisticValue(entry.statistics, metric);
        const rank = entries.findIndex(item => statisticValue(item.statistics, metric) === value) + 1;
        return <tr key={entry.id} className={entry.id === userId ? 'is-you' : ''}><td><span className={`rank-place${rank <= 3 ? ' podium' : ''}`}>{rank}</span></td><th scope="row"><span className="rank-name"><span title={entry.username}>{entry.username}</span>{entry.id === userId && <small>{t('(you)')}</small>}</span></th>{columns.map(key => <td key={key} className={key === metric ? 'sorted' : ''}><MetricNumber stats={entry.statistics} metric={key}/></td>)}</tr>;
      })}</tbody></table></div> :
      <div className="personal-stats">{metrics.map(key => <article className={`stat-card panel stat-card--${key}`} key={key}><span>{metricLabel(key)}</span><strong><MetricNumber stats={data as PlayerStatistics} metric={key}/></strong><small>{metricHint(key, defense)}</small>{key === 'damage' && (data as PlayerStatistics).damage >= 1_000_000 && <small className="exact-stat">{formatStatistic((data as PlayerStatistics).damage, 'damage', false)}</small>}</article>)}</div>}
  </>;
}

function PlayView({ invite }: { invite: string }) {
  const [input, setInput] = useState(invite);
  const [game, setGame] = useState<GameMode>('CLASSIC');
  const connecting = useGame(s => s.connecting || s.connected);
  const code = parseRoomCode(input);
  function enter(roomCode?: string) { if (!connecting) void connect(roomCode, game); }
  return <div className="play-options">
    <section className="play-option panel"><span className="option-symbol" aria-hidden="true">＋</span><h2>{t('Create a room')}</h2>
      <div className="game-options" role="group" aria-label={t('Game mode')}>
        <button disabled={connecting} aria-pressed={game === 'CLASSIC'} onClick={() => setGame('CLASSIC')}>
          <strong>Classic</strong><small>{t('Boss fights · 1–10 players')}</small>
        </button>
        <button disabled={connecting} aria-pressed={game === 'TOWER_DEFENSE'} onClick={() => setGame('TOWER_DEFENSE')}>
          <strong>Tower Defense</strong><small>{t('6 teams · 1–12 players')}</small>
        </button>
      </div>
      <button className="primary" disabled={connecting} onClick={() => enter()}>{connecting ? t('Connecting…') : t('Create a room')}<span aria-hidden="true">→</span></button>
    </section>
    <form className="play-option panel" onSubmit={event => { event.preventDefault(); if (code) enter(code); }}><span className="option-symbol" aria-hidden="true">↗</span><h2>{t('Join a room')}</h2><p>{t('Enter a six-character room code or paste an invite link.')}</p><label htmlFor="room-code">{t('Room code or invite link')}</label><input id="room-code" value={input} onChange={event => setInput(event.target.value)} placeholder="ABCDEF" autoComplete="off" spellCheck={false} aria-describedby="room-code-help" aria-invalid={input.trim() !== '' && !code}/><small id="room-code-help">{input.trim() && !code ? t('Use a six-character code or a valid invite link.') : code ? t`Room ${code}` : t('Ask the host for an invite.')}</small><button className="secondary" type="submit" disabled={connecting || !code}>{connecting ? t('Connecting…') : t('Join a room')}<span aria-hidden="true">→</span></button></form>
  </div>;
}

function ReleaseNotesView() {
  const [selected, setSelected] = useState(0);
  return <section className="release-notes panel">
    <label>{t('Version')}
      <select value={selected} onChange={event => setSelected(event.currentTarget.selectedIndex)}>
        {releaseNotes.map(({ version }, index) => <option key={version} value={index}>
          {index === 0 ? `${version} · ${t('Latest')}` : version}
        </option>)}
      </select>
    </label>
    <ul lang="ru" aria-live="polite">
      {releaseNotes[selected].changes.map(change => <li key={change}>{change}</li>)}
    </ul>
  </section>;
}

function Dashboard({ username, userId, invite }: { username: string; userId: number; invite: string }) {
  const [screen, setScreen] = useState<Screen>(() => {
    const view = new URLSearchParams(location.search).get('view');
    return invite ? 'play' : view === 'statistics' || view === 'leaderboard' ? view : 'home';
  });
  useEffect(() => {
    const params = new URLSearchParams(location.search);
    // Consume this one-shot intent before refreshing the session or opening the socket.
    if (params.get('from') === 'telegram' && /^[A-Z2-9]{6}$/.test(invite)) {
      history.replaceState(null, '', `/?room=${invite}`);
      void connect(invite);
    } else if (!invite && params.has('view')) history.replaceState(null, '', '/');
  }, [invite]);
  const heading = useRef<HTMLHeadingElement>(null);
  function navigate(next: Screen) { setScreen(next); }
  useEffect(() => { heading.current?.focus(); }, [screen]);
  const titles = {
    home: t('Main menu'), play: t('Play'), statistics: t('Statistics'),
    arsenal: t('Arsenal'), leaderboard: t('Leaderboard'), releases: t('Release Notes'),
  };
  return <main className="home-shell">
    <div className="home-heading">
      {screen !== 'home' && <button className="text-button home-back" onClick={() => navigate('home')}>← {titles.home}</button>}
      <div><PlayerName key={username} username={username}/><h1 ref={heading} tabIndex={-1}>{titles[screen]}</h1></div>
      {screen === 'home' && <div className="home-actions">
        <span className="home-party-size">{t('1–12 players')}</span>
        <button className="release-button" onClick={() => navigate('releases')}>
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" aria-hidden="true">
            <rect x="4" y="3" width="16" height="18" rx="3"/><path d="M8 8h8M8 12h8M8 16h4"/>
          </svg>
          {titles.releases} <span>v{releaseNotes[0].version}</span>
        </button>
      </div>}
    </div>
    {screen === 'home' ? <nav className="home-grid" aria-label={t('Main menu')}>
      <button className="menu-card menu-card--play" onClick={() => navigate('play')}><div className="menu-card-copy"><span className="menu-icon"><MenuIcon kind="play"/></span><h2>{t('Play')}</h2><p>{t('Create a room or join your squad')}</p><span className="card-action">{t('Choose a room')} <span aria-hidden="true">→</span></span></div><div className="menu-fly-scene" aria-hidden="true"><div className="menu-orbit"/><FlyArt className="menu-fly"/><span className="scene-shot scene-shot--one"/><span className="scene-shot scene-shot--two"/><span className="scene-shot scene-shot--three"/></div></button>
      <button className="menu-card menu-card--locked" onClick={() => navigate('arsenal')}><span className="menu-icon"><MenuIcon kind="arsenal"/></span><h2>{t('Arsenal')}</h2><span aria-hidden="true">→</span></button>
      <button className="menu-card menu-card--locked" disabled><span className="menu-icon"><MenuIcon kind="shop"/></span><h2>{t('Shop')}</h2><span className="coming-soon">{t('Coming soon')}</span></button>
      <button className="menu-card menu-card--stats" onClick={() => navigate('statistics')}><span className="menu-icon"><MenuIcon kind="statistics"/></span><div><h2>{t('Statistics')}</h2><p>{t('Your waves, damage and victories')}</p></div><span className="card-arrow" aria-hidden="true">↗</span></button>
      <button className="menu-card menu-card--leaders" onClick={() => navigate('leaderboard')}><span className="menu-icon"><MenuIcon kind="leaderboard"/></span><div><h2>{t('Leaderboard')}</h2><p>{t('Top players in Classic and Tower Defense')}</p></div><span className="card-arrow" aria-hidden="true">↗</span></button>
    </nav> : screen === 'releases' ? <ReleaseNotesView/> : screen === 'play' ? <PlayView invite={invite}/> : screen === 'arsenal' ? <Arsenal/> : <StatisticsView key={screen} leaderboard={screen === 'leaderboard'} userId={userId}/>}
  </main>;
}

/** Onboarding and rename share one validated form; the server owns the final normalization and uniqueness. */
function UsernameForm({ initial = '', label, onDone, onCancel }: { initial?: string; label: string; onDone?: () => void; onCancel?: () => void }) {
  const [name, setName] = useState(initial);
  const [saving, setSaving] = useState(false);
  const nickname = cleanUsername(name);
  const valid = validUsername(name), unchanged = initial !== '' && nickname === initial;
  const disabled = saving || !valid || unchanged;
  async function saveName() {
    if (disabled) return;
    setSaving(true);
    try { await chooseUsername(nickname); onDone?.(); }
    catch (error) { useAuth.setState({ error: (error as Error).message }); }
    finally { setSaving(false); }
  }
  const rename = !!onCancel;
  return <form className={`entry-form${rename ? ' rename-form' : ''}`} onSubmit={event => { event.preventDefault(); void saveName(); }} onKeyDown={event => { if (rename && event.key === 'Escape') onCancel(); }}>
    <label htmlFor="username">{label}</label>
    <p id="username-help">{t('2–20 characters: letters of any alphabet, digits, symbols or emoji. Your username must be unique.')}</p>
    <div className="entry-input"><span aria-hidden="true">✦</span><input id="username" autoComplete="username" aria-describedby="username-help" aria-invalid={name.trim() !== '' && !valid} required value={name} onChange={event => setName(event.target.value)} autoCapitalize="none" spellCheck={false} autoFocus={rename}/><small>{usernameLength(nickname)}/{USERNAME_MAX}</small></div>
    {rename ? <div className="rename-actions"><button type="button" className="secondary" onClick={onCancel}>{t('Cancel')}</button><button type="submit" className="primary" disabled={disabled}>{saving ? t('Saving…') : t('Save username')}</button></div>
      : <button type="submit" className="primary large" disabled={disabled}>{saving ? t('Saving…') : t('Save username')}</button>}
  </form>;
}

function PlayerName({ username }: { username: string }) {
  const [editing, setEditing] = useState(false);
  if (editing) return <UsernameForm initial={username} label={t('Change username')} onDone={() => setEditing(false)} onCancel={() => setEditing(false)}/>;
  return <div className="home-player"><span className="online-dot"/><span className="home-player-name">{username}</span>
    <button type="button" className="text-button rename-button" onClick={() => setEditing(true)} aria-label={t('Change username')}><span aria-hidden="true">✎</span> {t('Change')}</button></div>;
}

function SignIn({ invite }: { invite: string }) {
  const { loginAvailable, localLoginAvailable } = useAuth();
  const params = new URLSearchParams(location.search);
  const view = params.get('view');
  const target = invite ? `?room=${encodeURIComponent(invite)}${params.get('from') === 'telegram' ? '&from=telegram' : ''}`
    : view === 'statistics' || view === 'leaderboard' ? `?view=${view}` : '';
  const [signingIn, setSigningIn] = useState(false);
  async function signIn() {
    setSigningIn(true);
    try { await loginLocal(); }
    catch { useAuth.setState({ error: 'Test account sign-in failed. Please try again.' }); }
    finally { setSigningIn(false); }
  }
  return <div className="entry-form">
    {localLoginAvailable && <button type="button" className="primary large" disabled={signingIn} onClick={() => void signIn()}>{t(signingIn ? 'Signing in…' : 'Sign in as test user')}</button>}
    {loginAvailable && <a className={`${localLoginAvailable ? 'secondary' : 'primary'} large telegram-login`} href={`/api/auth/telegram${target}`}>{t('Sign in with Telegram')}<span aria-hidden="true">↗</span></a>}
    {!loginAvailable && !localLoginAvailable && <p role="status">{t('Telegram login is not configured.')}</p>}
  </div>;
}

export function Entry() {
  const invite = new URLSearchParams(location.search).get('room')?.toUpperCase() ?? '';
  const { user, status } = useAuth();
  if (status === 'ready' && user?.username) return <Dashboard key={user.id} userId={user.id} username={user.username} invite={invite}/>;
  return <main className="entry entry--auth"><section className="entry-content"><h1>Last Fly<br/>Standing</h1>
    {status === 'loading' ? <p role="status">{t('Loading profile…')}</p> : status === 'error' ? <button className="secondary large" onClick={() => { useAuth.setState({ status: 'loading', error: '' }); void loadAuth(); }}>{t('Try again')}</button> : !user ?
      <SignIn invite={invite}/> :
      <UsernameForm label={t('Choose your username')}/>}
  </section><section className="encounter-art" aria-label={t('A squad of flies faces Timur')}><div className="orbit orbit-one"/><div className="orbit orbit-two"/><div className="crosshair">＋</div><img className="hero-boss hero-timur" src="/assets/timur/character_idle.svg" alt={t('Timur')}/><FlyArt className="hero-fly fly-one"/><FlyArt className="hero-fly fly-two"/><FlyArt className="hero-fly fly-three"/></section></main>;
}
