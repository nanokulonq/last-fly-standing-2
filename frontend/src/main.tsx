import { useEffect, useState } from 'react';
import { createRoot } from 'react-dom/client';
import { Arena } from './Arena';
import { ClassPicker, SkillBar, kits } from './Classes';
import { HealthHearts } from './HealthHearts';
import { KirillOptions } from './KirillSettings';
import { PickupGuide, PickupStatus } from './Pickups';
import { FlyArt } from './Art';
import { useBackgroundMusic } from './useBackgroundMusic';
import { BrunoPhase, FightPhase, KirillPhase, isBrunoActive } from './protocol.mjs';
import { connect, disconnect, metrics, send, useGame, world, type Encounter, type Settings } from './store';
import './style.css';

const KIRILL_NAME = 'Кирилл Жуков';
const kirillPhaseLabels = ['Подготовка к собесу', 'Собес', '', 'Выход на ВУ'];
const settingsGroups = [
  { group: 'player', label: 'Your squad', icon: <FlyArt/> },
  { group: 'boss', label: 'Timur', icon: <img src="/assets/timur/character_idle.svg" alt=""/> },
  { group: 'bruno', label: 'Bruno', icon: <img src="/assets/bruno_blue_gem.svg" alt=""/> },
  { group: 'rain', label: 'Arrow rain', icon: <img src="/assets/flypaper.svg" alt=""/> },
  { group: 'turnstile', label: 'Turnstiles', icon: <img src="/assets/turnstile.svg" alt=""/> },
  { group: 'pickup', label: 'Hearts & upgrades', icon: <img src="/assets/pickups/heart.svg" alt=""/> },
];

