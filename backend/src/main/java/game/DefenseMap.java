package game;

import java.util.ArrayList;
import java.util.List;

/** One local team area. Arrows lead from the entrance on the top edge to the goal. */
final class DefenseMap {
    private static final List<String> PLAN = List.of(
            "---v-G---",
            "-..v.^..-",
            "-..v.^..-",
            "-v<<.^<<-",
            "-v.....^-",
            "-v.>>v.^-",
            "-v.^.v.^-",
            "->>^.v.^-",
            "-....v.^-",
            "-v<<<<.^-",
            "-v.....^-",
            "->>>>>>^-",
            "---------");
    static final int TILE = 240;
    static final int WIDTH = PLAN.getFirst().length() * TILE, HEIGHT = PLAN.size() * TILE;
    record Cell(int x, int y) {}
    static final List<Cell> PATH = tracePath();
    static final List<Cell> CELLS = buildCells();

    private static List<Cell> tracePath() {
        List<Cell> path = new ArrayList<>();
        int x = PLAN.getFirst().indexOf('v'), y = 0;
        while (path.size() < PLAN.size() * PLAN.getFirst().length()) {
            path.add(new Cell(x * TILE + TILE / 2, y * TILE + TILE / 2));
            switch (PLAN.get(y).charAt(x)) {
                case 'v' -> y++;
                case '^' -> y--;
                case '<' -> x--;
                case '>' -> x++;
                case 'G' -> { return List.copyOf(path); }
                default -> throw new IllegalStateException("Broken defense route");
            }
        }
        throw new IllegalStateException("Loop in defense route");
    }

    private static List<Cell> buildCells() {
        List<Cell> cells = new ArrayList<>();
        for (int row = 0; row < PLAN.size(); row++) {
            String line = PLAN.get(row);
            for (int col = 0; col < line.length(); col++) {
                if (line.charAt(col) != '.') continue;
                for (int dy : new int[]{1, 3})
                    for (int dx : new int[]{1, 3})
                        cells.add(new Cell(col * TILE + dx * TILE / 4, row * TILE + dy * TILE / 4));
            }
        }
        return List.copyOf(cells);
    }
}
