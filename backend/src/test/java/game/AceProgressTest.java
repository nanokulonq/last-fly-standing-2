package game;

import static game.MetaProgress.Node.*;
import static game.Upgrades.Card.*;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.List;
import java.util.Arrays;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AceProgressTest {
    @TempDir Path temp;

    private Engine arena(MetaProgress.Node node, double roll) {
        var rng = new Random() { @Override public double nextDouble() { return roll; } };
        var e = new Engine(List.of(new Encounters.Definition("META", MetaProgressTest.Encounter::new)), rng);
        var p = e.join(1, "Ace Fly", 101);
        p.progress = new MetaProgress.State(0, 0, FROST, 0, 0, 0, LIFE_FORCE, 0, 0, CAPACITOR, 0, 0, 0, node);
        EncounterTestSupport.startPlaying(e, 1);
        p.x = 240; p.y = 500; p.angle = 0;
        p.aimX = 300; p.aimY = 500;
        return e;
    }

    private void full(Engine e) {
        var p = e.players.get(1);
        var ace = (Ace)p.kit;
        ace.stacks = Upgrades.inertiaCap(e, p);
        ace.stackUntil = e.motionTick + 600;
    }

    private void step(Engine e, int count) {
        for (int i = 0; i < count; i++) e.step();
    }

    private void ordinaryHit(Engine e) {
        var p = e.players.get(1);
        e.spawnOwned(p, p.x, p.y, 1, Projectiles.ACE);
        step(e, 6);
    }

    private int required(Engine e) {
        var data = ByteBuffer.allocate(8 + AceTracer.RECORD_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        AceTracer.frame(e, data, 1);
        return data.getInt(28);
    }

    @Test void guidedShotsPreserveSpeedAndOnlySteerWithAnEligibleTargetAtFullInertia() {
        var e = arena(AUTO_AIM, 0);
        var p = e.players.get(1);
        p.y = 490;
        e.classes.shoot(e, p);
        assertSame(Projectiles.ACE, e.bullets.getLast().definition);
        full(e); e.classes.shoot(e, p);
        var shot = e.bullets.getLast();
        assertSame(Projectiles.GUIDED_ACE, shot.definition);
        var speed = Math.hypot(shot.vx, shot.vy);
        assertTrue(AceTracer.guide(e, shot));
        assertTrue(shot.vy > 0);
        assertEquals(speed, Math.hypot(shot.vx, shot.vy), 1e-8);
        ((Ace)p.kit).stacks--;
        assertFalse(AceTracer.guide(e, shot));
    }

    @Test void tracerRollReplacesOneShotAndHasTenfoldDamage() {
        for (double roll : List.of(.01999, .02)) {
            var e = arena(TRACER_BELT, roll);
            var p = e.players.get(1);
            full(e); e.classes.shoot(e, p);
            assertEquals(1, e.bullets.size());
            assertSame(roll < .02 ? Projectiles.TRACER : Projectiles.GUIDED_ACE, e.bullets.getFirst().definition);
            assertEquals(Engine.round(Classes.damage(e, p) * (roll < .02 ? 10 : 1)), e.bullets.getFirst().damage);
        }
    }

    @Test void cardPoolsReplaceOnlyTheIntendedAceCards() {
        var e = arena(INERTIA, 0);
        var p = e.players.get(1);
        for (var node : List.of(INERTIA, AUTO_AIM, TRACER_BELT, ZEROED_TARGET, WIDE_FRONT)) {
            p.equipped = node;
            boolean singleTracer = node == TRACER_BELT || node == ZEROED_TARGET;
            assertEquals(node == INERTIA, Upgrades.available(p, BALLISTICS));
            assertEquals(node != INERTIA, Upgrades.available(p, LEAD_SIGHT));
            assertEquals(node == INERTIA || node == AUTO_AIM, Upgrades.available(p, RED_BULL));
            assertEquals(singleTracer, Upgrades.available(p, HEATED_BELT));
            assertEquals(node == WIDE_FRONT, Upgrades.available(p, SUSTAINED_BARRAGE));
            assertEquals(11, Arrays.stream(Upgrades.Card.values()).filter(c -> c.owner == null && Upgrades.available(p, c)).count());
            assertEquals(7, Arrays.stream(Upgrades.Card.values()).filter(c -> "ACE".equals(c.owner) && Upgrades.available(p, c)).count());
        }
        var queen = e.join(2, "Broodmother");
        queen.kit = new Queen();
        assertTrue(Upgrades.available(queen, BALLISTICS));
        assertFalse(Upgrades.available(queen, LEAD_SIGHT));
    }

    @Test void rareCardsPreviewRealStackedValuesAndLeaveOffersAtTheirCaps() {
        for (var card : List.of(HEATED_BELT, SUSTAINED_BARRAGE)) {
            boolean heated = card == HEATED_BELT;
            var e = arena(heated ? ZEROED_TARGET : WIDE_FRONT, 0);
            e.wave = 2;
            var p = e.players.get(1);
            for (var other : Upgrades.Card.values()) if (other != card && "ACE".equals(other.owner))
                p.upgrades.stacks[other.ordinal()] = other.limit();
            p.upgrades.stacks[card.ordinal()] = heated ? 5 : 4;
            e.upgrades.open(e);
            var snapshot = (Map<?, ?>)e.upgrades.snapshot(e, p);
            var offer = (Map<?, ?>)((List<?>)snapshot.get("rare")).getFirst();
            assertEquals(card.name(), offer.get("id"));
            assertEquals(heated ? 4.5 : 6.2, (double)offer.get("current"), 1e-8);
            assertEquals(heated ? 5 : 6.5, (double)offer.get("next"), 1e-8);
            e.upgrades.choose(e, p.id, e.epoch, e.wave, card.name());
            assertEquals(heated ? 6 : 5, p.upgrades.count(card));
            e.upgrades.open(e);
            assertTrue(p.upgrades.rare.isEmpty());
        }
    }

    @Test void leadSightExtendsAcquisitionWithoutChangingSpeedOrFullInertiaGate() {
        var e = arena(AUTO_AIM, 0);
        var p = e.players.get(1);
        p.x = 100; p.y = 420;
        var targets = e.targets.all();
        ((MetaProgressTest.Target)targets.getFirst()).x = 875;
        ((MetaProgressTest.Target)targets.get(1)).enabled = false;
        ((MetaProgressTest.Target)targets.get(2)).enabled = false;
        full(e); e.classes.shoot(e, p);
        var shot = e.bullets.getLast();
        assertFalse(AceTracer.guide(e, shot));
        p.upgrades.stacks[LEAD_SIGHT.ordinal()] = 1;
        assertTrue(AceTracer.guide(e, shot));
        assertEquals(e.settings.playerBulletSpeed(), Math.hypot(shot.vx, shot.vy), 1e-8);
        ((Ace)p.kit).stacks--;
        assertFalse(AceTracer.guide(e, shot));
    }

    @Test void upgradedTracerRollCapsAtFivePercentAndAppliesOnlyToSingleTracers() {
        for (double roll : List.of(.04999, .05)) {
            var e = arena(ZEROED_TARGET, roll);
            var p = e.players.get(1);
            p.upgrades.stacks[HEATED_BELT.ordinal()] = 6;
            full(e); e.classes.shoot(e, p);
            assertSame(roll < .05 ? Projectiles.TRACER : Projectiles.GUIDED_ACE, e.bullets.getLast().definition);
            p.equipped = WIDE_FRONT;
            e.classes.shoot(e, p);
            assertSame(Projectiles.GUIDED_ACE, e.bullets.getLast().definition);
        }
    }

    @Test void zeroedTargetStacksSeparateMarksAndOnlyFullInertiaHitsChargeThem() {
        var e = arena(ZEROED_TARGET, 0);
        var p = e.players.get(1);
        full(e); e.classes.shoot(e, p); e.classes.shoot(e, p); step(e, 6);
        assertEquals(2, AceTracer.frameCount(e));
        ((Ace)p.kit).stacks--;
        ordinaryHit(e);
        for (int i = 0; i < 2; i++) ordinaryHit(e);
        assertEquals(2, AceTracer.frameCount(e));
        var target = e.targets.primary();
        double before = target.hp() - 1;
        ordinaryHit(e);
        double afterFirst = before - Engine.round(before * .15);
        assertEquals(afterFirst - Engine.round(afterFirst * .15), target.hp(), 1e-8);
        assertEquals(0, AceTracer.frameCount(e));
        assertEquals(6, e.statistics.accountResults().getFirst().aceHits());
        assertEquals(5, e.statistics.accountResults().getFirst().aceFullHits());
    }

    @Test void fanAggregatesByVolleyScalesChargeAndDealsSequentialCurrentHpDamage() {
        var e = arena(WIDE_FRONT, 0);
        var p = e.players.get(1);
        full(e); e.classes.shoot(e, p);
        assertEquals(5, e.bullets.size());
        assertTrue(e.bullets.stream().allMatch(shot -> shot.definition == Projectiles.FAN_TRACER && shot.fanVolley == 1));
        step(e, 9);
        double expected = 1000;
        for (int i = 0; i < 5; i++) expected -= Engine.round(expected * .05);
        assertEquals(expected, e.targets.primary().hp(), 1e-8);
        assertEquals(1, AceTracer.frameCount(e));
        assertEquals(15, required(e));
        for (boolean sectioned : List.of(false, true)) {
            byte[] snapshot = e.snapshotFrame(sectioned);
            assertEquals(1, ByteBuffer.wrap(snapshot).order(ByteOrder.LITTLE_ENDIAN).getInt(snapshot.length - 40));
            assertArrayEquals(snapshot, e.snapshotFrame(sectioned));
        }
        for (int i = 0; i < 14; i++) ordinaryHit(e);
        assertEquals(1, AceTracer.frameCount(e));
        double before = e.targets.primary().hp() - 1;
        ordinaryHit(e);
        assertEquals(before - Engine.round(before * .15), e.targets.primary().hp(), 1e-8);
        assertEquals(0, AceTracer.frameCount(e));
    }

    @Test void fanMarkStartsItsFullDurationOnTheSecondQualifyingPellet() {
        var e = arena(WIDE_FRONT, 0);
        var p = e.players.get(1);
        full(e);
        var first = e.spawnOwned(p, p.x, p.y, 0, 0, Projectiles.FAN_TRACER);
        int volley = first.id;
        first.fanVolley = volley;
        step(e, 30);
        assertEquals(0, AceTracer.frameCount(e));
        e.frame();
        var second = e.spawnOwned(p, p.x, p.y, 0, 0, Projectiles.FAN_TRACER);
        second.fanVolley = volley;
        for (int i = 0; i < 6 && AceTracer.frameCount(e) == 0; i++) e.step();
        assertEquals(1, AceTracer.frameCount(e));
        assertEquals(6, required(e));
        var data = ByteBuffer.allocate(8 + AceTracer.RECORD_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        AceTracer.frame(e, data, 1);
        assertEquals(e.motionTick + AceTracer.DURATION, data.getInt(20));
    }

    @Test void expiredAndReplacedTargetsCannotCarryMarksForward() {
        var e = arena(ZEROED_TARGET, 0);
        var p = e.players.get(1);
        full(e); e.classes.shoot(e, p); step(e, 6);
        assertEquals(3, required(e));
        step(e, AceTracer.DURATION);
        assertEquals(0, AceTracer.frameCount(e));
        full(e); e.classes.shoot(e, p); step(e, 6);
        assertEquals(1, AceTracer.frameCount(e));
        e.targets.primary().nextStage();
        assertEquals(0, AceTracer.frameCount(e));
        e.classes.shoot(e, p); step(e, 6);
        assertEquals(1, AceTracer.frameCount(e));
        Classes.hurt(e, p, p.hp);
        assertEquals(0, AceTracer.frameCount(e));
    }

    @Test void cappedSustainedBarrageKeepsTheFanMarkForSixAndAHalfSeconds() {
        var e = arena(WIDE_FRONT, 0);
        var p = e.players.get(1);
        p.upgrades.stacks[SUSTAINED_BARRAGE.ordinal()] = 5;
        full(e); e.classes.shoot(e, p);
        for (int i = 0; i < 9 && AceTracer.frameCount(e) == 0; i++) e.step();
        assertEquals(1, AceTracer.frameCount(e));
        step(e, 389);
        assertEquals(1, AceTracer.frameCount(e));
        step(e, 1);
        assertEquals(0, AceTracer.frameCount(e));
    }

    @Test void databaseCapsProgressReportsMilestonesOnceAndKeepsAceSelectionIndependent() {
        var file = temp.resolve("ace.sqlite");
        long id;
        var db = new AuthDatabase(file);
        try {
            id = db.login("issuer", "ace", null).block().session().userId;
            assertEquals(INERTIA, db.progress(id).block().selectedAce());
            assertThrows(AuthFailure.class, () -> db.selectProgress(id, "AUTO_AIM").block());
            var time = new MatchStatistics.AccountResult(id, 1, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 100000, 0);
            assertEquals(List.of("OPERATING_TEMPERATURE", "CURTAIN_OF_FIRE"), db.recordMatch(List.of(time)).block().getFirst().achievements());
            assertThrows(AuthFailure.class, () -> db.selectProgress(id, "WIDE_FRONT").block());
            var hits = new MatchStatistics.AccountResult(id, 1, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 3000, 0, 11000);
            var commit = db.recordMatch(List.of(hits)).block().getFirst();
            assertEquals(List.of("HOLD_THE_TRIGGER", "PINPOINT", "FLYWHEEL"), commit.achievements());
            assertEquals(2000, commit.progress().aceHits());
            assertEquals(90000, commit.progress().aceFullTicks());
            assertEquals(10000, commit.progress().aceFullHits());
            assertTrue(db.recordMatch(List.of(time, hits)).block().stream().allMatch(c -> c.achievements().isEmpty()));
            db.selectProgress(id, "WIDE_FRONT").block();
            assertEquals(WIDE_FRONT, db.selectProgress(id, "CAPACITOR").block().selectedAce());
            db.selectProgress(id, "ZEROED_TARGET").block();
        } finally { db.close(); }
        var reopened = new AuthDatabase(file);
        try { assertEquals(ZEROED_TARGET, reopened.progress(id).block().selectedAce()); }
        finally { reopened.close(); }
    }
}