type NumericSetting = Exclude<keyof Settings, 'kirill'>;
const fields: { key: NumericSetting; label: string; unit: string; min: number; max: number; step?: number }[] = [
  { key: 'pickupHeartInterval', label: 'Heart interval', unit: 'sec', min: .25, max: 600, step: .25 },
  { key: 'pickupUpgradeMinInterval', label: 'Upgrade min interval', unit: 'sec', min: .25, max: 600, step: .25 },
  { key: 'pickupUpgradeMaxInterval', label: 'Upgrade max interval', unit: 'sec', min: .25, max: 600, step: .25 },
  { key: 'pickupNukePercent', label: 'Nuke damage', unit: '% max HP', min: .1, max: 100, step: .1 },
  { key: 'playerHp', label: 'Max health', unit: 'HP', min: 1, max: 1000000, step: .1 },
  { key: 'playerDamage', label: 'Projectile damage', unit: 'HP', min: 1, max: 100000, step: .1 },
  { key: 'playerRate', label: 'Attack speed', unit: '/ sec', min: 1, max: 100 },
  { key: 'playerSpeed', label: 'Movement speed', unit: 'u / sec', min: 1, max: 1000 },
  { key: 'playerBulletSpeed', label: 'Projectile speed', unit: 'u / sec', min: 1, max: 3000 },
  { key: 'playerStamina', label: 'Max stamina', unit: 'SP', min: 1, max: 1000000 },
  { key: 'playerDashCost', label: 'Dash cost', unit: 'SP', min: 0, max: 1000000 },
  { key: 'playerStaminaRegen', label: 'Stamina regeneration', unit: 'SP / sec', min: 0, max: 100000, step: .1 },
  { key: 'playerDashSpeed', label: 'Dash speed', unit: 'u / sec', min: 1, max: 5000 },
  { key: 'bossHp', label: 'Max health', unit: 'HP', min: 1, max: 10000000, step: .1 },
  { key: 'bossSpeed', label: 'Movement speed', unit: 'u / sec', min: 0, max: 500 },
  { key: 'bossKickDistance', label: 'Kick distance', unit: 'u', min: 0, max: 1920 },
  { key: 'tongueDamage', label: 'Tongue damage', unit: 'HP', min: 1, max: 100000, step: .1 },
  { key: 'tongueCooldown', label: 'Tongue cooldown', unit: 'sec', min: 0, max: 60, step: .1 },
  { key: 'tongueExtendDuration', label: 'Lunge duration', unit: 'sec', min: .05, max: 2, step: .01 },
  { key: 'tongueChaseSpeed', label: 'Chase speed', unit: 'u / sec', min: 1, max: 5000 },
  { key: 'brunoHp', label: 'Max health', unit: 'HP', min: 1, max: 10000000, step: .1 },
  { key: 'brunoLaserSpeed', label: 'Laser tracking speed', unit: 'u / sec', min: 1, max: 5000 },
  { key: 'rainStartInterval', label: 'Start interval', unit: 'sec', min: .04, max: 10, step: .01 },
  { key: 'rainEndInterval', label: 'Final interval', unit: 'sec', min: .04, max: 10, step: .01 },
  { key: 'rainStartSpeed', label: 'Start speed', unit: 'u / sec', min: 50, max: 3000 },
  { key: 'rainEndSpeed', label: 'Final speed', unit: 'u / sec', min: 50, max: 3000 },
  { key: 'rainRampDuration', label: 'Ramp duration', unit: 'sec', min: 0, max: 600 },
  { key: 'rainDamage', label: 'Arrow damage', unit: 'HP', min: 1, max: 100000, step: .1 },
  { key: 'turnstileInterval', label: 'Spawn interval', unit: 'sec', min: .04, max: 10, step: .01 },
  { key: 'turnstileSpeed', label: 'Travel speed', unit: 'u / sec', min: 50, max: 3000 },
  { key: 'turnstileDamage', label: 'Turnstile damage', unit: 'HP', min: 1, max: 100000, step: .1 },
];
function GameSettings() {
  const room = useGame(s => s.room)!, id = useGame(s => s.id);
  const kirill = room.encounter === 'KIRILL';
  const [draft, setDraft] = useState(room.settings);
  useEffect(() => setDraft(room.settings), [room.settings]);
  function commit(key: NumericSetting, value: string) {
    const field = fields.find(f => f.key === key)!, n = Number(value);
    if (!value || !Number.isFinite(n) || n < field.min || n > field.max) {
      useGame.setState({ error: `${field.label} must be between ${field.min} and ${field.max}.` }); setDraft(room.settings); return;
    }
    const { kirill: _kirill, ...baseSettings } = room.settings;
    const next = { ...baseSettings, [key]: n };
    if (next.pickupUpgradeMinInterval > next.pickupUpgradeMaxInterval) {
      useGame.setState({ error: 'Upgrade minimum interval cannot exceed maximum interval.' }); setDraft(room.settings); return;
    }
    if (next.rainEndInterval > next.rainStartInterval || next.rainEndSpeed < next.rainStartSpeed) {
      useGame.setState({ error: 'Rain final interval must not exceed start interval; final speed must be at least start speed.' }); setDraft(room.settings); return;
    }
    if (n !== room.settings[key]) send({ type: 'settings', settings: next });
  }
  const groups = kirill ? settingsGroups.filter(({ group }) => ['player', 'boss', 'pickup'].includes(group)) : settingsGroups;
  const disabled = id !== room.host || room.state === 'PLAYING';
  return <><div className="settings-grid">{groups.map(({ group, label, icon }) => <section className={`settings-column settings-${group}`} key={group}>
    <div className="section-label"><span className={`tiny-icon ${group}`} aria-hidden="true">{kirill && group === 'boss' ? <img src="/assets/kirill/character_idle.svg" alt=""/> : icon}</span>{kirill && group === 'boss' ? <span lang="ru">{KIRILL_NAME}</span> : label}</div>
    {fields.filter(f => f.key.startsWith(group) && (!kirill || f.key !== 'bossKickDistance')
      || group === 'boss' && !kirill && f.key.startsWith('tongue')).map(f => <label className="setting" key={f.key}>
      <span>{f.label}</span><span className="number-wrap"><input type="number" aria-label={`${group} ${f.label}`} value={draft[f.key]} min={f.min} max={f.max} step={f.step ?? 1} disabled={disabled} onChange={e => setDraft({ ...draft, [f.key]: e.target.value === '' ? '' as unknown as number : Number(e.target.value) })} onBlur={e => commit(f.key, e.target.value)} onKeyDown={e => { if (e.key === 'Enter') e.currentTarget.blur(); }}/><small>{f.unit}</small></span>
    </label>)}
  </section>)}<PickupGuide/></div>
    {kirill && room.settings.kirill && <KirillOptions values={room.settings.kirill} disabled={disabled}/>}
  </>;
}
function Controls() {
  return <div className="controls"><span><kbd>W</kbd><kbd>A</kbd><kbd>S</kbd><kbd>D</kbd> Move</span><span><b className="mouse-icon">↖</b> Aim</span><span><b className="mouse-icon">◧</b> Hold to shoot</span><span><kbd>Shift</kbd> Dash</span><span><kbd>F3</kbd> Diagnostics</span></div>;
}
function Entry() {
  const code = new URLSearchParams(location.search).get('room')?.toUpperCase();
  const [name, setName] = useState(localStorage.getItem('fly-name') ?? '');
  const connecting = useGame(s => s.connecting || s.connected);
  const nickname = name.trim();
  const disabled = connecting || nickname.length < 2 || nickname.length > 20;
  function enter(roomCode?: string) {
    if (disabled) return;
    localStorage.setItem('fly-name', nickname);
    connect(nickname, roomCode);
  }
  return <main className="entry"><section className="entry-content"><h1>Last Fly<br/>Standing</h1>
    <form onSubmit={event => { event.preventDefault(); enter(code); }} className="entry-form">
      <label htmlFor="nickname">NICKNAME</label><div className="entry-input"><span>✦</span><input id="nickname" autoComplete="nickname" placeholder="Your nickname" minLength={2} maxLength={20} required value={name} onChange={e => setName(e.target.value)}/><small>{name.length}/20</small></div>
      <button type="submit" className="primary large" disabled={disabled}>{connecting ? 'Connecting…' : code ? `Join room ${code}` : 'Create a room'}<span aria-hidden="true">＋</span></button>
      {code && <button type="button" className="secondary large" disabled={disabled} onClick={() => enter()}>Create a room<span aria-hidden="true">＋</span></button>}
    </form>
  </section><section className="encounter-art" aria-label="A squad of flies faces Timur"><div className="orbit orbit-one"/><div className="orbit orbit-two"/><div className="crosshair">＋</div><img className="hero-boss hero-timur" src="/assets/timur/character_idle.svg" alt="Timur"/><FlyArt className="hero-fly fly-one"/><FlyArt className="hero-fly fly-two"/><FlyArt className="hero-fly fly-three"/>{Array.from({ length: 12 }, (_, i) => <i key={i} className={`art-bullet bullet-${i}`} style={{ left: `${25 + i % 4 * 17}%`, top: `${20 + Math.floor(i / 4) * 27}%`, transform: `rotate(${i * 33}deg)` }}/>) }</section>
    <div className="entry-bottom"><span>1–8 players</span><Controls/></div>
  </main>;
}
type MusicVolumeProps = { volume: number; onVolumeChange: (volume: number) => void };

