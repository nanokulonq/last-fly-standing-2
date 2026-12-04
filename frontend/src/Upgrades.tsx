import { errorText, getLanguage, t } from './i18n.mjs';
import { useEffect, useRef, useState } from 'react';
import { disconnect, send, useGame } from './store';

const format = (n: number) => Number(n.toFixed(2)).toLocaleString(getLanguage() === 'ru' ? 'ru-RU' : 'en-US', { maximumFractionDigits: 2 });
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
    <header className="upgrade-heading"><div><small>{t("WAVE ")}{room.wave} {t("CLEARED")}</small><h1 ref={heading} tabIndex={-1} id="upgrade-title">{t("Choose your upgrades")}</h1><p id="upgrade-instructions">{t("One card per row · Bonuses last for this attempt")}</p></div><strong role="status">{ready} / {participants.length} {t("ready")}</strong></header>
    <div className="upgrade-rows">
    {me?.inRound && progress ? (['common', 'rare'] as const).map(category => {
      const cards = progress[category], picked = progress[category === 'common' ? 'commonPick' : 'rarePick'];
      if (!cards.length) return null;
      return <section className={`upgrade-category upgrade-category--${category}`} key={category} aria-label={t`${t(category === 'common' ? 'Common' : 'Rare')} upgrades`}>
        <h2>{category === 'common' ? t("Common") : t("Rare")}<span>{picked ? t("✓ Selected") : t`Choose 1 of ${cards.length}`}</span>{category === 'rare' && <small>{t("Class upgrades")}</small>}</h2>
        <div className="upgrade-cards">{cards.map(card => <button key={card.id} type="button"
          className={`upgrade-card${picked === card.id ? ' upgrade-card--selected' : ''}`}
          disabled={!connected || !!picked || pending.includes(category)} aria-pressed={picked === card.id}
          onClick={() => {
            setPending(value => [...value, category]);
            send({ type: 'upgrade', epoch: room.epoch, wave: room.wave, card: card.id });
          }}>
          <div className="upgrade-card-heading"><h3>{t(card.title)}</h3><span className="upgrade-owned">{card.stacks > 0 ? t`×${card.stacks} owned` : t("New")}</span></div>
          <p>{t(card.description)}</p>
          <div className="upgrade-values"><span aria-label={t`Current: ${format(card.current)} ${t(card.unit)}`}>{format(card.current)}</span>
            {!picked && <><span className="upgrade-value-arrow" aria-hidden="true">→</span><strong aria-label={t`After pick: ${format(card.next)} ${t(card.unit)}`}>{format(card.next)}</strong></>}
            <small>{t(card.unit)}</small>{picked === card.id && <span className="upgrade-selected">{t("✓ Selected")}</span>}</div>
          {card.secondary && <div className="upgrade-values"><span aria-label={t`Current: ${format(card.secondary.current)} ${t(card.secondary.unit)}`}>{format(card.secondary.current)}</span>
            {!picked && <><span className="upgrade-value-arrow" aria-hidden="true">→</span><strong aria-label={t`After pick: ${format(card.secondary.next)} ${t(card.secondary.unit)}`}>{format(card.secondary.next)}</strong></>}
            <small>{t(card.secondary.unit)}</small>
          </div>}
        </button>)}</div>
      </section>;
    }) : <p className="upgrade-waiting">{t("Spectating · Your squad is choosing upgrades.")}</p>}
    </div>
    <footer className="upgrade-footer"><div><p role="status">{progress?.ready || !me?.inRound ? t("Waiting for the squad…") : t("The next wave starts when everyone is ready.")}</p>
      <div className="upgrade-roster">{participants.map(p => <span key={p.id} className={p.upgrades?.ready ? 'is-ready' : ''}>{p.upgrades?.ready ? '✓' : '…'} {p.name}</span>)}</div>
      </div>
      <div className="upgrade-actions">{room.host === id && <button type="button" className="text-button" onClick={onSurrender}>{t("Surrender")}</button>}
        <button type="button" className="text-button" onClick={() => disconnect()}>{t("Leave room")}</button></div>
    </footer>
    {error && <p className="upgrade-error" role="alert">{errorText(error)}</p>}
    <details className="upgrade-help"><summary>{t("How bonuses stack")}</summary><p>{t("Bonuses survive death and revival. Values include permanent bonuses, before temporary buffs and passive stacks. Percentage increases add to the base; cost and cooldown reductions multiply.")}</p></details>
    </div>
  </dialog>;
}
