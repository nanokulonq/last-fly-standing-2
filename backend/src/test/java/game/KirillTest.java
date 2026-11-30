package game;

import org.junit.jupiter.api.Test;

import static game.Kirill.Phase.*;
import static game.KirillHazards.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

class KirillTest {
    private static Engine match() {
        Engine e = new Engine();
        e.join(1, "Host");
        e.join(2, "Guest");
        e.selectEncounter(1, "KIRILL");
        e.start(1);
        e.pickups.nextHeart = e.pickups.nextUpgrade = Double.POSITIVE_INFINITY;
        return e;
    }

    private static void steps(Engine e, int count) {
        for (int i = 0; i < count; i++) e.step();
    }

    private static void freezeBoss(Engine e, int duration) {
        e.classes.timur.freezePower = 1;
        e.classes.timur.freezeUntil = e.motionTick + duration;
    }

    private static void place(Engine.Player p, double x, double y) {
        p.x = p.beforeX = x;
        p.y = p.beforeY = y;
    }

    @Test void timedTransitionsIgnoreBossSlowAndThrowAtTheFarthestLivingFly() {
        Engine e = new Engine();
        Engine.Player host = e.join(1, "Host"), guest = e.join(2, "Guest");
        assertEquals(Engine.Encounter.TIMUR, e.encounter);
        assertThrows(IllegalArgumentException.class, () -> e.selectEncounter(2, "KIRILL"));
        assertThrows(IllegalArgumentException.class, () -> e.selectEncounter(1, "unknown"));
        e.selectEncounter(1, "KIRILL");
        e.start(1);
        e.pickups.nextHeart = e.pickups.nextUpgrade = Double.POSITIVE_INFINITY;
        assertThrows(IllegalArgumentException.class, () -> e.selectEncounter(1, "TIMUR"));
        freezeBoss(e, 4000);
        host.invulnerableUntil = guest.invulnerableUntil = 4000;
        place(host, 800, 540);
        place(guest, 1500, 620);
        e.bossHp = 80;

        steps(e, Kirill.PHASE_TICKS - 1);
        assertEquals(PREPARATION, e.kirill.phase);
        assertEquals(80, e.bossHp);
        e.step();
        assertEquals(INTERVIEW, e.kirill.phase);
        assertEquals(96, e.bossHp);
        assertEquals(960, e.bossX);
        steps(e, Kirill.PHASE_TICKS - 1);
        assertEquals(INTERVIEW, e.kirill.phase);
        e.step();
        assertEquals(PREPARATION, e.kirill.phase);
        KirillHazards.Flight keyboard = e.kirill.hazards.flights.stream().filter(f -> f.kind == KEYBOARD).findFirst().orElseThrow();
        assertEquals((guest.y - e.bossY) / (guest.x - e.bossX), keyboard.vy / keyboard.vx, 1e-9);
        assertTrue(keyboard.vx > 0);
        assertEquals(Bruno.Phase.DORMANT, e.bruno.phase);
        assertTrue(e.rain.arrows.isEmpty());
        assertEquals(0, e.turnstiles.size());
    }

    @Test void bookHitStunsForHalfASecondAndSelectsAnotherFly() {
        Engine e = match();
        Engine.Player near = e.players.get(1), far = e.players.get(2);
        place(near, e.bossX + 125, e.bossY);
        place(far, e.bossX - 210, e.bossY);
        steps(e, Kirill.BOOK_HIT_TICK - 1);
        assertEquals(1, e.kirill.bookTarget);
        assertEquals(10, near.hp);
        e.step();
        assertEquals(8, near.hp);
        assertEquals(e.motionTick + 30, near.stunnedUntil);
        assertEquals(2, e.kirill.chaseTarget);
        assertEquals(Math.PI, e.bossAngle);

        e.input(1, e.epoch, 1, 1, 0, near.x + 200, near.y, true, true);
        e.skill(1, e.epoch, "Q", near.x, near.y);
        double x = near.x;
        steps(e, 29);
        assertEquals(x, near.x);
        assertEquals(0, near.kit.qReady);
        assertTrue(e.bullets.isEmpty());
        e.step();
        assertTrue(near.x > x);
        assertEquals(1, e.bullets.size());
        assertEquals(0, near.dashUntil);
        assertEquals(Math.PI, e.bossAngle);
    }

