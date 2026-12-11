package game;

import static game.MetaProgress.Node.*;
import static game.Upgrades.Card.*;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class QueenProgressTest {
    @TempDir Path temp;

    private Engine arena(MetaProgress.Node endpoint) {
        Engine e = new Engine(List.of(Encounters.TIMUR));
        Engine.Player p = e.join(1, "Queen", 7);
        p.progress = MetaProgress.State.EMPTY.select(endpoint);
        e.selectClass(p.id, "QUEEN");
        EncounterTestSupport.startPlaying(e, p.id);
        var timur = EncounterTestSupport.timur(e);
        timur.rain.nextSpawn = timur.bossCooldown = timur.kickCooldown = 1e9;
        timur.volleyIn = Integer.MAX_VALUE;
        p.x = 500;
        p.y = 700;
        timur.body().x = 1000;
        timur.body().y = 770;
        return e;
    }

    @Test void focusFireSteersCompanionsAndLeavesThePersonalProjectileStraight() {
        Engine e = arena(FOCUS_FIRE);
        Engine.Player p = e.players.get(1);
        e.input(p.id, e.epoch, 1, 0, 0, 1100, p.y, true, false);
        e.step();
        assertEquals(2, e.bullets.size());
        var personal = e.bullets.getFirst();
        var companion = e.bullets.getLast();
        assertSame(Projectiles.QUEEN, personal.definition);
        assertSame(Projectiles.GUIDED_COMPANION, companion.definition);
        assertEquals(personal.definition.styleId(), companion.definition.styleId());
        assertEquals(0, personal.vy, 1e-9);
        assertTrue(companion.vy > 0);
        assertEquals(Math.hypot(personal.vx, personal.vy), Math.hypot(companion.vx, companion.vy), 1e-9);
    }

    @Test void lockedInFiresOnTheSharedCadenceAndManualAimTakesPriority() {
        Engine e = arena(LOCKED_IN);
        Engine.Player p = e.players.get(1);
        var boss = e.targets.primary();
        e.step();
        var automatic = e.bullets.getFirst();
        assertEquals(1, e.bullets.size());
        assertSame(Projectiles.GUIDED_COMPANION, automatic.definition);
        assertEquals(Math.atan2(boss.y() - automatic.y, boss.x() - automatic.x), Math.atan2(automatic.vy, automatic.vx), .02);

        e.input(p.id, e.epoch, 1, 0, 0, 0, p.y, true, false);
        e.step();
        assertEquals(1, e.bullets.size(), "Changing fire mode keeps the current cadence.");
        p.cooldown = 0;
        e.step();
        assertEquals(3, e.bullets.size());
        assertTrue(e.bullets.get(1).vx < 0);
        assertTrue(e.bullets.get(2).vx < 0);
    }

    @Test void broodRaresAreOfferedOnlyOnCompatiblePathsAndLeaveAtTheirCaps() {
        var exclusiveCards = List.of(KEEN_ANTENNAE, WATCH_VOLLEY, TIGHT_FORMATION, LAST_BULWARK);
        var expected = Map.of(BROOD, List.of(), FOCUS_FIRE, List.of(KEEN_ANTENNAE),
                LOCKED_IN, List.of(KEEN_ANTENNAE, WATCH_VOLLEY), REPLACEMENT, List.of(KEEN_ANTENNAE),
                LIVING_ARMOR, List.of(TIGHT_FORMATION), LAST_STAND, List.of(TIGHT_FORMATION, LAST_BULWARK),
                IMMORTALITY, List.of(TIGHT_FORMATION));
        Engine e = arena(BROOD);
        Engine.Player p = e.players.get(1);
        e.wave = 2;
        for (var baseCard : List.of(SELECT_BROOD, BIG_FAMILY, FAST_HATCHING)) {
            p.upgrades.stacks[baseCard.ordinal()] = baseCard.limit();
        }
        for (var entry : expected.entrySet()) {
            p.equipped = entry.getKey();
            for (var card : exclusiveCards) {
                p.upgrades.stacks[card.ordinal()] = card.limit() - 1;
            }
            e.upgrades.open(e);
            assertEquals(entry.getValue().size(), p.upgrades.rare.size(), p.equipped.name());
            assertTrue(p.upgrades.rare.containsAll(entry.getValue()));
            for (var card : exclusiveCards) p.upgrades.stacks[card.ordinal()] = card.limit();
            e.upgrades.open(e);
            assertTrue(p.upgrades.rare.isEmpty());
        }
    }

    @Test void keenAntennaeSteersAtTheExtendedRangeWithTheBirthSample() {
        for (boolean upgraded : List.of(false, true)) {
            Engine e = arena(FOCUS_FIRE);
            Engine.Player p = e.players.get(1);
            EncounterTestSupport.timur(e).body().x = 1360;
            p.upgrades.stacks[KEEN_ANTENNAE.ordinal()] = upgraded ? 1 : 0;
            e.input(p.id, e.epoch, 1, 0, 0, 1500, p.y, true, false);
            e.step();
            var personal = e.bullets.getFirst();
            var companion = e.bullets.getLast();
            assertEquals(upgraded ? 792 : 720, companion.guideRange, 1e-9);
            assertEquals(upgraded, companion.vy > 0);
            p.upgrades.stacks[KEEN_ANTENNAE.ordinal()] = 0;
            e.step();
            assertEquals(upgraded, companion.vy > 0);
            assertEquals(0, personal.vy, 1e-9);
        }
    }

    @Test void watchVolleyAcceleratesOnlyAutomaticVolleys() {
        Engine e = arena(LOCKED_IN);
        Engine.Player p = e.players.get(1);
        p.upgrades.stacks[QUICK_FEET.ordinal()] = 2;
        p.upgrades.stacks[WATCH_VOLLEY.ordinal()] = 3;
        double manualRate = Classes.rate(e, p);
        double autoRate = manualRate * 1.45;
        assertEquals(autoRate, Upgrades.value(e, p, WATCH_VOLLEY), 1e-9);
        e.step();
        assertEquals(1, e.bullets.size());
        assertEquals(1 / autoRate - Engine.DT, p.cooldown, 1e-9);

        e.input(p.id, e.epoch, 1, 0, 0, 0, p.y, true, false);
        e.step();
        assertEquals(1, e.bullets.size());
        p.cooldown = 0;
        e.step();
        assertEquals(3, e.bullets.size());
        assertEquals(1 / manualRate - Engine.DT, p.cooldown, 1e-9);
    }

    @Test void tightFormationUsesEachCompanionAndLastBulwarkExtendsImmunity() {
        Engine e = arena(LAST_STAND);
        Engine.Player p = e.players.get(1);
        Queen queen = (Queen) p.kit;
        p.upgrades.stacks[TIGHT_FORMATION.ordinal()] = 3;
        p.upgrades.stacks[LAST_BULWARK.ordinal()] = 4;
        queen.brood = 2;
        p.hp = 100;
        assertTrue(Classes.hurt(e, p, 50));
        assertEquals(100 - Engine.round(50 * .885 * .885), p.hp, 1e-9);
        assertEquals(1, queen.brood);

        assertFalse(Classes.hurt(e, p, 1000));
        assertEquals(0, queen.brood);
        assertEquals(120, p.invulnerableUntil);
        e.motionTick = 119;
        assertFalse(e.vulnerable(p));
        e.motionTick = 120;
        assertTrue(e.vulnerable(p));
    }

    @Test void replacementRequiresPositiveDamageAndCountersUseTheBroodAtImpact() {
        Engine e = arena(REPLACEMENT);
        Engine.Player p = e.players.get(1);
        Queen queen = (Queen) p.kit;
        var boss = e.targets.primary();
        e.spawnOwned(p, boss.x(), boss.y(), p.angle, 1, Projectiles.GUIDED_COMPANION);
        e.step();
        assertEquals(1, e.statistics.accountResults().getFirst().queenCompanionHits());

        queen.brood = 0;
        e.spawnOwned(p, boss.x(), boss.y(), 0);
        e.step();
        assertEquals(0, queen.brood);
        e.spawnOwned(p, boss.x(), boss.y(), 1);
        e.step();
        assertEquals(1, queen.brood);
        assertEquals(e.motionTick + Upgrades.broodTicks(e, p), queen.broodAt);
        e.spawnOwned(p, boss.x(), boss.y(), 1);
        e.step();
        assertEquals(1, queen.brood);
        assertEquals(1, e.statistics.accountResults().getFirst().queenEmptyHits());
    }

    @Test void livingArmorMultipliesRemainingDamageAndImmortalityKeepsCompanions() {
        Engine e = arena(IMMORTALITY);
        Engine.Player p = e.players.get(1);
        Queen queen = (Queen) p.kit;
        p.hp = 100;
        queen.brood = 10;
        assertTrue(Classes.hurt(e, p, 100));
        assertEquals(65.1, p.hp);
        assertEquals(10, queen.brood);
        assertEquals(Upgrades.broodTicks(e, p), queen.broodAt);
        assertEquals(1, e.statistics.accountResults().getFirst().queenSurvivedHits());
        p.equipped = LIVING_ARMOR;
        assertTrue(Classes.hurt(e, p, 100));
        assertEquals(30.2, p.hp);
        assertEquals(9, queen.brood);
        assertTrue(Classes.hurt(e, p, 100));
        assertEquals(0, p.hp);
        assertEquals(2, e.statistics.accountResults().getFirst().queenSurvivedHits());
    }

    @Test void lastStandProtectsCurrentHpForExactlyOneMotionSecondWithoutWeaponBuffs() {
        Engine e = arena(LAST_STAND);
        Engine.Player p = e.players.get(1);
        Queen queen = (Queen) p.kit;
        p.hp = 5;
        queen.brood = 2;
        assertFalse(Classes.hurt(e, p, 100));
        assertEquals(5, p.hp);
        assertEquals(1, queen.brood);
        assertEquals(60, p.invulnerableUntil);
        assertEquals(1, queen.rate(e, p));
        assertEquals(1, queen.damage(e, p));
        e.motionTick = 59;
        assertFalse(e.vulnerable(p));
        assertFalse(Classes.hurt(e, p, 100));
        assertEquals(1, queen.brood);
        e.motionTick = 60;
        assertTrue(e.vulnerable(p));
        assertFalse(Classes.hurt(e, p, 100));
        assertEquals(0, queen.brood);
        e.motionTick = 120;
        assertTrue(Classes.hurt(e, p, 100));
        assertEquals(0, p.hp);
        assertEquals(0, e.statistics.accountResults().getFirst().queenSurvivedHits());
    }

    @Test void fullBroodCountsOnlyCombatTicksForTheStartingClass() {
        Engine e = arena(BROOD);
        Engine.Player p = e.players.get(1);
        Queen queen = (Queen) p.kit;
        queen.brood = Upgrades.broodCap(e, p);
        e.step();
        assertEquals(1, e.statistics.accountResults().getFirst().queenFullTicks());
        queen.brood--;
        e.step();
        assertEquals(1, e.statistics.accountResults().getFirst().queenFullTicks());
        e.surrender(p.id);
        e.start(p.id);
        queen.brood = Upgrades.broodCap(e, p);
        EncounterTestSupport.finishCountdown(e);
        assertEquals(0, e.statistics.accountResults().getFirst().queenFullTicks());

        Engine other = new Engine(List.of(Encounters.TIMUR));
        other.join(1, "Ace", 8);
        EncounterTestSupport.startPlaying(other, 1);
        other.statistics.queenFull(1);
        assertEquals(0, other.statistics.accountResults().getFirst().queenFullTicks());
    }

    @Test void v8AccountKeepsItsLoadoutsAndQueenUnlocksTransactionallyWithBranchPrerequisites() throws Exception {
        Path file = temp.resolve("brood.sqlite");
        String url = "jdbc:sqlite:" + file;
        Flyway.configure().dataSource(url, null, null).locations("classpath:db/migration").target("8").load().migrate();
        try (var connection = DriverManager.getConnection(url); var statement = connection.createStatement()) {
            statement.executeUpdate("INSERT INTO users(id,telegram_issuer,telegram_sub,created_at,last_login_at) VALUES(7,'issuer','player',1,1)");
            statement.executeUpdate("INSERT INTO meta_progress(user_id,ace_dashes,selected_ace) VALUES(7,150,'KINETIC_ECHO')");
        }
        var db = new AuthDatabase(file);
        try {
            var before = db.progress(7).block();
            assertEquals(BROOD, before.selectedQueen());
            assertEquals(KINETIC_ECHO, before.selectedAce());
            assertEquals(150, before.aceDashes());
            var early = db.recordMatch(List.of(result(0, 100, 0, 250))).block().getFirst();
            assertEquals(List.of("QUEEN_ALONE", "SHARED_BURDEN"), early.achievements());
            assertThrows(AuthFailure.class, () -> db.selectProgress(7, "REPLACEMENT").block());
            assertThrows(AuthFailure.class, () -> db.selectProgress(7, "LAST_STAND").block());

            var unlock = db.recordMatch(List.of(result(11_000, 10, 100_000, 10))).block().getFirst();
            assertEquals(List.of("SWARM_VOLLEY", "RELENTLESS_SWARM", "ROYAL_GUARD", "ENDURING_BROOD"), unlock.achievements());
            assertEquals(10_000, unlock.progress().queenCompanionHits());
            assertEquals(100, unlock.progress().queenEmptyHits());
            assertEquals(90_000, unlock.progress().queenFullTicks());
            assertEquals(250, unlock.progress().queenSurvivedHits());
            assertTrue(db.recordMatch(List.of(result(1, 1, 1, 1))).block().getFirst().achievements().isEmpty());
            assertEquals(REPLACEMENT, db.selectProgress(7, "REPLACEMENT").block().selectedQueen());
            assertEquals(LAST_STAND, db.selectProgress(7, "LAST_STAND").block().selectedQueen());
        } finally { db.close(); }
        var reopened = new AuthDatabase(file);
        try {
            var saved = reopened.progress(7).block();
            assertEquals(LAST_STAND, saved.selectedFor(Queen.DEFINITION));
            assertEquals(KINETIC_ECHO, saved.selectedFor(Ace.DEFINITION));
        } finally { reopened.close(); }
    }

    private static MatchStatistics.AccountResult result(long companionHits, long emptyHits, long fullTicks, long survivedHits) {
        return new MatchStatistics.AccountResult(7, 1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                0, 0, 0, companionHits, emptyHits, fullTicks, survivedHits);
    }
}
