package game;

import static game.EncounterTestSupport.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;

import static game.Kirill.Phase.*;
import static game.KirillHazards.Kind.*;
import static game.KirillSettings.ticks;
import static org.junit.jupiter.api.Assertions.*;

class KirillTest {
    private static final KirillSettings DEFAULTS = KirillSettings.defaults();
    private static Engine match() {
        Engine e = new Engine(java.util.List.of(Encounters.KIRILL));
        e.join(1, "Host");
        e.join(2, "Guest");
        EncounterTestSupport.startPlaying(e, 1);
        withoutCourseObjects(e);
        e.pickups.nextHeart = e.pickups.nextUpgrade = Double.POSITIVE_INFINITY;
        return e;
    }

    private static void steps(Engine e, int count) {
        for (int i = 0; i < count; i++) e.step();
    }

    private static void slowBoss(Engine e, int duration) {
        // Keep displacement negligible in hazard/phase fixtures without blocking boss actions.
        e.targets.primary().effects.freezePower = .999999;
        e.targets.primary().effects.freezeUntil = e.motionTick + duration;
    }

    private static void place(Engine.Player p, double x, double y) {
        p.x = p.beforeX = x;
        p.y = p.beforeY = y;
    }

    @Test void timedTransitionsIgnoreBossSlowAndThrowAtTheFarthestLivingFly() {
        Engine e = new Engine(java.util.List.of(Encounters.KIRILL));
        Engine.Player host = e.join(1, "Host"), guest = e.join(2, "Guest");
        EncounterTestSupport.startPlaying(e, 1);
        withoutCourseObjects(e);
        e.pickups.nextHeart = e.pickups.nextUpgrade = Double.POSITIVE_INFINITY;
        slowBoss(e, 4000);
        host.invulnerableUntil = guest.invulnerableUntil = 4000;
        place(host, e.body().x - 160, e.body().y);
        place(guest, e.body().x + 540, e.body().y + 80);
        e.body().hp = 80;

        steps(e, ticks(DEFAULTS.preparationDuration()) - 1);
        assertEquals(PREPARATION, kirill(e).phase);
        assertEquals(80, e.body().hp);
        e.step();
        assertEquals(INTERVIEW, kirill(e).phase);
        assertEquals(96, e.body().hp);
        assertEquals(ArenaBounds.CENTER_X, e.body().x, .05);
        steps(e, ticks(DEFAULTS.interviewDuration()) - 1);
        assertEquals(INTERVIEW, kirill(e).phase);
        e.step();
        assertEquals(PREPARATION, kirill(e).phase);
        KirillHazards.Flight keyboard = kirill(e).hazards.flights.stream().filter(f -> f.kind == KEYBOARD).findFirst().orElseThrow();
        assertEquals((guest.y - e.body().y) / (guest.x - e.body().x), keyboard.vy / keyboard.vx, 1e-7);
        assertTrue(keyboard.vx > 0);
        assertEquals(java.util.List.of(kirill(e).hazards), e.encounter.hazards());
    }

