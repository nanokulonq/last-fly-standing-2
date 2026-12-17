import { useEffect, useRef, useState, type ComponentType, type ReactNode } from 'react';
import { t } from './i18n.mjs';
import { disconnect, send, useGame } from './store';
import { type DefenseRoom, type Tower, useDefense } from './defense';
import { mountDefense } from './DefenseArena';
import { loadDefenseArt } from './DefenseArt';
import { ClassPortrait, classNames, kits } from './Classes';
import { classDefinitions } from './classDefinitions.mjs';
import './defense.css';

function FlyPicker({ skin }: { skin: number }) {
  return <section className="td-skins">
    <div><h2>{t('Choose a fly')}</h2><strong>{t(kits[classNames[skin]].name)}</strong></div>
    <div role="group" aria-label={t('Choose a fly')}>
      {classDefinitions.map(({ id }) => {
        const kind = classNames[id], name = t(kits[kind].name);
        return <button key={id} type="button" aria-pressed={skin === id} aria-label={name} title={name}
          onClick={() => { if (skin !== id) send({ type: 'skin', skin: id }); }}>
          <ClassPortrait kind={kind}/>
        </button>;
      })}
    </div>
    <small>{t('Appearance only. All flies play the same.')}</small>
  </section>;
}

export function DefenseLobby({ room, invite }: { room: DefenseRoom; invite: ReactNode }) {
  const id = useGame(s => s.id);
  const host = id === room.host;
  useEffect(() => { void loadDefenseArt().catch(() => {}); }, []);
  return <main className="lobby">
    <div className="page-heading lobby-heading"><h1>Tower Defense</h1></div>
    <div className="lobby-layout">
      <aside className="room-panel panel td-invite">
        <div className="panel-heading"><h2>{t('Players')}</h2><span className="count">{room.players.length} / {room.areas.length * room.rules.teamSize}</span></div>
        {invite}
        <FlyPicker skin={room.players.find(p => p.id === id)!.skin}/>
      </aside>
      <section className="setup-panel panel td-setup">
        <div className="td-team-heading">
          <h2>{t('Choose a team')}</h2>
          <button className="secondary" disabled={!host} onClick={() => send({ type: 'shuffle' })}
            title={host ? t('Shuffle players into pairs') : t('Only the host can do that.')}>
            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
              <path d="M3 6h2c5 0 9 12 14 12h2m-3-3 3 3-3 3M3 18h2c2 0 3-2 5-4m4-5c2-2 3-3 5-3h2m-3-3 3 3-3 3"/>
            </svg>
            {t('Shuffle')}
          </button>
        </div>
        <p>{t('Defend the central exit against waves from both doors. Each player has their own gold. You can start solo.')}</p>
        <div className="td-teams">
          {room.areas.map((_, team) => {
            const members = room.players.filter(p => p.team === team);
            const mine = members.some(p => p.id === id);
            return <button key={team} aria-pressed={mine} disabled={mine || members.length >= room.rules.teamSize}
              onClick={() => send({ type: 'team', team })}>
              <strong>{t`Team ${team + 1}`}</strong>
              {Array.from({ length: room.rules.teamSize }, (_, i) => {
                const p = members[i];
                return <span key={i}>{p ? <><ClassPortrait kind={classNames[p.skin]}/><b>{p.name}</b>{p.id === id && t('(you)')}{p.id === room.host && <small>{t('HOST')}</small>}</> : <>＋ {t('Empty slot')}</>}</span>;
              })}
            </button>;
          })}
        </div>
        <div className="start-section"><div><strong>{host ? t('Squad ready?') : t('Waiting for the host')}</strong>
          <p>{t('Right-click to move or hold to follow the cursor · Q and click to build · Middle-drag to pan · Scroll to zoom')}</p></div>
          <button className="primary" disabled={!host} onClick={() => send({ type: 'start' })}>{t('Start match ')} ▶</button>
        </div>
      </section>
    </div>
  </main>;
}

