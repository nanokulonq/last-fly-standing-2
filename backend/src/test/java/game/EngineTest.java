package game;

import static game.EncounterTestSupport.*;

import org.junit.jupiter.api.Test;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import static org.junit.jupiter.api.Assertions.*;

class EngineTest {
    Engine engine(int count) { Engine e = new Engine(java.util.List.of(Encounters.TIMUR)); e.settings = new Settings(100,10,10,300,700,5000,100,1,3,.06,540); for (int i = 1; i <= count; i++) e.join(i, "Fly " + i); return e; }
    @Test void roomDefaultsUseTheRequestedBalance() {
        Engine e = new Engine(java.util.List.of(Encounters.TIMUR)); Settings s = e.settings;
        assertEquals(10,s.playerHp()); assertEquals(1,s.playerDamage()); assertEquals(2,s.playerRate());
        assertEquals(400,s.playerSpeed()); assertEquals(500,s.playerBulletSpeed());
        assertEquals(150,s.bossHp()); assertEquals(150,s.bossSpeed());
        assertEquals(1,s.tongueDamage()); assertEquals(2,s.tongueCooldown());
        assertEquals(.1,s.tongueExtendDuration()); assertEquals(480,s.tongueChaseSpeed());
        e.join(1,"Fly"); EncounterTestSupport.startPlaying(e, 1); assertEquals(10,e.players.get(1).hp); assertEquals(150,e.body().hp);
    }
    @Test void roomCapacityAndNicknameValidation() {
        Engine e = engine(Engine.MAX_PLAYERS); assertThrows(IllegalArgumentException.class, () -> e.join(Engine.MAX_PLAYERS + 1, "Extra"));
        assertEquals(10, e.players.size());
        assertThrows(IllegalArgumentException.class, () -> engine(0).join(1, "x"));
        assertThrows(IllegalArgumentException.class, () -> engine(0).join(1, " "));
        assertThrows(IllegalArgumentException.class, () -> engine(0).join(1, "x".repeat(21)));
    }
    @Test void hostTransfersAndPermissionsApply() {
        Engine e = engine(3); assertEquals(1, e.host); assertThrows(IllegalArgumentException.class, () -> EncounterTestSupport.startPlaying(e, 2));
        assertThrows(IllegalArgumentException.class, () -> e.configure(0, Settings.defaults())); e.leave(1); assertEquals(2, e.host); EncounterTestSupport.startPlaying(e, 2);
    }
    @Test void spawnDistributionAndFullHealth() {
        Engine e = engine(Engine.MAX_PLAYERS); EncounterTestSupport.startPlaying(e, 1); assertEquals(ArenaBounds.CENTER_X, e.body().x); assertEquals(ArenaBounds.CENTER_Y, e.body().y);
        for (Engine.Player p : e.players.values()) { assertEquals(400, Math.hypot(p.x - ArenaBounds.CENTER_X, p.y - ArenaBounds.CENTER_Y), .0001); assertEquals(100, p.hp); }
        assertThrows(IllegalArgumentException.class, () -> e.join(Engine.MAX_PLAYERS + 1, "Late"));
    }
    @Test void settingsAreBoundedAndLocked() {
        assertThrows(IllegalArgumentException.class, () -> new Settings(100, 10, 101, 300, 700, 5000, 100, 1, 3, .06, 540));
        assertThrows(IllegalArgumentException.class, () -> new Settings(100, 10, 100, 300, 700, 5000, 100, 1, 61, .06, 540));
        assertThrows(IllegalArgumentException.class, () -> new Settings(Double.NaN, 10, 10, 300, 700, 5000, 100, 1, 3, .06, 540));
        Engine e = engine(1); EncounterTestSupport.startPlaying(e, 1); assertThrows(IllegalArgumentException.class, () -> e.configure(1, Settings.defaults()));
        assertThrows(IllegalArgumentException.class, () -> e.lobby(1)); assertThrows(IllegalArgumentException.class, () -> EncounterTestSupport.startPlaying(e, 1));
    }
    @Test void diagonalMovementHasNormalizedSpeed() {
        Engine e = engine(1); EncounterTestSupport.startPlaying(e, 1); Engine.Player p = e.players.get(1); double x = p.x, y = p.y;
        e.input(1, e.epoch, 1, 1, -1, 960, 540, false); e.step(); assertEquals(5, Math.hypot(p.x - x, p.y - y), 1e-6);
    }
    @Test void boundaryAndInputTimeout() {
        Engine e = engine(1); EncounterTestSupport.startPlaying(e, 1); Engine.Player p = e.players.get(1); p.x = ArenaBounds.WIDTH - 20;
        e.input(1, e.epoch, 1, 1, 0, 960, 540, true); e.step(); assertEquals(ArenaBounds.WIDTH - 20, p.x);
        p.inputAt = 0; e.step(); assertFalse(p.fire); assertEquals(0, p.dx);
    }
    @Test void staleEpochAndOldSequencesAreIgnored() {
        Engine e = engine(1); EncounterTestSupport.startPlaying(e, 1); e.input(1, e.epoch - 1, 1, 1, 0, 960, 540, true); assertFalse(e.players.get(1).fire);
        e.input(1, e.epoch, 2, 1, 0, 960, 540, true); e.input(1, e.epoch, 1, -1, 0, 960, 540, false); assertEquals(1, e.players.get(1).dx);
    }
    @Test void sweptCollisionDoesNotTunnel() {
        assertTrue(Engine.intersects(0, 0, 1000, 0, 500, 0, 20)); assertFalse(Engine.intersects(0, 0, 1000, 0, 500, 50, 20));
        assertTrue(Engine.intersects(10, 10, 10, 10, 10, 10, 1));
    }
    @Test void playerProjectileDamagesOnlyBossAndDisappears() {
        Engine e = engine(1); EncounterTestSupport.startPlaying(e, 1); timur(e).bossCooldown = 100;
        e.spawn(0, e.body().x - 110, e.body().y, 0, 12000, 10, 0); e.step(); assertEquals(4990, e.body().hp); assertEquals(100, e.players.get(1).hp); assertTrue(e.bullets.isEmpty());
    }
    @Test void deadPlayersCannotAct() {
        Engine e = engine(2); EncounterTestSupport.startPlaying(e, 1); Engine.Player p = e.players.get(1); p.hp = 0;
        double x = p.x; e.input(1, e.epoch, 1, 1, 0, 960, 540, true); e.step();
        assertEquals(x, p.x); assertTrue(e.bullets.isEmpty());
    }
    @Test void waveClearAndRestartReuseAllResources() {
        Engine e = engine(2); EncounterTestSupport.startPlaying(e, 1); int epoch = e.epoch;
        for (int i = 0; i < 100; i++) {
            timur(e).phase = TimurEncounter.Phase.FINAL; timur(e).bruno.phase = Bruno.Phase.COMPLETE; timur(e).bruno.hp = 0;
            e.spawn(0, e.body().x, e.body().y, 0, 0, 10, 0); e.body().hp = 1; e.step(); assertEquals(Engine.State.PLAYING, e.state); assertTrue(e.waveCleared);
            assertTrue(e.bullets.isEmpty()); e.frame(); e.finish(Engine.State.DEFEAT); EncounterTestSupport.startPlaying(e, 1); assertEquals(++epoch, e.epoch); assertEquals(0, e.tick); assertEquals(100, e.players.get(1).hp);
        }
        assertTrue(e.allocatedBullets <= 2, "Repeated matches reuse pooled projectiles");
    }
    @Test void defeatWhenAllDeadOrDisconnected() {
        Engine e = engine(1); EncounterTestSupport.startPlaying(e, 1); e.players.get(1).hp = 0; e.step(); assertEquals(Engine.State.DEFEAT, e.state);
        EncounterTestSupport.startPlaying(e, 1); e.leave(1); assertEquals(Engine.State.DEFEAT, e.state); assertEquals(0, e.host);
    }
    @Test void lateMembersSitOutUntilTheNextRound() {
        Engine e = engine(1); EncounterTestSupport.startPlaying(e, 1);
        Engine.Player observer = e.join(2, "Observer");
        e.input(2, e.epoch, 1, 1, 0, 960, 540, true); e.step();
        assertFalse(observer.inRound);
        assertEquals(0, observer.sequence);
        assertFalse(observer.fire);
        assertEquals(1, timur(e).target);
        ByteBuffer snapshot = ByteBuffer.wrap(e.snapshotFrame()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(1, snapshot.getInt(76));
        assertEquals(1, snapshot.getInt(80));

        e.leave(1);
        assertEquals(Engine.State.DEFEAT, e.state);
        assertEquals(2, e.host);
        Engine.Player resultsGuest = e.join(3, "Results Guest");
        assertFalse(resultsGuest.inRound);
        EncounterTestSupport.startPlaying(e, 2);
        assertTrue(observer.alive());
        assertTrue(resultsGuest.alive());
        assertEquals(e.settings.playerHp(), observer.hp);
        assertEquals(e.settings.playerHp(), resultsGuest.hp);
    }
    @Test void joinSnapshotIncludesActiveProjectilesAndArrowsWithoutConsumingDeltas() {
        Engine e = engine(1); EncounterTestSupport.startPlaying(e, 1); timur(e).bossCooldown = 100;
        e.spawn(0, 100, 100, 0, 60, 1, 0);
        timur(e).rain.spawn(e, 100, 200, 0, 450);
        e.frame();
        e.spawn(0, e.body().x - 110, e.body().y, 0, 12000, 10, 0);
        e.spawn(0, 100, 150, 0, 60, 1, 0);
        ArrowRain.Arrow fresh = timur(e).rain.spawn(e, 100, 300, 0, 450);
        e.step();

        ByteBuffer snapshot = ByteBuffer.wrap(e.snapshotFrame()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(2, snapshot.getInt(140));
        assertEquals(1, snapshot.getInt(144));
        assertEquals(3, snapshot.getInt(177));
        snapshot.position(210);
        assertEquals(0, snapshot.getInt());
        assertEquals(0, snapshot.getInt());
        assertEquals(2, snapshot.getInt(snapshot.position() + 12));
        assertFalse(fresh.announced);

        ByteBuffer delta = ByteBuffer.wrap(e.frame()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(2, delta.getInt(140));
        assertEquals(2, delta.getInt(144));
        delta.position(210);
        assertEquals(1, delta.getInt());
        assertEquals(2, delta.getInt());
        assertEquals(1, delta.getInt());
        assertEquals(1, delta.getInt(delta.position() + 28 + 12));
        assertTrue(fresh.announced);
    }
    @Test void lifetimeBoundsAndCap() {
        Engine e = engine(1); EncounterTestSupport.startPlaying(e, 1);
        for (int i = 0; i < 10010; i++) e.spawn(0, 100, 100, 0, 0, 0, 0);
        assertEquals(10000, e.bullets.size()); e.frame(); timur(e).bossCooldown = 100;
        for (int i = 0; i < 725; i++) { e.step(); if (i % 3 == 0) e.frame(); }
        assertTrue(e.bullets.isEmpty());
        e.spawn(0, ArenaBounds.WIDTH - 10, 100, 0, 3000, 1, 0); e.step(); assertTrue(e.bullets.isEmpty());
    }
    @Test void binaryFramesContainActorAndSpawnDeltas() {
        Engine e = engine(1); EncounterTestSupport.startPlaying(e, 1); e.spawn(0, 50, 50, 0, 700, 10, 0);
        byte[] frame = e.frame(); ByteBuffer b = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(e.epoch, b.getInt()); assertEquals(0, b.getInt()); assertEquals(1, b.getInt());
        b.position(80); assertEquals(1, b.getInt()); b.position(144); assertEquals(1, b.getInt());
        assertEquals(405, frame.length); assertEquals(368, e.frame().length);
    }
    @Test void energyImpactUsesSweptSurfaceActualDamageAndOneDelta() {
        Engine e = engine(1); EncounterTestSupport.startPlaying(e, 1); timur(e).bossCooldown = 100;
        double oldX = e.body().x, oldY = e.body().y;
        e.spawn(0, e.body().x - 110, e.body().y, 0, 12000, 10, 0); e.step();
        ByteBuffer b = ByteBuffer.wrap(e.frame()).order(ByteOrder.LITTLE_ENDIAN);
        b.position(140); assertEquals(1, b.getInt());
        b.position(b.position() + 33); assertEquals(1, b.getInt()); assertEquals(1, b.getInt());
        assertEquals(1, b.getInt()); assertEquals(1, b.getInt());
        double x = b.getFloat(), y = b.getFloat();
        double entry = (x - (oldX - 110)) / 200;
        assertEquals(1, Math.hypot((x - oldX - (e.body().x - oldX) * entry) / 53,
                (y - oldY - (e.body().y - oldY) * entry) / 105), .00001);
        assertEquals(oldY, y, .001);
        assertEquals(0, b.getFloat()); assertEquals(10, b.getFloat()); assertEquals(1, b.getInt()); assertEquals(0, b.getInt());
        assertEquals(b.limit() - 64 - e.classes.frameBytes(1,1,1) - (Turnstiles.HEADER_BYTES + TimurEncounter.KICK_FRAME_BYTES + Engine.PLAYER_HIT_HEADER_BYTES + TimurEncounter.ATTACK_FRAME_BYTES), b.position()); assertEquals(368, e.frame().length);
    }
    @Test void finalEnergyImpactSurvivesWaveClearButNotRestartOrLobby() {
        Engine e = engine(1); EncounterTestSupport.startPlaying(e, 1); timur(e).phase = TimurEncounter.Phase.FINAL; timur(e).bruno.phase = Bruno.Phase.COMPLETE; timur(e).bruno.hp = 0; e.body().hp = 3;
        e.spawn(0, e.body().x - 110, e.body().y, 0, 12000, 100, 0); e.step();
        assertEquals(Engine.State.PLAYING, e.state); assertTrue(e.waveCleared);
        ByteBuffer b = ByteBuffer.wrap(e.frame()).order(ByteOrder.LITTLE_ENDIAN);
        b.position(140); assertEquals(0, b.getInt()); assertEquals(0, b.getInt()); assertEquals(1, b.getInt());
        b.position(b.position() + 16); assertEquals(3, b.getFloat());
        e.finish(Engine.State.DEFEAT); EncounterTestSupport.startPlaying(e, 1); assertEquals(368, e.frame().length);
        timur(e).phase = TimurEncounter.Phase.FINAL; timur(e).bruno.phase = Bruno.Phase.COMPLETE; timur(e).bruno.hp = 0; e.body().hp = 1;
        e.spawn(0, e.body().x - 110, e.body().y, 0, 12000, 100, 0); e.step();
        e.finish(Engine.State.DEFEAT); e.lobby(1); assertEquals(260, e.frame().length);
    }
    @Test void energyOwnershipAndBirthTimeDoNotChangeFireCadence() {
        Engine e = engine(1); EncounterTestSupport.startPlaying(e, 1);
        e.input(1, e.epoch, 1, 0, 0, 1900, 940, true); e.step();
        assertEquals(1, e.bullets.size());
        ByteBuffer b = ByteBuffer.wrap(e.frame()).order(ByteOrder.LITTLE_ENDIAN);
        b.position(169); assertEquals(1, b.getInt()); assertEquals(1, b.getInt());
        e.spawn(0, ArenaBounds.WIDTH - 10, 100, 0, 3000, 1, 0); e.step();
        b = ByteBuffer.wrap(e.frame()).order(ByteOrder.LITTLE_ENDIAN);
        b.position(140 + 4 + 33);
        int removals = b.getInt(); b.position(b.position() + removals * 4);
        assertEquals(0, b.getInt(), "Boundary expiry has no impact event");
    }
}
