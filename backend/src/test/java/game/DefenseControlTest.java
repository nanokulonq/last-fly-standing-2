package game;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static org.junit.jupiter.api.Assertions.*;

/** Repeat-control bans, configurable slows and pushes, cleansing abilities and elementals released with waves. */
class DefenseControlTest {
    private static final int CELL = CELLS.indexOf(new Cell(809, 395));
    private TowerDefense game;
    private TowerDefense.Lane lane;

    private void start(EnemyType model, DefenseBalance balance) {
        var content = new DefenseContent(TOWERS, (n, b) ->
                new Wave(model.enemy(Element.NONE, n, 100, b, 1000), 1, 60), balance).withBalance(balance);
        game = new TowerDefense(content);
        game.join(1, "Host");
        game.start(1, content, true);
        game.members.get(1).unlocked.addAll(EnumSet.allOf(Element.class));
        lane = game.lanes[0];
        steps(OPENING_TICKS);
    }

    private void start(EnemyType model) { start(model, DefenseBalance.DEFAULT); }

    private void steps(int count) {
        for (int i = 0; i < count; i++) game.step();
    }

    private TowerDefense.Creep only() {
        for (int i = 1; i < lane.size; i++) lane.enemies[i] = null;
        return lane.enemies[0];
    }

    private static DefenseBalance custom(java.util.function.Consumer<ObjectNode> edit) throws Exception {
        ObjectNode json = DefenseSettings.JSON.valueToTree(DefenseBalance.DEFAULT);
        edit.accept(json);
        return DefenseSettings.JSON.treeToValue(json, DefenseBalance.class);
    }

    private static com.fasterxml.jackson.databind.JsonNode levels(Integer... values) {
        return DefenseSettings.JSON.valueToTree(List.of(values));
    }

    @Test void freezingWaitsThreeSecondsAfterThawExceptForChaos() {
        start(EnemyType.ANDREY);
        var c = only();
        int tick = game.tick;
        c.freeze(tick, 60);
        assertFalse(c.freezable(tick + 60 + 179));
        assertTrue(c.freezable(tick + 60 + 180));
        assertTrue(c.stun(tick, 30), "Stun keeps its own cooldown");
        assertFalse(c.stun(tick + 30 + 119, 30));
        assertTrue(c.stun(tick + 30 + 120, 30));

        // Chaos freezes through the ban and starts a new one.
        var chaos = new DefenseChaos.Event(c, c.x, c.y, Element.FROST, 1, 1);
        steps(70);
        assertFalse(c.freezable(game.tick));
        assertTrue(c.frozenUntil <= game.tick);
        DefenseChaos.resolve(game, lane, 0, chaos);
        int thaw = game.tick + DefenseTalentSettings.DEFAULT.chaosFreeze() * 60;
        assertEquals(thaw, c.frozenUntil);
        assertFalse(c.freezable(thaw + 179));
        assertTrue(c.freezable(thaw + 180));
    }

    @Test void overlappingSlowsUseTheStrongestAndFallBackToLongerOnes() {
        start(EnemyType.ANDREY);
        var c = only();
        int tick = game.tick;
        c.slow(tick, 100, 20);
        c.slow(tick, 50, 60);
        c.slow(tick, 40, 30);
        c.slow(tick, 80, 10);
        assertEquals(60, c.slowPercent(tick + 50));
        assertEquals(20, c.slowPercent(tick + 51));
        assertEquals(20, c.slowPercent(tick + 100));
        assertEquals(0, c.slowPercent(tick + 101));
        c.slow(tick, 200, 80);
        assertEquals(80, c.slowPercent(tick + 60));
        assertEquals(0, c.slowPercent(tick + 201));
    }