    @Test void bookHitStunsForThreeQuartersOfASecondAndSelectsAnotherFly() {
        Engine e = match();
        Engine.Player near = e.players.get(1), far = e.players.get(2);
        place(near, e.body().x + 125, e.body().y);
        place(far, e.body().x - 210, e.body().y);
        steps(e, ticks(DEFAULTS.bookWindup()));
        assertEquals(0, kirill(e).bookAngle);
        assertEquals(10, near.hp);
        e.step();
        assertEquals(8, near.hp);
        int stun = ticks(DEFAULTS.stunDuration());
        assertEquals(45, stun);
        assertEquals(e.motionTick + stun, near.stunnedUntil);
        assertEquals(2, kirill(e).chaseTarget);
        assertEquals(Math.PI, e.body().angle);

        // Two actors, no ordinary projectiles, impacts, rain or gates precede this section.
        ByteBuffer snapshot = ByteBuffer.wrap(e.snapshotFrame()).order(ByteOrder.LITTLE_ENDIAN);
        snapshot.position(440);
        assertEquals(0x48555231, snapshot.getInt());
        assertEquals(0, snapshot.getInt());
        assertEquals(Kirill.MAGIC, snapshot.getInt());
        ByteBuffer frame = ByteBuffer.wrap(e.frame()).order(ByteOrder.LITTLE_ENDIAN);
        frame.position(440);
        assertEquals(0x48555231, frame.getInt());
        assertEquals(1, frame.getInt());
        assertEquals(near.id, frame.getInt());
        assertEquals(near.x - 20, frame.getFloat(), .001);
        assertEquals(near.y, frame.getFloat(), .001);
        assertEquals(0, frame.getFloat(), .001);
        assertEquals(2, frame.getFloat(), .001);
        assertEquals(e.tick, frame.getInt());
        assertEquals(Kirill.MAGIC, frame.getInt());
        frame = ByteBuffer.wrap(e.frame()).order(ByteOrder.LITTLE_ENDIAN);
        frame.position(444);
        assertEquals(0, frame.getInt());
        assertEquals(Kirill.MAGIC, frame.getInt());

        e.input(1, e.epoch, 1, 1, 0, near.x + 200, near.y, true, true);
        e.skill(1, e.epoch, "Q", near.x, near.y);
        double x = near.x;
        steps(e, stun - 1);
        assertEquals(x, near.x);
        assertEquals(0, near.kit.qReady);
        assertTrue(e.bullets.isEmpty());
        e.input(1, e.epoch, 2, 1, 0, near.x + 200, near.y, true, true);
        e.step();
        assertTrue(near.x > x);
        assertEquals(1, e.bullets.size());
        assertEquals(0, near.dashUntil);
        assertEquals(Math.PI, e.body().angle);
    }

    private static Engine.Player decoy(Engine e, Engine.Player owner, double x, double y) {
        owner.buff.decoyUntil = e.motionTick + 100_000;
        owner.buff.decoy.inRound = true;
        owner.buff.decoy.hp = 1;
        place(owner.buff.decoy, x, y);
        return owner.buff.decoy;
    }

    @Test void anActiveDecoyDrawsKirillsPursuitKeyboardsAndMumbledPhrases() {
        Engine e = match();
        Engine.Player host = e.players.get(1), guest = e.players.get(2);
        host.invulnerableUntil = guest.invulnerableUntil = 1 << 30;
        place(host, e.body().x + 300, e.body().y);
        place(guest, e.body().x + 320, e.body().y + 40);
        Engine.Player decoy = decoy(e, host, e.body().x - 900, e.body().y - 300);
        double startX = e.body().x;
        e.step();
        assertTrue(e.body().x < startX, "Kirill turns from the nearby flies toward the decoy");
        assertEquals(Math.atan2(decoy.y - e.body().y, decoy.x - e.body().x), e.body().angle, 1e-6);

        kirill(e).hazards.throwKeyboard(e, Kirill.target(e, true));
        KirillHazards.Flight keyboard = kirill(e).hazards.flights.stream().filter(f -> f.kind == KEYBOARD).findFirst().orElseThrow();
        assertTrue(keyboard.vx < 0 && keyboard.vy < 0, "Keyboards fly at the decoy instead of the farthest fly");

        slowBoss(e, 4000);
        bringQuestionToBoss(e);
        e.step();
        assertEquals(KirillHazards.MUMBLE_COUNT, mumbles(e));
        for (var f : kirill(e).hazards.flights) if (f.kind == MUMBLE)
            assertTrue(aimedAt(e, f, decoy), "Each phrase aims at the decoy");

        kirill(e).phase = FINAL;
        e.targets.primary().effects.resetFrost();
        double finalX = e.body().x;
        e.step();
        assertTrue(e.body().x < finalX, "The final pursuit follows the decoy too");
    }

    private static long mumbles(Engine e) {
        return kirill(e).hazards.flights.stream().filter(f -> f.kind == MUMBLE).count();
    }

    private static boolean aimedAt(Engine e, KirillHazards.Flight phrase, Engine.Player target) {
        double bearing = Math.atan2(target.y - e.body().y, target.x - e.body().x);
        double offset = Math.IEEEremainder(Math.atan2(phrase.vy, phrase.vx) - bearing, 2 * Math.PI);
        return Math.abs(offset) <= .35 + 1e-9;
    }

