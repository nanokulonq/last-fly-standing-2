package game;

import static game.EncounterTestSupport.*;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ClassRegistryTest {
    /** An additional registration, with its own state and every extension callback. */
    private static final class Probe extends FlyClass {
        static final ClassDefinition DEFINITION = new ClassDefinition("PROBE", 17, 2,
                new Projectiles.Definition(42, Projectiles.HitBehavior.NONE), Probe::new, s -> 7, s -> .1, s -> .2);
        final List<String> events = new ArrayList<>();
        int resource, resets, shotsAtHook, ghostAtHook, frostAtHit;
        double staminaAtDash, hpAtHurt, damageTaken;
        Probe() { super(DEFINITION); }
        @Override void resetState(ClassSettings settings, int now) { resource = 0; resets++; events.add("reset"); }
        @Override void step(Engine e, Engine.Player p) { resource++; events.add("step"); }
        @Override void dash(Engine e, Engine.Player p) { staminaAtDash = p.stamina; events.add("dash"); }
        @Override void shoot(Engine e, Engine.Player p) {
            shotsAtHook = e.bullets.size(); ghostAtHook = p.buff.ghostUntil; events.add("shoot");
        }
        @Override void hit(Engine e, Engine.Player p, Engine.Bullet shot, CombatTarget target, long life, double actual) {
            frostAtHit = target.effects.stacks; events.add("hit");
        }
        @Override void hurt(Engine e, Engine.Player p, double actual) {
            hpAtHurt = p.hp; damageTaken = actual; events.add("hurt");
        }
        @Override void died(Engine e, Engine.Player p) {
            assertTrue(qUntil > e.motionTick); events.add("died"); super.died(e, p);
        }
        @Override void castQ(Engine e, Engine.Player p, double x, double y) {
            qReady = e.motionTick + e.settings.classes().qTicks(kind); qUntil = e.motionTick + 60; events.add("Q");
        }
        @Override void castE(Engine e, Engine.Player p, double x, double y) {
            eReady = e.motionTick + e.settings.classes().eTicks(kind); eUntil = e.motionTick + 60; events.add("E");
        }
        @Override void flushReactions(Engine e, Engine.Player p) { events.add("flush"); }
        @Override double speed(Engine e, Engine.Player p) { return 1.25; }
        @Override double dashCost(Engine e, Engine.Player p) { return .5; }
        @Override double regen(Engine e, Engine.Player p) { return 2; }
        @Override double damage(Engine e, Engine.Player p) { return 3; }
        @Override double rate(Engine e, Engine.Player p) { return 1000; }
        @Override double targetScale(Engine e, Engine.Player p, CombatTarget target) { return .8; }
        @Override void resources(ByteBuffer out) { out.putInt(resource).putInt(0).putInt(0); }
    }

    private Engine room() {
        var definitions = new ArrayList<>(Classes.ALL); definitions.add(Probe.DEFINITION);
        Engine e = new Engine(List.of(Encounters.TIMUR), new Random(1), new Classes(definitions));
        e.settings = new Settings(1000, 1, 2, 400, 500, 1000, 150, 1, 60, .1, 480);
        e.join(1, "First"); e.join(2, "Second"); e.selectClass(1, "PROBE");
        return e;
    }
    private Engine arena() {
        Engine e = room(); EncounterTestSupport.startPlaying(e, 1);
        timur(e).rain.nextSpawn = timur(e).kickCooldown = timur(e).bossCooldown = e.pickups.nextHeart = e.pickups.nextUpgrade = 1e9;
        var p = e.players.get(1); p.x = p.beforeX = 400; p.y = p.beforeY = 800;
        ((Probe)p.kit).events.clear();
        return e;
    }

    @Test void fifthClassUsesAllModifiersAndRealDashAndShootingDispatchInTheOriginalOrder() {
        Engine e = arena(); var p = e.players.get(1); Probe kit = (Probe)p.kit;
        assertEquals(100, Classes.rate(e, p)); assertEquals(21, Classes.damage(e, p));
        assertEquals(.8, e.classes.scale(e, e.targets.primary()));
        p.stamina = 50; p.buff.coffeeUntil = 100;
        e.input(1, e.epoch, 1, 1, 0, 1800, 800, false); e.step();
        assertEquals(400 + 400 * 1.25 * Engine.DT, p.x, 1e-9);
        assertEquals(50 + 10 * 2 * 2 * Engine.DT, p.stamina, 1e-9);
        kit.events.clear(); p.stamina = 100; p.buff.ghostUntil = 100;
        e.input(1, e.epoch, 2, 1, 0, 1800, 800, true, true); e.step();
        assertEquals(List.of("step", "dash", "shoot", "shoot", "flush", "flush"), kit.events);
        assertEquals(100 + 10 * 2 * 2 * Engine.DT - 25, kit.staminaAtDash, 1e-9);
        assertEquals(2, kit.shotsAtHook); assertEquals(70, kit.ghostAtHook);
        for (var shot : e.bullets) { assertEquals(42, shot.definition.styleId()); assertEquals(21, shot.damage); }
        kit.events.clear(); e.input(1, e.epoch, 3, 0, 0, 1800, 800, false, true); e.step();
        assertFalse(kit.events.contains("dash"));
        e.snapshotFrame(); assertFalse(kit.events.contains("shoot"));
    }

    @Test void fifthClassCastsThroughSharedGatesAndSamplesItsCooldownMetadata() {
        Engine e = arena(); var p = e.players.get(1); Probe kit = (Probe)p.kit;
        e.skill(1, e.epoch - 1, "Q", 0, 0); e.skill(1, e.epoch, "unknown", 0, 0);
        assertTrue(kit.events.isEmpty());
        e.skill(1, e.epoch, "Q", 0, 0); e.skill(1, e.epoch, "E", 0, 0);
        e.skill(1, e.epoch, "Q", 0, 0); e.skill(1, e.epoch, "E", 0, 0);
        assertEquals(List.of("Q", "E"), kit.events); assertEquals(6, kit.qReady); assertEquals(12, kit.eReady);
        e.motionTick = 6; e.skill(1, e.epoch, "Q", 0, 0);
        assertEquals(List.of("Q", "E", "Q"), kit.events);
        timur(e).bruno.phase = Bruno.Phase.INTRO; e.motionTick = 12;
        e.skill(1, e.epoch, "E", 0, 0); e.step();
        assertEquals(List.of("Q", "E", "Q"), kit.events);
    }

    @Test void birthHitBehaviorRunsBeforeTheLivingOwnersHookAndSurvivesDeparture() {
        Engine e = arena(); var p = e.players.get(1); Probe kit = (Probe)p.kit;
        var shot = new Engine.Bullet(); shot.owner = p.id; shot.definition = Projectiles.ICE;
        e.classes.hit(e, shot, e.targets.primary(), 0); assertTrue(kit.events.isEmpty());
        e.classes.hit(e, shot, e.targets.primary(), 1);
        assertEquals(List.of("hit"), kit.events); assertEquals(1, kit.frostAtHit);
        p.hp = 0; e.classes.hit(e, shot, e.targets.primary(), 1);
        assertEquals(2, e.targets.primary().effects.stacks); assertEquals(1, kit.events.size());
        e.leave(1); e.classes.hit(e, shot, e.targets.primary(), 1);
        assertEquals(3, e.targets.primary().effects.stacks); assertEquals(1, kit.events.size());
    }

    @Test void fifthClassFiresAndHitsThroughTheOrdinarySimulationAndKeepsItsBirthDefinitionAfterLeaving() {
        Engine e = arena(); var p = e.players.get(1); Probe kit = (Probe)p.kit;
        e.spawnOwned(p, e.body().x, e.body().y, Classes.damage(e, p)); e.step();
        assertTrue(kit.events.contains("hit")); assertEquals(e.bossMaxHp() - 21, e.body().hp);
        e.spawnOwned(p, e.body().x, e.body().y, Classes.damage(e, p)); var shot = e.bullets.getLast();
        e.leave(1); e.step();
        assertEquals(42, shot.definition.styleId()); assertEquals(e.bossMaxHp() - 42, e.body().hp);
        e.statistics.finish(); assertEquals(42, e.statistics.results().getFirst().damage());
    }

    @Test void damageCallbackReceivesActualRoundedLossIncludingLethalBeforeDeathCleanup() {
        Engine e = arena(); var p = e.players.get(1); Probe kit = (Probe)p.kit;
        assertFalse(Classes.hurt(e, p, .01)); assertTrue(kit.events.isEmpty());
        p.hp = 1; e.pickups.remember(e); p.buff.flags |= Pickups.REWIND;
        assertFalse(Classes.hurt(e, p, 5)); assertTrue(kit.events.isEmpty());
        p.hp = 5; assertTrue(Classes.hurt(e, p, .34));
        assertEquals(4.7, kit.hpAtHurt); assertEquals(.3, kit.damageTaken);
        e.skill(1, e.epoch, "Q", 0, 0); p.forcedUntil = 100;
        assertTrue(Classes.hurt(e, p, 100));
        assertEquals(0, kit.hpAtHurt); assertEquals(4.7, kit.damageTaken);
        assertEquals(List.of("hurt", "Q", "hurt", "died"), kit.events);
        assertEquals(0, kit.qUntil); assertEquals(0, p.forcedUntil);
        kit.events.clear(); e.classes.flushReactions(e);
        assertEquals(List.of("flush"), kit.events);
    }

    @Test void registrationLimitsIncludeWaitingMembersAndReleaseOnChangeOrDeparture() {
        Engine e = room(); e.selectClass(2, "PROBE"); e.join(3, "Third");
        e.players.get(2).inRound = false;
        assertThrows(IllegalArgumentException.class, () -> e.selectClass(3, "PROBE"));
        assertEquals(Classes.ACE, e.players.get(3).kit.kind);
        e.selectClass(1, "PROBE"); // An owner's own reservation does not count twice.
        e.selectClass(2, "ACE"); e.selectClass(3, "PROBE");
        assertNotSame(e.players.get(1).kit, e.players.get(3).kit);
        e.leave(3); e.selectClass(2, "PROBE");
        assertThrows(IllegalArgumentException.class, () -> e.selectClass(1, null));
    }

    @Test void resetUsesTheExistingImplementationAndWireAdapterDoesNotConsumeState() {
        Engine e = arena(); var p = e.players.get(1); Probe kit = (Probe)p.kit;
        kit.resource = 19; kit.qReady = 90; kit.eUntil = 80;
        ByteBuffer b = ByteBuffer.allocate(e.classes.frameBytes(2, 0, 0)).order(ByteOrder.LITTLE_ENDIAN);
        e.classes.frame(e, b, 2);
        assertEquals(b.capacity(), b.position()); assertEquals(17, b.getInt(12)); assertEquals(19, b.getInt(16));
        e.snapshotFrame(); e.frame(); assertEquals(19, kit.resource);
        int resets = kit.resets; e.finish(Engine.State.DEFEAT);
        assertSame(kit, p.kit); assertEquals(resets + 1, kit.resets); assertEquals(0, kit.resource);
        assertEquals(0, kit.qReady); assertEquals(0, kit.eUntil);
        EncounterTestSupport.startPlaying(e, 1); assertSame(kit, p.kit); assertEquals(resets + 2, kit.resets);
        kit.resource = 7; p.hp = 0;
        e.pickups.apply(e, e.players.get(2), Pickups.Kind.REVIVE);
        assertSame(kit, p.kit); assertEquals(resets + 3, kit.resets); assertEquals(0, kit.resource);
        e.waveCleared = true; e.step(); assertEquals(resets + 4, kit.resets);
        e.finish(Engine.State.DEFEAT); e.lobby(1); assertEquals(resets + 6, kit.resets);
    }

    @Test void registryRejectsDuplicateNamesAndWireIds() {
        var duplicate = new ArrayList<>(Classes.ALL); duplicate.add(Classes.ACE);
        assertThrows(IllegalArgumentException.class, () -> new Classes(duplicate));
        var alias = new ClassDefinition("ALIAS", 0, 1, Projectiles.ACE, Ace::new, s -> 1, s -> 1, s -> 1);
        duplicate.set(duplicate.size() - 1, alias);
        assertThrows(IllegalArgumentException.class, () -> new Classes(duplicate));
        assertThrows(IllegalArgumentException.class, () -> alias.create(ClassSettings.defaults(), 0));
    }
}
