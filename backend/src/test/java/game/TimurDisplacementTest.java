package game;

import static game.EncounterTestSupport.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TimurDisplacementTest {
    Settings settings(double distance) {
        Settings s = Settings.defaults();
        return new Settings(100, s.playerDamage(), s.playerRate(), s.playerSpeed(), s.playerBulletSpeed(),
                s.bossHp(), 0, s.tongueDamage(), s.tongueCooldown(), s.tongueExtendDuration(), s.tongueChaseSpeed(),
                s.rainStartInterval(), s.rainEndInterval(), s.rainStartSpeed(), s.rainEndSpeed(), s.rainRampDuration(), s.rainDamage(),
                s.brunoHp(), s.brunoLaserSpeed(), s.playerStamina(), s.playerDashCost(), s.playerStaminaRegen(), s.playerDashSpeed(),
                s.turnstileInterval(), s.turnstileSpeed(), s.turnstileDamage(), s.pickupHeartInterval(),
                s.pickupUpgradeMinInterval(), s.pickupUpgradeMaxInterval(), s.pickupNukePercent(), distance);
    }
    Engine arena(double distance) {
        Engine e = new Engine(java.util.List.of(Encounters.TIMUR)); e.settings = settings(distance); e.join(1, "Fly 1"); EncounterTestSupport.startPlaying(e, 1);
        timur(e).rain.nextSpawn = timur(e).bossCooldown = 1e9;
        return e;
    }
    void steps(Engine e, int n) { for (int i = 0; i < n; i++) e.step(); }
    void contact(Engine e) {
        Engine.Player p = e.players.get(1); p.x = e.body().x + 80; p.y = e.body().y;
    }
    void tongue(Engine e) {
        Engine.Player p = e.players.get(1); p.x = e.body().x + 300; p.y = e.body().y + TimurEncounter.MOUTH_Y;
        timur(e).target = p.id; timur(e).tipX = p.x; timur(e).tipY = p.y; timur(e).tonguePhase = TimurEncounter.TonguePhase.CHASING;
        timur(e).tongueStarted = e.tick;
    }
    @Test void kickDistanceDefaultsBoundsAndNonFiniteValues() {
        assertEquals(300, Settings.defaults().bossKickDistance());
        for (double invalid : new double[]{-1, 1921, Double.NaN, Double.POSITIVE_INFINITY})
            assertThrows(IllegalArgumentException.class, () -> settings(invalid));
        assertDoesNotThrow(() -> settings(0)); assertDoesNotThrow(() -> settings(1920));
    }
    @Test void tonguePullReachesMouthDespiteOpposingMovementAndHitsOnlyOnce() {
        Engine e = arena(0); Engine.Player p = e.players.get(1); tongue(e); e.step();
        assertEquals(99, p.hp); assertTrue(p.forcedVx < 0);
        e.input(1, e.epoch, 1, 1, 0, 1900, p.y, false);
        steps(e, TimurEncounter.DISPLACE_TICKS);
        assertEquals(e.body().x + TimurEncounter.MOUTH_X, p.x, 1e-8);
        assertEquals(e.body().y + TimurEncounter.MOUTH_Y, p.y, 1e-8);
        assertEquals(99, p.hp);
    }
    @Test void pulledFlyIsKickedAfterReachingTimur() {
        Engine e = arena(500); Engine.Player p = e.players.get(1); e.body().y = 600; tongue(e); e.step();
        steps(e, TimurEncounter.DISPLACE_TICKS);
        double x = p.x, y = p.y; e.step();
        assertTrue(p.forcedVy < 0); assertEquals(98, p.hp);
        // The kick begins after the final pull sample, then moves for exactly 15 ticks.
        steps(e, TimurEncounter.DISPLACE_TICKS);
        assertEquals(500, Math.hypot(p.x - x, p.y - y), 1e-8);
    }
    @Test void closeKickMovesOutwardByConfiguredDistanceAndDealsOneDamage() {
        for (double distance : new double[]{250, 500}) {
            Engine e = arena(distance); Engine.Player p = e.players.get(1); contact(e);
            double x = p.x; e.step(); steps(e, TimurEncounter.DISPLACE_TICKS);
            assertEquals(x + distance, p.x, 1e-8); assertEquals(99, p.hp);
            assertEquals(e.body().y, p.y, 1e-8);
        }
        Engine e = arena(500); e.players.get(1).x = e.body().x + TimurEncounter.KICK_RADIUS + 1; e.players.get(1).y = e.body().y;
        e.step(); assertEquals(0, e.players.get(1).forcedUntil);
    }
    @Test void kickClampsToArenaAndExactOverlapStaysFinite() {
        Engine e = arena(500); Engine.Player p = e.players.get(1);
        e.body().x = ArenaBounds.WIDTH - 120; contact(e); e.step(); steps(e, TimurEncounter.DISPLACE_TICKS);
        assertEquals(ArenaBounds.WIDTH - 20, p.x);
        e = arena(500); p = e.players.get(1); p.x = e.body().x; p.y = e.body().y;
        e.step(); steps(e, TimurEncounter.DISPLACE_TICKS);
        assertTrue(Double.isFinite(p.x + p.y)); assertEquals(500, Math.hypot(p.x-e.body().x, p.y-e.body().y), 1e-8);
    }
    @Test void inactiveTimurAndFullFreezeDisableKickButFinaleAndPartialSlowAllowIt() {
        for (Bruno.Phase phase : new Bruno.Phase[]{Bruno.Phase.APPROACH, Bruno.Phase.WARNING, Bruno.Phase.COOLDOWN}) {
            Engine e = arena(500); contact(e); timur(e).bruno.phase = phase; e.step();
            assertEquals(0, e.players.get(1).forcedUntil); assertEquals(TimurEncounter.TonguePhase.IDLE, timur(e).tonguePhase);
        }
        Engine e = arena(500); contact(e); e.targets.primary().effects.freezeUntil = 100; e.targets.primary().effects.freezePower = 1;
        e.step(); assertEquals(0, e.players.get(1).forcedUntil);
        e.targets.primary().effects.freezePower = .5; e.step(); assertTrue(e.players.get(1).forcedUntil > 0);
        e = arena(500); contact(e); timur(e).phase = TimurEncounter.Phase.FINAL; timur(e).bruno.phase = Bruno.Phase.COOLDOWN;
        e.step(); assertTrue(e.players.get(1).forcedUntil > 0);
    }
    @Test void protectionSpectatorsAndDeadFliesCannotBeKicked() {
        Engine e = arena(500); contact(e); Engine.Player p = e.players.get(1);
        p.invulnerableUntil = 3; e.step(); assertEquals(0, p.forcedUntil);
        p.invulnerableUntil = 0; p.buff.ghostUntil = 3; e.step(); assertEquals(0, p.forcedUntil);
        e.step(); assertTrue(p.forcedUntil > 0);
        Engine.Player waiting = e.join(2, "Waiting"); waiting.x = e.body().x; waiting.y = e.body().y; waiting.hp = 100;
        timur(e).kickCooldown = 0; e.step(); assertEquals(0, waiting.forcedUntil);
    }
    @Test void freshDashBreaksForcedMovementAndCutsceneRestartClearIt() {
        Engine e = arena(500); contact(e); Engine.Player p = e.players.get(1); e.step();
        e.input(1, e.epoch, 1, 0, 1, p.x, 1000, false, true); e.step();
        assertEquals(0, p.forcedUntil); assertTrue(p.y > e.body().y);
        p.invulnerableUntil = p.dashUntil = 0; contact(e); timur(e).kickCooldown = 0; e.step();
        assertTrue(p.forcedUntil > 0);
        e.damageBoss(Engine.HitBoss.TIMUR, 100, 0, e.body().x, e.body().y, 0, 0);
        assertTrue(e.cinematic()); assertEquals(0, p.forcedUntil);
        e.state = Engine.State.DEFEAT; EncounterTestSupport.startPlaying(e, 1); assertEquals(0, p.forcedUntil); assertEquals(0, timur(e).kickCooldown);
    }
    @Test void snapshotCarriesAuthoritativeForcedVelocityAndDeadline() {
        Engine e = arena(500); contact(e); e.step(); Engine.Player p = e.players.get(1);
        ByteBuffer frame = ByteBuffer.wrap(e.snapshotFrame()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(p.forcedUntil, frame.getInt(80 + 48));
        assertEquals(p.forcedVx, frame.getFloat(80 + 52), 1e-5);
        assertEquals(p.forcedVy, frame.getFloat(80 + 56), 1e-5);
        assertEquals(0, frame.getFloat(frame.limit() - TimurEncounter.KICK_FRAME_BYTES - Engine.PLAYER_HIT_HEADER_BYTES - TimurEncounter.ATTACK_FRAME_BYTES));
    }
    @Test void kickAnimationClockUsesBossTimeAndClearsOnCutscenes() {
        Engine e = arena(300); contact(e);
        ByteBuffer frame = ByteBuffer.wrap(e.snapshotFrame()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(-1, frame.getFloat(frame.limit() - TimurEncounter.KICK_FRAME_BYTES - Engine.PLAYER_HIT_HEADER_BYTES - TimurEncounter.ATTACK_FRAME_BYTES));
        e.step(); steps(e, 3);
        assertEquals(.95, timur(e).kickCooldown, 1e-9);
        e.targets.primary().effects.freezeUntil = e.motionTick + 100; e.targets.primary().effects.freezePower = 1;
        steps(e, 10);
        frame = ByteBuffer.wrap(e.snapshotFrame()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(.05, frame.getFloat(frame.limit() - TimurEncounter.KICK_FRAME_BYTES - Engine.PLAYER_HIT_HEADER_BYTES - TimurEncounter.ATTACK_FRAME_BYTES), 1e-6);
        e.damageBoss(Engine.HitBoss.TIMUR, 100, 0, e.body().x, e.body().y, 0, 0);
        assertTrue(e.cinematic());
        frame = ByteBuffer.wrap(e.snapshotFrame()).order(ByteOrder.LITTLE_ENDIAN);
        // The confirmed boss impact precedes the kick clock; pickups are still empty.
        assertEquals(-1, frame.getFloat(frame.limit() - TimurEncounter.KICK_FRAME_BYTES - Engine.PLAYER_HIT_HEADER_BYTES - TimurEncounter.ATTACK_FRAME_BYTES));
    }
    @Test void kickSelectsAndLocksTheLegFromTheNearestKickedFly() {
        for (boolean left : new boolean[]{true, false}) {
            Engine e = arena(300); Engine.Player p = e.players.get(1);
            p.x = e.body().x + (left ? -80 : 80); p.y = e.body().y; e.step();
            assertEquals(left, timur(e).kickLeft);
            ByteBuffer frame = ByteBuffer.wrap(e.snapshotFrame()).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(left ? 1 : 0, frame.getInt(frame.limit() - Engine.PLAYER_HIT_HEADER_BYTES - TimurEncounter.ATTACK_FRAME_BYTES - 4));
            p.x = e.body().x + (left ? 80 : -80); e.step();
            assertEquals(left, timur(e).kickLeft, "Crossing the boss must not change an ongoing animation");
        }
        Engine e = arena(300); Engine.Player p = e.players.get(1), other = e.join(2, "Other fly");
        other.inRound = true; other.hp = 100;
        p.x = e.body().x - 80; p.y = e.body().y; other.x = e.body().x + 40; other.y = e.body().y;
        e.step(); assertFalse(timur(e).kickLeft); assertTrue(p.forcedUntil > 0 && other.forcedUntil > 0);
        e = arena(300); p = e.players.get(1); p.x = e.body().x; p.y = e.body().y + 50;
        e.step(); assertFalse(timur(e).kickLeft, "Exact vertical alignment consistently uses the right leg");
    }
    @Test void kickRespectsProtectionAndDamagesOnlyOnceBeforeItsCooldownExpires() {
        Engine e = arena(300); Engine.Player p = e.players.get(1); contact(e);
        p.invulnerableUntil = 2; e.step(); assertEquals(100, p.hp);
        p.buff.ghostUntil = 3; e.step(); assertEquals(100, p.hp);
        e.step(); assertEquals(99, p.hp);
        // Keep the fly at the boss, even after its displacement expires.
        for (int i = 0; i < 59; i++) { contact(e); e.step(); assertEquals(99, p.hp); }
        contact(e); e.step(); assertEquals(98, p.hp);
        e = arena(0); p = e.players.get(1); contact(e); e.step(); assertEquals(100, p.hp);
    }
    @Test void kickRespectsQueenShieldAndCanKillWithoutMovingADeadFly() {
        Engine e = arena(300); Engine.Player p = e.players.get(1); contact(e);
        p.kit = Classes.QUEEN.create(e.settings.classes(), e.motionTick); ((Queen)p.kit).brood = 3; ((Queen)p.kit).shield = 9; p.kit.eUntil = 900;
        e.step(); assertEquals(100, p.hp); assertEquals(3, ((Queen)p.kit).brood); assertEquals(8, ((Queen)p.kit).shield);
        e = arena(300); p = e.players.get(1); contact(e); p.hp = 1;
        e.step(); assertEquals(0, p.hp); assertEquals(0, p.forcedUntil); assertEquals(Engine.State.DEFEAT, e.state);
    }
    @Test void lethalKickTriggersRewindAndDoesNotOverwriteItsRestoredPosition() {
        Engine e = arena(300); Engine.Player p = e.players.get(1);
        p.x = 200; p.y = 200; e.step();
        p.buff.flags |= Pickups.REWIND; p.hp = 1; contact(e); e.step();
        assertEquals(100, p.hp); assertEquals(200, p.x); assertEquals(200, p.y);
        assertEquals(0, p.buff.flags & Pickups.REWIND); assertFalse(e.vulnerable(p));
        assertEquals(0, p.forcedUntil); assertEquals(Engine.State.PLAYING, e.state);
    }
}
