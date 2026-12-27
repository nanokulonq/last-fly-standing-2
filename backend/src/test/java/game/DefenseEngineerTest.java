package game;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseEngineerTest {
    private static final int CELL = CELLS.indexOf(new Cell(809, 395));
    private static final double HP = 1_000_000;
    private final DefenseContent content = new DefenseContent(TOWERS, n ->
            new Wave(new Enemy("DIMA", "Test", Element.NONE, HP, 60, 1, 60), 10, 1));
    private final TowerDefense game = new TowerDefense(content);
    private TowerDefense.Lane lane;

    private void steps(int count) {
        for (int i = 0; i < count; i++) game.step();
    }

    private TowerDefense.Turret build(String id) {
        game.join(1, "Host");
        game.chooseClass(1, "ENGINEER");
        game.start(1, content, true);
        lane = game.lanes[0];
        game.members.get(1).unlocked.addAll(EnumSet.allOf(Element.class));
        game.build(1, 1, 0, CELL, id);
        return lane.towers[CELL];
    }

    // Keep fixtures still so the tests can isolate collision geometry from path movement.
    private TowerDefense.Creep at(int x, int y) {
        var c = new TowerDefense.Creep(content.wave().apply(1).enemy(), 0, ROUTES.getFirst(), lane.nextId++, 1, 1);
        c.x = CELLS.get(CELL).x() + x;
        c.y = CELLS.get(CELL).y() + y;
        c.stunUntil = 10000;
        if (lane.enemies.length == 0) lane.enemies = new TowerDefense.Creep[32];
        lane.enemies[lane.size++] = c;
        lane.occupiedSlots++;
        return c;
    }

    @Test void machineGunRollsOnceAndPiercesInDistanceOrder() {
        build("PHYSICAL_BASIC");
        game.upgrade(1, 1, 0, CELL, 1);
        game.random = new Random() {
            int rolls;
            @Override public int nextInt(int bound) { return rolls++ == 0 ? 0 : 99; }
        };
        var far = at(300, 0);
        var behind = at(-200, 0);
        var second = at(170, 26);
        var miss = at(150, 27);
        var first = at(100, 0);
        var third = at(250, 0);
        game.step();
        assertTrue(game.shots.getFirst().critical());
        assertEquals(HP - 84, first.hp);
        assertEquals(HP - 63, second.hp);
        assertEquals(HP - 47.25, third.hp);
        for (var c : List.of(far, behind, miss)) assertEquals(HP, c.hp);
        steps(12);
        assertEquals(HP - 126, first.hp);
        assertFalse(game.shots.getLast().critical());
    }

    @Test void railgunAcceleratesUpToFourTimesAndStopsAtRange() {
        var turret = build("RAILGUN");
        var outside = at(851, 0);
        var edge = at(850, 0);
        for (int i = 0; i < 12; i++) at(60 + 50 * i, 0);
        steps(120);
        for (int i = 0; i < 12; i++)
            assertEquals(HP - turret.type.damage() * (1 + .3 * Math.min(i, 10)), lane.enemies[i + 2].hp, .001);
        assertEquals(HP - 2400, edge.hp);
        assertEquals(HP, outside.hp);
        game.step();
        assertEquals(HP - 4800, edge.hp);
    }

    @Test void flameHitsConeEveryTwelveTicksHeatsAndVents() {
        var t = build("FLAMETHROWER");
        var front = at(80, 0);
        var inside = at(200, 100);
        var outside = at(200, 104);
        var behind = at(-120, 0);
        steps(60);
        assertEquals(HP - 5 * 36, inside.hp);
        assertEquals(inside.hp, front.hp);
        assertEquals(HP, outside.hp);
        assertEquals(HP, behind.hp);
        game.step();
        assertEquals(HP - 5 * 36 - 40 - 36 * 1.2, inside.hp, .001);
        steps(239);
        double hp = front.hp;
        game.step();
        assertEquals(hp - 40 * 1.8 - 36 * 2, front.hp, .001);
        assertEquals(90, game.frame(true).jets().getFirst().cooling());
        steps(89);
        assertEquals(301, t.streamTick);
        game.step();
        assertEquals(0, game.frame(true).jets().getFirst().heat());
        t.disabledUntil = game.tick + 30;
        steps(29);
        assertTrue(game.frame(true).jets().isEmpty());
        game.step();
        assertEquals(game.tick, t.streamStart);
    }

    @Test void brittleDoublesAllSubsequentDamageWithIndependentImmunity() {
        var t = build("CRYOCANNON");
        game.random = new Random() {
            @Override public int nextInt(int bound) { return 0; }
        };
        var c = at(100, 0);
        c.stunUntil = 0;
        game.step();
        assertEquals(181, c.frozenUntil);
        assertTrue(game.frame(true).enemies().getFirst().frozen());
        assertEquals(181, c.slowUntil);
        assertEquals(HP - 220, c.hp);
        game.secondaryHit(0, lane, 0, 40, Element.FIRE, 1);
        assertEquals(HP - 300, c.hp);
        steps(180);
        assertEquals(10, c.travelTenths);
        assertFalse(game.frame(true).enemies().getFirst().frozen());
        assertEquals(HP - 300 - 3 * 440, c.hp);
        steps(119);
        assertEquals(181, c.frozenUntil);
        assertEquals(301, t.readyAt);
        game.step();
        assertEquals(481, c.frozenUntil);
    }

    @Test void interruptedJetRequiresFreshExposureAndPushBackCancelsGoalAttack() {
        var t = build("HYDROCANNON");
        var c = at(120, 0);
        steps(160);
        t.disabledUntil = game.tick + 2;
        steps(22);
        assertEquals(0, c.pushReady);
        c.travelTenths = (long) Math.ceil(c.route.getLast().distance() * 10);
        c.segment = c.route.size() - 2;
        c.attackAt = game.tick + 1;
        c.pushBack(game.tick);
        assertEquals(0, c.attackAt);
        assertEquals(c.route.getLast().y() + 80, c.y, .1);
    }

    @Test void overlappingJetsCountOnceAndRewindAlongTheRoute() {
        build("HYDROCANNON");
        game.build(1, 1, 0, CELL + 1, "HYDROCANNON");
        steps(OPENING_TICKS + 1);
        var c = lane.enemies[0];
        steps(179);
        assertEquals(1800, c.travelTenths);
        game.step();
        assertEquals(1010, c.travelTenths);
        assertEquals(ROUTES.getFirst().getFirst().y() + 101, c.y, .001);
        steps(299);
        assertEquals(4000, c.travelTenths);
        game.step();
        assertEquals(3210, c.travelTenths);
    }

    @Test void physicalOrbSharesFireBossButGrantsOnlyEngineer() {
        game.join(1, "Host");
        game.start(1, content, true);
        lane = game.lanes[0];
        var owner = game.members.get(1);
        for (var orb : List.of("FIRE", "WATER", "FROST", "PHYSICAL")) game.buyOrb(1, 1, orb);
        game.useOrb(1, 1, 0, "FIRE");
        game.useOrb(1, 1, 3, "PHYSICAL");
        assertEquals(lane.enemies[0].type, lane.enemies[1].type);
        assertTrue(lane.enemies[1].boss(Element.FIRE));
        game.hit(0, lane, 1, 20 * HP, Element.PHYSICAL, 1);
        assertEquals(EnumSet.of(Element.FIRE), owner.summoned);
        assertEquals(EnumSet.of(Element.ELECTRIC, Element.PHYSICAL), owner.unlocked);
        game.build(1, 1, 0, CELL, "RAILGUN");
    }

    @Test void backfillsOldSettingsWithoutChangingPricesOrExistingPairs(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("game.sqlite");
        new AuthDatabase(file).close();
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var s = c.createStatement()) {
            s.executeUpdate("""
                    UPDATE defense_balance SET settings=json_set(json_remove(settings, '$.physical', '$.dual.FLAMETHROWER',
                        '$.dual.CRYOCANNON', '$.dual.RAILGUN', '$.dual.HYDROCANNON', '$.orbCosts[3]'),
                        '$.dual.THERMAL[2].cost', 1234, '$.orbCosts[1]', 89)
                    """);
        }
        var db = new AuthDatabase(file);
        try {
            var b = db.defenseSettings().block().balance();
            assertEquals(List.of(100, 89, 300, 400), b.orbCosts());
            assertEquals(1234, b.dual().get(Dual.THERMAL).get(2).cost());
            assertEquals(DefenseBalance.DEFAULT.physical(), b.physical());
            assertEquals(DefenseBalance.DEFAULT.dual().get(Dual.RAILGUN), b.dual().get(Dual.RAILGUN));
        } finally { db.close(); }
    }
}
