package game;

import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static game.DefenseContent.*;
import static game.DefenseMercenaries.Kind.*;
import static game.TowerDefense.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseMercenariesTest {
    private final DefenseContent content = new DefenseContent(TOWERS, n ->
            new Wave(new Enemy("ANDREY", "Andrey", Element.NONE, 1000, 200, 1, 60), 6, 1));
    private final TowerDefense game = new TowerDefense(content);
    private final Lane lane;
    private final Member buyer;

    DefenseMercenariesTest() {
        for (int id = 1; id <= 5; id++) game.join(id, "P" + id);
        game.random = new Random(15);
        game.start(1, content, true);
        lane = game.lanes[1];
        buyer = game.members.get(1);
    }

    private void run(int ticks) {
        while (ticks-- > 0) game.step();
    }

    private void start(DefenseMercenaries.Kind... orders) {
        for (var item : orders) lane.mercs.orders.add(new DefenseMercenaries.Order(item, 0, 0));
        run(OPENING_TICKS + 6);
    }

    private List<Creep> living() {
        return Arrays.stream(lane.enemies).filter(c -> c != null).toList();
    }

    private List<Creep> ordinary() {
        return living().stream().filter(Creep::ordinary).toList();
    }

    private void hit(Creep c, double damage) {
        game.hit(1, lane, Arrays.asList(lane.enemies).indexOf(c), damage, Element.PHYSICAL, 3);
    }

    @Test void firstClearAndIntactDoorsPayOnceEvenWithRepairsAndSharedPreparation() {
        start(BODYGUARD);
        lane.strike(1, game.tick, game.wave);
        lane.hp++;
        for (var c : ordinary()) hit(c, 1e6);
        game.step();
        assertEquals(12, lane.kills);
        assertEquals(70, lane.mercs.tapes);
        assertEquals(60, game.lanes[0].mercs.tapes);
        assertEquals(60, game.lanes[2].mercs.tapes);
        assertEquals(0, game.lanes[3].mercs.tapes);
        run(BREAK_TICKS);
        assertEquals(70, lane.mercs.tapes);
        lane.mercs.tapes = 480;
        run(AFTER_LAST_SPAWN_TICKS + 5);
        assertEquals(500, lane.mercs.tapes);
        assertEquals(120, game.lanes[0].mercs.tapes);
    }

    @Test void teamSpendingDuplicateSlotLocksStaleCommandsAndCrossTeamQuota() {
        var bank = game.lanes[0].mercs;
        bank.tapes = 500;
        game.wave = 4;
        assertThrows(IllegalArgumentException.class, () -> game.buyMercenary(1, 1, "BUS"));
        game.wave = 5;
        for (int i = 0; i < 6; i++) game.buyMercenary(1, 1, "DRUMMER");
        assertThrows(IllegalArgumentException.class, () -> game.buyMercenary(2, 1, "DRUMMER"));
        assertEquals(50, bank.tapes);
        assertEquals(24, buyer.items.slots.length);
        game.moveItem(1, 1, 0, 23, "DRUMMER", "");
        game.moveItem(1, 1, 23, 0, "DRUMMER", "");
        for (int[] invalid : new int[][]{{0,1,1,6}, {1,0,1,6}, {1,4,0,6}, {1,1,2,6}, {1,1,1,5}})
            assertThrows(IllegalArgumentException.class, () ->
                    game.sendMercenary(1, 1, invalid[0], "DRUMMER", invalid[1], invalid[2], invalid[3]));
        game.lanes[2].mercs.tapes = 500;
        game.buyMercenary(5, 1, "ZHUKOV");
        game.sendMercenary(5, 1, 0, "ZHUKOV", 1, 0, 6);
        buyer.items.slots[2] = ZHUKOV;
        assertThrows(IllegalArgumentException.class, () -> game.sendMercenary(1, 1, 2, "ZHUKOV", 1, 1, 6));
        game.sendMercenary(1, 1, 5, "DRUMMER", 1, 1, 6);
        game.sendMercenary(1, 1, 4, "DRUMMER", 1, 0, 6);
        assertThrows(IllegalArgumentException.class, () -> game.sendMercenary(1, 1, 3, "DRUMMER", 1, 0, 6));
        assertEquals(DRUMMER, buyer.items.slots[3]);
        assertEquals(3, game.snapshot("ROOM").areas().get(1).incoming().size());
        game.mutation = DefenseMutation.HEAVYWEIGHT;
        run(OPENING_TICKS);
        assertTrue(lane.mercs.orders.isEmpty());
        assertEquals(1, lane.enemies[1].routeIndex);
        assertNull(lane.enemies[1].mutation);
        assertEquals(3000, lane.enemies[1].maxHp());
        assertEquals(2, living().stream().filter(c -> c.merc != null).count());
        run(180);
        assertEquals(3, living().stream().filter(c -> c.merc != null).count());
        assertEquals(0, living().getLast().routeIndex);
        assertThrows(IllegalArgumentException.class, () -> game.sendMercenary(1, 1, 0, "DRUMMER", 1, 0, 7));
        run(5 + AFTER_LAST_SPAWN_TICKS + BREAK_TICKS - 180);
        game.sendMercenary(1, 1, 0, "DRUMMER", 1, 0, 8);
        game.surrender(1);
        game.reset(1, true);
        assertEquals(0, game.lanes[0].mercs.tapes);
        assertTrue(game.lanes[1].mercs.orders.isEmpty());
    }

    @Test void sameDoorReleasesInOrderAcrossAnEarlyClearAndStartsClocksOnArrival() {
        start(MEDIC, QUEEN, DRUMMER);
        for (var c : ordinary()) hit(c, 1e6);
        run(173);
        assertEquals(1, living().size());
        assertTrue(living().getFirst().is(MEDIC));
        game.step();
        assertEquals(2, living().size());
        var queen = living().getLast();
        assertTrue(queen.is(QUEEN));
        assertEquals(game.tick, queen.spawnedAt);
        assertEquals(0, queen.distance());
        run(179);
        assertEquals(2, game.wave);
        assertFalse(living().stream().anyMatch(c -> c.is(DRUMMER)));
        game.step();
        var drummer = living().getLast();
        assertTrue(drummer.is(DRUMMER));
        assertEquals(1, drummer.wave);
        assertEquals(OPENING_TICKS + 360, drummer.spawnedAt);
        run(59);
        assertFalse(living().stream().anyMatch(c -> c.is(MINI_RITA)));
        game.step();
        assertEquals(3, living().stream().filter(c -> c.is(MINI_RITA)).count());
    }

    @Test void guardSharesOnlyInRangeAndNeverPaysOrCounts() {
        start(BODYGUARD);
        var guard = lane.enemies[0];
        hit(lane.enemies[1], 200);
        hit(lane.enemies[2], 200);
        assertEquals(900, lane.enemies[1].hp);
        assertEquals(800, lane.enemies[2].hp);
        assertEquals(4900, guard.hp);
        assertEquals(400, game.members.get(3).damageDealt);
        hit(guard, 5000);
        assertEquals(0, lane.kills);
        assertEquals(0, game.members.get(3).goldEarned);
        assertEquals(12, lane.occupiedSlots);
    }

    @Test void medicHealsOnlyTheMostWoundedNearbyNonMedicEveryFiveSeconds() {
        start(MEDIC);
        var medic = lane.enemies[0];
        medic.hp = 100;
        var left = ordinary().stream().filter(c -> c.routeIndex == 0).toList();
        var far = ordinary().stream().filter(c -> c.routeIndex == 1).findFirst().orElseThrow();
        far.hp = 50;
        left.getFirst().hp = 350;
        left.getLast().hp = 300;
        run(293);
        assertEquals(300, left.getLast().hp);
        game.step();
        assertEquals(100, medic.hp);
        assertEquals(50, far.hp);
        assertEquals(380, left.getLast().hp);
        assertEquals(350, left.getFirst().hp);
        assertEquals(left.getLast().id, game.shots.getLast().target());
        run(299);
        assertEquals(350, left.getFirst().hp);
        game.step();
        assertEquals(430, left.getFirst().hp);
        assertEquals(380, left.getLast().hp);
    }

    @Test void drumCleansesAndExpires() {
        start(DRUMMER);
        run(293);
        var target = ordinary().getFirst();
        target.slow(game.tick, 200, 30);
        game.step();
        assertEquals(0, target.slowUntil);
        double start = target.distance();
        run(181);
        assertEquals(900 + 200.0 / 60, target.distance() - start, .001);
    }

    @Test void queenUsesWaveHealthAndDeathReleasesEightWithoutCounting() {
        start(QUEEN);
        run(234);
        var mini = living().stream().filter(c -> c.is(MINI_RITA)).toList();
        assertEquals(3, mini.size());
        assertEquals(150, mini.getFirst().hp);
        assertEquals(300, mini.getFirst().type.speed());
        hit(lane.enemies[0], 5000);
        game.step();
        assertEquals(11, lane.mercs.count);
        assertEquals(0, lane.kills);
    }

    @Test void tauntHalvesDamageOnlyDuringTheTwoSecondWindow() {
        start(CHARMER);
        var c = lane.enemies[0];
        run(354);
        var cell = new DefenseMap.Cell((int)c.x, (int)c.y);
        assertEquals(0, lane.mercs.taunt(lane, cell, game.tick));
        hit(c, 200);
        assertEquals(5900, c.hp);
        run(120);
        assertEquals(-1, lane.mercs.taunt(lane, cell, game.tick));
        hit(c, 200);
        assertEquals(5700, c.hp);
    }

    @Test void updateWarnsThenDisablesAndAvoidsRepeatingTheMostExpensiveTower() {
        start(ADMIN);
        var a = lane.towers[0] = new Turret(TOWERS.getFirst(), 3);
        var b = lane.towers[1] = new Turret(TOWERS.getFirst(), 3);
        a.invested = b.invested + 10;
        run(474);
        assertEquals(game.tick + 120, a.updateAt);
        assertEquals(0, a.disabledUntil);
        run(120);
        assertEquals(game.tick + 300, a.disabledUntil);
        run(360);
        assertEquals(game.tick + 120, b.updateAt);
    }

    @Test void vatDividesBountyAndReturnsQuarterExactlyOnce() {
        lane.mercs.orders.add(new DefenseMercenaries.Order(VAT, 1, 0));
        start(VAT);
        var first = lane.enemies[0];
        hit(lane.enemies[3], 1000);
        assertEquals(.5, game.members.get(3).goldEarned);
        hit(first, 4000);
        assertEquals(.75, game.members.get(3).goldEarned);
        hit(lane.enemies[4], 1000);
        var second = lane.enemies[1];
        second.place(second.route.getLast().distance(), game.tick);
        game.step();
        assertEquals(.25, buyer.goldEarned);
        hit(second, 4000);
        assertEquals(1.25, game.members.get(3).goldEarned);
        assertEquals(2, lane.kills);
    }

    @Test void mirrorIncludesNeutralAndPhysicalAndExpiresWithoutRefreshing() {
        start(MIRROR);
        for (var element : List.of(Element.NEUTRAL, Element.PHYSICAL, Element.FIRE)) {
            for (int n = 0; n < 6; n++) game.hit(1, lane, 0, 100, element, 3);
        }
        var c = lane.enemies[0];
        assertEquals(3500 - 3 * 510, c.hp);
        run(299);
        hit(c, 100);
        game.step();
        hit(c, 100);
        assertEquals(3500 - 3 * 510 - 110, c.hp);
    }

    @Test void infectionSpawnsParasitesWithHostStatsWithoutReinfection() {
        start(INFECTOR);
        run(174);
        var victims = ordinary().stream().filter(c -> c.infected).toList();
        assertEquals(2, victims.size());
        hit(victims.getFirst(), 1000);
        hit(lane.enemies[0], 3000);
        game.step();
        var children = living().stream().filter(c -> c.is(PARASITE)).toList();
        assertEquals(2, children.size());
        assertEquals(350, children.getFirst().hp);
        assertEquals(300, children.getFirst().type.speed());
        assertEquals(1050, children.getLast().hp);
        assertEquals(375, children.getLast().type.speed());
        assertEquals(1, lane.kills);
    }

    @Test void busReservesPassengersUnloadsAtMergeAndExplodesOnlyOnce() {
        start(BUS);
        var bus = lane.enemies[0];
        assertEquals(7, ordinary().size());
        assertEquals(12, lane.occupiedSlots);
        double distance = bus.distance();
        bus.pushBack(game.tick, 300);
        assertEquals(distance, bus.distance());
        for (int i = 0; i < 25; i++) hit(bus, 1e6);
        assertEquals(5000, bus.hp);
        hit(bus, 400);
        assertEquals(4600, bus.hp);
        game.step();
        assertEquals(5, bus.distance() - distance, .001);
        bus.place(bus.route.get(bus.route.size() - 2).distance() - 1, game.tick);
        game.step();
        assertEquals(12, ordinary().size());
        bus.place(bus.route.getLast().distance() - 1, game.tick);
        game.step();
        assertEquals(99, lane.hp);
        assertEquals(0, lane.mercs.count);
        run(61);
        assertEquals(99, lane.hp);
    }

    @Test void delayedBusReservesItsPassengersAndReleasesThemOnDeath() {
        start(MEDIC, BUS);
        assertEquals(7, ordinary().size());
        assertFalse(living().stream().anyMatch(c -> c.is(BUS)));
        run(174);
        var bus = living().getLast();
        assertTrue(bus.is(BUS));
        assertEquals(5, bus.merc.passengers.size());
        for (int i = 0; i < 26; i++) hit(bus, 1e6);
        game.step();
        assertEquals(12, ordinary().size());
    }

    @Test void bondsCleanseAndPreventSlowsAndStunsButAllowDamageUntilDeathBreaksThem() {
        start(MEDIC, GOMEL);
        run(173);
        for (var c : ordinary()) {
            c.slow(game.tick, 200, 30);
            c.stun(game.tick);
        }
        lane.smokeUntil = game.tick + 200;
        game.step();
        var guard = living().getLast();
        assertTrue(guard.is(GOMEL));
        var protectedUnits = living().stream().filter(c -> c.protectedBy == guard).toList();
        assertEquals(3, protectedUnits.size());
        for (var c : protectedUnits) {
            hit(c, 100);
            assertEquals(c.maxHp() - 100, c.hp);
            assertTrue(c.stunUntil <= game.tick);
            assertTrue(c.freezable(game.tick));
            c.slow(game.tick, 200, 60);
            assertEquals(0, c.slowPercent(game.tick));
        }
        run(121);
        for (var c : protectedUnits) {
            assertEquals(1, c.honeySpeed);
            assertFalse(c.stun(game.tick, 60));
        }
        assertTrue(guard.honeySpeed < 1);
        hit(guard, 5000);
        for (var c : protectedUnits) {
            assertNull(c.protectedBy);
            assertTrue(c.stun(game.tick, 60));
            c.slow(game.tick, 200, 60);
            assertEquals(60, c.slowPercent(game.tick));
        }
    }

    @Test void directorShieldsAtEveryThresholdAndSummonsOnlyCheapContracts() {
        start(ZHUKOV);
        var director = lane.enemies[0];
        var nearby = lane.enemies[1];
        hit(director, 7500);
        assertEquals(600, nearby.barrier);
        assertEquals(0, lane.enemies[2].barrier);
        hit(nearby, 800);
        assertEquals(800, nearby.hp);
        hit(director, 3750);
        assertEquals(300, nearby.barrier);
        run(594);
        assertEquals(2, lane.mercs.count);
        var child = living().getLast().merc;
        assertTrue(child.kind.cost > 0 && child.kind.cost < 150);
    }
}
