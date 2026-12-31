package game;

import org.junit.jupiter.api.Test;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static org.junit.jupiter.api.Assertions.*;

class TowerDefenseTest {
    // Keep geometry and combat scenarios reproducible when the editable wave list changes.
    static final int SPAWN_INTERVAL = 120;
    static final Enemy FIRST = EnemyType.ANDREY.enemy(Element.FIRE, 1, 70);
    static final Tower ELECTRIC = TOWERS.getFirst();
    final TowerDefense game = new TowerDefense(new DefenseContent(TOWERS, n ->
            new Wave(n == 1 ? FIRST : EnemyType.MENTOR.enemy(Element.ELECTRIC, n, 70), 30, SPAWN_INTERVAL)));

    void advance(int steps) { for (int i = 0; i < steps; i++) game.step(); }
    void join(int n) { for (int i = 1; i <= n; i++) game.join(i, "Player " + i); }
    void build(int id, int team, int cell) { game.build(id, game.epoch, team, cell, ELECTRIC.id()); }

    private static Cell pixel(int x, int y) {
        return new Cell((int) Math.round(x * 2.8), (int) Math.round(y * 2.8));
    }

    private static int cell(int x, int y) { return CELLS.indexOf(pixel(x, y)); }

    @Test void bothRoutesFollowPaintedCorridorsAndAvoidAllBuildCells() {
        var rules = game.snapshot("ABCDEF").rules();
        assertEquals(1400.0 / 1123, (double) rules.width() / rules.height(), .001);
        assertEquals(2, rules.paths().size());
        assertEquals(pixel(355, 98), rules.paths().getFirst().getFirst());
        assertEquals(pixel(1044, 98), rules.paths().getLast().getFirst());
        assertEquals(pixel(680, 98), rules.paths().getFirst().getLast());
        assertEquals(pixel(719, 98), rules.paths().getLast().getLast());
        assertEquals(288, rules.cells().stream().distinct().count());
        int[] rows = {141, 178, 213, 250, 292, 335, 378, 420, 463, 505,
                548, 590, 632, 674, 716, 758, 800, 842, 884, 926};
        int[] counts = {20, 20, 12, 20, 8, 12, 8, 20, 4, 20};
        for (int i = 0; i < rows.length; i++) {
            int y = pixel(0, rows[i]).y();
            assertEquals(counts[i / 2], CELLS.stream().filter(p -> p.y() == y).count());
        }
        assertTrue(cell(419, 632) >= 0);
        assertEquals(-1, cell(245, 632));
        // Check the whole trip, including the two parallel tracks along the shared exit.
        var left = new TowerDefense.Creep(FIRST, 0, ROUTES.getFirst(), 0, 1, 2);
        var right = new TowerDefense.Creep(FIRST, 0, ROUTES.getLast(), 1, 1, 2);
        for (int tick = 0; tick <= 12000 && left.attackAt == 0; tick++) {
            left.advance(tick);
            right.advance(tick);
            assertEquals(left.y, right.y, .001);
            assertEquals(pixel(1399, 0).x(), left.x + right.x, .001);
            assertTrue(right.x - left.x > 100);
            if (tick % 20 == 0) for (Cell p : CELLS) {
                assertTrue(Math.hypot(p.x() - left.x, p.y() - left.y) > TILE / 2.0);
                assertTrue(Math.hypot(p.x() - right.x, p.y() - right.y) > TILE / 2.0);
            }
        }
        assertTrue(left.attackAt > 0);
        assertEquals(left.attackAt, right.attackAt);
    }

    @Test void enemyTurnsWithoutLosingDistanceAndShotsUseBothCoordinates() {
        join(1); game.reset(1, true);
        Cell tower = pixel(245, 420);
        build(1, 0, CELLS.indexOf(tower));
        advance(OPENING_TICKS + 520);
        var creep = game.lanes[0].enemies[0];
        assertTrue(creep.x < pixel(355, 98).x() && creep.y < pixel(355, 313).y());
        assertTrue(game.shots.isEmpty());
        double x = creep.x, y = creep.y;
        for (int i = 0; i < 120; i++) {
            boolean stunned = game.tick < creep.stunUntil;
            game.step();
            assertEquals(stunned ? 0 : FIRST.speed() * Engine.DT, Math.hypot(creep.x - x, creep.y - y), .01);
            x = creep.x;
            y = creep.y;
        }
        var shot = game.frame(false).shots().getFirst();
        assertEquals(0, shot.target());
        assertEquals(pixel(355, 313).y(), shot.y(), .001);
        assertTrue(Math.hypot(shot.x() - tower.x(), shot.y() - tower.y()) <= ELECTRIC.range());
        assertEquals(75 - game.shots.size() * ELECTRIC.damage(), creep.hp);
        assertEquals(75, game.lanes[0].enemies[1].hp);
    }

