package game;

import static game.EncounterTestSupport.*;
import static game.KirillHazards.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

class KirillDuoTest {
    /** A running duo phase with four flies, no course objects and drops disabled. */
    private static Engine duo(String kirillPatch) throws Exception {
        Engine e = new Engine(List.of(Encounters.KIRILL));
        var json = new ObjectMapper();
        e.settings = SettingsPatch.read(json, json.readTree("{\"playerHp\":1000,\"kirill\":" + kirillPatch + "}"), e.settings);
        for (int id = 1; id <= 4; id++) e.join(id, "Fly " + id);
        startPlaying(e, 1);
        withoutCourseObjects(e);
        e.pickups.nextHeart = e.pickups.nextUpgrade = Double.POSITIVE_INFINITY;
        Kirill k = kirill(e);
        e.body().x = 700; e.body().y = 540;
        k.phase = Kirill.Phase.FINAL;
        k.beginAngel(e);
        e.beginCutscene(true);
        for (int i = 0; i < KirillSettings.ticks(e.settings.kirill().angelDuration()); i++) e.step();
        assertEquals(Kirill.Phase.DUO, k.phase);
        for (var p : e.players.values()) p.invulnerableUntil = 0;
        return e;
    }

    private static void place(Engine.Player p, double x, double y) { p.x = p.beforeX = x; p.y = p.beforeY = y; }

    private static List<KirillHazards.Flight> items(Engine e, KirillHazards.Kind kind) {
        return kirill(e).hazards.flights.stream().filter(f -> f.kind == kind).toList();
    }

    @Test void angelArrivalPlacesDimaBesideKirillAndStartsBothBossesAtFullHealth() throws Exception {
        Engine e = duo("{}");
        KirillDuo duo = kirill(e).duo;
        assertEquals(700 + KirillDuo.SPAWN_OFFSET, duo.dimaX, 1e-9, "Dima enters on the side with more room");
        assertEquals(540, duo.dimaY, 1e-9);
        assertEquals(e.combat().andreyHp(), e.body().hp);
        assertEquals(e.combat().dimaHp(), duo.dimaHp);
        assertTrue(e.targets.get(Engine.HitBoss.DIMA).eligible());
    }

    @Test void andreyWalksTowardTheLargestGroupOfFliesAndThrowsHisItemsAtIt() throws Exception {
        Engine e = duo("{\"dimaVolleyInterval\":30,\"dimaSpeed\":0}");
        place(e.players.get(1), 200, 200);
        place(e.players.get(2), 1600, 800);
        place(e.players.get(3), 1650, 850);
        place(e.players.get(4), 1600, 900);
        for (var p : e.players.values()) p.invulnerableUntil = 1 << 30;
        double startX = e.body().x, startY = e.body().y;
        for (int i = 0; i <= KirillSettings.ticks(e.settings.kirill().andreyThrowInterval()); i++) e.step();
        assertTrue(e.body().x > startX && e.body().y > startY, "Andrey heads for the cluster, not the lone fly");
        var thrown = items(e, ANDREY_ITEM);
        assertFalse(thrown.isEmpty());
        var item = thrown.getFirst();
        double toCluster = Math.atan2(850 - item.y, 1616.7 - item.x), heading = Math.atan2(item.vy, item.vx);
        assertEquals(Math.cos(toCluster), Math.cos(heading), .05);
        assertTrue(item.variant >= 0 && item.variant < KirillHazards.ANDREY_ITEMS);
    }

    @Test void dimaChasesTheNearestFlyAndThrowsAFullCircleOfFigurinesAndBottles() throws Exception {
        Engine e = duo("{\"andreyThrowInterval\":30,\"andreySpeed\":0,\"dimaVolleyCount\":12}");
        KirillDuo duo = kirill(e).duo;
        for (var p : e.players.values()) { place(p, 1800, 100); p.invulnerableUntil = 1 << 30; }
        place(e.players.get(2), duo.dimaX, duo.dimaY + 400);
        double startY = duo.dimaY;
        int volley = KirillSettings.ticks(e.settings.kirill().dimaVolleyInterval());
        for (int i = 0; i < volley; i++) e.step();
        assertTrue(duo.dimaY > startY, "Dima chases the nearest fly");
        var thrown = items(e, DIMA_ITEM);
        assertEquals(12, thrown.size());
        double sx = 0, sy = 0;
        for (var f : thrown) {
            sx += f.vx; sy += f.vy;
            assertTrue(f.variant >= 0 && f.variant < KirillHazards.DIMA_ITEMS);
        }
        assertEquals(0, Math.hypot(sx, sy), 1e-6, "The volley covers every direction evenly");
    }

