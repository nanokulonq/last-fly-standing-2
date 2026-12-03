package game;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class MetaProgressTest {
    @TempDir Path temp;
    @Test void commitsAllMilestonesOnceCapsCountersAndPersistsFreelySwitchablePaths() {
        Path file = temp.resolve("meta.sqlite"); long id;
        try (var db = new Database(file)) {
            id = db.value.login("issuer", "fly", null).block().session().userId;
            long user = id;
            assertEquals(MetaProgress.State.EMPTY, db.value.progress(id).block());
            assertThrows(AuthFailure.class, () -> db.value.selectProgress(user, "SNOW").block());
            var delta = new MatchStatistics.AccountResult(id, 1, 1, 10, 0, 1, 180000, 10000);
            var commit = db.value.recordMatch(List.of(delta)).block().getFirst();
            assertEquals(List.of("FIRST_FROST", "FREEZING_RAY", "WINTER_RAY", "SNOW_THROWER", "SNOW_MASTER"), commit.achievements());
            assertTrue(db.value.recordMatch(List.of(delta)).block().getFirst().achievements().isEmpty());
            var progress = db.value.progress(id).block();
            assertEquals(180000, progress.slowTicks()); assertEquals(10000, progress.shots());
            assertEquals(MetaProgress.Node.SNOW_II, db.value.selectProgress(id, "SNOW_II").block().selected());
            assertEquals(MetaProgress.Node.WINTER_BEAM, db.value.selectProgress(id, "WINTER_BEAM").block().selected());
            assertEquals(MetaProgress.Node.FROST, db.value.selectProgress(id, "FROST").block().selected());
        }
        try (var db = new Database(file)) {
            assertEquals(10000, db.value.progress(id).block().shots());
            var login = db.value.login("issuer", "fly", null).block();
            var socket = db.value.attachSocket(login.session()).block();
            assertThrows(AuthFailure.class, () -> db.value.selectProgress(id, "BEAM").block());
            db.value.release(socket);
            assertEquals(MetaProgress.Node.BEAM, db.value.selectProgress(id, "BEAM").block().selected());
        }
    }
    private static class Database implements AutoCloseable {
        final AuthDatabase value; Database(Path path) { value = new AuthDatabase(path); }
        public void close() { value.close(); }
    }
    @Test void overlappingSlowsCountOncePerEnemyAndOnlyForTheStartingCryoflyUntilCaps() {
        Engine e = arena(MetaProgress.Node.TRAIL, 179998, 9999);
        var p = e.players.get(1); var cryo = (Cryo)p.kit;
        for (var target : e.targets.all()) { target.effects.stacks = 2; target.effects.frostOwner = 1; target.freeze(0, .5, 600); target.effects.freezeOwner = 1; }
        cryo.castQ(e, p, 400, 500);
        Cryo.collectSlowing(e); Cryo.collectSlowing(e);
        cryo.shoot(e, p); cryo.shoot(e, p);
        var result = e.statistics.accountResults().getFirst();
        assertEquals(2, result.slowTicks()); assertEquals(1, result.cryoShots()); assertFalse(e.statistics.tracksSlow(1));
        e.join(2, "Waiting", 202); e.statistics.cryoShot(2); e.statistics.slowed(2);
        assertEquals(1, e.statistics.accountResults().size());
        e.finish(Engine.State.DEFEAT); e.selectClass(1, "ACE"); EncounterTestSupport.startPlaying(e, 1);
        e.statistics.cryoShot(1); e.statistics.slowed(1);
        assertEquals(0, e.statistics.accountResults().getFirst().cryoShots()); assertEquals(0, e.statistics.accountResults().getFirst().slowTicks());
    }
    @Test void trailSlowsExpiresAndResetsWithoutStackingMist() {
        Engine e = arena(MetaProgress.Node.TRAIL, 30000, 0); var p = e.players.get(1); var c = (Cryo)p.kit;
        p.x = 300; p.y = 500; c.step(e, p);
        assertEquals(.5, c.targetScale(e, p, e.targets.all().getFirst()));
        c.castQ(e, p, 300, 500); assertEquals(.5, c.targetScale(e, p, e.targets.all().getFirst()));
        e.motionTick = 361; assertEquals(1, c.targetScale(e, p, e.targets.all().getFirst()));
        c.reset(e, p); assertEquals(36, Cryo.frameBytes(e));
    }
    @Test void continuousRayReplacesProjectilesAndPiercesOnlyOneTargetAtHalfDamage() {
        Engine e = arena(MetaProgress.Node.WINTER_BEAM, 180000, 0); var p = e.players.get(1);
        double damage = Classes.damage(e, p);
        e.classes.shoot(e, p);
        assertEquals(0, e.bullets.size());
        assertEquals(1000 - damage, e.targets.all().get(0).hp());
        assertEquals(1000 - damage * .5, e.targets.all().get(1).hp());
        assertEquals(1000, e.targets.all().get(2).hp());
        assertEquals(1, e.targets.all().getFirst().effects.stacks);
        assertEquals(1, e.statistics.accountResults().getFirst().cryoShots());
        assertDoesNotThrow(() -> e.snapshotFrame(true)); assertDoesNotThrow(() -> e.frame(false));
    }
    @Test void threeRicochetsAlternateTwoBossesAndOneRicochetStopsAfterSecondHit() {
        for (var node : List.of(MetaProgress.Node.SNOW, MetaProgress.Node.SNOW_II)) {
            Engine e = arena(node, 30000, 10000); var p = e.players.get(1);
            ((Target)e.targets.all().get(2)).enabled = false;
            double damage = Classes.damage(e, p); e.classes.shoot(e, p);
            for (int i = 0; i < 100; i++) { e.step(); e.frame(); }
            int hits = node == MetaProgress.Node.SNOW ? 1 : 2;
            assertEquals(1000 - hits * damage, e.targets.all().get(0).hp());
            assertEquals(1000 - hits * damage, e.targets.all().get(1).hp());
            assertTrue(e.bullets.isEmpty());
        }
    }
    @Test void ricochetNeedsAnotherEligibleTargetWithinFourHundredAndRejectsChangedLives() {
        Engine e = arena(MetaProgress.Node.SNOW_II, 30000, 10000); var p = e.players.get(1);
        ((Target)e.targets.all().get(1)).x = 1600; ((Target)e.targets.all().get(2)).enabled = false;
        e.classes.shoot(e, p); for (int i = 0; i < 30; i++) { e.step(); e.frame(); }
        assertTrue(e.bullets.isEmpty()); assertEquals(1000, e.targets.all().get(1).hp());
        ((Target)e.targets.all().get(1)).x = 500;
        e.classes.shoot(e, p);
        for (int i = 0; i < 30 && e.bullets.getFirst().ricochetTarget == null; i++) e.step();
        assertNotNull(e.bullets.getFirst().ricochetTarget);
        e.targets.all().get(1).nextStage(); e.step(); assertTrue(e.bullets.isEmpty());
    }
    static Engine arena(MetaProgress.Node node, long slow, long shots) {
        Engine e = new Engine(List.of(new Encounters.Definition("META", Encounter::new)));
        var p = e.join(1, "Cryofly", 101); p.progress = new MetaProgress.State(slow, shots, node);
        e.selectClass(1, "CRYO"); EncounterTestSupport.startPlaying(e, 1);
        p.x = 100; p.y = 500; p.angle = 0; p.aimX = 1000; p.aimY = 500; p.inputAt = System.nanoTime();
        return e;
    }
    static class Target extends CombatTarget {
        double x, health = 1000; boolean enabled = true;
        Target(int i) { super("META/" + i, Engine.HitBoss.values()[i]); x = 300 + 200 * i; }
        double x() { return x; } double y() { return 500; } double radiusX() { return 20; } double radiusY() { return 20; }
        double hp() { return health; } double maxHp() { return 1000; } boolean active() { return enabled; } boolean vulnerable() { return true; }
        double damage(double amount) { double loss = Math.min(health, Engine.round(amount)); health -= loss; return loss; }
    }
    static class Encounter implements BossEncounter {
        final Body body = new Body(); public Body body() { return body; }
        public String id() { return "META"; } public Engine.HitBoss primaryBoss() { return Engine.HitBoss.TIMUR; }
        public double maxHp(Engine e) { return 1000; }
        public List<CombatTarget> createTargets(Engine e) { var list = new ArrayList<CombatTarget>(); for (int i = 0; i < 3; i++) list.add(new Target(i)); return list; }
        public void reset(Engine e) { } public void clear(Engine e) { } public void step(Engine e) { }
        public boolean cinematic(Engine e) { return false; } public void advanceCutscene(Engine e) { }
        public boolean vulnerable(Engine e) { return true; } public boolean defeated(Engine e) { return false; }
        public Contact contact(Engine e, Engine.Bullet b, double x, double y) {
            double nearest = Double.POSITIVE_INFINITY; var boss = primaryBoss();
            for (var t : e.targets.all()) if (t.eligible()) {
                double entry = Engine.ellipseEntry((b.x-t.x())/20, (b.y-t.y())/20, (x-t.x())/20, (y-t.y())/20);
                if (entry < nearest) { nearest = entry; boss = t.presentation; }
            }
            return new Contact(boss, nearest);
        }
        public double damage(Engine e, Engine.HitBoss boss, double amount) { return e.targets.get(boss).damage(amount); }
    }
}
