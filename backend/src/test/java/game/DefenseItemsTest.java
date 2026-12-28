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
        for (int i = 0; i < 10; i++) items.cleared(game.random);
        for (int i = 0; i < 9; i++) {
            assertEquals(Math.min(3, 9 - i), items.offer.size());
            assertEquals(items.offer.size(), EnumSet.copyOf(items.offer).size());
            for (var option : items.offer) assertFalse(seen.contains(option));
            var selected = items.offer.getFirst();
            game.chooseItem(1, 1, selected.name());
            seen.add(selected);
            if (selected == HANDS || selected == ORDER)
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
        game.buyOrb(1, 1, "WATER");
        assertThrows(IllegalArgumentException.class, () -> game.useOrb(1, 1, 3, "WATER"));
        assertEquals(4, player.interestPercent());
        assertThrows(IllegalArgumentException.class, () -> game.moveItem(1, 1, 0, 3, "COIN", ""));
        game.moveItem(1, 1, 0, 3, "COIN", "WATER");
        assertEquals(2, player.interestPercent());
        assertThrows(IllegalArgumentException.class, () -> game.useOrb(1, 1, 0, "WATER"));
        game.moveItem(1, 1, 3, 2, "COIN", "MEDAL");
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
        c.slowUntil = game.tick + 180;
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
        game.moveItem(1, 1, 0, 3, "HONEY", "");
        game.moveItem(1, 1, 3, 0, "HONEY", "");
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
        assertEquals(gold + (int) (gold * .04), player.gold);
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
        game.moveItem(1, 1, 0, 3, "ROD", "");
        var second = game.cast(1, 1, 0);
        assertEquals(0, game.hook(1, second.attempt(), -1, 0).gold());
        game.surrender(1);
        assertEquals(1, game.snapshot("ABCDEF").matchResults().getFirst().catches());
    }
}
