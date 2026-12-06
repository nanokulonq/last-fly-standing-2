package game;

import org.junit.jupiter.api.Test;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;
import static game.EncounterTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class EncounterLifecycleTest {
    private static final Encounters.Definition TEST = new Encounters.Definition("ARENA_TEST", ArenaEncounter::new);

    private Engine arena(List<Encounters.Definition> definitions) {
        Engine e = new Engine(definitions, new Random(73)); e.join(1, "Host"); EncounterTestSupport.startPlaying(e, 1);
        e.pickups.nextHeart = e.pickups.nextUpgrade = 1e9;
        return e;
    }

    @Test void factoriesIsolateRoomsAndReuseEncounterSubsystemsAcrossMatches() {
        for (var definition : Encounters.ALL) {
            Engine a = arena(List.of(definition)), b = arena(List.of(definition));
            BossEncounter fight = a.encounter;
            var source = fight.hazards().getFirst();
            assertNotSame(fight, b.encounter); assertNotSame(a.body(), b.body());
            assertNotSame(source, b.encounter.hazards().getFirst());
            a.body().x = 123; a.body().hp = 1;
            if (fight instanceof TimurEncounter t) {
                t.tonguePhase = TimurEncounter.TonguePhase.CHASING; t.kickCooldown = .5;
                t.bruno.phase = Bruno.Phase.FIRING; t.rain.spawn(a, 100, 100, 0, 100);
                assertEquals(TimurEncounter.TonguePhase.IDLE, timur(b).tonguePhase);
                assertEquals(Bruno.Phase.DORMANT, timur(b).bruno.phase);
            } else if (fight instanceof KirillEncounter) {
                kirill(a).phase = Kirill.Phase.FINAL;
                kirill(a).hazards.spawnCoconut(a, 100, 100);
                assertEquals(Kirill.Phase.PREPARATION, kirill(b).phase);
            }
            assertEquals(ArenaBounds.CENTER_X, b.body().x); assertEquals(b.bossMaxHp(), b.body().hp);
            assertEquals(0, b.projectileCount());
            a.finish(Engine.State.DEFEAT); EncounterTestSupport.startPlaying(a, 1);
            assertSame(fight, a.encounter); assertSame(source, a.encounter.hazards().getFirst());
            assertEquals(a.bossMaxHp(), a.body().hp); assertEquals(0, a.projectileCount());
            if (fight instanceof TimurEncounter t) {
                assertEquals(TimurEncounter.Phase.OPENING, t.phase);
                assertEquals(TimurEncounter.TonguePhase.IDLE, t.tonguePhase); assertEquals(0, t.kickCooldown);
            } else if (fight instanceof KirillEncounter) assertEquals(Kirill.Phase.PREPARATION, kirill(a).phase);
        }
    }

    @Test void encounterOwnsArenaUpdatesBudgetAreaInteractionsAndSparseSnapshotLifecycle() {
        Engine e = arena(List.of(TEST)); ArenaEncounter fight = (ArenaEncounter)e.encounter;
        e.step(); Marker marker = fight.arena.active;
        assertEquals(101, marker.x); assertEquals(1, e.projectileCount());
        assertEquals(1, arenaUpdates(e.snapshotFrame()));
        assertEquals(1, arenaUpdates(e.snapshotFrame()));
        assertEquals(1, arenaUpdates(e.frame())); assertEquals(0, arenaUpdates(e.frame()));
        e.step(); assertEquals(102, marker.x); assertEquals(0, arenaUpdates(e.frame()));
        e.spawn(1, marker.x, marker.y, 0, 0, 1, 0);
        for (int i = 0; i < Engine.CAP; i++) e.spawn(0, 300, 300, 0, 0, 1, 0);
        assertEquals(Engine.CAP - 1, e.bullets.size()); assertEquals(Engine.CAP, e.projectileCount());
        e.hazards.affectArea(e, marker.x, marker.y, 1, ArenaHazards.RemovalCause.DISCHARGE);
        assertEquals(1, fight.arena.enemyShotsAtArea, "Encounter sources run before enemy-projectile removal");
        assertNull(fight.arena.active); assertEquals(Engine.CAP - 2, e.projectileCount());
        e.snapshotFrame(); assertEquals(1, fight.arena.removed);
        e.frame(); assertEquals(0, fight.arena.removed);
        e.finish(Engine.State.DEFEAT); e.lobby(1); EncounterTestSupport.startPlaying(e, 1); e.step();
        assertSame(fight, e.encounter); assertSame(marker, fight.arena.active);
        assertEquals(1, fight.arena.allocated);
        e.finish(Engine.State.DEFEAT); fight.clear(e); fight.clear(e);
        assertEquals(0, e.projectileCount()); assertNull(fight.arena.active);
    }

    @Test void lethalShotKeepsFinalImpactThroughEncounterCleanupAndAdvancesOnlyOnNextStep() {
        Engine e = arena(List.of(TEST)); ArenaEncounter fight = (ArenaEncounter)e.encounter;
        e.step(); e.frame(); int epoch = e.epoch;
        e.spawn(0, e.body().x, e.body().y, 0, 0, 1000, 0); e.step();
        assertTrue(e.waveCleared); assertEquals(1, e.wave); assertEquals(epoch, e.epoch);
        assertEquals(0, e.body().hp); assertNull(fight.arena.active); assertEquals(0, e.projectileCount());
        assertEquals(0, impactCount(e.snapshotFrame()));
        ByteBuffer finalFrame = impactSection(e.frame());
        assertEquals(1, finalFrame.getInt());
        finalFrame.position(finalFrame.position() + 16);
        assertEquals(100, finalFrame.getFloat());
        assertEquals(0, impactCount(e.frame()));
        chooseUpgrades(e); e.step(); finishCountdown(e); assertEquals(2, e.wave); assertEquals(epoch + 1, e.epoch); assertEquals(0, e.tick);
        assertSame(fight, e.encounter); assertEquals(100, e.body().hp);
        e.step(); assertEquals(1, fight.arena.allocated); assertNotNull(fight.arena.active);
    }

    @Test void thirdEncounterCyclesWithShippedFightsAndCleansItsOwnArenaBeforeEveryBoundary() {
        Engine e = arena(List.of(Encounters.TIMUR, TEST, Encounters.KIRILL));
        ArenaEncounter custom = null;
        for (int cycle = 0; cycle < 5; cycle++) {
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < 3; i++) {
                assertTrue(seen.add(e.encounter.id()));
                BossEncounter current = e.encounter;
                if (current instanceof ArenaEncounter a) {
                    if (custom == null) custom = a;
                    assertSame(custom, a); e.step(); assertEquals(1, e.projectileCount());
                } else if (current instanceof TimurEncounter t) {
                    t.phase = TimurEncounter.Phase.FINAL; t.bruno.hp = 0; t.bruno.defeat(e);
                    t.rain.spawn(e, 100, 100, 0, 100); t.turnstiles.spawn(e, 400, 400, 0, 0, 0);
                } else {
                    kirill(e).phase = Kirill.Phase.FINALE; kirill(e).hazards.spawnCoconut(e, 100, 100);
                }
                e.body().hp = 0; e.checkWaveClear();
                assertTrue(e.waveCleared); assertEquals(0, e.projectileCount());
                current.clear(e); assertEquals(0, e.projectileCount());
                int epoch = e.epoch; e.frame(); chooseUpgrades(e); e.step(); finishCountdown(e);
                assertEquals(epoch + 1, e.epoch); assertEquals(0, e.projectileCount());
            }
        }
        assertNotNull(custom); assertEquals(1, custom.arena.allocated);
    }

    private int arenaUpdates(byte[] bytes) {
        // The test-only section is last and always has a 16-byte header; the fixture has at most one marker.
        ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int at = bytes.length - 16;
        if (b.getInt(at) != ArenaEncounter.MAGIC) at -= 12;
        assertEquals(ArenaEncounter.MAGIC, b.getInt(at));
        return b.getInt(at + 8);
    }
    private ByteBuffer impactSection(byte[] bytes) {
        ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        b.position(76); int actors = b.getInt(); b.position(b.position() + actors * Engine.ACTOR_BYTES);
        int shots = b.getInt(); b.position(b.position() + shots * 33);
        int removed = b.getInt(); b.position(b.position() + removed * 4); return b;
    }
    private int impactCount(byte[] bytes) { return impactSection(bytes).getInt(); }

    private static final class Marker { double x, y; boolean announced; }
    /** A bounded source with its own pooled object and wire section, registered solely by its encounter. */
    private static final class TestArena implements ArenaHazards.Source {
        Marker active, pooled, retired;
        int allocated, removed, enemyShotsAtArea;
        void spawn(Engine e) {
            if (active != null || e.projectileCount() >= Engine.CAP) return;
            active = pooled; pooled = null;
            if (active == null) { active = new Marker(); allocated++; }
            active.x = active.y = 100; active.announced = false;
        }
        void step() { if (active != null) active.x++; }
        public int size() { return active == null ? 0 : 1; }
        public void affectArea(Engine e, double x, double y, double radius, ArenaHazards.RemovalCause cause) {
            enemyShotsAtArea = (int)e.bullets.stream().filter(shot -> shot.team == 1).count();
            if (active != null && Math.hypot(active.x-x, active.y-y) <= radius) endEncounter(e);
        }
        public void endEncounter(Engine e) { if (active != null) { retired = active; active = null; removed = 1; } }
        void reset(Engine e) { endEncounter(e); recycle(); }
        void recycle() { if (retired != null) { pooled = retired; retired = null; } removed = 0; }
        int updates(boolean snapshot) { return active != null && (snapshot || !active.announced) ? 1 : 0; }
        int bytes(boolean snapshot) { return 16 + updates(snapshot) * 12; }
        void frame(ByteBuffer out, boolean snapshot) {
            int updates = updates(snapshot);
            out.putInt(ArenaEncounter.MAGIC).putInt(size()).putInt(updates).putInt(snapshot ? 0 : removed);
            if (updates != 0) { out.putInt(1).putFloat((float)active.x).putFloat((float)active.y); if (!snapshot) active.announced = true; }
            if (!snapshot) recycle();
        }
    }
    private static final class ArenaEncounter implements BossEncounter {
        static final int MAGIC = 0x54455354;
        private final Body body = new Body();
        final TestArena arena = new TestArena();
        public String id() { return "ARENA_TEST"; }
        public Body body() { return body; }
        public Engine.HitBoss primaryBoss() { return Engine.HitBoss.TIMUR; }
        public double maxHp(Engine e) { return 100; }
        public List<ArenaHazards.Source> hazards() { return List.of(arena); }
        public void reset(Engine e) { arena.reset(e); }
        public void clear(Engine e) { arena.reset(e); }
        public boolean cinematic(Engine e) { return false; }
        public void advanceCutscene(Engine e) { }
        public boolean vulnerable(Engine e) { return body.hp > 0; }
        public boolean defeated(Engine e) { return body.hp <= 0; }
        public void step(Engine e) { if (e.tick == 1) arena.spawn(e); arena.step(); }
        public Contact contact(Engine e, Engine.Bullet shot, double nx, double ny) {
            return new Contact(primaryBoss(), Engine.ellipseEntry((shot.x-body.x)/50, (shot.y-body.y)/50, (nx-body.x)/50, (ny-body.y)/50));
        }
        public double damage(Engine e, Engine.HitBoss boss, double amount) {
            double actual = Math.min(body.hp, Engine.round(amount)); body.hp = Engine.round(body.hp - actual); return actual;
        }
        public int frameBytes(Engine e, int actors, boolean snapshot, double scale) { return arena.bytes(snapshot); }
        public void frame(Engine e, ByteBuffer out, int actors, boolean snapshot, double scale) { arena.frame(out, snapshot); }
    }
}
