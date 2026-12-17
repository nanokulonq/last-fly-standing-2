package game;

import org.junit.jupiter.api.Test;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static org.junit.jupiter.api.Assertions.*;

class TowerDefenseTest {
    final TowerDefense game = new TowerDefense();

    void advance(int steps) { for (int i = 0; i < steps; i++) game.step(); }
    void join(int n) { for (int i = 1; i <= n; i++) game.join(i, "Player " + i); }
    void build(int id, int team, int cell) { game.build(id, game.epoch, team, cell, "BASIC"); }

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
        var left = new TowerDefense.Creep(DUMMY, 0, ROUTES.getFirst());
        var right = new TowerDefense.Creep(DUMMY, 0, ROUTES.getLast());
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
        advance(BREAK_TICKS + 520);
        var creep = game.lanes[0].enemies[0];
        assertTrue(creep.x < pixel(355, 98).x() && creep.y < pixel(355, 313).y());
        assertTrue(game.shots.isEmpty());
        double x = creep.x, y = creep.y;
        for (int i = 0; i < 120; i++) {
            game.step();
            assertEquals(DUMMY.speed() * Engine.DT, Math.hypot(creep.x - x, creep.y - y), .01);
            x = creep.x;
            y = creep.y;
        }
        var shot = game.frame(false).shots().getFirst();
        assertEquals(0, shot.route());
        assertEquals(pixel(355, 313).y(), shot.y(), .001);
        assertTrue(Math.hypot(shot.x() - tower.x(), shot.y() - tower.y()) <= BASIC.range());
        assertEquals(9, creep.hp);
        assertEquals(10, game.lanes[0].enemies[1].hp);
    }

    @Test void skinsAreSharedCosmeticsWithoutClassLimitsOrMatchChanges() {
        join(2);
        for (var definition : Classes.ALL) game.chooseSkin(1, definition.wireId());
        assertThrows(IllegalArgumentException.class, () -> game.chooseSkin(1, 999));
        for (int id = 1; id <= 2; id++) game.chooseSkin(id, Classes.CRYO.wireId());
        game.shuffle(1);
        game.reset(1, true);
        assertThrows(IllegalArgumentException.class, () -> game.chooseSkin(1, Classes.ACE.wireId()));
        for (var player : game.snapshot("ABCDEF").players()) {
            assertEquals(Classes.CRYO.wireId(), player.skin());
            assertEquals(START_GOLD, player.gold());
        }
        game.surrender(1);
        game.chooseSkin(2, Classes.QUEEN.wireId());
        game.reset(1, true);
        assertEquals(Classes.QUEEN.wireId(), game.members.get(2).skin);
    }

    @Test void catalogCanScheduleABossAndOfferAnotherTowerWithoutChangingRoomRules() {
        Tower extra = new Tower("TEST", "Test tower", 250, 400, 10, 30);
        Enemy boss = new Enemy("BOSS", 35, 40, 2, 60);
        var catalog = new DefenseContent(java.util.List.of(BASIC, extra), wave -> wave == 2 ? boss : DUMMY);
        TowerDefense custom = new TowerDefense(catalog);
        custom.join(1, "Host"); custom.reset(1, true);
        custom.build(1, custom.epoch, 0, cell(289, 141), extra.id());
        custom.build(1, custom.epoch, 0, cell(1110, 141), extra.id());
        for (int i = 0; i < 2 * BREAK_TICKS + 2; i++) custom.step();
        var snapshot = custom.snapshot("ABCDEF");
        assertEquals(extra, snapshot.rules().towers().getLast());
        assertEquals(START_GOLD - 2 * extra.cost() + REWARD, snapshot.players().getFirst().gold());
        assertEquals(2, snapshot.frame().enemies().size());
        for (var target : snapshot.frame().enemies()) {
            assertEquals(boss.id(), target.type());
            assertEquals(boss.hp() - extra.damage(), target.hp());
        }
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
        advance(BREAK_TICKS);
        assertEquals(12, game.frame(false).enemies().size());
    }

    @Test void buildsAreAtomicPersonalAndBoundToTheCurrentGame() {
        join(2); game.reset(1, true);
        build(1, 0, 0);
        assertThrows(IllegalArgumentException.class, () -> build(2, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> build(2, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> build(2, 0, -1));
        assertThrows(IllegalArgumentException.class, () -> game.build(2, game.epoch, 0, 1, "OTHER"));
        assertEquals(1000, game.members.get(2).gold);
        for (int i = 1; i < 10; i++) build(1, 0, i);
        assertEquals(0, game.members.get(1).gold);
        assertThrows(IllegalArgumentException.class, () -> build(1, 0, 10));
        build(2, 0, 10);
        game.surrender(1); game.reset(1, true);
        assertThrows(IllegalArgumentException.class, () -> game.build(2, game.epoch - 1, 0, 10, "BASIC"));
        assertEquals(1000, game.members.get(2).gold);
        assertTrue(game.snapshot("ABCDEF").areas().getFirst().towers().isEmpty());
    }

    @Test void waitsForBothDoorsAndAllTeamsAndPaysEachSurvivorExactlyOnce() {
        join(3); game.reset(1, true);
        build(1, 0, cell(289, 141));
        build(2, 0, cell(419, 141));
        advance(BREAK_TICKS - 1);
        assertEquals(0, game.wave);
        game.step();
        assertEquals(4, game.frame(false).enemies().size());
        assertEquals(10, game.lanes[0].enemies[0].hp);
        advance(1);
        assertEquals(8, game.lanes[0].enemies[0].hp);
        assertEquals(2, game.frame(false).shots().size());
        assertTrue(game.snapshot("ABCDEF").frame().shots().isEmpty());
        advance(59);
        assertEquals(8, game.lanes[0].enemies[0].hp);
        advance(181);
        assertNull(game.lanes[0].enemies[0]);
        assertEquals(10, game.lanes[0].enemies[1].hp);
        assertEquals(0, game.spawnAt);
        assertEquals(900, game.members.get(2).gold);
        build(1, 0, cell(979, 250));
        build(2, 0, cell(1110, 250));
        advance(241);
        assertNull(game.lanes[0].enemies[1]);
        assertEquals(0, game.spawnAt);
        assertEquals(800, game.members.get(2).gold);
        game.leave(3);
        assertTrue(game.frame(false).enemies().isEmpty());
        assertEquals(game.tick + BREAK_TICKS, game.spawnAt);
        for (var m : game.members.values()) assertEquals(900, m.gold);
        advance(BREAK_TICKS - 1);
        assertEquals(1, game.wave);
        game.step();
        assertEquals(2, game.wave);
        assertEquals(2, game.frame(false).enemies().size());
    }

    @Test void bothAttackOneGoalAndOnlyLastLossEndsPlay() {
        join(3); game.reset(1, true);
        build(1, 0, cell(289, 141));
        build(1, 0, cell(419, 141));
        int travel = (int)Math.ceil(ROUTES.getFirst().getLast().distance() * 60.0 / DUMMY.speed());
        advance(BREAK_TICKS + travel + 59);
        assertEquals(100, game.lanes[1].hp);
        game.step();
        assertEquals(99, game.lanes[0].hp);
        assertEquals(98, game.lanes[1].hp);
        advance(49 * 60);
        assertEquals(Engine.State.PLAYING, game.state);
        assertEquals(0, game.lanes[1].hp);
        assertEquals(1, game.frame(false).enemies().size());
        assertEquals(1000, game.members.get(3).gold);
        assertEquals(1000, game.members.get(2).gold);
        assertThrows(IllegalArgumentException.class, () -> build(3, 1, 9));
        game.leave(1); game.leave(2);
        assertEquals(3, game.host);
        assertEquals(Engine.State.DEFEAT, game.state);
        game.reset(3, true);
        advance(BREAK_TICKS + travel + GOAL_HP / 2 * DUMMY.attackTicks());
        assertEquals(Engine.State.DEFEAT, game.state);
        assertEquals(0, game.lanes[1].hp);
    }

    @Test void oneTowerInTheSharedCorridorFiresOnceThenRetargetsAfterAKill() {
        join(1); game.reset(1, true);
        advance(BREAK_TICKS + (int)Math.ceil(ROUTES.getFirst().getLast().distance() * 60.0 / DUMMY.speed()));
        build(1, 0, cell(766, 141));
        advance(1);
        assertEquals(1, game.shots.size());
        assertEquals(1, game.shots.getFirst().route());
        assertEquals(10, game.lanes[0].enemies[0].hp);
        advance(9 * BASIC.reloadTicks());
        assertNull(game.lanes[0].enemies[1]);
        assertEquals(0, game.spawnAt);
        advance(BASIC.reloadTicks());
        assertEquals(0, game.shots.getLast().route());
        assertEquals(9, game.lanes[0].enemies[0].hp);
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
        advance(BREAK_TICKS);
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

    @Test void spectatorsCannotMoveOrKeepAnAreaAlive() {
        join(1); game.choose(1, 5); game.reset(1, true);
        game.join(2, "Waiting");
        game.move(2, game.epoch, 1, 100, 100);
        assertEquals(0, game.members.get(2).sequence);
        assertThrows(IllegalArgumentException.class, () -> build(2, 5, 0));
        advance(300);
        assertEquals(1, game.frame(true).actors().size());
        assertEquals(5, game.frame(true).enemies().getFirst().team());
        game.leave(1);
        assertEquals(Engine.State.DEFEAT, game.state);
        game.reset(2, false);
        assertEquals(0, game.members.get(2).team);
    }
}
