import { MAX_PLAYERS } from './protocol.mjs';
import { applyDocumentLanguage, errorText, getLanguage, t } from './i18n.mjs';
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
import { Entry, StatisticsView } from './Home';
import { AchievementToast, Arsenal } from './Arsenal';
import { DEFAULT_MUSIC_VOLUME, useBackgroundMusic } from './useBackgroundMusic';
import { loadVolume, MUSIC_VOLUME_KEY, saveVolume, SOUND_VOLUME_KEY } from './audioPreferences.mjs';
import { DEFAULT_SOUND_VOLUME, mountGameSounds, setSoundVolume } from './gameSounds';
import { BrunoPhase, FightPhase, KirillPhase, isBrunoActive } from './protocol.mjs';
import { connect, disconnect, metrics, send, useGame, world } from './store';
import { LanguageSwitch, useLanguage } from './LanguageSwitch';
import { KeyBindingSettings, useBoundKey } from './KeyBindingSettings';
import './style.css';
import './home.css';
import { useDefense } from './defense';
import { DefenseLobby, DefenseMatch } from './TowerDefense';
import { loadAuth, logout, useAuth } from './auth';

applyDocumentLanguage();

const KIRILL_NAME = 'Kirill Zhukov';
const kirillPhaseLabels = ['Interview preparation', 'Interview', '', 'Joining the client', 'Mom', ''];
function Controls() {
  const dash = useBoundKey('dash');
  return <div className="controls"><span><kbd>W</kbd><kbd>A</kbd><kbd>S</kbd><kbd>D</kbd> {t("Move")}</span><span><b className="mouse-icon">↖</b> {t("Aim")}</span><span><b className="mouse-icon">◧</b> {t("Hold to shoot")}</span><span><kbd>{dash}</kbd> {t("Dash")}</span><span><kbd>F3</kbd> {t("Diagnostics")}</span></div>;
}
type AudioVolumeProps = { volume: number; onVolumeChange: (volume: number) => void;
  soundVolume: number; onSoundVolumeChange: (volume: number) => void };

function AudioVolume({ volume, onVolumeChange, label, compact = false }: {
  volume: number; onVolumeChange: (volume: number) => void; label: 'Music' | 'Sound'; compact?: boolean;
}) {
  return <label className="music-volume">
    <span>{compact ? t(label === 'Sound' ? "SFX" : "Music") : t(label === 'Sound' ? "Sound volume" : "Music volume")}</span>
    {!compact && <span aria-hidden="true" className="music-volume-value">{volume}%</span>}
    <input type="range" min={0} max={100} value={volume} aria-label={t(label === 'Sound' ? "Sound volume" : "Music volume")} aria-valuetext={`${volume}%`}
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
  return <section className="encounter-picker" aria-label={t("Match modes")}>
    <h2>{t("Match modes")}</h2>
    <p>{t("Endless waves: every boss appears once per shuffled cycle. Clear a wave to choose one of three Common upgrades; every second wave also offers one of three Rare class upgrades. Everyone must choose before the next wave revives and fully heals the squad.")}</p>
    <p>{t("Boss battle: fight Timur, Kirill or IT Mentor through every phase. Defeat the chosen boss to win. Timur includes Bruno and their shared finale.")}</p>
  </section>;
}

function MatchPicker() {
  const { room, id } = useGame();
  if (!room) return null;
  return <section className="match-picker" aria-label={t("Match selection")}>
    <label htmlFor="match-mode">{t("Match mode")}</label>
    <select id="match-mode" value={room.mode} disabled={room.host !== id} onChange={event => send({ type: 'match', mode: event.target.value, boss: room.selectedBoss })}>
      <option value="WAVES">{t("Endless waves")}</option><option value="BOSS">{t("Boss battle")}</option>
    </select>
    {room.mode === 'BOSS' && <><label htmlFor="match-boss">{t("Boss")}</label>
      <select id="match-boss" value={room.selectedBoss} disabled={room.host !== id} onChange={event => send({ type: 'match', mode: room.mode, boss: event.target.value })}>
        <option value="TIMUR">{t("Timur (with Bruno)")}</option><option value="KIRILL">{t("Kirill")}</option><option value="VLAD">{t("Vlad Levchik")}</option><option value="MENTOR">{t("IT Mentor")}</option>
      </select>
      <p>{t("Complete all phases to win. Statistics are shown after victory or defeat.")}</p></>}
  </section>;
}

