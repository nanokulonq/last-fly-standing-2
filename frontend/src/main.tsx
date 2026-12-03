import { useEffect, useRef, useState } from 'react';
import { createRoot } from 'react-dom/client';
import { UpgradeChoices } from './Upgrades';
import { playerSettings } from './progression';
import { Arena } from './Arena';
import { loadGameAssets } from './GameAssets';
import { ClassPicker, SkillBar, kits } from './Classes';
import { HealthHearts } from './HealthHearts';
import { MatchResults } from './MatchResults';
import { GameSettings } from './GameSettings';
import { PickupGuide, PickupStatus } from './Pickups';
import { FlyArt } from './Art';
import { useBackgroundMusic } from './useBackgroundMusic';
import { DEFAULT_SOUND_VOLUME, mountGameSounds, setSoundVolume } from './gameSounds';
import { BrunoPhase, FightPhase, KirillPhase, isBrunoActive } from './protocol.mjs';
import { connect, disconnect, metrics, send, useGame, world } from './store';
import './style.css';

const KIRILL_NAME = 'Кирилл Жуков';
const kirillPhaseLabels = ['Подготовка к собесу', 'Собес', '', 'Выход на ВУ'];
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
type AudioVolumeProps = { volume: number; onVolumeChange: (volume: number) => void;
  soundVolume: number; onSoundVolumeChange: (volume: number) => void };

function AudioVolume({ volume, onVolumeChange, label, compact = false }: {
  volume: number; onVolumeChange: (volume: number) => void; label: 'Music' | 'Sound'; compact?: boolean;
}) {
  return <label className="music-volume">
    <span>{compact ? label === 'Sound' ? 'SFX' : label : `${label} volume`}</span>
    {!compact && <span aria-hidden="true" className="music-volume-value">{volume}%</span>}
    <input type="range" min={0} max={100} value={volume} aria-label={`${label} volume`} aria-valuetext={`${volume}%`}
      onChange={event => onVolumeChange(event.currentTarget.valueAsNumber)}
      onKeyDown={event => { if (event.key.startsWith('Arrow')) event.stopPropagation(); }}/>
  </label>;
}

function AudioVolumes({ volume, onVolumeChange, soundVolume, onSoundVolumeChange, compact = false }: AudioVolumeProps & { compact?: boolean }) {
  return <div className={`audio-volumes${compact ? ' audio-volumes--compact' : ''}`}>
    <AudioVolume label="Music" volume={volume} onVolumeChange={onVolumeChange} compact={compact}/>
    <AudioVolume label="Sound" volume={soundVolume} onVolumeChange={onSoundVolumeChange} compact={compact}/>
  </div>;
}

function WaveGuide() {
  return <section className="encounter-picker" aria-label="Match modes">
    <h2>Match modes</h2>
    <p>Endless waves: every boss appears once per shuffled cycle. Clear a wave to choose one of three Common upgrades; every second wave also offers one of three Rare class upgrades. Everyone must choose before the next wave revives and fully heals the squad.</p>
    <p>Boss battle: fight Timur or Kirill through every phase. Defeat the chosen boss to win. Timur includes Bruno and their shared finale.</p>
  </section>;
}

function MatchPicker() {
  const { room, id } = useGame();
  if (!room) return null;
  return <section className="match-picker" aria-label="Match selection">
    <label htmlFor="match-mode">Match mode</label>
    <select id="match-mode" value={room.mode} disabled={room.host !== id} onChange={event => send({ type: 'match', mode: event.target.value, boss: room.selectedBoss })}>
      <option value="WAVES">Endless waves</option><option value="BOSS">Boss battle</option>
    </select>
    {room.mode === 'BOSS' && <><label htmlFor="match-boss">Boss</label>
      <select id="match-boss" value={room.selectedBoss} disabled={room.host !== id} onChange={event => send({ type: 'match', mode: room.mode, boss: event.target.value })}>
        <option value="TIMUR">Timur (with Bruno)</option><option value="KIRILL">Kirill</option><option value="MENTOR">IT Mentor</option>
      </select>
      <p>Complete all phases to win. Statistics are shown after victory or defeat.</p></>}
  </section>;
}

