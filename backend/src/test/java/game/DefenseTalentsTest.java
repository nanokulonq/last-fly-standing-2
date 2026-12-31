package game;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.sql.DriverManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static game.DefenseContent.*;
import static game.DefenseItems.Reward.*;
import static game.DefenseMap.*;
import static game.DefenseTalents.Path.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseTalentsTest {
    private static final int CELL = CELLS.indexOf(new Cell(809, 395));
    private static final double HP = 10_000_000;
    private final DefenseContent content = new DefenseContent(TOWERS, n ->
            new Wave(new Enemy("ANDREY", "Andrey", Element.NONE, HP, 60, 1, 60), 10, 1, 1, true));
    private final TowerDefense game = new TowerDefense(content);
    private TowerDefense.Member me;
    private TowerDefense.Lane lane;

    DefenseTalentsTest() { start(content); }

    private void start(DefenseContent rules) {
        if (game.members.isEmpty()) {
            game.join(1, "One", 101);
            game.join(2, "Two", 102);
        } else game.surrender(1);
        game.start(1, rules, true);
        me = game.members.get(1);
        me.unlocked.addAll(Element.STRONG_AGAINST.keySet());
        me.unlocked.add(Element.PHYSICAL);
        me.unlocked.add(Element.NEUTRAL);
        lane = game.lanes[0];
        steps(OPENING_TICKS + 10);
    }

    private void steps(int count) { while (count-- > 0) game.step(); }
    private void choose(String value) { game.talent(1, game.epoch, "choose", value, -1); }
    private void path(DefenseTalents.Path path) {
        game.wave = 35;
        choose(path.branch.name());
        choose(path.name());
    }

    private TowerDefense.Turret build(int cell, Element e) {
        game.build(1, game.epoch, 0, cell, e.name() + "_BASIC");
        return lane.towers[cell];
    }

    private void designate(int cell, String action) { game.talent(1, game.epoch, action, "", cell); }

    @Test void thresholdsExclusivityAutomaticUnlockAndReplay() {
        assertThrows(IllegalArgumentException.class, () -> choose("DEFENSE"));
        game.wave = 10;
        choose("DEFENSE");
        assertEquals(125, lane.hp);
        assertThrows(IllegalArgumentException.class, () -> choose("GUARDIAN"));
        assertThrows(IllegalArgumentException.class, () -> game.talent(2, 1, "choose", "DEFENSE", -1));
        game.wave = 20;
        assertThrows(IllegalArgumentException.class, () -> choose("HUNTER"));
        choose("GUARDIAN");
        assertEquals(175, lane.maxHp);
        assertFalse(me.talents.ultimate);
        game.wave = 34;
        game.spawnAt = game.tick + 1;
        game.step();
        assertTrue(me.talents.ultimate);
        assertEquals(127, lane.hp);
        assertFalse(lane.strike(15, game.tick, game.wave));
        assertEquals(127, lane.hp);
        assertFalse(lane.strike(200, game.tick, game.wave));
        assertEquals(31, lane.hp);
        assertFalse(lane.strike(300, game.tick + 600, game.wave));
        assertTrue(lane.strike(31, game.tick + 601, game.wave));
        game.surrender(1);
        game.reset(1, true);
        assertNull(me.talents.branch);
        assertEquals(100, game.lanes[0].hp);
        assertThrows(IllegalArgumentException.class, () -> game.talent(1, 1, "choose", "MAGIC", -1));
    }

    @ParameterizedTest
    @CsvSource({"5,39,true", "5,40,false", "2,37,false"})
    void fortressRequiresBothAChargeAndTheNextEligibleWave(int cooldown, int next, boolean falls) throws Exception {
        ObjectNode draft = DefenseSettings.JSON.valueToTree(DefenseBalance.DEFAULT);
        ((ObjectNode) draft.path("talents")).put("saves", 2).put("saveCooldownWaves", cooldown);
        start(content.withBalance(DefenseSettings.JSON.treeToValue(draft, DefenseBalance.class)));
        path(GUARDIAN);
        assertFalse(lane.strike(500, game.tick, game.wave));
        assertEquals(35 + cooldown, game.snapshot("ROOM").areas().getFirst().nextSaveWave());
        game.wave = next;
        assertEquals(falls, lane.strike(500, lane.lockUntil + 1, game.wave));
        assertEquals(falls ? 1 : 2, lane.saved);
        if (!falls) {
            assertEquals(0, game.snapshot("ROOM").areas().getFirst().nextSaveWave());
            assertTrue(lane.strike(500, lane.lockUntil + 1, next + cooldown));
        }
        game.surrender(1);
        game.reset(1, true);
        assertEquals(0, game.lanes[0].saved);
        assertEquals(0, game.lanes[0].nextSaveWave);
    }

    @Test void existingTalentSettingsGainCooldownWithoutChangingSaves(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("game.sqlite");
        new AuthDatabase(file).close();
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var s = c.createStatement()) {
            s.executeUpdate("UPDATE defense_balance SET settings=json_set(json_remove(settings, "
                    + "'$.talents.saveCooldownWaves'), '$.talents.saves', 4)");
        }
        var db = new AuthDatabase(file);
        try {
            var talents = db.initialDefenseSettings.balance().talents();
            assertEquals(5, talents.saveCooldownWaves());
            assertEquals(4, talents.saves());
        } finally { db.close(); }
    }

    @Test void bankerStacksAndOnlyMultipliesThePersonalShare() {
        path(BANKER);
        me.items.slots[0] = COIN;
        assertEquals(6, me.interestPercent());
        assertEquals(720, me.interval(900));
        assertEquals(3, me.talents.capital(2_000_000));
        assertEquals(1.01, me.talents.capital(9999));
        game.payTeam(0, 200);
        assertEquals(115, me.goldEarned, 1e-8);
        assertEquals(100, game.members.get(2).goldEarned);
        for (int i = 1; i <= 5; i++) {
            double before = me.goldEarned;
            double expected = (3_000 + (50_000 + before) * .03) * (i == 5 ? 2 : 1);
            me.interestStart = game.tick - 719;
            game.step();
            assertEquals(expected, me.goldEarned - before, 1e-7);
        }
    }

    @Test void monopolyRoundsOnlyOnceAndFreeLevelsDoNotEnterTheLedger() {
        path(ENTREPRENEUR);
        me.items.slots[0] = DEPOSITS;
        double deposits = 1 - me.settings.discount() / 100.0;
        var first = build(0, Element.FIRE);
        assertEquals(2, first.level);
        assertEquals(0, me.talents.upgrades);
        assertEquals(Math.round(175 * .85 * deposits), first.invested);
        game.upgrade(1, 1, 0, 0, 2);
        game.upgrade(1, 1, 0, 0, 3);
        var second = build(1, Element.FIRE);
        game.upgrade(1, 1, 0, 1, 1);
        assertTrue(me.talents.coupon);
        int cost = second.invested;
        game.upgrade(1, 1, 0, 1, 2);
        assertEquals(cost + Math.round(2500 * .85 * deposits * .75), second.invested);
        assertFalse(me.talents.coupon);
        assertEquals(second.invested * .9, second.refund(lane));
    }

    @Test void factoryReservesAnExplicitCopyThroughFailedOrders() {
        path(PRODUCTION);
        for (int i = 0; i < 4; i++) build(i, Element.FIRE);
        assertEquals(1, me.talents.freeBuilds);
        assertThrows(IllegalArgumentException.class, () -> game.build(1, 1, 0, 0, "FIRE_BASIC", true));
        game.build(1, 1, 0, 4, "WATER_BASIC", true);
        assertEquals(0, me.talents.builds);
        assertEquals(0, lane.towers[4].refund(lane));
        assertEquals(1.1 * 1.05, me.talents.speed(lane.towers[4], CELLS.get(4), game.tick));
        game.upgrade(1, 1, 0, 4, 1);
        assertEquals(Math.round(700 * .75) * .8, lane.towers[4].refund(lane));
        assertThrows(IllegalArgumentException.class, () -> game.build(1, 1, 0, 5, "FIRE_BASIC", true));
    }

    @Test void favoritesAreFifoAndLegendaryUsesTheSavedFourthTier() throws Exception {
        ObjectNode draft = DefenseSettings.JSON.valueToTree(DefenseBalance.DEFAULT);
        ((ObjectNode) draft.path("electric").get(3)).put("damage", 105);
        start(content.withBalance(DefenseSettings.JSON.treeToValue(draft, DefenseBalance.class)));
        path(GUNSMITH);
        for (int i = 0; i < 4; i++) {
            build(i, Element.ELECTRIC);
            designate(i, "favorite");
        }
        assertThrows(IllegalArgumentException.class, () -> designate(0, "legendary"));
        designate(1, "legendary");
        assertThrows(IllegalArgumentException.class, () -> designate(2, "legendary"));
        assertEquals(1050, lane.towers[1].direct(game.snapshot("ROOM").rules().balance()));
        game.wave++;
        designate(2, "legendary");
        assertFalse(lane.towers[1].legendary());
        assertTrue(lane.towers[2].legendary());
        lane.towers[2].disable(game.tick, 220);
        assertEquals(game.tick + 100, lane.towers[2].disabledUntil);
    }

    @ParameterizedTest
    @CsvSource({"ELECTRIC,16", "FROST,10", "NEUTRAL,3", "PHYSICAL,5", "WATER,1"})
    void legendaryShotsUseDistinctTargetsAndScheduledWaves(Element e, int hits) {
        path(GUNSMITH);
        build(CELL, e);
        designate(CELL, "favorite");
        designate(CELL, "legendary");
        game.step();
        assertEquals(hits, java.util.Arrays.stream(lane.enemies).filter(c -> c != null && c.hp < HP).count());
        if (e == Element.WATER) {
            assertEquals(3, lane.floods.size());
            game.sell(1, 1, 0, CELL, 1);
            steps(90);
            assertEquals(HP - 3 * 17200 * 10 * 1.4 * .5, lane.enemies[2].hp, .001);
        }
    }

    @Test void legendaryFireWaitsForDeathAndExplodesForFivePercentOfTheBurningVictim() {
        path(GUNSMITH);
        build(CELL, Element.FIRE);
        designate(CELL, "favorite");
        designate(CELL, "legendary");
        steps(19);
        var neighbor = lane.enemies[2];
        assertEquals(HP, neighbor.hp);
        assertTrue(neighbor.nextBurn > 0);
        lane.enemies[0].hp = 1;
        game.hit(0, lane, 0, 2, Element.PHYSICAL, 2);
        game.resolveShards(0, lane);
        assertEquals(HP * .95, neighbor.hp, .001);
    }

    @Test void chaosUsesOnlyPersonalHitsAndDoesNotCascadeLightning() {
        path(ELEMENTS);
        game.hit(0, lane, 0, 1, Element.FIRE, 1);
        game.hit(0, lane, 0, 1, Element.WATER, 2);
        game.hit(0, lane, 0, 1, Element.ELECTRIC, 1);
        assertTrue(lane.reactions.isEmpty());
        game.hit(0, lane, 0, 1, Element.WATER, 1);
        game.resolveShards(0, lane);
        assertEquals(0, lane.enemies[0].distance());
        steps(300);
        game.hit(0, lane, 0, 1, Element.FIRE, 1);
        game.hit(0, lane, 0, 1, Element.WATER, 1);
        game.hit(0, lane, 0, 2, Element.ELECTRIC, 1);
        game.resolveShards(0, lane);
        assertEquals(HP - 20, lane.enemies[1].hp);
        assertNull(lane.enemies[1].combo);
    }

    @Test void specialistCommitsOnlyOnceAndOnlyToUnlockedElements() {
        me.unlocked.remove(Element.WATER);
        path(SPECIALIST);
        assertThrows(IllegalArgumentException.class, () -> choose("WATER"));
        choose("FIRE");
        assertEquals(2, me.talents.affinity(Element.FIRE, .5));
        assertEquals(5, me.talents.affinity(Element.FIRE, 2));
        assertEquals(.5, me.talents.affinity(Element.FROST, .5));
        assertThrows(IllegalArgumentException.class, () -> choose("FROST"));
    }

    @Test void chaosPaysOnceOnTheTriggerAndHonorsCooldownAndCleanHealth() {
        path(ELEMENTS);
        var c = lane.enemies[0];
        double earned = me.goldEarned;
        for (int i = 0; i < 2; i++) {
            game.hit(0, lane, 0, 1, Element.FIRE, 1);
            game.hit(0, lane, 0, 1, Element.FROST, 1);
            game.hit(0, lane, 0, 1, Element.NEUTRAL, 1);
        }
        assertEquals(earned + c.bounty, me.goldEarned);
        assertEquals(HP - 6, c.hp);
        assertTrue(lane.reactions.isEmpty());
    }

    @Test void specialistBuffsLingeringDamageAndBasicGunCriticals() {
        path(SPECIALIST);
        choose("PHYSICAL");
        var t = build(CELL, Element.PHYSICAL);
        game.step();
        assertTrue(game.shots.stream().anyMatch(shot -> shot.cell() == CELL && shot.critical()));
        assertEquals(HP - t.type.damage() * 2 * 2, lane.enemies[0].hp);
        assertEquals(.5, me.talents.affinity(Element.NEUTRAL, .5));
        game.burn(lane.enemies[2], 40, 1, Element.FIRE);
        assertEquals(game.tick + 270, lane.enemies[2].burnUntil);
        assertEquals(216, me.talents.slow(180));
        assertEquals(50, me.talents.orb(100));
    }

    @Test void hunterMarkSurvivesSerializationForTheFirstSpawnAndCutsItemCooldown() throws Exception {
        path(HUNTER);
        designate(0, "activate");
        var snapshot = DefenseSettings.JSON.valueToTree(game.snapshot("ROOM")).path("players").get(0);
        assertEquals(0, snapshot.path("talents").path("huntTarget").asInt(-1));
        me.items.slots[0] = CIGAR;
        game.useItem(1, 1, 0, "CIGAR", 0, -1, 0, 0, 0);
        assertEquals(game.tick + me.settings.cigarCooldown() * 48, me.items.cooldowns.get(CIGAR));
    }

    @Test void adventureExpandsOffersAndFullStorageDefersSpecialPrizes() {
        path(ANGLER);
        me.items.cleared(game.random);
        assertEquals(4, me.items.offer.size());
        java.util.Arrays.fill(me.items.slots, ORDER);
        me.items.pendingCatches.put(DefenseBait.Item.BAIT, 1);
        me.items.deliver();
        assertFalse(me.items.pendingCatches.isEmpty());
        me.items.slots[4] = null;
        game.step();
        assertEquals(DefenseBait.Item.BAIT, me.items.slots[4]);
        assertTrue(me.items.pendingCatches.isEmpty());
    }

    @Test void rewindKeepsHealthAndControlAndUsesSixSecondsOfRouteHistory() {
        path(CHRONOMANCER);
        steps(2);
        var c = lane.enemies[0];
        double distance = c.distance();
        steps(360);
        c.hp = 42;
        c.slow(game.tick, 100, 30);
        designate(-1, "activate");
        assertEquals(distance, c.distance(), .001);
        assertEquals(42, c.hp);
        assertEquals(game.tick + 100, c.slowUntil);
        assertThrows(IllegalArgumentException.class, () -> designate(-1, "activate"));
    }

    @Test void huntOverridesNearestAndRefundsOnlyOnDeath() {
        path(HUNTER);
        build(CELL, Element.FIRE);
        var marked = lane.enemies[0];
        marked.place(100, game.tick);
        designate(marked.id, "activate");
        game.step();
        assertEquals(HP - 10 * 1.4 * 1.5, marked.hp, .001);
        game.hit(0, lane, 0, HP, Element.PHYSICAL, 2);
        assertEquals(game.tick - 1 + 20 * 60, me.talents.readyAt);
        assertEquals(0, me.talents.huntUntil);
    }

    @Test void fishingAndBaitRespectTheStoredZoneAndReturnToTheRoad() {
        path(ANGLER);
        assertEquals(4, me.charges);
        assertEquals(.16 * 1.3, game.cast(1, 1, 0).width());
        int[] counts = new int[6];
        for (int i = 0; i < 100; i++) counts[DefenseFishing.prize(me.talents.s, i).ordinal()]++;
        assertArrayEquals(new int[]{50, 20, 15, 10, 4, 1}, counts);
        var c = lane.enemies[0];
        me.items.slots[0] = DefenseBait.Item.BAIT;
        double x = c.x;
        game.useItem(1, 1, 0, "BAIT", 0, -1, 0, x + 20, c.y);
        steps(20);
        assertEquals(x + 20, c.x);
        assertTrue(c.diverted);
        var bait = lane.baits.getFirst();
        steps(85);
        assertEquals(0, bait.hp);
        steps(100);
        assertFalse(c.diverted);
        assertEquals(x, c.x);
    }
}
