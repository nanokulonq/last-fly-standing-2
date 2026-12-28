package game;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseTripleTest {
    private static final int CELL = CELLS.indexOf(new Cell(809, 395));
    private static final double HP = 1_000_000;
    private final DefenseContent content = new DefenseContent(TOWERS, n ->
            new Wave(new Enemy("DIMA", "Test", Element.NONE, HP, 1, 1, 60), 10, 1));
    private final TowerDefense game = new TowerDefense(content);

    private void steps(int count) {
        for (int i = 0; i < count; i++) game.step();
    }

    private TowerDefense.Creep[] start(Triple type) {
        game.join(1, "Host");
        game.start(1, content, true);
        game.members.get(1).unlocked.addAll(type.required);
        game.build(1, 1, 0, CELL, type.name());
        game.target(1, 1, 0, CELL, "FIRST");
        steps(OPENING_TICKS + 1);
        return game.lanes[0].enemies;
    }

    @ParameterizedTest @EnumSource(Triple.class)
    void requiresEveryElementAndChargesFourTiers(Triple type) {
        game.join(1, "Host");
        game.start(1, content, true);
        var player = game.members.get(1);
        player.gold = 120000;
        for (Element missing : type.required) {
            player.unlocked.addAll(type.required);
            player.unlocked.remove(missing);
            assertThrows(IllegalArgumentException.class, () -> game.build(1, 1, 0, CELL, type.name()));
        }
        player.unlocked.addAll(type.required);
        game.build(1, 1, 0, CELL, type.name());
        player.unlocked.remove(type.damage);
        assertThrows(IllegalArgumentException.class, () -> game.upgrade(1, 1, 0, CELL, 1));
        player.unlocked.add(type.damage);
        int[] gold = {117000, 108000, 81000, 0};
        for (int i = 0; i < 4; i++) {
            if (i > 0) game.upgrade(1, 1, 0, CELL, i);
            assertEquals(gold[i], player.gold);
            assertEquals(content.balance().tower(type, i), game.lanes[0].towers[CELL].type);
        }
    }

    @Test void cascadeNeedsLiveEffectsAndRestartsAfterTheExplosion() {
        var c = start(Triple.INSTABILITY);
        assertTrue(c[0].slowUntil > game.tick);
        assertEquals(0, c[0].nextBurn);
        steps(30);
        assertEquals(game.tick + 60, c[0].nextBurn);
        steps(30);
        assertEquals(HP - 3 * 360 - 900, c[0].hp);
        assertEquals(HP - 900, c[2].hp);
        assertEquals(HP, c[1].hp);
        assertEquals(game.tick + 60, c[2].stunUntil);
        assertEquals(List.of(1, 2, 3), game.shots.stream().map(TowerDefense.Shot::stage).toList());
        steps(60);
        c[0].slowUntil = game.tick;
        steps(30);
        assertEquals(1, game.shots.getLast().stage());
        assertEquals(HP - 900, c[2].hp);
    }

    @Test void movingCycloneSlowsAndAccumulatesStrikesUpToItsLimitAfterSale() {
        var c = start(Triple.CYCLONE);
        game.sell(1, 1, 0, CELL, 1);
        var zone = game.frame(false).zones().getFirst();
        steps(10);
        assertTrue(c[0].slowUntil > game.tick);
        assertEquals(0, c[1].slowUntil);
        assertEquals(1, game.shots.size());
        steps(60);
        var next = game.frame(false).zones().getFirst();
        assertEquals(zone.id(), next.id());
        assertEquals(zone.y() + 85 * 70 / 60.0, next.y(), .001);
        assertEquals(6, game.shots.stream().filter(s -> !s.links().isEmpty()).count());
        assertTrue(game.frame(false).zones().isEmpty());
        steps(110);
        assertTrue(game.frame(true).zones().isEmpty());
    }

    @Test void electricBurnBreaksShellOnceAndShardsCanChainThroughDeaths() {
        var c = start(Triple.GEYSER);
        game.sell(1, 1, 0, CELL, 1);
        steps(5);
        var lane = game.lanes[0];
        game.secondaryHit(0, lane, 0, 100, Element.WATER, 1, 0, 0);
        assertTrue(game.frame(true).enemies().getFirst().obsidian());
        c[2].shell = c[0].shell;
        c[2].hp = 100;
        game.burn(c[0], 10, 1, Element.ELECTRIC);
        steps(60);
        assertNull(c[2]);
        assertFalse(game.frame(true).enemies().getFirst().obsidian());
        assertEquals(HP - 2100, c[4].hp);
        assertEquals(HP, c[1].hp);
        steps(60);
        assertEquals(2, game.shots.stream().filter(s -> s.shardRadius() != null).count());
    }

    @Test void lethalElectricShotAndSecondaryArcsBreakEachShellOnlyOnce() {
        var c = start(Triple.GEYSER);
        game.sell(1, 1, 0, CELL, 1);
        steps(5);
        c[0].hp = 1;
        c[2].shell = c[0].shell;
        game.build(1, 1, 0, CELL, "ELECTRIC_BASIC");
        game.step();
        assertNull(c[0]);
        assertEquals(2, game.shots.stream().filter(s -> s.shardRadius() != null).count());
        assertEquals(HP - 15 - 1050, c[2].hp);
    }

    @Test void cloudCountsOnlyLocalDeathsFromAnySourceAndCapsBothBonuses() {
        var c = start(Triple.ION);
        game.sell(1, 1, 0, CELL, 1);
        var zone = game.frame(false).zones().getFirst();
        steps(10);
        var lane = game.lanes[0];
        game.secondaryHit(0, lane, 1, HP, Element.FIRE, 1, 0, 0);
        assertTrue(game.frame(false).zones().isEmpty());
        game.secondaryHit(0, lane, 0, HP, Element.FIRE, 1, 0, 0);
        var extended = game.frame(false).zones().getFirst();
        assertEquals(1, extended.stacks());
        assertEquals(zone.until() + 30, extended.until());
        for (int i = 2; i <= 14; i += 2) c[i].hp = 1;
        steps(20);
        assertEquals(HP - 225, c[16].hp);
        var capped = game.frame(true).zones().getFirst();
        assertEquals(6, capped.stacks());
        assertEquals(zone.until() + 180, capped.until());
        steps(30);
        assertEquals(HP - 225 - 450, c[16].hp);
        steps(300);
        assertTrue(game.frame(true).zones().isEmpty());
    }
}