type Confirmation = ComponentType<{ onCancel: () => void; onConfirm: () => void }>;

export function DefenseMatch({ room, Confirmation }: { room: DefenseRoom; Confirmation: Confirmation }) {
  const id = useGame(s => s.id);
  const connected = useGame(s => s.connected);
  const countdown = useDefense(s => s.countdown);
  const [selected, select] = useState<Tower | null>(null);
  const [confirm, setConfirm] = useState(false);
  const host = room.host === id, ended = room.state !== 'PLAYING';
  const me = room.players.find(p => p.id === id)!;
  const area = room.areas[me.team];
  const active = area?.hp > 0;
  const canvas = useRef<HTMLDivElement>(null);
  const controls = useRef({ blocked: false, selected, focus: -1 });
  controls.current.blocked = confirm || ended || !connected;
  controls.current.selected = active ? selected : null;
  useEffect(() => {
    if (!active || confirm || ended) select(null);
    if (!host || ended) setConfirm(false);
  }, [active, confirm, ended, host]);
  useEffect(() => mountDefense(canvas.current!, id, controls.current, select), [id]);

  return <main className="match td-match" onContextMenu={e => e.preventDefault()}>
    <div ref={canvas} className="td-canvas" aria-label={t('Tower Defense map')}/>
    {!ended && <><div className="td-top">
      <div className="td-info">
        <strong>{countdown ? t`Wave ${room.wave + 1} in ${countdown}s` : t`Wave ${room.wave}`}</strong>
        {area && <span>{t`Team ${me.team + 1}`} · ♥ {area.hp}/{room.rules.goalHp}</span>}
        {active && <b>{t`${me.gold} gold`}</b>}
      </div>
      {host && <button className="surrender-button" onClick={() => setConfirm(true)}>{t('Surrender')}</button>}
    </div>
    <div className="td-bottom">
      <nav className="td-map" aria-label={t('Team areas')}>
        {room.areas.map((a, i) => <button key={i} className={i === me.team ? 'mine' : ''} data-alive={a.hp > 0}
          title={t`Team ${i + 1} · ${a.hp} HP`} onClick={() => { controls.current.focus = i; }}>
          {i + 1}<span style={{ width: `${100 * a.hp / room.rules.goalHp}%` }}/>
        </button>)}
      </nav>
      {active ? <div className="td-tools">
        {room.rules.towers.map((tower, i) => <button key={tower.id} aria-pressed={selected?.id === tower.id}
          disabled={me.gold < tower.cost} onClick={() => select(selected?.id === tower.id ? null : tower)}>
          {i === 0 && <kbd>Q</kbd>} {t(tower.label)} <b>{tower.cost}</b>
        </button>)}
        <small>{selected ? t('Click a free cell · Esc or right-click to cancel') : t('Click or hold RMB to move · Middle-drag to pan · Scroll to zoom')}</small>
      </div> : <strong className="td-watch">{area ? t('Goal destroyed · Spectating') : t('Spectating · You’ll play next match')}</strong>}
    </div></>}
    {confirm && host && !ended && <Confirmation onCancel={() => setConfirm(false)} onConfirm={() => {
      setConfirm(false); send({ type: 'surrender' });
    }}/>}
    {ended && <div className="results-backdrop"><section className="panel td-end">
      <h2>{t('Defeat')}</h2><p>Tower Defense · {t`Wave ${room.wave}`}</p>
      <FlyPicker skin={me.skin}/>
      {host ? <div className="result-actions">
        <button className="secondary" onClick={() => send({ type: 'lobby' })}>{t('Back to lobby')}</button>
        <button className="primary" onClick={() => send({ type: 'start' })}>{t('Play again ')} ↻</button>
      </div> : <p>{t('Waiting for the host')}</p>}
      <button className="text-button" onClick={() => disconnect()}>{t('Leave room')}</button>
    </section></div>}
  </main>;
}