function Lobby(audio: AudioVolumeProps) {
  const { room, id } = useGame(); const [copied, setCopied] = useState(false);
  const [section, setSection] = useState('class');
  useEffect(() => {
    // Keep the lobby usable; Arena awaits the same load and retries a failed preload.
    void loadGameAssets().catch(() => {});
  }, []);
  if (!room) return null;
  const host = room.host === id;
  async function copy() {
    try { await navigator.clipboard.writeText(`${location.origin}/?room=${room!.code}`); setCopied(true); setTimeout(() => setCopied(false), 2000); }
    catch { useGame.setState({ error: 'Clipboard unavailable. Select and copy the invite link below.' }); }
  }
  return <main className="lobby"><div className="page-heading lobby-heading"><h1>Lobby</h1><AudioVolumes {...audio}/></div><div className="lobby-layout"><aside className="room-panel panel"><div className="panel-heading"><h2>Players</h2><span className="count">{room.players.length} / 8</span></div>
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
      <section className="setup-panel panel">
        <MatchPicker/>
        <nav className="lobby-nav" aria-label="Lobby sections">{[['class', 'Your class'], ['settings', 'Match settings'], ['guide', 'How to play']].map(([key, label]) =>
          <button type="button" key={key} aria-pressed={section === key} onClick={() => setSection(key)}>{label}</button>)}</nav>
        <div hidden={section !== 'class'}><ClassPicker/></div>
        <div hidden={section !== 'settings'}><GameSettings/></div>
        <div className="lobby-guide" hidden={section !== 'guide'}><WaveGuide/><section className="guide-controls"><h2>Controls</h2><Controls/><p><kbd>Q</kbd> / <kbd>E</kbd> Cast class abilities. Aimed abilities use your cursor.</p><p>Each heart represents 2 HP. Half a heart represents 1 HP.</p></section><PickupGuide/></div>
        <div className="start-section"><div><strong>{host ? 'Squad ready?' : 'Waiting for the host'}</strong><p>{room.mode === 'BOSS' ? `Boss battle · ${room.selectedBoss === 'MENTOR' ? 'IT Mentor' : room.selectedBoss === 'KIRILL' ? 'Kirill' : 'Timur & Bruno'}` : 'Endless shuffled boss waves'} · 1–8 players</p></div><button className="primary" disabled={!host} onClick={() => send({ type: 'start' })}>Start match <span>✦</span></button></div></section></div><div className="lobby-footer"><Controls/><button className="text-button" onClick={() => disconnect()}>Leave room</button></div></main>;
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
  const { bruno, fightPhase, mentor } = world;
  let scene, line;
  if (mentor?.phase === 1) {
    const age=(world.tick-mentor.started)/60;
    if(age<6.5)return null;
    return <div className="bruno-cutscene bruno-cutscene--lower" data-scene="mentor-arrival"><p role="status"><small className="cutscene-speaker">IT Mentor</small><span lang="ru">Спасибо, ассистент. Я никогда не заменю тебя на ИИ.</span></p></div>;
  }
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
  return <div className="bruno-cutscene bruno-cutscene--lower" data-scene={scene}>
    <p role="status"><small className="cutscene-speaker">Timur</small><span lang="ru">{line}</span></p>
  </div>;
}

function SurrenderConfirmation({ onCancel, onConfirm }: { onCancel: () => void; onConfirm: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const element = dialog.current!;
    element.showModal();
    return () => element.close();
  }, []);
  return <dialog ref={dialog} className="surrender-dialog panel" aria-labelledby="surrender-title" aria-describedby="surrender-description" onCancel={onCancel}>
    <h2 id="surrender-title">Surrender this match?</h2>
    <p id="surrender-description">This will end the match in defeat for everyone. The match continues while you decide.</p>
    <div className="surrender-actions">
      <button type="button" className="secondary" autoFocus onClick={onCancel}>Keep playing</button>
      <button type="button" className="surrender-button" onClick={onConfirm}>Surrender</button>
    </div>
  </dialog>;
}

