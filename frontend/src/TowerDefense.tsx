import { useEffect, useRef, useState, type ComponentType, type ReactNode } from 'react';
import { t } from './i18n.mjs';
import { disconnect, send, useGame } from './store';
import { categories, elements, enemyElements, flies, goldAmount, type Choice, type DefenseRoom, type Element, type FlyClass, useDefense } from './defense';
import { mountDefense } from './DefenseArena';
import { loadDefenseArt } from './DefenseArt';
import { FlyPortrait } from './Classes';
import './defense.css';

function badgeColor(element: keyof typeof enemyElements) {
  return '#' + enemyElements[element].color.toString(16);
}

function Emblem({ element }: { element: Element }) {
  return <svg viewBox="0 0 24 24" width="21" height="21" aria-hidden="true">
    <path d={elements[element].path} fill={badgeColor(element)}/>
  </svg>;
}

function ClassPicker({ flyClass }: { flyClass: FlyClass }) {
  const current = flies[flyClass];
  return <section className="td-skins">
    <div><h2>{t('Choose your class')}</h2><strong style={{ color: badgeColor(current.element) }}>{t(current.name)} · {t(elements[current.element].name)}</strong></div>
    <div role="group" aria-label={t('Choose your class')}>
      {(Object.keys(flies) as FlyClass[]).map(id => {
        const { name, skin, element } = flies[id];
        return <button key={id} type="button" aria-pressed={flyClass === id} aria-label={t(name)} title={t(name)}
          style={{ color: badgeColor(element) }}
          onClick={() => { if (flyClass !== id) send({ type: 'class', class: id }); }}>
          <FlyPortrait name={skin}/><Emblem element={element}/>
        </button>;
      })}
    </div>
    <small>{t('All classes can build every tower. The tower determines the damage type.')}</small>
  </section>;
}

type DefenseProps = { room: DefenseRoom; musicVolume: ReactNode };

export function DefenseLobby({ room, invite, musicVolume }: DefenseProps & { invite: ReactNode }) {
  const id = useGame(s => s.id);
  const host = id === room.host;
  useEffect(() => { void loadDefenseArt().catch(() => {}); }, []);
  return <main className="lobby">
    <div className="page-heading lobby-heading"><h1>Tower Defense</h1>{musicVolume}</div>
    <div className="lobby-layout">
      <aside className="room-panel panel td-invite">
        <div className="panel-heading"><h2>{t('Players')}</h2><span className="count">{room.players.length} / {room.areas.length * room.rules.teamSize}</span></div>
        {invite}
        <ClassPicker flyClass={room.players.find(p => p.id === id)!.flyClass}/>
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
                return <span key={i}>{p ? <><FlyPortrait name={flies[p.flyClass].skin}/><b>{p.name}</b>{p.id === id && t('(you)')}{p.id === room.host && <small>{t('HOST')}</small>}</> : <>＋ {t('Empty slot')}</>}</span>;
              })}
            </button>;
          })}
        </div>
        <div className="start-section"><div><strong>{host ? t('Squad ready?') : t('Waiting for the host')}</strong>
          <p>{t('Right-click to move or hold to follow the cursor · Q/W/E/R to choose towers · Middle-drag to pan · Scroll to zoom')}</p></div>
          <button className="primary" disabled={!host} onClick={() => send({ type: 'start' })}>{t('Start match ')} ▶</button>
        </div>
      </section>
    </div>
  </main>;
}

type Confirmation = ComponentType<{ onCancel: () => void; onConfirm: () => void }>;

function GoldMeter({ player, rules }: { player: DefenseRoom['players'][number]; rules: DefenseRoom['rules'] }) {
  const elapsed = useDefense(s => s.interestTick);
  const seconds = Math.ceil((rules.interestTicks - elapsed) / 60);
  return <div className="td-bank">
    <b><svg width="20" height="20" viewBox="0 0 20 20" aria-hidden="true">
      <circle cx="10" cy="10" r="9" fill="#e49a32" stroke="#ffe293" strokeWidth="1.5"/>
      <circle cx="10" cy="10" r="6.5" fill="#ffd266" stroke="#b87722"/>
      <path d="M10 5 13.5 10 10 15 6.5 10Z" fill="#aa691e"/>
    </svg>{t`${goldAmount(player.gold)} gold`}</b>
    <div className="td-interest">
      <div><span>{t('Interest')} {rules.interestPercent}%</span><b>+{goldAmount(player.interest)}</b><time>{t`${seconds}s`}</time></div>
      <progress aria-label={t('Interest')} max={rules.interestTicks} value={elapsed}/>
    </div>
  </div>;
}