    @Test void questionsEmbarrassOnContactAndEveryCombatPhaseAnswersWithMumbledPhrases() {
        for (var phase : new Kirill.Phase[]{PREPARATION, INTERVIEW, FINAL}) {
            Engine e = match();
            slowBoss(e, 4000);
            kirill(e).phase = phase;
            Engine.Player fly = e.players.get(1), other = e.players.get(2);
            // Separate the two aim cones so a shot between the flies cannot pass.
            place(fly, e.body().x - 400, e.body().y - 200);
            place(other, e.body().x - 400, e.body().y + 200);
            e.step();
            KirillHazards.Flight question = bringQuestionToBoss(e);
            int id = question.id;
            e.step();
            assertFalse(kirill(e).hazards.flights.stream().anyMatch(f -> f.id == id && f.kind == QUESTION));
            assertTrue(kirill(e).embarrassedUntil > e.motionTick);
            assertEquals(e.bossMaxHp(), e.body().hp);
            assertEquals(KirillHazards.MUMBLE_COUNT, mumbles(e));
            for (var f : kirill(e).hazards.flights) if (f.kind == MUMBLE) {
                assertEquals(420, Math.hypot(f.vx, f.vy), 1e-9);
                assertTrue(aimedAt(e, f, fly) || aimedAt(e, f, other),
                        () -> phase + " phrase outside both flies' aim cones: " + f.vx + ", " + f.vy);
            }
            assertEquals(10, fly.hp);
            var phrase = kirill(e).hazards.flights.stream().filter(f -> f.kind == MUMBLE).findFirst().orElseThrow();
            place(fly, phrase.x + phrase.vx / 420 * 200, phrase.y + phrase.vy / 420 * 200);
            steps(e, 60);
            assertTrue(fly.hp < 10, "A phrase damages a fly in its path");
        }
    }

    @Test void bookCanHitACombatantTouchingKirillButRespectsDamageImmunity() {
        for (boolean immune : new boolean[]{false, true}) {
            Engine e = match();
            Engine.Player fly = e.players.get(1);
            place(fly, e.body().x + 6, e.body().y);
            fly.invulnerableUntil = immune ? 60 : 0;
            steps(e, ticks(DEFAULTS.bookWindup()) + 1);
            assertEquals(immune ? 10 : 7, fly.hp);
            assertEquals(!immune, fly.stunned(e.motionTick));
        }
    }

    @Test void swingAlsoStunsAnotherFlyEnteringItsMarkedAreaDuringContact() {
        Engine e = match();
        Engine.Player target = e.players.get(1), other = e.players.get(2);
        place(target, e.body().x + 125, e.body().y);
        place(other, e.body().x + 159, e.body().y);
        steps(e, ticks(DEFAULTS.bookWindup()) + 1);
        assertEquals(8, target.hp);
        assertEquals(10, other.hp);

        e.input(2, e.epoch, 1, -1, 0, e.body().x, e.body().y, false);
        steps(e, 2);
        assertEquals(8, other.hp);
        assertEquals(e.motionTick + ticks(DEFAULTS.stunDuration()), other.stunnedUntil);
        steps(e, 3);
        assertEquals(8, target.hp);
        assertEquals(8, other.hp);
    }

    @Test void rewindRestoringLowerHpDoesNotCountAsABookHit() {
        Engine e = match();
        Engine.Player fly = e.players.get(1);
        place(fly, e.body().x + 125, e.body().y);
        fly.hp = 1;
        fly.buff.flags |= Pickups.REWIND;
        steps(e, ticks(DEFAULTS.bookWindup()));
        fly.hp = 1.5;
        e.step();
        assertEquals(1, fly.hp);
        assertEquals(e.motionTick, fly.buff.rewindTick);
        assertEquals(0, fly.stunnedUntil);
    }

