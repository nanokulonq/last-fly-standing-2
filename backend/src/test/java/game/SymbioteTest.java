package game;

import static game.EncounterTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.ByteBuffer;
import java.util.Map;

class SymbioteTest {
    @Test void multiplePlayersCanSelectSymbioteAndKeepSelectionAcrossRestart() {
        Engine e = new Engine(List.of(Encounters.TIMUR));
        for (int id = 1; id <= Engine.MAX_PLAYERS; id++) { e.join(id, "Fly " + id); e.selectClass(id, "SYMBIOTE"); }
        EncounterTestSupport.startPlaying(e, 1);
        assertThrows(IllegalArgumentException.class, () -> e.selectClass(1, "ACE"));
        e.surrender(1); EncounterTestSupport.startPlaying(e, 1);
        for (var p : e.players.values()) {
            assertEquals(Classes.SYMBIOTE, p.kit.kind);
            assertEquals(4, p.kit.kind.wireId());
            assertEquals(0, p.kit.qReady); assertEquals(0, p.kit.eReady);
        }
    }

    @Test void slimeDealsOrdinaryDamageWithoutFrostAfterOwnerDeparture() {
        Engine e = new Engine(List.of(Encounters.TIMUR));
        e.join(1, "Symbiote"); e.join(2, "Observer"); e.selectClass(1, "SYMBIOTE"); EncounterTestSupport.startPlaying(e, 1);
        var p = e.players.get(1);
        timur(e).rain.nextSpawn = timur(e).kickCooldown = timur(e).bossCooldown = 1e9;
        double x = p.x, y = p.y, stamina = p.stamina;
        assertEquals(x, p.x); assertEquals(y, p.y); assertEquals(stamina, p.stamina);
        assertEquals(0, p.kit.qReady); assertEquals(0, p.kit.eReady);
        assertEquals(0, p.kit.qUntil); assertEquals(0, p.kit.eUntil);
        assertEquals(1, Classes.speed(e, p)); assertEquals(e.settings.playerRate(), Classes.rate(e, p));
        assertEquals(e.settings.playerDamage(), Classes.damage(e, p));
        double hp = e.body().hp;
        e.spawnOwned(p, e.body().x, e.body().y, 2);
        var shot = e.bullets.getFirst(); assertEquals(Projectiles.SLIME, shot.definition);
        assertEquals(5, shot.definition.styleId());
        // A birth keeps its style and plain hit behavior after its owner leaves.
        e.leave(1); e.step();
        assertEquals(hp - 2, e.body().hp); assertEquals(0, e.targets.primary().effects.stacks);
    }

    Engine arena(int count) { return arena(count, Map.of()); }
    Engine arena(int count, Map<String, Double> patch) {
        Engine e = new Engine(List.of(Encounters.TIMUR));
        try {
            var json = new ObjectMapper(); ObjectNode settings = json.valueToTree(Settings.defaults());
            ObjectNode classes = (ObjectNode) settings.get("classes"); patch.forEach(classes::put);
            e.settings = json.treeToValue(settings, Settings.class);
        } catch (Exception ex) { throw new AssertionError(ex); }
        for (int id = 1; id <= count; id++) e.join(id, "Fly " + id);
        e.selectClass(1, "SYMBIOTE"); EncounterTestSupport.startPlaying(e, 1);
        timur(e).rain.nextSpawn = timur(e).kickCooldown = timur(e).bossCooldown = e.pickups.nextHeart = e.pickups.nextUpgrade = 1e9;
        return e;
    }
    Symbiote kit(Engine e) { return (Symbiote)e.players.get(1).kit; }
    void q(Engine e) { e.skill(1, e.epoch, "Q", e.body().x, e.body().y); }
    void link(Engine e) { e.skill(1, e.epoch, "E", 0, 0); }
    double hit(Engine e, double amount, int owner) { return e.targets.damage(e.targets.primary(), e.targets.primary().life(), amount, -owner, 5, owner); }

    @Test void lifeForceUsesOtherCurrentRoundMembersIncludingFallenAndSamplesWeaponBirth() {
        Engine e = arena(5); var p = e.players.get(1); p.hp = 1;
        assertEquals(1, Classes.damage(e, p));
        e.players.get(2).hp = 0; assertEquals(1.5, Classes.damage(e, p));
        e.players.get(3).hp = e.players.get(4).hp = 5; assertEquals(2, Classes.damage(e, p));
        p.hp = 10; e.join(6, "Waiting"); assertEquals(2, Classes.damage(e, p));
        e.classes.shoot(e, p); var shot = e.bullets.getFirst(); assertEquals(2, shot.damage);
        for (var ally : e.players.values()) ally.hp = 10;
        assertEquals(1, Classes.damage(e, p)); assertEquals(2, shot.damage);
        Engine solo = arena(1); assertEquals(1, Classes.damage(solo, solo.players.get(1)));
    }

