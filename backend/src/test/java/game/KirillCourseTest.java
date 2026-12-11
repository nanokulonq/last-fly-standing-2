package game;

import static game.EncounterTestSupport.*;
import static game.KirillHazards.Kind.*;
import static game.KirillSettings.ticks;
import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class KirillCourseTest {
    private static final KirillSettings DEFAULTS = KirillSettings.defaults();

    private static Engine match(String kirillPatch) throws Exception {
        Engine e = new Engine(List.of(Encounters.KIRILL));
        var json = new ObjectMapper();
        e.settings = SettingsPatch.read(json, json.readTree("{\"playerHp\":1000,\"kirill\":" + kirillPatch + "}"), e.settings);
        e.join(1, "Host");
        e.join(2, "Guest");
        startPlaying(e, 1);
        e.pickups.nextHeart = e.pickups.nextUpgrade = Double.POSITIVE_INFINITY;
        e.step();
        return e;
    }

    private static List<KirillHazards.Flight> course(Engine e) {
        return kirill(e).hazards.flights.stream().filter(f -> f.kind == OBSTACLE).toList();
    }

    private static void park(Engine e) {
        // Keep flies far away so they neither steer Kirill nor touch the course objects.
        for (var p : e.players.values()) { p.x = p.beforeX = 30; p.y = p.beforeY = 30; p.invulnerableUntil = 1 << 30; }
    }

    @Test void courseObjectsSpawnOnceDriftInsideTheArenaAndSurviveTheTransformation() throws Exception {
        Engine e = match("{}");
        var objects = course(e);
        assertEquals(DEFAULTS.obstacleCount(), objects.size());
        assertEquals(KirillHazards.OBSTACLE_VARIANTS, new HashSet<>(objects.stream().map(f -> f.variant).toList()).size());
        double r = DEFAULTS.obstacleRadius();
        for (int i = 0; i < 1200; i++) {
            e.step();
            for (var f : course(e)) {
                assertEquals(KirillHazards.OBSTACLE_SPEED, Math.hypot(f.vx, f.vy), 1e-6);
                assertTrue(f.x >= r - 1e-9 && f.x <= ArenaBounds.WIDTH - r + 1e-9);
                assertTrue(f.y >= r - 1e-9 && f.y <= ArenaBounds.HEIGHT - r + 1e-9);
            }
        }
        assertEquals(DEFAULTS.obstacleCount(), course(e).size());
        kirill(e).hazards.endEncounter(e);
        assertTrue(kirill(e).hazards.flights.isEmpty());

        e = match("{\"obstacleCount\":3}");
        assertEquals(3, course(e).size());
        kirill(e).transform(e);
        assertEquals(3, course(e).size());
        assertEquals(3, kirill(e).hazards.size());
    }

    @Test void courseObjectCollisionAtACornerKeepsBothObjectsInsideTheArena() throws Exception {
        Engine e = match("{\"obstacleCount\":2,\"speed\":0}");
        park(e);
        var objects = course(e);
        var corner = objects.getFirst();
        var other = objects.getLast();
        double r = DEFAULTS.obstacleRadius();
        double component = KirillHazards.OBSTACLE_SPEED / Math.sqrt(2);
        corner.x = corner.y = r + 1;
        other.x = other.y = corner.x + (2 * r - 5) / Math.sqrt(2);
        corner.vx = corner.vy = other.vx = other.vy = -component;

        e.step();

        assertEquals(r, corner.x, 1e-9);
        assertEquals(r, corner.y, 1e-9);
        assertTrue(corner.vx > 0 && corner.vy > 0);
        for (var object : objects) {
            assertTrue(object.x >= r && object.x <= ArenaBounds.WIDTH - r);
            assertTrue(object.y >= r && object.y <= ArenaBounds.HEIGHT - r);
            assertEquals(KirillHazards.OBSTACLE_SPEED, Math.hypot(object.vx, object.vy), 1e-6);
        }
    }

    @Test void courseObjectsAbsorbPlayerShotsWithoutDamagingKirill() throws Exception {
        Engine e = match("{\"obstacleCount\":1,\"speed\":0}");
        park(e);
        var object = course(e).getFirst();
        object.x = object.oldX = e.body().x - 300;
        object.y = object.oldY = e.body().y;
        object.vx = object.vy = 0;
        double hp = e.body().hp;
        e.spawn(0, e.body().x - 500, e.body().y, 0, 3000, 50, 0);
        for (int i = 0; i < 20; i++) { object.vx = object.vy = 0; e.step(); }
        assertTrue(e.bullets.isEmpty());
        assertEquals(hp, e.body().hp);
        assertTrue(course(e).contains(object));
    }

    @Test void kirillHittingACourseObjectSpeedsHimUpAndCyclesCourseLabels() throws Exception {
        Engine e = match("{\"obstacleCount\":1}");
        Kirill boss = kirill(e);
        var fly = e.players.get(1);
        e.players.get(2).hp = 0;
        fly.invulnerableUntil = 1 << 30;
        var object = course(e).getFirst();
        double r = DEFAULTS.obstacleRadius();
        for (int label = 0; label < 5; label++) {
            fly.x = fly.beforeX = e.body().x + 700; fly.y = fly.beforeY = e.body().y;
            boss.bookCooldown = 1000;
            object.x = object.oldX = e.body().x + DEFAULTS.bodyRadiusX() + r + 1;
            object.y = object.oldY = e.body().y;
            object.vx = -KirillHazards.OBSTACLE_SPEED; object.vy = 0;
            object.until = 0;
            e.frame();
            e.step();
            assertEquals(e.motionTick + ticks(DEFAULTS.boostDuration()), boss.boostUntil);
            assertTrue(object.vx > 0, "The object bounces off Kirill");
            assertEquals(List.of(KirillHazards.EffectKind.PREPARATION.ordinal() + label % 4), effectKinds(e));
        }
        // A boosted chase step covers the multiplied distance.
        object.x = object.oldX = 100; object.y = object.oldY = 100;
        fly.x = fly.beforeX = e.body().x + 700; fly.y = fly.beforeY = e.body().y;
        double x = e.body().x;
        e.step();
        assertEquals(DEFAULTS.speed() * DEFAULTS.boostMultiplier() * Engine.DT, e.body().x - x, 1e-6);
        e.motionTick = boss.boostUntil;
        x = e.body().x;
        fly.x = fly.beforeX = e.body().x + 700;
        e.step();
        assertEquals(DEFAULTS.speed() * Engine.DT, e.body().x - x, 1e-6);
    }

    private static List<Integer> effectKinds(Engine e) {
        var h = kirill(e).hazards;
        var out = java.nio.ByteBuffer.allocate(h.frameBytes(false, 1)).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        h.frame(e, out, false, 1);
        out.flip();
        out.getInt();
        out.position(8 + out.getInt() * 36);
        int removed = out.getInt();
        out.position(out.position() + removed * 4);
        var kinds = new java.util.ArrayList<Integer>();
        for (int i = out.getInt(); i > 0; i--) { kinds.add(out.getInt()); out.getInt(); out.getFloat(); out.getFloat(); }
        return kinds;
    }

    @Test void courseObjectsAreSolidForFlies() throws Exception {
        Engine e = match("{\"obstacleCount\":1,\"speed\":0}");
        var fly = e.players.get(1);
        var object = course(e).getFirst();
        object.x = object.oldX = 600; object.y = object.oldY = 300;
        object.vx = object.vy = 0;
        fly.x = fly.beforeX = 400; fly.y = fly.beforeY = 300;
        double reach = DEFAULTS.obstacleRadius() + Engine.PLAYER_RADIUS;
        for (int i = 0; i < 40; i++) {
            object.vx = object.vy = 0;
            e.input(1, e.epoch, i + 1, 1, 0, 900, 300, false, false);
            e.step();
            assertTrue(Math.hypot(fly.x - object.x, fly.y - object.y) >= reach - 1e-6);
        }
        assertTrue(fly.x > 450, "The fly moved until the object stopped it");
    }

    @Test void kirillUsesHisOwnMovementSpeed() throws Exception {
        Engine e = match("{\"obstacleCount\":0}");
        var fly = e.players.get(1);
        e.players.get(2).hp = 0;
        fly.invulnerableUntil = 1 << 30;
        kirill(e).bookCooldown = 1000;
        fly.x = fly.beforeX = e.body().x + 700; fly.y = fly.beforeY = e.body().y;
        double x = e.body().x;
        e.step();
        assertEquals(400 * Engine.DT, e.body().x - x, 1e-6);
    }
}