    @Test void bodyBlocksWhileFrozenAndStartsDamageCooldownOnlyAfterThawing() {
        Engine e = match();
        Engine.Player fly = e.players.get(1);
        kirill(e).phase = INTERVIEW;
        slowBoss(e, 90);
        e.targets.primary().freeze(e.motionTick, 1, 90);
        e.targets.flushInterruptions();
        double edge = e.body().x + DEFAULTS.bodyRadiusX() + Engine.PLAYER_RADIUS;
        place(fly, edge + 3, e.body().y);
        e.input(1, e.epoch, 1, -1, 0, e.body().x, e.body().y, false);
        e.step();
        assertTrue(fly.x > edge);
        assertEquals(10, fly.hp);
        steps(e, 88);
        assertEquals(10, fly.hp);
        e.input(1, e.epoch, 2, -1, 0, e.body().x, e.body().y, false);
        e.step();
        assertEquals(9, fly.hp);
        int interval = ticks(DEFAULTS.bodyContactInterval());
        steps(e, interval - 1);
        assertEquals(9, fly.hp);
        e.input(1, e.epoch, 3, -1, 0, e.body().x, e.body().y, false);
        e.step();
        assertEquals(8, fly.hp);
        assertTrue(fly.x > edge);
    }

    @Test void bodyStopsADashCrossingWithoutUsingUpItsDamageProtection() {
        Engine e = match();
        kirill(e).phase = INTERVIEW;
        Engine.Player fly = e.players.get(1);
        double edge = e.body().x - DEFAULTS.bodyRadiusX() - Engine.PLAYER_RADIUS;
        place(fly, edge - 2, e.body().y);
        e.input(1, e.epoch, 1, 1, 0, e.body().x, e.body().y, false, true);
        e.step();
        assertTrue(fly.x < edge);
        assertEquals(10, fly.hp);
        assertTrue(fly.invulnerableUntil > e.motionTick);
    }

    private static KirillHazards.Flight bringQuestionToBoss(Engine e) {
        KirillHazards.Flight question = kirill(e).hazards.flights.stream().filter(f -> f.kind == QUESTION).findFirst().orElseThrow();
        question.x = e.body().x - DEFAULTS.bodyRadiusX() - DEFAULTS.questionBossPadding() - 2;
        question.y = e.body().y;
        question.vx = 365;
        question.vy = 0;
        return question;
    }

    private static KirillHazards.Flight incomingQuestion(Engine e, double x, double y, double vx, double vy) {
        var question=kirill(e).hazards.flights.stream().filter(f->f.kind==QUESTION).findFirst().orElseThrow();
        question.x=x; question.y=y; question.vx=vx; question.vy=vy;
        return question;
    }

    @Test void incomingQuestionsDealOneHpInEveryCombatPhaseAndSendConfirmedDamage() {
        for(var phase : new Kirill.Phase[]{PREPARATION,INTERVIEW,FINAL}) {
            Engine e=match(); slowBoss(e,4000); kirill(e).phase=phase;
            place(e.players.get(1),300,800); place(e.players.get(2),1600,800); e.step(); e.frame();
            int id=incomingQuestion(e,200,800,12000,0).id;
            e.step(); assertEquals(9,e.players.get(1).hp); assertEquals(10,e.players.get(2).hp);
            assertEquals(0,e.players.get(1).stunnedUntil);
            assertTrue(kirill(e).hazards.flights.stream().anyMatch(f->f.id==id));
            ByteBuffer snapshot=ByteBuffer.wrap(e.snapshotFrame()).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(0x48555231,snapshot.getInt(440)); assertEquals(0,snapshot.getInt(444));
            ByteBuffer frame=ByteBuffer.wrap(e.frame()).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(1,frame.getInt(444)); assertEquals(1,frame.getInt(448)); assertEquals(1,frame.getFloat(464));
            assertEquals(e.tick,frame.getInt(468));
        }
    }

    @Test void incomingQuestionsPassProtectedDeadAndWaitingFliesAndRespectRewind() {
        for(int protection=0;protection<5;protection++) {
            Engine e=match(); slowBoss(e,4000);
            var p=e.players.get(1); place(p,300,800); place(e.players.get(2),1600,800); e.step();
            int id=incomingQuestion(e,200,800,12000,0).id;
            switch(protection) {
                case 0 -> p.invulnerableUntil=100;
                case 1 -> p.buff.ghostUntil=100;
                case 2 -> p.hp=0;
                case 3 -> p.inRound=false;
                case 4 -> { e.pickups.remember(e); p.hp=1; p.buff.flags|=Pickups.REWIND; }
            }
            e.step();
            assertEquals(protection==2?0:10,p.hp);
            assertTrue(kirill(e).hazards.flights.stream().anyMatch(f->f.id==id));
            if(protection==4) assertEquals(e.motionTick,p.buff.rewindTick);
        }
    }

