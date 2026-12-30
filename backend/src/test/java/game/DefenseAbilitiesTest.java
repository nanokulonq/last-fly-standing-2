package game;

import org.junit.jupiter.api.Test;

import static game.DefenseContent.*;
import static game.DefenseContent.EnemyType.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseAbilitiesTest {
    private TowerDefense game;
    private TowerDefense.Lane lane;

    private TowerDefense.Creep spawn(EnemyType model, double speed) {
        game = new TowerDefense(new DefenseContent(TOWERS, n ->
                new Wave(model.enemy(Element.NONE, n, speed), 3, 60)));
        game.join(1, "Host");
        game.reset(1, true);
        advance(OPENING_TICKS);
        lane = game.lanes[0];
        return lane.enemies[0];
    }

    private void advance(int ticks) {
        for (int i = 0; i < ticks; i++) game.step();
    }

    private void burn(TowerDefense.Creep target, double damage) {
        target.nextBurn = target.burnUntil = game.tick + 1;
        target.burnDamage = damage;
        target.burnOwner = 1;
        game.step();
    }

    @Test void yuraHoldsForASecondThenDashesFiveTilesThroughTurnsUnderProtection() {
        var yura = spawn(YURA, 137);
        burn(yura, yura.maxHp() * .7);
        assertFalse(yura.invulnerable(game.tick));
        burn(yura, 1);
        double start = yura.distance(), hp = yura.hp;
        int end = game.tick + 78;
        assertEquals(end, game.snapshot("ABCDEF").frame().enemies().getFirst().dashUntil());
        game.hit(0, lane, 0, 999, Element.FIRE, 1, 0, 0);
        assertEquals(hp, yura.hp);
        yura.slow(game.tick, 180, 30);
        advance(60);
        assertEquals(start, yura.distance());
        for (int step = 1; step <= 18; step++) {
            assertTrue(yura.invulnerable(game.tick));
            // Damage on the arrival tick resolves after the final movement step.
            if (step < 18) burn(yura, 999);
            else game.step();
            assertEquals(start + 5.0 * DefenseMap.TILE * step / 18, yura.distance(), 1e-8);
        }
        var point = DefenseMap.along(yura.route, start + 5 * DefenseMap.TILE);
        assertEquals(point.x(), yura.x, 1e-8);
        assertEquals(point.y(), yura.y, 1e-8);
        assertEquals(hp, yura.hp);
        assertEquals(yura.maxHp() - hp, game.members.get(1).damageDealt, 1e-8);
        var sample = game.frame(true).enemies().getFirst();
        assertFalse(sample.invulnerable());
        assertEquals(0, sample.dashUntil());
        assertEquals(end, game.tick);
        assertTrue(yura.applyDamage(hp, game.tick));
    }

    @Test void stunSpendsYurasAbilityDuringEitherPhaseOrOnTheTriggeringHit() {
        for (int elapsed : new int[]{0, 30, 69}) {
            var yura = spawn(YURA, 60);
            if (elapsed == 0) yura.stun(game.tick);
            yura.applyDamage(yura.maxHp() * .8, game.tick);
            advance(elapsed);
            if (elapsed > 0) {
                assertTrue(yura.invulnerable(game.tick));
                yura.stun(game.tick);
            }
            double stop = yura.distance(), hp = yura.hp;
            var sample = game.frame(false).enemies().getFirst();
            assertTrue(sample.stunned());
            assertFalse(sample.invulnerable());
            assertEquals(0, sample.dashUntil());
            yura.applyDamage(1, game.tick);
            assertEquals(hp - 1, yura.hp);
            advance(STUN_TICKS);
            assertEquals(stop, yura.distance());
            advance(80);
            assertEquals(stop + 80, yura.distance(), 1e-8);
            yura.hp = yura.maxHp();
            yura.applyDamage(yura.maxHp() * .8, game.tick);
            assertFalse(yura.invulnerable(game.tick));
        }
    }

    @Test void lethalHitSkipsYurasAbilityAndStelesStopTheDash() {
        var yura = spawn(YURA, 120);
        var other = lane.enemies[1];
        assertTrue(other.applyDamage(other.hp, game.tick));
        assertFalse(other.invulnerable(game.tick));
        var wall = DefenseItems.Stele.place(lane, 1, yura.x, yura.y + 400, 10);
        burn(yura, yura.maxHp() * .8);
        advance(66);
        assertSame(wall, yura.wall);
        assertEquals(400 - DefenseItems.Stele.STANDOFF, yura.distance(), 1e-8);
        assertFalse(yura.invulnerable(game.tick));
    }

    @Test void dimaCleansesOnceOnlyBelowHalfHealthEvenWhenBurnTriggersIt() {
        var d = spawn(DIMA, 60);
        burn(d, d.maxHp() / 2);
        assertEquals(0, game.frame(true).enemies().getFirst().bottleUntil());
        d.stun(game.tick);
        d.slow(game.tick, 180, 30);
        d.frozenUntil = game.tick + 180;
        d.acidUntil = game.tick + 180;
        d.corrosion = 2;
        d.shell = new TowerDefense.Shell(100, 5, 1, Element.FIRE);
        DefenseAlchemy.mark(d, game.tick, 1, 1);
        DefenseAlchemy.extract(game, d, 1, 1);
        game.burn(d, 1, 1, Element.FIRE);
        advance(60);
        var sample = game.snapshot("ABCDEF").frame().enemies().getFirst();
        assertEquals(d.maxHp() / 2 - 2.2, sample.hp(), 1e-8);
        assertEquals(game.tick + 180, sample.bottleUntil());
        assertFalse(sample.stunned() || sample.slowed() || sample.frozen() || sample.burning());
        assertFalse(sample.obsidian());
        assertEquals(0, sample.marked());
        assertEquals(0, sample.corrosion());
        assertEquals(1, d.credit.extracted);
        game.burn(d, 1, 1, Element.FIRE);
        assertTrue(game.frame(true).enemies().getFirst().burning());
        advance(60);
        assertEquals(sample.hp() - 1, d.hp, 1e-8);
        advance(120);
        d.hp = d.maxHp();
        burn(d, d.maxHp() * .6);
        assertEquals(0, game.frame(true).enemies().getFirst().bottleUntil());
        var other = lane.enemies[1];
        assertTrue(other.applyDamage(other.hp, game.tick));
        assertFalse(other.controlImmune(game.tick));
    }

    @Test void dimaIgnoresControlForExactlyThreeSecondsWithoutBankingSlows() {
        var d = spawn(DIMA, 10);
        var tiers = DefenseBalance.DEFAULT.dual();
        lane.casts.add(new DefenseItems.Cast(DefenseItems.Reward.HONEY, 1, d.x, d.y, d.x, d.y,
                200, game.tick, game.tick, game.tick + 300));
        burn(d, 40);
        double start = d.travelTenths;
        lane.fields.place(0, 0, Dual.TIDE, d, tiers.get(Dual.TIDE).getFirst(), 1, 1, game.tick);
        for (int i = 0; i < 180; i++) {
            assertFalse(d.stun(game.tick, 90));
            d.slow(game.tick, 180, 30);
            DefenseAlchemy.gild(d, game.tick, 1, tiers.get(Dual.STATUE).getFirst(), 1, 1, 5);
            var sample = game.frame(true).enemies().getFirst();
            assertFalse(sample.slowed() || sample.stunned());
            assertEquals(0, sample.gilding());
            game.step();
        }
        assertEquals(start + 180 * 15, d.travelTenths);
        assertEquals(0, game.frame(true).enemies().getFirst().bottleUntil());
        assertEquals(0, d.slowUntil);
        game.step();
        assertTrue(game.frame(true).enemies().getFirst().slowed());
        assertEquals(start + 180 * 15 + 10 * d.honeySpeed, d.travelTenths, 1e-8);
        assertTrue(d.stun(game.tick, 90));
    }

    @Test void arthurSplitsOnceWithFreshEffectsAndHalfMaximumHpOnTheSameRoute() {
        var a = spawn(ARTHUR, 120);
        advance(15);
        a.hp = 1;
        a.slow(game.tick, 100, 30);
        burn(a, 200);
        assertEquals(502, game.members.get(1).gold);
        assertEquals(2, game.shots.getLast().bounty());
        var frame = game.frame(true);
        assertEquals(4, frame.enemies().size());
        var children = frame.enemies().stream().filter(TowerDefense.Target::small).toList();
        assertEquals(3, children.size());
        assertEquals(3, children.stream().map(TowerDefense.Target::x).distinct().count());
        assertEquals(a.x, children.stream().mapToDouble(TowerDefense.Target::x).average().orElseThrow(), 1e-8);
        for (var c : children) {
            assertEquals(0, c.route());
            assertEquals(1, c.wave());
            assertFalse(c.slowed() || c.burning() || c.stunned());
            assertEquals(37.5, c.hp());
        }
        game.step();
        assertEquals(children.getFirst().y() + 2, game.frame(true).enemies().get(1).y(), 1e-8);
        for (var c : lane.enemies) if (c != null && c.child != 0) {
            assertEquals(0, c.bounty);
            burn(c, c.hp);
        }
        assertEquals(1, game.frame(true).enemies().size());
        assertEquals(4, lane.kills);
        assertEquals(502, game.members.get(1).gold);
        advance(60 - (game.tick - OPENING_TICKS));
        assertEquals(0, game.frame(true).enemies().get(1).route());
        assertEquals(1, game.frame(true).enemies().get(2).route());
    }

    @Test void simultaneousSplitsKeepTheWaveOpenUntilAllChildrenDie() {
        var a = spawn(ARTHUR, 60);
        advance(120);
        int deadline = game.tick + AFTER_LAST_SPAWN_TICKS;
        assertEquals(deadline, game.snapshot("ABCDEF").waveEndsAt());
        for (var c : lane.enemies) if (c != null) {
            c.nextBurn = game.tick + 1;
            c.burnDamage = c.hp;
        }
        game.step();
        var room = game.snapshot("ABCDEF");
        assertEquals(0, room.spawnAt());
        assertEquals(24, room.waveSize());
        assertEquals(6, lane.kills);
        assertEquals(18, room.frame().enemies().stream().map(TowerDefense.Target::id).distinct().count());
        for (var c : lane.enemies) if (c != null) {
            assertEquals(a.type.hp() / 2, c.hp);
            c.nextBurn = game.tick + 1;
            c.burnDamage = c.hp;
        }
        game.step();
        assertEquals(24, lane.kills);
        assertEquals(game.tick + BREAK_TICKS, game.spawnAt);
        assertTrue(game.frame(true).enemies().isEmpty());
    }

    @Test void childrenAtTheGoalWaitAFullAttackInterval() {
        var a = spawn(ARTHUR, 1_000_000);
        lane.nextPairAt = game.tick + 300;
        lane.enemies[1].stunUntil = game.tick + 300;
        game.step();
        advance(58);
        burn(a, a.hp);
        assertEquals(3, game.frame(true).enemies().stream().filter(TowerDefense.Target::atGoal).count());
        advance(59);
        assertEquals(GOAL_HP, lane.hp);
        game.step();
        assertEquals(GOAL_HP - 3, lane.hp);
    }

    @Test void crowdedLaneReservesAllSplitsAndResumesReleasesWhenChildrenDie() {
        game = new TowerDefense(new DefenseContent(TOWERS, n ->
                new Wave(ARTHUR.enemy(Element.NONE, n, 60), DefenseWaves.MAX_PER_DOOR, 1)));
        game.join(1, "Host");
        game.reset(1, true);
        advance(OPENING_TICKS + DefenseWaves.MAX_PER_DOOR);
        lane = game.lanes[0];
        int parents = TowerDefense.Lane.CAPACITY / 6 * 2;
        assertEquals(parents, lane.spawned);
        for (var c : lane.enemies) if (c != null) {
            c.nextBurn = game.tick + 1;
            c.burnDamage = c.hp;
        }
        game.step();
        assertEquals(3 * parents, game.frame(true).enemies().size());
        for (int i = 0; i < 6; i++) {
            var c = lane.enemies[i];
            c.nextBurn = game.tick + 1;
            c.burnDamage = c.hp;
        }
        advance(2);
        assertEquals(parents + 2, lane.spawned);
        assertEquals(3 * parents - 4, game.frame(true).enemies().size());
    }

    @Test void gravePausesTravelAndCannotBeHitOrPaidTwice() {
        var k = spawn(KIRILL, 60);
        k.slow(game.tick, 100, 30);
        burn(k, k.hp);
        var grave = game.frame(true).enemies().getFirst();
        assertEquals(0, grave.hp());
        assertFalse(grave.slowed() || grave.burning());
        assertEquals(game.tick + 180, grave.reviveAt());
        assertEquals(0, lane.kills);
        assertTrue(game.shots.isEmpty());
        game.build(1, game.epoch, 0, 0, "ELECTRIC_BASIC");
        lane.towers[0].type = new Tower("TEST", "Test", Element.WATER, 1, 10000, 1, 10);
        advance(179);
        assertEquals(grave, game.frame(true).enemies().getFirst());
        assertTrue(game.shots.stream().noneMatch(s -> s.target() == k.id));
        game.step();
        assertEquals(k.type.hp(), k.hp);
        assertEquals(grave.y(), k.y);
        burn(k, k.hp);
        assertEquals(grave.y() + 1, k.y, 1e-8);
        assertNull(lane.enemies[0]);
        assertEquals(1, lane.kills);
        assertEquals(2, game.shots.stream().mapToDouble(TowerDefense.Shot::bounty).sum());
    }

    @Test void graveAtExitDoesNotAttackAndRevivalStartsANewAttackInterval() {
        var k = spawn(KIRILL, 1_000_000);
        game.step();
        lane.nextPairAt = game.tick + 300;
        lane.enemies[1].stunUntil = game.tick + 300;
        burn(k, k.hp);
        advance(180);
        assertEquals(game.tick + 60, k.attackAt);
        assertEquals(GOAL_HP, lane.hp);
    }

    @Test void vladWaitsForDamageAndCountsExactlyTheLastSecondOfCooldown() {
        var early = spawn(VLAD, 10);
        var recent = lane.enemies[1];
        advance(539);
        early.applyDamage(1, game.tick);
        game.step();
        recent.applyDamage(1, game.tick);
        advance(59);
        assertFalse(recent.invulnerable(game.tick));
        game.step();
        assertTrue(recent.invulnerable(game.tick));
        assertFalse(early.invulnerable(game.tick));
        early.applyDamage(0, game.tick);
        advance(90);
        assertFalse(early.invulnerable(game.tick));
        burn(early, 2);
        assertEquals(72, early.hp);
        assertTrue(early.invulnerable(game.tick));
        advance(179);
        assertTrue(early.invulnerable(game.tick));
        game.step();
        assertFalse(early.invulnerable(game.tick));
        advance(600);
        assertFalse(early.invulnerable(game.tick));
        assertTrue(early.applyDamage(72, game.tick));
    }

    @Test void vladBlocksHitsForThreeSecondsThenWaitsTenMoreEvenAcrossWaves() {
        var v = spawn(VLAD, 10);
        advance(598);
        burn(v, 1);
        assertEquals(74, v.hp);
        burn(v, 100);
        assertTrue(game.frame(true).enemies().getFirst().invulnerable());
        assertFalse(game.frame(true).enemies().get(2).invulnerable());
        advance(178);
        burn(v, 100);
        assertEquals(74, v.hp);
        burn(v, 1);
        assertEquals(73, v.hp);
        advance(598);
        burn(v, 1);
        assertEquals(72, v.hp);
        burn(v, 100);
        assertEquals(2, game.wave);
        assertEquals(72, v.hp);
        game.surrender(1);
        assertEquals(3, game.snapshot("ABCDEF").matchResults().getFirst().damageDealt());
    }

    @Test void yarikDrivesForThreeSecondsEveryTenSecondsFromHisOwnSpawn() {
        var y = spawn(YARIK, 30);
        advance(599);
        assertFalse(game.frame(true).enemies().getFirst().driving());
        double before = y.y;
        game.step();
        assertEquals(before + 1, y.y, 1e-8);
        var snapshot = game.snapshot("ABCDEF").frame();
        assertTrue(snapshot.enemies().getFirst().driving());
        assertFalse(snapshot.enemies().get(2).driving());
        advance(179);
        assertTrue(game.frame(false).enemies().getFirst().driving());
        assertEquals(before + 180, y.y, 1e-8);
        game.step();
        assertFalse(game.frame(false).enemies().getFirst().driving());
        assertEquals(before + 180.5, y.y, 1e-8);
        advance(419);
        assertFalse(game.frame(true).enemies().getFirst().driving());
        game.step();
        assertEquals(2, game.wave);
        assertTrue(game.frame(true).enemies().getFirst().driving());
        assertFalse(game.frame(true).enemies().getLast().driving());
    }

    @Test void yarikStillSlowsAndStunsWithoutExtendingTheDrive() {
        var y = spawn(YARIK, 30);
        advance(599);
        double before = y.y;
        y.stunUntil = game.tick + 60;
        y.slow(game.tick, 120, 30);
        advance(60);
        assertEquals(before, y.y);
        assertTrue(game.frame(true).enemies().getFirst().driving());
        advance(60);
        assertEquals(before + 42, y.y, 1e-8);
        advance(60);
        assertEquals(before + 102, y.y, 1e-8);
        game.step();
        assertEquals(before + 102.5, y.y, 1e-8);
    }

    @Test void gothRegeneratesFractionallyWhileStunnedAndStopsAtMaximum() {
        var g = spawn(GOTH, 80);
        burn(g, 10);
        g.stunUntil = game.tick + 200;
        advance(60);
        assertEquals(65 + 75 * .07, g.hp, 1e-9);
        advance(60);
        assertEquals(75, g.hp);
    }

    @Test void rewindUsesExactPostCombatSampleAndPreservesRouteProgressAcrossTurns() {
        var a = spawn(ALEXANDER, 120);
        advance(899);
        burn(a, 15);
        double x = a.x, y = a.y;
        game.step();
        double nextX = a.x, nextY = a.y;
        a.stunUntil = game.tick + 45;
        advance(297);
        burn(a, 52);
        assertEquals(8, a.hp);
        double before = a.y;
        burn(a, .5);
        var rewind = game.frame(true).enemies().getFirst().rewind();
        assertEquals(game.tick, rewind.tick());
        assertNotEquals(y, before);
        assertEquals(60, a.hp);
        assertEquals(x, a.x);
        assertEquals(y, a.y);
        game.step();
        assertEquals(nextX, a.x);
        assertEquals(nextY, a.y);
        advance(1197);
        burn(a, 53);
        assertEquals(7, a.hp);
        burn(a, 100);
        assertEquals(60, a.hp);
        assertEquals(0, lane.kills);
    }

    @Test void rewindStaysReadyUntilTheHistoricalHealthIsStrictlyHigher() {
        var a = spawn(ALEXANDER, 20);
        advance(899);
        burn(a, 70);
        advance(2);
        double returnY = a.y;
        advance(297);
        double before = a.y;
        game.step(); // Cooldown ends with 5 HP both now and five seconds ago.
        assertNull(game.frame(true).enemies().getFirst().rewind());
        assertTrue(a.y > before);
        a.hp = 7; // A heal makes the previous sample worse.
        burn(a, 1);
        assertEquals(6, a.hp);
        assertNull(game.frame(true).enemies().getFirst().rewind());
        burn(a, 2);
        assertEquals(5, a.hp);
        assertEquals(returnY, a.y);
        assertEquals(game.tick, game.frame(true).enemies().getFirst().rewind().tick());
    }

    @Test void lethalHitDuringInitialCooldownKillsAlexander() {
        var a = spawn(ALEXANDER, 60);
        advance(1198);
        burn(a, 100);
        assertNull(lane.enemies[0]);
        assertEquals(0, lane.kills); // The shared wave has already timed out.
        assertEquals(2, game.shots.getLast().bounty());
    }

    @Test void lowHealthAtCooldownExpiryRewindsAlexanderAwayFromGoalBeforeAnAttack() {
        double distance = DefenseMap.ROUTES.getFirst().getLast().distance();
        var a = spawn(ALEXANDER, distance / 19);
        advance(900);
        double y = a.y;
        advance(298);
        burn(a, 70);
        assertTrue(a.attackAt > 0);
        assertEquals(5, a.hp);
        game.step();
        assertEquals(0, a.attackAt);
        assertEquals(y, a.y);
        assertEquals(75, a.hp);
    }

    @Test void mentorHealsWithinOneTileUsingEachRecipientsOwnMaximum() {
        var m = spawn(MENTOR, 120);
        advance(120);
        var near = lane.enemies[2];
        var edge = lane.enemies[4];
        var far = lane.enemies[1];
        var timur = new TowerDefense.Creep(TIMUR.enemy(Element.NONE, 1, 120), game.tick - 1,
                near.route, 6, 1, 20);
        timur.travelTenths = near.travelTenths;
        lane.enemies[3] = timur;
        timur.hp = near.hp = 70;
        edge.hp = far.hp = 10;
        burn(m, m.hp);
        assertEquals(75, near.hp);
        assertEquals(100, timur.hp);
        assertEquals(25, edge.hp);
        assertEquals(10, far.hp);
        assertEquals(DefenseMap.TILE, game.frame(false).shots().getFirst().healRadius());
        assertTrue(game.frame(true).shots().isEmpty());
    }
}