function MusicVolume({ volume, onVolumeChange, sliderOnly = false }: MusicVolumeProps & { sliderOnly?: boolean }) {
  return <label className="music-volume">
    {!sliderOnly && <>
      <span>Music volume</span>
      <span aria-hidden="true" className="music-volume-value">{volume}%</span>
    </>}
    <input type="range" min={0} max={100} value={volume} aria-label="Music volume" aria-valuetext={`${volume}%`}
      onChange={event => onVolumeChange(event.currentTarget.valueAsNumber)}
      onKeyDown={event => { if (event.key.startsWith('Arrow')) event.stopPropagation(); }}/>
  </label>;
}

const encounters: { value: Encounter; name: string; art: string; detail: string; lang?: string }[] = [
  { value: 'TIMUR', name: 'Timur & Bruno', art: '/assets/timur/character_idle.svg', detail: 'Flypaper, lasers & turnstiles' },
  { value: 'KIRILL', name: KIRILL_NAME, art: '/assets/kirill/character_idle.svg', detail: 'Java questions & coconuts', lang: 'ru' },
];
function EncounterPicker({ selected, host }: { selected: Encounter; host: boolean }) {
  return <section className="encounter-picker" aria-label="Encounter">
    <h2>Encounter</h2>
    <div className="encounter-options">
      {encounters.map(({ value, name, art, detail, lang }) => <button key={value} type="button" disabled={!host}
        aria-pressed={selected === value} className="encounter-option" onClick={() => send({ type: 'encounter', encounter: value })}>
        <img src={art} alt=""/><span><strong lang={lang}>{name}</strong><small>{detail}</small></span>
      </button>)}
    </div>
  </section>;
}