    @Test void incomingQuestionHitsEveryFlyBeforeItsBossIntersectionAndStillMumbles() {
        for(boolean bossFirst : new boolean[]{false,true}) {
            Engine e=match(); slowBoss(e,4000); kirill(e).phase=INTERVIEW;
            place(e.players.get(1),e.body().x + (bossFirst?210:-110),e.body().y); place(e.players.get(2),e.body().x + (bossFirst?640:-210),e.body().y); e.step();
            var question=incomingQuestion(e,e.body().x - 360,e.body().y,36000,0);
            e.step(); assertEquals(bossFirst?10:9,e.players.get(1).hp);
            assertEquals(bossFirst?10:9,e.players.get(2).hp);
            assertFalse(kirill(e).hazards.flights.contains(question) && question.kind==QUESTION);
            assertEquals(KirillHazards.MUMBLE_COUNT,mumbles(e));
            assertTrue(kirill(e).embarrassedUntil>e.motionTick);
        }
    }

    @Test void questionsAndPhrasesPierceMultipleFliesOnlyOnceIncludingAfterPoolReuse() {
        for(var kind : new KirillHazards.Kind[]{QUESTION,MUMBLE}) {
            Engine e=match(); slowBoss(e,4000);
            place(e.players.get(1),300,800); place(e.players.get(2),500,800); e.step();
            var question=incomingQuestion(e,200,800,24000,0); question.kind=kind;
            e.step();
            assertEquals(9,e.players.get(1).hp); assertEquals(9,e.players.get(2).hp);
            assertEquals(600,question.x); assertEquals(2,question.hits);
            assertTrue(kirill(e).hazards.flights.contains(question));
            question.x=200; question.kind=MUMBLE;
            e.step();
            assertEquals(9,e.players.get(1).hp); assertEquals(9,e.players.get(2).hp);
            assertEquals(2,question.hits);

            kirill(e).hazards.clear();
            steps(e,ticks(DEFAULTS.questionInterval()));
            var reused=incomingQuestion(e,200,800,24000,0);
            assertSame(question,reused); assertEquals(0,reused.hits);
            e.step();
            assertEquals(8,e.players.get(1).hp); assertEquals(8,e.players.get(2).hp);
        }
    }
    @Test void oneQuestionRemembersEveryHitInAFullRoom() {
        Engine e = new Engine(java.util.List.of(Encounters.KIRILL));
        for (int id = 1; id <= Engine.MAX_PLAYERS; id++) e.join(id, "Fly " + id);
        EncounterTestSupport.startPlaying(e, 1); slowBoss(e, 4000);
        for (var p : e.players.values()) place(p, 500, 800);
        e.step();
        var question = incomingQuestion(e, 200, 800, 24000, 0);
        e.step(); question.x = 200; question.kind = MUMBLE; e.step();
        assertEquals(Engine.MAX_PLAYERS, question.hits);
        for (var p : e.players.values()) assertEquals(9, p.hp);
    }

    @Test void protectedQuestionContactDoesNotSpendTheLaterHitButRewindDoes() {
        for(boolean rewind : new boolean[]{false,true}) {
            Engine e=match(); slowBoss(e,4000);
            var p=e.players.get(1); place(p,300,800); place(e.players.get(2),1600,800); e.step();
            var question=incomingQuestion(e,300,800,0,0);
            if(rewind) { e.pickups.remember(e); p.hp=1; p.buff.flags|=Pickups.REWIND; }
            else p.invulnerableUntil=100;
            e.step(); assertEquals(10,p.hp);
            p.invulnerableUntil=0; place(p,300,800);
            e.step(); assertEquals(rewind?10:9,p.hp);
            steps(e,5); assertEquals(rewind?10:9,p.hp);
            assertTrue(kirill(e).hazards.flights.contains(question));
        }
    }

