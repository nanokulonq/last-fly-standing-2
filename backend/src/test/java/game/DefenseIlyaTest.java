package game;

import java.util.EnumSet;
import org.junit.jupiter.api.Test;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseIlyaTest {
    private static final double HP = 1_000_000_000;
    private static final Enemy ENEMY = new Enemy("ILYA", "Convict Ilya", Element.NONE, HP, 1, 1, 60);
    private static final int CELL = CELLS.indexOf(new Cell(809, 395));
    private final TowerDefense game = new TowerDefense(new DefenseContent(TOWERS, n -> new Wave(ENEMY, 2, 1)));
    private final TowerDefense.Lane lane;
    private final TowerDefense.Creep ilya;

    DefenseIlyaTest() {
        game.join(1, "Host");
        game.reset(1, true);
        game.members.get(1).gold = 1_000_000;
        game.members.get(1).unlocked.addAll(EnumSet.allOf(Element.class));
        for (int i = 0; i < OPENING_TICKS + 5; i++) game.step();
        lane = game.lanes[0];
        ilya = lane.enemies[0];
        for (int i = 1; i < lane.size; i++) lane.enemies[i] = null;
        place(ilya, 90);
    }

    private static void place(TowerDefense.Creep c, int dx) {
        c.x = CELLS.get(CELL).x() + dx;
        c.y = CELLS.get(CELL).y();
        c.attackAt = Integer.MAX_VALUE; // Hold still without a control effect.
    }

    /** A second enemy beside the first one, on the far side from the tower. */
    private TowerDefense.Creep neighbor(String model) {
        var type = new Enemy(model, model, Element.NONE, HP, 1, 1, 60);
        var c = new TowerDefense.Creep(type, game.tick - 1, ROUTES.getFirst(), 999, 1, 0);
        lane.enemies[1] = c;
        place(c, 130);
        return c;
    }

    private int knives() {
        return game.frame(false).enemies().stream().filter(e -> e.id() == ilya.id).findFirst().orElseThrow().knives();
    }

    private void build(String type) { game.build(1, game.epoch, 0, CELL, type); }

    private void steps(int count) { for (int i = 0; i < count; i++) game.step(); }

    @Test void eachKnifeStopsOneWholeAttackThenDamagePasses() {
        assertEquals(3, knives());
        build("ELECTRIC_BASIC");
        for (int left = 2; left >= 0; left--) {
            for (int i = 0; i < 200 && knives() > left; i++) game.step();
            assertEquals(left, knives());
            assertEquals(HP, ilya.hp);
            assertEquals(0, ilya.stunUntil);
            assertEquals(ilya.id, game.shots.getLast().target());
        }
        steps(200);
        assertTrue(ilya.hp < HP);
        assertTrue(ilya.stunUntil > 0);
        assertEquals(0, knives());
    }

    @Test void directShotsOfEveryDiscreteTowerAreBlocked() {
        for (Tower tower : TOWERS) {
            if (tower.dual() == Dual.FLAMETHROWER || tower.dual() == Dual.HYDROCANNON || tower.dual() == Dual.MINT
                    || tower.dual() == Dual.RAILGUN) continue;
            var fresh = new DefenseIlyaTest();
            fresh.build(tower.id());
            for (int i = 0; i < 600 && fresh.knives() == 3; i++) fresh.game.step();
            assertEquals(2, fresh.knives(), tower.id());
            fresh.steps(1);
            assertEquals(HP, fresh.ilya.hp, tower.id());
            assertTrue(fresh.game.frame(true).zones().isEmpty(), tower.id());
            assertTrue(fresh.lane.floods.isEmpty(), tower.id());
        }
    }

    @Test void continuousAndPeriodicDamageKeepsTheKnives() {
        build("FLAMETHROWER");
        steps(120);
        assertTrue(ilya.hp < HP);
        assertEquals(3, knives());
        lane.towers[CELL] = null;
        double before = ilya.hp;
        game.burn(ilya, 100, 1, Element.FIRE);
        steps(61);
        assertTrue(ilya.hp < before);
        for (Dual pool : new Dual[]{Dual.STEAM, Dual.ACID, Dual.MINT}) {
            before = ilya.hp;
            lane.fields.place(0, CELL, pool, ilya, game.snapshot("ABCDEF").rules().balance().dual().get(pool).getFirst(),
                    1, 1, game.tick);
            steps(90);
            assertTrue(ilya.hp < before, pool.name());
            assertEquals(3, knives());
        }
    }

    @Test void stormLightningSpendsKnivesAndStopsJumping() {
        var other = neighbor("ANDREY");
        lane.fields.place(0, CELL, Dual.STORM, ilya, game.snapshot("ABCDEF").rules().balance().dual().get(Dual.STORM).getFirst(),
                1, 1, game.tick);
        steps(30);
        assertEquals(2, knives());
        assertEquals(HP, ilya.hp);
        assertEquals(HP, other.hp);
    }

    @Test void bouncesAreBlockedWithoutTheirEffects() {
        var first = neighbor("ANDREY");
        place(first, 60);
        build("FROST_BASIC");
        for (int i = 0; i < 200 && first.hp == HP; i++) game.step();
        assertTrue(first.hp < HP);
        assertEquals(2, knives());
        assertEquals(HP, ilya.hp);
        assertEquals(0, ilya.slowUntil);
    }

    @Test void aKnifeStopsTheRailgunSlug() {
        var behind = neighbor("ANDREY");
        build("RAILGUN");
        lane.towers[CELL].direction = 0;
        for (int i = 0; i < 600 && knives() == 3; i++) game.step();
        assertEquals(2, knives());
        assertEquals(HP, ilya.hp);
        assertEquals(HP, behind.hp);
        assertEquals(ilya.x, game.shots.getLast().x(), 1e-3);
        for (int i = 0; i < 2000 && behind.hp == HP; i++) game.step();
        assertEquals(0, knives());
        assertTrue(ilya.hp < HP);
        assertTrue(behind.hp < HP);
    }
}