function Lobby(music: MusicVolumeProps) {
  const { room, id } = useGame(); const [copied, setCopied] = useState(false);
  if (!room) return null;
  const host = room.host === id;
  async function copy() {
    try { await navigator.clipboard.writeText(`${location.origin}/?room=${room!.code}`); setCopied(true); setTimeout(() => setCopied(false), 2000); }
    catch { useGame.setState({ error: 'Clipboard unavailable. Select and copy the invite link below.' }); }
  }
  return <main className="lobby"><div className="page-heading lobby-heading"><h1>Lobby</h1><MusicVolume {...music}/></div><div className="lobby-layout"><aside className="room-panel panel"><div className="panel-heading"><h2>Players</h2><span className="count">{room.players.length} / 8</span></div>
    <div className="players-list">
      {Array.from({ length: 8 }, (_, i) => {
        const player = room.players[i];
        return <div className={`player-row${player ? '' : ' empty'}`} key={player?.id ?? `empty-${i}`}>
          <div className={`player-avatar color-${i}`} aria-hidden="true">{player ? <FlyArt/> : '＋'}</div>
          <span>{player ? <>{player.name}{player.id === id && <small> (you)</small>}<small className="player-class">{kits[player.class].name}</small></> : 'Empty slot'}</span>
          {player?.id === room.host && <b className="host-badge">HOST</b>}
        </div>;
      })}
    </div>
    <div className="invite-section"><label>ROOM CODE</label><div className="room-code">{room.code}<span>PRIVATE</span></div><label htmlFor="invite">INVITE LINK</label><input id="invite" className="invite-link" readOnly value={`${location.origin}/?room=${room.code}`} onFocus={e => e.currentTarget.select()}/><button className="secondary" onClick={copy}>{copied ? '✓ Link copied' : '▣ Copy invite link'}</button></div></aside>
      <section className="setup-panel panel"><div className="panel-heading"><h2>Game settings</h2><span className="badge">{host ? 'HOST CONTROLS' : 'VIEW ONLY'}</span></div><EncounterPicker selected={room.encounter} host={host}/><ClassPicker/><GameSettings/><div className="start-section">{!host && <strong>Waiting for the host</strong>}<button className="primary" disabled={!host} onClick={() => send({ type: 'start' })}>Start match <span>✦</span></button></div></section></div><div className="lobby-footer"><Controls/><button className="text-button" onClick={() => disconnect()}>Leave room</button></div></main>;
}
function BossHealth({ name, hp, max, phase }: { name: string; hp: number; max: number; phase?: string }) {
  const format = (value: number) => value.toLocaleString(undefined, { minimumFractionDigits: 1, maximumFractionDigits: 1 });
  const kirill = name === KIRILL_NAME;
  return <section className={`boss-status${name === 'Bruno' ? ' boss-status--bruno' : kirill ? ' boss-status--kirill' : ''}`} aria-label={`${name} health`}>
    <div className="boss-heading">
      <div className="boss-label"><strong lang={kirill ? 'ru' : undefined}>{kirill ? name : name.toUpperCase()}</strong>
        {phase && <span role="status" className="boss-phase" lang="ru">{phase}</span>}
      </div>
      <strong className="boss-health-value">{format(hp)} <small>/ {format(max)}</small></strong>
    </div>
    <div className="boss-bar" role="progressbar" aria-label={`${name} health`} aria-valuemin={0} aria-valuemax={max} aria-valuenow={hp}>
      <i style={{ width: `${hp / max * 100}%` }}/>
    </div>
  </section>;
}