    @Test void customPassiveThresholdAndHeartHealingIncludeBoundaryButNeverReviveOrOverheal() {
        Engine e = arena(5, Map.of("symbioteMaxDamageBonusPercent", 200d, "symbioteFullBonusTeamHealthPercent", 25d,
                "symbioteHeartHeal", 3d, "symbioteAllyHeartHeal", 2d, "symbioteHeartRadius", 100d));
        var p = e.players.get(1); p.x = p.beforeX = 500; p.y = p.beforeY = 500; p.hp = 9;
        for (int id = 2; id <= 5; id++) { var ally = e.players.get(id); ally.hp = 5; ally.x = 600; ally.y = 500; }
        e.players.get(3).x = 600.01; e.players.get(4).hp = 0; e.players.get(5).hp = 10;
        assertEquals(2.333333333333, Classes.damage(e, p), 1e-9);
        e.pickups.apply(e, p, Pickups.Kind.HEART);
        assertEquals(10, p.hp); assertEquals(7, e.players.get(2).hp); assertEquals(5, e.players.get(3).hp);
        assertEquals(0, e.players.get(4).hp); assertEquals(10, e.players.get(5).hp);
        assertTrue(p.kit.canCollectHeart(e, p));
        e.pickups.spawn(e, Pickups.Kind.HEART, p.x, p.y); e.pickups.step(e);
        assertEquals(9, e.players.get(2).hp); assertTrue(e.pickups.drops.isEmpty());
        e.players.get(2).hp = 10; assertFalse(p.kit.canCollectHeart(e, p));
        e.pickups.apply(e, e.players.get(3), Pickups.Kind.HEART); assertEquals(6, e.players.get(3).hp);
    }

    @Test void markCostsHealthThroughProtectionButRejectsLethalCostsAndMissingTargets() {
        Engine e = arena(2); var p = e.players.get(1); p.hp = 1;
        q(e); assertEquals(0, kit(e).qReady); assertNull(kit(e).mark);
        p.hp = 1.1; p.buff.ghostUntil = 100; p.buff.flags = Pickups.REWIND;
        q(e); assertEquals(.1, p.hp); assertEquals(1200, kit(e).qReady); assertEquals(300, kit(e).qUntil);
        assertEquals(Pickups.REWIND, p.buff.flags); assertEquals(1, kit(e).incomingDamage(e, p, null));
        assertEquals(2, hit(e, 1, 2));
        q(e); assertEquals(.1, p.hp);
        e.motionTick = 300; assertEquals(1, hit(e, 1, 2));
        e.motionTick = 1200; e.body().hp = 0; q(e); assertEquals(1200, kit(e).qReady); assertEquals(.1, p.hp);
    }

    @Test void markChoosesNearestEligibleBossDoesNotStackAndEndsAtStageOrCasterDeath() {
        Engine e = arena(2); var p = e.players.get(1); var gem = timur(e).bruno;
        timur(e).enter(e, TimurEncounter.Phase.FINAL); gem.phase = Bruno.Phase.COOLDOWN; gem.hp = 100;
        e.players.get(2).kit = Classes.SYMBIOTE.create(e.settings.classes(), e.motionTick);
        e.skill(1, e.epoch, "Q", gem.x, gem.y); e.skill(2, e.epoch, "Q", gem.x, gem.y);
        assertSame(e.targets.get(Engine.HitBoss.BRUNO), kit(e).mark);
        assertEquals(1, hit(e, 1, 1));
        var target = kit(e).mark; assertEquals(2, e.targets.damage(target, target.life(), 1, 1, 5, 1));
        target.nextStage(); assertEquals(1, e.classes.incomingDamage(e, target));
        kit(e).qReady = 0; q(e); assertEquals(2, e.classes.incomingDamage(e, e.targets.primary()));
        Classes.hurt(e, p, p.hp); assertEquals(1, e.classes.incomingDamage(e, e.targets.primary()));
    }

    @Test void linkSelectsNearestLivingAllyAndHealsBothWaysFromActualDamageIncludingFractionalHits() {
        Engine e = arena(3); var p = e.players.get(1); var ally = e.players.get(2);
        ally.x = p.x + 10; ally.y = p.y; e.players.get(3).hp = 0;
        p.hp = ally.hp = 1; link(e);
        assertEquals(2, kit(e).allyId); assertEquals(600, kit(e).eUntil); assertEquals(3600, kit(e).eReady);
        assertEquals(4, hit(e, 4, 2)); assertEquals(3, p.hp); assertEquals(1, ally.hp);
        hit(e, 2, 1); assertEquals(2, ally.hp);
        hit(e, .1, 2); assertEquals(3, p.hp); hit(e, .1, 2); assertEquals(3.1, p.hp);
        timur(e).bruno.phase = Bruno.Phase.COMPLETE;
        e.body().hp = 1; assertEquals(1, hit(e, 100, 2)); assertEquals(3.6, p.hp);
    }

