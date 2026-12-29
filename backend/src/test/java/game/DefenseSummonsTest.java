package game;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseSummonsTest {
    private final TowerDefense game = new TowerDefense(new DefenseContent(TOWERS, n ->
            new Wave(new Enemy("ANDREY", "Andrey", Element.NONE, n * 100, 1, 1, 60), 1, 60)));
    private final int cell = CELLS.indexOf(new Cell(809, 395));

    private void start(String fly, int players) {
        for (int i = 1; i <= players; i++) game.join(i, "P" + i);
        game.chooseClass(1, fly);
        game.reset(1, true);
    }

    private TowerDefense.Creep summon(String name) {
        game.buyOrb(1, 1, name);
        game.useOrb(1, 1, 0, name);
        var lane = game.lanes[0];
        return lane.enemies[lane.size - 1];
    }

    private void step(int ticks) {
        for (int i = 0; i < ticks; i++) game.step();
    }

    @Test void pricesAdvanceOnlyOnPersonalPurchasesAndSurviveUseDeathAndWaveChanges() {
        start("VOLT", 2);
        var first = game.members.get(1);
        var second = game.members.get(2);
        var boss = summon("WATER");
        game.buyOrb(2, 1, "FROST");
        assertEquals(150, first.gold);
        assertEquals(first.gold, second.gold);
        assertThrows(IllegalArgumentException.class, () -> game.buyOrb(1, 1, "FIRE"));
        assertEquals(150, first.gold);
        assertEquals(1, first.orbPurchases);
        boss.nextBurn = 1;
        boss.burnDamage = boss.hp;
        step(OPENING_TICKS);
        assertTrue(first.unlocked.contains(Element.WATER));
        first.gold = 500;
        assertThrows(IllegalArgumentException.class, () -> game.buyOrb(1, 1, "WATER"));
        game.buyOrb(1, 1, "FROST");
        assertEquals(300, first.gold);
        assertThrows(IllegalArgumentException.class, () -> game.buyOrb(1, 1, "FROST"));
        game.buyOrb(1, 1, "FIRE");
        assertEquals(0, first.gold);
        assertEquals(3, first.orbPurchases);
        assertEquals(1, second.orbPurchases);
        game.surrender(1);
        game.reset(1, true);
        game.buyOrb(1, game.epoch, "FROST");
        assertEquals(150, first.gold);
        assertEquals(0, second.orbPurchases);
    }

    @Test void inventoryGuardsBalanceUsesCurrentPositionAndResets() {
        start("VOLT", 1);
        game.join(2, "Watching");
        var m = game.members.get(1);
        assertThrows(IllegalArgumentException.class, () -> game.buyOrb(2, 1, "FIRE"));
        assertThrows(IllegalArgumentException.class, () -> game.buyOrb(1, 1, "ELECTRIC"));
        assertThrows(IllegalArgumentException.class, () -> game.buyOrb(1, 0, "FIRE"));
        m.gold = 800;
        game.buyOrb(1, 1, "FIRE");
        game.buyOrb(1, 1, "WATER");
        game.buyOrb(1, 1, "FROST");
        assertThrows(IllegalArgumentException.class, () -> game.buyOrb(1, 1, "FIRE"));
        assertEquals(200, m.gold);
        assertThrows(IllegalArgumentException.class, () -> game.useOrb(1, 1, 1, "FIRE"));
        assertThrows(IllegalArgumentException.class, () -> game.useOrb(1, 0, 1, "WATER"));
        assertThrows(IllegalArgumentException.class, () -> game.useOrb(1, 1, 3, "WATER"));
        game.move(1, 1, 1, RIGHT, TOP);
        step(100);
        game.useOrb(1, 1, 1, "WATER");
        assertThrows(IllegalArgumentException.class, () -> game.useOrb(1, 1, 1, "WATER"));
        assertThrows(IllegalArgumentException.class, () -> game.buyOrb(1, 1, "WATER"));
        assertArrayEquals(new Element[]{Element.FIRE, null, Element.FROST, null, null, null, null, null, null, null, null, null}, m.items.slots);
        var frame = game.frame(true);
        assertEquals(1, frame.enemies().size());
        var boss = frame.enemies().getFirst();
        assertEquals(1, boss.route());
        assertEquals(1200, boss.summon().maxHp());
        assertEquals(boss.hp(), boss.summon().maxHp());
        game.surrender(1);
        game.chooseClass(1, "CRYO");
        game.reset(1, true);
        assertEquals(Set.of(Element.FROST), m.unlocked);
        assertArrayEquals(new Element[12], m.items.slots);
        assertTrue(m.summoned.isEmpty());
        assertTrue(game.frame(true).enemies().isEmpty());
    }

    @Test void teammateKillOnlyUnlocksForSummonerAndDoesNotAdvanceWaveOrPayGold() {
        start("VOLT", 2);
        step(OPENING_TICKS);
        var boss = summon("FIRE");
        boss.hp = 1;
        game.build(2, 1, 0, cell, "ELECTRIC_BASIC");
        // Put both wave enemies outside the tower's range.
        for (int i = 0; i < 2; i++) game.lanes[0].enemies[i].travelTenths = 600000;
        game.step();
        assertEquals(0, game.lanes[0].kills);
        assertEquals(2, game.lanes[0].occupiedSlots);
        assertEquals(75, game.members.get(2).gold);
        assertEquals(150, game.members.get(1).gold);
        assertThrows(IllegalArgumentException.class, () -> game.buyOrb(1, 1, "FIRE"));
        game.members.get(1).gold = game.members.get(2).gold = 500;
        assertThrows(IllegalArgumentException.class, () -> game.build(2, 1, 0, 0, "FIRE_BASIC"));
        game.build(1, 1, 0, 0, "FIRE_BASIC");
    }

    @Test void survivingSummonsNeverBlockClearAndNewSummonsUsePreviewHp() {
        start("VOLT", 1);
        var vlad = summon("FIRE");
        step(OPENING_TICKS);
        for (int i : List.of(1, 2)) {
            var c = game.lanes[0].enemies[i];
            c.nextBurn = game.tick + 1;
            c.burnDamage = 200;
        }
        game.step();
        assertEquals(game.tick + BREAK_TICKS, game.spawnAt);
        assertEquals(2, game.lanes[0].kills);
        var timur = summon("WATER");
        assertEquals(2400, timur.hp);
        step(BREAK_TICKS);
        assertEquals(4, game.frame(true).enemies().size());
        assertEquals(1200, vlad.hp);
        assertEquals(2, game.wave);
        assertEquals(0, game.lanes[0].kills);
        assertEquals(Set.of("2"), game.snapshot("ABCDEF").enemyTypes().keySet());
    }

    @Test void brunoDisablesOnlyNearestTowerForExactlyThreeSeconds() {
        start("PYROMANCER", 1);
        var bruno = summon("ELECTRIC");
        // Freeze at the door to keep the nearest two cells and targets stable.
        bruno.stunUntil = 900;
        step(599);
        game.build(1, 1, 0, cell, "FIRE_BASIC");
        game.build(1, 1, 0, cell - 1, "FIRE_BASIC");
        var disabled = game.lanes[0].towers[cell];
        var other = game.lanes[0].towers[cell - 1];
        game.step();
        assertEquals(cell, game.frame(true).enemies().getFirst().laserCell());
        assertEquals(780, disabled.disabledUntil);
        assertEquals(0, other.disabledUntil);
        step(179);
        assertEquals(0, disabled.readyAt);
        game.step();
        assertTrue(disabled.readyAt > game.tick);
        step(420);
        assertTrue(java.util.Arrays.stream(game.lanes[0].towers).anyMatch(t -> t != null && t.disabledUntil == 1380));
    }

    @Test void auraHalvesReloadProgressOnlyWhileInRangeAndDoesNotStack() {
        start("PYROMANCER", 2);
        game.members.get(1).gold = 500;
        var alex = summon("FROST");
        game.buyOrb(2, 1, "FROST");
        game.members.get(2).x = game.members.get(1).x;
        game.useOrb(2, 1, 0, "FROST");
        game.build(1, 1, 0, cell, "FIRE_BASIC");
        step(38);
        assertEquals(1, game.shots.size());
        game.step();
        assertEquals(2, game.shots.size());
        alex.travelTenths = game.lanes[0].enemies[1].travelTenths = 6000;
        double due = game.lanes[0].towers[cell].readyAt;
        step(5);
        assertEquals(due, game.lanes[0].towers[cell].readyAt);
    }

    @Test void shieldAndSurgeKeepOwnClocksAndUseConfiguredGoalDamage() {
        start("VOLT", 1);
        var vlad = summon("FIRE");
        var timur = summon("WATER");
        step(599);
        assertFalse(vlad.invulnerable(game.tick));
        game.step();
        assertFalse(vlad.invulnerable(game.tick));
        vlad.applyDamage(123, game.tick);
        assertTrue(vlad.invulnerable(game.tick));
        vlad.applyDamage(50, game.tick);
        assertEquals(vlad.maxHp() - 123, vlad.hp);
        step(179);
        assertEquals((599 + 360) * 10, timur.travelTenths);
        game.step();
        assertFalse(vlad.invulnerable(game.tick));
        assertEquals(9600, timur.travelTenths);
        timur.travelTenths = 1_000_000;
        step(61);
        assertEquals(GOAL_HP - 5, game.lanes[0].hp);
    }
}