    @Test void classesAreIndependentOfClassicAndPersistAcrossTeamsAndRestart() {
        join(2);
        assertEquals(DefenseClass.VOLT, game.members.get(1).flyClass);
        for (var definition : DefenseClass.values()) game.chooseClass(1, definition.name());
        assertThrows(IllegalArgumentException.class, () -> game.chooseClass(1, "ACE"));
        for (int id = 1; id <= 2; id++) game.chooseClass(id, "CRYO");
        game.shuffle(1);
        game.reset(1, true);
        assertThrows(IllegalArgumentException.class, () -> game.chooseClass(1, "VOLT"));
        for (var player : game.snapshot("ABCDEF").players()) {
            assertEquals(DefenseClass.CRYO, player.flyClass());
            assertEquals(START_GOLD, player.gold());
        }
        game.surrender(1);
        game.chooseClass(2, "PYROMANCER");
        game.reset(1, true);
        assertEquals(DefenseClass.PYROMANCER, game.members.get(2).flyClass);
    }

    @Test void classesStartWithTheirOwnElementAndDamageUsesTowerAndEnemyElements() {
        double[][] damage = {{50, 25, 50, 100, 50, 50}, {40, 20, 10, 20, 20, 20}, {10, 20, 10, 5, 10, 10},
                {17.5, 35, 70, 35, 35, 35}, {6, 6, 6, 6, 6, 6}, {12, 12, 12, 12, 12, 12}};
        double[] reload = {120, 60, 18.75, 60, 12, 30};
        for (DefenseClass fly : DefenseClass.values()) for (Element element : Element.values()) {
            if (element == Element.NEUTRAL) continue;
            var enemy = new Enemy("TIMUR", "Test", element, 150, 70, 1, 60);
            var custom = new TowerDefense(new DefenseContent(TOWERS, n -> new Wave(enemy, 1, SPAWN_INTERVAL)));
            custom.join(1, "Host");
            custom.chooseClass(1, fly.name());
            custom.random = new java.util.Random(0); // First bullet is not critical.
            for (Tower tower : TOWERS) {
                custom.reset(1, true);
                if (tower.dual() != null || tower.triple() != null || tower.synthesizer() || tower.element() != fly.element) {
                    assertThrows(IllegalArgumentException.class, () -> custom.build(1, custom.epoch, 0, 0, tower.id()));
                    assertEquals(500, custom.members.get(1).gold);
                    custom.surrender(1);
                    continue;
                }
                custom.build(1, custom.epoch, 0, cell(289, 141), tower.id());
                for (int i = 0; i <= OPENING_TICKS; i++) custom.step();
                assertEquals(reload[tower.element().ordinal()], tower.reloadTicks());
                assertEquals(150 - damage[tower.element().ordinal()][element == Element.NONE ? 5 : element.ordinal()], custom.lanes[0].enemies[0].hp);
                custom.surrender(1);
            }
        }
    }

    @Test void catalogCanScheduleAnotherElementAndOfferAnExtraTower() {
        Tower extra = new Tower("TEST", "Test tower", Element.FIRE, 250, 400, 100, 30);
        Enemy boss = new Enemy("TIMUR", "Ice Timur", Element.FROST, 350, 40, 2, 60);
        var catalog = new DefenseContent(java.util.List.of(ELECTRIC, extra),
                wave -> new Wave(wave == 2 ? boss : FIRST, 1, SPAWN_INTERVAL));
        TowerDefense custom = new TowerDefense(catalog);
        custom.join(1, "Host"); custom.chooseClass(1, "PYROMANCER"); custom.reset(1, true);
        custom.build(1, custom.epoch, 0, cell(289, 141), extra.id());
        custom.build(1, custom.epoch, 0, cell(1110, 141), extra.id());
        for (int i = 0; i < OPENING_TICKS + BREAK_TICKS + 2; i++) custom.step();
        var snapshot = custom.snapshot("ABCDEF");
        assertEquals(extra, snapshot.rules().towers().getLast());
        assertEquals(4, snapshot.players().getFirst().gold()); // Two kills before the first interest payment.
        assertEquals(2, snapshot.frame().enemies().size());
        assertEquals(boss, snapshot.enemy());
        for (var target : snapshot.frame().enemies()) assertEquals(150, target.hp());
    }

