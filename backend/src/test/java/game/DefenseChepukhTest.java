package game;

import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.Test;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseChepukhTest {
    private static final double HP = 1_000_000;
    private static final Enemy ENEMY = new Enemy("NIKON_CHEPUKH", "Nikon Chepukh", Element.NONE, HP, 120, 1, 60);
    private final TowerDefense game = new TowerDefense(new DefenseContent(TOWERS, n -> new Wave(ENEMY, 1, 60)));
    private final TowerDefense.Lane lane;

    DefenseChepukhTest() {
        game.join(1, "Host");
        game.reset(1, true);
        game.members.get(1).gold = 100000;
        game.members.get(1).unlocked.addAll(EnumSet.allOf(Element.class));
        for (int i = 0; i < OPENING_TICKS; i++) game.step();
        lane = game.lanes[0];
    }

    private static TowerDefense.Creep walking(int dx, int dy) {
        var route = List.of(new Knot(0, 0, 0), new Knot(1000 * dx, 1000 * dy, 1000));
        var c = new TowerDefense.Creep(ENEMY, 0, route, 1, 1, 0);
        for (int tick = 1; tick <= 10; tick++) c.advance(tick);
        return c;
    }

    @Test void quarterSectorsFollowEveryHeading() {
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            var c = walking(d[0], d[1]);
            double[][] cases = {{100, 0, 1}, {100, 99, 1}, {100, 101, .65}, {0, 100, .65}, {-100, 101, .65},
                    {-100, 99, .25}, {-100, 0, .25}};
            for (double[] at : cases) for (int side : new int[]{-1, 1}) {
                double along = at[0], across = at[1] * side;
                assertEquals(at[2], c.shellFactor(c.x + along * d[0] - across * d[1], c.y + along * d[1] + across * d[0]));
            }
            assertEquals(1, c.shellFactor(c.x, c.y));
        }
    }

    @Test void headingTurnsWithTheRouteHoldsAtTheExitAndReversesInFear() {
        var c = new TowerDefense.Creep(ENEMY, 0, ROUTES.getFirst(), 1, 1, 0);
        int tick = 0;
        while (c.attackAt == 0) {
            double x = c.x, y = c.y;
            c.advance(++tick);
            double dx = c.x - x, dy = c.y - y;
            // Skip steps that cut across a bend.
            if (dx != 0 && dy != 0 || dx == 0 && dy == 0) continue;
            assertEquals(1, c.shellFactor(c.x + 50 * dx, c.y + 50 * dy));
            assertEquals(.25, c.shellFactor(c.x - 50 * dx, c.y - 50 * dy));
        }
        assertEquals(1, c.shellFactor(c.x, c.y - 100));
        c.scare(tick, 2);
        c.advance(++tick);
        assertEquals(.25, c.shellFactor(c.x, c.y - 100));
        c.advance(++tick);
        c.advance(++tick);
        assertEquals(1, c.shellFactor(c.x, c.y - 100));
    }

    @Test void otherEnemiesHaveNoShell() {
        var c = new TowerDefense.Creep(new Enemy("ANDREY", "Andrey", Element.NONE, HP, 120, 1, 60), 0,
                ROUTES.getFirst(), 1, 1, 0);
        c.advance(1);
        assertEquals(1, c.shellFactor(c.x, c.y - 100));
    }

    /** The first enemy walks down the entrance corridor. Hold him still beside the tower. */
    private double shot(String type, int dx, int dy) {
        int cell = CELLS.indexOf(new Cell(809, 395));
        var c = lane.enemies[0];
        lane.enemies[1] = null;
        game.step();
        c.x = CELLS.get(cell).x() + dx;
        c.y = CELLS.get(cell).y() + dy;
        c.frozenUntil = 0; // A previous Cryocannon hit can double the next shot's damage.
        c.napalm = null; // Compare the same fire vulnerability from every direction.
        c.stunUntil = game.tick + 1000;
        game.build(1, game.epoch, 0, cell, type);
        double before = c.hp;
        for (int i = 0; i < 2 && c.hp == before; i++) game.step();
        lane.towers[cell] = null;
        return before - c.hp;
    }

    @Test void towerShotsUseTheTowerPosition() {
        for (String type : new String[]{"ELECTRIC_BASIC", "SUPERCONDUCTOR", "SYNTHESIZER", "CRYOCANNON", "FLAMETHROWER"}) {
            double front = shot(type, 0, -90), side = shot(type, 90, 0), back = shot(type, 0, 90);
            assertTrue(front > 0, type);
            assertEquals(.65, side / front, 1e-9, type);
            assertEquals(.25, back / front, 1e-9, type);
        }
    }

    @Test void burningIgnoresTheShellAndAreaDamageUsesItsCenter() {
        var c = lane.enemies[0];
        game.step();
        game.hit(0, lane, 0, 100, Element.FIRE, 1);
        assertEquals(HP - 100, c.hp);
        c.hp = HP;
        game.secondaryHit(0, lane, 0, 100, Element.WATER, 1, c.x, c.y - 60);
        assertEquals(HP - 25, c.hp);
        assertEquals(125, game.members.get(1).damageDealt);
    }
}
