package game;

import static game.EncounterTestSupport.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class CombatTargetsTest {
    private Engine arena(String kind, double dischargeDamage) throws Exception {
        Engine e = new Engine(List.of(definition(3)));
        var json = new ObjectMapper();
        ObjectNode settings = json.valueToTree(Settings.defaults());
        ((ObjectNode) settings.get("classes")).put("voltDischargeDamage", dischargeDamage);
        e.settings = json.treeToValue(settings, Settings.class);
        e.join(1, "Tester"); e.selectClass(1, kind); EncounterTestSupport.startPlaying(e, 1);
        e.pickups.nextHeart = e.pickups.nextUpgrade = 1e9;
        return e;
    }

    private TestTarget target(Engine e, int i) { return (TestTarget) e.targets.all().get(i); }

    @Test void swarmStrikeChoosesTheNearestEligibleEnemyAndNeverRedirectsFromAnOccupiedTarget() throws Exception {
        Engine e = arena("QUEEN", 0);
        var p = e.players.get(1);
        var queen = (Queen) p.kit;
        var protectedTarget = target(e, 0);
        var nearest = target(e, 1);
        var other = target(e, 2);
        protectedTarget.x = 100;
        protectedTarget.vulnerable = false;
        nearest.x = 300;
        other.x = 800;
        p.x = protectedTarget.x;
        p.y = protectedTarget.y();

        e.skill(1, e.epoch, "Q", other.x, other.y());
        assertTrue(nearest.swarm.active(e.motionTick));
        assertFalse(protectedTarget.swarm.active(e.motionTick));
        assertFalse(other.swarm.active(e.motionTick));
        queen.qReady = 0;
        queen.brood = 3;
        e.skill(1, e.epoch, "Q", other.x, other.y());
        assertEquals(3, queen.brood);
        assertEquals(0, queen.qReady);
        assertFalse(other.swarm.active(e.motionTick));
        p.x = other.x;
        e.skill(1, e.epoch, "Q", nearest.x, nearest.y());
        assertTrue(other.swarm.active(e.motionTick));
    }

    @Test void interruptionDispatchWorksForArbitraryTargetsAndOnlyAtSafeBoundaries() throws Exception {
        Engine e = arena("VOLT", 0); var p = e.players.get(1); p.x = p.y = 500;
        ((Volt)p.kit).discharge(e, p, 0, p.x, p.y);
        for (int i = 0; i < 3; i++) {
            assertFalse(e.targets.canAct(target(e, i)));
            assertEquals(0, target(e, i).interruptions);
        }
        e.classes.flushReactions(e);
        for (int i = 0; i < 3; i++) assertEquals(1, target(e, i).interruptions);
        e.motionTick = 30; ((Volt)p.kit).discharge(e, p, 0, p.x, p.y); e.classes.flushReactions(e);
        for (int i = 0; i < 3; i++) assertEquals(1, target(e, i).interruptions);
        e.motionTick = 90; ((Volt)p.kit).discharge(e, p, 0, p.x, p.y);
        target(e, 1).nextStage(); e.classes.flushReactions(e);
        assertEquals(2, target(e, 0).interruptions); assertEquals(1, target(e, 1).interruptions);
        assertEquals(2, target(e, 2).interruptions);
    }

    @Test void cryoConsumesThreeIndependentStackPoolsWithOneCooldownRegardlessOfAimAndDistance() throws Exception {
        Engine e = arena("CRYO", 0);
        int[] stacks = {10, 4, 1};
        for (int i = 0; i < 3; i++) target(e, i).effects.stacks = stacks[i];
        e.players.get(1).x = 1800; e.players.get(1).y = 1000;
        e.skill(1, e.epoch, "E", 0, 0);
        for (int i = 0; i < 3; i++) {
            TestTarget t = target(e, i);
            assertEquals(Engine.round(t.maxHp() * (1 - stacks[i] * .01)), t.hp());
            assertEquals(0, t.effects.stacks);
            assertEquals(Math.min(1, stacks[i] * .1), t.effects.freezePower);
            assertEquals(300, t.effects.freezeUntil);
        }
        assertEquals(e.settings.classes().eTicks(Classes.CRYO), e.players.get(1).kit.eReady);
        assertFalse(e.waveCleared);
        e.statistics.finish();
        assertEquals(210, e.statistics.results().getFirst().damage());
    }

    @Test void cryoResolvesAThreeTargetLethalCastBeforeClearingTheWave() throws Exception {
        Engine e = arena("CRYO", 0);
        for (int i = 0; i < 3; i++) { target(e, i).health = 1; target(e, i).effects.stacks = 10; }
        e.skill(1, e.epoch, "E", 0, 0);
        assertTrue(e.waveCleared);
        for (CombatTarget t : e.targets.all()) { assertEquals(0, t.hp()); assertEquals(0, t.effects.stacks); }
        assertEquals(Engine.State.PLAYING, e.state);
    }

    @Test void cryoRejectsEmptyInactiveProtectedAndDeadTargetsWithoutSpendingTheirStacks() throws Exception {
        Engine e = arena("CRYO", 0);
        for (CombatTarget t : e.targets.all()) t.effects.stacks = 5;
        target(e, 0).active = false; target(e, 1).vulnerable = false; target(e, 2).health = 0;
        e.skill(1, e.epoch, "E", 1000, 500);
        assertEquals(0, e.players.get(1).kit.eReady);
        for (CombatTarget t : e.targets.all()) assertEquals(5, t.effects.stacks);
        target(e, 2).health = 3000; target(e, 2).effects.stacks = 0;
        e.skill(1, e.epoch, "E", 1000, 500);
        assertEquals(0, e.players.get(1).kit.eReady);
        target(e, 1).vulnerable = true;
        e.skill(1, e.epoch, "E", 0, 0);
        assertEquals(1900, target(e, 1).hp());
        assertEquals(5, target(e, 0).effects.stacks);
    }

    @Test void frostHitsMeltMistFreezeAndClockRemaindersBelongToTheirTarget() throws Exception {
        Engine e = arena("CRYO", 0);
        var shot = new Engine.Bullet(); shot.definition = Projectiles.ICE; shot.owner = 1;
        e.classes.hit(e, shot, target(e, 0), 1);
        e.motionTick = 30;
        e.classes.hit(e, shot, target(e, 1), 1);
        e.classes.hit(e, shot, target(e, 2), 0);
        e.motionTick = 60; e.classes.step(e);
        assertEquals(0, target(e, 0).effects.stacks);
        assertEquals(1, target(e, 1).effects.stacks);
        assertEquals(0, target(e, 2).effects.stacks);
        target(e, 0).x = 100; target(e, 1).x = 700; target(e, 2).x = 1400;
        e.skill(1, e.epoch, "Q", 100, 500);
        assertEquals(.5, e.classes.scale(e, target(e, 0)));
        assertEquals(.97, e.classes.scale(e, target(e, 1)));
        assertEquals(1, e.classes.scale(e, target(e, 2)));
        assertTrue(e.classes.advance(e, target(e, 0)));
        assertTrue(e.classes.advance(e, target(e, 1)));
        assertTrue(e.classes.advance(e, target(e, 2)));
        assertEquals(0, target(e, 0).effects.remainder);
        assertEquals(0, target(e, 1).effects.remainder);
        e.pickups.slowUntil = 360;
        assertFalse(e.classes.advance(e, target(e, 0)));
        assertFalse(e.classes.advance(e, target(e, 1)));
        assertEquals(.5, target(e, 0).effects.remainder);
        assertEquals(.5, target(e, 1).effects.remainder);
        target(e, 2).effects.freezeUntil = 360; target(e, 2).effects.freezePower = 1;
        assertEquals(0, e.classes.scale(e, target(e, 2)));
        assertEquals(.485, e.classes.scale(e, target(e, 1)));
    }

    @Test void voltStunsThreeTargetsAndDefersAllDamageUntilCollisionTraversalEnds() throws Exception {
        for (boolean reactive : new boolean[] {false, true}) {
            Engine e = arena("VOLT", 12.3); var p = e.players.get(1);
            p.x = p.y = 500;
            for (int i = 0; i < 3; i++) target(e, i).effects.stacks = i + 1;
            ((Volt)p.kit).discharge(e, p, reactive ? 0 : 1, p.x, p.y);
            for (int i = 0; i < 3; i++) {
                TestTarget t = target(e, i);
                assertTrue(e.targets.stunned(t));
                assertEquals(i + 1, t.effects.stacks);
                assertEquals(t.maxHp() - (reactive ? 0 : 12.3), t.hp(), 1e-9);
            }
            e.classes.flushReactions(e);
            for (CombatTarget t : e.targets.all()) assertEquals(t.maxHp() - 12.3, t.hp(), 1e-9);
            e.classes.flushReactions(e);
            for (CombatTarget t : e.targets.all()) assertEquals(t.maxHp() - 12.3, t.hp(), 1e-9);
        }
    }

    @Test void stunRadiusEligibilityRefreshAndExpiryDoNotOverwriteOtherTargetEffects() throws Exception {
        Engine e = arena("VOLT", 0); var p = e.players.get(1);
        p.x = p.y = 500;
        target(e, 0).x = 710; // Radius 200 touches the target's ten-unit half width.
        target(e, 1).x = 710.01;
        target(e, 1).effects.stacks = 3;
        target(e, 1).effects.freezePower = .4; target(e, 1).effects.freezeUntil = 300;
        ((Volt)p.kit).discharge(e, p, 0, p.x, p.y);
        assertTrue(e.targets.stunned(target(e, 0)));
        assertFalse(e.targets.stunned(target(e, 1)));
        assertTrue(e.targets.stunned(target(e, 2)));
        e.motionTick = 30; target(e, 0).active = false;
        ((Volt)p.kit).discharge(e, p, 0, p.x, p.y);
        assertEquals(60, target(e, 0).effects.stunUntil);
        assertEquals(90, target(e, 2).effects.stunUntil);
        assertEquals(3, target(e, 1).effects.stacks);
        assertEquals(.4, target(e, 1).effects.freezePower);
        e.motionTick = 60;
        assertFalse(e.targets.stunned(target(e, 0)));
        assertTrue(e.targets.stunned(target(e, 2)));
        e.motionTick = 90;
        assertFalse(e.targets.stunned(target(e, 2)));
        target(e, 0).active = true; target(e, 0).vulnerable = false; target(e, 2).health = 0;
        ((Volt)p.kit).discharge(e, p, 0, p.x, p.y);
        assertFalse(e.targets.stunned(target(e, 0)));
        assertFalse(e.targets.stunned(target(e, 2)));
    }

    @Test void nukeUsesAnEqualRandomChoiceAmongThreeTargetsAndFiltersEligibility() throws Exception {
        Engine e = arena("ACE", 0); var p = e.players.get(1);
        Pickups pickups = new Pickups(new Random(25)); Random expected = new Random(25);
        int[] counts = new int[3];
        for (int i = 0; i < 3000; i++) {
            p.x = i % 2 == 0 ? 20 : 1900;
            pickups.apply(e, p, Pickups.Kind.NUKE);
            int choice = expected.nextInt(3); counts[choice]++;
            assertSame(target(e, choice), pickups.nukes.getFirst().target);
            pickups.nukes.clear();
        }
        for (int count : counts) assertTrue(count > 900 && count < 1100);
        target(e, 0).active = false; target(e, 1).vulnerable = false;
        pickups.apply(e, p, Pickups.Kind.NUKE);
        assertSame(target(e, 2), pickups.nukes.getFirst().target);
        pickups.nukes.clear(); target(e, 2).health = 0;
        pickups.apply(e, p, Pickups.Kind.NUKE); assertTrue(pickups.nukes.isEmpty());
    }

    @Test void nukeTracksOnlyItsSelectedIdentityAndCannotDamageARevivedOrReplacedTarget() throws Exception {
        for (boolean replace : new boolean[] {false, true}) {
            Engine e = arena("ACE", 0);
            target(e, 1).active = target(e, 2).active = false;
            e.pickups.apply(e, e.players.get(1), Pickups.Kind.NUKE);
            Pickups.Nuke n = e.pickups.nukes.getFirst(); TestTarget old = target(e, 0);
            old.x = 800; old.y = 600;
            e.motionTick = 1; e.pickups.step(e);
            assertEquals(800, n.x); assertEquals(600, n.y);
            if (replace) {
                e.targets.beginEncounter(); assertEquals(old.id, target(e, 0).id);
                assertNotSame(old, target(e, 0));
            } else {
                old.health = 0; old.nextStage(); old.health = old.maxHp(); old.x = 1200;
                target(e, 1).active = target(e, 2).active = true;
            }
            e.motionTick = n.land; e.pickups.step(e);
            assertTrue(n.applied); assertSame(old, n.target);
            assertEquals(800, n.x);
            for (CombatTarget t : e.targets.all()) assertEquals(t.maxHp(), t.hp());
        }
    }

    @Test void nukeDamagesTheThirdTargetsOwnWaveMaximumAndCreditsItsCollector() throws Exception {
        Engine e = arena("ACE", 0);
        target(e, 0).vulnerable = target(e, 1).vulnerable = false;
        e.pickups.apply(e, e.players.get(1), Pickups.Kind.NUKE);
        Pickups.Nuke n = e.pickups.nukes.getFirst();
        assertSame(target(e, 2), n.target);
        target(e, 2).x = 1200;
        e.motionTick = n.land; e.pickups.step(e);
        assertEquals(1200, n.x); assertEquals(2400, target(e, 2).hp());
        assertEquals(1000, target(e, 0).hp()); assertEquals(2000, target(e, 1).hp());
        e.statistics.finish(); assertEquals(600, e.statistics.results().getFirst().damage());
    }

    @Test void deferredVoltDamageIsBoundToEachIndividualLifeAndIsClearedOnRestart() throws Exception {
        Engine e = arena("VOLT", 10); var p = e.players.get(1); p.x = p.y = 500;
        ((Volt)p.kit).discharge(e, p, 0, p.x, p.y);
        target(e, 0).nextStage();
        e.classes.flushReactions(e);
        assertEquals(1000, target(e, 0).hp());
        assertEquals(1990, target(e, 1).hp()); assertEquals(2990, target(e, 2).hp());
        ((Volt)p.kit).discharge(e, p, 0, p.x, p.y);
        String identity = target(e, 0).id;
        e.finish(Engine.State.DEFEAT); EncounterTestSupport.startPlaying(e, 1);
        assertEquals(identity, target(e, 0).id);
        e.classes.flushReactions(e);
        for (CombatTarget t : e.targets.all()) {
            assertEquals(t.maxHp(), t.hp()); assertEquals(0, t.effects.stunUntil);
            assertEquals(0, t.effects.stacks); assertEquals(0, t.effects.freezeUntil);
        }
    }

    @Test void returningToAnEarlierStageCannotMakeAnOldBombCurrentAgain() throws Exception {
        Engine e = new Engine(List.of(Encounters.TIMUR)); e.join(1, "Tester"); EncounterTestSupport.startPlaying(e, 1);
        e.pickups.apply(e, e.players.get(1), Pickups.Kind.NUKE);
        Pickups.Nuke n = e.pickups.nukes.getFirst();
        timur(e).enter(e, TimurEncounter.Phase.TURNSTILES); timur(e).enter(e, TimurEncounter.Phase.OPENING);
        e.motionTick = n.land; e.pickups.step(e);
        assertEquals(e.bossMaxHp(), e.body().hp);
    }

    @Test void targetRegistryHasAFiniteCapacity() {
        Engine e = new Engine(List.of(definition(CombatTargets.LIMIT + 1))); e.join(1, "Tester");
        assertThrows(IllegalArgumentException.class, () -> EncounterTestSupport.startPlaying(e, 1));
    }

    private static final class TestTarget extends CombatTarget {
        int interruptions;
        @Override void interruptAttacks(Engine e, int now) { interruptions++; }
        double x, y = 500, health;
        final double maximum;
        boolean active = true, vulnerable = true;
        TestTarget(int i) {
            super("TEST/" + i, Engine.HitBoss.values()[i % Engine.HitBoss.values().length]);
            x = 500 + i * 40; health = maximum = (i + 1) * 1000;
        }
        double x() { return x; }
        double y() { return y; }
        double radiusX() { return 10; }
        double radiusY() { return 20; }
        double hp() { return health; }
        double maxHp() { return maximum; }
        boolean active() { return active; }
        boolean vulnerable() { return vulnerable; }
        double damage(double amount) {
            double actual = Math.min(health, Engine.round(amount)); health = Engine.round(health - actual); return actual;
        }
        // A logical ID may compare equal across replacements; pending attacks still require the same object.
        @Override public boolean equals(Object other) { return other instanceof TestTarget t && id.equals(t.id); }
        @Override public int hashCode() { return id.hashCode(); }
    }

    private static Encounters.Definition definition(int count) {
        return new Encounters.Definition("TEST", () -> new TestEncounter(count));
    }
    private static final class TestEncounter implements BossEncounter {
        private final int count;
        private final Body body = new Body();
        TestEncounter(int count) { this.count = count; }
        public Body body() { return body; }
        public double maxHp(Engine e) { return e.combat().timurHp(); }
        public String id() { return "TEST"; }
        public Engine.HitBoss primaryBoss() { return Engine.HitBoss.TIMUR; }
        public List<CombatTarget> createTargets(Engine e) {
            var targets = new ArrayList<CombatTarget>();
            for (int i = 0; i < count; i++) targets.add(new TestTarget(i));
            return targets;
        }
        public void reset(Engine e) { }
        public void clear(Engine e) { }
        public boolean cinematic(Engine e) { return false; }
        public void advanceCutscene(Engine e) { }
        public boolean vulnerable(Engine e) { return true; }
        public boolean defeated(Engine e) { return e.targets.all().stream().allMatch(t -> t.hp() <= 0); }
        public void step(Engine e) { }
        public Contact contact(Engine e, Engine.Bullet shot, double nx, double ny) {
            return new Contact(primaryBoss(), Double.POSITIVE_INFINITY);
        }
        public double damage(Engine e, Engine.HitBoss boss, double amount) { throw new AssertionError("Use the selected target."); }
    }
}
