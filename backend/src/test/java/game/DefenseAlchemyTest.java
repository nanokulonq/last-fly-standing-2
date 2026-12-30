package game;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static game.TowerDefense.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseAlchemyTest {
    private static final int CELL = CELLS.indexOf(new Cell(809, 395));
    private static final Enemy ENEMY = new Enemy("ANDREY", "Test", Element.NONE, 100000, 1, 1, 60);
    private final DefenseContent content = new DefenseContent(TOWERS, n -> new Wave(ENEMY, 10, 60));
    private final TowerDefense game = new TowerDefense(content);
    private Lane lane;
    private Member first, second;

    @BeforeEach void start() {
        game.join(1, "Host");
        game.join(2, "Ally");
        game.chooseClass(1, "ALCHEMIST");
        game.start(1, content, true);
        first = game.members.get(1);
        second = game.members.get(2);
        lane = game.lanes[0];
        lane.enemies = new Creep[40];
    }

    private Creep at(int x, double bounty) {
        Creep c = new Creep(ENEMY, 0, ROUTES.getFirst(), lane.nextId++, 1, bounty);
        c.x = CELLS.get(CELL).x() + x;
        c.y = CELLS.get(CELL).y();
        c.attackAt = 9999;
        lane.enemies[lane.size++] = c;
        lane.occupiedSlots++;
        return c;
    }

    private Turret build(String id) {
        first.unlocked.addAll(EnumSet.allOf(Element.class));
        game.build(1, game.epoch, 0, CELL, id);
        return lane.towers[CELL];
    }

    private void steps(int count) {
        for (int i = 0; i < count; i++) game.step();
    }

    private void customGold() throws Exception {
        var rates = new DefenseBalance.AlchemyGold(List.of(0, 120, 180, 230), List.of(3, 8, 12, 16),
                List.of(30, 45, 70, 95), List.of(1, 2, 4, 7), List.of(10, 25, 30, 35));
        var json = DefenseSettings.JSON.valueToTree(DefenseBalance.DEFAULT);
        ((com.fasterxml.jackson.databind.node.ObjectNode) json).set("alchemyGold", DefenseSettings.JSON.valueToTree(rates));
        game.surrender(1);
        game.start(1, content.withBalance(DefenseSettings.JSON.treeToValue(json, DefenseBalance.class)), true);
        lane = game.lanes[0];
        lane.enemies = new Creep[40];
    }

    @Test void customMarkAndStatueKeepTheirTriggerLevelsAfterSale() throws Exception {
        customGold();
        var c = at(30, 2.5);
        build("NEUTRAL_BASIC");
        game.upgrade(1, game.epoch, 0, CELL, 1);
        steps(1);
        game.sell(1, game.epoch, 0, CELL, 2);
        build("STATUE");
        game.upgrade(1, game.epoch, 0, CELL, 1);
        game.upgrade(1, game.epoch, 0, CELL, 2);
        steps(97);
        game.sell(1, game.epoch, 0, CELL, 3);
        game.hit(0, lane, 0, c.hp, Element.FIRE, 2);
        assertEquals(2.5 * (.5 + 1.2 + .7), first.goldEarned, 1e-9);
        assertEquals(1.25, second.goldEarned);
    }

    @Test void crucibleUpgradeKeepsEarnedSecondsAndPassesRateToMoltenPool() throws Exception {
        customGold();
        var c = at(30, 100);
        build("CRUCIBLE");
        steps(60);
        game.upgrade(1, game.epoch, 0, CELL, 1);
        steps(61);
        game.sell(1, game.epoch, 0, CELL, 2);
        game.hit(0, lane, 0, c.hp, Element.FIRE, 2);
        assertEquals(50 + 3 + 8, first.goldEarned);
        lane.fields.flushMolten();
        var next = at(50, 100);
        steps(61);
        game.hit(0, lane, lane.size - 1, next.hp, Element.FIRE, 2);
        assertEquals(100 + 3 + 8 + 8, first.goldEarned);
    }

    @Test void electrolysisAppliesEachHitRateToTheWholeChainWithinFiveHits() throws Exception {
        customGold();
        game.spawnAt = 600;
        at(10, 100).hp = 200000;
        at(30, 100).hp = 200000;
        build("ELECTROLYSIS");
        steps(1);
        for (int level = 1; level < 4; level++) game.upgrade(1, game.epoch, 0, CELL, level);
        steps(300);
        assertEquals(2 * (1 + 4 * 7), first.goldEarned);
    }

    @Test void mintUsesTheLevelAtTheTenthCharge() throws Exception {
        customGold();
        build("MINT");
        for (int i = 0; i < 10; i++) {
            if (i == 9) game.upgrade(1, game.epoch, 0, CELL, 1);
            at(0, 3);
            game.hit(0, lane, i, ENEMY.hp(), Element.FIRE, 2);
        }
        assertEquals(15 + 7.5, first.goldEarned);
    }

    @Test void legacyGoldDefaultsPreserveSavedTierEdits(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("game.sqlite");
        new AuthDatabase(file).close();
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var s = c.createStatement()) {
            s.executeUpdate("""
                    UPDATE defense_balance SET settings=json_set(json_remove(settings, '$.alchemyGold'),
                        '$.neutral[2].cost', 456, '$.dual.MINT[3].damage', 987)
                    """);
        }
        var db = new AuthDatabase(file);
        try {
            var balance = db.defenseSettings().block().balance();
            assertEquals(DefenseBalance.DEFAULT.alchemyGold(), balance.alchemyGold());
            assertEquals(456, balance.neutral().get(2).cost());
            assertEquals(987, balance.dual().get(Dual.MINT).get(3).damage());
        } finally { db.close(); }
    }

    @Test void greedyMentorJumpsOnceBeforeUnlockingOnlyAlchemyForSummoner() {
        assertEquals(EnumSet.of(Element.NEUTRAL), first.unlocked);
        for (var orb : List.of("FIRE", "WATER", "NEUTRAL", "FROST", "PHYSICAL")) game.buyOrb(2, 1, orb);
        game.useOrb(2, 1, 2, "NEUTRAL");
        var boss = lane.enemies[0];
        assertTrue(boss.boss(Element.NEUTRAL));
        assertEquals(Element.NEUTRAL, boss.summon.element());
        assertEquals(.5, Element.NEUTRAL.multiplier(boss.type.element()));
        assertEquals(1, Element.WATER.multiplier(boss.type.element()));
        var start = boss.route.getFirst();
        game.hit(0, lane, 0, boss.hp, Element.WATER, 1);
        assertSame(boss, lane.enemies[0]);
        assertEquals(boss.maxHp() * .15, boss.hp, .001);
        assertEquals(3 * TILE, boss.travelTenths / 10 * Engine.DT * boss.type.speed(), .001);
        assertNotEquals(start.x(), boss.x); // The jump crossed the first bend.
        assertEquals(start.y(), game.frame(true).enemies().getFirst().rewind().y());
        assertTrue(second.summoned.contains(Element.NEUTRAL));
        assertFalse(second.unlocked.contains(Element.NEUTRAL));
        game.hit(0, lane, 0, boss.hp, Element.PHYSICAL, 1);
        assertTrue(lane.bosses.isEmpty());
        assertEquals(EnumSet.of(Element.ELECTRIC, Element.NEUTRAL), second.unlocked);
        game.build(2, 1, 0, CELL, "ELECTROLYSIS");
        assertThrows(IllegalArgumentException.class, () -> game.build(2, 1, 0, CELL + 1, "CRUCIBLE"));
    }

    private Creep mentor() {
        game.buyOrb(2, 1, "NEUTRAL");
        game.useOrb(2, 1, 0, "NEUTRAL");
        return lane.enemies[0];
    }

    private void checkHit(Element element, double expected) {
        var boss = lane.enemies[0];
        double before = boss.hp;
        game.secondaryHit(0, lane, 0, 100, element, 1, 0, 0);
        assertEquals(expected, before - boss.hp, .001);
    }

    @Test void adaptationCountsConsecutiveHitsAndRefreshesEachElementIndependently() {
        mentor();
        checkHit(Element.WATER, 100);
        checkHit(Element.WATER, 100);
        checkHit(Element.PHYSICAL, 100);
        for (int i = 0; i < 15; i++) checkHit(Element.WATER, 100 - 15 * Math.min(4, i / 3));
        checkHit(Element.NEUTRAL, 50);
        for (int i = 0; i < 3; i++) checkHit(Element.FIRE, 100);
        game.tick = 599;
        checkHit(Element.WATER, 40);
        game.tick = 600;
        checkHit(Element.FIRE, 100);
        assertEquals(java.util.Map.of(Element.WATER, 60), game.frame(true).enemies().getFirst().resistance());
        game.tick = 1199;
        checkHit(Element.WATER, 100);
        assertTrue(game.frame(false).enemies().getFirst().resistance().isEmpty());
    }

    @Test void pulseLocksNearbyTowersOnDamageAndRespectsLongerLocksAndCooldown() {
        var boss = mentor();
        var near = build("FIRE_BASIC");
        game.build(1, 1, 0, CELL - 1, "FIRE_BASIC");
        boss.x = CELLS.get(CELL).x() + TILE;
        boss.y = CELLS.get(CELL).y();
        game.tick = 1;
        game.hit(0, lane, 0, 0, Element.FIRE, 1);
        assertEquals(0, near.disabledUntil);
        checkHit(Element.NEUTRAL, 50);
        assertEquals(61, near.disabledUntil);
        assertEquals(0, lane.towers[CELL - 1].disabledUntil);
        assertEquals(TILE, game.shots.getFirst().burst());
        game.tick = 300;
        checkHit(Element.PHYSICAL, 100);
        assertEquals(61, near.disabledUntil);
        lane.towers[CELL - 1].disabledUntil = 450;
        boss.x -= TILE;
        game.tick++;
        checkHit(Element.PHYSICAL, 100);
        assertEquals(361, near.disabledUntil);
        assertEquals(450, lane.towers[CELL - 1].disabledUntil);
    }

    @Test void lethalBurnJumpsToExitWithoutPassingItOrAttackingImmediately() {
        var boss = mentor();
        double end = boss.route.getLast().distance();
        boss.travelTenths = (end - 150) * 10 / (boss.type.speed() * Engine.DT);
        game.burn(boss, boss.hp, 1, Element.FIRE);
        steps(60);
        assertEquals(boss.route.getLast().y(), boss.y);
        assertEquals(game.tick + 60, boss.attackAt);
        assertEquals(boss.maxHp() * .15, boss.hp, .001);
        steps(60);
        assertTrue(second.unlocked.contains(Element.NEUTRAL));
        assertEquals(GOAL_HP, lane.hp);
    }

    @Test void existingFireEditsSurviveMentorDefaults(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("game.sqlite");
        new AuthDatabase(file).close();
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var s = c.createStatement()) {
            s.executeUpdate("""
                    UPDATE defense_balance SET settings=json_set(json_remove(settings, '$.elementals.NEUTRAL',
                        '$.mentorSkills'), '$.elementals.FIRE.speed', 137)
                    """);
        }
        var db = new AuthDatabase(file);
        try {
            var b = db.defenseSettings().block().balance();
            assertEquals(137, b.elementals().get(Element.FIRE).speed());
            assertEquals(DefenseBalance.DEFAULT.elementals().get(Element.NEUTRAL), b.elementals().get(Element.NEUTRAL));
            assertEquals(DefenseBalance.DEFAULT.mentorSkills(), b.mentorSkills());
        } finally { db.close(); }
    }

    @Test void marksCountDistinctOwnersUntilEachExpires() {
        var c = at(30, 10);
        DefenseAlchemy.mark(c, 0, 1, 2);
        DefenseAlchemy.mark(c, 0, 1, 1);
        assertEquals(1, game.frame(false).enemies().getFirst().marked());
        game.tick = 20;
        DefenseAlchemy.mark(c, game.tick, 2, 1);
        assertEquals(2, game.frame(true).enemies().getFirst().marked());
        game.tick = 300;
        assertEquals(1, game.frame(false).enemies().getFirst().marked());
        game.tick = 320;
        assertEquals(0, game.frame(true).enemies().getFirst().marked());
    }

    @Test void marksPayEachOwnerFromTheFullBountyBeforeSharingOrRoadmap() {
        var c = at(30, 10);
        DefenseAlchemy.mark(c, game.tick, 1, 2);
        game.hit(0, lane, 0, c.hp, Element.FIRE, 2);
        assertEquals(15, first.goldEarned);
        assertEquals(5, second.goldEarned);

        var both = at(30, 10);
        DefenseAlchemy.mark(both, game.tick, 1, 2);
        DefenseAlchemy.mark(both, game.tick, 2, 2);
        game.hit(0, lane, 1, both.hp, Element.FIRE, 1);
        assertEquals(15 + 15, first.goldEarned);
        assertEquals(5 + 15, second.goldEarned);

        second.items.slots[6] = DefenseItems.Reward.ROADMAP;
        game.moveItem(2, game.epoch, 6, 0, "ROADMAP", "");
        var boosted = at(30, 10);
        DefenseAlchemy.mark(boosted, game.tick, 1, 2);
        game.hit(0, lane, 2, boosted.hp, Element.FIRE, 2);
        assertEquals(30 + 20, first.goldEarned);
        assertEquals(20 + 10, second.goldEarned);
    }

    @Test void marksRefreshPerOwnerAndStackWithGoldRushAndOrdinaryKill() {
        var c = at(50, 100);
        build("NEUTRAL_BASIC");
        steps(1);
        assertEquals(1, game.frame(true).enemies().getFirst().marked());
        game.sell(1, 1, 0, CELL, 1);
        var tier = DefenseBalance.DEFAULT.dual().get(Dual.CRUCIBLE).getFirst();
        DefenseAlchemy.ignite(game, c, tier, 1, 1, 1);
        steps(120);
        DefenseAlchemy.mark(c, game.tick, 1, 3);
        DefenseAlchemy.mark(c, game.tick, 1, 1);
        DefenseAlchemy.mark(c, game.tick, 2, 4);
        int gold = first.gold;
        assertEquals(50, game.hit(0, lane, 0, c.hp, Element.FIRE, 2));
        assertEquals(gold + 50 + 160, first.gold);
        assertEquals(TRAINING_GOLD + 50 + 200, second.gold);
        var expired = at(40, 100);
        DefenseAlchemy.mark(expired, 1, 1, 1);
        assertEquals(1, DefenseAlchemy.markCount(expired, 300));
        assertEquals(0, DefenseAlchemy.markCount(expired, 301));
    }

    @Test void cruciblePoolsUseTheirOwnDamageAndKeepShotPowerAcrossDeaths() {
        var tier = new DefenseBalance.ComboLevel(80, 1, 380, 1000, 150, 14, 60);
        Creep source = at(0, 100);
        DefenseAlchemy.ignite(game, source, tier, 1, 1.5, 1);
        assertEquals(90, source.burnDamage);
        game.hit(0, lane, 0, source.hp, Element.FIRE, 2);
        lane.fields.flushMolten();
        Creep next = at(130, 100);
        Creep last = at(260, 100);
        steps(61);
        assertEquals(ENEMY.hp() - 21, next.hp);
        assertEquals(0, last.nextBurn);
        game.hit(0, lane, 1, next.hp, Element.FIRE, 2);
        lane.fields.flushMolten();
        steps(61);
        assertEquals(ENEMY.hp() - 21, last.hp);
        assertEquals(1, last.burnOwner);
    }

    @Test void migratesCruciblePoolDamageFromEachSavedBurnOnlyOnce(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("game.sqlite");
        String url = "jdbc:sqlite:" + file;
        org.flywaydb.core.Flyway.configure().dataSource(url, null, null).target("17").load().migrate();
        var saved = DefenseSettings.JSON.valueToTree(DefenseBalance.DEFAULT);
        var levels = saved.get("dual").get("CRUCIBLE");
        for (int i = 0; i < 4; i++)
            ((com.fasterxml.jackson.databind.node.ObjectNode) levels.get(i)).put("skillDamage", 0).put("burnDamage", 27 + i);
        try (var c = DriverManager.getConnection(url);
             var insert = c.prepareStatement("INSERT INTO defense_balance(id, settings) VALUES (1, ?)")) {
            insert.setString(1, saved.toString());
            insert.executeUpdate();
        }
        var db = new AuthDatabase(file);
        try {
            var tiers = db.initialDefenseSettings.balance().dual().get(Dual.CRUCIBLE);
            assertEquals(List.of(27, 28, 29, 30), tiers.stream().map(DefenseBalance.ComboLevel::skillDamage).toList());
        } finally { db.close(); }
        try (var c = DriverManager.getConnection(url); var s = c.createStatement()) {
            s.executeUpdate("UPDATE defense_balance SET settings=json_set(settings, '$.dual.CRUCIBLE[0].skillDamage', 0)");
        }
        var reopened = new AuthDatabase(file);
        try {
            var tier = reopened.initialDefenseSettings.balance().dual().get(Dual.CRUCIBLE).getFirst();
            assertEquals(27, tier.burnDamage());
            assertEquals(0, tier.skillDamage());
        } finally { reopened.close(); }
    }

    @Test void crucibleBurnPaysAtExpiryAndLeavesAPoolEvenAfterSale() {
        Creep c = at(30, 100);
        Creep outside = at(200, 100);
        build("CRUCIBLE");
        steps(1);
        assertEquals(61, c.nextBurn);
        assertEquals(0, outside.nextBurn);
        game.sell(1, 1, 0, CELL, 1);
        int gold = first.gold;
        c.hp = 180;
        steps(180);
        assertNull(lane.enemies[0]);
        assertEquals(gold + 50 + 15, first.gold);
        assertEquals(50, second.goldEarned);
        assertEquals(Dual.CRUCIBLE, game.frame(true).zones().getFirst().type());
        outside.x -= 100;
        steps(1);
        assertEquals(242, outside.nextBurn);
    }

    @Test void statueRespectsStunImmunityAndShattersOnAnAllyKill() {
        Creep c = at(50, 100), neighbor = at(120, 100);
        build("STATUE");
        steps(73);
        assertEquals(4, c.gilding);
        c.attackAt = 0;
        c.advance(game.tick);
        assertEquals(8, c.travelTenths);
        c.attackAt = 9999;
        c.x = CELLS.get(CELL).x() + 50;
        c.y = CELLS.get(CELL).y();
        steps(24);
        assertEquals(game.tick + 90, c.stunUntil);
        assertTrue(game.frame(true).enemies().getFirst().golden());
        int gold = first.gold;
        game.hit(0, lane, 0, c.hp, Element.ELECTRIC, 2);
        game.resolveShards(0, lane);
        assertEquals(gold + 50 + 50, first.gold);
        assertEquals(ENEMY.hp() - 300, neighbor.hp);
        assertEquals(TRAINING_GOLD + 50, second.gold);
        neighbor.stun(game.tick);
        steps(120);
        assertEquals(0, neighbor.statueUntil);
    }

    @Test void lightningExtractsOnlyFiveTimesPerPlayerWithoutStunningOrConsumingKills() {
        for (int i = 1; i <= 6; i++) at(50 * i, 100);
        build("ELECTROLYSIS");
        int gold = first.gold;
        steps(1);
        assertEquals(4, game.shots.getLast().links().size());
        assertEquals(0, lane.enemies[0].stunUntil);
        assertEquals(gold + 50, first.gold);
        assertEquals(ENEMY.hp(), lane.enemies[5].hp);
        for (int i = 0; i < 10; i++) {
            DefenseAlchemy.extract(game, lane.enemies[0], 1, 1);
            DefenseAlchemy.extract(game, lane.enemies[0], 2, 1);
        }
        game.hit(0, lane, 0, ENEMY.hp(), Element.FIRE, 2);
        assertEquals(gold + 50 + 90, first.gold);
        assertEquals(TRAINING_GOLD + 50 + 50, second.gold);
    }

    @Test void overlappingAcidCountsOnceLingersAndMultipliesFreeze() {
        var c = at(50, 100);
        build("ACID");
        steps(31);
        assertEquals(ENEMY.hp() - 45 - 27.5, c.hp);
        steps(90);
        assertEquals(2, c.corrosion);
        steps(240);
        assertEquals(6, c.corrosion);
        c.x += 1000;
        c.frozenUntil = 1000;
        steps(180);
        double hp = c.hp;
        game.hit(0, lane, 0, 100, Element.WATER, 2);
        assertEquals(hp - 260, c.hp, .00001);
        steps(1);
        game.hit(0, lane, 0, 100, Element.WATER, 2);
        assertEquals(hp - 460, c.hp, .00001);
        assertEquals(0, game.frame(true).enemies().getFirst().corrosion());
    }

    @Test void mintKeepsChargesUntilNearestTargetAndPulsesThroughExpiry() {
        var mint = build("MINT");
        for (int i = 0; i < 10; i++) at(mint.type.range(), 2);
        for (int i = 0; i < 9; i++) game.hit(0, lane, i, ENEMY.hp(), Element.FIRE, 2);
        steps(2);
        assertTrue(game.shots.isEmpty());
        assertEquals(9, game.snapshot("ABCDEF").areas().getFirst().towers().getFirst().metal());
        game.upgrade(1, 1, 0, CELL, 1);
        int gold = first.gold;
        game.hit(0, lane, 9, ENEMY.hp(), Element.FIRE, 2);
        assertEquals(gold + 1 + 4, first.gold);
        assertEquals(TRAINING_GOLD + 10, second.gold);
        steps(2);
        var outside = at(mint.type.range() + 1, 2);
        steps(2);
        assertEquals(10, game.snapshot("ABCDEF").areas().getFirst().towers().getFirst().metal());
        assertTrue(game.frame(true).zones().isEmpty());
        assertTrue(game.shots.isEmpty());

        var edge = at(200, 2);
        var nearest = at(50, 2);
        var beyond = at(201, 2);
        steps(1);
        assertEquals(1, game.shots.size());
        assertEquals(0, mint.pendingPools);
        var zone = game.frame(false).zones().getFirst();
        assertEquals(Dual.MINT, zone.type());
        assertEquals(nearest.x, zone.x());
        assertEquals(nearest.y, zone.y());
        assertEquals(game.tick + 600, zone.until());
        assertTrue(game.frame(false).zones().isEmpty());
        assertEquals(zone, game.frame(true).zones().getFirst());

        int damage = mint.type.damage();
        game.sell(1, 1, 0, CELL, 2);
        steps(29);
        assertEquals(ENEMY.hp(), nearest.hp);
        steps(1);
        assertEquals(ENEMY.hp() - damage, nearest.hp);
        assertEquals(nearest.hp, edge.hp);
        assertEquals(ENEMY.hp(), beyond.hp);
        nearest.x += 300;
        beyond.x -= 2;
        steps(569);
        assertEquals(ENEMY.hp() - 19 * damage, edge.hp);
        steps(1);
        assertEquals(ENEMY.hp() - 20 * damage, edge.hp);
        assertEquals(ENEMY.hp() - 19 * damage, beyond.hp);
        assertEquals(ENEMY.hp() - damage, nearest.hp);
        assertEquals(ENEMY.hp(), outside.hp);
        assertTrue(game.frame(true).zones().isEmpty());
        steps(30);
        assertEquals(ENEMY.hp() - 20 * damage, edge.hp);
    }

    @Test void migratedMintUsesSavedDamageAndCustomPoolTiming(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("game.sqlite");
        String url = "jdbc:sqlite:" + file;
        org.flywaydb.core.Flyway.configure().dataSource(url, null, null).target("15").load().migrate();
        try (var c = DriverManager.getConnection(url); var s = c.prepareStatement("""
                INSERT INTO defense_balance(id, settings) VALUES (1,
                    json_set(json_remove(?, '$.mintPool'), '$.dual.MINT[0].damage', 123,
                        '$.dual.MINT[0].effectRadius', 24, '$.dual.MINT[0].skillDamage', 50))
                """)) {
            s.setString(1, DefenseSettings.JSON.writeValueAsString(DefenseBalance.DEFAULT));
            s.executeUpdate();
        }
        var db = new AuthDatabase(file);
        try {
            var balance = db.defenseSettings().block().balance();
            assertEquals(DefenseBalance.DEFAULT.mintPool(), balance.mintPool());
            var tier = balance.dual().get(Dual.MINT).getFirst();
            assertEquals(150, tier.effectRadius());
            assertEquals(0, tier.skillDamage());
            var pool = new DefenseBalance.MintPool(.3, 1);
            var json = DefenseSettings.JSON.valueToTree(balance);
            ((com.fasterxml.jackson.databind.node.ObjectNode) json).putPOJO("mintPool", pool);
            var custom = DefenseSettings.JSON.treeToValue(json, DefenseBalance.class);
            game.surrender(1);
            game.start(1, content.withBalance(custom), true);
            lane = game.lanes[0];
            lane.enemies = new Creep[40];
            var mint = build("MINT");
            mint.pendingPools = 1;
            var target = at(10, 7);
            target.hp = 369;
            int gold = first.gold;
            steps(18);
            assertEquals(369, target.hp);
            steps(1);
            assertEquals(246, target.hp);
            steps(36);
            assertEquals(gold + 3, first.gold);
            assertEquals(3.5, second.goldEarned);
            steps(6);
            assertTrue(game.frame(true).zones().isEmpty());
        } finally { db.close(); }
    }

    @Test void overlappingMintsShareOneChargePerPlayerAndReleaseSoldCells() {
        var closest = build("MINT");
        game.build(1, 1, 0, CELL + 1, "MINT");
        second.unlocked.addAll(first.unlocked);
        game.build(2, 1, 0, CELL - 1, "MINT");
        for (int i = 0; i < 2; i++) {
            at(0, 100);
            game.hit(0, lane, i, ENEMY.hp(), Element.FIRE, 2);
            if (i == 0) game.sell(1, 1, 0, CELL, 1);
        }
        assertEquals(1, closest.metal);
        assertEquals(1, lane.towers[CELL + 1].metal);
        assertEquals(2, lane.towers[CELL - 1].metal);
    }

    @Test void goldRushCountsBurningTimeOnlyAndCapsIndependentlyOfSharedBurnDamage() {
        Creep c = at(0, 100);
        var tier = DefenseBalance.DEFAULT.dual().get(Dual.CRUCIBLE).getFirst();
        for (int tick : List.of(1, 100, 400, 580, 760)) {
            game.tick = tick;
            DefenseAlchemy.ignite(game, c, tier, 1, 1, 1);
        }
        game.tick = 810;
        DefenseAlchemy.ignite(game, c, tier, 2, .5, 1);
        assertEquals(1, c.burnOwner);
        game.tick = 1010;
        game.hit(0, lane, 0, ENEMY.hp(), Element.FIRE, 1);
        assertEquals(TRAINING_GOLD + 50 + 50, first.gold);
        assertEquals(TRAINING_GOLD + 50 + 15, second.gold);
    }

    @Test void addsTiersAndFifthPriceToExistingSettings(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("game.sqlite");
        new AuthDatabase(file).close();
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var s = c.createStatement()) {
            s.executeUpdate("""
                    UPDATE defense_balance SET settings=json_set(json_remove(settings, '$.neutral', '$.dual.ACID',
                        '$.dual.CRUCIBLE', '$.dual.MINT', '$.dual.STATUE', '$.dual.ELECTROLYSIS', '$.orbCosts[4]'),
                        '$.dual.THERMAL[2].cost', 1234, '$.orbCosts[3]', 87)
                    """);
        }
        var db = new AuthDatabase(file);
        try {
            var b = db.defenseSettings().block().balance();
            assertEquals(List.of(100, 200, 300, 87, 500), b.orbCosts());
            assertEquals(1234, b.dual().get(Dual.THERMAL).get(2).cost());
            assertEquals(DefenseBalance.DEFAULT.neutral(), b.neutral());
            assertEquals(4, b.dual().get(Dual.MINT).size());
        } finally { db.close(); }
    }
}
