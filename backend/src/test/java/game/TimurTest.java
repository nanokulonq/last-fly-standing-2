package game;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TimurTest {
    Engine arena(int count) {
        Engine e = new Engine(java.util.List.of(Encounters.TIMUR));
        e.settings = new Settings(100,10,10,300,700,5000,100,1,3,.06,540);
        for (int i = 1; i <= count; i++) e.join(i, "Fly " + i);
        e.start(1);
        e.kickCooldown = 1e9; // Isolate tongue timing/damage from the separately tested kick.
        e.rain.nextSpawn = 1e9; // Isolate tongue mechanics from the independently tested background rain.
        for (Engine.Player p : e.players.values()) { p.x = 1400 + p.id * 20; p.y = 514; }
        return e;
    }
    void steps(Engine e, int n) { for (int i = 0; i < n; i++) e.step(); }
    void until(Engine e, Engine.TonguePhase phase) {
        for (int i = 0; i < 400 && e.tonguePhase != phase; i++) e.step();
        assertEquals(phase, e.tonguePhase);
    }
    @Test void defaultsAndTongueBounds() {
        assertEquals(1, Settings.defaults().tongueDamage()); assertEquals(3, Settings.defaults().tongueCooldown());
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
        until(e, Engine.TonguePhase.EXTENDING);
        double mouth = e.bossX + Engine.MOUTH_X;
        steps(e, 6); assertEquals(Engine.TonguePhase.EXTENDING, e.tonguePhase);
        assertEquals(mouth + (e.strikeX - mouth) / 2, e.tipX, 1e-8);
        steps(e, 6); assertEquals(Engine.TonguePhase.CHASING, e.tonguePhase);
        e.players.get(1).x += 200; double x = e.tipX, y = e.tipY; e.step();
        assertEquals(210 * Engine.DT, Math.hypot(e.tipX - x, e.tipY - y), 1e-8);
    }
    @Test void defaultLungeCompletesInSixSimulationSteps() {
        Engine e = arena(1); e.settings = Settings.defaults(); until(e, Engine.TonguePhase.EXTENDING);
        steps(e, 5); assertEquals(Engine.TonguePhase.EXTENDING, e.tonguePhase);
        e.step(); assertEquals(Engine.TonguePhase.CHASING, e.tonguePhase);
    }
    @Test void firstWarningWaitsForTheDefaultCooldownWhileTimurPursues() {
        Engine e = new Engine(java.util.List.of(Encounters.TIMUR));
        e.join(1, "Fly 1"); e.start(1); e.rain.nextSpawn = 1e9;
        double startY = e.bossY;
        steps(e, 179);
        assertEquals(Engine.TonguePhase.IDLE, e.tonguePhase);
        assertEquals(0, e.attackId);
        assertTrue(e.bossY > startY);
        e.step();
        assertEquals(Engine.TonguePhase.WARNING, e.tonguePhase);
        assertEquals(1, e.attackId);
    }
    @Test void zeroCooldownStartsTheWarningOnTheFirstStep() {
        Engine e = new Engine(java.util.List.of(Encounters.TIMUR));
        e.join(1, "Fly 1");
        e.configure(1, new Settings(100, 10, 10, 300, 700, 5000, 100, 1, 0, .06, 540));
        e.start(1); e.step();
        assertEquals(Engine.TonguePhase.WARNING, e.tonguePhase);
    }
    @Test void selectsNearestToMouthAndKeepsSelectedTarget() {
        Engine e = arena(3); Engine.Player a = e.players.get(1), b = e.players.get(2);
        a.x = b.x = e.bossX + Engine.MOUTH_X; a.y = 550; b.y = 480;
        e.players.get(3).hp = 0; until(e, Engine.TonguePhase.WARNING); assertEquals(2, e.target);
        a.y = e.bossY + Engine.MOUTH_Y; e.step(); assertEquals(2, e.target);
        until(e, Engine.TonguePhase.CHASING); assertEquals(2, e.target);
    }
    @Test void warningTracksThenLocksForTheDodgeWindow() {
        Engine e = arena(1); Engine.Player p = e.players.get(1); until(e, Engine.TonguePhase.WARNING);
        for (int i = 0; i < 20; i++) { p.x -= 2; e.step(); assertEquals(p.x, e.strikeX, 1e-8); }
        steps(e, 6); double locked = e.strikeX; p.x += 100;
        steps(e, 9); assertEquals(locked, e.strikeX); assertEquals(Engine.TonguePhase.WARNING, e.tonguePhase);
        e.step(); assertEquals(Engine.TonguePhase.EXTENDING, e.tonguePhase);
        assertEquals(locked, e.strikeX);
    }
    @Test void lungeAndShaftDamageEachFlyOnlyOncePerAttack() {
        Engine e = arena(2); Engine.Player victim = e.players.get(1), crossing = e.players.get(2);
        crossing.x = 1850; until(e, Engine.TonguePhase.EXTENDING);
        crossing.x = e.bossX + 35; crossing.y = e.bossY + Engine.MOUTH_Y;
        steps(e, 1); assertEquals(99, crossing.hp); assertEquals(100, victim.hp);
        until(e, Engine.TonguePhase.RETRACTING);
        assertEquals(99, crossing.hp); assertEquals(99, victim.hp);
        assertTrue(crossing.tongueHitTick > 0); assertTrue(victim.tongueHitTick > crossing.tongueHitTick);
    }
    @Test void tipChasesAtConfiguredSpeedAndBossStaysStill() {
        Engine e = arena(1); until(e, Engine.TonguePhase.WARNING);
        double x = e.bossX, y = e.bossY;
        until(e, Engine.TonguePhase.CHASING); Engine.Player p = e.players.get(1);
        p.x += 200; double tx = e.tipX, ty = e.tipY; e.step();
        assertEquals(e.settings.tongueChaseSpeed() * Engine.DT, Math.hypot(e.tipX - tx, e.tipY - ty), 1e-8);
        until(e, Engine.TonguePhase.IDLE); assertEquals(x, e.bossX); assertEquals(y, e.bossY);
        e.step(); assertTrue(e.bossX > x);
    }
    @Test void chaseSpeedIsIndependentOfPlayerMovementSpeed() {
        for (double playerSpeed : new double[]{100,400,1000}) {
            Engine e = arena(1);
            e.settings = new Settings(100,10,10,playerSpeed,700,5000,100,1,3,.1,600);
            until(e,Engine.TonguePhase.CHASING); e.players.get(1).x += 200;
            double x = e.tipX, y = e.tipY; e.step();
            assertEquals(600*Engine.DT,Math.hypot(e.tipX-x,e.tipY-y),1e-8);
        }
    }
    @Test void retractionCannotDamageANewFly() {
        Engine e = arena(2); Engine.Player p = e.players.get(2); p.x = 1850;
        until(e, Engine.TonguePhase.RETRACTING); p.x = e.bossX + 45; p.y = e.bossY + Engine.MOUTH_Y;
        until(e, Engine.TonguePhase.IDLE); assertEquals(100, p.hp);
        assertEquals(e.bossX + Engine.MOUTH_X, e.tipX, 1e-8);
        assertEquals(e.bossY + Engine.MOUTH_Y, e.tipY, 1e-8);
    }
    @Test void cooldownOnlyStartsAfterFullRetraction() {
        Engine e = arena(1); until(e, Engine.TonguePhase.RETRACTING);
        assertEquals(0, e.bossCooldown, 1e-9);
        steps(e, 14); assertEquals(Engine.TonguePhase.RETRACTING, e.tonguePhase); assertEquals(0, e.bossCooldown, 1e-9);
        e.step(); assertEquals(Engine.TonguePhase.IDLE, e.tonguePhase); assertEquals(3, e.bossCooldown);
        steps(e, 179); assertEquals(Engine.TonguePhase.IDLE, e.tonguePhase);
        e.step(); assertEquals(Engine.TonguePhase.WARNING, e.tonguePhase);
    }
    @Test void deadOrDisconnectedTargetsCancelInsteadOfTransferringTheAttack() {
        for (boolean disconnect : new boolean[]{false, true}) {
            Engine e = arena(2); until(e, Engine.TonguePhase.CHASING); int selected = e.target;
            if (disconnect) e.leave(selected); else e.players.get(selected).hp = 0;
            e.step(); assertEquals(Engine.TonguePhase.RETRACTING, e.tonguePhase); assertEquals(selected, e.target);
            until(e, Engine.TonguePhase.IDLE); steps(e, 180);
            assertEquals(Engine.TonguePhase.WARNING, e.tonguePhase); assertNotEquals(selected, e.target);
        }
    }
    @Test void attackingInAnyDirectionUsesTheSameCollisionCurve() {
        for (double angle : new double[]{0, Math.PI / 2, Math.PI, -Math.PI / 2, .7, -2.4}) {
            Engine e = arena(1); Engine.Player p = e.players.get(1);
            p.x = e.bossX + Engine.MOUTH_X + Math.cos(angle) * 300;
            p.y = e.bossY + Engine.MOUTH_Y + Math.sin(angle) * 300;
            until(e, Engine.TonguePhase.CHASING);
            assertEquals(99, p.hp); assertEquals(e.strikeX, e.tipX, 1e-8); assertEquals(e.strikeY, e.tipY, 1e-8);
            assertTrue(e.bullets.isEmpty(), "Timur never shoots projectiles");
        }
    }
    @Test void movingFlyCannotTunnelThroughTheExtendedShaft() {
        Engine e = arena(2); Engine.Player p = e.players.get(2); p.x = 1850;
        e.settings = new Settings(100, 10, 10, 1000, 700, 5000, 0, 1, 3, .06, 540);
        until(e, Engine.TonguePhase.CHASING);
        // At u=.5, the horizontal tongue bends upward by .046875 of its length.
        p.x = (e.bossX + Engine.MOUTH_X + e.tipX) / 2;
        p.y = e.bossY + Engine.MOUTH_Y - (e.tipX - e.bossX - Engine.MOUTH_X) * .046875 - 35;
        e.input(p.id, e.epoch, 1, 0, 1, 960, 540, false); e.step(); assertEquals(99, p.hp);
    }
    @Test void restartAndLobbyClearAttackState() {
        Engine e = arena(1); until(e, Engine.TonguePhase.CHASING); int epoch = e.epoch;
        e.phase = Engine.Phase.FINAL; e.bruno.defeat(e); e.bruno.hp = e.bossHp = 0;
        e.step(); assertEquals(Engine.State.PLAYING, e.state); assertTrue(e.waveCleared); assertEquals(Engine.TonguePhase.IDLE, e.tonguePhase);
        e.finish(Engine.State.DEFEAT);
        e.configure(1, new Settings(100, 10, 10, 300, 700, 5000, 100, 1, .75, .06, 540));
        e.start(1); assertEquals(epoch + 1, e.epoch); assertEquals(0, e.attackId); assertEquals(-100, e.players.get(1).tongueHitTick);
        steps(e, 44); assertEquals(Engine.TonguePhase.IDLE, e.tonguePhase);
        e.step(); assertEquals(Engine.TonguePhase.WARNING, e.tonguePhase);
        e.players.get(1).hp = 0; e.step(); e.lobby(1); assertEquals(Engine.TonguePhase.IDLE, e.tonguePhase); assertEquals(0, e.target);
    }
    @Test void uprightCharacterHeadCanBeHitByPlayerShots() {
        Engine e = arena(1);
        e.spawn(0, e.bossX - 120, e.bossY - 80, 0, 12000, 10, 0);
        e.step(); assertEquals(4990, e.bossHp); assertTrue(e.bullets.isEmpty());
    }
}
