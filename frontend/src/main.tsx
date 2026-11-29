import { useEffect, useState } from 'react';
import { createRoot } from 'react-dom/client';
import { Arena } from './Arena';
import { FlyArt } from './Art';
import { connect, disconnect, metrics, send, useGame, world, type Settings } from './store';
import './style.css';

const fields: { key: keyof Settings; label: string; unit: string; min: number; max: number; step?: number }[] = [
  { key: 'playerHp', label: 'Max health', unit: 'HP', min: 1, max: 1000000 },
  { key: 'playerDamage', label: 'Projectile damage', unit: 'HP', min: 1, max: 100000 },
  { key: 'playerRate', label: 'Attack speed', unit: '/ sec', min: 1, max: 100 },
  { key: 'playerSpeed', label: 'Movement speed', unit: 'u / sec', min: 1, max: 1000 },
  { key: 'playerBulletSpeed', label: 'Projectile speed', unit: 'u / sec', min: 1, max: 3000 },
  { key: 'bossHp', label: 'Max health', unit: 'HP', min: 1, max: 10000000 },
  { key: 'bossSpeed', label: 'Movement speed', unit: 'u / sec', min: 0, max: 500 },
  { key: 'tongueDamage', label: 'Tongue damage', unit: 'HP', min: 1, max: 100000 },
  { key: 'tongueCooldown', label: 'Tongue cooldown', unit: 'sec', min: 0, max: 60, step: .1 },
  { key: 'tongueExtendDuration', label: 'Lunge duration', unit: 'sec', min: .05, max: 2, step: .01 },
  { key: 'tongueChaseMultiplier', label: 'Chase speed', unit: '× fly', min: .1, max: 5, step: .1 },
];
function GameSettings() {
  const room = useGame(s => s.room)!, id = useGame(s => s.id);
  const [draft, setDraft] = useState(room.settings);
  useEffect(() => setDraft(room.settings), [room.settings]);
  function commit(key: keyof Settings, value: string) {
    const field = fields.find(f => f.key === key)!, n = Number(value);
    if (!value || !Number.isFinite(n) || n < field.min || n > field.max) {
      useGame.setState({ error: `${field.label} must be between ${field.min} and ${field.max}.` }); setDraft(room.settings); return;
    }
    if (n !== room.settings[key]) send({ type: 'settings', settings: { ...room.settings, [key]: n } });
  }
  return <div className="settings-grid">{['player', 'boss'].map((group, i) => <section className="settings-column" key={group}>
    <div className="section-label"><span className={`tiny-icon ${group}`}>{i ? '◆' : '✦'}</span>{i ? 'Timur' : 'Your squad'}</div>
    {fields.filter(f => i ? !f.key.startsWith('player') : f.key.startsWith('player')).map(f => <label className="setting" key={f.key}>
      <span>{f.label}</span><span className="number-wrap"><input type="number" aria-label={`${group} ${f.label}`} value={draft[f.key]} min={f.min} max={f.max} step={f.step ?? 1} disabled={id !== room.host || room.state === 'PLAYING'} onChange={e => setDraft({ ...draft, [f.key]: e.target.value === '' ? '' as unknown as number : Number(e.target.value) })} onBlur={e => commit(f.key, e.target.value)} onKeyDown={e => { if (e.key === 'Enter') e.currentTarget.blur(); }}/><small>{f.unit}</small></span>
    </label>)}
  </section>)}</div>;
}
function Controls({ compact = false }: { compact?: boolean }) {
  return <div className={`controls ${compact ? 'compact' : ''}`}><span><kbd>W</kbd><kbd>A</kbd><kbd>S</kbd><kbd>D</kbd> Move</span><span><b className="mouse-icon">↖</b> Aim</span><span><b className="mouse-icon">◧</b> Hold to shoot</span>{!compact && <span><kbd>F3</kbd> Diagnostics</span>}</div>;
}
function Entry() {
  const code = new URLSearchParams(location.search).get('room')?.toUpperCase();
  const [name, setName] = useState(localStorage.getItem('fly-name') ?? '');
  const connecting = useGame(s => s.connecting);
  function enter(e: React.FormEvent) { e.preventDefault(); if (name.trim().length < 2 || name.trim().length > 20) return; localStorage.setItem('fly-name', name.trim()); connect(name.trim(), code); }
  return <main className="entry"><section className="entry-content"><div className="eyebrow"><span/> REAL-TIME CO-OP BULLET HELL</div><h1>Small wings.<br/>Big <em>problem.</em></h1><p className="intro">One very angry boss. Up to eight very brave flies.<br/>Get your squad together. Try to stay airborne.</p>
    <form onSubmit={enter} className="entry-form"><label htmlFor="nickname">WHAT SHOULD WE CALL YOU?</label><div className="entry-input"><span>✦</span><input id="nickname" autoComplete="nickname" placeholder="Your fly name" minLength={2} maxLength={20} required value={name} onChange={e => setName(e.target.value)}/><small>{name.length}/20</small></div><button className="primary large" disabled={connecting || name.trim().length < 2}>{connecting ? 'Connecting…' : code ? `Join room ${code}` : 'Create a room'}<span>＋</span></button></form>
    <div className="entry-note"><span className="lock">▣</span> Private rooms. No account. Just wings.</div>
  </section><section className="encounter-art" aria-label="A squad of flies faces Timur"><div className="orbit orbit-one"/><div className="orbit orbit-two"/><div className="crosshair">＋</div><div className="boss-tag"><span className="red-dot"/> THE PROBLEM</div><img className="hero-boss hero-timur" src="/assets/timur/character_idle.svg" alt="Timur"/><FlyArt className="hero-fly fly-one"/><FlyArt className="hero-fly fly-two"/><FlyArt className="hero-fly fly-three"/>{Array.from({ length: 12 }, (_, i) => <i key={i} className={`art-bullet bullet-${i}`} style={{ left: `${25 + i % 4 * 17}%`, top: `${20 + Math.floor(i / 4) * 27}%`, transform: `rotate(${i * 33}deg)` }}/>) }<div className="you-tag">YOU, PROBABLY.</div><span className="arena-caption">1920 × 1080 · ONE SHARED ARENA</span></section>
    <div className="entry-bottom"><div><strong>Better together.</strong><span>1–8 players · Play solo or invite your friends</span></div><Controls/></div>
  </main>;
}
function Lobby() {
  const { room, id } = useGame(); const [copied, setCopied] = useState(false);
  if (!room) return null;
  const host = room.host === id;
  async function copy() {
    try { await navigator.clipboard.writeText(`${location.origin}/?room=${room!.code}`); setCopied(true); setTimeout(() => setCopied(false), 2000); }
    catch { useGame.setState({ error: 'Clipboard unavailable. Select and copy the invite link below.' }); }
  }
  return <main className="lobby"><div className="page-heading"><div className="eyebrow">THE CALM BEFORE THE SWARM</div><h1>Gather your squad<span>.</span></h1><p>Invite a few friends. Fine-tune the chaos. Take flight.</p></div><div className="lobby-layout"><aside className="room-panel panel"><div className="panel-heading"><h2>The flight crew</h2><span className="count">{room.players.length} / 8</span></div><div className="players-list">{Array.from({ length: 8 }, (_, i) => { const p = room.players[i]; return <div className={`player-row ${!p ? 'empty' : ''}`} key={p?.id ?? `empty-${i}`}><div className={`player-avatar color-${i}`}>{p ? '✦' : '＋'}</div><span>{p ? <>{p.name}{p.id === id && <small> (you)</small>}</> : 'Waiting for a fly…'}</span>{p?.id === room.host && <b className="host-badge">HOST</b>}</div>; })}</div><div className="invite-section"><label>ROOM CODE</label><div className="room-code">{room.code}<span>PRIVATE</span></div><label htmlFor="invite">INVITE LINK</label><input id="invite" className="invite-link" readOnly value={`${location.origin}/?room=${room.code}`} onFocus={e => e.currentTarget.select()}/><button className="secondary" onClick={copy}>{copied ? '✓ Link copied' : '▣ Copy invite link'}</button></div></aside>
      <section className="setup-panel panel"><div className="panel-heading"><div><h2>Set the stakes</h2><p>Same rules for every fly. Make it your kind of chaos.</p></div><span className="badge">{host ? 'HOST CONTROLS' : 'VIEW ONLY'}</span></div><GameSettings/><div className="start-section"><div><strong>{host ? 'All wings accounted for?' : 'Waiting for the host'}</strong><p>{host ? 'You can take on the boss solo, too.' : 'The host will start the match when everyone is ready.'}</p></div><button className="primary" disabled={!host} onClick={() => send({ type: 'start' })}>Take flight <span>✦</span></button></div></section></div><div className="lobby-footer"><Controls/><button className="text-button" onClick={() => disconnect()}>Leave room</button></div></main>;
}
function Match() {
  const { room, id, revision, debug, ping } = useGame(); void revision;
  if (!room) return null;
  const me = world.actors.find(p => p.id === id), alive = world.actors.filter(p => p.hp > 0).length;
  const ended = room.state === 'VICTORY' || room.state === 'DEFEAT';
  const time = `${Math.floor(world.elapsed / 60).toString().padStart(2, '0')}:${Math.floor(world.elapsed % 60).toString().padStart(2, '0')}`;
  return (
    <main className="match">
      <div className="arena-frame">
        <Arena/>

        <div className="match-top">
          <section className="boss-status" aria-label="Boss health">
            <div className="boss-heading">
              <div className="boss-label"><strong>TIMUR</strong></div>
              <strong className="boss-health-value">
                {Math.ceil(world.bossHp).toLocaleString()} <small>/ {room.settings.bossHp.toLocaleString()}</small>
              </strong>
            </div>
            <div className="boss-bar" role="progressbar" aria-label="Boss health" aria-valuemin={0} aria-valuemax={room.settings.bossHp} aria-valuenow={world.bossHp}>
              <i style={{ width: `${world.bossHp / room.settings.bossHp * 100}%` }}/>
            </div>
          </section>
        </div>

        {me?.hp === 0 && !ended && <div className="spectating">Your wings are resting. Spectating your squad.</div>}
        {debug && (
          <div className="debug-overlay">
            FPS {metrics.fps} · Frame {metrics.frameMs.toFixed(2)} ms<br/>
            Ping {ping} ms · Server 60 Hz<br/>
            Tick {world.tickMs.toFixed(3)} ms<br/>
            Tongue {['idle', 'warning', 'extending', 'chasing', 'retracting'][world.tongue.phase]} · {world.tongue.time.toFixed(2)} s<br/>
            Player shots {world.playerBullets}<br/>
            Boss shots {world.bossBullets}<br/>
            Total {world.playerBullets + world.bossBullets} / 10,000<br/>
            In {(metrics.inRate / 1024).toFixed(1)} KiB/s<br/>
            Out {(metrics.outRate / 1024).toFixed(1)} KiB/s
          </div>
        )}

        <div className="match-bottom">
          <div className="your-hp">
            <span className="tiny-icon player">✦</span>
            <div>
              <span>YOUR HEALTH</span>
              <strong>{Math.ceil(me?.hp ?? room.settings.playerHp)} <small>/ {room.settings.playerHp} HP</small></strong>
            </div>
            <div className="own-bar"><i style={{ width: `${(me?.hp ?? room.settings.playerHp) / room.settings.playerHp * 100}%` }}/></div>
          </div>
          <span className="alive-count">{alive} / {room.players.length} airborne</span>
          <Controls compact/>
          <div className="match-actions">
            <button className="text-button" aria-label="Toggle diagnostics (F3)" aria-pressed={debug} onClick={() => useGame.setState({ debug: !debug })}>F3</button>
            <button className="text-button" onClick={() => disconnect()}>Leave room</button>
          </div>
        </div>

        {ended && (
          <div className="results-backdrop">
            <section className="results panel">
              <span className="eyebrow">{room.state === 'VICTORY' ? 'THE SWARM PREVAILS' : 'A MOMENT OF SILENCE'}</span>
              <h1>{room.state === 'VICTORY' ? 'Victory.' : 'Defeat.'}</h1>
              <p>{room.state === 'VICTORY' ? 'Small wings. A very big win.' : 'Timur wins this round. One more flight?'} · {time}</p>
              <details><summary>Game settings {room.host === id && '· Edit for next round'}</summary><GameSettings/></details>
              <div className="result-actions">
                <button className="secondary" disabled={room.host !== id} onClick={() => send({ type: 'lobby' })}>Back to lobby</button>
                <button className="primary" disabled={room.host !== id} onClick={() => send({ type: 'start' })}>Fly again <span>↻</span></button>
              </div>
              {room.host !== id && <small>Waiting for the host to choose the next flight.</small>}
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
  const inMatch = room !== null && room.state !== 'LOBBY';
  return <div className={`app${inMatch ? ' app--match' : ''}`}>{!inMatch && <header><a className="brand" href="/"><span className="brand-mark">✦</span><span>LAST FLY<span>STANDING</span></span></a><div className="header-right"><span className="edition">CO-OP BULLET HELL</span><span className="connection"><i className={connected ? 'online' : ''}/>{connected ? `${ping} ms · Connected` : 'Ready for takeoff'}</span>{room && <button className="text-button" onClick={() => disconnect()}>Leave room</button>}</div></header>}
    {error && <div className="error" role="alert"><span>{error}</span><button aria-label="Dismiss error" onClick={() => useGame.setState({ error: '' })}>×</button></div>}
    {!room ? <Entry/> : room.state === 'LOBBY' ? <Lobby/> : <Match/>}
    {room && !connected && <div className="results-backdrop disconnected"><section className="panel"><h2>Connection lost</h2><p>{error || 'Your connection to the room has closed.'}</p><button className="primary" onClick={() => disconnect()}>Back to start</button></section></div>}
    {!inMatch && <footer><span>LAST FLY STANDING <b> / </b> THE ODDS ARE SMALL. SO ARE YOU.</span><span>Built for the swarm. <i>✦</i></span></footer>}</div>;
}
createRoot(document.getElementById('root')!).render(<App/>);
