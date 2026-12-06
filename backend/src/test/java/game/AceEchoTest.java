package game;

import static game.MetaProgress.Node.*;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AceEchoTest {
    @TempDir Path temp;

    private Engine arena(MetaProgress.Node node, double roll) {
        var rng = new Random() { @Override public double nextDouble() { return roll; } };
        var e = new Engine(List.of(new Encounters.Definition("META", MetaProgressTest.Encounter::new)), rng);
        var p = e.join(1, "Ace Fly", 101);
        p.progress = new MetaProgress.State(0, 0, FROST, 0, 0, 0, LIFE_FORCE, 0, 0, CAPACITOR, 0, 0, 0, node);
        EncounterTestSupport.startPlaying(e, 1);
        p.x = 100; p.y = 500; p.aimX = 0; p.aimY = 500;
        return e;
    }

    private ByteBuffer frame(Engine e) {
        int count = AceEcho.frameCount(e);
        ByteBuffer data = ByteBuffer.allocate(8 + AceEcho.RECORD_BYTES * count).order(ByteOrder.LITTLE_ENDIAN);
        AceEcho.frame(e, data, count);
        return data;
    }

    @Test void dashCreatesOneAutonomousEchoAtItsOriginWithLiveWeaponStatsAndFixedExpiry() {
        var e = arena(KINETIC_ECHO, 1);
        var p = e.players.get(1);
        e.input(p.id, e.epoch, 1, -1, 0, 0, 500, false, true);
        e.step();
        assertTrue(p.x < 100);
        assertEquals(1, AceEcho.frameCount(e));
        ByteBuffer copy = frame(e);
        assertEquals(e.motionTick + 180, copy.getInt(16));
        assertEquals(100, copy.getFloat(24));
        assertEquals(500, copy.getFloat(28));
        assertEquals(0, copy.getFloat(32), 1e-8);
        var shot = e.bullets.getFirst();
        assertSame(Projectiles.ACE_ECHO, shot.definition);
        assertEquals(15, e.settings.classes().aceEchoDamagePercent());
        assertEquals(Engine.round(Classes.damage(e, p) * .15), shot.damage);
        assertTrue(shot.vx > 0);
        assertEquals(p.id, shot.owner);
        assertEquals(1, e.statistics.accountResults().getFirst().aceDashes());
        p.kit.dash(e, p);
        assertEquals(1, AceEcho.frameCount(e));
        assertNotEquals(copy.getInt(8), frame(e).getInt(8));
        assertEquals(p.x, frame(e).getFloat(24), .001);
        e.motionTick += 180;
        assertEquals(0, AceEcho.frameCount(e));
    }

    @Test void echoUsesTheRoomDamageShareOnItsOwnersUpgradedWeaponOnly() throws Exception {
        var e = arena(KINETIC_ECHO, 1);
        var p = e.players.get(1);
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        e.settings = SettingsPatch.read(json, json.readTree("""
                {"playerDamage":10,"classes":{"aceEchoDamagePercent":35}}
                """), e.settings);
        p.upgrades.stacks[Upgrades.Card.HEAVY_CALIBER.ordinal()] = 2;
        p.kit.dash(e, p);
        p.kit.aimWeapon(e, p);
        e.classes.shoot(e, p);
        assertEquals(35, e.settings.classes().aceEchoDamagePercent());
        assertEquals(Engine.round(Classes.damage(e, p) * .35), e.bullets.getFirst().damage);
        assertEquals(Engine.round(Classes.damage(e, p)), e.bullets.getLast().damage);
    }

    @Test void echoCadenceUsesCurrentInertiaAndCardsWithoutTheOverloadMultiplier() throws Exception {
        record Cadence(int inertia, boolean overload, int shots) { }
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        var settings = json.readTree("""
                {"playerRate":5,"classes":{"aceOverloadRate":4}}
                """);
        for (var cadence : List.of(new Cadence(4, false, 16), new Cadence(10, false, 21), new Cadence(10, true, 21))) {
            var e = arena(KINETIC_ECHO, 1);
            var p = e.players.get(1);
            var ace = (Ace)p.kit;
            e.settings = SettingsPatch.read(json, settings, e.settings);
            p.upgrades.stacks[Upgrades.Card.QUICK_FEET.ordinal()] = 2;
            ace.dash(e, p);
            ace.stacks = cadence.inertia();
            ace.stackUntil = e.motionTick + 121;
            if (cadence.overload()) ace.castE(e, p, p.x, p.y);
            for (int tick = 0; tick < 120; tick++) {
                e.motionTick++;
                ace.step(e, p);
                ace.aimWeapon(e, p);
            }
            assertEquals(cadence.shots(), e.bullets.stream().filter(shot -> shot.definition == Projectiles.ACE_ECHO).count());
            if (cadence.overload()) {
                assertTrue(ace.overload(e));
                assertEquals(5 * 1.16 * 1.8 * 4, Classes.rate(e, p), 1e-8);
            }
        }
    }

    @Test void eachCoordinatedHitUsesOneRollAndOwnedEchoesCannotExceedTen() {
        for (double roll : List.of(.09999, .10)) {
            var e = arena(COORDINATED_VOLLEY_II, roll);
            var p = e.players.get(1);
            var direct = new Engine.Bullet(); direct.owner = p.id;
            var echo = new Engine.Bullet(); echo.owner = p.id; echo.definition = Projectiles.ACE_ECHO;
            e.classes.hit(e, direct, e.targets.primary(), 0);
            assertEquals(0, AceEcho.frameCount(e));
            e.classes.hit(e, direct, e.targets.primary(), 1);
            assertEquals(roll < .10 ? 1 : 0, AceEcho.frameCount(e));
            e.classes.hit(e, echo, e.targets.primary(), 1);
            assertEquals(roll < .10 ? 2 : 0, AceEcho.frameCount(e));
            for (int i = 0; i < 5; i++) p.kit.dash(e, p);
            assertEquals(roll < .10 ? 7 : 5, AceEcho.frameCount(e));
            for (int i = 0; i < 20; i++) e.classes.hit(e, echo, e.targets.primary(), 1);
            assertEquals(roll < .10 ? 10 : 5, AceEcho.frameCount(e));
            for (int i = 0; i < 10; i++) p.kit.dash(e, p);
            assertEquals(10, AceEcho.frameCount(e));
            var stats = e.statistics.accountResults().getFirst();
            assertEquals(1, stats.aceHits());
            assertEquals(21, stats.aceEchoHits());
        }
    }

    @Test void coordinatedVolleyOneKeepsUpToFourDashEchoesAndDirectHitsUseTheMotionWindow() {
        var e = arena(COORDINATED_VOLLEY, 0);
        var p = e.players.get(1);
        p.kit.dash(e, p);
        p.x += 40;
        p.kit.dash(e, p);
        assertEquals(2, AceEcho.frameCount(e));
        assertEquals(100, frame(e).getFloat(24));
        var direct = new Engine.Bullet(); direct.owner = p.id;
        e.motionTick += 119;
        e.classes.hit(e, direct, e.targets.primary(), 1);
        e.motionTick++;
        e.classes.hit(e, direct, e.targets.primary(), 1);
        assertEquals(1, e.statistics.accountResults().getFirst().aceDashHits());
        assertEquals(2, AceEcho.frameCount(e));
        for (int i = 0; i < 5; i++) p.kit.dash(e, p);
        assertEquals(4, AceEcho.frameCount(e));
        assertEquals(100, frame(e).getFloat(24));
        e.motionTick += 60;
        p.kit.dash(e, p);
        assertEquals(3, AceEcho.frameCount(e));
    }

    @Test void partingGiftKeepsFourDecoysUntilDestroyedAndFreesTheirSlots() {
        var e = arena(PARTING_GIFT, 1);
        var p = e.players.get(1);
        p.kit.dash(e, p);
        int id = e.pickups.decoyTarget(e, 125, 500);
        var copy = e.pickups.target(e, id);
        assertNotNull(copy);
        assertEquals(AceEcho.targetId(frame(e).getInt(8)), id);
        assertEquals(0, frame(e).getInt(16));
        assertEquals(Upgrades.maxHp(e, p) * .1, copy.hp);
        p.x = 200;
        for (int i = 0; i < 5; i++) p.kit.dash(e, p);
        e.motionTick += 600;
        p.kit.dash(e, p);
        assertEquals(4, AceEcho.frameCount(e));
        assertEquals(id, e.pickups.decoyTarget(e, 125, 500));
        p.kit.aimWeapon(e, p);
        assertEquals(e.motionTick, frame(e).getInt(20));
        var flights = new MentorTorpedoes();
        flights.spawn(e, copy.x, copy.y, 0, id);
        flights.step(e);
        assertEquals(0, flights.size());
        assertTrue(copy.hp < Upgrades.maxHp(e, p) * .1);
        Classes.hurt(e, copy, 1000);
        assertNull(e.pickups.target(e, id));
        assertEquals(3, AceEcho.frameCount(e));
        p.kit.dash(e, p);
        assertEquals(4, AceEcho.frameCount(e));
        e.join(2, "Waiting");
        e.leave(p.id);
        assertEquals(0, e.pickups.decoyTarget(e, 200, 500));
    }

    @Test void v7ProgressSurvivesEchoMigrationAndNewMilestonesCapAndUnlockIndependently() throws Exception {
        Path file = temp.resolve("echo.sqlite");
        String url = "jdbc:sqlite:" + file;
        org.flywaydb.core.Flyway.configure().dataSource(url, null, null).locations("classpath:db/migration").target("7").load().migrate();
        try (var c = DriverManager.getConnection(url); var s = c.createStatement()) {
            s.executeUpdate("INSERT INTO users(id,telegram_issuer,telegram_sub,created_at,last_login_at) VALUES(7,'issuer','player',1,1)");
            s.executeUpdate("INSERT INTO meta_progress(user_id,ace_hits,selected_ace,selected_volt) VALUES(7,2000,'AUTO_AIM','BREAKDOWN')");
        }
        var db = new AuthDatabase(file);
        try {
            var before = db.progress(7).block();
            assertEquals(AUTO_AIM, before.selectedAce());
            assertEquals(BREAKDOWN, before.selectedVolt());
            assertEquals(0, before.aceDashes());
            assertThrows(AuthFailure.class, () -> db.selectProgress(7, "KINETIC_ECHO").block());
            var result = new MatchStatistics.AccountResult(7, 1, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1100, 1100, 2100);
            var commit = db.recordMatch(List.of(result)).block().getFirst();
            assertEquals(List.of("ELUSIVE", "FLYBY_FIRE", "TWO_POSITIONS", "CHANGE_POSITION"), commit.achievements());
            assertEquals(1000, commit.progress().aceDashes());
            assertEquals(1000, commit.progress().aceDashHits());
            assertEquals(2000, commit.progress().aceEchoHits());
            assertTrue(db.recordMatch(List.of(result)).block().getFirst().achievements().isEmpty());
            db.selectProgress(7, "COORDINATED_VOLLEY_II").block();
            var after = db.selectProgress(7, "PARTING_GIFT").block();
            assertEquals(PARTING_GIFT, after.selectedAce());
            assertEquals(BREAKDOWN, after.selectedVolt());
        } finally { db.close(); }
    }
}