    @Test void lastPairPaysOnlyItsBounties() {
        join(1); game.chooseClass(1, "AQUARIUS"); game.reset(1, true);
        game.members.get(1).gold = 2 * ELECTRIC.cost();
        for (int x : new int[]{289, 1110}) game.build(1, game.epoch, 0, cell(x, 141), "WATER_BASIC");
        advance(OPENING_TICKS + 31);
        assertTrue(game.frame(false).enemies().isEmpty());
        assertEquals(0, game.spawnAt);
        assertEquals(4, game.members.get(1).gold);
        advance(29 * SPAWN_INTERVAL - 1);
        int before = game.members.get(1).gold;
        game.step();
        assertEquals(game.tick + BREAK_TICKS, game.spawnAt);
        assertEquals(before + 4, game.members.get(1).gold);
        assertEquals(60, game.snapshot("ABCDEF").areas().getFirst().kills());
        advance(BREAK_TICKS);
        assertEquals(2, game.wave);
        assertEquals(0, game.snapshot("ABCDEF").areas().getFirst().kills());
        assertEquals(75 * 1.214, game.lanes[0].enemies[0].hp);
        advance(1);
        assertEquals(75 * 1.214 - 17.5, game.lanes[0].enemies[0].hp);
    }

    @Test void seatsTwelveAndLocksTeamSelectionDuringPlay() {
        join(12);
        assertThrows(IllegalArgumentException.class, () -> game.join(13, "Extra"));
        for (int i = 1; i <= 12; i++) assertEquals((i - 1) / 2, game.members.get(i).team);
        assertThrows(IllegalArgumentException.class, () -> game.choose(1, 2));
        game.leave(6);
        game.choose(1, 2);
        assertThrows(IllegalArgumentException.class, () -> game.reset(3, true));
        game.reset(1, true);
        assertThrows(IllegalArgumentException.class, () -> game.choose(3, 0));
        advance(OPENING_TICKS);
        assertEquals(12, game.frame(false).enemies().size());
    }

    @Test void reconnectReservesTheFullSeatAndPersonalProgressButResetsSocketInput() {
        join(12);
        game.chooseClass(1, "AQUARIUS");
        game.reset(1, true);
        var m = game.members.get(1);
        m.gold = TRAINING_GOLD;
        int cell = CELLS.size() - 1;
        game.build(1, game.epoch, 0, cell, "WATER_BASIC");
        game.buyOrb(1, game.epoch, "FIRE");
        advance(OPENING_TICKS);
        game.move(1, game.epoch, 42, 900, 600);
        game.step();
        game.cast(1, game.epoch, 0);
        double x = m.x;
        int gold = m.gold;
        game.leave(1);
        assertEquals(2, game.host);
        assertFalse(game.snapshot("ABCDEF").players().getFirst().online());
        assertThrows(IllegalArgumentException.class, () -> game.sell(2, game.epoch, 0, cell, 1));
        assertThrows(IllegalArgumentException.class, () -> game.join(13, m.name, 999));
        advance(DefenseBalance.DEFAULT.interestTicks() - game.tick);
        assertEquals(x, m.x);
        assertEquals(gold + 1_000 + (gold - 50_000) / 100, m.gold);
        assertEquals(1, game.join(14, "Renamed", 1));
        assertSame(m, game.members.get(1));
        assertEquals(12, game.members.size());
        assertTrue(m.online);
        assertEquals("Renamed", m.name);
        assertEquals(0, m.team);
        assertEquals(DefenseClass.AQUARIUS, m.flyClass);
        assertEquals(Element.FIRE, m.items.slots[0]);
        assertEquals(2, m.charges);
        assertNull(m.fishing);
        assertEquals(2, game.host);
        assertThrows(IllegalArgumentException.class, () -> game.join(15, "Other", 1));
        game.move(1, game.epoch, 1, 900, 600);
        game.step();
        assertTrue(m.x < x);
        game.sell(1, game.epoch, 0, cell, 1);
        assertNull(game.lanes[0].towers[cell]);
    }

    @Test void startingGoldUsesEachFinalTeamRosterAndDoesNotChangeOnDeparture() {
        join(3);
        game.reset(1, true);
        assertEquals(250, game.members.get(1).gold);
        assertEquals(250, game.members.get(2).gold);
        assertEquals(500, game.members.get(3).gold);
        game.leave(2);
        assertEquals(250, game.members.get(1).gold);
        game.join(4, "Waiting");
        game.surrender(1);
        game.reset(1, true);
        assertEquals(0, game.members.get(4).team);
        assertEquals(250, game.members.get(1).gold);
        assertEquals(250, game.members.get(4).gold);
        assertEquals(500, game.members.get(3).gold);
    }

