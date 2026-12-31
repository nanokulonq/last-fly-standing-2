package game;

import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static game.DefenseContent.*;
import static game.DefenseContent.Element.*;
import static game.DefenseMutation.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseMutationTest {
    private static EnemyGroup group(String model, int pairs) {
        return new EnemyGroup(new Enemy(model, model, FROST, 1000, 60, 1, 60), pairs, 1, 1);
    }

    private TowerDefense game;
    private TowerDefense.Lane lane;

    private void start(DefenseMutation mutation, String model, int pairs) {
        var wave = new Wave(List.of(group(model, pairs)), false, true);
        game = new TowerDefense(new DefenseContent(TOWERS, n -> n == 1 ? wave : new Wave(wave.enemy(), 1, 60)));
        game.random = new Random(11);
        game.join(1, "Host");
        game.reset(1, true);
        game.mutation = mutation;
        lane = game.lanes[0];
        steps(OPENING_TICKS + pairs - 1);
    }

    private void steps(int count) { while (count-- > 0) game.step(); }
    private double hit(int slot, double damage) { return game.hit(0, lane, slot, damage, PHYSICAL, 1); }

    @Test void earlyAndDisabledWavesConsumeNoDraw() {
        var groups = List.of(group("ANDREY", 1));
        var random = new Random(37);
        for (int n = 1; n <= 15; n++) assertNull(roll(n, new Wave(groups, false, true), random));
        assertNull(roll(61, new Wave(groups, false, false), random));
        assertEquals(new Random(37).nextLong(), random.nextLong());
    }

    @ParameterizedTest
    @CsvSource({
            "16,25,65,20,0,15", "26,35,50,35,5,10", "36,45,40,40,15,5",
            "46,60,30,45,20,5", "61,1000,20,45,30,5"
    })
    void drawKeepsCategoryBoundariesAndFiltersOnlyWithinCategory(int first, int last, int common,
                                                                 int rare, int legendary, int positive) {
        var mixed = List.of(group("KIRILL", 1), group("ARTHUR", 1));
        var restricted = new Wave(mixed, true, true);
        var ordinary = new Wave(List.of(mixed.getFirst()), false, true);
        var categories = List.of(EnumSet.range(ADRENALINE, HEAVYWEIGHT), EnumSet.range(KINSHIP, ADAPTATION),
                EnumSet.range(ONE_FOR_ALL, APOCALYPSE), EnumSet.range(GOLD_RUSH, EMPLOYER));
        for (int number : new int[]{first, last}) {
            int[] counts = new int[4];
            for (int bucket = 0; bucket < 100; bucket++) {
                int value = bucket;
                var draws = EnumSet.noneOf(DefenseMutation.class);
                var filtered = EnumSet.noneOf(DefenseMutation.class);
                for (int index = 0; index < 9; index++) {
                    int choice = index;
                    var random = new Random() {
                        @Override public int nextInt(int bound) { return bound == 100 ? value : choice % bound; }
                    };
                    draws.add(roll(number, ordinary, random));
                    filtered.add(roll(number, restricted, random));
                }
                int category = categories.indexOf(draws);
                assertTrue(category >= 0);
                counts[category]++;
                draws.removeAll(EnumSet.of(MATRYOSHKA, EMPLOYER));
                assertEquals(draws, filtered);
            }
            assertArrayEquals(new int[]{common, rare, legendary, positive}, counts);
        }
    }

    @Test void previewIsStableThroughMixedGroupsTimeoutAndRotation() {
        var wave = new Wave(List.of(group("ANDREY", 1), group("DIMA", 1)), false, true);
        game = new TowerDefense(new DefenseContent(TOWERS, n -> wave));
        game.join(1, "Host");
        game.random = new Random(37);
        game.reset(1, true);
        lane = game.lanes[0];
        steps(OPENING_TICKS);
        for (int n = 1; n <= 15; n++) {
            assertEquals(n, game.wave);
            assertNull(game.mutation);
            assertEquals(n == 15, game.snapshot("ROOM").nextMutation() != null);
            steps(60);
            for (int i = 0; i < lane.size; i++) if (lane.enemies[i] != null) hit(i, 1000);
            game.step();
            if (n < 15) steps(BREAK_TICKS);
        }
        var preview = game.snapshot("ROOM");
        assertNotNull(preview.mutation());
        assertNotNull(preview.nextMutation());
        steps(BREAK_TICKS + 60);
        for (var c : game.lanes[0].enemies) if (c != null) assertEquals(preview.mutation(), c.waveMutation);
        steps(AFTER_LAST_SPAWN_TICKS);
        assertEquals(preview.nextMutation(), game.snapshot("ROOM").mutation());
        assertEquals(preview.mutation(), game.lanes[0].enemies[0].waveMutation);
        steps(BREAK_TICKS);
        assertEquals(preview.nextMutation(), game.snapshot("ROOM").mutation());
        game.surrender(1);
        game.reset(1, false);
        assertNull(game.snapshot("ROOM").nextMutation());
    }

    @Test void speedControlCleanseAndProtection() {
        start(ADRENALINE, "ANDREY", 1);
        var c = lane.enemies[0];
        hit(0, 500);
        game.step();
        assertEquals(1.35, c.distance(), 1e-8);
        start(HEAVYWEIGHT, "ANDREY", 1);
        c = lane.enemies[0];
        assertEquals(1500, c.hp);
        assertFalse(c.stun(game.tick, 90));
        c.slow(game.tick, 120, 30);
        lane.smokeUntil = game.tick + 120;
        steps(60);
        c.pushBack(game.tick, 10);
        assertEquals(30, c.distance(), 1e-8);
        start(SECOND_WIND, "ANDREY", 1);
        c = lane.enemies[0];
        c.stun(game.tick);
        game.burn(c, 20, 1, FIRE);
        hit(0, 800);
        assertEquals(200, c.hp);
        hit(0, 1);
        assertEquals(399, c.hp);
        assertEquals(0, c.nextBurn);
        assertEquals(game.tick, c.stunUntil);
        hit(0, 200);
        assertEquals(199, c.hp);
        start(THICK_HIDE, "ANDREY", 1);
        for (int i = 0; i < 4; i++) hit(0, 100);
        assertEquals(840, lane.enemies[0].hp);
    }

    @Test void hasteReboundAndDoorDamageHaveIndependentClocks() {
        start(HASTE, "ANDREY", 1);
        steps(301);
        assertEquals(601, lane.enemies[0].distance(), 1e-8);
        start(REBOUND, "ANDREY", 1);
        var c = lane.enemies[0];
        c.stun(game.tick, 60);
        steps(181);
        assertEquals(241, c.distance(), 1e-8);
        start(BERSERK, "ANDREY", 1);
        lane.enemies[0].attackAt = game.tick + 1;
        int goal = lane.hp;
        game.step();
        assertEquals(goal - 2, lane.hp);
    }

    @Test void nearbyAlliesAndDeathStacksRespectCaps() {
        start(PACK, "ANDREY", 10);
        hit(0, 100);
        assertEquals(935, lane.enemies[0].hp);
        start(LONER, "ANDREY", 1);
        hit(0, 100);
        game.step();
        assertEquals(925, lane.enemies[0].hp);
        assertEquals(1.5, lane.enemies[0].distance(), 1e-8);
        start(KINSHIP, "ANDREY", 12);
        hit(0, 100);
        for (int i = 2; i < 24; i += 2) hit(i, 10000);
        assertEquals(1500, lane.enemies[0].maxHp());
        assertEquals(1400, lane.enemies[0].hp);
    }

    @Test void kirillSplitsOnlyAfterRevivalAndCopiesHaveNoRewardsOrSkills() {
        start(MATRYOSHKA, "KIRILL", 1);
        assertEquals(6, lane.waveSize);
        for (int i = 0; i < 2; i++) assertEquals(0, hit(i, 1000));
        steps(181);
        assertEquals(0, lane.kills);
        double origin = lane.enemies[0].distance();
        for (int i = 0; i < 2; i++) assertTrue(hit(i, 1000) > 0);
        steps(2);
        int copies = 0;
        for (int i = 0; i < lane.size; i++) {
            var c = lane.enemies[i];
            if (c == null) continue;
            copies++;
            assertEquals(250, c.hp);
            assertEquals(origin + 1.5, c.distance(), 1e-8);
            assertEquals(0, hit(i, 250));
        }
        assertEquals(4, copies);
        assertEquals(6, lane.kills);
        assertEquals(0, lane.occupiedSlots);
    }

    @Test void phaseSkipsBurnAndHitsButStillMovesAndEndsAtGoal() {
        start(PHASE, "ANDREY", 1);
        var c = lane.enemies[0];
        steps(359);
        c.nextBurn = game.tick + 1;
        c.burnDamage = 10;
        c.burnElement = FIRE;
        game.step();
        assertFalse(c.targetable(game.tick));
        hit(0, 700);
        assertEquals(1000, c.hp);
        steps(10);
        assertEquals(370, c.distance(), 1e-8);
        c.travelTenths = 1e6;
        game.step();
        assertTrue(c.targetable(game.tick));
        c.pushBack(game.tick, 50);
        assertTrue(c.targetable(game.tick));
        assertTrue(lane.enemies[1].targetable(game.tick + 90));
    }

    @Test void empChargesOneTowerThenWaitsThroughShutdownAndImmunity() {
        start(EMP, "ANDREY", 4);
        game.build(1, game.epoch, 0, 0, "ELECTRIC_BASIC");
        var tower = lane.towers[0];
        for (int i = 0; i < 6; i++) hit(i, 1000);
        assertEquals(game.tick + 180, tower.disabledUntil);
        charge(tower, game.tick + 479);
        assertEquals(0, tower.charges);
        charge(tower, game.tick + 480);
        assertEquals(1, tower.charges);
    }

    @Test void linkedDeathsResolveOnceOrReviveAfterSixSeconds() {
        start(LINK, "ANDREY", 2);
        hit(0, 1000);
        hit(3, 1000);
        hit(2, 1000);
        assertEquals(2, lane.kills);
        steps(359);
        assertEquals(0, lane.enemies[0].hp);
        game.step();
        assertEquals(500, lane.enemies[0].hp);
        hit(0, 500);
        assertEquals(3, lane.kills);
        hit(1, 1000);
        assertEquals(4, lane.kills);
        assertEquals(0, lane.occupiedSlots);
    }

    @Test void adaptationUsesFixedMentorRulesWithoutThePulseOrJump() {
        start(ADAPTATION, "ANDREY", 1);
        for (int i = 0; i < 12; i++) game.hit(0, lane, 0, 1, FIRE, 1);
        var c = lane.enemies[0];
        double hp = c.hp;
        game.hit(0, lane, 0, 100, FIRE, 1);
        assertEquals(hp - 40, c.hp, 1e-6);
        hit(0, 100);
        assertEquals(hp - 140, c.hp, 1e-6);
        steps(600);
        game.hit(0, lane, 0, 100, FIRE, 1);
        assertEquals(hp - 240, c.hp, 1e-6);
        hit(0, 1000);
        assertNull(lane.enemies[0]);
    }

    @Test void sharedDamageCanKillSeveralEnemiesAndCreditsTheShooter() {
        start(ONE_FOR_ALL, "ANDREY", 2);
        hit(0, 600);
        assertEquals(700, lane.enemies[0].hp);
        assertEquals(900, lane.enemies[1].hp);
        lane.enemies[2].hp = 10;
        hit(1, 600);
        assertEquals(1, lane.kills);
        assertEquals(1110, game.members.get(1).damageDealt);
        hit(0, 5000);
        assertEquals(4, lane.kills);
    }

    @Test void inversionSurvivesTimeoutButEndsWithLastOriginalDeath() {
        start(INVERSION, "ANDREY", 1);
        steps(AFTER_LAST_SPAWN_TICKS + BREAK_TICKS);
        assertEquals(2, game.wave);
        assertEquals(.5, lane.multiplier(FIRE, FROST));
        assertEquals(2, lane.multiplier(FROST, FIRE));
        assertEquals(.5, lane.multiplier(NEUTRAL, FIRE));
        assertEquals(1, lane.multiplier(PHYSICAL, WATER));
        game.secondaryHit(0, lane, 2, 100, FIRE, 1, 0, 0);
        assertEquals(950, lane.enemies[2].hp);
        hit(0, 1000);
        hit(1, 1000);
        assertEquals(2, lane.multiplier(FIRE, FROST));
        assertEquals(0, lane.kills);
    }

    @Test void escortIsIndependentByEntranceAndNeverSplitsWithArthur() {
        start(ESCORT, "ARTHUR", 1);
        assertEquals(10, lane.waveSize);
        assertEquals(10000, lane.enemies[0].maxHp());
        hit(2, 200);
        hit(0, 10000);
        hit(2, 200);
        hit(3, 200);
        assertEquals(700, lane.enemies[2].hp);
        assertEquals(900, lane.enemies[3].hp);
        assertTrue(lane.splits.isEmpty());
    }

    @Test void taxUsesTeamGoldAndAbsorbsBeforeHp() {
        start(WEALTH_TAX, "ANDREY", 1);
        var c = lane.enemies[0];
        for (int[] sample : new int[][]{{19, 1000}, {20, 5000}, {40, 10000}, {60, 10000}, {61, 25000}}) {
            var enemy = new TowerDefense.Creep(c.type, 0, c.route, 10, sample[0], 1);
            assign(enemy, WEALTH_TAX, game.random, sample[1] * 2 - 1);
            assertEquals(50, enemy.barrier);
        }
        assign(c, WEALTH_TAX, game.random, 100000);
        hit(0, 1200);
        assertEquals(800, c.hp);
        assertEquals(200, game.members.get(1).damageDealt);
    }

    @Test void apocalypseAssignsIndependentCommonEffectsToBothDoorsAndChildren() {
        start(APOCALYPSE, "ARTHUR", 10);
        var draws = EnumSet.noneOf(DefenseMutation.class);
        for (int i = 0; i < lane.size; i++) {
            draws.add(lane.enemies[i].mutation);
            hit(i, 100000);
        }
        game.step();
        for (int i = 0; i < lane.size; i++) {
            var c = lane.enemies[i];
            if (c == null) continue;
            assertTrue(c.child > 0);
            draws.add(c.mutation);
        }
        assertTrue(draws.size() > 1);
        assertTrue(EnumSet.range(ADRENALINE, HEAVYWEIGHT).containsAll(draws));
    }

    @Test void positiveMutationsAffectActualPaymentsAndChoices() {
        start(SALE, "ANDREY", 1);
        game.members.get(1).gold = 100000;
        game.build(1, game.epoch, 0, 0, "ELECTRIC_BASIC");
        var tower = lane.towers[0];
        assertEquals(Math.round(tower.type.cost() * .8), tower.invested);
        int paid = tower.invested;
        game.upgrade(1, game.epoch, 0, 0, 1);
        assertEquals(paid + Math.round(tower.type.cost() * .8), tower.invested);
        start(BLACK_FRIDAY, "ANDREY", 1);
        int gold = game.members.get(1).gold;
        game.build(1, game.epoch, 0, 0, "ELECTRIC_BASIC");
        game.sell(1, game.epoch, 0, 0, 1);
        assertEquals(gold, game.members.get(1).gold);
        start(GOLD_RUSH, "ANDREY", 1);
        assertEquals(lane.enemies[0].bounty * 2, hit(0, 1000));
        start(EMPLOYER, "ANDREY", 1);
        hit(0, 1000);
        assertTrue(game.members.get(1).items.offer.isEmpty());
        hit(1, 1000);
        assertEquals(3, game.members.get(1).items.offer.size());
        start(FISHING, "ANDREY", 1);
        var offer = game.cast(1, game.epoch, 0);
        hit(0, 1000);
        hit(1, 1000);
        double ms = 0;
        var pending = game.members.get(1).fishing;
        while (ms < 4000 && pending.position(ms) < offer.zone()) ms++;
        assertEquals(80, game.hook(1, offer.attempt(), ms, (long) ((offer.biteMs() + ms) * 1e6)).gold());
    }
}
