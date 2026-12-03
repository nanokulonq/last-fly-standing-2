package game;

import static game.EncounterTestSupport.*;

import org.junit.jupiter.api.Test;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ProjectilesTest {
    // Test-only extension: class position four must not select empowered Volt's style four.
    enum TestClass {
        ACE(Projectiles.ACE), QUEEN(Projectiles.QUEEN), CRYO(Projectiles.ICE), VOLT(Projectiles.VOLT),
        FIFTH(new Projectiles.Definition(42, Projectiles.HitBehavior.NONE));
        final Projectiles.Definition projectile;
        TestClass(Projectiles.Definition projectile) { this.projectile = projectile; }
    }

    Engine arena(String kind) {
        Engine e = new Engine(List.of(Encounters.TIMUR));
        e.settings = new Settings(1000, 1, 2, 400, 500, 1000, 150, 1, 60, .1, 480);
        e.join(1, "Shooter"); e.join(2, "Observer"); e.selectClass(1, kind); EncounterTestSupport.startPlaying(e, 1);
        timur(e).rain.nextSpawn = timur(e).kickCooldown = timur(e).bossCooldown = 1e9;
        e.players.get(1).x = 500; e.players.get(1).y = 700;
        e.frame();
        return e;
    }

    record Styles(List<Integer> shots, List<Integer> hits) { }
    Styles styles(byte[] bytes) {
        ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        b.position(76); int actors = b.getInt(); b.position(b.position() + actors * Engine.ACTOR_BYTES);
        int shots = b.getInt(); b.position(b.position() + shots * 33);
        int removals = b.getInt(); b.position(b.position() + removals * 4);
        int hits = b.getInt(); b.position(b.position() + hits * 28);
        b.getInt(); b.getInt(); assertEquals(0, b.getInt()); assertEquals(0, b.getInt()); assertEquals(0, b.getInt());
        b.position(b.position() + Bruno.FRAME_BYTES + 4);
        assertEquals(Classes.FRAME_MAGIC, b.getInt()); assertEquals(actors, b.getInt());
        b.position(b.position() + actors * Classes.PLAYER_BYTES + 32);
        List<Integer> shotStyles = new ArrayList<>(), hitStyles = new ArrayList<>();
        for (int i = 0; i < shots; i++) shotStyles.add(b.getInt());
        for (int i = 0; i < hits; i++) hitStyles.add(b.getInt());
        return new Styles(shotStyles, hitStyles);
    }

    @Test void shippedIdsAndExplicitClassMappingsKeepWireCompatibility() {
        assertEquals(List.of(0, 1, 2, 3, 4), List.of(Projectiles.ACE.styleId(), Projectiles.QUEEN.styleId(),
                Projectiles.ICE.styleId(), Projectiles.VOLT.styleId(), Projectiles.EMPOWERED_VOLT.styleId()));
        for (var kind : Classes.ALL) {
            Engine e = arena(kind.name()); var p = e.players.get(1);
            assertEquals(kind.projectile(), Projectiles.sample(e, p));
            e.spawnOwned(p, p.x, p.y, 1);
            assertEquals(List.of(kind.projectile().styleId()), styles(e.snapshotFrame()).shots());
            assertEquals(List.of(kind.projectile().styleId()), styles(e.frame()).shots());
            assertTrue(styles(e.frame()).shots().isEmpty());
        }
    }

    @Test void fifthTestClassUsesItsDefinitionForFlightAndImpactInsteadOfItsOrdinal() {
        assertEquals(4, TestClass.FIFTH.ordinal());
        Engine e = arena("VOLT"); var p = e.players.get(1); ((Volt)p.kit).stacks = 10;
        e.spawnOwned(p, e.body().x, e.body().y, 1, TestClass.FIFTH.projectile);
        var shot = e.bullets.getFirst();
        assertEquals(42, shot.definition.styleId()); assertNotEquals(Projectiles.EMPOWERED_VOLT, shot.definition);
        assertEquals(List.of(42), styles(e.snapshotFrame()).shots());
        e.leave(1); e.step();
        var frame = styles(e.frame());
        assertEquals(List.of(42), frame.shots()); assertEquals(List.of(42), frame.hits());
        assertEquals(0, e.targets.primary().effects.stacks);
        assertTrue(styles(e.frame()).hits().isEmpty());
    }

    @Test void slimeBirthSnapshotAndDepartedOwnerImpactKeepTheirIndependentStyle() {
        Engine e = arena("SYMBIOTE"); var p = e.players.get(1);
        e.spawnOwned(p, e.body().x, e.body().y, 1);
        assertEquals(List.of(5), styles(e.snapshotFrame()).shots());
        e.leave(1); e.step();
        var frame = styles(e.frame());
        assertEquals(List.of(5), frame.shots()); assertEquals(List.of(5), frame.hits());
        assertTrue(styles(e.frame()).hits().isEmpty());
    }

    @Test void frostAndInertiaEligibilityFollowBirthDefinitionAfterOwnerChangesClass() {
        Engine e = arena("CRYO"); var p = e.players.get(1);
        e.spawnOwned(p, e.body().x, e.body().y, 1);
        p.kit = Classes.ACE.create(e.settings.classes(), e.motionTick);
        e.step();
        assertEquals(1, e.targets.primary().effects.stacks); assertEquals(0, ((Ace)p.kit).stacks);
        assertEquals(List.of(2), styles(e.frame()).hits());

        e.spawnOwned(p, e.body().x, e.body().y, 1);
        p.kit = Classes.CRYO.create(e.settings.classes(), e.motionTick);
        e.step();
        assertEquals(1, e.targets.primary().effects.stacks); assertEquals(List.of(0), styles(e.frame()).hits());
    }

    @Test void empoweredDamageStyleAndAccelerationSurviveSpendingResetAndDeparture() {
        Engine e = arena("VOLT"); var p = e.players.get(1); ((Volt)p.kit).stacks = 10;
        p.buff.flags |= Pickups.ACCELERATION;
        e.classes.shoot(e, p); var shot = e.bullets.getFirst(); double damage = shot.damage;
        Classes.hurt(e, p, 1); p.kit.reset(e.settings.classes(), e.motionTick); p.buff.flags = 0;
        e.leave(1);
        assertEquals(Projectiles.EMPOWERED_VOLT, shot.definition); assertEquals(damage, shot.damage); assertTrue(shot.acceleration);
        assertEquals(List.of(4), styles(e.snapshotFrame()).shots());
        shot.x = e.body().x; shot.y = e.body().y; e.step();
        assertEquals(List.of(4), styles(e.frame()).hits());
        assertEquals(0, e.targets.primary().effects.stacks);
    }

    @Test void pendingBirthsKeepDefinitionsUntilEncodingAndReusedShotsResetThem() {
        Engine e = arena("VOLT"); var p = e.players.get(1); ((Volt)p.kit).stacks = 10; p.buff.flags |= Pickups.ACCELERATION;
        e.spawnOwned(p, -100, 700, 1); var retired = e.bullets.getFirst(); e.step();
        p.kit = Classes.CRYO.create(e.settings.classes(), e.motionTick); p.buff.flags = 0;
        e.spawnOwned(p, p.x, p.y, 1); assertNotSame(retired, e.bullets.getFirst());
        assertEquals(List.of(4, 2), styles(e.frame()).shots());
        e.spawnOwned(p, p.x, p.y, 1); var reused = e.bullets.getLast();
        assertSame(retired, reused); assertEquals(Projectiles.ICE, reused.definition); assertFalse(reused.acceleration);
        assertEquals(List.of(2), styles(e.frame()).shots());
    }
}