const lobbySections = [['class', 'Your class'], ['arsenal', 'Arsenal'], ['statistics', 'Statistics'], ['leaderboard', 'Leaderboard'],
  ['settings', 'Match settings'], ['guide', 'How to play']] as const;
type LobbySection = typeof lobbySections[number][0];

function Lobby(audio: AudioVolumeProps) {
  const { room, id } = useGame();
  const [section, setSection] = useState<LobbySection>('class');
  const userId = useAuth(state => state.user?.id ?? 0);
  const q = useBoundKey('q'), e = useBoundKey('e');
  useEffect(() => {
    // Keep the lobby usable; Arena awaits the same load and retries a failed preload.
    void loadGameAssets().catch(() => {});
  }, []);
  if (!room) return null;
  const host = room.host === id;
  return <main className="lobby"><div className="page-heading lobby-heading"><h1>{t("Lobby")}</h1><AudioVolumes {...audio}/></div><div className="lobby-layout"><aside className="room-panel panel"><div className="panel-heading"><h2>{t("Players")}</h2><span className="count">{room.players.length} / {MAX_PLAYERS}</span></div>
    <div className="players-list">
      {Array.from({ length: MAX_PLAYERS }, (_, i) => {
        const player = room.players[i];
        return <div className={`player-row${player ? '' : ' empty'}`} key={player?.id ?? `empty-${i}`}>
          <div className={`player-avatar color-${i}`} aria-hidden="true">{player ? <FlyArt/> : '＋'}</div>
          <span>{player ? <>{player.name}{player.id === id && <small> {t("(you)")}</small>}<small className="player-class">{t(kits[player.class].name)}</small></> : t("Empty slot")}</span>
          {player?.id === room.host && <b className="host-badge">{t("HOST")}</b>}
        </div>;
      })}
    </div>
    <Invite code={room.code}/></aside>
      <section className="setup-panel panel">
        <MatchPicker/>
        <nav className="lobby-nav" aria-label={t("Lobby sections")}>{lobbySections.map(([key, label]) =>
          <button type="button" key={key} aria-pressed={section === key} onClick={() => setSection(key)}>{t(label)}</button>)}</nav>
        <div hidden={section !== 'class'}><ClassPicker/></div>
        {/* Account views load only when opened; arsenal changes re-equip this lobby member through the server. */}
        {section === 'arsenal' && <div className="lobby-account"><Arsenal/></div>}
        {(section === 'statistics' || section === 'leaderboard') && <div className="lobby-account"><StatisticsView key={section} leaderboard={section === 'leaderboard'} userId={userId}/></div>}
        <div hidden={section !== 'settings'}><GameSettings/></div>
        <div className="lobby-guide" hidden={section !== 'guide'}><WaveGuide/><section className="guide-controls"><h2>{t("Controls")}</h2><Controls/><p><kbd>{q}</kbd> / <kbd>{e}</kbd> {t("Cast class abilities. Aimed abilities use your cursor.")}</p><p>{t("Each heart represents 2 HP. Half a heart represents 1 HP.")}</p><KeyBindingSettings/></section><PickupGuide/></div>
        <div className="start-section"><div><strong>{host ? t("Squad ready?") : t("Waiting for the host")}</strong><p>{room.mode === 'BOSS' ? t`Boss battle · ${t(room.selectedBoss === 'VLAD' ? 'Vlad Levchik' : room.selectedBoss === 'MENTOR' ? 'IT Mentor' : room.selectedBoss === 'KIRILL' ? 'Kirill' : 'Timur & Bruno')}` : t("Endless shuffled boss waves")} {t("· 1–10 players")}</p></div><button className="primary" disabled={!host} onClick={() => send({ type: 'start' })}>{t("Start match ")}<span aria-hidden="true">{'▶\uFE0E'}</span></button></div></section></div><div className="lobby-footer"><Controls/><button className="text-button" onClick={() => disconnect()}>{t("Leave room")}</button></div></main>;
}
function BossHealth({ name, hp, max, phase }: { name: string; hp: number; max: number; phase?: string }) {
  const format = (value: number) => value.toLocaleString(getLanguage() === 'ru' ? 'ru-RU' : 'en-US', { minimumFractionDigits: 1, maximumFractionDigits: 1 });
  const kirill = name === KIRILL_NAME;
  return <section className={`boss-status${name === 'Bruno' ? ' boss-status--bruno' : kirill ? ' boss-status--kirill' : ''}`} aria-label={t`${t(name)} health`}>
    <div className="boss-heading">
      <div className="boss-label"><strong>{kirill ? t(name) : t(name).toUpperCase()}</strong>
        {phase && <span role="status" className="boss-phase">{phase}</span>}
      </div>
      <strong className="boss-health-value">{format(hp)} <small>/ {format(max)}</small></strong>
    </div>
    <div className="boss-bar" role="progressbar" aria-label={t`${t(name)} health`} aria-valuemin={0} aria-valuemax={max} aria-valuenow={hp}>
      <i style={{ width: `${hp / max * 100}%` }}/>
    </div>
  </section>;
}