    @Test void linkDoesNotHealFromProtectionZeroDamageOrDeadOwnersAndBreaksImmediatelyOnDeathOrDeparture() {
        Engine e = arena(2); var p = e.players.get(1); var ally = e.players.get(2); p.hp = 1;
        link(e); e.classes.dealtDamage(e, 2, 0); assertEquals(1, p.hp);
        timur(e).bruno.phase = Bruno.Phase.COOLDOWN; timur(e).bruno.hp = 100;
        assertEquals(0, hit(e, 10, 2)); assertEquals(1, p.hp);
        timur(e).bruno.phase = Bruno.Phase.COMPLETE;
        Classes.hurt(e, ally, ally.hp); assertEquals(0, kit(e).allyId);
        ally.hp = 10; e.classes.dealtDamage(e, 2, 4); assertEquals(1, p.hp);
        kit(e).eReady = 0; link(e); e.leave(2); assertEquals(0, kit(e).allyId); assertEquals(0, kit(e).eUntil);
        kit(e).eReady = 0; link(e); assertEquals(0, kit(e).eReady);
    }

    @Test void snapshotPreservesStateAndSuppressesHealHistoryWhileDeltasConsumeOnceAndResetKeepsCooldownsFresh() {
        Engine e = arena(2); var p = e.players.get(1); p.hp = 5; q(e); link(e); e.pickups.apply(e, p, Pickups.Kind.HEART);
        for (boolean sectioned : new boolean[]{false, true}) assertTrue(e.snapshotFrame(sectioned).length > 0);
        ByteBuffer snapshot = FrameSectionsTest.section(e.snapshotFrame(true), FrameSections.SYMBIOTE);
        assertEquals(Symbiote.MAGIC, snapshot.getInt()); assertEquals(1, snapshot.getInt());
        snapshot.position(8 + Symbiote.STATE_BYTES); assertEquals(0, snapshot.getInt());
        ByteBuffer delta = FrameSectionsTest.section(e.frame(true), FrameSections.SYMBIOTE);
        assertEquals(1, delta.getInt(8 + Symbiote.STATE_BYTES));
        assertEquals(0, FrameSectionsTest.section(e.frame(true), FrameSections.SYMBIOTE).getInt(8 + Symbiote.STATE_BYTES));
        e.surrender(1); EncounterTestSupport.startPlaying(e, 1); assertEquals(0, kit(e).qReady); assertEquals(0, kit(e).eReady);
        assertNull(kit(e).mark); assertEquals(0, kit(e).allyId); assertEquals(0, e.classes.symbiote.size);
    }

    @Test void markedIcyShotsAndDeepFreezeKeepIndependentFrostAndFreezeState() {
        Engine e = arena(2); var cryo = e.players.get(2);
        cryo.kit = Classes.CRYO.create(e.settings.classes(), e.motionTick);
        q(e); e.spawnOwned(cryo, e.body().x, e.body().y, 1); e.step();
        assertEquals(e.bossMaxHp() - 2, e.body().hp); assertEquals(1, e.targets.primary().effects.stacks);
        assertTrue(kit(e).marked(e, e.targets.primary()));
        e.targets.primary().effects.stacks = 10;
        e.skill(2, e.epoch, "E", 0, 0);
        assertEquals(Engine.round(e.bossMaxHp() * .8 - 2), e.body().hp); assertTrue(e.targets.primary().effects.frozen(e.motionTick));
        assertTrue(kit(e).marked(e, e.targets.primary()));
        assertEquals(2, hit(e, 1, 1)); assertTrue(e.targets.primary().effects.frozen(e.motionTick));
    }

    @Test void expiredLinksStopHealingAndSaturatedCosmeticEventsNeverBlockHpRestoration() {
        Engine e = arena(2); var p = e.players.get(1); p.hp = 1; link(e);
        e.motionTick = 600; hit(e, 2, 2); assertEquals(1, p.hp);
        e.classes.step(e); assertEquals(0, kit(e).allyId); assertEquals(0, kit(e).eUntil);
        var events = e.classes.symbiote;
        for (int i = 0; i < 300; i++) events.heal(1, 1, i, 1, 2);
        assertEquals(Symbiote.EFFECT_LIMIT, events.size);
        var first = events.heals[0]; e.pickups.apply(e, p, Pickups.Kind.HEART); assertEquals(3, p.hp);
        assertEquals(Symbiote.EFFECT_LIMIT, events.size);
        e.frame(); assertEquals(0, events.size); events.heal(1, 1, 1, 1, 2);
        assertSame(first, events.heals[0]);
    }
}