    @Test void questionsEmbarrassOnContactAndOnlyInterviewReflectsThem() {
        Engine e = match();
        freezeBoss(e, 4000);
        place(e.players.get(1), 848, e.bossY);
        e.step();
        KirillHazards.Flight question = bringQuestionToBoss(e);
        int id = question.id;
        e.step();
        assertFalse(e.kirill.hazards.flights.stream().anyMatch(f -> f.id == id));
        assertTrue(e.kirill.embarrassedUntil > e.motionTick);
        assertEquals(e.settings.bossHp(), e.bossHp);

        e.tick = e.motionTick = Kirill.PHASE_TICKS - 1;
        e.step();
        question = bringQuestionToBoss(e);
        int variant = question.variant;
        e.step();
        assertEquals(RICOCHET, question.kind);
        assertEquals(variant, question.variant);
        assertEquals(-1095, question.vx);
        assertEquals(0, question.vy, 1e-9);
        assertTrue(e.kirill.embarrassedUntil > e.motionTick);
        assertEquals(10, e.players.get(1).hp);
        steps(e, 3);
        assertEquals(9, e.players.get(1).hp);
    }

    @Test void bookCanHitACombatantTouchingKirillButRespectsDamageImmunity() {
        for (boolean immune : new boolean[]{false, true}) {
            Engine e = match();
            Engine.Player fly = e.players.get(1);
            place(fly, e.bossX + 6, e.bossY);
            fly.invulnerableUntil = immune ? 60 : 0;
            steps(e, Kirill.BOOK_HIT_TICK);
            assertEquals(immune ? 10 : 8, fly.hp);
            assertEquals(!immune, fly.stunned(e.motionTick));
        }
    }

    private static KirillHazards.Flight bringQuestionToBoss(Engine e) {
        KirillHazards.Flight question = e.kirill.hazards.flights.stream().filter(f -> f.kind == QUESTION).findFirst().orElseThrow();
        question.x = e.bossX - Kirill.BODY_X - 14;
        question.y = e.bossY;
        question.vx = 365;
        question.vy = 0;
        return question;
    }

    @Test void firstZeroPausesAndRevivesButSecondZeroWinsAndOldNukesCannotCrossLives() {
        Engine e = match();
        Engine.Player p = e.players.get(1);
        e.pickups.apply(e, p, Pickups.Kind.NUKE);
        e.step();
        e.spawn(0, e.bossX, e.bossY, 0, 3000, 150, 0);
        e.step();
        assertEquals(TRANSFORMATION, e.kirill.phase);
        assertEquals(Engine.State.PLAYING, e.state);
        assertEquals(0, e.bossHp);
        assertEquals(0, e.kirill.hazards.size());
        assertTrue(e.bullets.isEmpty());
        int motion = e.motionTick;

        steps(e, Kirill.TRANSFORMATION_TICKS - 1);
        assertTrue(e.cinematic());
        assertEquals(motion, e.motionTick);
        e.step();
        assertEquals(FINAL, e.kirill.phase);
        assertEquals(150, e.bossHp);
        e.step();
        assertTrue(e.kirill.hazards.flights.stream().anyMatch(f -> f.kind == COCONUT));
        assertTrue(e.kirill.hazards.flights.stream().anyMatch(f -> f.kind == QUESTION));
        steps(e, 45);
        assertEquals(150, e.bossHp);
        e.spawn(0, e.bossX, e.bossY, 0, 3000, 150, 0);
        e.step();
        assertEquals(Engine.State.VICTORY, e.state);
        assertEquals(0, e.kirill.hazards.size());
        e.start(1);
        assertEquals(PREPARATION, e.kirill.phase);
        assertEquals(0, p.stunnedUntil + p.pullUntil + p.laserReady);
    }