function Match(audio: AudioVolumeProps) {
  const { room, id, revision, debug, ping } = useGame(); void revision;
  const [confirmSurrender, setConfirmSurrender] = useState(false);
  const canSurrender = room?.state === 'PLAYING' && room.host === id;
  useEffect(() => { if (!canSurrender) setConfirmSurrender(false); }, [canSurrender]);
  if (!room) return null;
  const personal = playerSettings(room, id);
  const me = world.actors.find(p => p.id === id), waiting = room.players.some(p => p.id === id && !p.inRound);
  const stamina = me?.stamina ?? personal.playerStamina;
  const staminaLabel = `${stamina.toFixed(1)} / ${personal.playerStamina.toFixed(1)}`;
  const ended = room.state === 'VICTORY' || room.state === 'DEFEAT';
  const kirill = room.encounter === 'KIRILL', kirillState = world.kirill;
  const brunoPhase = world.bruno.phase;
  const dual = world.fightPhase === FightPhase.revival || world.fightPhase === FightPhase.final;
  const showBruno = !ended && (dual || isBrunoActive(brunoPhase) || brunoPhase === BrunoPhase.outro);
  const time = `${Math.floor(room.elapsed / 60).toString().padStart(2, '0')}:${Math.floor(room.elapsed % 60).toString().padStart(2, '0')}`;
  return (
    <main className="match">
      <div className="arena-frame">
        <Arena spectator={waiting || me?.hp === 0 || ended} inputBlocked={!!room.choosingUpgrades || canSurrender && confirmSurrender}/>

        {room.choosingUpgrades && !ended && <UpgradeChoices key={`${room.epoch}-${room.wave}`} onSurrender={() => setConfirmSurrender(true)}/>}
        {canSurrender && <button type="button" className="surrender-button match-surrender" onClick={() => setConfirmSurrender(true)}>Surrender</button>}
        {canSurrender && confirmSurrender && <SurrenderConfirmation onCancel={() => setConfirmSurrender(false)} onConfirm={() => {
          setConfirmSurrender(false);
          send({ type: 'surrender' });
        }}/>}

        <div className="match-top">
          <div className="wave-counter" role="status">{room.mode === 'BOSS' ? 'Boss battle' : `Wave ${room.wave}`}</div>
          <div className={(dual || !!world.mentor && world.mentor.phase > 0) && !ended ? 'boss-status-pair' : undefined}>
            {(!showBruno || dual) && <BossHealth name={room.encounter === 'MENTOR' ? 'IT Mentor' : kirill ? KIRILL_NAME : 'Timur'} hp={world.bossHp} max={room.bossMaxHp}
              phase={world.mentor && !ended ? `Phase ${world.mentor.phase < 2 ? 1 : world.mentor.phase < 4 ? 2 : 3}` : kirill && !ended ? kirillPhaseLabels[kirillState?.phase ?? KirillPhase.preparation] : undefined}/>}
            {showBruno && <BossHealth name="Bruno" hp={world.bruno.hp} max={room.brunoMaxHp}/>}
            {!ended && world.mentor && world.mentor.phase > 0 && <BossHealth name="Assistant Alexander" hp={world.mentor.assistantHp} max={world.mentor.assistantMaxHp}/>}
          </div>
          {!ended && waiting && <div className="spectating" role="status">Spectating · You’ll play next match</div>}
        </div>

        {!ended && <Cutscene/>}
        {!ended && <PickupStatus actor={me}/>}

        {debug && (
          <div className="debug-overlay">
            FPS {metrics.fps} · Frame {metrics.frameMs.toFixed(2)} ms<br/>
            Ping {ping} ms · Server 60 Hz<br/>
            Tick {world.tickMs.toFixed(3)} ms<br/>
            {room.encounter === 'MENTOR' ? <>Mentor torpedoes {world.mentor?.count ?? 0}<br/>Wood planes {world.mentor?.planes.count ?? 0}<br/>Beams {world.mentor?.beamPhase === 2 ? 'active' : world.mentor?.beamPhase === 1 ? 'projection' : 'cooldown'}<br/></> : kirill ? <>Kirill hazards {kirillState?.count ?? 0}<br/></> : <>
              Tongue {['idle', 'warning', 'extending', 'chasing', 'retracting'][world.tongue.phase]} · {world.tongue.time.toFixed(2)} s<br/>
              {showBruno && <>Bruno {['dormant', 'intro', 'approach', 'warning', 'firing', 'cooldown', 'outro', 'defeated', 'reviving'][brunoPhase]} · {world.bruno.time.toFixed(2)} s<br/></>}
              Encounter {['opening', 'turnstiles', 'absorption', 'revival', 'final'][world.fightPhase]} · {world.fightTime.toFixed(2)} s<br/>
              Rain arrows {world.arrowCount}<br/>
              Turnstiles {world.turnstileCount}<br/>
            </>}
            Player shots {world.playerBullets}<br/>
            Boss shots {world.bossBullets}<br/>
            Total {world.playerBullets + world.bossBullets + world.arrowCount + world.turnstileCount + (kirillState?.count ?? 0) + (world.mentor?.count ?? 0) + (world.mentor?.planes.count ?? 0)} / 10,000<br/>
            In {(metrics.inRate / 1024).toFixed(1)} KiB/s<br/>
            Out {(metrics.outRate / 1024).toFixed(1)} KiB/s
          </div>
        )}

        {!ended && (
          <div className="match-bottom">
            {!waiting && <div className="player-vitals">
              <div className="your-hp"><HealthHearts hp={me?.hp ?? personal.playerHp} maxHp={personal.playerHp}/></div>
              <div className="stamina-status">
                <span>Stamina <strong>{staminaLabel}</strong></span>
                <div className="stamina-bar" role="progressbar" aria-label="Stamina" aria-valuemin={0} aria-valuemax={personal.playerStamina} aria-valuenow={stamina} aria-valuetext={staminaLabel}>
                  <i style={{ width: `${Math.max(0, Math.min(1, stamina / personal.playerStamina)) * 100}%` }}/>
                </div>
              </div>
            </div>}
            {!waiting && <SkillBar actor={me}/>}
            <AudioVolumes {...audio} compact/>
          </div>
        )}

        {ended && (
          <div className="results-backdrop">
            <section className="results panel">
              <h1>{room.state === 'VICTORY' ? 'Victory' : 'Defeat'}</h1>
              {room.mode === 'BOSS' ? <p>Boss battle: <strong>{room.encounter === 'MENTOR' ? 'IT Mentor' : kirill ? 'Kirill' : 'Timur & Bruno'}</strong></p> : <p>Waves reached: <strong>{room.wave}</strong></p>}
              <p>Duration: {time}</p>
              <MatchResults results={room.matchResults} localId={id}/>
              <ClassPicker/>
              <details><summary>Game settings {room.host === id && '· Edit for next match'}</summary><GameSettings/></details>
              <div className="result-actions">
                <button className="secondary" disabled={room.host !== id} onClick={() => send({ type: 'lobby' })}>Back to lobby</button>
                <button className="primary" disabled={room.host !== id} onClick={() => send({ type: 'start' })}>Play again <span>↻</span></button>
              </div>
              <div className="result-music"><AudioVolumes {...audio}/></div>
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
  useEffect(mountGameSounds, []);
  const { room, error, connected, ping } = useGame();
  const [volume, onVolumeChange] = useState(5);
  const [soundVolume, onSoundVolumeChange] = useState(DEFAULT_SOUND_VOLUME);
  useEffect(() => { setSoundVolume(soundVolume); }, [soundVolume]);
  useBackgroundMusic(connected ? room?.state : undefined, volume);
  const audio = { volume, onVolumeChange, soundVolume, onSoundVolumeChange };
  const inMatch = room !== null && room.state !== 'LOBBY';
  return <div className={`app${inMatch ? ' app--match' : ''}`}>{!inMatch && <header>
    <a className="brand" href="/" aria-label="Last Fly Standing">
      <img className="brand-mark" src="/assets/last-fly-mark.svg" alt=""/>
      <span>LAST FLY<span>STANDING</span></span>
    </a>
    <div className="header-right">{connected && <span className="connection"><i className="online"/>{ping} ms · Connected</span>}{room && <button className="text-button" onClick={() => disconnect()}>Leave room</button>}</div>
  </header>}
    {error && <div className="error" role="alert"><span>{error}</span><button aria-label="Dismiss error" onClick={() => useGame.setState({ error: '' })}>×</button></div>}
    {!room ? <Entry/> : room.state === 'LOBBY' ? <Lobby {...audio}/> : <Match {...audio}/>}
    {room && !connected && <div className="results-backdrop disconnected"><section className="panel"><h2>Connection lost</h2><p>{error || 'Your connection to the room has closed.'}</p><button className="primary" onClick={() => disconnect()}>Back to start</button></section></div>}
    </div>;
}
createRoot(document.getElementById('root')!).render(<App/>);
