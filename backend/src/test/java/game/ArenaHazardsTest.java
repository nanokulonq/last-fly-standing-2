package game;

import static game.EncounterTestSupport.*;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Random;

import static game.ArenaHazards.RemovalCause.*;
import static org.junit.jupiter.api.Assertions.*;

class ArenaHazardsTest {
    /** A bounded test-only rectangle, deliberately intersected by its edge rather than its center. */
    private static final class TestHazard implements ArenaHazards.Source {
        boolean active;
        double x, y;
        ArenaHazards.RemovalCause removedBy;

        void spawn(double x, double y) { this.x = x; this.y = y; active = true; removedBy = null; }
        @Override public int size() { return active ? 1 : 0; }
        @Override public void affectArea(Engine e, double x, double y, double radius, ArenaHazards.RemovalCause cause) {
            double dx = Math.max(0, Math.abs(x - this.x) - 10), dy = Math.max(0, Math.abs(y - this.y) - 10);
            if (active && (cause == DISCHARGE || cause == DECOY) && dx * dx + dy * dy <= radius * radius) {
                active = false; removedBy = cause;
            }
        }
        @Override public void endEncounter(Engine e) { active = false; removedBy = ENCOUNTER_END; }
    }

    private Engine arena(TestHazard hazard) {
        Engine e = new Engine(List.of(Encounters.TIMUR), new Random(1), hazard);
        e.join(1, "Volt"); e.selectClass(1, "VOLT"); EncounterTestSupport.startPlaying(e, 1);
        timur(e).rain.nextSpawn = timur(e).bossCooldown = timur(e).kickCooldown = e.pickups.nextHeart = e.pickups.nextUpgrade = 1e9;
        return e;
    }

    @Test void newSourceReceivesBlinkReactiveDischargeAndDecoyWithoutConsumerChanges() {
        TestHazard hazard = new TestHazard(); Engine e = arena(hazard); var p = e.players.get(1);
        hazard.spawn(1210, 800);
        e.skill(1, e.epoch, "Q", 999, 800); assertTrue(hazard.active);
        p.kit.qReady = 0;
        e.skill(1, e.epoch, "Q", 1000, 800);
        assertFalse(hazard.active); assertEquals(DISCHARGE, hazard.removedBy);

        hazard.spawn(1210, 800); ((Volt)p.kit).stacks = 2;
        Classes.hurt(e, p, 1);
        assertTrue(hazard.active); // No mutation during the collision traversal delivering damage.
        e.classes.flushReactions(e);
        assertFalse(hazard.active); assertEquals(DISCHARGE, hazard.removedBy);

        hazard.spawn(1230, 800);
        e.pickups.apply(e, p, Pickups.Kind.DECOY);
        e.motionTick = p.buff.decoyUntil - 1; e.pickups.step(e); assertTrue(hazard.active);
        e.motionTick++; e.pickups.step(e);
        assertFalse(hazard.active); assertEquals(DECOY, hazard.removedBy);
    }

    @Test void registeredSourcesParticipateInSharedBudgetAndLifecycleCleanup() {
        TestHazard hazard = new TestHazard(); Engine e = arena(hazard);
        hazard.spawn(100, 100);
        for (int i = 0; i < Engine.CAP; i++) e.spawn(0, 300, 300, 0, 0, 1, 0);
        assertEquals(Engine.CAP, e.projectileCount()); assertEquals(Engine.CAP - 1, e.bullets.size());
        e.finish(Engine.State.DEFEAT);
        assertFalse(hazard.active); assertEquals(ENCOUNTER_END, hazard.removedBy); assertEquals(0, e.projectileCount());
        EncounterTestSupport.startPlaying(e, 1); hazard.spawn(100, 100);
        timur(e).phase = TimurEncounter.Phase.FINAL; timur(e).bruno.phase = Bruno.Phase.COMPLETE; timur(e).bruno.hp = e.body().hp = 0;
        e.checkWaveClear();
        assertTrue(e.waveCleared); assertFalse(hazard.active); assertEquals(ENCOUNTER_END, hazard.removedBy);
        hazard.spawn(100, 100); chooseUpgrades(e); e.step(); finishCountdown(e); assertFalse(hazard.active); // Fresh wave boundary.
        e.finish(Engine.State.DEFEAT); hazard.spawn(100, 100); e.lobby(1); assertFalse(hazard.active);
    }

