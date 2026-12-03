package game;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static game.EncounterTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class PlayerStatisticsTest {
    private Engine arena() {
        Engine e = new Engine(List.of(Encounters.TIMUR));
        e.join(1, "Host", 101); e.join(2, "Guest", 102); EncounterTestSupport.startPlaying(e, 1);
        return e;
    }
    private MatchStatistics.AccountResult result(Engine e, long userId) {
        return e.statistics.accountResults().stream().filter(r -> r.userId() == userId).findFirst().orElseThrow();
    }
    private void clear(Engine e) {
        timur(e).phase = TimurEncounter.Phase.FINAL;
        timur(e).bruno.defeat(e); timur(e).bruno.hp = 0;
        e.body().hp = 0; e.checkWaveClear();
    }
    private void next(Engine e) { e.frame(); chooseUpgrades(e); e.step(); finishCountdown(e); }

    @Test void onlyWonWavesCountAndOnlyLivingParticipantsEarnKills() {
        Engine e = arena();
        e.join(3, "Waiting", 103);
        Classes.hurt(e, e.players.get(2), 1000);
        clear(e); e.checkWaveClear();
        assertEquals(new MatchStatistics.AccountResult(101, 1, 1, 0, 0, 1), result(e, 101));
        assertEquals(new MatchStatistics.AccountResult(102, 1, 1, 0, 1, 0), result(e, 102));
        next(e); assertTrue(e.players.get(2).alive());
        clear(e); next(e); clear(e); next(e); clear(e); next(e);
        assertEquals(5, e.wave);
        e.surrender(1);
        assertEquals(new MatchStatistics.AccountResult(101, 4, 4, 0, 1, 4), result(e, 101));
        assertEquals(new MatchStatistics.AccountResult(102, 4, 4, 0, 2, 3), result(e, 102));
        assertEquals(2, e.statistics.accountResults().size());
        assertEquals(2, e.statistics.results().size());
    }

    @Test void deathsTrackEachLifeAndDoNotDuplicateForDeadLeaveOrSurrender() {
        Engine e = arena(); Engine.Player guest = e.players.get(2);
        Classes.hurt(e, guest, 1000); Classes.hurt(e, guest, 1000);
        assertEquals(1, result(e, 102).deaths());
        e.pickups.apply(e, e.players.get(1), Pickups.Kind.REVIVE);
        Classes.hurt(e, guest, 1000);
        e.leave(2); e.surrender(1);
        assertEquals(2, result(e, 102).deaths());
        assertEquals(1, result(e, 101).deaths());
        assertEquals(0, result(e, 101).maxWave());
        assertEquals(0, result(e, 101).totalWaves());
    }

    @Test void leavingInWaveCountsDeathAndRetainsLateDamageButNoLaterWaves() {
        Engine e = arena();
        e.leave(2);
        e.damageBoss(Engine.HitBoss.TIMUR, 1.3, 1, 960, 540, 0, 0, 2);
        e.join(3, "Guest", 102);
        clear(e); next(e); e.surrender(1);
        assertEquals(new MatchStatistics.AccountResult(102, 0, 0, 1.3, 1, 0), result(e, 102));
        assertFalse(e.players.get(3).inRound);
        EncounterTestSupport.startPlaying(e, 1); e.surrender(1);
        assertEquals(new MatchStatistics.AccountResult(102, 0, 0, 0, 1, 0), result(e, 102));
    }

    @Test void leavingDuringUpgradeChoiceDoesNotCountAsDeathAndKeepsWonWave() {
        Engine e = arena(); clear(e); e.leave(2); e.surrender(1);
        assertEquals(new MatchStatistics.AccountResult(102, 1, 1, 0, 0, 1), result(e, 102));
    }

    @Test void completionPublishesOneImmutableBatchEvenOnLastDisconnectAndRestart() {
        List<List<MatchStatistics.AccountResult>> saved = new ArrayList<>();
        Engine e = new Engine(saved::add);
        e.join(1, "Host", 101); EncounterTestSupport.startPlaying(e, 1);
        e.join(2, "Waiting", 102);
        assertTrue(saved.isEmpty());
        e.leave(1);
        assertEquals(Engine.State.DEFEAT, e.state);
        assertEquals(1, saved.size());
        assertEquals(List.of(new MatchStatistics.AccountResult(101, 0, 0, 0, 1, 0)), saved.getFirst());
        e.finish(Engine.State.DEFEAT); e.step(); e.snapshotFrame();
        assertEquals(1, saved.size());
        e.lobby(2); EncounterTestSupport.startPlaying(e, 2); e.surrender(2);
        assertEquals(2, saved.size());
        assertEquals(101, saved.getFirst().getFirst().userId());
        assertEquals(102, saved.getLast().getFirst().userId());
        assertThrows(UnsupportedOperationException.class, () -> saved.getFirst().clear());
    }

    @Test void bossVictoryAwardsOneWaveAndDoesNotInventDeathsOrCreditLastHitOnly() {
        Engine e = arena(); e.surrender(1); e.lobby(1);
        e.selectMatch(1, "BOSS", "TIMUR"); EncounterTestSupport.startPlaying(e, 1);
        e.damageBoss(Engine.HitBoss.TIMUR, 1, 1, 960, 540, 0, 0, 1);
        clear(e); e.checkWaveClear();
        assertEquals(Engine.State.VICTORY, e.state);
        assertEquals(new MatchStatistics.AccountResult(101, 1, 1, 1, 0, 1), result(e, 101));
        assertEquals(new MatchStatistics.AccountResult(102, 1, 1, 0, 0, 1), result(e, 102));
    }

    @Test void eliminationWinsOverSimultaneousBossDefeatAndRewindPreventsDeath() {
        Engine e = arena(); Engine.Player host = e.players.get(1);
        e.pickups.remember(e); host.buff.flags |= Pickups.REWIND;
        Classes.hurt(e, host, 1000);
        assertTrue(host.alive()); assertEquals(0, result(e, 101).deaths());
        Classes.hurt(e, host, 1000); Classes.hurt(e, e.players.get(2), 1000);
        clear(e);
        assertEquals(Engine.State.DEFEAT, e.state);
        assertEquals(new MatchStatistics.AccountResult(101, 0, 0, 0, 1, 0), result(e, 101));
        assertEquals(new MatchStatistics.AccountResult(102, 0, 0, 0, 1, 0), result(e, 102));
    }
}