    @Test void keyboardsStillStopAtTheFirstVulnerableFly() {
        Engine e=match(); slowBoss(e,4000);
        place(e.players.get(1),500,800); place(e.players.get(2),300,800); e.step();
        var keyboard=incomingQuestion(e,200,800,24000,0); keyboard.kind=KEYBOARD;
        e.step();
        assertEquals(10,e.players.get(1).hp); assertEquals(8,e.players.get(2).hp);
        assertFalse(kirill(e).hazards.flights.contains(keyboard));
    }

    @Test void incomingQuestionsSweepMovingPlayersWithoutTextGeometry() {
        Engine e=match(); slowBoss(e,4000);
        var p=e.players.get(1); place(p,250,800); place(e.players.get(2),1600,800); e.step();
        incomingQuestion(e,300,800,0,0); p.beforeX=250; p.x=350;
        e.tick++; e.motionTick++; kirill(e).hazards.step(e,kirill(e),e.body().x,e.body().y);
        assertEquals(9,p.hp);
    }

    @Test void incomingQuestionsUseTheExistingQuestionBalanceAndWaveGrowth() throws Exception {
        Engine e=match(); slowBoss(e,4000);
        var json=new com.fasterxml.jackson.databind.ObjectMapper();
        com.fasterxml.jackson.databind.node.ObjectNode settings=json.valueToTree(e.settings);
        ((com.fasterxml.jackson.databind.node.ObjectNode)settings.get("damage")).put("question",2.3);
        ((com.fasterxml.jackson.databind.node.ObjectNode)settings.get("scaling")).put("question",50);
        e.settings=json.treeToValue(settings,Settings.class); e.wave=2;
        place(e.players.get(1),300,800); place(e.players.get(2),1600,800); e.step();
        incomingQuestion(e,200,800,12000,0); e.step();
        assertEquals(6.5,e.players.get(1).hp,1e-9);
    }

    @Test void firstZeroPausesAndRevivesButSecondZeroClearsTheWaveAndOldNukesCannotCrossLives() {
        Engine e = match();
        Engine.Player p = e.players.get(1);
        e.pickups.apply(e, p, Pickups.Kind.NUKE);
        e.step();
        e.spawn(0, e.body().x, e.body().y, 0, 3000, e.bossMaxHp(), 0);
        e.step();
        assertEquals(TRANSFORMATION, kirill(e).phase);
        assertEquals(Engine.State.PLAYING, e.state);
        assertEquals(0, e.body().hp);
        assertEquals(0, kirill(e).hazards.size());
        assertTrue(e.bullets.isEmpty());
        int motion = e.motionTick;

        steps(e, ticks(DEFAULTS.transformationDuration()) - 1);
        assertTrue(e.cinematic());
        assertEquals(motion, e.motionTick);
        e.step();
        assertEquals(FINAL, kirill(e).phase);
        assertEquals(e.bossMaxHp(), e.body().hp);
        e.step();
        assertTrue(kirill(e).hazards.flights.stream().anyMatch(f -> f.kind == COCONUT));
        assertTrue(kirill(e).hazards.flights.stream().anyMatch(f -> f.kind == QUESTION));
        steps(e, 45);
        assertEquals(e.bossMaxHp(), e.body().hp);
        e.spawn(0, e.body().x, e.body().y, 0, 3000, e.bossMaxHp(), 0);
        e.step();
        // The second zero brings the angel instead of clearing the wave.
        assertEquals(ANGEL, kirill(e).phase);
        assertFalse(e.waveCleared);
        assertTrue(e.cinematic());
        assertTrue(kirill(e).hazards.flights.stream().noneMatch(f -> f.kind == COCONUT || f.kind == QUESTION));
        motion = e.motionTick;
        int angel = ticks(DEFAULTS.angelDuration());
        steps(e, angel / 2);
        assertEquals(e.bossMaxHp(), e.body().hp, "The angel restores Kirill's health before carrying him away");
        steps(e, angel - angel / 2 - 1);
        assertEquals(ANGEL, kirill(e).phase);
        assertEquals(motion, e.motionTick);
        e.step();
        assertEquals(FINALE, kirill(e).phase);
        assertEquals(e.combat().andreyHp(), e.bossMaxHp());
        assertEquals(e.bossMaxHp(), e.body().hp);
        assertEquals(e.combat().dimaHp(), kirill(e).duo.dimaHp);
        e.spawn(0, e.body().x, e.body().y, 0, 3000, e.bossMaxHp(), 0);
        e.step();
        assertEquals(0, e.body().hp);
        assertFalse(e.waveCleared, "Dima still stands");
        kirill(e).duo.dimaHp = 1;
        e.spawn(0, kirill(e).duo.dimaX, kirill(e).duo.dimaY, 0, 3000, 5, 0);
        e.step();
        assertEquals(0, kirill(e).duo.dimaHp);
        assertFalse(e.waveCleared, "Yaroslav still stands");
        var car = kirill(e).car;
        e.spawn(0, car.x, car.y, 0, 3000, e.combat().yaroslavHp(), 0);
        e.step();
        assertEquals(Engine.State.PLAYING, e.state); assertTrue(e.waveCleared);
        assertEquals(0, kirill(e).hazards.size());
        e.step();
        assertEquals(PREPARATION, kirill(e).phase);
        assertEquals(0, p.stunnedUntil + p.pullUntil + p.nextKirillContactTick);
    }

