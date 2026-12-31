package game;

import java.util.EnumSet;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static game.DefenseContent.*;
import static game.DefenseItems.Reward.*;
import static game.DefenseMap.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseItemsTest {
    private final DefenseContent content = new DefenseContent(TOWERS, n ->
            new Wave(new Enemy("DIMA", "Dima", Element.NONE, 10000, 60, 1, 60), 1, 60, 1, true));
    private final TowerDefense game = new TowerDefense(content);
    private final TowerDefense.Member player;
    private final TowerDefense.Lane lane;

    DefenseItemsTest() {
        for (int i = 1; i <= 3; i++) game.join(i, "P" + i);
        game.start(1, content, true);
        player = game.members.get(1);
        lane = game.lanes[0];
    }

    private void steps(int count) {
        for (int i = 0; i < count; i++) game.step();
    }

    private void cast(int slot, String item, int team, int cell, int level) {
        game.useItem(1, 1, slot, item, team, cell, level, player.x, player.y);
    }

    private void kill(int team, int slot) {
        game.hit(team, game.lanes[team], slot, 1e9, Element.PHYSICAL, team == 0 ? 1 : 3);
    }

    @Test void bossClearIsPersonalAndLateCompletionDoesNotStealTheNextWave() {
        game.join(4, "Spectator");
        steps(OPENING_TICKS + 1);
        kill(0, 0);
        kill(1, 0);
        assertTrue(player.items.offer.isEmpty());
        kill(0, 1);
        game.step();
        assertEquals(3, player.items.offer.size());
        assertEquals(3, game.members.get(2).items.offer.size());
        assertTrue(game.members.get(3).items.offer.isEmpty());
        steps(BREAK_TICKS);
        assertEquals(2, game.wave);
        kill(1, 0); // Last survivor from wave one after compaction.
        assertEquals(0, game.lanes[1].kills);
        assertEquals(3, game.members.get(3).items.offer.size());
        assertTrue(game.members.get(4).items.offer.isEmpty());
        var firstOffer = player.items.offer;
        kill(0, 0);
        kill(0, 1);
        assertEquals(firstOffer, player.items.offer);
        game.chooseItem(1, 1, firstOffer.getFirst().name());
        assertEquals(3, player.items.offer.size());
        assertFalse(player.items.offer.contains(firstOffer.getFirst()));
        assertThrows(IllegalArgumentException.class, () -> game.chooseItem(1, 1, firstOffer.getFirst().name()));
        game.surrender(1);
        game.reset(1, true);
        assertTrue(player.items.offer.isEmpty());
        assertNull(player.items.slots[0]);
    }

    @Test void rewardsShrinkWithoutRepeatingEvenAfterConsumptionAndWaitForSpace() {
        var items = player.items;
        var seen = EnumSet.noneOf(DefenseItems.Reward.class);
        int total = DefenseItems.Reward.values().length;
        for (int i = 0; i <= total; i++) items.cleared(game.random);
        for (int i = 0; i < total; i++) {
            assertEquals(Math.min(3, total - i), items.offer.size());
            assertEquals(items.offer.size(), EnumSet.copyOf(items.offer).size());
            for (var option : items.offer) assertFalse(seen.contains(option));
            var selected = items.offer.getFirst();
            game.chooseItem(1, 1, selected.name());
            seen.add(selected);
            // Consume every choice, so storage never limits this check.
            items.slots[java.util.Arrays.asList(items.slots).indexOf(selected)] = null;
        }
        assertTrue(items.offer.isEmpty());
        items.cleared(game.random);
        assertTrue(items.offer.isEmpty());

        var full = new DefenseItems.Inventory();
        java.util.Arrays.fill(full.slots, COIN);
        full.cleared(game.random);
        var choice = full.offer.getFirst();
        assertThrows(IllegalArgumentException.class, () -> full.choose(choice.name(), game.random));
        full.slots[11] = null;
        full.choose(choice.name(), game.random);
        assertEquals(choice, full.slots[11]);
    }

    @Test void backpackHasNoPassivesOrOrbUseAndBothSwappedItemsWaitForSpawn() {
        player.items.slots[0] = COIN;
        player.items.slots[1] = ROD;
        player.items.slots[2] = MEDAL;
        player.items.slots[3] = HONEY;
        player.items.slots[4] = STELE;
        player.items.slots[5] = INJECTION;
        game.buyOrb(1, 1, "WATER");
        assertThrows(IllegalArgumentException.class, () -> game.useOrb(1, 1, 6, "WATER"));
        assertEquals(4, player.interestPercent());
        assertThrows(IllegalArgumentException.class, () -> game.moveItem(1, 1, 0, 6, "COIN", ""));
        game.moveItem(1, 1, 0, 6, "COIN", "WATER");
        assertEquals(2, player.interestPercent());
        assertThrows(IllegalArgumentException.class, () -> game.useOrb(1, 1, 0, "WATER"));
        game.moveItem(1, 1, 6, 2, "COIN", "MEDAL");
        steps(OPENING_TICKS - 1);
        assertEquals(2, player.interestPercent());
        game.step();
        assertEquals(4, player.interestPercent());
        game.useOrb(1, 1, 0, "WATER", WIDTH, 0);
        assertEquals(1, lane.bosses.getFirst().routeIndex);
        assertNull(player.items.slots[0]);
    }

    @Test void honeyAndTorpedoUseActualImpactPositionsAndMultiplicativeModifiers() {
        steps(OPENING_TICKS + 1);
        var c = lane.enemies[0];
        player.items.slots[0] = HONEY;
        player.items.slots[1] = TORPEDO;
        assertThrows(IllegalArgumentException.class, () -> game.useItem(1, 1, 0, "HONEY", 0, -1, 0, Double.NaN, 0));
        assertThrows(IllegalArgumentException.class, () -> cast(0, "HONEY", 1, -1, 0));
        player.x = player.targetX = c.x;
        player.y = player.targetY = c.y;
        cast(0, "HONEY", 0, -1, 0);
        c.slow(game.tick, 180, 30);
        double before = c.y;
        game.step();
        assertEquals(.28, c.y - before, 1e-8);
        c.acidUntil = c.frozenUntil = game.tick + 100;
        c.corrosion = 6;
        game.hit(0, lane, 0, 100, Element.FIRE, 1);
        assertEquals(10000 - 100 * 1.25 * 2 * 1.3, c.hp, 1e-6);
        game.useItem(1, 1, 1, "TORPEDO", 0, -1, 0, player.x + 200, player.y);
        assertThrows(IllegalArgumentException.class, () -> cast(1, "TORPEDO", 0, -1, 0));
        double hp = c.hp;
        steps(9);
        assertEquals(hp, c.hp);
        game.step();
        assertEquals(hp - 1500 * 1.25 * 2 * 1.3, c.hp, 1e-6);
        assertEquals(10000, lane.enemies[1].hp);
        game.moveItem(1, 1, 0, 6, "HONEY", "");
        game.moveItem(1, 1, 6, 0, "HONEY", "");
        steps(600);
        assertTrue(lane.casts.isEmpty());
        assertEquals(1, c.honeySpeed);
        int ready = player.items.cooldowns.get(HONEY);
        steps(ready - game.tick - 1);
        assertTrue(player.items.locked.isEmpty());
        assertThrows(IllegalArgumentException.class, () -> cast(0, "HONEY", 0, -1, 0));
        game.step();
        cast(0, "HONEY", 0, -1, 0);
    }

    @Test void handsDoubleOnlyTheTargetAndGiveNoGoldForExtrasEvenWithAlchemy() {
        player.items.slots[0] = HANDS;
        assertThrows(IllegalArgumentException.class, () -> cast(0, "HANDS", 0, -1, 0));
        assertThrows(IllegalArgumentException.class, () -> cast(0, "HANDS", 2, -1, 0));
        cast(0, "HANDS", 1, -1, 0);
        assertNull(player.items.slots[0]);
        steps(OPENING_TICKS + 1);
        var other = game.lanes[1];
        assertEquals(2, lane.size);
        assertEquals(4, other.size);
        assertEquals(4, game.snapshot("ABCDEF").areas().get(1).waveSize());
        var defender = game.members.get(3);
        kill(1, 0);
        kill(1, 1);
        assertTrue(defender.items.offer.isEmpty());
        int gold = defender.gold;
        for (int i = 2; i < 4; i++) {
            assertEquals(i - 2, other.enemies[i].routeIndex);
            DefenseAlchemy.mark(other.enemies[i], game.tick, 3, 4);
            DefenseAlchemy.extract(game, other.enemies[i], 3, 1);
            kill(1, i);
        }
        assertEquals(gold, defender.gold);
        assertEquals(3, defender.items.offer.size());
        steps(1 + BREAK_TICKS);
        assertEquals(2, other.size);
    }

    @Test void ownerOnlyMedalCapsAtTenAndCombinesWithCoin() {
        player.gold = 500000;
        player.items.slots[0] = MEDAL;
        player.items.slots[1] = COIN;
        for (int i = 0; i <= 11; i++) {
            int id = i == 0 ? 2 : 1;
            game.build(id, 1, 0, i, "ELECTRIC_BASIC");
            for (int level = 1; level < 4; level++) game.upgrade(id, 1, 0, i, level);
            lane.towers[i].disabledUntil = 1000; // Isolate interest from kill bounties.
            assertEquals(900 - 30 * Math.min(i, 10), player.interval(900));
        }
        int gold = player.gold;
        steps(599);
        assertEquals(gold, player.gold);
        game.step();
        assertTrue(gold > 200_000);
        assertEquals(gold + 5_000 + (int) ((gold - 200_000) * .008), player.gold);
        game.sell(1, 1, 0, 1, 4);
        game.sell(1, 1, 0, 2, 4);
        assertEquals(630, player.interval(900));
    }

    @Test void discountAndFreeLevelOnlyRefundActualSpendingAndFreezePausesIncome() {
        player.items.slots[0] = DEPOSITS;
        player.items.slots[1] = ORDER;
        player.items.slots[2] = COIN;
        steps(901);
        assertEquals(100000, player.gold);
        assertEquals(0, player.interest());
        game.build(1, 1, 0, 0, "ELECTRIC_BASIC");
        game.upgrade(1, 1, 0, 0, 1);
        assertEquals(100000 - 149 - 595, player.gold);
        cast(1, "ORDER", 0, 0, 2);
        assertNull(player.items.slots[1]);
        assertEquals(3, lane.towers[0].level);
        assertEquals(744, lane.towers[0].invested);
        game.upgrade(1, 1, 0, 0, 3);
        player.items.slots[1] = ORDER;
        assertThrows(IllegalArgumentException.class, () -> cast(1, "ORDER", 0, 0, 4));
        assertEquals(ORDER, player.items.slots[1]);
        game.moveItem(1, 1, 0, 9, "DEPOSITS", "");
        assertEquals(4, player.interestPercent());
        assertEquals(game.tick, player.interestStart);
    }

    @Test void injectionRejectsMintAndTeammateAndCarriesFractionalReloadProgress() {
        player.items.slots[0] = INJECTION;
        player.unlocked.addAll(EnumSet.allOf(Element.class));
        game.build(1, 1, 0, 0, "MINT");
        game.build(2, 1, 0, 1, "ELECTRIC_BASIC");
        game.build(1, 1, 0, 2, "FIRE_BASIC");
        assertThrows(IllegalArgumentException.class, () -> cast(0, "INJECTION", 0, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> cast(0, "INJECTION", 0, 1, 1));
        var turret = lane.towers[2];
        turret.readyAt = 18.75;
        cast(0, "INJECTION", 0, 2, 1);
        assertEquals(4, turret.damagePower());
        steps(5);
        assertTrue(turret.readyAt <= game.tick);
        turret.reload(game.tick);
        assertEquals(22.5, turret.readyAt, 1e-6);
        steps(895);
        assertEquals(1, turret.damagePower());
        assertThrows(IllegalArgumentException.class, () -> cast(0, "INJECTION", 0, 2, 1));
    }

    @Test void rodCanRescueAMissOnlyOnce() {
        player.items.slots[0] = ROD;
        steps(OPENING_TICKS);
        var offer = game.cast(1, 1, 0);
        game.random = new Random() {
            @Override public int nextInt(int bound) { return 49; }
        };
        assertEquals(20, game.hook(1, offer.attempt(), -1, 0).gold());
        assertThrows(IllegalArgumentException.class, () -> game.hook(1, offer.attempt(), -1, 0));
        game.moveItem(1, 1, 0, 6, "ROD", "");
        var second = game.cast(1, 1, 0);
        assertEquals(0, game.hook(1, second.attempt(), -1, 0).gold());
        game.surrender(1);
        assertEquals(1, game.snapshot("ABCDEF").matchResults().getFirst().catches());
    }

    private void equip(DefenseItems.Reward... rewards) {
        for (int i = 0; i < rewards.length; i++) player.items.slots[i] = rewards[i];
    }

    private void place(double x, double y) { game.useItem(1, 1, 0, "STELE", 0, -1, -1, x, y); }

    private static Random always(int value) {
        return new Random() {
            @Override public int nextInt(int bound) { return Math.min(value, bound - 1); }
        };
    }

    @Test void booleanLogicSettlesEachShotAtZeroOrFourTimesDamage() {
        equip(LOGIC);
        player.unlocked.add(Element.FIRE);
        steps(OPENING_TICKS + 1);
        var c = lane.enemies[0];
        int cell = 0;
        while (Math.hypot(CELLS.get(cell).x() - c.x, CELLS.get(cell).y() - c.y) > 300) cell++;
        game.build(1, 1, 0, cell, "FIRE_BASIC");
        game.build(2, 1, 0, cell == 0 ? 1 : 0, "ELECTRIC_BASIC");
        lane.towers[cell == 0 ? 1 : 0].disabledUntil = 100000;
        int other = cell == 0 ? 1 : 0;
        assertThrows(IllegalArgumentException.class, () -> cast(0, "LOGIC", 0, other, 1));
        cast(0, "LOGIC", 0, cell, 1);
        int used = game.tick;
        game.random = always(99);
        game.step();
        assertEquals(10000, c.hp);
        assertEquals(0, game.shots.getLast().logic());
        game.random = always(0);
        while (c.hp == 10000) game.step();
        assertEquals(10000 - 4 * 10, c.hp, 1e-6);
        assertEquals(4, game.shots.getLast().logic());
        while (game.tick < used + 900) game.step();
        assertEquals(1, lane.towers[cell].damagePower());
        int target = cell;
        assertThrows(IllegalArgumentException.class, () -> cast(0, "LOGIC", 0, target, 1));
        steps(300);
        cast(0, "LOGIC", 0, cell, 1);
    }

    @Test void keycloakBlocksExitDamageForFourSeconds() {
        equip(KEYCLOAK);
        steps(OPENING_TICKS + 1);
        for (int i = 0; i < 2; i++) lane.enemies[i].travelTenths = 1e9;
        cast(0, "KEYCLOAK", 0, -1, -1);
        steps(240);
        assertEquals(GOAL_HP, lane.hp);
        steps(60);
        assertEquals(GOAL_HP - 2, lane.hp);
        assertThrows(IllegalArgumentException.class, () -> cast(0, "KEYCLOAK", 0, -1, -1));
    }

    @Test void steleHoldsItsRouteUntilDestroyed() {
        equip(STELE);
        var route = ROUTES.getFirst();
        double x = route.getFirst().x(), y = route.getFirst().y();
        assertThrows(IllegalArgumentException.class, () -> place(CELLS.getFirst().x(), CELLS.getFirst().y() - 5000));
        assertThrows(IllegalArgumentException.class, () -> place(x, y));
        assertThrows(IllegalArgumentException.class, () -> place(WIDTH / 2.0, TOP));
        steps(OPENING_TICKS + 1);
        var c = lane.enemies[0];
        c.travelTenths = 3000;
        game.step();
        assertThrows(IllegalArgumentException.class, () -> place(c.x, c.y));
        place(x + 60, y + 500);
        assertEquals(x, lane.walls.getFirst().x, 1e-6);
        assertTrue(Double.isNaN(lane.walls.getFirst().at[1]));
        while (c.wall == null) game.step();
        assertEquals(430, c.distance(), 1e-6);
        double held = c.y;
        steps(59);
        assertEquals(10, lane.walls.getFirst().hp);
        game.step();
        assertEquals(9, lane.walls.getFirst().hp);
        assertTrue(game.frame(true).enemies().getFirst().atGoal());
        assertEquals(9, game.snapshot("ABCDEF").areas().getFirst().walls().getFirst().hp());
        assertNull(lane.enemies[1].wall);
        c.scare(game.tick, 60);
        steps(60);
        assertEquals(held - 60, c.y, 1e-6);
        while (!lane.walls.isEmpty()) game.step();
        steps(120);
        assertTrue(c.y > held);
        assertEquals(GOAL_HP, lane.hp);
    }

    @Test void steleLimitCountsOnlyTheOwnersIntactWalls() {
        equip(STELE);
        var ally = game.members.get(2);
        ally.items.slots[0] = STELE;
        for (int distance : new int[]{200, 500, 800}) {
            var left = along(ROUTES.getFirst(), distance);
            var right = along(ROUTES.getLast(), distance);
            place(left.x(), left.y());
            game.useItem(2, 1, 0, "STELE", 0, -1, -1, right.x(), right.y());
            player.items.cooldowns.clear();
            ally.items.cooldowns.clear();
        }
        var snapshot = game.snapshot("ABCDEF");
        assertEquals(3, snapshot.rules().steleLimit());
        var walls = snapshot.areas().getFirst().walls();
        assertEquals(3, walls.stream().filter(w -> w.owner() == 1).count());
        assertEquals(3, walls.stream().filter(w -> w.owner() == 2).count());

        var free = along(ROUTES.getFirst(), 1200);
        assertThrows(IllegalArgumentException.class, () -> place(free.x(), free.y()));
        assertFalse(player.items.cooldowns.containsKey(STELE));
        var wall = lane.walls.getFirst();
        lane.strike(wall, wall.hp - 1);
        assertThrows(IllegalArgumentException.class, () -> place(free.x(), free.y()));
        lane.strike(wall, 1);
        assertThrows(IllegalArgumentException.class, () ->
                game.useItem(2, 1, 0, "STELE", 0, -1, -1, free.x(), free.y()));
        place(free.x(), free.y());
        assertEquals(6, lane.walls.size());
        assertTrue(player.items.cooldowns.containsKey(STELE));
    }

    @Test void centralSteleBlocksBothRoutesAndNeedsSpace() {
        equip(STELE);
        place(WIDTH / 2.0, HEIGHT / 2.0);
        var wall = lane.walls.getFirst();
        assertEquals(wall.at[0], wall.at[1], 5);
        assertEquals(WIDTH / 2.0, wall.x, 3);
        player.items.cooldowns.clear();
        assertThrows(IllegalArgumentException.class, () -> place(WIDTH / 2.0, HEIGHT / 2.0 + 200));
        place(WIDTH / 2.0, HEIGHT / 2.0 + 260);
        assertEquals(2, lane.walls.size());
    }

    @Test void roadmapAppliesOncePerTeamAndBoostsBothSharesRegardlessOfFinisher() {
        equip(COIN);
        player.items.offer = java.util.List.of(ROADMAP);
        game.chooseItem(1, 1, "ROADMAP");
        assertEquals(ROADMAP, player.items.slots[6]);
        assertEquals(GOAL_HP, lane.hp);
        assertThrows(IllegalArgumentException.class, () -> game.useItem(1, 1, 6, "ROADMAP", 0, -1, -1, 0, 0));
        game.moveItem(1, 1, 6, 7, "ROADMAP", "");
        assertEquals(GOAL_HP, lane.hp);
        game.moveItem(1, 1, 7, 0, "ROADMAP", "COIN");
        assertEquals(5, lane.hp);
        assertEquals(COIN, player.items.slots[7]);
        assertThrows(IllegalArgumentException.class, () -> game.moveItem(1, 1, 0, 5, "ROADMAP", ""));
        assertThrows(IllegalArgumentException.class, () -> game.moveItem(1, 1, 7, 0, "COIN", "ROADMAP"));
        var ally = game.members.get(2);
        ally.items.slots[6] = ROADMAP;
        ally.items.slots[0] = COIN;
        lane.hp = 8;
        assertThrows(IllegalArgumentException.class, () -> game.moveItem(2, 1, 6, 1, "ROADMAP", ""));
        assertThrows(IllegalArgumentException.class, () -> game.moveItem(2, 1, 0, 6, "COIN", "ROADMAP"));
        assertEquals(8, lane.hp);
        assertEquals(ROADMAP, ally.items.slots[6]);
        assertTrue(ally.items.equipped(COIN));
        steps(OPENING_TICKS + 1);
        assertEquals(2, game.hit(0, lane, 0, 1e9, Element.PHYSICAL, 1));
        game.leave(1);
        assertEquals(2, game.hit(0, lane, 1, 1e9, Element.PHYSICAL, 2));
        assertEquals(4, player.goldEarned);
        assertEquals(4, ally.goldEarned);
        var solo = game.members.get(3);
        solo.items.slots[6] = ROADMAP;
        game.moveItem(3, 1, 6, 0, "ROADMAP", "");
        assertEquals(4, game.hit(1, game.lanes[1], 0, 1e9, Element.PHYSICAL, 3));
        assertEquals(4, solo.goldEarned);
    }

    @Test void exchangeReplacesItselfWithAnUnclaimedRewardInTheBackpack() {
        equip(COIN, EXCHANGE);
        player.items.cleared(game.random);
        for (int i = 0; i < 40; i++) {
            player.items.slots[1] = EXCHANGE;
            java.util.Arrays.fill(player.items.slots, 6, 24, null);
            var before = player.items.offer;
            try {
                cast(1, "EXCHANGE", 0, -1, -1);
            } catch (IllegalArgumentException exhausted) {
                assertEquals(17, i);
                assertEquals(EXCHANGE, player.items.slots[1]);
                return;
            }
            var prize = player.items.slots[6];
            assertNull(player.items.slots[1]);
            assertNotEquals(EXCHANGE, prize);
            assertEquals(prize, player.items.spin.item());
            assertEquals(game.tick + 180, player.items.spin.until());
            assertFalse(player.items.offer.contains(prize));
            if (!before.contains(prize)) assertEquals(before, player.items.offer);
        }
        fail();
    }

    @Test void exchangeUsesItsOwnSlotWhenTheBackpackIsFullAndNeverForcesTheRoadmap() {
        for (int seed = 0; seed < 60; seed++) {
            var items = new DefenseItems.Inventory();
            java.util.Arrays.fill(items.slots, COIN);
            items.slots[2] = EXCHANGE;
            items.exchange(2, 0, 60, new Random(seed));
            assertNotNull(items.slots[2]);
            assertNotEquals(ROADMAP, items.slots[2]);
        }
    }

    @Test void platingRepairsOnlyWhileEquippedUpToFullHealth() {
        equip(PLATING);
        lane.hp = 98;
        steps(599);
        assertEquals(98, lane.hp);
        game.step();
        assertEquals(99, lane.hp);
        game.moveItem(1, 1, 0, 6, "PLATING", "");
        for (var c : lane.enemies) if (c != null) c.stunUntil = 100000;
        steps(600);
        assertEquals(99, lane.hp);
        equip(PLATING);
        player.items.slots[6] = null;
        player.items.locked.clear();
        lane.hp = GOAL_HP;
        steps(600);
        assertEquals(GOAL_HP, lane.hp);
    }

    @Test void roadmapCapsPendingAndLaterPlatingRepairsForBothTeammates() {
        equip(PLATING);
        int interval = player.settings.platingInterval() * 60;
        steps(interval - 1);
        player.items.slots[6] = ROADMAP;
        game.moveItem(1, 1, 6, 1, "ROADMAP", "");
        game.step(); // The first repair was already due when the roadmap took effect.
        assertEquals(5, lane.hp);

        var ally = game.members.get(2);
        ally.items.offer = java.util.List.of(PLATING);
        game.chooseItem(2, 1, "PLATING");
        lane.hp = 2;
        steps(interval);
        assertEquals(4, lane.hp);
        steps(interval);
        assertEquals(5, lane.hp);
        game.leave(1);
        steps(interval);
        assertEquals(5, lane.hp);
    }

    @Test void cigarSlowsTheWholeOwnMapForTenSeconds() {
        equip(CIGAR);
        steps(OPENING_TICKS + 1);
        var c = lane.enemies[0];
        var foreign = game.lanes[1].enemies[0];
        cast(0, "CIGAR", 0, -1, -1);
        double before = c.distance(), other = foreign.distance();
        steps(600);
        assertEquals(before + 420, c.distance(), 1e-6);
        assertEquals(other + 600, foreign.distance(), 1e-6);
        game.step();
        assertEquals(before + 421, c.distance(), 1e-6);
    }

    @Test void wrenchMovesTheSameTowerWithItsUpgradesAndChecksPlacement() {
        equip(WRENCH);
        player.unlocked.addAll(EnumSet.allOf(Element.class));
        game.build(1, 1, 0, 0, "MINT");
        game.upgrade(1, 1, 0, 0, 1);
        game.build(2, 1, 0, 1, "ELECTRIC_BASIC");
        var mint = lane.towers[0];
        mint.metal = 7;
        int gold = player.gold;
        assertThrows(IllegalArgumentException.class, () -> game.useItem(1, 1, 0, "WRENCH", 0, 0, 2, 1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> game.useItem(1, 1, 0, "WRENCH", 0, 1, 1, 5, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> cast(0, "WRENCH", 0, 0, 2));
        game.useItem(1, 1, 0, "WRENCH", 0, 0, 2, 5, 0, 0);
        assertNull(lane.towers[0]);
        assertSame(mint, lane.towers[5]);
        assertEquals(2, mint.level);
        assertEquals(7, mint.metal);
        assertTrue(lane.mints.get(5) && !lane.mints.get(0));
        assertEquals(gold, player.gold);
        player.items.cooldowns.clear();
        int far = CELLS.size() - 1;
        game.build(1, 1, 0, 2, "THERMAL");
        game.build(1, 1, 0, far, "THERMAL");
        assertThrows(IllegalArgumentException.class, () -> game.useItem(1, 1, 0, "WRENCH", 0, far, 1, 3, 0, 0));
        assertNotNull(lane.towers[far]);
        assertTrue(player.items.cooldowns.isEmpty());
        // Its own old cell never blocks a short move.
        game.useItem(1, 1, 0, "WRENCH", 0, far, 1, far - 1, 0, 0);
        assertNotNull(lane.towers[far - 1]);
    }

    @Test void geyserbeamTurnsCoveredEnemiesBackAndRespectsImmunity() {
        equip(GEYSERBEAM);
        steps(OPENING_TICKS + 1 + 400);
        var c = lane.enemies[0];
        double before = c.distance(), other = lane.enemies[1].distance();
        game.useItem(1, 1, 0, "GEYSERBEAM", 0, -1, -1, c.x, c.y);
        game.step();
        assertTrue(game.frame(true).enemies().getFirst().scared());
        steps(300);
        assertEquals(before + 1 - 300, c.distance(), 1e-6);
        assertEquals(other + 301, lane.enemies[1].distance(), 1e-6);
        game.step();
        assertEquals(before + 2 - 300, c.distance(), 1e-6);
        c.scare(game.tick, 300);
        steps(300);
        assertEquals(0, c.distance());
        // Fear interrupts an attack on the exit.
        c.travelTenths = 1e9;
        steps(2);
        assertTrue(c.attackAt > 0);
        c.scare(game.tick, 60);
        steps(60);
        assertEquals(0, c.attackAt);
        assertEquals(GOAL_HP, lane.hp);
        c.applyDamage(c.hp * .6, game.tick, null);
        assertTrue(c.controlImmune(game.tick));
        double boosted = c.distance();
        c.scare(game.tick, 60);
        game.step();
        assertTrue(c.distance() > boosted);
    }

    @Test void olderSavesReceiveNewItemDefaults(@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception {
        var file = directory.resolve("game.sqlite");
        new AuthDatabase(file).close();
        try (var c = java.sql.DriverManager.getConnection("jdbc:sqlite:" + file); var s = c.createStatement()) {
            s.executeUpdate("""
                    UPDATE defense_balance SET settings=json_set(settings, '$.items', json('{"honeyCooldown":30,
                    "honeyDuration":10,"honeyRadius":123,"honeySpeed":1400,"honeySlow":60,"honeyVulnerability":25,
                    "coinMultiplier":2,"medalSeconds":0.5,"medalCap":5.0,"rodChance":50,"torpedoCooldown":30,
                    "torpedoRadius":320,"torpedoSpeed":1200,"torpedoDamage":15,"injectionCooldown":45,
                    "injectionDuration":15,"injectionMultiplier":4,"discount":15}'))""");
        }
        var database = new AuthDatabase(file);
        var items = database.initialDefenseSettings.balance().items();
        database.close();
        assertEquals(123, items.honeyRadius());
        assertEquals(4, items.logicMultiplier());
        assertEquals(360, items.geyserbeamRadius());
    }
}
