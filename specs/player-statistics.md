# Persistent player statistics

Owns lifetime account counters and authenticated personal statistics/leaderboards. Classic and Tower Defense totals are stored and ranked separately. Existing [match results](game-loop.md#match-statistics) keep their current wire shape and presentation. Implementation: [MatchStatistics.java](../backend/src/main/java/game/MatchStatistics.java), [Engine.java](../backend/src/main/java/game/Engine.java), [AuthDatabase.java](../backend/src/main/java/game/AuthDatabase.java) and [AuthWeb.java](../backend/src/main/java/game/AuthWeb.java). Menu presentation belongs to [UI](ui.md#entry-and-lobby).

## Counters

- Maximum wave is the highest wave number won while the player was still a connected match participant. Losing wave 5 after winning waves 1–4 yields 4. A first-wave defeat yields 0.
- Total waves sums those won waves across matches. A connected fallen participant receives wave credit when teammates win; departed participants receive no subsequent wave credit.
- Damage sums the actual boss HP loss credited by the existing [match damage rules](game-loop.md#match-statistics), including damage from a departed owner's pending attacks.
- Deaths count each lethal player life, leaving/disconnecting alive during an unfinished wave, and every living match participant on surrender. Leaving already dead or after a wave has been won adds no death. Surrender adds no further death to already dead/departed participants and never changes HP. Revival allows another death to count; Rewind preventing death adds none.
- Kills count one per won wave for each participant alive and connected at its completion, regardless of damage contribution or last hit. A fallen participant gets no kill. Intermediate boss lives, companions and transformations do not count as separate kills.

Both Classic modes, endless and single-boss, count; a completed boss battle awards wave 1. Waiting spectators receive no counters. The starting roster captures verified internal account IDs separately from ephemeral actor IDs; reconnecting during a match remains a waiting identity and does not replace the departed roster entry.

## Tower Defense counters

[Tower Defense](tower-defense.md) keeps its own lifetime counters, separate from Classic. Every finished regular match adds one row per defender. Training matches never count because of their starting gold. Waiting spectators receive nothing. Eliminated and offline defenders keep their results.

- Best wave is the highest wave a defender's goal outlasted in one match. A wave counts for every goal still standing when the server schedules the next one, whether or not all its enemies are dead. Losing or surrendering during wave 5 yields 4.
- Total waves sums those survived waves across matches. An offline defender's reserved seat keeps earning them while the goal stands.
- Damage and gold sum the `damageDealt` and `goldEarned` totals behind the [match table](tower-defense.md#match-statistics), rounded to one decimal.
- Fish caught sums successful catches. Matches counts finished regular matches, including surrender before the first wave.

A match finishes on defeat, on surrender or when the last connected member leaves and the room is discarded. [TowerDefense](../backend/src/main/java/game/TowerDefense.java) then publishes one immutable batch. Matches played before these counters existed are not reconstructed.

## Read API and rankings

Both routes accept an optional `game` of `CLASSIC` (default) or `TOWER_DEFENSE`. Unknown modes return 400. The Classic shapes and metrics are below. Tower Defense uses `{maxWave, totalWaves, damage, gold, catches, matches}` for personal totals and leaderboard entries, and those six names are its allowed metrics (default `maxWave`). Access, ordering, ties and the 100-row limit are the same for both modes.

`GET /api/statistics/me` requires a valid cookie session and returns `{maxWave, totalWaves, damage, deaths, kills}` for the authenticated account, defaulting to zero before its first completed match. No request parameter can select another account's personal statistics.

`GET /api/leaderboard?metric=maxWave` requires a valid session and returns `{entries: [{id, username, statistics}]}` with the same counter shape. Allowed metrics are `maxWave` (default), `totalWaves`, `damage`, `deaths`, `kills` and `kd`; unknown values return 400. Each category returns at most 100 named accounts with persisted match statistics, sorted by its raw value descending, then account ID ascending. K/D is `kills / max(deaths, 1)`, so zero and one death use the same denominator. It is derived rather than stored. Equal raw values share competition ranks in the UI; rounding display values does not create ties. Deaths ranks by the greatest total, like the other categories. Accounts with no completed matches and unfinished profiles do not appear in rankings.

Both routes return 401 without a session and use `Cache-Control: no-store`. They expose game usernames, internal account IDs and counters only. Reads run on the existing bounded database worker, outside Netty and simulation threads; ranking expressions come from a fixed enum and the result limit cannot be changed by callers.

## Persistence and bounds

The simulation thread accumulates fixed counters in the existing bounded [match entries](game-loop.md#match-statistics), retaining no per-wave/event history and doing no database work. Every match completion (victory, elimination, surrender or last participant departure) freezes one immutable account batch and submits it once before the room can be discarded/restarted. No lifetime counters are written while a match is running. An interrupted unfinished match is not persisted.

The existing bounded single database worker applies the entire batch in one SQLite transaction with a reused prepared statement/batch. Upserts take the maximum wave and add the remaining counters, preventing lost updates across rooms of the same account. Damage remains rounded to one decimal. The [migration](../backend/src/main/resources/db/migration/V2__player_statistics.sql) stores one `player_statistics` row per participating account, keyed by `users.id` with cascading deletion; account identity and migration ownership belong to [authentication](authentication.md#persistence-and-migrations).

Tower Defense batches use the same worker and an equivalent upsert transaction into [`defense_statistics`](../backend/src/main/resources/db/migration/V20__defense_statistics.sql). They touch neither Classic counters nor achievements.

The same Classic completion batch/transaction also freezes and accumulates the separate [class achievement counters](meta-progression.md#counting-and-persistence), checks newly crossed thresholds and delivers notifications only after commit. Lifetime rankings and match-result wire rows keep their existing shape.

Normal shutdown drains queued database work. Database errors or queue rejection are logged; failed batches roll back atomically. No unbounded queue, automatic replay or match-history table is maintained. Completed writes survive restart; an abrupt process failure before the asynchronous commit can lose that pending batch.