    @Test void buildsAreAtomicPersonalAndBoundToTheCurrentGame() {
        join(2); game.reset(1, true);
        build(1, 0, 0);
        assertThrows(IllegalArgumentException.class, () -> build(2, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> build(2, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> build(2, 0, -1));
        assertThrows(IllegalArgumentException.class, () -> game.build(2, game.epoch, 0, 1, "OTHER"));
        assertEquals(250, game.members.get(2).gold);
        assertTrue(TOWERS.stream().filter(Tower::basic).allMatch(t -> t.cost() == 175));
        assertEquals(75, game.members.get(1).gold);
        assertThrows(IllegalArgumentException.class, () -> build(1, 0, 10));
        build(2, 0, 10);
        game.surrender(1); game.reset(1, true);
        assertThrows(IllegalArgumentException.class, () -> game.build(2, game.epoch - 1, 0, 10, ELECTRIC.id()));
        assertEquals(START_GOLD, game.members.get(2).gold);
        assertTrue(game.snapshot("ABCDEF").areas().getFirst().towers().isEmpty());
    }

    @Test void spawnsThirtyPerDoorInEachAreaAndKeepsTheirIdentities() {
        join(3); game.reset(1, true);
        advance(OPENING_TICKS - 1);
        assertTrue(game.frame(false).enemies().isEmpty());
        for (int pair = 0; pair < 30; pair++) {
            game.step();
            var enemies = game.frame(false).enemies();
            assertEquals(4 * (pair + 1), enemies.size());
            for (int team : new int[]{0, 1}) for (int route : new int[]{0, 1}) {
                var group = enemies.stream().filter(e -> e.team() == team && e.route() == route).toList();
                assertEquals(pair + 1, group.size());
                assertEquals(pair * 2 + route, group.getLast().id());
                assertEquals(PATHS.get(route).getFirst().y(), group.getLast().y());
                assertEquals(route, group.getFirst().id());
            }
            advance(SPAWN_INTERVAL - 1);
        }
        assertEquals(120, game.frame(false).enemies().size());
    }

    @Test void firstClearStartsPreparationForEveryoneWithoutPayingSurvivors() {
        join(3); game.reset(1, true);
        game.members.get(1).gold = 4 * ELECTRIC.cost();
        for (int x : new int[]{289, 419, 979, 1110}) build(1, 0, cell(x, 141));
        advance(OPENING_TICKS + 1);
        assertNull(game.lanes[0].enemies[0]);
        // The doors are farther apart than the bounce radius. Each side needs two direct hits.
        var shots = game.frame(false).shots();
        assertEquals(4, shots.size());
        assertTrue(shots.stream().allMatch(shot -> shot.links().isEmpty()));
        assertTrue(game.snapshot("ABCDEF").frame().shots().isEmpty());
        advance(30);
        assertEquals(2, game.lanes[0].kills);
        advance(29 * SPAWN_INTERVAL - 31);
        assertEquals(62, game.frame(false).enemies().size());
        assertEquals(0, game.spawnAt);
        int builder = game.members.get(1).gold, teammate = game.members.get(2).gold;
        int other = game.members.get(3).gold;
        game.step();
        assertEquals(60, game.lanes[0].kills);
        assertEquals(0, game.lanes[1].kills);
        assertEquals(game.tick + BREAK_TICKS, game.spawnAt);
        assertEquals(builder + 2, game.members.get(1).gold);
        assertEquals(teammate + 2, game.members.get(2).gold);
        assertEquals(other, game.members.get(3).gold);
        var survivor = game.lanes[1].enemies[59];
        double y = survivor.y;
        game.leave(2);
        assertEquals(60, game.snapshot("ABCDEF").areas().getFirst().kills());
        advance(BREAK_TICKS);
        assertEquals(2, game.wave);
        assertEquals(64, game.frame(false).enemies().size());
        assertSame(survivor, game.lanes[1].enemies[59]);
        assertTrue(survivor.y > y);
        assertEquals(60, game.lanes[1].enemies[60].id);
        assertEquals(0, game.lanes[1].kills);
        assertEquals(other, game.members.get(3).gold);
    }

    @Test void bothAttackOneGoalAndOnlyLastLossEndsPlay() {
        join(3);
        game.chooseClass(1, "AQUARIUS");
        game.chooseClass(2, "AQUARIUS");
        game.reset(1, true);
        // Water clears the left route without stunning the unopposed right route.
        game.build(1, game.epoch, 0, cell(289, 141), "WATER_BASIC");
        game.build(2, game.epoch, 0, cell(419, 141), "WATER_BASIC");
        int travel = (int)Math.ceil(ROUTES.getFirst().getLast().distance() * 60.0 / FIRST.speed());
        advance(OPENING_TICKS + travel + 59);
        assertEquals(100, game.lanes[1].hp);
        game.step();
        assertEquals(99, game.lanes[0].hp);
        assertEquals(98, game.lanes[1].hp);
        while (game.lanes[1].hp > 0 && game.tick < OPENING_TICKS + travel + 3000) game.step();
        assertEquals(Engine.State.PLAYING, game.state);
        assertEquals(0, game.lanes[1].hp);
        var remaining = game.frame(false).enemies();
        assertTrue(remaining.stream().allMatch(e -> e.team() == 0));
        assertEquals(30, remaining.stream().filter(e -> e.wave() == 1).count());
        assertTrue(remaining.stream().anyMatch(e -> e.wave() > 1));
        assertEquals(0, game.lanes[1].kills);
        int eliminated = game.members.get(3).gold;
        assertThrows(IllegalArgumentException.class, () -> build(3, 1, 9));
        game.leave(1); game.leave(2);
        assertEquals(3, game.host);
        assertEquals(Engine.State.PLAYING, game.state);
        advance(DefenseBalance.DEFAULT.interestTicks());
        assertEquals(eliminated, game.members.get(3).gold);
        assertEquals(Engine.State.DEFEAT, game.state);
        assertEquals(3, game.snapshot("ABCDEF").matchResults().size());
        game.reset(3, true);
        advance(OPENING_TICKS + travel + GOAL_HP / 2 * FIRST.attackTicks());
        assertEquals(Engine.State.DEFEAT, game.state);
        assertEquals(0, game.lanes[1].hp);
    }

    @Test void interestAppliesEachRateOnlyToGoldInItsBand() {
        join(1); game.reset(1, true);
        var saver = game.members.get(1);
        saver.gold = 50_000;
        assertEquals(1_000, saver.interest());
        saver.earn(.5);
        assertEquals(1_000.005, saver.interest(), 1e-9);
        saver.earn(149_999.5);
        assertEquals(2_500, saver.interest());
        saver.earn(.5);
        assertEquals(2_500.002, game.snapshot("ABCDEF").players().getFirst().interest(), 1e-9);
        advance(DefenseBalance.DEFAULT.interestTicks());
        assertEquals(202_500, saver.gold);
        assertEquals(2_510.002008, saver.interest(), 1e-9);
    }

    @Test void interestCompoundsOnUnspentGoldAndFractionsAcrossTicksButResetsWithMatch() {
        join(2); game.reset(1, true);
        game.join(3, "Watching");
        var saver = game.members.get(1);
        var builder = game.members.get(2);
        assertEquals(900, game.snapshot("ABCDEF").rules().interestTicks());
        advance(899);
        assertEquals(250, saver.gold);
        build(2, 0, 0);
        assertEquals(1.5, builder.interest());
        game.dirty = false;
        game.step();
        assertTrue(game.dirty);
        assertEquals(255, saver.gold);
        assertEquals(76, builder.gold);
        assertEquals(1.53, builder.interest(), .00001);
        advance(900);
        assertEquals(260, saver.gold);
        assertEquals(78, builder.gold);
        assertEquals(0, game.members.get(3).gold);
        game.surrender(1);
        advance(900);
        assertEquals(260, saver.gold);
        game.reset(1, true);
        assertEquals(5, builder.interest());
        assertEquals(0, game.tick);
    }

    @Test void oneTowerInTheSharedCorridorFiresOnceThenRetargetsAfterAKill() {
        join(1); game.chooseClass(1, "AQUARIUS"); game.reset(1, true);
        advance(OPENING_TICKS + (int)Math.ceil(ROUTES.getFirst().getLast().distance() * 60.0 / FIRST.speed()));
        // The second right-hand enemy is closer to the tower than the first at the goal.
        game.lanes[0].enemies[3].hp = 20;
        game.build(1, game.epoch, 0, cell(766, 141), "WATER_BASIC");
        advance(1);
        assertEquals(1, game.shots.size());
        assertEquals(3, game.shots.getFirst().target());
        assertEquals(75, game.lanes[0].enemies[0].hp);
        assertNull(game.lanes[0].enemies[3]);
        assertEquals(0, game.spawnAt);
        advance(30);
        assertEquals(40, game.lanes[0].enemies[1].hp);
        advance(30);
        assertEquals(5, game.shots.getLast().target());
        assertNull(game.lanes[0].enemies[5]);
    }

    @Test void firstTargetingKeepsItsTargetUntilItLeavesRangeThenTakesTheNearest() {
        join(2); game.chooseClass(1, "AQUARIUS"); game.reset(1, true);
        advance(OPENING_TICKS + (int)Math.ceil(ROUTES.getFirst().getLast().distance() * 60.0 / FIRST.speed()));
        // Hold references because releases may reallocate or compact the slot array.
        var near = game.lanes[0].enemies[3];
        var far = game.lanes[0].enemies[1];
        near.hp = far.hp = 1e6;
        // Freeze both so only the test moves them.
        near.stunUntil = far.stunUntil = Integer.MAX_VALUE;
        int tower = cell(766, 141);
        game.build(1, game.epoch, 0, tower, "WATER_BASIC");
        assertThrows(IllegalArgumentException.class, () -> game.target(2, game.epoch, 0, tower, "FIRST"));
        assertThrows(IllegalArgumentException.class, () -> game.target(1, game.epoch, 0, tower, "RANDOM"));
        game.target(1, game.epoch, 0, tower, "FIRST");
        assertEquals(TowerDefense.Targeting.FIRST, game.snapshot("ABCDEF").areas().getFirst().towers().getFirst().targeting());
        assertEquals(near.id, nextTarget(tower));
        // A closer enemy does not steal the lock.
        Cell spot = CELLS.get(tower);
        far.x = spot.x(); far.y = spot.y();
        assertEquals(near.id, nextTarget(tower));
        // Leaving range releases the lock to the nearest enemy, which then keeps it.
        near.y += 100_000;
        assertEquals(far.id, nextTarget(tower));
        far.x += 1;
        near.x = spot.x(); near.y = spot.y();
        assertEquals(far.id, nextTarget(tower));
        game.target(1, game.epoch, 0, tower, "NEAREST");
        assertEquals(near.id, nextTarget(tower));
        assertNull(game.snapshot("ABCDEF").areas().getFirst().towers().getFirst().targeting());
    }

    private int nextTarget(int cell) {
        // Shots accumulate until the server broadcasts them.
        game.shots.clear();
        for (int i = 0; i < 600; i++) {
            game.step();
            for (var shot : game.shots) if (shot.cell() == cell) return shot.target();
        }
        throw new AssertionError("The tower never fired.");
    }

    @Test void shufflePacksPairsAndChangesPartnersWithoutChangingHostOrder() {
        for (int n = 1; n <= 12; n++) {
            game.join(n, "Player " + n);
            for (int round = 0; round < 10; round++) {
                var previous = game.snapshot("ABCDEF").players();
                game.shuffle(1);
                int[] counts = new int[TEAMS];
                for (var member : game.members.values()) counts[member.team]++;
                for (int team = 0; team < TEAMS; team++)
                    assertEquals(Math.clamp(n - 2 * team, 0, 2), counts[team]);
                if (n > 2) assertTrue(previous.stream().anyMatch(a -> previous.stream().anyMatch(b ->
                        a.team() == b.team() && game.members.get(a.id()).team != game.members.get(b.id()).team)));
                assertEquals(1, game.host);
            }
        }
        game.leave(1);
        assertEquals(2, game.host);
        game.shuffle(2);
    }

    @Test void onlyLobbyHostCanShuffleIncludingScatteredTeams() {
        join(6);
        game.choose(2, 5); game.choose(4, 4); game.choose(6, 3);
        var scattered = game.snapshot("ABCDEF").players();
        assertThrows(IllegalArgumentException.class, () -> game.shuffle(2));
        assertEquals(scattered, game.snapshot("ABCDEF").players());
        game.shuffle(1);
        game.reset(1, true);
        assertThrows(IllegalArgumentException.class, () -> game.shuffle(1));
        advance(OPENING_TICKS);
        assertEquals(6, game.frame(false).enemies().size());
        game.surrender(1);
        assertThrows(IllegalArgumentException.class, () -> game.shuffle(1));
    }

    @Test void movePersistsUntilArrivalAndCanBeRedirectedOrReset() {
        join(1); game.reset(1, true);
        var p = game.members.get(1);
        double x = p.x, y = p.y;
        game.move(1, game.epoch, 1, x + 342, y + 456);
        game.move(1, game.epoch, 1, 200, 200);
        game.move(1, game.epoch - 1, 2, 200, 200);
        game.move(1, game.epoch, 2, Double.NaN, 0);
        game.move(1, game.epoch, 2, WIDTH + 1, 0);
        advance(60);
        assertEquals(x + 180, p.x, .001);
        assertEquals(y + 240, p.y, .001);
        game.move(1, game.epoch, 2, x + 172.5, y + 240);
        advance(1);
        assertEquals(x + 175, p.x, .001);
        advance(10);
        assertEquals(x + 172.5, p.x);
        game.move(1, game.epoch, 3, 0, HEIGHT);
        advance(600);
        assertEquals(LEFT + 30, p.x);
        assertEquals(BOTTOM - 30, p.y);
        game.move(1, game.epoch, 4, 100, 100);
        game.surrender(1); game.reset(1, true);
        advance(60);
        assertEquals(x, p.x); assertEquals(y, p.y);
    }

    @Test void spectatorCannotMoveAndOfflineDefenderStillHasToProtectTheGoal() {
        join(1); game.choose(1, 5); game.reset(1, true);
        game.join(2, "Waiting");
        game.move(2, game.epoch, 1, 100, 100);
        assertEquals(0, game.members.get(2).sequence);
        assertThrows(IllegalArgumentException.class, () -> build(2, 5, 0));
        advance(300);
        assertEquals(1, game.frame(true).actors().size());
        assertEquals(5, game.frame(true).enemies().getFirst().team());
        game.leave(1);
        assertEquals(Engine.State.PLAYING, game.state);
        assertEquals(2, game.host);
        int travel = (int)Math.ceil(ROUTES.getFirst().getLast().distance() * 60.0 / FIRST.speed());
        advance(travel + GOAL_HP * FIRST.attackTicks());
        assertEquals(Engine.State.DEFEAT, game.state);
        assertFalse(game.members.containsKey(1));
        game.reset(2, false);
        assertEquals(0, game.members.get(2).team);
    }

    /** Smallest press time after the bite that lands in the zone, if any. */
    private static double hitTime(DefenseFishing.Attempt a) {
        for (double ms = 0; ms <= DefenseFishing.DURATION_MS; ms += 1) {
            double at = a.position(ms);
            if (at >= a.zone() && at <= a.zone() + a.width()) return ms;
        }
        return -1;
    }

    private static double missTime(DefenseFishing.Attempt a) {
        for (double ms = 0; ms <= DefenseFishing.DURATION_MS; ms += 1)
            if (a.position(ms) < a.zone() - .05) return ms;
        return -1;
    }

    /** Wall-clock time at which a press {@code ms} after the bite arrives with the given network delay. */
    private static long arrival(DefenseFishing.Attempt a, double ms, double delayMs) {
        return a.castNanos() + (long) ((a.biteMs() + ms + delayMs) * 1e6);
    }

    @Test void matchStatsCreditEffectiveHitsAndIncomeAndFreezeBeforeReleasingOfflineSeats() {
        join(2);
        game.reset(1, true);
        game.join(3, "Watching");
        build(1, 0, 0);
        game.sell(1, game.epoch, 0, 0, 1);
        advance(OPENING_TICKS);
        var lane = game.lanes[0];
        var target = lane.enemies[0];
        double hp = target.hp;
        game.step();
        target.frozenUntil = game.tick + 1;
        game.hit(0, lane, 0, 5.25, Element.WATER, 1);
        game.leave(2);
        game.secondaryHit(0, lane, 0, hp * 10, Element.ELECTRIC, 2, 0, 0);
        assertTrue(game.snapshot("ABCDEF").matchResults().isEmpty());
        game.surrender(1);
        var rows = game.snapshot("ABCDEF").matchResults();
        assertEquals(2, rows.size());
        assertEquals(new TowerDefense.MatchStats(1, "Player 1", 0, 10.5, target.bounty / 2, 0, 3), rows.getFirst());
        assertEquals(new TowerDefense.MatchStats(2, "Player 2", 0, hp - 10.5, target.bounty / 2, 0, 3), rows.getLast());
        game.leave(1);
        game.join(4, "Late");
        assertEquals(rows, game.snapshot("ABCDEF").matchResults());
        game.reset(3, true);
        assertTrue(game.snapshot("ABCDEF").matchResults().isEmpty());
    }

    @Test void completedMatchesReportSurvivedWavesOnceAndSkipTraining() {
        var saved = new java.util.ArrayList<java.util.List<TowerDefense.AccountResult>>();
        var content = new DefenseContent(TOWERS, n -> new Wave(FIRST, 1, SPAWN_INTERVAL));
        var match = new TowerDefense(content, saved::add);
        for (int i = 1; i <= 3; i++) match.join(i, "Player " + i, 100 + i);
        match.reset(1, true);
        match.join(4, "Watching", 104);
        while (match.wave < 2) match.step();
        // The third player's area falls during the second wave, the offline seat keeps defending.
        match.leave(2);
        match.lanes[1].eliminate();
        while (match.wave < 3) match.step();
        assertTrue(saved.isEmpty());
        match.surrender(1);
        match.abandon();
        assertEquals(1, saved.size());
        var results = saved.getFirst();
        assertEquals(java.util.List.of(101L, 102L, 103L), results.stream().map(TowerDefense.AccountResult::userId).toList());
        assertEquals(java.util.List.of(2, 2, 1), results.stream().map(TowerDefense.AccountResult::waves).toList());
        assertThrows(UnsupportedOperationException.class, results::clear);

        match.reset(1, true);
        match.leave(1); match.leave(3); match.leave(4);
        match.abandon();
        assertEquals(2, saved.size());
        assertTrue(saved.getLast().stream().allMatch(r -> r.waves() == 0));

        var practice = new TowerDefense(content, saved::add);
        practice.join(1, "Player", 101);
        practice.start(1, content, true);
        practice.surrender(1);
        assertEquals(1, practice.results().size());
        assertEquals(2, saved.size());
    }

    @Test void fishingChargesAccumulateEquallyForSoloAndPairedPlayers() {
        var quick = new TowerDefense(new DefenseContent(TOWERS, n -> new Wave(FIRST, 1, SPAWN_INTERVAL)));
        for (int i = 1; i <= 3; i++) quick.join(i, "Player " + i);
        quick.reset(1, true);
        assertThrows(IllegalArgumentException.class, () -> quick.cast(1, quick.epoch, 0));
        for (int i = 0; i < OPENING_TICKS; i++) quick.step();
        assertEquals(1, quick.wave);
        assertEquals(3, quick.members.get(1).charges);
        assertEquals(3, quick.members.get(2).charges);
        assertEquals(3, quick.members.get(3).charges);
        while (quick.wave < 2) quick.step();
        assertEquals(6, quick.members.get(1).charges);
        assertEquals(6, quick.members.get(3).charges);
        quick.cast(1, quick.epoch, 0);
        assertEquals(5, quick.members.get(1).charges);
        assertEquals(5, quick.snapshot("ABCDEF").players().getFirst().charges());
        int waveTicks = AFTER_LAST_SPAWN_TICKS + BREAK_TICKS;
        for (int i = 0; i < 2 * waveTicks; i++) quick.step();
        assertEquals(4, quick.wave);
        assertEquals(9, quick.members.get(1).charges);
        assertEquals(9, quick.members.get(2).charges);
        assertEquals(9, quick.members.get(3).charges);
        quick.cast(1, quick.epoch, 0);
        quick.cast(3, quick.epoch, 0);
        assertEquals(8, quick.members.get(1).charges);
        assertEquals(8, quick.members.get(3).charges);
        for (int i = 0; i < waveTicks; i++) quick.step();
        assertEquals(9, quick.members.get(1).charges);
        assertEquals(9, quick.members.get(3).charges);
        quick.leave(2);
        quick.lanes[1].hp = 0;
        for (int i = 0; i < waveTicks; i++) quick.step();
        assertEquals(9, quick.members.get(1).charges);
        assertEquals(9, quick.members.get(2).charges);
        quick.surrender(1);
        var rows = quick.snapshot("ABCDEF").matchResults();
        assertEquals(18, rows.getFirst().fishingChances());
        assertEquals(18, rows.get(1).fishingChances());
        assertEquals(15, rows.getLast().fishingChances());
        quick.reset(1, true);
        assertEquals(0, quick.members.get(1).charges);
        assertNull(quick.members.get(1).fishing);
    }

    @Test void soloCatchPaysTwiceThePairedReward() {
        join(3); game.reset(1, true);
        advance(OPENING_TICKS);
        for (int id : new int[]{1, 3}) {
            game.cast(id, game.epoch, 0);
            var attempt = game.members.get(id).fishing;
            double ms = hitTime(attempt);
            assertEquals(id == 3 ? 40 : 20, game.hook(id, attempt.id(), ms, arrival(attempt, ms, 80)).gold(), 1e-9);
        }
    }

    @Test void fishingPaysOnlyForATimelyPressInsideTheZone() {
        join(2); game.reset(1, true);
        advance(OPENING_TICKS);
        game.members.get(1).charges = 4;
        game.cast(1, game.epoch, 1_000_000_000L);
        var attempt = game.members.get(1).fishing;
        double ms = hitTime(attempt);
        assertTrue(ms >= 0);
        // A press claimed later than the server clock allows is rejected.
        assertFalse(attempt.hit(ms, arrival(attempt, ms, -100)));
        int gold = game.members.get(1).gold;
        var result = game.hook(1, attempt.id(), ms, arrival(attempt, ms, 80));
        assertTrue(result.caught());
        assertEquals(20, result.gold(), 1e-9);
        assertEquals(gold + 20, game.members.get(1).gold);
        assertTrue(game.dirty);
        assertThrows(IllegalArgumentException.class, () -> game.hook(1, attempt.id(), ms, arrival(attempt, ms, 80)));

        game.cast(1, game.epoch, 0);
        var miss = game.members.get(1).fishing;
        double wrong = missTime(miss);
        assertFalse(game.hook(1, miss.id(), wrong, arrival(miss, wrong, 80)).caught());

        game.cast(1, game.epoch, 0);
        var stale = game.members.get(1).fishing;
        double late = hitTime(stale);
        assertFalse(game.hook(1, stale.id(), late, arrival(stale, late, DefenseFishing.MAX_LAG_MS + 100)).caught());
        // Striking before the bite or after the sweep ends also misses.
        game.cast(1, game.epoch, 0);
        var early = game.members.get(1).fishing;
        assertFalse(game.hook(1, early.id(), -1, arrival(early, 0, 0)).caught());
        assertEquals(gold + 20, game.members.get(1).gold);
        assertEquals(0, game.members.get(1).charges);
        assertEquals(24.2, DefenseFishing.reward(3), 1e-9);
        advance(DefenseBalance.DEFAULT.interestTicks() - game.tick);
        game.surrender(1);
        var stats = game.snapshot("ABCDEF").matchResults().getFirst();
        assertEquals(1, stats.catches());
        assertEquals(3, stats.fishingChances());
        assertEquals(20 + (gold + 20) * .02, stats.goldEarned(), 1e-9);
        game.reset(1, true);
        game.surrender(1);
        assertEquals(new TowerDefense.MatchStats(1, "Player 1", 0, 0, 0, 0, 0),
                game.snapshot("ABCDEF").matchResults().getFirst());
    }
}
