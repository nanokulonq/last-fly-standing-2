package game;

import java.util.List;
import org.junit.jupiter.api.Test;
import static game.EncounterTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class TimurSpecialAttacksTest {
    private Engine arena(int players) {
        Engine e = new Engine(List.of(Encounters.TIMUR));
        e.settings = new Settings(1000, 1, 2, 400, 500, 100000, 0, 1, 2, .1, 480);
        for (int i = 1; i <= players; i++) e.join(i, "Fly " + i);
        startPlaying(e, 1);
        timur(e).bossCooldown = timur(e).kickCooldown = 1e9;
        timur(e).rain.nextSpawn = e.pickups.nextHeart = e.pickups.nextUpgrade = 1e9;
        return e;
    }
    private void steps(Engine e, int count) { for (int i = 0; i < count; i++) e.step(); }

    @Test void volleysStartEveryFiveSecondsAndCaptureOnlyLivingParticipants() {
        Engine e = arena(10); var f = timur(e);
        e.players.get(9).hp = 0; e.leave(10);
        e.join(11, "Spectator");
        steps(e, 299); assertFalse(f.volleyActive());
        e.step(); assertEquals(1, f.volleySerial);
        for (int i = 0; i < 8; i++) {
            assertEquals(i + 1, f.volley[i].target);
            assertEquals(TimurEncounter.TonguePhase.WARNING, f.volley[i].tonguePhase);
            assertEquals(e.tick, f.volley[i].tongueStarted);
        }
        assertEquals(TimurEncounter.TonguePhase.IDLE, f.volley[8].tonguePhase);
        steps(e, 299); assertEquals(1, f.volleySerial);
        e.step(); assertEquals(2, f.volleySerial);
    }

    @Test void volleyBranchesShareDamageHistoryAndLostTargetsNeverTransfer() {
        Engine e = arena(2); var f = timur(e);
        var a = e.players.get(1); var b = e.players.get(2);
        a.x = b.x = e.body().x + 450; a.y = b.y = e.body().y + TimurEncounter.MOUTH_Y;
        f.volleyIn = 1; e.step(); steps(e, 36 + 6);
        assertEquals(999, a.hp); assertEquals(999, b.hp);
        assertTrue(a.forcedUntil > e.motionTick);
        e.leave(2); e.step();
        assertEquals(TimurEncounter.TonguePhase.RETRACTING, f.volley[1].tonguePhase);
        steps(e, 60); assertFalse(f.volleyActive()); assertEquals(999, a.hp);
    }

    @Test void spinHasNoTargetAndStopsAfterTwoTurnsAtThreeHundredDegreesPerSecondInBothLives() {
        for (boolean finale : new boolean[]{false, true}) {
            Engine e = arena(1); var f = timur(e); var b = f.bruno;
            if (finale) { f.phase = TimurEncounter.Phase.FINAL; e.body().hp = 0; }
            b.phase = Bruno.Phase.COOLDOWN; b.started = e.tick; b.x = 1000; b.y = 900;
            b.spinIn = 1; e.step(); assertEquals(1, b.spinPhase);
            double x = b.x, y = b.y;
            steps(e, 36); assertEquals(2, b.spinPhase); assertEquals(0, b.spinLeft);
            e.players.get(1).x = 3000; e.players.get(1).y = 1900;
            steps(e, 60);
            assertEquals(Math.toRadians(300), b.spinLeft, 1e-9);
            assertEquals(b.spinLeft, b.spinRight, 1e-9, "Both eyes emit parallel rays");
            assertEquals(x, b.x); assertEquals(y, b.y);
            steps(e, 83); assertEquals(2, b.spinPhase);
            assertEquals(Math.toRadians(715), b.spinLeft, 1e-9);
            e.step(); assertEquals(0, b.spinPhase);
            assertEquals(Math.PI * 4, b.spinLeft, 1e-9);
            assertEquals(b.spinLeft, b.spinRight, 1e-9);
            steps(e, 29); assertEquals(0, b.spinPhase); assertEquals(Bruno.Phase.COOLDOWN, b.phase);
            e.step(); assertEquals(Bruno.Phase.WARNING, b.phase);
        }
    }

    @Test void stunCancelsSpecialsAndMotionDeadlinesSurviveRepeatedInterruption() {
        Engine e = arena(2); var f = timur(e); var b = f.bruno;
        f.phase = TimurEncounter.Phase.FINAL; b.phase = Bruno.Phase.COOLDOWN;
        f.volleyIn = b.spinIn = 1; e.step();
        for (var target : e.targets.all()) target.stun(e.motionTick, e.motionTick + 60);
        e.targets.flushInterruptions();
        assertFalse(f.volleyActive()); assertEquals(0, b.spinPhase);
        int ready = e.motionTick + 300;
        assertEquals(ready, f.volleyReadyAt); assertEquals(ready, b.spinReadyAt);
        steps(e, 30);
        for (var target : e.targets.all()) target.stun(e.motionTick, e.motionTick + 60);
        e.targets.flushInterruptions();
        assertEquals(ready, f.volleyReadyAt); assertEquals(ready, b.spinReadyAt);
        while (e.motionTick < ready - 1) e.step();
        assertEquals(1, f.volleySerial); assertEquals(0, b.spinPhase);
        // Keep the ordinary salvo in cooldown so this checks the stun deadline itself.
        b.phase = Bruno.Phase.COOLDOWN; b.started = e.tick;
        e.step(); assertEquals(2, f.volleySerial); assertEquals(1, b.spinPhase);
        f.pause(e, true); b.defeat(e);
        assertFalse(f.volleyActive()); assertEquals(0, b.spinPhase);
    }

    @Test void rotatingBeamsSweepBetweenDirectionsAndShareTheDamageInterval() {
        Engine e = arena(1); var b = timur(e).bruno; var p = e.players.get(1);
        b.phase = Bruno.Phase.COOLDOWN; b.x = 1000; b.y = 900;
        b.spinIn = 1; p.x = b.x + 1000; p.y = b.eyeY() + 90;
        e.step(); steps(e, 36);
        assertEquals(1000, p.hp, "The initial horizontal rays miss this fly");
        e.step(); assertEquals(999, p.hp, "A five-degree rotation sweeps over the fly");
        steps(e, 29); assertEquals(999, p.hp, "Further revolutions share the per-fly interval");
        steps(e, 44); assertTrue(p.hp < 999);
    }

    @Test void finalSpinStepSweepsToTwoFullTurnsThenBecomesHarmless() {
        Engine e = arena(1); var b = timur(e).bruno; var p = e.players.get(1);
        b.phase = Bruno.Phase.COOLDOWN; b.x = 1000; b.y = 900; b.spinIn = 1;
        e.step(); steps(e, 36 + 143);
        p.x = b.x + 1000; p.y = b.eyeY() - 40; p.nextLaserHitTick = e.tick;
        double hp = p.hp;
        e.step(); assertEquals(hp - 1, p.hp, "The last five degrees still deal swept damage");
        assertEquals(0, b.spinPhase); assertEquals(Math.PI * 4, b.spinLeft, 1e-9);
        p.nextLaserHitTick = e.tick;
        steps(e, 29); assertEquals(hp - 1, p.hp);
        assertEquals(Math.PI * 4, b.spinLeft, 1e-9, "Rotation never enters a third turn");
    }

    @Test void teamSlowHalvesSpecialCadenceAndSnapshotsDoNotAdvanceIt() {
        Engine e = arena(2); var f = timur(e);
        e.pickups.slowUntil = 10000;
        steps(e, 598); assertFalse(f.volleyActive());
        e.snapshotFrame(); e.snapshotFrame(true); assertEquals(0, f.volleySerial);
        steps(e, 2); assertEquals(1, f.volleySerial);
        assertArrayEquals(e.snapshotFrame(), FrameSections.legacy(e.snapshotFrame(true)));
    }

    @Test void tongueModesWaitForFullRetractionAndHalfASecondInBothDirections() {
        for (var stage : new TimurEncounter.Phase[]{TimurEncounter.Phase.OPENING, TimurEncounter.Phase.TURNSTILES, TimurEncounter.Phase.FINAL}) {
            Engine e = arena(2); var f = timur(e);
            f.phase = stage; f.bossCooldown = 0; f.volleyIn = 2;
            e.step(); assertEquals(TimurEncounter.TonguePhase.WARNING, f.tonguePhase);
            do {
                e.step(); assertFalse(f.volleyActive(), "A due volley must wait for the ordinary tongue");
            } while (f.tonguePhase != TimurEncounter.TonguePhase.IDLE);
            steps(e, 29); assertFalse(f.volleyActive());
            e.step(); assertTrue(f.volleyActive(), "The queued volley starts exactly 0.5 s after retraction");
            f.bossCooldown = 0;
            do {
                e.step(); assertEquals(TimurEncounter.TonguePhase.IDLE, f.tonguePhase);
            } while (f.volleyActive());
            steps(e, 29); assertEquals(TimurEncounter.TonguePhase.IDLE, f.tonguePhase);
            e.step(); assertEquals(TimurEncounter.TonguePhase.WARNING, f.tonguePhase);
        }
    }

    @Test void brunoQueuesSpinAfterTrackedSalvoAndWaitsHalfASecondBeforeTrackingAgain() {
        for (boolean finale : new boolean[]{false, true}) {
            Engine e = arena(1); var f = timur(e); var b = f.bruno;
            if (finale) { f.phase = TimurEncounter.Phase.FINAL; e.body().hp = 0; }
            b.phase = Bruno.Phase.APPROACH; b.spinIn = 2;
            e.step(); assertEquals(Bruno.Phase.WARNING, b.phase);
            do {
                e.step(); assertEquals(0, b.spinPhase, "A due spin must wait through warning and firing");
            } while (b.phase != Bruno.Phase.COOLDOWN);
            steps(e, 29); assertEquals(0, b.spinPhase);
            e.step(); assertEquals(1, b.spinPhase);
            double x = b.x, y = b.y;
            do {
                e.step(); assertEquals(Bruno.Phase.COOLDOWN, b.phase);
                assertEquals(x, b.x); assertEquals(y, b.y);
                assertEquals(b.spinLeft, b.spinRight, 1e-9);
            } while (b.spinPhase != 0);
            steps(e, 29); assertEquals(Bruno.Phase.COOLDOWN, b.phase);
            e.step(); assertEquals(Bruno.Phase.WARNING, b.phase);
        }
    }

    @Test void recoveryGapsUseActionTimeUnderTeamSlow() {
        Engine e = arena(1); var f = timur(e); var b = f.bruno;
        f.phase = TimurEncounter.Phase.FINAL;
        f.volleyIn = b.spinIn = 1; b.phase = Bruno.Phase.COOLDOWN;
        e.step();
        while (f.volleyActive() || b.spinPhase != 0) e.step();
        // Start new final steps of both attacks together, then count their shared recovery.
        f.volley[0].beginTongue(e, e.players.get(1), 1, 2);
        f.volley[0].tonguePhase = TimurEncounter.TonguePhase.RETRACTING;
        f.volley[0].tongueStarted = e.tick - 15;
        b.spinPhase = 2; b.spinStarted = e.tick - 144;
        f.bossCooldown = 0;
        e.step();
        assertFalse(f.volleyActive()); assertEquals(0, b.spinPhase);
        e.pickups.slowUntil = 10000;
        steps(e, 58);
        assertEquals(TimurEncounter.TonguePhase.IDLE, f.tonguePhase);
        assertEquals(Bruno.Phase.COOLDOWN, b.phase);
        steps(e, 2);
        assertEquals(TimurEncounter.TonguePhase.WARNING, f.tonguePhase);
        assertEquals(Bruno.Phase.WARNING, b.phase);
    }
}