    @Test void towerSlowAndPushFollowTheirOwnLevel() throws Exception {
        start(EnemyType.ANDREY, custom(json -> {
            ((ObjectNode) json.get("slowPercent")).set("FROST", levels(12, 45, 50, 55));
            ((ObjectNode) json.get("slowPercent")).set("TIDE", levels(90, 0, 60, 60));
            ((ObjectNode) json.get("engineerSkills")).set("pushDistance", levels(0, 100, 200, 300));
        }));
        var c = only();
        game.build(1, game.epoch, 0, CELL, "FROST_BASIC");
        var p = CELLS.get(CELL);
        double end = c.route.getLast().distance() - 500;
        for (double at = 0; at < end && Math.hypot(c.x - p.x(), c.y - p.y()) > 250; at += 20) c.place(at, game.tick);
        assertTrue(Math.hypot(c.x - p.x(), c.y - p.y()) <= 250);
        double hp = c.hp;
        game.step();
        assertTrue(c.hp < hp);
        assertEquals(12, c.slowPercent(game.tick));
        double from = c.travelTenths;
        lane.towers[CELL].disabledUntil = Integer.MAX_VALUE;
        game.step();
        assertEquals(from + 8.8, c.travelTenths, 1e-9);
        lane.towers[CELL].disabledUntil = 0;
        game.upgrade(1, game.epoch, 0, CELL, 1);
        steps(60);
        assertEquals(45, c.slowPercent(game.tick));

        assertEquals(90, game.slowPercent(Slowing.TIDE, 1));
        c.clearSlows();
        c.iceSlow = 90;
        c.iceTicks = 1;
        assertEquals(15, c.slowPercent(game.tick), 1e-9);
        c.iceTicks = 101;
        assertEquals(90, c.slowPercent(game.tick), 1e-9);
        assertEquals(List.of(0, 100, 200, 300), game.snapshot("ROOM").rules().balance().engineerSkills().pushDistance());
        for (var bad : List.of(levels(1, 2, 3), levels(1, 2, 3, 101), levels(-1, 2, 3, 4)))
            assertThrows(Exception.class, () -> custom(json -> ((ObjectNode) json.get("slowPercent")).set("STATUE", bad)));
    }