function Cutscene() {
  const { bruno, fightPhase, mentor, vlad } = world;
  if (world.kirill?.phase === KirillPhase.angel) return <div className="bruno-cutscene bruno-cutscene--lower" data-scene="kirill-angel"><p role="status"><small className="cutscene-speaker">{t("Angel")}</small><span lang="ru">Кирюша, мама всё решила. Держи на первое время и полетели домой.</span></p></div>;
  if (vlad && [1,3,5].includes(vlad.phase)) return <div className="bruno-cutscene bruno-cutscene--lower" data-scene="vlad-stimulant"><p role="status"><small className="cutscene-speaker">{t("Vlad Levchik")}</small><span lang="ru">{vlad.phase===1?'ААААААА, МНЕ НУЖНО ГЗТ':vlad.phase===3?'АААААААААА СИЛА ГОМЕЛЯ':vlad.revenge?'Я ОТОМЩУ':''}</span></p></div>;
  let scene, line;
  if (mentor?.phase === 1) {
    const age=(world.tick-mentor.started)/60;
    if(age<6.5)return null;
    return <div className="bruno-cutscene bruno-cutscene--lower" data-scene="mentor-arrival"><p role="status"><small className="cutscene-speaker">{t("IT Mentor")}</small><span lang="ru">Спасибо, ассистент. Я никогда не заменю тебя на ИИ.</span></p></div>;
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
    <p role="status"><small className="cutscene-speaker">{t("Timur")}</small><span lang="ru">{line}</span></p>
  </div>;
}

function Invite({ code }: { code: string }) {
  const [copied, setCopied] = useState(false);
  const url = `${location.origin}/?room=${code}`;
  async function copy() {
    try { await navigator.clipboard.writeText(url); setCopied(true); setTimeout(() => setCopied(false), 2000); }
    catch { useGame.setState({ error: 'Clipboard unavailable. Select and copy the invite link below.' }); }
  }
  return <div className="invite-section"><label>{t("ROOM CODE")}</label><div className="room-code">{code}<span>{t("PRIVATE")}</span></div>
    <label htmlFor="invite">{t("INVITE LINK")}</label><input id="invite" className="invite-link" readOnly value={url} onFocus={e => e.currentTarget.select()}/>
    <button className="secondary" onClick={copy}>{copied ? t("✓ Link copied") : t("▣ Copy invite link")}</button></div>;
}

function SurrenderConfirmation({ onCancel, onConfirm }: { onCancel: () => void; onConfirm: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const element = dialog.current!;
    element.showModal();
    return () => element.close();
  }, []);
  return <dialog ref={dialog} className="surrender-dialog panel" aria-labelledby="surrender-title" aria-describedby="surrender-description" onCancel={onCancel}>
    <h2 id="surrender-title">{t("Surrender this match?")}</h2>
    <p id="surrender-description">{t("This will end the match in defeat for everyone. The match continues while you decide.")}</p>
    <div className="surrender-actions">
      <button type="button" className="secondary" autoFocus onClick={onCancel}>{t("Keep playing")}</button>
      <button type="button" className="surrender-button" onClick={onConfirm}>{t("Surrender")}</button>
    </div>
  </dialog>;
}

