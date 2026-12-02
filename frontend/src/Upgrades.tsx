import { useEffect, useRef, useState } from 'react';
import { disconnect, send, useGame } from './store';

const format = (n: number) => Number(n.toFixed(2)).toLocaleString('en-US', { maximumFractionDigits: 2 });
export function UpgradeChoices({ onSurrender }: { onSurrender: () => void }) {
  const { room, id, connected, error } = useGame();
  const dialog = useRef<HTMLDialogElement>(null);
  const [pending, setPending] = useState<string[]>([]);
  useEffect(() => {
    const element = dialog.current!; element.showModal();
    return () => element.close();
  }, []);
  useEffect(() => setPending([]), [room, error]);
  if (!room) return null;
  const me = room.players.find(p => p.id === id), progress = me?.upgrades;
  const participants = room.players.filter(p => p.inRound);
  const ready = participants.filter(p => p.upgrades?.ready).length;
  return <dialog ref={dialog} className="upgrade-dialog" aria-labelledby="upgrade-title" onCancel={event => event.preventDefault()}>
    <header className="upgrade-heading"><div><small>WAVE {room.wave} CLEARED</small><h1 id="upgrade-title">Choose your upgrades</h1></div><strong role="status">{ready} / {participants.length} ready</strong></header>
    <p>Pick one card in each category. Bonuses stack and last for this attempt, through death and revival.</p>
    <p className="upgrade-note">Values include permanent bonuses, before temporary buffs and passive stacks. Percentage increases add to the base; cost and cooldown reductions multiply.</p>
    {me?.inRound && progress ? (['common', 'rare'] as const).map(category => {
      const cards = progress[category], picked = progress[category === 'common' ? 'commonPick' : 'rarePick'];
      if (!cards.length) return null;
      return <section className={`upgrade-category upgrade-category--${category}`} key={category} aria-label={`${category} upgrades`}>
        <h2>{category === 'common' ? 'Common' : 'Rare · Class upgrades'}<span>{picked ? 'Selected' : `Choose 1 of ${cards.length}`}</span></h2>
        <div className="upgrade-cards">{cards.map(card => <button key={card.id} type="button"
          className={`upgrade-card${picked === card.id ? ' upgrade-card--selected' : ''}`}
          disabled={!connected || !!picked || pending.includes(category)} aria-pressed={picked === card.id}
          onClick={() => {
            setPending(value => [...value, category]);
            send({ type: 'upgrade', epoch: room.epoch, wave: room.wave, card: card.id });
          }}>
          <span className="upgrade-rarity">{card.rarity} <span>{card.stacks > 0 ? `×${card.stacks} owned` : 'New'}</span></span>
          <h3>{card.title}</h3><p>{card.description}</p>
          <dl><div><dt>Current</dt><dd>{format(card.current)} <small>{card.unit}</small></dd></div>
            {!picked && <div><dt>After pick</dt><dd>{format(card.next)} <small>{card.unit}</small></dd></div>}</dl>
          <strong className="upgrade-select">{picked === card.id ? '✓ Selected' : picked ? '—' : 'Select upgrade'}</strong>
        </button>)}</div>
      </section>;
    }) : <p className="upgrade-waiting">Spectating · Your squad is choosing upgrades.</p>}
    <footer><p role="status">{progress?.ready || !me?.inRound ? 'Waiting for the squad…' : 'The match is paused until everyone has chosen.'}</p>
      <div className="upgrade-roster">{participants.map(p => <span key={p.id} className={p.upgrades?.ready ? 'is-ready' : ''}>{p.upgrades?.ready ? '✓' : '…'} {p.name}</span>)}</div>
      {error && <p role="alert">{error}</p>}
      <div className="upgrade-actions">{room.host === id && <button type="button" className="text-button" onClick={onSurrender}>Surrender</button>}
        <button type="button" className="text-button" onClick={() => disconnect()}>Leave room</button></div>
    </footer>
  </dialog>;
}