    @Test void coconutHealsWhenFallingOntoTheBossAndMockPullsAfterExactlyNinetyTicks() {
        Engine e = match();
        kirill(e).phase = FINAL;
        slowBoss(e, 300);
        e.body().hp = 50;
        var falling = kirill(e).hazards.spawnCoconut(e, e.body().x, e.body().y + 100);
        falling.y = e.body().y - DEFAULTS.bodyRadiusY() - DEFAULTS.coconutRadius() - 2;
        int fallingId = falling.id;
        e.step();
        assertEquals(50 + e.bossMaxHp() * .08, e.body().hp);
        assertFalse(kirill(e).hazards.flights.stream().anyMatch(f -> f.id == fallingId));

        Engine.Player near = e.players.get(1), far = e.players.get(2);
        near.invulnerableUntil = far.invulnerableUntil = 300;
        place(near, 430, 800);
        place(far, 650, 800);
        var coconut = kirill(e).hazards.spawnCoconut(e, 300, 800);
        coconut.y = 797;
        coconut.mock = true;
        e.step();
        assertEquals(CRACKING, coconut.kind);
        int cracking = ticks(DEFAULTS.coconutCrackDuration());
        int pull = ticks(DEFAULTS.coconutPullDuration());
        int deadline = e.motionTick + cracking;
        assertEquals(deadline, coconut.until);
        steps(e, cracking - 1);
        assertEquals(0, near.pullUntil);
        e.step();
        assertEquals(deadline + pull + 1, near.pullUntil);
        assertEquals(0, far.pullUntil);
        assertTrue(kirill(e).hazards.flights.stream().anyMatch(f -> f.kind == KEYBOARD));
        steps(e, pull);
        assertEquals(300, near.x, 1e-9);
        assertEquals(800, near.y, 1e-9);
        assertEquals(10, near.hp);
    }

    @Test void shellsInterceptThreeToFiveShotsThenBlast() {
        for (int hits = 3; hits <= 5; hits++) {
            Engine e = match();
            kirill(e).phase = FINAL;
            slowBoss(e, 300);
            Engine.Player host = e.players.get(1), guest = e.players.get(2);
            place(host, 575, 540);
            place(guest, 730, 575);
            var coconut = kirill(e).hazards.spawnCoconut(e, 805, 540);
            coconut.y = 540;
            coconut.variant = hits;
            coconut.mock = true;
            int id = coconut.id;
            for (int i = 1; i <= hits; i++) {
                e.spawn(0, 744, 540, 0, 3000, 100_000, 0);
                e.step();
                assertEquals(e.bossMaxHp(), e.body().hp);
                if (i < hits) assertEquals(hits - i, coconut.variant);
            }
            assertFalse(kirill(e).hazards.flights.stream().anyMatch(f -> f.id == id));
            assertEquals(10, host.hp);
            assertEquals(6, guest.hp);
            assertEquals(0, guest.pullUntil);
            assertTrue(kirill(e).hazards.flights.stream().anyMatch(f -> f.kind == KEYBOARD));
        }
    }
}
