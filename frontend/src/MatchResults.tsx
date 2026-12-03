import { t } from './i18n.mjs';
import type { MatchResult } from './store';
import { rankResults, survivalTime } from './resultsRanking.mjs';

export function MatchResults({ results, localId }: { results: MatchResult[]; localId: number }) {
  return <div className="match-rankings">
    {(['damage', 'survivalSeconds'] as const).map(metric => <table key={metric}>
      <caption>{metric === 'damage' ? t("Top damage") : t("Top survival time")}</caption>
      <thead><tr><th scope="col">{t("Rank")}</th><th scope="col">{t("Player")}</th><th scope="col">{metric === 'damage' ? t("Damage") : t("Time alive")}</th></tr></thead>
      <tbody>{rankResults(results, metric).map(player => <tr key={player.id} className={player.id === localId ? 'ranking-local' : undefined}>
        <td>{player.rank}</td><th scope="row"><span title={player.name}>{player.name}</span>{player.id === localId && <small>{t("You")}</small>}</th>
        <td>{metric === 'damage' ? player.damage.toFixed(1) : survivalTime(player.survivalSeconds)}</td>
      </tr>)}</tbody>
    </table>)}
  </div>;
}
