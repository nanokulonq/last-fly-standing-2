package game;

import static game.MetaProgress.Node.*;
import static game.Upgrades.Card.*;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AceDiscsTest {
    @TempDir Path temp;

    private Engine arena(MetaProgress.Node node) {
        var e = new Engine(List.of(new Encounters.Definition("META", MetaProgressTest.Encounter::new)));
        var p = e.join(1, "Ace Fly", 101);
        p.progress = new MetaProgress.State(0, 0, FROST, 0, 0, 0, LIFE_FORCE, 0, 0, CAPACITOR, 0, 0, 0, node);
        EncounterTestSupport.startPlaying(e, 1);
        p.x = 100; p.y = 500; p.aimX = 300; p.aimY = 500;
        return e;
    }

    private void hit(Engine e, int count) {
        var shot = new Engine.Bullet();
        shot.owner = 1;
        for (int i = 0; i < count; i++) e.classes.hit(e, shot, e.targets.primary(), 1);
    }

    private void advance(Engine e, int ticks) {
        var p = e.players.get(1);
        for (int i = 0; i < ticks; i++) { e.motionTick++; p.kit.aimWeapon(e, p); }
    }

    private record Disc(int mode, float x, float y, float angle) { }
    private List<Disc> discs(Engine e) {
        int count = AceDiscs.frameCount(e);
        var out = ByteBuffer.allocate(8 + AceDiscs.RECORD_BYTES * count).order(ByteOrder.LITTLE_ENDIAN);
        AceDiscs.frame(e, out, count);
        out.position(8);
        var active = new ArrayList<Disc>();
        for (int i = 0; i < count; i++) {
            assertEquals(1, out.getInt());
            assertEquals(i, out.getInt());
            active.add(new Disc(out.getInt(), out.getFloat(), out.getFloat(), out.getFloat()));
        }
        return active;
    }

    @Test void fiveHitsAddOneDiskAndOrbitalContactOnlyDamagesOnEntry() {
        var e = arena(KINETIC_DISCS);
        var p = e.players.get(1);
        var target = (MetaProgressTest.Target)e.targets.primary();
        target.x = 200;
        hit(e, 4);
        assertTrue(discs(e).isEmpty());
        hit(e, 1);
        assertEquals(200, discs(e).getFirst().x, .001);
        advance(e, 3);
        assertEquals(997.6, target.hp());
        assertEquals(1, e.statistics.accountResults().getFirst().aceOrbitHits());
        hit(e, 30);
        p.kit.dash(e, p);
        assertEquals(List.of(1, 1, 1), discs(e).stream().map(Disc::mode).toList());
        assertArrayEquals(e.snapshotFrame(), FrameSections.legacy(e.snapshotFrame(true)));
        p.kit.died(e, p);
        assertTrue(discs(e).isEmpty());
    }

    @Test void actualDashAimsIndependentlyAndPiercesEveryTargetWhileChargeIsBlocked() {
        var e = arena(LAUNCH_CIRCUIT);
        var p = e.players.get(1);
        p.aimX = 900;
        hit(e, 5);
        e.input(p.id, e.epoch, 1, 0, 1, p.aimX, p.aimY, false, true);
        e.step();
        assertTrue(p.y > 500);
        assertEquals(0, discs(e).getFirst().angle, .001);
        assertTrue(discs(e).getFirst().x > 200);
        hit(e, 25);
        advance(e, 40);
        assertEquals(List.of(986.0, 986.0, 986.0), e.targets.all().stream().map(CombatTarget::hp).toList());
        assertEquals(3, e.statistics.accountResults().getFirst().aceLaunchHits());
        advance(e, 300);
        assertTrue(discs(e).isEmpty());
        hit(e, 4);
        assertTrue(discs(e).isEmpty());
        hit(e, 1);
        assertEquals(1, discs(e).size());
    }

    @Test void returnsAtRangeDamagesTheSameEnemyAgainAndCatchesAtTheCurrentOwner() {
        var e = arena(RETURN_TRAJECTORY);
        var p = e.players.get(1);
        hit(e, 5);
        p.kit.dash(e, p);
        advance(e, 63);
        assertEquals(AceDiscs.RETURNING, discs(e).getFirst().mode);
        assertEquals(1200, discs(e).getFirst().x, .001);
        p.x = 450;
        advance(e, 38);
        assertEquals(AceDiscs.ORBIT, discs(e).getFirst().mode);
        assertEquals(100, Math.hypot(discs(e).getFirst().x - p.x, discs(e).getFirst().y - p.y), .001);
        assertEquals(975.2, e.targets.all().get(1).hp());
        assertEquals(5, e.statistics.accountResults().getFirst().aceLaunchHits());
    }

    @Test void threeSawDiscsCountOneSalvoAndScaleSixPulsesEachWithCurrentShotDamage() {
        var e = arena(CIRCULAR_SAW);
        var p = e.players.get(1);
        hit(e, 15);
        p.kit.dash(e, p);
        advance(e, 17);
        assertEquals(List.of(4, 4, 4), discs(e).stream().map(Disc::mode).toList());
        assertEquals(958, e.targets.primary().hp());
        hit(e, 15);
        p.upgrades.stacks[HEAVY_CALIBER.ordinal()] = 10;
        advance(e, 181);
        assertTrue(discs(e).isEmpty());
        assertEquals(781.6, e.targets.primary().hp(), 1e-8);
        assertEquals(1000, e.targets.all().get(1).hp());
        var result = e.statistics.accountResults().getFirst();
        assertEquals(1, result.aceFullSalvos());
        assertEquals(3, result.aceLaunchHits());
    }

    @Test void discCardsReplaceBallisticsAndTheLaunchVariantsEachReplaceRedBull() {
        var e = arena(KINETIC_DISCS);
        var p = e.players.get(1);
        var loadouts = Map.of(KINETIC_DISCS, RED_BULL, LAUNCH_CIRCUIT, HEAVY_RIM,
                RETURN_TRAJECTORY, EXTENDED_CIRCUIT, CIRCULAR_SAW, REINFORCED_TEETH);
        var rare = List.of(RED_BULL, HEAVY_RIM, EXTENDED_CIRCUIT, REINFORCED_TEETH);
        for (var entry : loadouts.entrySet()) {
            p.equipped = entry.getKey();
            assertTrue(Upgrades.available(p, BALANCED_RIM));
            assertFalse(Upgrades.available(p, BALLISTICS));
            assertEquals(List.of(entry.getValue()), rare.stream().filter(c -> Upgrades.available(p, c)).toList());
            assertEquals(11, Arrays.stream(Upgrades.Card.values()).filter(c -> c.owner == null && Upgrades.available(p, c)).count());
            assertEquals(7, Arrays.stream(Upgrades.Card.values()).filter(c -> "ACE".equals(c.owner) && Upgrades.available(p, c)).count());
        }
        p.equipped = KINETIC_ECHO;
        assertTrue(Upgrades.available(p, BALLISTICS));
        assertFalse(Upgrades.available(p, BALANCED_RIM));
        assertEquals(List.of(RED_BULL), rare.stream().filter(c -> Upgrades.available(p, c)).toList());
    }

    @Test void upgradedOrbitAndReturnRangeFollowCardValuesAndLeaveOffersAtCap() {
        var e = arena(RETURN_TRAJECTORY);
        var p = e.players.get(1);
        e.wave = 2;
        for (var card : Upgrades.Card.values()) p.upgrades.stacks[card.ordinal()] = card.limit();
        p.upgrades.stacks[HEAVY_RIM.ordinal()] = 0;
        p.upgrades.stacks[BALANCED_RIM.ordinal()] = 4;
        p.upgrades.stacks[EXTENDED_CIRCUIT.ordinal()] = 4;
        e.upgrades.open(e);
        assertEquals(List.of(BALANCED_RIM), p.upgrades.common);
        assertEquals(List.of(EXTENDED_CIRCUIT), p.upgrades.rare);
        e.upgrades.choose(e, p.id, e.epoch, e.wave, BALANCED_RIM.name());
        e.upgrades.choose(e, p.id, e.epoch, e.wave, EXTENDED_CIRCUIT.name());
        e.upgrades.open(e);
        assertTrue(p.upgrades.common.isEmpty());
        assertTrue(p.upgrades.rare.isEmpty());
        var snapshot = (Map<?, ?>)e.upgrades.snapshot(e, p);
        assertEquals(150.0, snapshot.get("aceDiscOrbitRadius"));
        assertEquals(1500.0, snapshot.get("aceDiscReturnRange"));
        hit(e, 5);
        assertEquals(250, discs(e).getFirst().x, .001);
        p.kit.dash(e, p);
        advance(e, 63);
        assertEquals(AceDiscs.OUTBOUND, discs(e).getFirst().mode);
        advance(e, 31);
        assertEquals(AceDiscs.RETURNING, discs(e).getFirst().mode);
        assertEquals(1750, discs(e).getFirst().x, .001);
    }

    @Test void damageCardsRemainOfferableAndDealDamageBeyondTheirProposedCaps() {
        for (var card : List.of(HEAVY_RIM, REINFORCED_TEETH)) {
            boolean heavy = card == HEAVY_RIM;
            var e = arena(heavy ? LAUNCH_CIRCUIT : CIRCULAR_SAW);
            var p = e.players.get(1);
            e.wave = 2;
            for (var other : Upgrades.Card.values()) if (other != card && "ACE".equals(other.owner))
                p.upgrades.stacks[other.ordinal()] = other.limit();
            p.upgrades.stacks[(heavy ? REINFORCED_TEETH : HEAVY_RIM).ordinal()] = 0;
            p.upgrades.stacks[card.ordinal()] = 10;
            e.upgrades.open(e);
            assertEquals(List.of(card), p.upgrades.rare);
            var snapshot = (Map<?, ?>)e.upgrades.snapshot(e, p);
            var offer = (Map<?, ?>)((List<?>)snapshot.get("rare")).getFirst();
            assertEquals(heavy ? 3000.0 : 1700.0, offer.get("current"));
            assertEquals(heavy ? 3200.0 : 1800.0, offer.get("next"));
            e.upgrades.choose(e, p.id, e.epoch, e.wave, card.name());
            var upgraded = (Map<?, ?>)e.upgrades.snapshot(e, p);
            assertEquals(heavy ? 3200.0 : 1800.0, upgraded.get(heavy ? "aceDiscLaunchDamagePercent" : "aceDiscSawDamagePercent"));
            p.upgrades.stacks[IMPACT_INERTIA.ordinal()] = 0;
            hit(e, 5);
            p.kit.dash(e, p);
            advance(e, 10);
            assertEquals(heavy ? 960.3 : 987.6, e.targets.primary().hp());
            if (!heavy) {
                advance(e, 180);
                assertEquals(920.4, e.targets.primary().hp(), 1e-8);
            }
        }
    }

    @Test void existingHitsUnlockFlywheelAndMigrationPreservesQueenAndEchoSelection() throws Exception {
        Path file = temp.resolve("discs.sqlite");
        String url = "jdbc:sqlite:" + file;
        org.flywaydb.core.Flyway.configure().dataSource(url, null, null).locations("classpath:db/migration").target("9").load().migrate();
        try (var connection = DriverManager.getConnection(url); var statement = connection.createStatement()) {
            statement.executeUpdate("INSERT INTO users(id,telegram_issuer,telegram_sub,created_at,last_login_at) VALUES(7,'issuer','player',1,1)");
            statement.executeUpdate("""
                    INSERT INTO meta_progress(user_id,ace_hits,selected_ace,ace_echo_hits,selected_queen,queen_full_ticks)
                    VALUES(7,1000,'KINETIC_ECHO',201,'IMMORTALITY',90000)
                    """);
        }
        var db = new AuthDatabase(file);
        try {
            var before = db.progress(7).block();
            assertEquals(KINETIC_ECHO, before.selectedAce());
            assertEquals(201, before.aceEchoHits());
            assertEquals(IMMORTALITY, before.selectedQueen());
            assertEquals(90000, before.queenFullTicks());
            assertTrue(before.unlocked(KINETIC_DISCS));
            assertFalse(before.unlocked(LAUNCH_CIRCUIT));
            var result = new MatchStatistics.AccountResult(7, 1, 1, 0, 0, 1, 0, 0,
                    0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 600, 1100, 160);
            var commit = db.recordMatch(List.of(result)).block().getFirst();
            assertEquals(List.of("SPIN_UP", "RETURN_TRIP", "FULL_LOADOUT"), commit.achievements());
            assertEquals(500, commit.progress().aceOrbitHits());
            assertEquals(1000, commit.progress().aceLaunchHits());
            assertEquals(150, commit.progress().aceFullSalvos());
            assertEquals(RETURN_TRAJECTORY, db.selectProgress(7, "RETURN_TRAJECTORY").block().selectedAce());
            assertEquals(CIRCULAR_SAW, db.selectProgress(7, "CIRCULAR_SAW").block().selectedAce());
        } finally { db.close(); }
    }
}
