package game;

import static game.EncounterTestSupport.*;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TimurTest {
    Engine arena(int count) {
        Engine e = new Engine(java.util.List.of(Encounters.TIMUR));
        e.settings = new Settings(100,10,10,300,700,5000,100,1,3,.06,540);
        for (int i = 1; i <= count; i++) e.join(i, "Fly " + i);
        EncounterTestSupport.startPlaying(e, 1);
        timur(e).kickCooldown = 1e9; // Isolate tongue timing/damage from the separately tested kick.
        timur(e).rain.nextSpawn = 1e9; // Isolate tongue mechanics from the independently tested background rain.
        timur(e).volleyIn = Integer.MAX_VALUE; // Isolate ordinary strikes from the separately tested volley scheduler.
        for (Engine.Player p : e.players.values()) { p.x = e.body().x + 440 + p.id * 20; p.y = e.body().y - 26; }
        return e;
    }
    void steps(Engine e, int n) { for (int i = 0; i < n; i++) e.step(); }
    void until(Engine e, TimurEncounter.TonguePhase phase) {
        for (int i = 0; i < 400 && timur(e).tonguePhase != phase; i++) e.step();
        assertEquals(phase, timur(e).tonguePhase);
    }
    @Test void defaultsAndTongueBounds() {
        assertEquals(1, Settings.defaults().tongueDamage()); assertEquals(2, Settings.defaults().tongueCooldown());
        assertEquals(.1, Settings.defaults().tongueExtendDuration()); assertEquals(480, Settings.defaults().tongueChaseSpeed());
        assertThrows(IllegalArgumentException.class, () -> new Settings(100, 10, 10, 300, 700, 5000, 100, -.1, 3, .06, 540));
        assertThrows(IllegalArgumentException.class, () -> new Settings(100, 10, 10, 300, 700, 5000, 100, 1, -1, .06, 540));
        assertThrows(IllegalArgumentException.class, () -> new Settings(100, 10, 10, 300, 700, 5000, 100, 1, Double.NaN, .06, 540));
    }
    @Test void speedSettingsRejectOutOfRangeAndNonFiniteValues() {
        for (double duration : new double[]{0, .049, 2.01, Double.NaN, Double.POSITIVE_INFINITY})
            assertThrows(IllegalArgumentException.class, () -> new Settings(100, 10, 10, 300, 700, 5000, 100, 1, 3, duration, 540));
        for (double speed : new double[]{0, .99, 5000.01, Double.NaN, Double.POSITIVE_INFINITY})
            assertThrows(IllegalArgumentException.class, () -> new Settings(100, 10, 10, 300, 700, 5000, 100, 1, 3, .06, speed));
        assertDoesNotThrow(() -> new Settings(100, 10, 10, 300, 700, 5000, 100, 1, 3, .05, 1));
        assertDoesNotThrow(() -> new Settings(100, 10, 10, 300, 700, 5000, 100, 1, 3, 2, 5000));
    }
    @Test void customDurationAndAbsoluteChaseSpeedDriveTheSimulation() {
        Engine e = arena(1);
        e.settings = new Settings(100, 10, 10, 300, 700, 5000, 100, 1, 3, .2, 210);
        until(e, TimurEncounter.TonguePhase.EXTENDING);
        double mouth = e.body().x + TimurEncounter.MOUTH_X;
        steps(e, 6); assertEquals(TimurEncounter.TonguePhase.EXTENDING, timur(e).tonguePhase);
        assertEquals(mouth + (timur(e).strikeX - mouth) / 2, timur(e).tipX, 1e-8);
        steps(e, 6); assertEquals(TimurEncounter.TonguePhase.CHASING, timur(e).tonguePhase);
        e.players.get(1).x += 200; double x = timur(e).tipX, y = timur(e).tipY; e.step();
        assertEquals(210 * Engine.DT, Math.hypot(timur(e).tipX - x, timur(e).tipY - y), 1e-8);
    }
    @Test void defaultLungeCompletesInSixSimulationSteps() {
        Engine e = arena(1); e.settings = Settings.defaults(); until(e, TimurEncounter.TonguePhase.EXTENDING);
        steps(e, 5); assertEquals(TimurEncounter.TonguePhase.EXTENDING, timur(e).tonguePhase);
        e.step(); assertEquals(TimurEncounter.TonguePhase.CHASING, timur(e).tonguePhase);
    }
    @Test void firstWarningWaitsForTheDefaultCooldownWhileTimurPursues() {
        Engine e = new Engine(java.util.List.of(Encounters.TIMUR));
        e.join(1, "Fly 1"); EncounterTestSupport.startPlaying(e, 1); timur(e).rain.nextSpawn = 1e9;
        double startY = e.body().y;
        steps(e, 119);
        assertEquals(TimurEncounter.TonguePhase.IDLE, timur(e).tonguePhase);
        assertEquals(0, timur(e).attackId);
        assertTrue(e.body().y > startY);
        e.step();
        assertEquals(TimurEncounter.TonguePhase.WARNING, timur(e).tonguePhase);
        assertEquals(1, timur(e).attackId);
    }
    @Test void zeroCooldownStartsTheWarningOnTheFirstStep() {
        Engine e = new Engine(java.util.List.of(Encounters.TIMUR));
        e.join(1, "Fly 1");
        e.configure(1, new Settings(100, 10, 10, 300, 700, 5000, 100, 1, 0, .06, 540));
        EncounterTestSupport.startPlaying(e, 1); e.step();
        assertEquals(TimurEncounter.TonguePhase.WARNING, timur(e).tonguePhase);
    }
    @Test void selectsNearestToMouthAndKeepsSelectedTarget() {
        Engine e = arena(3); Engine.Player a = e.players.get(1), b = e.players.get(2);
        a.x = b.x = e.body().x + TimurEncounter.MOUTH_X; a.y = e.body().y + 10; b.y = e.body().y - 60;
        e.players.get(3).hp = 0; until(e, TimurEncounter.TonguePhase.WARNING); assertEquals(2, timur(e).target);
        a.y = e.body().y + TimurEncounter.MOUTH_Y; e.step(); assertEquals(2, timur(e).target);
        until(e, TimurEncounter.TonguePhase.CHASING); assertEquals(2, timur(e).target);
    }
    @Test void warningTracksThenLocksForTheDodgeWindow() {
        Engine e = arena(1); Engine.Player p = e.players.get(1); until(e, TimurEncounter.TonguePhase.WARNING);
        for (int i = 0; i < 20; i++) { p.x -= 2; e.step(); assertEquals(p.x, timur(e).strikeX, 1e-8); }
        steps(e, 6); double locked = timur(e).strikeX; p.x += 100;
        steps(e, 9); assertEquals(locked, timur(e).strikeX); assertEquals(TimurEncounter.TonguePhase.WARNING, timur(e).tonguePhase);
        e.step(); assertEquals(TimurEncounter.TonguePhase.EXTENDING, timur(e).tonguePhase);
        assertEquals(locked, timur(e).strikeX);
    }
    @Test void lungeAndShaftDamageEachFlyOnlyOncePerAttack() {
        Engine e = arena(2); Engine.Player victim = e.players.get(1), crossing = e.players.get(2);
        crossing.x = e.body().x + 890; until(e, TimurEncounter.TonguePhase.EXTENDING);
        crossing.x = e.body().x + 35; crossing.y = e.body().y + TimurEncounter.MOUTH_Y;
        steps(e, 1); assertEquals(99, crossing.hp); assertEquals(100, victim.hp);
        until(e, TimurEncounter.TonguePhase.RETRACTING);
        assertEquals(99, crossing.hp); assertEquals(99, victim.hp);
        assertTrue(crossing.tongueHitTick > 0); assertTrue(victim.tongueHitTick > crossing.tongueHitTick);
    }
    @Test void tipChasesAtConfiguredSpeedAndBossStaysStill() {
        Engine e = arena(1); until(e, TimurEncounter.TonguePhase.WARNING);
        double x = e.body().x, y = e.body().y;
        until(e, TimurEncounter.TonguePhase.CHASING); Engine.Player p = e.players.get(1);
        p.x += 200; double tx = timur(e).tipX, ty = timur(e).tipY; e.step();
        assertEquals(e.settings.tongueChaseSpeed() * Engine.DT, Math.hypot(timur(e).tipX - tx, timur(e).tipY - ty), 1e-8);
        until(e, TimurEncounter.TonguePhase.IDLE); assertEquals(x, e.body().x); assertEquals(y, e.body().y);
        e.step(); assertTrue(e.body().x > x);
    }
    @Test void chaseSpeedIsIndependentOfPlayerMovementSpeed() {
        for (double playerSpeed : new double[]{100,400,1000}) {
            Engine e = arena(1);
            e.settings = new Settings(100,10,10,playerSpeed,700,5000,100,1,3,.1,600);
            until(e,TimurEncounter.TonguePhase.CHASING); e.players.get(1).x += 200;
            double x = timur(e).tipX, y = timur(e).tipY; e.step();
            assertEquals(600*Engine.DT,Math.hypot(timur(e).tipX-x,timur(e).tipY-y),1e-8);
        }
    }
    @Test void retractionCannotDamageANewFly() {
        Engine e = arena(2); Engine.Player p = e.players.get(2); p.x = e.body().x + 890;
        until(e, TimurEncounter.TonguePhase.RETRACTING); p.x = e.body().x + 45; p.y = e.body().y + TimurEncounter.MOUTH_Y;
        until(e, TimurEncounter.TonguePhase.IDLE); assertEquals(100, p.hp);
        assertEquals(e.body().x + TimurEncounter.MOUTH_X, timur(e).tipX, 1e-8);
        assertEquals(e.body().y + TimurEncounter.MOUTH_Y, timur(e).tipY, 1e-8);
    }
    @Test void cooldownOnlyStartsAfterFullRetraction() {
        Engine e = arena(1); until(e, TimurEncounter.TonguePhase.RETRACTING);
        assertEquals(0, timur(e).bossCooldown, 1e-9);
        steps(e, 14); assertEquals(TimurEncounter.TonguePhase.RETRACTING, timur(e).tonguePhase); assertEquals(0, timur(e).bossCooldown, 1e-9);
        e.step(); assertEquals(TimurEncounter.TonguePhase.IDLE, timur(e).tonguePhase); assertEquals(3, timur(e).bossCooldown);
        steps(e, 179); assertEquals(TimurEncounter.TonguePhase.IDLE, timur(e).tonguePhase);
        e.step(); assertEquals(TimurEncounter.TonguePhase.WARNING, timur(e).tonguePhase);
    }
    @Test void deadOrDisconnectedTargetsCancelInsteadOfTransferringTheAttack() {
        for (boolean disconnect : new boolean[]{false, true}) {
            Engine e = arena(2); until(e, TimurEncounter.TonguePhase.CHASING); int selected = timur(e).target;
            if (disconnect) e.leave(selected); else e.players.get(selected).hp = 0;
            e.step(); assertEquals(TimurEncounter.TonguePhase.RETRACTING, timur(e).tonguePhase); assertEquals(selected, timur(e).target);
            until(e, TimurEncounter.TonguePhase.IDLE); steps(e, 180);
            assertEquals(TimurEncounter.TonguePhase.WARNING, timur(e).tonguePhase); assertNotEquals(selected, timur(e).target);
        }
    }
    @Test void attackingInAnyDirectionUsesTheSameCollisionCurve() {
        for (double angle : new double[]{0, Math.PI / 2, Math.PI, -Math.PI / 2, .7, -2.4}) {
            Engine e = arena(1); Engine.Player p = e.players.get(1);
            p.x = e.body().x + TimurEncounter.MOUTH_X + Math.cos(angle) * 300;
            p.y = e.body().y + TimurEncounter.MOUTH_Y + Math.sin(angle) * 300;
            until(e, TimurEncounter.TonguePhase.CHASING);
            assertEquals(99, p.hp); assertEquals(timur(e).strikeX, timur(e).tipX, 1e-8); assertEquals(timur(e).strikeY, timur(e).tipY, 1e-8);
            assertTrue(e.bullets.isEmpty(), "Timur never shoots projectiles");
        }
    }
    @Test void movingFlyCannotTunnelThroughTheExtendedShaft() {
        Engine e = arena(2); Engine.Player p = e.players.get(2); p.x = e.body().x + 890;
        e.settings = new Settings(100, 10, 10, 1000, 700, 5000, 0, 1, 3, .06, 540);
        until(e, TimurEncounter.TonguePhase.CHASING);
        // At u=.5, the horizontal tongue bends upward by .046875 of its length.
        p.x = (e.body().x + TimurEncounter.MOUTH_X + timur(e).tipX) / 2;
        p.y = e.body().y + TimurEncounter.MOUTH_Y - (timur(e).tipX - e.body().x - TimurEncounter.MOUTH_X) * .046875 - 35;
        e.input(p.id, e.epoch, 1, 0, 1, 960, 540, false); e.step(); assertEquals(99, p.hp);
    }
    @Test void restartAndLobbyClearAttackState() {
        Engine e = arena(1); until(e, TimurEncounter.TonguePhase.CHASING); int epoch = e.epoch;
        timur(e).phase = TimurEncounter.Phase.FINAL; timur(e).bruno.defeat(e); timur(e).bruno.hp = e.body().hp = 0;
        e.step(); assertEquals(Engine.State.PLAYING, e.state); assertTrue(e.waveCleared); assertEquals(TimurEncounter.TonguePhase.IDLE, timur(e).tonguePhase);
        e.finish(Engine.State.DEFEAT);
        e.configure(1, new Settings(100, 10, 10, 300, 700, 5000, 100, 1, .75, .06, 540));
        EncounterTestSupport.startPlaying(e, 1); assertEquals(epoch + 1, e.epoch); assertEquals(0, timur(e).attackId); assertEquals(-100, e.players.get(1).tongueHitTick);
        steps(e, 44); assertEquals(TimurEncounter.TonguePhase.IDLE, timur(e).tonguePhase);
        e.step(); assertEquals(TimurEncounter.TonguePhase.WARNING, timur(e).tonguePhase);
        e.players.get(1).hp = 0; e.step(); e.lobby(1); assertEquals(TimurEncounter.TonguePhase.IDLE, timur(e).tonguePhase); assertEquals(0, timur(e).target);
    }
    @Test void uprightCharacterHeadCanBeHitByPlayerShots() {
        Engine e = arena(1);
        e.spawn(0, e.body().x - 120, e.body().y - 80, 0, 12000, 10, 0);
        e.step(); assertEquals(4990, e.body().hp); assertTrue(e.bullets.isEmpty());
    }
}
