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

class DefenseEngineerTest {
    private static final int CELL = CELLS.indexOf(new Cell(809, 395));
    private static final double HP = 1_000_000;
    private final DefenseContent content = new DefenseContent(TOWERS, n ->
            new Wave(new Enemy("DIMA", "Test", Element.NONE, HP, 60, 1, 60), 10, 1));
    private final TowerDefense game = new TowerDefense(content);
    private TowerDefense.Lane lane;

    private void steps(int count) {
        for (int i = 0; i < count; i++) game.step();
    }

    private TowerDefense.Turret build(String id) {
        return build(id, content);
    }

    private TowerDefense.Turret build(String id, DefenseContent match) {
        game.join(1, "Host");
        game.chooseClass(1, "ENGINEER");
        game.start(1, match, true);
        lane = game.lanes[0];
        game.members.get(1).unlocked.addAll(EnumSet.allOf(Element.class));
        game.build(1, 1, 0, CELL, id);
        return lane.towers[CELL];
    }

    // Keep fixtures still so the tests can isolate collision geometry from path movement.
    private TowerDefense.Creep at(int x, int y) {
        var c = new TowerDefense.Creep(content.wave().apply(1).enemy(), 0, ROUTES.getFirst(), lane.nextId++, 1, 1);
        c.x = CELLS.get(CELL).x() + x;
        c.y = CELLS.get(CELL).y() + y;
        c.stunUntil = 10000;
        if (lane.enemies.length == 0) lane.enemies = new TowerDefense.Creep[32];
        lane.enemies[lane.size++] = c;
        lane.occupiedSlots++;
        return c;
    }

    @Test void machineGunOnlyHitsItsSelectedTargetAndReportsImpact() {
        build("PHYSICAL_BASIC");
        game.upgrade(1, 1, 0, CELL, 1);
        game.random = new Random() {
            int rolls;
            @Override public int nextInt(int bound) { return rolls++ == 0 ? 0 : 99; }
        };
        var far = at(300, 0);
        var behind = at(-200, 0);
        var second = at(170, 26);
        var miss = at(150, 27);
        var first = at(100, 0);
        var third = at(250, 0);
        game.step();
        var bullet = game.shots.getFirst();
        assertTrue(bullet.critical());
        assertEquals(first.id, bullet.target());
        assertEquals(first.x, bullet.x());
        assertEquals(first.y, bullet.y());
        assertEquals(HP - 84, first.hp);
        for (var c : List.of(second, third, far, behind, miss)) assertEquals(HP, c.hp);
        steps(12);
        assertEquals(HP - 126, first.hp);
        assertFalse(game.shots.getLast().critical());
        assertEquals(HP, third.hp);
    }

    @Test void railgunAcceleratesUpToFourTimesAndStopsAtRange() {
        var turret = build("RAILGUN");
        game.aim(1, 1, 0, CELL, 0);
        var outside = at(851, 0);
        var edge = at(850, 0);
        for (int i = 0; i < 12; i++) at(60 + 50 * i, 0);
        steps(120);
        for (int i = 0; i < 12; i++)
            assertEquals(HP - turret.type.damage() * (1 + .3 * Math.min(i, 10)), lane.enemies[i + 2].hp, .001);
        assertEquals(HP - 2400, edge.hp);
        assertEquals(HP, outside.hp);
        game.step();
        assertEquals(HP - 4800, edge.hp);
    }

