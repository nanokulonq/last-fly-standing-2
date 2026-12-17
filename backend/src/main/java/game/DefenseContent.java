package game;

import java.util.List;
import java.util.function.IntFunction;
import static game.DefenseMap.*;

/** Shared map geometry and immutable definitions. Distances are local to one team area. */
record DefenseContent(List<Tower> towers, IntFunction<Enemy> wave) {
    DefenseContent {
        towers = List.copyOf(towers);
        if (towers.isEmpty() || towers.stream().map(Tower::id).distinct().count() != towers.size())
            throw new IllegalArgumentException("Expected a non-empty tower catalog with unique IDs.");
    }

    static final int TEAMS = 6, TEAM_SIZE = 2, COLUMNS = 3;
    static final int GOAL_HP = 100;
    static final int START_GOLD = 1000, REWARD = 100, BREAK_TICKS = 5 * 60;
    record Tower(String id, String label, int cost, int range, int damage, int reloadTicks) {}
    record Enemy(String id, int hp, int speed, int damage, int attackTicks) {}

    static final Tower BASIC = new Tower("BASIC", "Basic tower", 100, 360, 1, 60);
    static final Enemy DUMMY = new Enemy("DUMMY", 10, 70, 1, 60);

    // One enemy per active corridor. Substitute a boss definition on its scheduled wave.
    static final DefenseContent DEFAULT = new DefenseContent(List.of(BASIC), number -> DUMMY);

    record MapRules(int columns, int width, int height, int tile, List<List<Cell>> paths,
                    int goalHp, int teamSize, List<Cell> cells, List<Tower> towers) {}
    MapRules rules() {
        return new MapRules(COLUMNS, WIDTH, HEIGHT, TILE, PATHS, GOAL_HP, TEAM_SIZE, CELLS, towers);
    }
}
