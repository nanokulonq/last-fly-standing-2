import { useEffect, useRef, useState } from 'react';
import { t } from './i18n.mjs';
import { send } from './store';
import { fishPosition, fishingDuration, formatAmount, useFishing, type DefenseRoom } from './defense';

const BAR_X = 70, BAR_W = 380, BOBBER = { x: 330, y: 176 };
type Phase = 'ready' | 'casting' | 'waiting' | 'hook' | 'reeling' | 'caught' | 'escaped';

/** Presentation only: the server rolls every sweep and decides whether the press caught the fish. */
export function FishingGame({ room, charges, onClose, solo, doubleCatch, bonus }: { bonus: number; solo: boolean; room: DefenseRoom; doubleCatch?: boolean; charges: number; onClose: () => void }) {
  const { offer, received, result, pending } = useFishing();
  const [bitten, setBitten] = useState(false);
  const [sent, setSent] = useState(false);
  const reward = room.fishGold * (solo ? 2 : 1) * (1 + bonus / 100) * (doubleCatch ? 2 : 1);
  const prize = result?.prize && { GOLD: t('Bonus gold'), REPAIR: t('Door repair'), HASTE: t('Attack speed'),
    BAIT: t('Combat bait'), ORDER: t('Teahouse order'), EXCHANGE: t('IMOEX exchange') }[result.prize];
  const castReward = useRef(reward);
  const needle = useRef<SVGRectElement>(null);
  const phase: Phase = result ? result.caught ? 'caught' : 'escaped'
    : pending ? 'casting' : !offer ? 'ready' : sent ? 'reeling' : bitten ? 'hook' : 'waiting';
  const state = useRef({ phase, charges });
  state.current = { phase, charges };

  useEffect(() => {
    useFishing.setState({ offer: null, result: null, pending: false });
    return () => useFishing.setState({ offer: null, result: null, pending: false });
  }, []);

  function hook() {
    const { offer, received } = useFishing.getState();
    if (!offer || sent) return;
    setSent(true);
    send({ type: 'fishHook', attempt: offer.attempt, elapsed: performance.now() - received - offer.biteMs });
  }

  function cast() {
    if (state.current.charges <= 0 || useFishing.getState().pending) return;
    setBitten(false);
    castReward.current = reward;
    setSent(false);
    useFishing.setState({ offer: null, result: null, pending: true });
    send({ type: 'fishCast', epoch: room.epoch });
  }

  function act() {
    const current = state.current.phase;
    if (current === 'ready' || current === 'caught' || current === 'escaped') cast();
    else if (current === 'waiting' || current === 'hook') hook();
  }

  useEffect(() => {
    if (!offer || sent || result) return;
    let frame = 0;
    const loop = () => {
      const elapsed = performance.now() - received - offer.biteMs;
      if (elapsed >= 0) {
        setBitten(true);
        needle.current?.setAttribute('x', String(BAR_X + fishPosition(offer, elapsed) * BAR_W - 3));
      }
      if (elapsed > fishingDuration(offer)) { hook(); return; }
      frame = requestAnimationFrame(loop);
    };
    frame = requestAnimationFrame(loop);
    return () => cancelAnimationFrame(frame);
  });

  useEffect(() => {
    const key = (event: KeyboardEvent) => {
      if (event.code === 'Escape') { event.preventDefault(); onClose(); return; }
      if (event.code !== 'Space' && event.code !== 'Enter') return;
      event.preventDefault();
      if (!event.repeat) act();
    };
    window.addEventListener('keydown', key);
    return () => window.removeEventListener('keydown', key);
  });

  const zone = offer ? { x: BAR_X + offer.zone * BAR_W, w: offer.width * BAR_W } : null;
  const message = {
    ready: charges > 0 ? t('Press Space to cast') : t('No charges left'),
    casting: t('Casting…'),
    waiting: t('Waiting for a bite…'),
    hook: t('Hook it! Press Space in the green zone'),
    reeling: t('Reeling in…'),
    caught: t`Caught! +${formatAmount(result?.gold ?? 0)} gold` + (prize ? ' · ' + prize : ''),
    escaped: t('The fish got away'),
  }[phase];
  const busy = phase === 'casting' || phase === 'waiting' || phase === 'hook' || phase === 'reeling';

  return <div className="results-backdrop td-fish-backdrop" onPointerDown={e => { if (e.target === e.currentTarget) onClose(); }}>
    <section className="panel td-fish" role="dialog" aria-label={t('Fishing')}>
      <header>
        <h2>{t('Fishing')}</h2>
        <span className="td-fish-charges" title={t('Charges')}>
          <svg width="18" height="18" viewBox="0 0 24 24" aria-hidden="true">
            <path d="M3 12c4-6 11-6 15 0-4 6-11 6-15 0zm15 0 4-4v8z" fill="#ffb65a" stroke="#101715" strokeWidth="1.5"/>
          </svg>
          {t`Charges: ${charges}`}
        </span>
        <span className="td-fish-reward">{t`Catch: +${formatAmount(offer || pending ? castReward.current : reward)} gold`}</span>
        <button className="td-fish-close" aria-label={t('Close')} onClick={onClose}>✕</button>
      </header>
      <svg className={`td-fish-scene ${phase}`} viewBox="0 0 520 320" onPointerDown={e => { if (e.button === 0) act(); }}>
        <defs>
          <linearGradient id="fish-sky" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0" stopColor="#0b1c1f"/><stop offset="1" stopColor="#1f4440"/>
          </linearGradient>
          <linearGradient id="fish-water" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0" stopColor="#1a6576"/><stop offset="1" stopColor="#082128"/>
          </linearGradient>
          <clipPath id="fish-lake"><rect x="0" y="150" width="520" height="170"/></clipPath>
        </defs>
        <rect width="520" height="320" fill="url(#fish-sky)"/>
        <circle cx="430" cy="52" r="20" fill="#e8f1d2" opacity=".85"/>
        <circle cx="438" cy="46" r="20" fill="#163330" opacity=".9"/>
        <path d="M0 150 40 128 90 142 150 120 230 140 300 118 380 138 450 122 520 140V150Z" fill="#10261f"/>
        <rect y="150" width="520" height="170" fill="url(#fish-water)"/>
        <g clipPath="url(#fish-lake)" className="td-fish-waves" fill="none" stroke="#9fe8f2" strokeLinecap="round" strokeWidth="2">
          <path d="M-40 172q20-6 40 0t40 0 40 0 40 0 40 0 40 0 40 0 40 0 40 0 40 0 40 0 40 0 40 0 40 0 40 0" opacity=".25"/>
          <path d="M-60 214q20-6 40 0t40 0 40 0 40 0 40 0 40 0 40 0 40 0 40 0 40 0 40 0 40 0 40 0 40 0 40 0" opacity=".18"/>
          <path d="M-20 262q20-6 40 0t40 0 40 0 40 0 40 0 40 0 40 0 40 0 40 0 40 0 40 0 40 0 40 0 40 0 40 0" opacity=".12"/>
        </g>
        <g clipPath="url(#fish-lake)">
          <g className="td-fish-shadow"><ellipse cx={BOBBER.x} cy={BOBBER.y + 34} rx="26" ry="8" fill="#04161b" opacity=".7"/></g>
        </g>
        <g className="td-fish-ripples" fill="none" stroke="#c9f5ff" strokeWidth="2">
          <ellipse cx={BOBBER.x} cy={BOBBER.y + 6} rx="14" ry="4"/>
          <ellipse cx={BOBBER.x} cy={BOBBER.y + 6} rx="14" ry="4"/>
        </g>
        <rect x="0" y="136" width="150" height="12" rx="3" fill="#6b4a2c" stroke="#2b1c10" strokeWidth="2"/>
        <rect x="24" y="146" width="10" height="60" fill="#4a321d"/>
        <rect x="104" y="146" width="10" height="60" fill="#4a321d"/>
        <g className="td-fish-rod">
          <path d="M96 134Q170 40 300 58" fill="none" stroke="#e5c07b" strokeWidth="5" strokeLinecap="round"/>
          <circle cx="112" cy="118" r="7" fill="#2b1c10" stroke="#e5c07b" strokeWidth="2"/>
        </g>
        <path className="td-fish-line" d={`M300 58Q${BOBBER.x - 10} 110 ${BOBBER.x} ${BOBBER.y - 6}`} fill="none" stroke="#f4f7f0" strokeWidth="1.5" opacity=".8"/>
        <g className="td-fish-bobber">
          <path d={`M${BOBBER.x - 9} ${BOBBER.y}a9 9 0 0 1 18 0z`} fill="#ff5b4a" stroke="#101715" strokeWidth="2"/>
          <path d={`M${BOBBER.x - 9} ${BOBBER.y}a9 9 0 0 0 18 0z`} fill="#f4f7f0" stroke="#101715" strokeWidth="2"/>
          <path d={`M${BOBBER.x} ${BOBBER.y - 9}v-7`} stroke="#101715" strokeWidth="2"/>
        </g>
        <g className="td-fish-catch">
          <path d="M-26 0c10-14 30-14 40 0-10 14-30 14-40 0z" fill="#ffb65a" stroke="#101715" strokeWidth="3"/>
          <path d="M14 0l12-10v20z" fill="#ff8953" stroke="#101715" strokeWidth="3" strokeLinejoin="round"/>
          <circle cx="-16" cy="-2" r="3" fill="#101715"/>
        </g>
        {phase === 'caught' && <text className="td-fish-gold" x={BOBBER.x} y="110" textAnchor="middle">
          +{formatAmount(result!.gold)}
        </text>}
        <g className="td-fish-meter" opacity={phase === 'hook' || phase === 'reeling' ? 1 : .35}>
          <rect x={BAR_X - 6} y="272" width={BAR_W + 12} height="30" rx="9" fill="#101715" stroke="#3c4737" strokeWidth="2"/>
          <rect x={BAR_X} y="279" width={BAR_W} height="16" rx="5" fill="#243029"/>
          {zone && (phase === 'hook' || phase === 'reeling') &&
            <rect x={zone.x} y="279" width={zone.w} height="16" rx="4" fill="#8ff27a" className="td-fish-zone"/>}
          <rect ref={needle} x={BAR_X - 3} y="270" width="6" height="34" rx="3" fill="#ffd266" stroke="#101715" strokeWidth="1.5"
            visibility={phase === 'hook' || phase === 'reeling' ? 'visible' : 'hidden'}/>
        </g>
      </svg>
      <footer>
        <strong className={`td-fish-status ${phase}`} aria-live="polite">{message}</strong>
        <button className="primary" onMouseDown={e => e.preventDefault()} disabled={busy ? phase === 'casting' || phase === 'reeling' : charges <= 0} onClick={act}>
          <kbd>Space</kbd>{busy ? t('Hook') : t('Cast')}
        </button>
      </footer>
      <small>{t('Each cast costs 1 charge. Gain 3 per wave, up to 9. Solo players earn double gold per catch.')}</small>
    </section>
  </div>;
}
