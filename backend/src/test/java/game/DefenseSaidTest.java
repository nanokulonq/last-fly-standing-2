package game;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseSaidTest {
    private static final double HP = 1000;
    private static final Enemy SAID = new Enemy("SAID", "Said", Element.NONE, HP, 1, 1, 60);
    private final TowerDefense game = new TowerDefense(new DefenseContent(TOWERS, n -> new Wave(SAID, 2, 1)));
    private final TowerDefense.Lane lane;
    private final TowerDefense.Creep said;

    DefenseSaidTest() {
        game.join(1, "Host");
        game.reset(1, true);
        for (int i = 0; i < OPENING_TICKS + 5; i++) game.step();
        lane = game.lanes[0];
        said = lane.enemies[0];
        for (int i = 1; i < lane.size; i++) lane.enemies[i] = null;
        lane.size = 1;
        lane.enemies = java.util.Arrays.copyOf(lane.enemies, 64);
    }

    private TowerDefense.Creep add(String model, double dx, double dy) {
        var type = new Enemy(model, model, Element.NONE, HP, 1, 1, 60);
        var c = new TowerDefense.Creep(type, game.tick - 1, ROUTES.getFirst(), 900 + lane.size, 1, 0);
        lane.enemies[lane.size++] = c;
        lane.occupiedSlots++;
        c.x = said.x + dx;
        c.y = said.y + dy;
        return c;
    }

    private void kill(TowerDefense.Creep c) {
        for (int i = 0; i < lane.size; i++) if (lane.enemies[i] == c) {
            game.hit(0, lane, i, c.hp, Element.PHYSICAL, 1);
            return;
        }
        fail("Already dead");
    }

    private void feed(int count) { for (int i = 0; i < count; i++) kill(add("ANDREY", 100, 0)); }

    private TowerDefense.Target sample(int id) {
        return game.frame(true).enemies().stream().filter(e -> e.id() == id).findFirst().orElseThrow();
    }

    @ParameterizedTest
    @CsvSource({"500, 0, 1", "300, 400, 1", "500.1, 0, 0", "0, -501, 0"})
    void absorbsOnlyWithinTheInclusiveRadius(double dx, double dy, int expected) {
        kill(add("ANDREY", dx, dy));
        assertEquals(expected, said.absorbed);
    }

    @Test void everyDeathAddsTenPercentOfBaseHealthAndHealsThatMuch() {
        said.hp = 200;
        assertEquals(0, sample(said.id).absorbed());
        assertEquals(0, sample(said.id).maxHp());
        feed(3);
        assertEquals(1300, said.maxHp(), 1e-9);
        assertEquals(500, said.hp, 1e-9);
        assertEquals(3, sample(said.id).absorbed());
        assertEquals(1300, sample(said.id).maxHp(), 1e-9);
    }

    @Test void stopsAtTenRemains() {
        feed(12);
        assertEquals(10, said.absorbed);
        assertEquals(2 * HP, said.maxHp(), 1e-9);
        assertEquals(2 * HP, said.hp, 1e-9);
    }

    @Test void saidsFeedOnEachOtherButNotOnAGrave() {
        var other = add("SAID", 50, 0);
        var kirill = add("KIRILL", 50, 0);
        kill(kirill);
        assertTrue(kirill.reviveAt > 0);
        assertEquals(0, said.absorbed);
        kill(add("ANDREY", 50, 0));
        assertEquals(1, said.absorbed);
        assertEquals(1, other.absorbed);
        kill(other);
        assertEquals(2, said.absorbed);
        assertEquals(1, other.absorbed);
    }

    @Test void otherModelsDoNotAbsorb() {
        var andrey = add("ANDREY", 20, 0);
        feed(1);
        assertEquals(0, andrey.absorbed);
        assertEquals(HP, andrey.hp);
    }

    @ParameterizedTest
    @CsvSource({"0, 10, 10", "1, 10, 11", "5, 10, 15", "10, 10, 20", "3, 20, 26"})
    void strikesKeepTheirFractionalDamage(int absorbed, int strikes, int expected) {
        said.absorbed = absorbed;
        int total = 0;
        for (int i = 0; i < strikes; i++) total += said.strikeDamage(1);
        assertEquals(expected, total);
    }

    @Test void damagesTheExitWithTheBonus() {
        feed(10);
        said.place(said.route.getLast().distance(), game.tick);
        int before = lane.hp;
        for (int i = 0; i < 60; i++) game.step();
        assertEquals(before - 2, lane.hp);
    }

    @Test void aPortalCopyKeepsTheAbsorbedRemains() {
        feed(4);
        var copy = said.echo(game.tick, 999);
        assertEquals(4, copy.absorbed);
        assertEquals(1400, copy.maxHp(), 1e-9);
        assertEquals(1400 * DefenseElementals.ECHO_HP, copy.hp, 1e-9);
    }
}