    @Test void oldSavesKeepTheirPushDistanceOnEveryLevelAndGainSlows(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("game.sqlite");
        new AuthDatabase(file).close();
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var s = c.createStatement()) {
            s.executeUpdate("UPDATE defense_balance SET settings=json_set(json_remove(settings, '$.slowPercent'),"
                    + " '$.engineerSkills.pushDistance', 135, '$.enemyHp', 321)");
        }
        for (int restart = 0; restart < 2; restart++) {
            var db = new AuthDatabase(file);
            try {
                var b = db.defenseSettings().block().balance();
                assertEquals(List.of(135, 135, 135, 135), b.engineerSkills().pushDistance());
                assertEquals(DefenseBalance.DEFAULT.slowPercent(), b.slowPercent());
                assertEquals(321, b.enemyHp());
            } finally { db.close(); }
        }
    }

    private void afflict(TowerDefense.Creep c) {
        c.slow(game.tick, 600, 50);
        c.stun(game.tick, 600);
        if (c.freezable(game.tick)) c.freeze(game.tick, 600);
        c.scare(game.tick, 600);
        game.burn(c, 1, 1, Element.FIRE);
        DefenseAlchemy.mark(c, game.tick, 1, 1);
        c.corrosion = 3;
        c.acidUntil = game.tick + 600;
    }

    private void assertClean(TowerDefense.Creep c) {
        var sample = game.frame(true).enemies().stream().filter(e -> e.id() == c.id).findFirst().orElseThrow();
        assertFalse(sample.slowed() || sample.stunned() || sample.frozen() || sample.scared() || sample.burning());
        assertEquals(0, sample.marked());
        assertEquals(0, sample.corrosion());
    }

    @Test void zhabychCleansesWithEveryGhostThenRejectsEffectsAndRunsForThreeSeconds() {
        start(EnemyType.NSVI_ZHABYCH);
        var c = only();
        steps(599);
        c.travelTenths = 0;
        afflict(c);
        game.step();
        assertClean(c);
        assertTrue(game.frame(true).enemies().getFirst().warded());
        double hp = c.hp, from = c.travelTenths;
        afflict(c);
        c.corrosion = 0;
        c.acidUntil = 0;
        c.pushBack(game.tick, 100);
        lane.smokeUntil = game.tick + 180;
        assertClean(c);
        steps(179);
        afflict(c);
        c.corrosion = c.acidUntil = 0;
        assertClean(c);
        game.step();
        assertEquals(from + 180 * 13, c.travelTenths, 1e-6);
        assertEquals(hp, c.hp);
        c.slow(game.tick, 60, 50);
        assertTrue(c.stun(game.tick, 1));
        assertFalse(game.frame(true).enemies().getFirst().warded());
        lane.smokeUntil = 0;
        steps(2);
        assertEquals(from + 180 * 13 + 5, c.travelTenths, 1e-6);
    }

    @Test void vadimCleansesAndRunsOnEachLostTenthWithoutImmunity() {
        start(EnemyType.VADIM_UA);
        var c = only();
        afflict(c);
        double max = c.maxHp();
        c.applyDamage(1, game.tick);
        assertTrue(c.slowPercent(game.tick) > 0);
        c.hp = max * .91;
        c.corrosion = 0;
        c.frozenUntil = 0;
        c.applyDamage(max * .02, game.tick);
        assertClean(c);
        assertFalse(c.stun(game.tick, 30), "The ban starts when the stun is cleansed");
        assertFalse(c.freezable(game.tick));
        double from = c.travelTenths;
        steps(180);
        assertEquals(from + 180 * 13, c.travelTenths, 1e-6);
        steps(1);
        assertEquals(from + 180 * 13 + 10, c.travelTenths, 1e-6);

        // Healing does not restore a spent threshold. A hit crossing several triggers once.
        c.hp = max;
        c.applyDamage(max * .15, game.tick);
        assertFalse(c.rushing(game.tick));
        c.slow(game.tick, 600, 50);
        c.applyDamage(max * .4, game.tick);
        assertTrue(c.rushing(game.tick));
        assertEquals(0, c.slowPercent(game.tick));
        c.slow(game.tick, 600, 50);
        assertEquals(50, c.slowPercent(game.tick), "New effects still apply");
        c.applyDamage(max * .01, game.tick);
        assertEquals(50, c.slowPercent(game.tick));
    }

    @Test void waveElementalsUseTheirSkillsAndPayLikeOrdinaryEnemiesWithoutUnlocks() {
        for (EnemyType model : EnemyType.values()) {
            if (model.elemental == null) continue;
            start(model);
            var member = game.members.get(1);
            member.unlocked.clear();
            member.unlocked.add(member.flyClass.element);
            var before = EnumSet.copyOf(member.unlocked);
            var c = lane.enemies[0];
            assertTrue(c.boss(model.elemental), model.name());
            assertFalse(c.ordinary());
            assertEquals(model.name(), game.snapshot("ROOM").enemyTypes().get("1").model());
            for (int i = 0; i < 2; i++) {
                double gold = member.goldEarned;
                var enemy = lane.enemies[i];
                // Combine armor takes many hits, Greedy Mentor survives the first lethal one.
                for (int hits = 0; lane.enemies[i] == enemy && hits < 200; hits++)
                    game.hit(0, lane, i, 1e9, Element.PHYSICAL, 1);
                assertNull(lane.enemies[i], model.name());
                assertTrue(member.goldEarned > gold, model.name());
            }
            assertEquals(2, lane.kills);
            assertTrue(lane.chillers.isEmpty());
            assertEquals(before, member.unlocked);
        }
    }

    @Test void waveElementalsCastOnTheirOwnClocks() {
        start(EnemyType.BRUNO);
        game.build(1, game.epoch, 0, CELL, "NEUTRAL_BASIC");
        steps(600);
        assertTrue(lane.towers[CELL].disabledUntil > game.tick);
        start(EnemyType.RAGING_VLAD);
        game.build(1, game.epoch, 0, CELL, "NEUTRAL_BASIC");
        steps(600);
        assertEquals(1, lane.elementals.swords().size());
        start(EnemyType.FROST_ALEXANDER);
        assertEquals(2, lane.chillers.size());
        steps(480);
        assertEquals(2, lane.elementals.portals().size());
        start(EnemyType.WATER_TIMUR);
        var timur = lane.enemies[0];
        steps(421);
        assertEquals(2, game.frame(true).surges().size());
        assertFalse(timur.carried);
        steps(179);
        assertTrue(timur.driving(game.tick));
        start(EnemyType.COMBINE);
        var combine = lane.enemies[0];
        game.hit(0, lane, 0, 1e9, Element.FIRE, 1);
        assertEquals(combine.maxHp() * .99, combine.hp, 1e-6);
        start(EnemyType.GREEDY_MENTOR);
        game.build(1, game.epoch, 0, CELL, "NEUTRAL_BASIC");
        var mentor = only();
        var p = CELLS.get(CELL);
        mentor.x = p.x();
        mentor.y = p.y();
        game.hit(0, lane, 0, 1, Element.FIRE, 1);
        assertTrue(lane.towers[CELL].disabledUntil > game.tick);
    }

    @Test void crowdedElementalCastsStayBounded() {
        var content = new DefenseContent(TOWERS, n ->
                new Wave(EnemyType.WATER_TIMUR.enemy(Element.NONE, n, 1), DefenseWaves.MAX_PER_DOOR, 1));
        game = new TowerDefense(content);
        game.join(1, "Host");
        game.start(1, content, true);
        lane = game.lanes[0];
        steps(OPENING_TICKS + 520);
        assertEquals(DefenseElementals.MAX_SURGES, game.frame(true).surges().size());
    }
}
