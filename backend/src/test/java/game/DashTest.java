package game;

import static game.EncounterTestSupport.*;

import org.junit.jupiter.api.Test;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import static org.junit.jupiter.api.Assertions.*;

class DashTest {
    Engine arena() {
        Engine e = new Engine(java.util.List.of(Encounters.TIMUR)); e.join(1, "Fly"); EncounterTestSupport.startPlaying(e, 1);
        timur(e).bossCooldown = 100; timur(e).rain.nextSpawn = 100;
        e.players.get(1).x = 500; e.players.get(1).y = 700;
        return e;
    }
    void input(Engine e, double dx, double dy, double ax, double ay, boolean dash) {
        e.input(1, e.epoch, e.players.get(1).sequence + 1, dx, dy, ax, ay, false, dash);
    }
    void steps(Engine e, int count) { for (int i = 0; i < count; i++) e.step(); }
    Settings settings(double max, double cost, double regen, double speed) {
        Settings s = Settings.defaults();
        return new Settings(s.playerHp(), s.playerDamage(), s.playerRate(), s.playerSpeed(), s.playerBulletSpeed(),
                s.bossHp(), s.bossSpeed(), s.tongueDamage(), s.tongueCooldown(), s.tongueExtendDuration(),
                s.tongueChaseSpeed(), s.rainStartInterval(), s.rainEndInterval(), s.rainStartSpeed(), s.rainEndSpeed(),
                s.rainRampDuration(), s.rainDamage(), s.brunoHp(), s.brunoLaserSpeed(), max, cost, regen, speed);
    }
    @Test void defaultsAndValidation() {
        Settings s = Settings.defaults();
        assertEquals(200, s.playerStamina()); assertEquals(50, s.playerDashCost());
        assertEquals(10, s.playerStaminaRegen()); assertEquals(800, s.playerDashSpeed());
        assertThrows(IllegalArgumentException.class, () -> settings(0, 50, 10, 800));
        assertThrows(IllegalArgumentException.class, () -> settings(200, -1, 10, 800));
        assertThrows(IllegalArgumentException.class, () -> settings(200, 50, Double.NaN, 800));
        assertThrows(IllegalArgumentException.class, () -> settings(200, 50, 10, 5001));
        assertDoesNotThrow(() -> settings(200, 0, 0, 800));
    }
    @Test void stationaryDashUsesAimForExactlyThirtyTicksAndCostsFifty() {
        Engine e = arena(); Engine.Player p = e.players.get(1);
        input(e, 0, 0, 1500, 700, true); e.step();
        assertEquals(150, p.stamina); assertEquals(31, p.dashUntil); assertEquals(61, p.invulnerableUntil);
        // Turning the mouse during a dash cannot steer it.
        input(e, 0, 0, 500, 0, true); steps(e, 29);
        assertEquals(900, p.x, 1e-8); assertEquals(700, p.y, 1e-8);
        e.step(); assertEquals(900, p.x, 1e-8); assertEquals(155, p.stamina, 1e-8);
    }
    @Test void movementOverridesAimAndDiagonalDashIsNormalized() {
        Engine e = arena(); Engine.Player p = e.players.get(1);
        input(e, -1, -1, 1500, 700, true); steps(e, 30);
        assertEquals(400, Math.hypot(p.x - 500, p.y - 700), 1e-8);
        assertEquals(-Math.sqrt(.5), p.dashX, 1e-8); assertEquals(p.dashX, p.dashY);
        input(e, 1, 0, 1500, 700, true); double x = p.x; e.step();
        assertEquals(e.settings.playerSpeed() * Engine.DT, p.x - x, 1e-8);
    }
    @Test void dashRequiresFreshPressAndEnoughStaminaAndCannotInterruptItself() {
        Engine e = arena(); Engine.Player p = e.players.get(1);
        input(e, 0, 0, 1500, 700, true); e.step();
        input(e, 0, 0, 1500, 700, false); input(e, 0, 0, 1500, 700, true);
        steps(e, 60); assertEquals(160, p.stamina, 1e-8); assertEquals(31, p.dashUntil);
        p.stamina = 49; input(e, 0, 0, 1500, 700, false); input(e, 0, 0, 1500, 700, true);
        steps(e, 12); assertEquals(51, p.stamina, 1e-8); assertEquals(31, p.dashUntil);
        input(e, 0, 0, 1500, 700, false); input(e, 0, 0, 1500, 700, true); e.step();
        assertTrue(p.dashUntil > e.motionTick); assertEquals(1 + 10 * Engine.DT, p.stamina, 1e-8);
    }
    @Test void customStatsBoundsRegenerationAndRestart() {
        Engine e = arena(); e.state = Engine.State.VICTORY; e.configure(1, settings(80, 20, 0, 600)); EncounterTestSupport.startPlaying(e, 1);
        Engine.Player p = e.players.get(1); p.x = ArenaBounds.WIDTH - 120; p.y = 700;
        input(e, 0, 0, ArenaBounds.WIDTH, 700, true); steps(e, 60);
        assertEquals(ArenaBounds.WIDTH - 20, p.x); assertEquals(60, p.stamina);
        e.state = Engine.State.VICTORY; EncounterTestSupport.startPlaying(e, 1);
        assertEquals(80, p.stamina); assertEquals(0, p.dashUntil); assertEquals(0, p.invulnerableUntil);
        assertFalse(p.dashHeld); assertFalse(p.dashRequested);
        e.state = Engine.State.VICTORY; e.settings = settings(80, 20, 60, 600); EncounterTestSupport.startPlaying(e, 1);
        p.stamina = 79; steps(e, 120); assertEquals(80, p.stamina);
    }
    @Test void staleInputStopsMovementWithoutRearmingHeldShift() {
        Engine e = arena(); Engine.Player p = e.players.get(1);
        input(e, 1, 0, 1500, 700, true); e.step();
        p.inputAt = 0; steps(e, 60);
        assertEquals(0, p.dx); assertTrue(p.dashHeld);
        input(e, 0, 0, 1500, 700, true); e.step(); assertEquals(31, p.dashUntil);
        input(e, 0, 0, 1500, 700, false); input(e, 0, 0, 1500, 700, true); e.step();
        assertTrue(p.dashUntil > e.motionTick);
    }
    @Test void projectilesCannotDamageDuringDashOrForThirtyTicksAfterIt() {
        Engine e = arena(); Engine.Player p = e.players.get(1); p.x = ArenaBounds.WIDTH - 20;
        input(e, 0, 0, ArenaBounds.WIDTH, 700, true);
        for (int i = 0; i < 60; i++) {
            e.spawn(1, p.x, p.y, 0, 0, 1, 0); e.step();
            assertEquals(10, p.hp, "Protected tick " + e.motionTick);
        }
        assertTrue(e.motionTick >= p.dashUntil); e.step(); assertEquals(0, p.hp);
    }
    @Test void rainDoesNotConsumeTheHitWhileInvulnerable() {
        Engine e = arena(); Engine.Player p = e.players.get(1);
        p.beforeX = p.x; p.beforeY = p.y; p.invulnerableUntil = 61;
        ArrowRain.Arrow a = timur(e).rain.spawn(e, p.x + 30, p.y, 0, 0);
        e.motionTick = 60; timur(e).rain.step(e, e.body().x, e.body().y, timur(e).phase == TimurEncounter.Phase.FINAL);
        assertEquals(10, p.hp); assertEquals(0, a.hits);
        e.motionTick = 61; timur(e).rain.step(e, e.body().x, e.body().y, timur(e).phase == TimurEncounter.Phase.FINAL);
        assertEquals(9, p.hp); assertEquals(1, a.hits);
    }
    @Test void tongueCannotDamageOrConsumeHitDuringImmunity() {
        Engine e = arena(); Engine.Player p = e.players.get(1);
        p.x = e.body().x + 1.2; p.y = e.body().y - 26.4; p.invulnerableUntil = 3;
        timur(e).target = 1; timur(e).tonguePhase = TimurEncounter.TonguePhase.CHASING; timur(e).tongueStarted = 0;
        timur(e).tipX = p.x; timur(e).tipY = p.y; steps(e, 2);
        assertEquals(10, p.hp); assertEquals(-100, p.tongueHitTick);
        e.step(); assertEquals(9, p.hp); assertEquals(3, p.tongueHitTick);
    }
    @Test void lasersResumeDamageImmediatelyAfterImmunity() {
        Engine e = arena(); Engine.Player p = e.players.get(1);
        timur(e).bruno.phase = Bruno.Phase.FIRING; timur(e).bruno.started = 0; timur(e).bruno.x = 960;
        timur(e).bruno.leftAngle = timur(e).bruno.rightAngle = Math.PI / 2;
        p.x = timur(e).bruno.x - Bruno.EYE_X; p.y = 700; p.invulnerableUntil = 3;
        steps(e, 2); assertEquals(10, p.hp); assertEquals(0, p.nextLaserHitTick);
        e.step(); assertEquals(9, p.hp); assertEquals(33, p.nextLaserHitTick);
    }
    @Test void cutscenesPauseDashImmunityAndRegenerationAndIgnoreNewRequests() {
        Engine e = arena(); Engine.Player p = e.players.get(1);
        input(e, 0, 0, 1500, 700, true); e.step();
        timur(e).bruno.intro(e); double x = p.x, stamina = p.stamina;
        input(e, 0, 1, 500, 1080, true); steps(e, 180);
        assertEquals(x, p.x); assertEquals(stamina, p.stamina); assertEquals(1, e.motionTick);
        e.step(); assertEquals(x + 800 * Engine.DT, p.x, 1e-8); assertFalse(e.vulnerable(p));
    }
    @Test void snapshotsCarryStaminaAndDashAndInvalidActorsCannotDash() {
        Engine e = arena(); Engine.Player p = e.players.get(1);
        e.input(1, e.epoch - 1, 1, 1, 0, 1500, 700, false, true); assertFalse(p.dashRequested);
        e.join(2, "Observer"); e.input(2, e.epoch, 1, 1, 0, 1500, 700, false, true);
        assertFalse(e.players.get(2).dashRequested);
        input(e, 1, 0, 1500, 700, true); e.step();
        ByteBuffer b = ByteBuffer.wrap(e.snapshotFrame()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(150, b.getFloat(108)); assertEquals(31, b.getInt(112)); assertEquals(61, b.getInt(116));
        assertEquals(1, b.getFloat(120)); assertEquals(0, b.getFloat(124));
        p.hp = 0; input(e, 0, 0, 1500, 700, false); input(e, 0, 0, 1500, 700, true);
        assertFalse(p.dashRequested);
    }
}
