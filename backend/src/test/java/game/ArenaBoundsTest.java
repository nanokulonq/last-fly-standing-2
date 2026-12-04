package game;

import org.junit.jupiter.api.Test;
import java.util.List;
import static game.EncounterTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class ArenaBoundsTest {
    private Engine arena(String kit) {
        Engine e = new Engine(List.of(Encounters.TIMUR));
        e.join(1, "Fly"); e.selectClass(1, kit); EncounterTestSupport.startPlaying(e, 1);
        timur(e).bossCooldown = timur(e).rain.nextSpawn = e.pickups.nextHeart = e.pickups.nextUpgrade = 1e9;
        return e;
    }

    @Test void worldCenterAndFullRosterSpawnRingUseTheExpandedArena() {
        Engine e = new Engine(List.of(Encounters.TIMUR));
        for (int id = 1; id <= Engine.MAX_PLAYERS; id++) e.join(id, "Fly " + id);
        EncounterTestSupport.startPlaying(e, 1);
        assertEquals(1920, e.body().x); assertEquals(1080, e.body().y);
        for (Engine.Player p : e.players.values()) {
            assertEquals(400, Math.hypot(p.x - e.body().x, p.y - e.body().y), 1e-8);
            assertEquals(e.body().x, p.aimX); assertEquals(e.body().y, p.aimY);
        }
    }

    @Test void movementDashAndForcedMovementStopAtTheNewWalls() {
        for (int mode = 0; mode < 3; mode++) {
            Engine e = arena("ACE"); Engine.Player p = e.players.get(1);
            p.x = ArenaBounds.WIDTH - 21; p.y = ArenaBounds.HEIGHT - 21;
            e.input(1, e.epoch, 1, 1, 1, ArenaBounds.WIDTH, ArenaBounds.HEIGHT, false, mode == 1);
            if (mode == 2) { p.forcedVx = p.forcedVy = 2000; p.forcedUntil = 100; }
            e.step();
            assertEquals(ArenaBounds.WIDTH - Engine.PLAYER_RADIUS, p.x);
            assertEquals(ArenaBounds.HEIGHT - Engine.PLAYER_RADIUS, p.y);
        }
    }

    @Test void outsideCursorKeepsItsDirectionInsteadOfClampingAimToTheWall() {
        Engine e = arena("ACE"); Engine.Player p = e.players.get(1);
        p.x = p.y = 20;
        e.input(1, e.epoch, 1, 0, 0, -900, -200, false, true);
        assertEquals(-900, p.aimX); assertEquals(-200, p.aimY);
        assertEquals(Math.atan2(-220, -920), Math.atan2(p.dashY, p.dashX), 1e-8);
        e.input(1, e.epoch, 2, 0, 0, Double.NaN, 0, false);
        assertEquals(1, p.sequence);
        e.input(1, e.epoch, 2, 0, 0, 1e100, -1e100, false);
        assertTrue(Double.isFinite(p.aimX + p.aimY));
        assertTrue(p.aimX <= 2 * ArenaBounds.WIDTH && p.aimY >= -ArenaBounds.HEIGHT);
    }

    @Test void projectilesSurviveTheOldBoundaryAndExpireAtTheNewOne() {
        Engine e = arena("ACE");
        e.spawn(0, 3000, 1800, 0, 300, 1, 0);
        e.step(); assertEquals(1, e.bullets.size()); assertEquals(3005, e.bullets.getFirst().x, 1e-8);
        e.spawn(0, ArenaBounds.WIDTH - 2, 1800, 0, 300, 1, 0);
        e.step(); assertEquals(1, e.bullets.size());
        e.spawn(0, 3000, ArenaBounds.HEIGHT - 2, Math.PI / 2, 300, 1, 0);
        e.step(); assertEquals(1, e.bullets.size());
    }

    @Test void aimedAbilitiesAndDropsReachTheExpandedAreaAndClampToItsBoundary() {
        Engine e = arena("VOLT"); Engine.Player p = e.players.get(1);
        e.skill(1, e.epoch, "Q", 3200, 1800);
        assertEquals(3200, p.x); assertEquals(1800, p.y);
        p.kit.qReady = 0;
        e.skill(1, e.epoch, "Q", 5000, 3000);
        assertEquals(ArenaBounds.WIDTH - 20, p.x); assertEquals(ArenaBounds.HEIGHT - 20, p.y);
        var drop = e.pickups.spawn(e, Pickups.Kind.HEART, 3200, 1800);
        assertEquals(3200, drop.x()); assertEquals(1800, drop.y());
        e = arena("CRYO");
        e.skill(1, e.epoch, "Q", 5000, 3000);
        Cryo cryo = (Cryo) e.players.get(1).kit;
        assertEquals(ArenaBounds.WIDTH, cryo.mistX); assertEquals(ArenaBounds.HEIGHT, cryo.mistY);
    }

    @Test void turnstilesContinueAcrossTheExpandedArea() {
        Engine e = arena("ACE"); var gates = timur(e).turnstiles;
        gates.nextSpawn = 1e9;
        var gate = gates.spawn(e, 3000, 1800, 300, 0, 0);
        gates.step(e); assertEquals(1, gates.size()); assertTrue(gate.x > 3000);
        gate.x = ArenaBounds.WIDTH + 100;
        gates.step(e); assertEquals(0, gates.size());
    }
}