function Cutscene() {
  const { bruno, fightPhase, bossY } = world;
  let scene, line;
  if (bruno.phase === BrunoPhase.intro) {
    scene = 'bruno_intro'; line = 'СЕЙЧАС Я НАПИШУ ЛЕГЕНДУ ПО МТГ.';
  } else if (bruno.phase === BrunoPhase.outro) {
    scene = 'bruno_outro';
    line = bruno.time < 2 ? <>Кто будет отвечать на мои ВОПРОСЫ??? <strong>ААААААА!!!</strong></> : 'НИКТО НЕ ПРОЙДЁТ ЧЕРЕЗ МОИ ТУРНИКЕТЫ!';
  } else if (fightPhase === FightPhase.absorption) {
    scene = 'timur_absorption'; line = <strong>ААААААА!!!</strong>;
  } else if (bruno.phase === BrunoPhase.reviving) {
    scene = 'bruno_revival'; line = 'НАКОНЕЦ-ТО ПРО МЕНЯ НЕ ЗАБЫЛИ';
  } else return null;
  return <div className={`bruno-cutscene${scene === 'bruno_revival' || bossY < 330 ? ' bruno-cutscene--lower' : ''}`} data-scene={scene}>
    <p role="status"><small className="cutscene-speaker">Timur</small><span lang="ru">{line}</span></p>
  </div>;
}