    @Test void coconutHealsWhenFallingOntoTheBossAndMockPullsAfterExactlyNinetyTicks() {
        Engine e = match();
        e.kirill.phase = FINAL;
        freezeBoss(e, 300);
        e.bossHp = 50;
        var falling = e.kirill.hazards.spawnCoconut(e, e.bossX, e.bossY + 100);
        falling.y = e.bossY - Kirill.BODY_Y - KirillHazards.COCONUT_RADIUS - 2;
        int fallingId = falling.id;
        e.step();
        assertEquals(62, e.bossHp);
        assertFalse(e.kirill.hazards.flights.stream().anyMatch(f -> f.id == fallingId));

        Engine.Player near = e.players.get(1), far = e.players.get(2);
        near.invulnerableUntil = far.invulnerableUntil = 300;
        place(near, 430, 800);
        place(far, 650, 800);
        var coconut = e.kirill.hazards.spawnCoconut(e, 300, 800);
        coconut.y = 797;
        coconut.mock = true;
        e.step();
        assertEquals(CRACKING, coconut.kind);
        int deadline = e.motionTick + KirillHazards.CRACK_TICKS;
        assertEquals(deadline, coconut.until);
        steps(e, KirillHazards.CRACK_TICKS - 1);
        assertEquals(0, near.pullUntil);
        e.step();
        assertEquals(deadline + 31, near.pullUntil);
        assertEquals(0, far.pullUntil);
        assertTrue(e.kirill.hazards.flights.stream().anyMatch(f -> f.kind == KEYBOARD));
        steps(e, 30);
        assertEquals(300, near.x, 1e-9);
        assertEquals(800, near.y, 1e-9);
        assertEquals(10, near.hp);
    }

    @Test void shellsInterceptThreeToFiveShotsThenBlastAndLaserSafelyRemovesOnlyTheFirstShell() {
        for (int hits = 3; hits <= 5; hits++) {
            Engine e = match();
            e.kirill.phase = FINAL;
            freezeBoss(e, 300);
            Engine.Player host = e.players.get(1), guest = e.players.get(2);
            place(host, 575, 540);
            place(guest, 730, 575);
            var coconut = e.kirill.hazards.spawnCoconut(e, 805, 540);
            coconut.y = 540;
            coconut.variant = hits;
            coconut.mock = true;
            int id = coconut.id;
            for (int i = 1; i <= hits; i++) {
                e.spawn(0, 744, 540, 0, 3000, 100_000, 0);
                e.step();
                assertEquals(150, e.bossHp);
                if (i < hits) assertEquals(hits - i, coconut.variant);
            }
            assertFalse(e.kirill.hazards.flights.stream().anyMatch(f -> f.id == id));
            assertEquals(10, host.hp);
            assertEquals(6, guest.hp);
            assertEquals(0, guest.pullUntil);
            assertTrue(e.kirill.hazards.flights.stream().anyMatch(f -> f.kind == KEYBOARD));

            var first = e.kirill.hazards.spawnCoconut(e, 650, 540);
            var second = e.kirill.hazards.spawnCoconut(e, 730, 540);
            first.y = second.y = 540;
            int firstId = first.id, secondId = second.id, size = e.kirill.hazards.size();
            e.skill(1, e.epoch - 1, "R", 1000, 540);
            assertEquals(size, e.kirill.hazards.size());
            e.skill(1, e.epoch, "R", 1000, 540);
            e.skill(1, e.epoch, "R", 1000, 540);
            assertEquals(e.motionTick + Kirill.LASER_COOLDOWN_TICKS, host.laserReady);
            assertEquals(size - 1, e.kirill.hazards.size());
            assertFalse(e.kirill.hazards.flights.stream().anyMatch(f -> f.id == firstId));
            assertTrue(e.kirill.hazards.flights.stream().anyMatch(f -> f.id == secondId));
            assertEquals(10, host.hp);
            assertEquals(6, guest.hp);
        }
    }
}
