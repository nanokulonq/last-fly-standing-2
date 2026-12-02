import { useEffect, useRef, useState } from 'react';
import { disconnect, send, useGame } from './store';

const format = (n: number) => Number(n.toFixed(2)).toLocaleString('en-US', { maximumFractionDigits: 2 });
export function UpgradeChoices({ onSurrender }: { onSurrender: () => void }) {
  const { room, id, connected, error } = useGame();
  const dialog = useRef<HTMLDialogElement>(null);
  const heading = useRef<HTMLHeadingElement>(null);
  const [pending, setPending] = useState<string[]>([]);
  useEffect(() => {
    const element = dialog.current!; element.showModal();
    heading.current?.focus({ preventScroll: true });
    return () => element.close();
  }, []);
  useEffect(() => setPending([]), [room, error]);
  if (!room) return null;
  const me = room.players.find(p => p.id === id), progress = me?.upgrades;
  const participants = room.players.filter(p => p.inRound);
  const ready = participants.filter(p => p.upgrades?.ready).length;
  return <dialog ref={dialog} className="upgrade-overlay" aria-labelledby="upgrade-title" aria-describedby="upgrade-instructions" onCancel={event => event.preventDefault()}>
    <div className="upgrade-content">
    <header className="upgrade-heading"><div><small>WAVE {room.wave} CLEARED</small><h1 ref={heading} tabIndex={-1} id="upgrade-title">Choose your upgrades</h1><p id="upgrade-instructions">One card per row · Bonuses last for this attempt</p></div><strong role="status">{ready} / {participants.length} ready</strong></header>
    <div className="upgrade-rows">
    {me?.inRound && progress ? (['common', 'rare'] as const).map(category => {
      const cards = progress[category], picked = progress[category === 'common' ? 'commonPick' : 'rarePick'];
      if (!cards.length) return null;
      return <section className={`upgrade-category upgrade-category--${category}`} key={category} aria-label={`${category} upgrades`}>
        <h2>{category === 'common' ? 'Common' : 'Rare'}<span>{picked ? '✓ Selected' : `Choose 1 of ${cards.length}`}</span>{category === 'rare' && <small>Class upgrades</small>}</h2>
        <div className="upgrade-cards">{cards.map(card => <button key={card.id} type="button"
          className={`upgrade-card${picked === card.id ? ' upgrade-card--selected' : ''}`}
          disabled={!connected || !!picked || pending.includes(category)} aria-pressed={picked === card.id}
          onClick={() => {
            setPending(value => [...value, category]);
            send({ type: 'upgrade', epoch: room.epoch, wave: room.wave, card: card.id });
          }}>
          <div className="upgrade-card-heading"><h3>{card.title}</h3><span className="upgrade-owned">{card.stacks > 0 ? `×${card.stacks} owned` : 'New'}</span></div>
          <p>{card.description}</p>
          <div className="upgrade-values"><span aria-label={`Current: ${format(card.current)} ${card.unit}`}>{format(card.current)}</span>
            {!picked && <><span className="upgrade-value-arrow" aria-hidden="true">→</span><strong aria-label={`After pick: ${format(card.next)} ${card.unit}`}>{format(card.next)}</strong></>}
            <small>{card.unit}</small>{picked === card.id && <span className="upgrade-selected">✓ Selected</span>}</div>
        </button>)}</div>
      </section>;
    }) : <p className="upgrade-waiting">Spectating · Your squad is choosing upgrades.</p>}
    </div>
    <footer className="upgrade-footer"><div><p role="status">{progress?.ready || !me?.inRound ? 'Waiting for the squad…' : 'The next wave starts when everyone is ready.'}</p>
      <div className="upgrade-roster">{participants.map(p => <span key={p.id} className={p.upgrades?.ready ? 'is-ready' : ''}>{p.upgrades?.ready ? '✓' : '…'} {p.name}</span>)}</div>
      </div>
      <div className="upgrade-actions">{room.host === id && <button type="button" className="text-button" onClick={onSurrender}>Surrender</button>}
        <button type="button" className="text-button" onClick={() => disconnect()}>Leave room</button></div>
    </footer>
    {error && <p className="upgrade-error" role="alert">{error}</p>}
    <details className="upgrade-help"><summary>How bonuses stack</summary><p>Bonuses survive death and revival. Values include permanent bonuses, before temporary buffs and passive stacks. Percentage increases add to the base; cost and cooldown reductions multiply.</p></details>
    </div>
  </dialog>;
}
