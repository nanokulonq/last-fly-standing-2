import { HEART_EMPTY, HEART_FULL, HEART_OUTLINE, HEART_PATH, healthDisplay } from './healthDisplay.mjs';

export function HealthHearts({ hp, maxHp }: { hp: number; maxHp: number }) {
  const { fills, numeric, label } = healthDisplay(hp, maxHp);
  return <span className="player-health" role="img" aria-label={label}>
    <span className="health-hearts" aria-hidden="true">{fills.map((fill, i) => <svg className="health-heart" viewBox="0 0 24 24" key={i}>
      <path d={HEART_PATH} fill={HEART_EMPTY} stroke={HEART_OUTLINE} strokeWidth="1.5"/>
      <path d={HEART_PATH} fill={HEART_FULL} stroke={HEART_OUTLINE} strokeWidth="1.5" style={{ clipPath: `inset(0 ${(1-fill)*100}% 0 0)` }}/>
    </svg>)}</span>
    {numeric && <strong className="health-value" aria-hidden="true">{label}</strong>}
  </span>;
}
