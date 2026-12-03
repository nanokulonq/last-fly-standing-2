# Persistent player statistics

Owns lifetime account counters without a public API or UI. Existing [match results](game-loop.md#match-statistics) keep their current wire shape and presentation. Implementation: [MatchStatistics.java](../backend/src/main/java/game/MatchStatistics.java), [Engine.java](../backend/src/main/java/game/Engine.java) and [AuthDatabase.java](../backend/src/main/java/game/AuthDatabase.java).

## Counters

- Maximum wave is the highest wave number won while the player was still a connected match participant. Losing wave 5 after winning waves 1–4 yields 4. A first-wave defeat yields 0.
- Total waves sums those won waves across matches. A connected fallen participant receives wave credit when teammates win; departed participants receive no subsequent wave credit.
- Damage sums the actual boss HP loss credited by the existing [match damage rules](game-loop.md#match-statistics), including damage from a departed owner's pending attacks.
- Deaths count each lethal player life, leaving/disconnecting alive during an unfinished wave, and every living match participant on surrender. Leaving already dead or after a wave has been won adds no death. Surrender adds no further death to already dead/departed participants and never changes HP. Revival allows another death to count; Rewind preventing death adds none.
- Kills count one per won wave for each participant alive and connected at its completion, regardless of damage contribution or last hit. A fallen participant gets no kill. Intermediate boss lives, companions and transformations do not count as separate kills.

Both endless and single-boss modes count; a completed boss battle awards wave 1. Waiting spectators receive no counters. The starting roster captures verified internal account IDs separately from ephemeral actor IDs; reconnecting during a match remains a waiting identity and does not replace the departed roster entry.

## Persistence and bounds

The simulation thread accumulates fixed counters in the existing at-most-eight match entries, retaining no per-wave/event history and doing no database work. Every match completion (victory, elimination, surrender or last participant departure) freezes one immutable account batch and submits it once before the room can be discarded/restarted. No lifetime counters are written while a match is running. An interrupted unfinished match is not persisted.

The existing bounded single database worker applies the entire batch in one SQLite transaction with a reused prepared statement/batch. Upserts take the maximum wave and add the remaining counters, preventing lost updates across rooms of the same account. Damage remains rounded to one decimal. The [migration](../backend/src/main/resources/db/migration/V2__player_statistics.sql) stores one `player_statistics` row per participating account, keyed by `users.id` with cascading deletion; account identity and migration ownership belong to [authentication](authentication.md#persistence-and-migrations).

Normal shutdown drains queued database work. Database errors or queue rejection are logged; failed batches roll back atomically. No unbounded queue, automatic replay or match-history table is maintained. Completed writes survive restart; an abrupt process failure before the asynchronous commit can lose that pending batch.