    @Test void dimaHealsOnHitsAndAKillHealsBothBossesByAFifthOfTheirCurrentHealth() throws Exception {
        Engine e = duo("{\"andreyThrowInterval\":30,\"dimaVolleyInterval\":30,\"andreySpeed\":0,\"dimaSpeed\":0,\"dimaHitHeal\":5}");
        KirillDuo duo = kirill(e).duo;
        var victim = e.players.get(1);
        for (var p : e.players.values()) { place(p, 1800, 100); p.invulnerableUntil = 1 << 30; }
        victim.invulnerableUntil = 0;
        place(victim, duo.dimaX + 200, duo.dimaY);
        double max = e.combat().dimaHp();
        duo.dimaHp = 50;
        kirill(e).hazards.throwDimaItem(e, duo.dimaX, duo.dimaY, 0, 2);
        for (int i = 0; i < 30 && !items(e, DIMA_ITEM).isEmpty(); i++) e.step();
        assertTrue(items(e, DIMA_ITEM).isEmpty(), "The bottle stops at its first fly");
        assertEquals(1000 - e.combat().dimaItem(), victim.hp);
        assertEquals(50 + max * .05, duo.dimaHp, 1e-9);

        e.body().hp = 40;
        duo.dimaHp = 30;
        victim.hp = e.combat().dimaItem();
        kirill(e).hazards.throwDimaItem(e, duo.dimaX, duo.dimaY, 0, 0);
        for (int i = 0; i < 30 && !items(e, DIMA_ITEM).isEmpty(); i++) e.step();
        assertFalse(victim.alive());
        assertEquals(Engine.round((30 + max * .05) * 1.2), duo.dimaHp, 1e-9);
        assertEquals(48, e.body().hp, 1e-9, "Andrey heals 20% of his current health");
    }

    @Test void questionsKeepFlyingAtTheDuoAndVanishWithoutMumbledPhrases() throws Exception {
        Engine e = duo("{\"andreyThrowInterval\":30,\"dimaVolleyInterval\":30,\"andreySpeed\":0,\"dimaSpeed\":0}");
        for (var p : e.players.values()) { place(p, 1850, 60); p.invulnerableUntil = 1 << 30; }
        int interval = KirillSettings.ticks(e.settings.kirill().questionInterval());
        for (int i = 0; i < interval * 2 + 2; i++) e.step();
        assertFalse(items(e, QUESTION).isEmpty());
        for (int i = 0; i < 600; i++) e.step();
        assertTrue(items(e, MUMBLE).isEmpty(), "Only Kirill mumbles answers");
        assertEquals(e.combat().andreyHp(), e.body().hp, "Questions do no boss damage");
    }

    @Test void courseObjectsBounceOffAndreyWithoutBoostsOrLabels() throws Exception {
        Engine e = duo("{\"andreyThrowInterval\":30,\"dimaVolleyInterval\":30,\"andreySpeed\":0,\"dimaSpeed\":0}");
        for (var p : e.players.values()) { place(p, 1850, 60); p.invulnerableUntil = 1 << 30; }
        var h = kirill(e).hazards;
        var course = h.spawnCoconut(e, 0, 0);
        course.kind = OBSTACLE; course.variant = 0;
        double r = e.settings.kirill().obstacleRadius();
        course.x = course.oldX = e.body().x + e.settings.kirill().bodyRadiusX() + r + 1;
        course.y = course.oldY = e.body().y;
        course.vx = -KirillHazards.OBSTACLE_SPEED; course.vy = 0; course.until = 0;
        e.frame();
        e.step();
        assertTrue(course.vx > 0);
        assertEquals(0, kirill(e).boostUntil);
        var out = java.nio.ByteBuffer.allocate(h.frameBytes(false, 1)).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        h.frame(e, out, false, 1);
        out.flip();
        out.getInt();
        out.position(8 + out.getInt() * 36);
        int removed = out.getInt();
        out.position(out.position() + removed * 4);
        assertEquals(0, out.getInt(), "No course labels without Kirill");
    }
}
