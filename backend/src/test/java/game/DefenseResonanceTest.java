package game;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseResonanceTest {
    private static final int CELL = CELLS.indexOf(new Cell(809, 395));
    private static final double HP = 10_000_000;
    private final DefenseContent content = new DefenseContent(TOWERS, n -> new Wave(
            new Enemy("DIMA", "Test", Element.ELECTRIC, HP, 1, 1, 60), 6, 1));
    private final TowerDefense game = new TowerDefense(content);
    private TowerDefense.Lane lane;

    @BeforeEach void start() {
        game.join(1, "Host");
        game.join(2, "Ally");
        game.start(1, content, true);
        game.members.values().forEach(m -> {
            m.gold = 225000;
            m.unlocked.addAll(Element.STRONG_AGAINST.keySet());
        });
        lane = game.lanes[0];
    }

    private void steps(int count) {
        for (int i = 0; i < count; i++) game.step();
    }

    private TowerDefense.Turret synth(int cell) {
        game.build(1, 1, 0, cell, "SYNTHESIZER");
        return lane.towers[cell];
    }

    @Test void allFourUnlocksArePersonalAndUpgradeDoesNotRestartTheClock() {
        var host = game.members.get(1);
        for (var missing : Element.STRONG_AGAINST.keySet()) {
            host.unlocked.remove(missing);
            assertThrows(IllegalArgumentException.class, () -> synth(CELL));
            host.unlocked.add(missing);
        }
        var tower = synth(CELL);
        assertEquals(210000, host.gold);
        steps(299);
        assertEquals(Element.FROST, tower.phase);
        host.unlocked.remove(Element.WATER);
        assertThrows(IllegalArgumentException.class, () -> game.upgrade(1, 1, 0, CELL, 1));
        host.unlocked.add(Element.WATER);
        for (int level = 1; level <= 3; level++) {
            game.upgrade(1, 1, 0, CELL, level);
            assertEquals(25 * (level + 1), content.balance().synthesizer().get(level).bonusPercent());
            assertEquals(new int[]{180000, 120000, 0}[level - 1], host.gold);
        }
        game.step();
        var built = game.snapshot("ABCDEF").areas().getFirst().towers().getFirst();
        assertEquals(Element.ELECTRIC, built.phase());
        assertEquals(600, built.phaseUntil());
        assertEquals(180000, built.refund());
        steps(900);
        assertEquals(Element.FROST, tower.phase);
    }

    @Test void phaseSkillsUseTheirOwnDamageElementAndHitOnlyEligibleEnemies() {
        steps(310);
        var tower = synth(CELL);
        var enemies = lane.enemies;
        for (int i = 0; i < lane.size; i++) {
            enemies[i].attackAt = game.tick + 2000;
            enemies[i].x = CELLS.get(CELL).x() + i * 100;
            enemies[i].y = CELLS.get(CELL).y();
        }
        game.step();
        assertEquals(HP - 7200, enemies[0].hp);
        assertEquals(game.tick + 180, enemies[2].slowUntil);
        assertEquals(0, enemies[3].slowUntil);
        tower.readyAt = game.tick + 299;
        steps(299);
        var bolt = game.shots.getLast();
        assertEquals(Element.ELECTRIC, bolt.phase());
        assertEquals(List.of(1, 2, 3, 4), bolt.links().stream().map(TowerDefense.Link::target).toList());
        assertEquals(HP - 3600, enemies[4].hp);
        assertEquals(game.tick + STUN_TICKS, enemies[4].stunUntil);
        assertEquals(0, enemies[5].stunUntil);
        tower.readyAt = game.tick + 300;
        steps(300);
        assertEquals(Element.WATER, game.shots.getLast().phase());
        assertEquals(HP - 7200 - 3600 - 4400, enemies[0].hp);
        assertEquals(HP - 3600 - 2600, enemies[2].hp);
        assertEquals(HP - 3600, enemies[3].hp);
        tower.readyAt = game.tick + 300;
        steps(300);
        assertEquals(Element.FIRE, game.shots.getLast().phase());
        assertEquals(1900, enemies[2].burnDamage);
        assertEquals(0, enemies[3].nextBurn);
        game.sell(1, 1, 0, CELL, 1);
        steps(60);
        assertEquals(HP - 3600 - 2600 - 1900, enemies[2].hp);
    }

    @Test void strongestMatchingAuraAppliesAcrossOwnersButNeverToSynthesizersOrReloadSpeed() {
        var first = synth(CELL);
        int adjacent = CELLS.indexOf(new Cell(809, 498));
        var second = synth(adjacent);
        game.build(2, 1, 0, CELL - 1, "FROST_BASIC");
        game.build(2, 1, 0, CELL + 1, "PLASMA");
        game.build(2, 1, 0, CELLS.size() - 1, "FROST_BASIC");
        var frost = lane.towers[CELL - 1];
        var plasma = lane.towers[CELL + 1];
        assertEquals(1.25, frost.damagePower());
        game.upgrade(1, 1, 0, adjacent, 1);
        assertEquals(1.5, frost.damagePower());
        assertEquals(1, first.damagePower());
        assertEquals(1, second.damagePower());
        assertEquals(1, plasma.damagePower());
        assertEquals(1, lane.towers[CELLS.size() - 1].damagePower());
        frost.weaken(game.tick);
        assertEquals(1.2, frost.damagePower(), 1e-9);
        assertEquals(.8, frost.reloadPower(game.tick + 1));
        game.sell(1, 1, 0, adjacent, 2);
        assertEquals(25, frost.resonance);
        steps(300);
        assertEquals(0, frost.resonance);
        assertEquals(1.25, plasma.damagePower());
        game.sell(1, 1, 0, CELL, 1);
        assertEquals(1, plasma.damagePower());
    }

    @Test void mixedTowersUseTheFiringElementAndDelayedEffectsKeepTheBonus() {
        var source = synth(CELL);
        source.readyAt = 2000;
        game.build(2, 1, 0, CELL - 1, "THERMAL");
        var thermal = lane.towers[CELL - 1];
        thermal.readyAt = 2000;
        assertEquals(1.25, thermal.damagePower());
        thermal.hot = true;
        assertEquals(1, thermal.damagePower());
        steps(600);
        game.build(2, 1, 0, CELL + 1, "WATER_BASIC");
        game.step();
        var target = lane.enemies[game.shots.getLast().target()];
        assertEquals(HP - 35 * 1.25 * .5, target.hp);
        game.sell(1, 1, 0, CELL, 1);
        steps(30);
        assertEquals(HP - 35 * 1.25 * .5 * 1.5, target.hp);
        synth(CELL).readyAt = 2000;
        steps(900);
        assertEquals(1.25, thermal.damagePower());
        thermal.hot = false;
        assertEquals(1, thermal.damagePower());
    }
}