export function DefenseMatch({ room, Confirmation, musicVolume }: DefenseProps & { Confirmation: Confirmation }) {
  const id = useGame(s => s.id);
  const connected = useGame(s => s.connected);
  const countdown = useDefense(s => s.countdown);
  const [choice, select] = useState<Choice>(null);
  const category = typeof choice === 'string' ? choice : null;
  const selected = typeof choice === 'object' ? choice : null;
  const { strongAgainst } = room.rules;
  const [confirm, setConfirm] = useState(false);
  const host = room.host === id, ended = room.state !== 'PLAYING';
  const me = room.players.find(p => p.id === id)!;
  const area = room.areas[me.team];
  const active = area?.hp > 0;
  const cleared = room.wave > 0 && room.spawnAt > 0;
  const canvas = useRef<HTMLDivElement>(null);
  const controls = useRef({ blocked: false, choice, focus: -1 });
  controls.current.blocked = confirm || ended || !connected;
  controls.current.choice = active ? choice : null;
  useEffect(() => {
    if (!active || confirm || ended) select(null);
    if (!host || ended) setConfirm(false);
  }, [active, confirm, ended, host]);
  useEffect(() => mountDefense(canvas.current!, id, controls.current, select), [id]);

  return <main className="match td-match" onContextMenu={e => e.preventDefault()}>
    <div ref={canvas} className="td-canvas" aria-label={t('Tower Defense map')}/>
    {!ended && <><div className="td-top">
      <div className="td-info">
        <div className="td-stat">
          <strong>{countdown ? t`Wave ${room.wave + 1} in ${countdown}s` : t`Wave ${room.wave}`}</strong>
          {area && <span className="td-life">♥ {area.hp}/{room.rules.goalHp}</span>}
        </div>
        {room.enemy && <span className="td-wave" style={{ color: badgeColor(room.enemy.element) }}>
          {room.enemy.element !== 'NONE' && <Emblem element={room.enemy.element}/>}
          {t(room.enemy.label)} · {t(enemyElements[room.enemy.element].name)}
        </span>}
        {active && <div className={'td-score' + (cleared ? ' cleared' : '')}>
          <div className="td-stat"><span>{t`Team ${me.team + 1}`} · {t('Kills')}</span><strong>{area.kills}/{room.waveSize}</strong></div>
          <div className="td-stat"><span>{cleared ? t`Wave ${room.wave} cleared` : t('Wave reward')}</span>
            <b>+{goldAmount(area.waveGold)}</b></div>
        </div>}
      </div>
      <div className="td-actions">
        {host && <button className="surrender-button" onClick={() => setConfirm(true)}>{t('Surrender')}</button>}
        {musicVolume}
      </div>
    </div>
    <div className="td-bottom">
      <nav className="td-map" aria-label={t('Team areas')}>
        {room.areas.map((a, i) => <button key={i} className={i === me.team ? 'mine' : ''} data-alive={a.hp > 0}
          title={t`Team ${i + 1} · ${a.hp} HP`} onClick={() => { controls.current.focus = i; }}>
          {i + 1}<span style={{ width: `${100 * a.hp / room.rules.goalHp}%` }}/>
        </button>)}
      </nav>
      {active ? <div className="td-tools">
        <GoldMeter player={me} rules={room.rules}/>
        {category && <div className="td-options">
          {room.rules.towers.filter(tower => tower.element === category).map(tower =>
            <button key={tower.id} disabled={me.gold < tower.cost} onClick={() => select(tower)}>
              <Emblem element={category}/>
              <span>{t(tower.label)}<small>{t`${tower.damage} damage · ${60 / tower.reloadTicks} attacks/s`}</small></span>
              <b>{t`${tower.cost} gold`}</b>
            </button>)}
          <small>×2 {t(elements[strongAgainst[category]].name)} · ×0.5 {t(elements[categories.find(e => strongAgainst[e] === category)!].name)}</small>
        </div>}
        <div className="td-categories">
          {categories.map(e => <button key={e} aria-pressed={(category ?? selected?.element) === e}
            style={{ color: badgeColor(e) }} onClick={() => select(category === e ? null : e)}>
            <kbd>{elements[e].key}</kbd><Emblem element={e}/><span>{t(elements[e].name)}</span>
          </button>)}
        </div>
        <small>{selected ? t('Click a free cell · Esc or right-click to cancel') : category ? t('Choose a tower · Esc or right-click to cancel') : t('Click or hold RMB to move · Middle-drag to pan · Scroll to zoom')}</small>
      </div> : <strong className="td-watch">{area ? t('Goal destroyed · Spectating') : t('Spectating · You’ll play next match')}</strong>}
    </div></>}
    {confirm && host && !ended && <Confirmation onCancel={() => setConfirm(false)} onConfirm={() => {
      setConfirm(false); send({ type: 'surrender' });
    }}/>}
    {ended && <div className="results-backdrop"><section className="panel td-end">
      <h2>{t('Defeat')}</h2><p>Tower Defense · {t`Wave ${room.wave}`}</p>
      <ClassPicker flyClass={me.flyClass}/>
      {host ? <div className="result-actions">
        <button className="secondary" onClick={() => send({ type: 'lobby' })}>{t('Back to lobby')}</button>
        <button className="primary" onClick={() => send({ type: 'start' })}>{t('Play again ')} ↻</button>
      </div> : <p>{t('Waiting for the host')}</p>}
      <div className="result-music">{musicVolume}</div>
      <button className="text-button" onClick={() => disconnect()}>{t('Leave room')}</button>
    </section></div>}
  </main>;
}
