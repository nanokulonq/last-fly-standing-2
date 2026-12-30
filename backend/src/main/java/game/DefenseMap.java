package game;

import java.util.ArrayList;
import java.util.List;

/** Local coordinates for one team, measured on ward_background.webp. */
final class DefenseMap {
    static final int TILE = 240;
    private static int world(int pixel) { return (int) Math.round(pixel * 2.8); }
    static final int WIDTH = world(1400), HEIGHT = world(1123);
    static final int LEFT = world(138), RIGHT = world(1261), TOP = world(98), BOTTOM = world(1022);

    record Cell(int x, int y) {}
    record Knot(double x, double y, double distance) {}
    private static Cell at(int x, int y) { return new Cell(world(x), world(y)); }

    // Mirror about the center of the painted floor. Leave room for both bodies at the exit.
    private static List<List<Cell>> paths() {
        List<Cell> left = List.of(at(355, 98), at(355, 313), at(179, 313), at(179, 652),
                at(354, 652), at(354, 483), at(526, 483), at(526, 821), at(179, 821),
                at(179, 986), at(680, 986), at(680, 98));
        List<Cell> right = left.stream().map(p -> new Cell(world(1399) - p.x, p.y)).toList();
        return List.of(left, right);
    }

    static final List<List<Cell>> PATHS = paths();
    static final List<List<Knot>> ROUTES = PATHS.stream().map(DefenseMap::roundTurns).toList();
    // Last straight section of the shared corridor, after the rounded bend.
    static double corridor(int route) {
        List<Knot> knots = ROUTES.get(route);
        return knots.get(knots.size() - 2).distance();
    }

    static final List<Cell> CELLS = buildCells();

    /** Closest point on a route with its distance from the entrance and its gap to the sampled point. */
    record Spot(double x, double y, double distance, double gap) {}

    static Spot project(List<Knot> route, double x, double y) {
        Spot best = null;
        for (int i = 1; i < route.size(); i++) {
            Knot a = route.get(i - 1), b = route.get(i);
            double dx = b.x - a.x, dy = b.y - a.y, length = b.distance - a.distance;
            if (length <= 0) continue;
            double along = Math.clamp(((x - a.x) * dx + (y - a.y) * dy) / length, 0, length);
            double px = a.x + dx * along / length, py = a.y + dy * along / length;
            double gap = Math.hypot(px - x, py - y);
            if (best == null || gap < best.gap) best = new Spot(px, py, a.distance + along, gap);
        }
        return best;
    }

    /** A point on a route with the heading in radians. */
    record Bearing(double x, double y, double direction) {}

    /** Distances beyond the exit stop there. */
    static Bearing along(List<Knot> route, double distance) {
        int i = 1;
        while (i < route.size() - 1 && route.get(i).distance < distance) i++;
        Knot a = route.get(i - 1), b = route.get(i);
        double t = Math.clamp((distance - a.distance) / (b.distance - a.distance), 0, 1);
        return new Bearing(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, Math.atan2(b.y - a.y, b.x - a.x));
    }

    private static List<Cell> buildCells() {
        // Each dot covers two columns and two rows. Only the plot pattern is symmetric.
        String[] half = {"..-...", "..-...", "---...", "-.....", "-.---.",
                         "-.-.-.", "---.-.", "....-.", "-----.", "-....."};
        int[] columns = {158, 202, 245, 289, 332, 376, 419, 462, 505, 547, 590, 633,
                         766, 809, 851, 895, 937, 979, 1023, 1067, 1110, 1154, 1198, 1241};
        int[] rows = {141, 178, 213, 250, 292, 335, 378, 420, 463, 505,
                      548, 590, 632, 674, 716, 758, 800, 842, 884, 926};
        List<Cell> cells = new ArrayList<>();
        for (int row = 0; row < rows.length; row++) {
            for (int col = 0; col < columns.length; col++) {
                int plot = Math.min(col, columns.length - 1 - col) / 2;
                if (half[row / 2].charAt(plot) == '.') cells.add(at(columns[col], rows[row]));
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
