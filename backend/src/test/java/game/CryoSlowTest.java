package game;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static game.EncounterTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class CryoSlowTest {
    enum Cold { FROST, MIST, PARTIAL_FREEZE, TRAIL }
    private static final Engine.HitBoss[] BOSSES = {
        Engine.HitBoss.TIMUR, Engine.HitBoss.BRUNO, Engine.HitBoss.KIRILL,
        Engine.HitBoss.MENTOR, Engine.HitBoss.ALEXANDER, Engine.HitBoss.VLAD,
        Engine.HitBoss.GOTH_ONE, Engine.HitBoss.GOTH_TWO, Engine.HitBoss.GOTH_THREE
    };

    private Engine arena(Engine.HitBoss boss) throws Exception {
        var definition = switch (boss) {
            case TIMUR, BRUNO -> Encounters.TIMUR;
            case KIRILL -> Encounters.KIRILL;
            case MENTOR, ALEXANDER -> Encounters.MENTOR;
            default -> Encounters.VLAD;
        };
        Engine e = new Engine(List.of(definition));
        var mapper = new ObjectMapper();
        e.settings = SettingsPatch.read(mapper, mapper.readTree("{\"mentorTorpedoInterval\":0.5}"), e.settings);
        var p = e.join(1, "Cryofly"); e.selectClass(1, "CRYO"); startPlaying(e, 1);
        p.x = p.beforeX = 3000; p.y = p.beforeY = 800; p.invulnerableUntil = 10000;
        e.body().x = 1000; e.body().y = 800;
        e.pickups.nextHeart = e.pickups.nextUpgrade = 1e9;
        switch (boss) {
            case TIMUR -> { timur(e).bossCooldown = 1000; timur(e).rain.nextSpawn = 1e9; }
            case BRUNO -> {
                timur(e).bruno.phase = Bruno.Phase.COOLDOWN;
                timur(e).bruno.x = 1000; timur(e).bruno.y = 800;
            }
            case KIRILL -> kirill(e).bookCooldown = 1000;
            case MENTOR, ALEXANDER -> {
                var m = (MentorEncounter)e.encounter; m.phase = MentorEncounter.Phase.FINAL;
                m.assistantHp = e.combat().alexanderHp(); m.assistantX = 1000; m.assistantY = 800;
            }
            case GOTH_ONE, GOTH_TWO, GOTH_THREE -> {
                var v = (VladEncounter)e.encounter;
                v.goths.beginArrival(e); v.phase = VladEncounter.LINKED;
                for (var g : v.goths.all) { g.x = 1000; g.y = 800; }
            }
            default -> { }
        }
        return e;
    }

    private void cold(Engine e, CombatTarget target, Cold source) {
        var p = e.players.get(1); var c = (Cryo)p.kit;
        switch (source) {
            case FROST -> { target.effects.stacks = 10; target.effects.meltAt = 10000; }
            case MIST -> c.castQ(e, p, target.x(), target.y());
            case PARTIAL_FREEZE -> target.freeze(e.motionTick, .5, 10000);
            case TRAIL -> {
                p.equipped = MetaProgress.Node.TRAIL;
                double x = p.x, y = p.y; p.x = target.x(); p.y = target.y();
                c.step(e, p); p.x = x; p.y = y;
            }
        }
    }

    private double actionClock(Engine e, Engine.HitBoss boss) {
        return switch (boss) {
            case TIMUR -> timur(e).bossCooldown;
            case BRUNO -> e.tick - timur(e).bruno.started;
            case KIRILL -> kirill(e).bookCooldown;
            case MENTOR -> ((MentorEncounter)e.encounter).mentorEyes.clock;
            case ALEXANDER -> ((MentorEncounter)e.encounter).assistantClock;
            case VLAD -> ((VladEncounter)e.encounter).clock;
            case GOTH_ONE -> ((VladEncounter)e.encounter).goths.all[0].clock;
            case GOTH_TWO -> ((VladEncounter)e.encounter).goths.all[1].clock;
            case GOTH_THREE -> ((VladEncounter)e.encounter).goths.all[2].clock;
            default -> throw new IllegalArgumentException();
        };
    }

    @ParameterizedTest @EnumSource(Cold.class)
    void coldSlowsOrdinaryAndVolleyTongueChaseWithoutStretchingThePhase(Cold source) throws Exception {
        for (boolean volley : new boolean[] {false, true}) for (boolean teamSlow : new boolean[] {false, true}) {
            Engine normal = arena(Engine.HitBoss.TIMUR), slowed = arena(Engine.HitBoss.TIMUR);
            for (Engine e : new Engine[] {normal, slowed}) {
                TongueAttack tongue = volley ? timur(e).volley[0] : timur(e);
                tongue.target = 1; tongue.tonguePhase = TimurEncounter.TonguePhase.CHASING;
                tongue.tongueStarted = e.tick; tongue.tipX = 1200; tongue.tipY = 800;
                if (teamSlow) e.pickups.slowUntil = 10000;
            }
            cold(slowed, slowed.targets.primary(), source);
            int duration = teamSlow ? 78 : 39;
            for (int i = 0; i < duration - 1; i++) { normal.step(); slowed.step(); }
            TongueAttack baseline = volley ? timur(normal).volley[0] : timur(normal);
            TongueAttack tongue = volley ? timur(slowed).volley[0] : timur(slowed);
            double factor = source == Cold.FROST ? .7 : .5;
            assertEquals((baseline.tipX - 1200) * factor, tongue.tipX - 1200, 1e-8);
            assertEquals(TimurEncounter.TonguePhase.CHASING, tongue.tonguePhase);
            normal.step(); slowed.step();
            assertEquals(TimurEncounter.TonguePhase.RETRACTING, baseline.tonguePhase);
            assertEquals(baseline.tonguePhase, tongue.tonguePhase);
        }
    }

    @ParameterizedTest @EnumSource(Cold.class)
    void coldSlowsBothLaserTrackingAnglesInBothLivesWithoutStretchingFiring(Cold source) throws Exception {
        for (boolean finale : new boolean[] {false, true}) for (boolean teamSlow : new boolean[] {false, true}) {
            Engine normal = arena(Engine.HitBoss.BRUNO), slowed = arena(Engine.HitBoss.BRUNO);
            for (Engine e : new Engine[] {normal, slowed}) {
                var b = timur(e).bruno;
                if (finale) timur(e).phase = TimurEncounter.Phase.FINAL;
                b.phase = Bruno.Phase.FIRING; b.started = e.tick; b.target = 1;
                b.leftAngle = b.rightAngle = 0;
                e.players.get(1).y = e.players.get(1).beforeY = 1800;
                if (teamSlow) e.pickups.slowUntil = 10000;
            }
            cold(slowed, slowed.targets.get(Engine.HitBoss.BRUNO), source);
            for (int i = 0; i < 30; i++) { normal.step(); slowed.step(); }
            var baseline = timur(normal).bruno; var b = timur(slowed).bruno;
            double factor = source == Cold.FROST ? .7 : .5;
            assertTrue(baseline.leftAngle > 0);
            assertEquals(baseline.leftAngle * factor, b.leftAngle, 1e-9);
            assertEquals(baseline.rightAngle * factor, b.rightAngle, 1e-9);
            int duration = teamSlow ? 360 : 180;
            for (int i = 30; i < duration - 1; i++) { normal.step(); slowed.step(); }
            assertEquals(Bruno.Phase.FIRING, b.phase);
            normal.step(); slowed.step();
            assertEquals(Bruno.Phase.COOLDOWN, baseline.phase);
            assertEquals(baseline.phase, b.phase);
        }
    }

    @ParameterizedTest @EnumSource(Cold.class)
    void coldSlowsCircularLasersWithoutStretchingFiring(Cold source) throws Exception {
        for (boolean teamSlow : new boolean[] {false, true}) {
            Engine e = arena(Engine.HitBoss.BRUNO); var b = timur(e).bruno;
            b.spinPhase = 2; b.spinStarted = e.tick;
            cold(e, e.targets.get(Engine.HitBoss.BRUNO), source);
            if (teamSlow) e.pickups.slowUntil = 10000;
            double factor = source == Cold.FROST ? .7 : .5;
            for (int i = 0; i < 60; i++) e.step();
            assertEquals(Bruno.SPIN_SPEED * factor * (teamSlow ? .5 : 1), b.spinLeft, 1e-9);
            assertEquals(b.spinLeft, b.spinRight);
            int duration = Bruno.SPIN_FIRING * (teamSlow ? 2 : 1);
            for (int i = 60; i < duration - 1; i++) {
                if (source == Cold.TRAIL && i % 60 == 0) cold(e, e.targets.get(Engine.HitBoss.BRUNO), source);
                e.step();
            }
            assertEquals(2, b.spinPhase);
            e.step();
            assertEquals(0, b.spinPhase);
            assertEquals(Bruno.SPIN_ROTATION * factor, b.spinLeft, 1e-9);
        }
    }

    @Test void circularSpeedChangesContinuouslyAndUsesOnlyBrunosCold() throws Exception {
        Engine e = arena(Engine.HitBoss.BRUNO); var b = timur(e).bruno;
        timur(e).phase = TimurEncounter.Phase.FINAL;
        b.spinPhase = 2; b.spinStarted = e.tick;
        cold(e, e.targets.primary(), Cold.FROST);
        e.step();
        assertEquals(Bruno.SPIN_SPEED * Engine.DT, b.spinLeft, 1e-9);
        cold(e, e.targets.get(Engine.HitBoss.BRUNO), Cold.FROST);
        double before = b.spinLeft;
        e.step();
        assertEquals(Bruno.SPIN_SPEED * Engine.DT * .7, b.spinLeft - before, 1e-9);
        e.targets.get(Engine.HitBoss.BRUNO).effects.resetFrost();
        before = b.spinLeft;
        e.step();
        assertEquals(Bruno.SPIN_SPEED * Engine.DT, b.spinLeft - before, 1e-9);
    }

    @Test void partialFreezeSlowsVladDashWithoutSlowingItsActionAgeOrCooldownClock() throws Exception {
        Engine normal = arena(Engine.HitBoss.VLAD), slowed = arena(Engine.HitBoss.VLAD);
        cold(slowed, slowed.targets.primary(), Cold.PARTIAL_FREEZE);
        for (Engine e : new Engine[] {normal, slowed}) {
            var v = (VladEncounter)e.encounter; v.phase = VladEncounter.FINAL;
            v.sword.phase = 2; v.sword.targetX = 2000; v.sword.targetY = 800;
            e.step();
        }
        var baseline = (VladEncounter)normal.encounter; var frozen = (VladEncounter)slowed.encounter;
        assertEquals((normal.body().x - 1000) / 2, slowed.body().x - 1000, 1e-8);
        assertEquals(baseline.sword.age, frozen.sword.age);
        assertEquals(baseline.clock, frozen.clock);
    }

    @ParameterizedTest @EnumSource(Cold.class)
    void coldSlowsEveryEnemyMovementWithoutStretchingItsActionClock(Cold source) throws Exception {
        for (var boss : BOSSES) for (boolean teamSlow : new boolean[] {false, true}) {
            Engine normal = arena(boss), slowed = arena(boss);
            CombatTarget target = slowed.targets.get(boss), baseline = normal.targets.get(boss);
            cold(slowed, target, source);
            if (teamSlow) normal.pickups.slowUntil = slowed.pickups.slowUntil = 10000;
            double x = target.x(), y = target.y();
            double factor = source == Cold.FROST ? .7 : .5;
            // Stay inside the stationary mist/trail while measuring pursuit.
            for (int i = 0; i < 30; i++) { normal.step(); slowed.step(); }
            String context = boss + " / " + source + " / team=" + teamSlow;
            assertTrue(Math.hypot(baseline.x() - x, baseline.y() - y) > 0, context);
            assertEquals(Math.hypot(baseline.x() - x, baseline.y() - y) * factor,
                    Math.hypot(target.x() - x, target.y() - y), 1e-7, context);
            assertEquals(actionClock(normal, boss), actionClock(slowed, boss), 1e-8, context);
            if (boss == Engine.HitBoss.MENTOR) {
                int expected = teamSlow ? 0 : 1;
                assertEquals(expected, ((MentorEncounter)normal.encounter).torpedoes.size(), context);
                assertEquals(expected, ((MentorEncounter)slowed.encounter).torpedoes.size(), context);
            }
        }
    }
}
