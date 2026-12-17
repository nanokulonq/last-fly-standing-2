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
    static final int WIDTH = 2160, HEIGHT = (int) Math.round(WIDTH * 4095.0 / 2856);
    // Measured first cross and spacing in ward_background.webp, in world units.
    private static final double STEP_X = 119.75, STEP_Y = 118.88;
    private static int x(double column) { return (int) Math.round(299 + column * STEP_X); }
    private static int y(double row) { return (int) Math.round(303 + row * STEP_Y); }
    record Cell(int x, int y) {}
    static final List<Cell> PATH = tracePath();
    static final List<Cell> CELLS = buildCells();
    record Knot(double x, double y, double distance) {}
    static final List<Knot> ROUTE = roundTurns(PATH);

    private static List<Cell> tracePath() {
        List<Cell> path = new ArrayList<>();
        int x = PLAN.getFirst().indexOf('v'), y = 0;
        while (path.size() < PLAN.size() * PLAN.getFirst().length()) {
            path.add(new Cell(x(2 * (x - 1) + .5), y == 0 ? 204 : y(2 * (y - 1) + .5)));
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
                for (int dy = 0; dy < 2; dy++)
                    for (int dx = 0; dx < 2; dx++)
                        cells.add(new Cell(x(2 * (col - 1) + dx), y(2 * (row - 1) + dy)));
            }
        }
        return List.copyOf(cells);
    }

    // Sample quadratic bends once. Cumulative lengths keep enemy speed constant through turns.
    private static List<Knot> roundTurns(List<Cell> path) {
        List<Knot> route = new ArrayList<>();
        route.add(new Knot(path.getFirst().x, path.getFirst().y, 0));
        for (int i = 1; i < path.size() - 1; i++) {
            Cell a = path.get(i - 1), b = path.get(i), c = path.get(i + 1);
            if (a.x == c.x || a.y == c.y) continue;
            for (int step = 0; step <= 8; step++) {
                double t = step / 8.0, in = 80 * (1 - t) * (1 - t), out = 80 * t * t;
                append(route, b.x + in * Integer.signum(a.x - b.x) + out * Integer.signum(c.x - b.x),
                        b.y + in * Integer.signum(a.y - b.y) + out * Integer.signum(c.y - b.y));
            }
        }
        append(route, path.getLast().x, path.getLast().y);
        return List.copyOf(route);
    }

    private static void append(List<Knot> route, double x, double y) {
        Knot prev = route.getLast();
        route.add(new Knot(x, y, prev.distance + Math.hypot(x - prev.x, y - prev.y)));
    }
}