function Match(music: MusicVolumeProps) {
  const { room, id, revision, debug, ping } = useGame(); void revision;
  if (!room) return null;
  const me = world.actors.find(p => p.id === id), waiting = room.players.some(p => p.id === id && !p.inRound);
  const ended = room.state === 'VICTORY' || room.state === 'DEFEAT';
  const kirill = room.encounter === 'KIRILL', kirillState = world.kirill;
  const brunoPhase = world.bruno.phase;
  const dual = world.fightPhase === FightPhase.revival || world.fightPhase === FightPhase.final;
  const showBruno = !ended && (dual || isBrunoActive(brunoPhase) || brunoPhase === BrunoPhase.outro);
  const time = `${Math.floor(room.elapsed / 60).toString().padStart(2, '0')}:${Math.floor(room.elapsed % 60).toString().padStart(2, '0')}`;
  return (
    <main className="match">
      <div className="arena-frame">
        <Arena spectator={waiting || me?.hp === 0 || ended}/>

        <div className="match-top">
          <div className={dual && !ended ? 'boss-status-pair' : undefined}>
            {(!showBruno || dual) && <BossHealth name={kirill ? KIRILL_NAME : 'Timur'} hp={world.bossHp} max={room.settings.bossHp}
              phase={kirill && !ended ? kirillPhaseLabels[kirillState?.phase ?? KirillPhase.preparation] : undefined}/>}
            {showBruno && <BossHealth name="Bruno" hp={world.bruno.hp} max={room.settings.brunoHp}/>}
          </div>
          {!ended && waiting && <div className="spectating" role="status">Spectating · You’ll play next round</div>}
        </div>

        {!ended && <Cutscene/>}
        {!ended && <PickupStatus actor={me}/>}

        {debug && (
          <div className="debug-overlay">
            FPS {metrics.fps} · Frame {metrics.frameMs.toFixed(2)} ms<br/>
            Ping {ping} ms · Server 60 Hz<br/>
            Tick {world.tickMs.toFixed(3)} ms<br/>
            {kirill ? <>Kirill hazards {kirillState?.count ?? 0}<br/></> : <>
              Tongue {['idle', 'warning', 'extending', 'chasing', 'retracting'][world.tongue.phase]} · {world.tongue.time.toFixed(2)} s<br/>
              {showBruno && <>Bruno {['dormant', 'intro', 'approach', 'warning', 'firing', 'cooldown', 'outro', 'defeated', 'reviving'][brunoPhase]} · {world.bruno.time.toFixed(2)} s<br/></>}
              Encounter {['opening', 'turnstiles', 'absorption', 'revival', 'final'][world.fightPhase]} · {world.fightTime.toFixed(2)} s<br/>
              Rain arrows {world.arrowCount}<br/>
              Turnstiles {world.turnstileCount}<br/>
            </>}
            Player shots {world.playerBullets}<br/>
            Boss shots {world.bossBullets}<br/>
            Total {world.playerBullets + world.bossBullets + world.arrowCount + world.turnstileCount + (kirillState?.count ?? 0)} / 10,000<br/>
            In {(metrics.inRate / 1024).toFixed(1)} KiB/s<br/>
            Out {(metrics.outRate / 1024).toFixed(1)} KiB/s
          </div>
        )}

        {!ended && (
          <div className="match-bottom">
            {!waiting && <div className="player-vitals">
              <div className="your-hp"><HealthHearts hp={me?.hp ?? room.settings.playerHp} maxHp={room.settings.playerHp}/></div>
              <div className="stamina-status">
                <span>Stamina <strong>{Math.floor(me?.stamina ?? room.settings.playerStamina)} / {room.settings.playerStamina}</strong></span>
                <div className="stamina-bar" role="progressbar" aria-label="Stamina" aria-valuemin={0} aria-valuemax={room.settings.playerStamina} aria-valuenow={me?.stamina ?? room.settings.playerStamina}>
                  <i style={{ width: `${Math.max(0, Math.min(1, (me?.stamina ?? room.settings.playerStamina) / room.settings.playerStamina)) * 100}%` }}/>
                </div>
              </div>
            </div>}
            {!waiting && <SkillBar actor={me}/>}
            <MusicVolume {...music} sliderOnly/>
          </div>
        )}

        {ended && (
          <div className="results-backdrop">
            <section className="results panel">
              <h1>{room.state === 'VICTORY' ? 'Victory' : 'Defeat'}</h1>
              <p>Duration: {time}</p>
              {room.state === 'DEFEAT' && <ClassPicker/>}
              <details><summary>Game settings {room.host === id && '· Edit for next round'}</summary><GameSettings/></details>
              <div className="result-actions">
                <button className="secondary" disabled={room.host !== id} onClick={() => send({ type: 'lobby' })}>Back to lobby</button>
                <button className="primary" disabled={room.host !== id} onClick={() => send({ type: 'start' })}>Play again <span>↻</span></button>
              </div>
              <div className="result-music"><MusicVolume {...music}/></div>
              {room.host !== id && <small>Waiting for the host</small>}
              <button className="text-button result-leave" onClick={() => disconnect()}>Leave room</button>
            </section>
          </div>
        )}
      </div>
    </main>
  );
}
function App() {
  const { room, error, connected, ping } = useGame();
  const [volume, onVolumeChange] = useState(5);
  useBackgroundMusic(connected ? room?.state : undefined, volume);
  const music = { volume, onVolumeChange };
  const inMatch = room !== null && room.state !== 'LOBBY';
  return <div className={`app${inMatch ? ' app--match' : ''}`}>{!inMatch && <header>
    <a className="brand" href="/" aria-label="Last Fly Standing">
      <img className="brand-mark" src="/assets/last-fly-mark.svg" alt=""/>
      <span>LAST FLY<span>STANDING</span></span>
    </a>
    <div className="header-right">{connected && <span className="connection"><i className="online"/>{ping} ms · Connected</span>}{room && <button className="text-button" onClick={() => disconnect()}>Leave room</button>}</div>
  </header>}
    {error && <div className="error" role="alert"><span>{error}</span><button aria-label="Dismiss error" onClick={() => useGame.setState({ error: '' })}>×</button></div>}
    {!room ? <Entry/> : room.state === 'LOBBY' ? <Lobby {...music}/> : <Match {...music}/>}
    {room && !connected && <div className="results-backdrop disconnected"><section className="panel"><h2>Connection lost</h2><p>{error || 'Your connection to the room has closed.'}</p><button className="primary" onClick={() => disconnect()}>Back to start</button></section></div>}
    </div>;
}
createRoot(document.getElementById('root')!).render(<App/>);