    @Test void areaInteractionsCannotMasqueradeAsHitsOrEncounterCleanup() {
        TestHazard hazard = new TestHazard(); Engine e = arena(hazard); hazard.spawn(100, 100);
        assertThrows(IllegalArgumentException.class, () -> e.hazards.affectArea(e, 100, 100, 200, HIT));
        assertThrows(IllegalArgumentException.class, () -> e.hazards.affectArea(e, 100, 100, 200, ENCOUNTER_END));
        assertTrue(hazard.active);
    }

    @Test void encounterCleanupSilentlyRetiresEveryKirillKindWithoutCoconutOutcomes() {
        Engine e = new Engine(List.of(Encounters.KIRILL)); e.join(1, "Fly"); EncounterTestSupport.startPlaying(e, 1);
        var p = e.players.get(1); p.x = 300; p.y = 800; double hp = p.hp;
        var flights = kirill(e).hazards;
        for (var kind : KirillHazards.Kind.values()) {
            var f = flights.spawnCoconut(e, p.x, p.y);
            f.kind = kind; f.y = f.oldY = p.y; f.variant = 1; f.mock = true;
        }
        e.frame();
        e.hazards.endEncounter(e);
        assertEquals(0, e.projectileCount()); assertEquals(hp, p.hp); assertEquals(0, p.pullUntil);
        e.snapshotFrame();
        ByteBuffer out = ByteBuffer.allocate(flights.frameBytes(false, 1)).order(ByteOrder.LITTLE_ENDIAN);
        flights.frame(e, out, false, 1); out.flip();
        assertEquals(0, out.getInt()); assertEquals(0, out.getInt());
        assertEquals(KirillHazards.Kind.values().length, out.getInt());
        for (int i = 0; i < KirillHazards.Kind.values().length; i++) out.getInt();
        assertEquals(0, out.getInt()); // No blast, pull, motivation or extra keyboard.
    }

    @Test void reactiveAreaWaitsUntilEnemyProjectileTraversalFinishes() {
        TestHazard hazard = new TestHazard(); Engine e = arena(hazard); var p = e.players.get(1);
        p.x = p.beforeX = 300; p.y = p.beforeY = 800; ((Volt)p.kit).stacks = 10;
        for (int i = 0; i < 3; i++) e.spawn(1, p.x, p.y, 0, 0, 1, 0);
        e.spawn(1, p.x + 100, p.y, 0, 0, 1, 0);
        e.spawn(1, 1700, 800, 0, 0, 1, 0); int distant = e.bullets.getLast().id;
        hazard.spawn(510, 800);
        assertDoesNotThrow(e::step);
        assertEquals(7, p.hp); assertEquals(4, ((Volt)p.kit).stacks);
        assertEquals(List.of(distant), e.bullets.stream().map(b -> b.id).toList());
        assertFalse(hazard.active); assertEquals(DISCHARGE, hazard.removedBy);
        assertFalse(((Volt)p.kit).dischargeClearPending);
    }

    @Test void areaRemovalRetainsBirthObjectsUntilDeltaEncodingAndSnapshotsDoNotConsumeIt() {
        TestHazard hazard = new TestHazard(); Engine e = arena(hazard);
        var arrow = timur(e).rain.spawn(e, 400, 800, 0, 0); int arrowId = arrow.id;
        e.spawn(1, 400, 800, 0, 0, 1, 0); var bullet = e.bullets.getLast(); int bulletId = bullet.id;
        e.hazards.affectArea(e, 400, 800, 200, DECOY);
        var freshArrow = timur(e).rain.spawn(e, 400, 800, 0, 0);
        e.spawn(1, 400, 800, 0, 0, 1, 0);
        assertNotSame(arrow, freshArrow); assertNotSame(bullet, e.bullets.getLast());
        e.snapshotFrame();
        assertEquals(arrowId, arrow.id); assertEquals(bulletId, bullet.id);
        ByteBuffer rain = ByteBuffer.allocate(timur(e).rain.frameBytes(false)).order(ByteOrder.LITTLE_ENDIAN);
        timur(e).rain.frame(rain, e.motionTick, false); rain.flip();
        rain.position(16 + rain.getInt(12) * ArrowRain.RECORD_BYTES);
        assertEquals(1, rain.getInt()); assertEquals(arrowId, rain.getInt());
        ByteBuffer frame = ByteBuffer.wrap(e.frame()).order(ByteOrder.LITTLE_ENDIAN);
        int shots = 80 + frame.getInt(76) * Engine.ACTOR_BYTES;
        assertEquals(2, frame.getInt(shots)); // Retired birth and fresh birth keep distinct IDs.
        assertEquals(bulletId, frame.getInt(shots + 4));
        frame.position(shots + 4 + 2 * 33);
        assertEquals(1, frame.getInt()); assertEquals(bulletId, frame.getInt());
    }
}
