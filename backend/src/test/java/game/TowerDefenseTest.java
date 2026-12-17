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

    @Test void routeAndFourIndependentSlotsPerPlotCoverTheInterior() {
        var rules = game.snapshot("ABCDEF").rules();
        assertEquals(9 * TILE, rules.width());
        assertEquals(13 * TILE, rules.height());
        assertEquals(45, rules.path().size());
        assertEquals(45, rules.path().stream().distinct().count());
        assertEquals(new Cell(840, 120), rules.path().getFirst());
        assertEquals(new Cell(1320, 120), rules.path().getLast());
        assertEquals(136, rules.cells().size());
        for (int row = 1; row <= 11; row++) {
            for (int col = 1; col <= 7; col++) {
                boolean road = PATH.contains(new Cell(col * TILE + 120, row * TILE + 120));
                for (int x : new int[]{60, 180})
                    for (int y : new int[]{60, 180})
                        assertEquals(!road, CELLS.contains(new Cell(col * TILE + x, row * TILE + y)));
            }
        }
    }

    @Test void enemyTurnsWithoutLosingDistanceAndShotsUseBothCoordinates() {
        join(1); game.reset(1, true);
        build(1, 0, CELLS.indexOf(new Cell(540, 1140)));
        advance(BREAK_TICKS + 600);
        var creep = game.lanes[0].enemy;
        assertEquals(840, creep.x, .001);
        assertEquals(820, creep.y, .001);
        assertTrue(game.shots.isEmpty());
        advance(120);
        assertEquals(720, creep.x, .001);
        assertEquals(840, creep.y, .001);
        var shot = game.frame(false).shots().getFirst();
        assertEquals(840, shot.y(), .001);
        assertTrue(Math.hypot(shot.x() - 540, shot.y() - 1140) <= BASIC.range());
        assertEquals(9, creep.hp);
    }

    @Test void catalogCanScheduleABossAndOfferAnotherTowerWithoutChangingRoomRules() {
        Tower extra = new Tower("TEST", "Test tower", 250, 400, 10, 30);
        Enemy boss = new Enemy("BOSS", 35, 40, 2, 60);
        var catalog = new DefenseContent(java.util.List.of(BASIC, extra), wave -> wave == 2 ? boss : DUMMY);
        TowerDefense custom = new TowerDefense(catalog);
        custom.join(1, "Host"); custom.reset(1, true);
        custom.build(1, custom.epoch, 0, CELLS.indexOf(new Cell(660, 300)), extra.id());
        for (int i = 0; i < 2 * BREAK_TICKS + 2; i++) custom.step();
        var snapshot = custom.snapshot("ABCDEF");
        assertEquals(extra, snapshot.rules().towers().getLast());
        assertEquals(START_GOLD - extra.cost() + REWARD, snapshot.players().getFirst().gold());
        var target = snapshot.frame().enemies().getFirst();
        assertEquals(boss.id(), target.type());
        assertEquals(boss.hp() - extra.damage(), target.hp());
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
        assertEquals(6, game.frame(false).enemies().size());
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

    @Test void waitsForAllLanesAndPaysEachSurvivorExactlyOnce() {
        join(3); game.reset(1, true);
        build(1, 0, CELLS.indexOf(new Cell(660, 300)));
        build(2, 0, CELLS.indexOf(new Cell(660, 420)));
        advance(299);
        assertEquals(0, game.wave);
        game.step();
        assertEquals(2, game.frame(false).enemies().size());
        assertEquals(10, game.lanes[0].enemy.hp);
        advance(1);
        assertEquals(8, game.lanes[0].enemy.hp);
        assertEquals(2, game.frame(false).shots().size());
        assertTrue(game.snapshot("ABCDEF").frame().shots().isEmpty());
        advance(59);
        assertEquals(8, game.lanes[0].enemy.hp);
        advance(181);
        assertNull(game.lanes[0].enemy);
        assertEquals(0, game.spawnAt);
        assertEquals(900, game.members.get(2).gold);
        build(3, 1, CELLS.indexOf(new Cell(540, 1140)));
        advance(400);
        assertEquals(10, game.lanes[1].enemy.hp);
        while (game.spawnAt == 0 && game.tick < 3000) game.step();
        assertEquals(game.tick + 300, game.spawnAt);
        for (var m : game.members.values()) assertEquals(1000, m.gold);
        advance(299);
        assertEquals(1, game.wave);
        game.step();
        assertEquals(2, game.wave);
        assertEquals(2, game.frame(false).enemies().size());
    }

    @Test void damageStartsOneSecondAfterArrivalAndOnlyLastLossEndsPlay() {
        join(3); game.reset(1, true);
        build(1, 0, CELLS.indexOf(new Cell(660, 540)));
        int travel = (int)Math.ceil((PATH.size() - 1) * TILE * 60.0 / DUMMY.speed());
        advance(BREAK_TICKS + travel + 59);
        assertEquals(PATH.getLast().x(), game.lanes[1].enemy.x);
        assertEquals(PATH.getLast().y(), game.lanes[1].enemy.y);
        assertEquals(100, game.lanes[1].hp);
        game.step();
        assertEquals(99, game.lanes[1].hp);
        advance(99 * 60);
        assertEquals(Engine.State.PLAYING, game.state);
        assertEquals(0, game.lanes[1].hp);
        assertEquals(1000, game.members.get(3).gold);
        assertEquals(1100, game.members.get(2).gold);
        assertThrows(IllegalArgumentException.class, () -> build(3, 1, 9));
        game.leave(1); game.leave(2);
        assertEquals(3, game.host);
        assertEquals(Engine.State.DEFEAT, game.state);
        game.reset(3, true);
        advance(BREAK_TICKS + travel + GOAL_HP * DUMMY.attackTicks());
        assertEquals(Engine.State.DEFEAT, game.state);
        assertEquals(0, game.lanes[1].hp);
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
        assertEquals(3, game.frame(false).enemies().size());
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
        assertEquals(TILE + 30, p.x);
        assertEquals(HEIGHT - TILE - 30, p.y);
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
