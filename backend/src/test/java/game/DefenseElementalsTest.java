package game;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseElementalsTest {
    private static final int CELL = CELLS.indexOf(new Cell(809, 395));
    private TowerDefense game;
    private TowerDefense.Lane lane;

    /** Starts wave one, whose two enemies stand at the doors, and gives the player every branch. */
    private void start(String model) {
        game = new TowerDefense(new DefenseContent(TOWERS, n ->
                new Wave(new Enemy(model, model, Element.NONE, 1000, 1, 1, 60), 1, 60)));
        game.join(1, "P1");
        game.reset(1, true);
        lane = game.lanes[0];
        var m = game.members.get(1);
        m.gold = 1_000_000;
        m.unlocked.addAll(List.of(Element.values()));
        step(OPENING_TICKS);
    }

    private void step(int ticks) {
        for (int i = 0; i < ticks; i++) game.step();
    }

    private TowerDefense.Creep summon(Element element) {
        game.members.get(1).unlocked.remove(element);
        game.buyOrb(1, 1, element.name());
        game.useOrb(1, 1, 0, element.name());
        return lane.bosses.getLast();
    }

    private double kill(TowerDefense.Creep c) {
        return game.hit(0, lane, Arrays.asList(lane.enemies).indexOf(c), 1e9, Element.PHYSICAL, 1);
    }

    private void place(TowerDefense.Creep c, double distance) {
        c.travelTenths = distance * 10 / (Engine.DT * c.type.speed());
        c.segment = 0;
    }

    private DefenseElementals.Sword plant(int cell, String type) {
        game.build(1, 1, 0, cell, type);
        var vlad = summon(Element.FIRE);
        vlad.stunUntil = Integer.MAX_VALUE;
        for (int i = 0; i < 2; i++) lane.enemies[i].stunUntil = Integer.MAX_VALUE;
        // Keep every enemy untouchable until the cast.
        lane.towers[cell].disabledUntil = game.tick + DefenseElementals.SWORD_PERIOD + 1;
        step(DefenseElementals.SWORD_PERIOD);
        return lane.elementals.swords().getFirst();
    }

    @Test void vladPlantsTwoSwordsPerCastAndNeverASecondOneAtTheSameTower() {
        start("ANDREY");
        for (int cell : new int[]{0, 50, 100}) {
            game.build(1, 1, 0, cell, "FIRE_BASIC");
            lane.towers[cell].disabledUntil = Integer.MAX_VALUE;
        }
        var vlad = summon(Element.FIRE);
        step(DefenseElementals.SWORD_PERIOD - 1);
        assertTrue(lane.elementals.swords().isEmpty());
        step(1);
        assertEquals(2, lane.elementals.swords().stream().map(DefenseElementals.Sword::cell).distinct().count());
        step(DefenseElementals.SWORD_PERIOD);
        assertEquals(List.of(0, 50, 100), lane.elementals.swords().stream().map(DefenseElementals.Sword::cell).toList());
        kill(vlad);
        step(1);
        assertEquals(3, game.snapshot("ABCDEF").areas().getFirst().swords().size());
    }

    @Test void swordStopsTenShotsTowardItsSideOnly() {
        start("ANDREY");
        var sword = plant(CELL, "PHYSICAL_BASIC");
        Cell p = CELLS.get(CELL);
        double dx = sword.x() - p.x(), dy = sword.y() - p.y();
        assertSame(sword, lane.elementals.guarding(CELL, dx, dy));
        assertSame(sword, lane.elementals.guarding(CELL, dx - .99 * dy, dy + .99 * dx));
        assertNull(lane.elementals.guarding(CELL, dx - 1.01 * dy, dy + 1.01 * dx));
        assertNull(lane.elementals.guarding(CELL, -dx, -dy));

        var target = lane.enemies[0];
        double hp = target.hp;
        // Stand still behind the sword, then on the open side.
        target.x = p.x() + 2 * dx;
        target.y = p.y() + 2 * dy;
        game.shots.clear();
        while (lane.elementals.hasSwords()) {
            assertEquals(hp, target.hp);
            game.step();
        }
        assertEquals(DefenseElementals.SWORD_HITS, game.shots.stream().filter(s -> s.cell() == CELL).count());
        assertEquals(hp, target.hp);
        step(60);
        assertTrue(target.hp < hp);
    }

    @Test void openSideStaysUsableAndSwordRemainsIntact() {
        start("ANDREY");
        var sword = plant(CELL, "PHYSICAL_BASIC");
        Cell p = CELLS.get(CELL);
        var target = lane.enemies[0];
        target.x = 2 * p.x() - sword.x();
        target.y = 2 * p.y() - sword.y();
        double hp = target.hp;
        step(60);
        assertTrue(target.hp < hp);
        assertEquals(DefenseElementals.SWORD_HITS, lane.elementals.swords().getFirst().hits());
    }

    @Test void idleNeighborsAndRailsBreakSwordsButPoolsDoNot() {
        start("ANDREY");
        // Far from both doors, so no enemy is in range.
        int cell = 200;
        var sword = plant(cell, "MINT");
        lane.towers[cell].pendingPools = 1;
        step(120);
        assertEquals(DefenseElementals.SWORD_HITS, lane.elementals.swords().getFirst().hits());
        assertEquals(1, lane.towers[cell].pendingPools);

        int near = java.util.stream.IntStream.range(0, CELLS.size()).filter(i -> i != cell)
                .boxed().min(java.util.Comparator.comparingDouble(i ->
                        Math.hypot(CELLS.get(i).x() - sword.x(), CELLS.get(i).y() - sword.y()))).orElseThrow();
        game.build(1, 1, 0, near, "RAILGUN");
        Cell p = CELLS.get(near);
        game.aim(1, 1, 0, near, Math.atan2(sword.y() - p.y(), sword.x() - p.x()));
        step(1);
        assertEquals(DefenseElementals.SWORD_HITS - 1, lane.elementals.swords().getFirst().hits());
        game.sell(1, 1, 0, near, 1);
        game.build(1, 1, 0, near, "PHYSICAL_BASIC");
        step(12 * 10);
        assertTrue(lane.elementals.swords().isEmpty());
    }

    @Test void portalReturnsOrdinaryVictimsOnceAtFortyPercentWithoutRewards() {
        start("ANDREY");
        var alex = summon(Element.FROST);
        step(DefenseElementals.PORTAL_PERIOD);
        var portal = lane.elementals.portals().getFirst();
        double ahead = Math.hypot(portal.x() - alex.x, portal.y() - alex.y);
        assertTrue(ahead > 100 && ahead <= DefenseElementals.PORTAL_RADIUS + 1e-6);

        var inside = lane.enemies[0];
        var outside = lane.enemies[1];
        place(inside, alex.distance());
        step(1);
        double x = inside.x, y = inside.y;
        kill(inside);
        kill(outside);
        kill(alex);
        assertEquals(1, lane.elementals.portals().getFirst().souls());
        int kills = lane.kills, slots = lane.occupiedSlots;
        // Hold the next wave back so that only the copy can appear.
        game.spawnAt = Integer.MAX_VALUE;
        step(DefenseElementals.PORTAL_TICKS - 2);
        assertTrue(game.frame(true).enemies().isEmpty());
        step(1);
        var enemies = game.frame(true).enemies();
        assertEquals(1, enemies.size());
        assertTrue(enemies.getFirst().echo());
        assertEquals(400, enemies.getFirst().hp());
        assertEquals(x, enemies.getFirst().x(), 1e-6);
        assertEquals(y, enemies.getFirst().y(), 1e-6);
        assertTrue(lane.elementals.portals().isEmpty());
        assertEquals(slots + 1, lane.occupiedSlots);

        step(1);
        assertEquals(0, kill(Arrays.stream(lane.enemies).filter(c -> c != null && c.echo).findFirst().orElseThrow()));
        assertEquals(kills, lane.kills);
        assertEquals(slots, lane.occupiedSlots);
    }

    @Test void copiesNeitherSplitNorReviveNorReturnTwice() {
        for (String model : List.of("ARTHUR", "KIRILL")) {
            start(model);
            var alex = summon(Element.FROST);
            step(DefenseElementals.PORTAL_PERIOD);
            var victim = lane.enemies[0];
            // Halfway to the center, so the children fall inside too.
            place(victim, alex.distance() + 100);
            step(1);
            if (model.equals("KIRILL")) victim.reviveAt = game.tick - 1;
            kill(victim);
            step(1);
            for (var c : lane.enemies.clone()) if (c != null && c.child != 0) kill(c);
            step(DefenseElementals.PORTAL_PERIOD - 2);
            var next = lane.elementals.portals().getFirst();
            var copies = Arrays.stream(lane.enemies).filter(c -> c != null && c.echo).toList();
            assertEquals(model.equals("ARTHUR") ? 4 : 1, copies.size());
            for (var copy : copies) {
                assertEquals(copy.maxHp() * .4, copy.hp, 1e-9);
                copy.x = next.x();
                copy.y = next.y();
                kill(copy);
            }
            step(1);
            assertTrue(Arrays.stream(lane.enemies).noneMatch(c -> c != null && (c.echo || c.child != 0)));
            assertEquals(0, lane.elementals.portals().getFirst().souls());
        }
    }

    @Test void surgeCarriesOnlyOrdinaryEnemiesAtFixedSpeedForThreeSeconds() {
        start("ANDREY");
        var timur = summon(Element.WATER);
        step(DefenseElementals.SURGE_PERIOD - 1);
        var caught = lane.enemies[0];
        var free = lane.enemies[1];
        place(caught, timur.distance());
        step(1);
        // Control effects do not hold an enemy against the current.
        caught.stunUntil = Integer.MAX_VALUE;
        assertEquals(1, game.frame(false).surges().size());
        double from = caught.distance(), idle = free.distance(), boss = timur.distance();
        step(60);
        assertEquals(500, caught.distance() - from, 1e-6);
        assertTrue(caught.targetable(game.tick));
        assertEquals(1, free.distance() - idle, 1e-6);
        assertEquals(90, timur.distance() - boss, 1e-6);
        double hp = caught.hp;
        game.hit(0, lane, 0, 100, Element.PHYSICAL, 1);
        assertEquals(hp - 100, caught.hp);
        step(120);
        assertEquals(1500, caught.distance() - from, 1e-6);
        assertTrue(game.frame(true).surges().isEmpty());
        step(10);
        assertEquals(1500, caught.distance() - from, 1e-6);
    }

    @Test void surgeStopsAtSteleAndDeliversEnemiesToTheGoal() {
        start("ANDREY");
        var timur = summon(Element.WATER);
        step(DefenseElementals.SURGE_PERIOD - 1);
        var caught = lane.enemies[0];
        double end = caught.route.getLast().distance();
        place(caught, end - 700);
        place(timur, end - 700);
        step(2);
        var wall = along(caught.route, end - 400);
        var stele = DefenseItems.Stele.place(lane, 1, wall.x(), wall.y(), 1);
        step(30);
        assertSame(stele, caught.wall);
        assertEquals(end - 400 - DefenseItems.Stele.STANDOFF, caught.distance(), 1);
        lane.strike(stele, 1);
        step(110);
        assertEquals(end, caught.distance());
        assertTrue(caught.attackAt > 0);
    }
}