    @Test void railgunStartsNorthAndHoldsTheOwnersBearingThroughUpgrades() {
        var t = build("RAILGUN");
        game.step();
        assertEquals(CELLS.get(CELL).y() - t.type.range(), game.shots.getLast().y(), .001);
        var east = at(75, 0);
        var north = at(0, -180);
        steps(119);
        assertEquals(HP, north.hp);
        game.step();
        assertEquals(HP - t.type.damage(), north.hp);
        assertEquals(HP, east.hp);
        assertEquals(CELLS.get(CELL).y() - t.type.range(), game.shots.getLast().y(), .001);
        assertThrows(IllegalArgumentException.class, () -> game.target(1, 1, 0, CELL, "FIRST"));
        assertThrows(IllegalArgumentException.class, () -> game.aim(1, 0, 0, CELL, 0));
        assertThrows(IllegalArgumentException.class, () -> game.aim(1, 1, 0, CELL, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> game.aim(1, 1, 0, CELL, 4));
        game.aim(1, 1, 0, CELL, 0);
        game.upgrade(1, 1, 0, CELL, 1);
        assertEquals(0, game.snapshot("ABCDEF").areas().getFirst().towers().getFirst().direction());
        steps(119);
        assertEquals(HP, east.hp);
        game.step();
        assertEquals(HP - t.type.damage(), east.hp);
    }

    @Test void hydrocannonStreamsEvenWhenItsBearingIsEmpty() {
        build("HYDROCANNON");
        game.step();
        assertEquals(-Math.PI / 2, game.frame(true).jets().getFirst().direction());
        var north = at(44, -100);
        var east = at(100, 0);
        steps(12);
        assertEquals(HP - 45, north.hp);
        assertEquals(HP, east.hp);
        game.aim(1, 1, 0, CELL, Math.PI / 2);
        game.step();
        assertEquals(Math.PI / 2, game.frame(true).jets().getFirst().direction());
        assertEquals(game.tick - 1, north.jetTick);
        game.aim(1, 1, 0, CELL, 0);
        steps(11);
        assertEquals(0, game.frame(true).jets().getFirst().direction());
        assertEquals(HP - 45, east.hp);
        assertEquals(HP - 45, north.hp);
    }

    @Test void flameHitsConeEveryTwelveTicksHeatsAndVents() {
        var t = build("FLAMETHROWER");
        var front = at(80, 0);
        var inside = at(200, 100);
        var outside = at(200, 104);
        var behind = at(-120, 0);
        steps(60);
        assertEquals(HP - 36 * (1 + 1.02 + 1.04 + 1.06 + 1.08), inside.hp, .001);
        assertEquals(5, game.frame(true).enemies().getFirst().napalm());
        assertEquals(inside.hp, front.hp);
        assertEquals(HP, outside.hp);
        assertEquals(HP, behind.hp);
        game.step();
        assertEquals(HP - 36 * 5.2 - (40 + 36 * 1.2) * 1.10, inside.hp, .001);
        assertEquals(6, inside.napalm.count);
        steps(239);
        double hp = front.hp;
        game.step();
        assertEquals(hp - (40 * 1.8 + 36 * 2) * 1.4, front.hp, .001);
        assertEquals(20, front.napalm.count);
        assertEquals(90, game.frame(true).jets().getFirst().cooling());
        steps(89);
        assertEquals(301, t.streamTick);
        game.step();
        assertEquals(0, game.frame(true).jets().getFirst().heat());
        t.disabledUntil = game.tick + 30;
        steps(29);
        assertTrue(game.frame(true).jets().isEmpty());
        game.step();
        assertEquals(game.tick, t.streamStart);
    }

    private DefenseContent customEngineer() throws Exception {
        ObjectNode json = DefenseSettings.JSON.valueToTree(content.balance());
        json.set("engineerSkills", DefenseSettings.JSON.valueToTree(
                new DefenseBalance.EngineerSkills(List.of(3, 7, 11, 15), 2, 1, List.of(125, 125, 125, 125))));
        return content.withBalance(DefenseSettings.JSON.treeToValue(json, DefenseBalance.class));
    }

    @Test void napalmKeepsEachTierAndReplacesTheOldestStackUntilIndependentExpiry() throws Exception {
        var t = build("FLAMETHROWER", customEngineer());
        var c = at(80, 0);
        steps(13); // Hits on ticks 1 and 13.
        game.upgrade(1, 1, 0, CELL, 1);
        steps(12);
        assertEquals(2, c.napalm.count);
        t.disabledUntil = 500;
        double hp = c.hp;
        game.hit(0, lane, 0, 100, Element.WATER, 1);
        game.hit(0, lane, 0, 100, Element.FIRE, 1);
        assertEquals(hp - 100 - 110, c.hp, .001);
        steps(47);
        assertEquals(2, c.napalm.count);
        game.step();
        assertEquals(1, c.napalm.count);
        hp = c.hp;
        game.hit(0, lane, 0, 100, Element.FIRE, 1);
        assertEquals(hp - 107, c.hp, .001);
        steps(12);
        assertEquals(0, game.frame(true).enemies().getFirst().napalm());
        hp = c.hp;
        game.hit(0, lane, 0, 100, Element.FIRE, 1);
        assertEquals(hp - 100, c.hp, .001);
    }

    @Test void blockedHitsDoNotStackAndDimaCleansesNapalmOnTheTriggeringHit() {
        build("FLAMETHROWER");
        var c = at(80, 0);
        game.step();
        assertEquals(1, c.napalm.count);
        c.ghostUntil = 100;
        game.secondaryHit(0, lane, 0, 50, Element.FIRE, 1, 0, 0, 2);
        c.ghostUntil = 0;
        game.secondaryHit(0, lane, 0, 0, Element.FIRE, 1, 0, 0, 2);
        assertEquals(1, c.napalm.count);
        c.hp = HP / 2;
        steps(12);
        assertNull(c.napalm);
    }

    @Test void cryocannonCannotFreezeDimaOnTheTriggeringShotOrDuringTheBoost() {
        var tower = build("CRYOCANNON");
        game.random = new Random() {
            @Override public int nextInt(int bound) { return 0; }
        };
        var d = at(100, 0);
        d.hp = HP / 2;
        game.step();
        assertTrue(d.controlImmune(game.tick));
        assertEquals(0, d.frozenUntil);
        assertEquals(0, d.slowUntil);
        DefenseEngineer.attack(game, 0, lane, CELL, 0, tower, content.balance(), true);
        assertEquals(HP / 2 - 2 * tower.type.damage(), d.hp);
        assertEquals(0, d.frozenUntil);
        assertEquals(0, d.slowUntil);
    }

    @Test void brittleDoublesAllSubsequentDamageWithIndependentImmunity() {
        var t = build("CRYOCANNON");
        game.random = new Random() {
            @Override public int nextInt(int bound) { return 0; }
        };
        var c = at(100, 0);
        c.stunUntil = 0;
        game.step();
        assertEquals(181, c.frozenUntil);
        assertTrue(game.frame(true).enemies().getFirst().frozen());
        assertEquals(181, c.slowUntil);
        assertEquals(HP - 220, c.hp);
        game.secondaryHit(0, lane, 0, 40, Element.FIRE, 1, 0, 0);
        assertEquals(HP - 300, c.hp);
        steps(180);
        assertEquals(10, c.travelTenths);
        assertFalse(game.frame(true).enemies().getFirst().frozen());
        assertEquals(HP - 300 - 3 * 440, c.hp);
        steps(119);
        assertEquals(181, c.frozenUntil);
        assertEquals(301, t.readyAt);
        game.step();
        assertEquals(351, t.readyAt);
        assertEquals(181, c.frozenUntil, "A shot within 3s after thawing cannot freeze again");
        c.stunUntil = 10000;
        c.x = CELLS.get(CELL).x() + 100;
        c.y = CELLS.get(CELL).y();
        steps(99);
        assertEquals(181, c.frozenUntil);
        game.step();
        assertEquals(581, c.frozenUntil);
    }

    @Test void interruptedJetRequiresFreshExposureAndPushBackCancelsGoalAttack() {
        var t = build("HYDROCANNON");
        game.aim(1, 1, 0, CELL, 0);
        var c = at(120, 0);
        steps(160);
        t.disabledUntil = game.tick + 2;
        steps(22);
        assertEquals(0, c.pushReady);
        c.travelTenths = (long) Math.ceil(c.route.getLast().distance() * 10);
        c.segment = c.route.size() - 2;
        c.attackAt = game.tick + 1;
        c.pushBack(game.tick, content.balance().engineerSkills().pushDistance().getFirst());
        assertEquals(0, c.attackAt);
        assertEquals(c.route.getLast().y() + 80, c.y, .1);
    }

    @Test void customJetDistanceUsesMapUnitsAndStopsAtEntrance() throws Exception {
        build("HYDROCANNON", customEngineer());
        var c = at(0, -100);
        c.travelTenths = 1800;
        steps(181);
        assertEquals(550, c.travelTenths);
        c.pushBack(game.tick, 125);
        assertEquals(0, c.travelTenths);
    }

    private void aimJetsAt(TowerDefense.Creep creep, int ticks) {
        for (int i = 0; i < ticks; i++) {
            for (int cell = CELL; cell <= CELL + 1; cell++) {
                var p = CELLS.get(cell);
                game.aim(1, 1, 0, cell, Math.atan2(creep.y - p.y(), creep.x - p.x()));
            }
            game.step();
        }
    }

    @Test void overlappingJetsCountOnceAndRewindAlongTheRoute() {
        build("HYDROCANNON");
        game.build(1, 1, 0, CELL + 1, "HYDROCANNON");
        steps(OPENING_TICKS);
        var c = lane.enemies[0];
        aimJetsAt(c, 180);
        assertEquals(1800, c.travelTenths);
        game.step();
        assertEquals(1010, c.travelTenths);
        assertEquals(ROUTES.getFirst().getFirst().y() + 101, c.y, .001);
        aimJetsAt(c, 299);
        assertEquals(4000, c.travelTenths);
        game.step();
        assertEquals(3210, c.travelTenths);
    }

    @Test void combineAndFireBossHaveIndependentAbilitiesAndUnlocks() {
        game.join(1, "Host");
        game.start(1, content, true);
        lane = game.lanes[0];
        var owner = game.members.get(1);
        for (var orb : List.of("FIRE", "WATER", "PHYSICAL", "FROST")) game.buyOrb(1, 1, orb);
        game.useOrb(1, 1, 0, "FIRE");
        game.useOrb(1, 1, 2, "PHYSICAL");
        var vlad = lane.enemies[0];
        var combine = lane.enemies[1];
        assertTrue(combine.boss(Element.PHYSICAL));
        assertTrue(vlad.boss(Element.FIRE));
        steps(600);
        vlad.applyDamage(HP, game.tick);
        assertTrue(vlad.invulnerable(game.tick));
        for (int i = 0; i < 99; i++) game.hit(0, lane, 1, 20 * HP, Element.PHYSICAL, 1);
        assertFalse(combine.invulnerable(game.tick));
        assertEquals(combine.maxHp() / 100, combine.hp);
        assertFalse(owner.unlocked.contains(Element.PHYSICAL));
        game.hit(0, lane, 1, 20 * HP, Element.PHYSICAL, 1);
        assertEquals(EnumSet.of(Element.FIRE), owner.summoned);
        assertEquals(EnumSet.of(Element.ELECTRIC, Element.PHYSICAL), owner.unlocked);
        game.build(1, 1, 0, CELL, "RAILGUN");
    }

    @Test void customArmorPercentDoesNotRequireAnExtraHitForRoundingResidue() throws Exception {
        var json = DefenseSettings.JSON;
        ObjectNode settings = json.valueToTree(DefenseBalance.DEFAULT);
        settings.put("armorPercent", 2.5);
        var custom = new DefenseContent(TOWERS, n ->
                new Wave(new Enemy("DIMA", "Test", Element.NONE, 3, 60, 1, 60), 1, 1))
                .withBalance(json.treeToValue(settings, DefenseBalance.class));
        game.join(1, "Host");
        game.start(1, custom, true);
        game.buyOrb(1, 1, "PHYSICAL");
        game.useOrb(1, 1, 0, "PHYSICAL");
        lane = game.lanes[0];
        for (int i = 0; i < 39; i++) game.hit(0, lane, 0, 100, Element.WATER, 1);
        assertEquals(.9, lane.bosses.getFirst().hp, 1e-10);
        game.hit(0, lane, 0, 100, Element.WATER, 1);
        assertTrue(lane.bosses.isEmpty());
    }

    @Test void armorCapsBurnAndHitsIndependentlyAfterFreezeAndPreservesSmallHits() {
        game.join(1, "Host");
        game.start(1, content, true);
        lane = game.lanes[0];
        game.buyOrb(1, 1, "PHYSICAL");
        game.useOrb(1, 1, 0, "PHYSICAL");
        var combine = lane.bosses.getFirst();
        double limit = combine.maxHp() / 100;
        game.burn(combine, limit, 1, Element.FIRE);
        combine.frozenUntil = 180;
        steps(60);
        assertEquals(combine.maxHp() - limit, combine.hp);
        game.secondaryHit(0, lane, 0, limit, Element.ELECTRIC, 1, 0, 0);
        game.secondaryHit(0, lane, 0, 3.25, Element.WATER, 1, 0, 0);
        assertEquals(combine.maxHp() - 2 * limit - 6.5, combine.hp);
        steps(60);
        assertEquals(combine.maxHp() - 3 * limit - 6.5, combine.hp);
    }

    @Test void migratesPiercingSettingsAndBackfillsCombineWithoutResettingEdits(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("game.sqlite");
        String url = "jdbc:sqlite:" + file;
        org.flywaydb.core.Flyway.configure().dataSource(url, null, null).target("14").load().migrate();
        try (var c = DriverManager.getConnection(url); var s = c.prepareStatement("""
                INSERT INTO defense_balance(id, settings) VALUES (1,
                    json_set(json_remove(?, '$.elementals.PHYSICAL', '$.armorPercent'),
                        '$.elementals.FIRE.speed', 137, '$.physical[0].targets', 3,
                        '$.physical[3].effectRadius', 25, '$.physical[3].critChance', 42))
                """)) {
            s.setString(1, DefenseSettings.JSON.writeValueAsString(DefenseBalance.DEFAULT));
            s.executeUpdate();
        }
        var db = new AuthDatabase(file);
        try {
            var b = db.defenseSettings().block().balance();
            assertEquals(137, b.elementals().get(Element.FIRE).speed());
            assertEquals(42, b.physical().getLast().critChance());
            assertEquals(DefenseBalance.DEFAULT.elementals().get(Element.PHYSICAL), b.elementals().get(Element.PHYSICAL));
            assertEquals(1, b.armorPercent());
        } finally { db.close(); }
    }

    @Test void backfillsEngineerSkillsWithoutOverwritingCustomTiers(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("game.sqlite");
        new AuthDatabase(file).close();
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var s = c.createStatement()) {
            s.executeUpdate("""
                    UPDATE defense_balance SET settings=json_set(json_remove(settings, '$.engineerSkills'),
                        '$.dual.FLAMETHROWER[0].damage', 123, '$.dual.HYDROCANNON[3].effectRadius', 77)
                    """);
        }
        var db = new AuthDatabase(file);
        try {
            var b = db.defenseSettings().block().balance();
            assertEquals(DefenseBalance.DEFAULT.engineerSkills(), b.engineerSkills());
            assertEquals(123, b.dual().get(Dual.FLAMETHROWER).getFirst().damage());
            assertEquals(77, b.dual().get(Dual.HYDROCANNON).getLast().effectRadius());
        } finally { db.close(); }
    }

    @Test void backfillsOldSettingsWithoutChangingPricesOrExistingPairs(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("game.sqlite");
        new AuthDatabase(file).close();
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var s = c.createStatement()) {
            s.executeUpdate("""
                    UPDATE defense_balance SET settings=json_set(json_remove(settings, '$.physical', '$.dual.FLAMETHROWER',
                        '$.dual.CRYOCANNON', '$.dual.RAILGUN', '$.dual.HYDROCANNON', '$.orbCosts[4]', '$.orbCosts[3]'),
                        '$.dual.THERMAL[2].cost', 1234, '$.orbCosts[1]', 89)
                    """);
        }
        var db = new AuthDatabase(file);
        try {
            var b = db.defenseSettings().block().balance();
            assertEquals(List.of(100, 89, 300, 400, 500), b.orbCosts());
            assertEquals(1234, b.dual().get(Dual.THERMAL).get(2).cost());
            assertEquals(DefenseBalance.DEFAULT.physical(), b.physical());
            assertEquals(DefenseBalance.DEFAULT.dual().get(Dual.RAILGUN), b.dual().get(Dual.RAILGUN));
        } finally { db.close(); }
    }
}