function Match(audio: AudioVolumeProps) {
  const { room, id, revision, debug, ping, canEditSettings } = useGame(); void revision;
  const [confirmSurrender, setConfirmSurrender] = useState(false);
  const canSurrender = room?.state === 'PLAYING' && room.host === id;
  useEffect(() => { if (!canSurrender) setConfirmSurrender(false); }, [canSurrender]);
  if (!room) return null;
  const personal = playerSettings(room, id);
  const me = world.actors.find(p => p.id === id), waiting = room.players.some(p => p.id === id && !p.inRound);
  const stamina = me?.stamina ?? personal.playerStamina;
  const staminaLabel = `${stamina.toFixed(1)} / ${personal.playerStamina.toFixed(1)}`;
  const ended = room.state === 'VICTORY' || room.state === 'DEFEAT';
  const countingDown = !ended && (room.startCountdown ?? -1) >= 0;
  const countdownLabel = room.wave > 1 ? t("Next wave starts in") : t("Match starts in");
  const kirill = room.encounter === 'KIRILL', kirillState = world.kirill, kirillFinale = kirill && kirillState?.phase === KirillPhase.finale;
  const brunoPhase = world.bruno.phase;
  const dual = world.fightPhase === FightPhase.revival || world.fightPhase === FightPhase.final;
  const showBruno = !ended && (dual || isBrunoActive(brunoPhase) || brunoPhase === BrunoPhase.outro);
  const time = `${Math.floor(room.elapsed / 60).toString().padStart(2, '0')}:${Math.floor(room.elapsed % 60).toString().padStart(2, '0')}`;
  return (
    <main className="match">
      <div className="arena-frame">
        <Arena spectator={waiting || me?.hp === 0 || ended} inputBlocked={countingDown || !!room.choosingUpgrades || canSurrender && confirmSurrender}/>

        {countingDown && <div className="start-countdown" role="status" aria-live="assertive" aria-atomic="true" aria-label={countdownLabel}>
          <span>{countdownLabel}</span>
          <strong key={room.startCountdown}>{room.startCountdown}</strong>
        </div>}

        {room.choosingUpgrades && !ended && <UpgradeChoices key={`${room.epoch}-${room.wave}`} onSurrender={() => setConfirmSurrender(true)}/>}
        {canSurrender && <button type="button" className="surrender-button match-surrender" onClick={() => setConfirmSurrender(true)}>{t("Surrender")}</button>}
        {canSurrender && confirmSurrender && <SurrenderConfirmation onCancel={() => setConfirmSurrender(false)} onConfirm={() => {
          setConfirmSurrender(false);
          send({ type: 'surrender' });
        }}/>}

        <div className="match-top">
          <div className="wave-counter" role="status">{room.mode === 'BOSS' ? t("Boss battle") : t`Wave ${room.wave}`}</div>
          <div className={kirillFinale && !!kirillState?.car.x ? 'boss-status-trio' : (dual || kirillFinale || !!world.mentor && world.mentor.phase > 0) && !ended ? 'boss-status-pair' : undefined}>
            {(!showBruno || dual) && <BossHealth name={room.encounter === 'VLAD' ? 'Vlad Levchik' : room.encounter === 'MENTOR' ? 'IT Mentor' : kirillFinale ? 'Andrey' : kirill ? KIRILL_NAME : 'Timur'} hp={world.bossHp} max={kirillFinale && kirillState ? kirillState.andreyMaxHp : room.bossMaxHp}
              phase={world.vlad && !ended ? t`Phase ${world.vlad.phase < 2 ? 1 : world.vlad.phase === 2 ? 2 : world.vlad.phase < 5 ? 3 : 4}` : world.mentor && !ended ? t`Phase ${world.mentor.phase < 2 ? 1 : world.mentor.phase < 4 ? 2 : 3}` : kirill && !ended ? t(kirillPhaseLabels[kirillState?.phase ?? KirillPhase.preparation]) : undefined}/>}
            {showBruno && <BossHealth name="Bruno" hp={world.bruno.hp} max={room.brunoMaxHp}/>}
            {kirillFinale && kirillState && <BossHealth name="Dima" hp={kirillState.dimaHp} max={kirillState.dimaMaxHp}/>}
            {kirillFinale && !!kirillState?.car.x && <BossHealth name="Yaroslav" hp={kirillState.car.hp} max={kirillState.car.maxHp}/>}
            {!ended && world.mentor && world.mentor.phase > 0 && <BossHealth name="Assistant Alexander" hp={world.mentor.assistantHp} max={world.mentor.assistantMaxHp}/>}
          </div>
          {!ended && world.vlad && world.vlad.rageUntil > world.motionTick && <div className="spectating vlad-rage" role="status">{t`Rage · ${Math.ceil((world.vlad.rageUntil-world.motionTick)/60)}s`}</div>}
          {!ended && waiting && <div className="spectating" role="status">{t("Spectating · You’ll play next match")}</div>}
        </div>

        {!ended && <Cutscene/>}
        {!ended && <PickupStatus actor={me}/>}

        {debug && (
          <div className="debug-overlay">
            {t("FPS ")}{metrics.fps} {t("· Frame ")}{metrics.frameMs.toFixed(2)} {t("ms")}<br/>
            {t("Ping ")}{ping} {t("ms · Server 60 Hz")}<br/>
            {t("Tick ")}{world.tickMs.toFixed(3)} {t("ms")}<br/>
            {room.encounter === 'VLAD' ? <>{t("Kisses ")}{world.vlad?.kisses.count ?? 0}<br/>{t("Thrown keys ")}{world.vlad?.keys.count ?? 0}<br/>{t("Combines ")}{world.vlad?.combines.count ?? 0}<br/></> : room.encounter === 'MENTOR' ? <>{t("Mentor torpedoes ")}{world.mentor?.count ?? 0}<br/>{t("Wood planes ")}{world.mentor?.planes.count ?? 0}<br/>{t("Beams ")}{world.mentor?.beamPhase === 2 ? t("active") : world.mentor?.beamPhase === 1 ? t("projection") : t("cooldown")}<br/></> : kirill ? <>{t("Kirill hazards ")}{kirillState?.count ?? 0}<br/></> : <>
              {t("Tongue ")}{t(['idle', 'warning', 'extending', 'chasing', 'retracting'][world.tongue.phase])} · {world.tongue.time.toFixed(2)} {t("s")}<br/>
              {showBruno && <>{t("Bruno ")}{t(['dormant', 'intro', 'approach', 'warning', 'firing', 'cooldown', 'outro', 'defeated', 'reviving'][brunoPhase])} · {world.bruno.time.toFixed(2)} {t("s")}<br/></>}
              {t("Encounter ")}{t(['opening', 'turnstiles', 'absorption', 'revival', 'final'][world.fightPhase])} · {world.fightTime.toFixed(2)} {t("s")}<br/>
              {t("Rain arrows ")}{world.arrowCount}<br/>
              {t("Turnstiles ")}{world.turnstileCount}<br/>
            </>}
            {t("Player shots ")}{world.playerBullets}<br/>
            {t("Boss shots ")}{world.bossBullets}<br/>
            {t("Total ")}{world.playerBullets + world.bossBullets + world.arrowCount + world.turnstileCount + (kirillState?.count ?? 0) + (world.mentor?.count ?? 0) + (world.mentor?.planes.count ?? 0) + (world.vlad?.keys.count ?? 0) + (world.vlad?.combines.count ?? 0) + (world.vlad?.kisses.count ?? 0)} / 10,000<br/>
            {t("In ")}{(metrics.inRate / 1024).toFixed(1)} {t("KiB/s")}<br/>
            {t("Out ")}{(metrics.outRate / 1024).toFixed(1)} {t("KiB/s ")}</div>
        )}

        {!ended && (
          <div className="match-bottom">
            {!waiting && <div className="player-vitals">
              <div className="your-hp"><HealthHearts hp={me?.hp ?? personal.playerHp} maxHp={personal.playerHp}/></div>
              <div className="stamina-status">
                <span>{t("Stamina ")}<strong>{staminaLabel}</strong></span>
                <div className="stamina-bar" role="progressbar" aria-label={t("Stamina")} aria-valuemin={0} aria-valuemax={personal.playerStamina} aria-valuenow={stamina} aria-valuetext={staminaLabel}>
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
              <h1>{room.state === 'VICTORY' ? t("Victory") : t("Defeat")}</h1>
              {room.mode === 'BOSS' ? <p>{t("Boss battle: ")}<strong>{room.encounter === 'VLAD' ? t("Vlad Levchik") : room.encounter === 'MENTOR' ? t("IT Mentor") : kirill ? t("Kirill") : t("Timur & Bruno")}</strong></p> : <p>{t("Waves reached: ")}<strong>{room.wave}</strong></p>}
              <p>{t("Duration: ")}{time}</p>
              <MatchResults results={room.matchResults} localId={id}/>
              <ClassPicker/>
              <details><summary>{t("Game settings ")}{canEditSettings && t("· Edit for next match")}</summary><GameSettings/></details>
              <div className="result-actions">
                <button className="secondary" disabled={room.host !== id} onClick={() => send({ type: 'lobby' })}>{t("Back to lobby")}</button>
                <button className="primary" disabled={room.host !== id} onClick={() => send({ type: 'start' })}>{t("Play again ")}<span>↻</span></button>
              </div>
              <div className="result-music"><AudioVolumes {...audio}/></div>
              {room.host !== id && <small>{t("Waiting for the host")}</small>}
              <button className="text-button result-leave" onClick={() => disconnect()}>{t("Leave room")}</button>
            </section>
          </div>
        )}
      </div>
    </main>
  );
}
function App() {
  useLanguage();
  useEffect(() => { void loadAuth(); }, []);
  const auth = useAuth();
  useEffect(mountGameSounds, []);
  const { room: classic, error, connected, ping } = useGame();
  const defense = useDefense(s => s.room);
  const room = classic ?? defense;
  const [volume, onVolumeChange] = useState(() => loadVolume(MUSIC_VOLUME_KEY, DEFAULT_MUSIC_VOLUME));
  const [soundVolume, onSoundVolumeChange] = useState(() => loadVolume(SOUND_VOLUME_KEY, DEFAULT_SOUND_VOLUME));
  useEffect(() => { saveVolume(MUSIC_VOLUME_KEY, volume); }, [volume]);
  useEffect(() => { setSoundVolume(soundVolume); saveVolume(SOUND_VOLUME_KEY, soundVolume); }, [soundVolume]);
  useBackgroundMusic(connected && room?.state === 'PLAYING' ? room.music : null, volume);
  const musicVolume = <AudioVolume label="Music" volume={volume} onVolumeChange={onVolumeChange} compact={defense?.state === 'PLAYING'}/>;
  const audio = { volume, onVolumeChange, soundVolume, onSoundVolumeChange };
  const inMatch = room !== null && room.state !== 'LOBBY';
  return <div className={`app${inMatch ? ' app--match' : ''}`}>{!inMatch && <header>
    <a className="brand" href="/" aria-label={t("Last Fly Standing")}>
      <img className="brand-mark" src="/assets/last-fly-mark.svg" alt=""/>
      <span>LAST FLY<span>STANDING</span></span>
    </a>
    <div className="header-right"><LanguageSwitch/>{connected && <span className="connection"><i className="online"/>{ping} {t("ms · Connected")}</span>}{room && <button className="text-button" onClick={() => disconnect()}>{t("Leave room")}</button>}{auth.user && <button className="text-button" onClick={() => { void logout().then(() => disconnect()).catch(error => useAuth.setState({ error: error.message })); }}>{t("Sign out")}</button>}</div>
  </header>}
    {auth.error && <div className="error" role="alert"><span>{errorText(auth.error)}</span><button aria-label={t("Dismiss error")} onClick={() => useAuth.setState({ error: '' })}>×</button></div>}
    {error && <div className="error" role="alert"><span>{errorText(error)}</span><button aria-label={t("Dismiss error")} onClick={() => useGame.setState({ error: '' })}>×</button></div>}
    <AchievementToast/>
    {defense ? defense.state === 'LOBBY'
      ? <DefenseLobby room={defense} invite={<Invite code={defense.code}/>} musicVolume={musicVolume}/>
      : <DefenseMatch key={defense.epoch} room={defense} Confirmation={SurrenderConfirmation} musicVolume={musicVolume}/>
      : !classic ? <Entry/> : classic.state === 'LOBBY' ? <Lobby {...audio}/> : <Match {...audio}/>}
    {room && !connected && <div className="results-backdrop disconnected"><section className="panel">
      <h2>{t("Connection lost")}</h2>
      <p>{error ? errorText(error) : t('Your connection to the room has closed.')}</p>
      {defense && <button className="primary" onClick={() => {
        disconnect(false);
        void connect(defense.code);
      }}>{t('Reconnect')}</button>}
      <button className={defense ? 'text-button' : 'primary'} onClick={() => disconnect()}>{t("Back to start")}</button>
    </section></div>}
    </div>;
}
createRoot(document.getElementById('root')!).render(<App/>);
