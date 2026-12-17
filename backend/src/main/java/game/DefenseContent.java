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
    static final int PER_DOOR = 30, SPAWN_INTERVAL = 144;
    static final int WAVE_SIZE = PER_DOOR * ROUTES.size();

    enum Element {
        ELECTRIC, FROST, FIRE, WATER;

        Element strongAgainst() {
            return switch (this) {
                case ELECTRIC -> WATER;
                case FROST -> ELECTRIC;
                case FIRE -> FROST;
                case WATER -> FIRE;
            };
        }

        double multiplier(Element target) {
            if (strongAgainst() == target) return 2;
            if (target.strongAgainst() == this) return .5;
            return 1;
        }
    }

    enum DefenseClass { VOLT, CRYO, PYROMANCER, AQUARIUS }
    record Tower(String id, String label, Element element, int cost, int range, int damage, int reloadTicks) {}
    record Enemy(String model, String label, Element element, double hp, int speed, int damage, int attackTicks) {}

    private static Tower basic(Element element, String label) {
        return new Tower(element.name() + "_BASIC", label, element, 100, 360, 10, 30);
    }

    private static Enemy enemy(int number) {
        double hp = 75 * Math.pow(1.168, number - 1);
        return switch ((number - 1) % 4) {
            case 0 -> new Enemy("TIMUR", "Hot Timur", Element.FIRE, hp, 70, 1, 60);
            case 1 -> new Enemy("MENTOR", "AI Mentor", Element.ELECTRIC, hp, 70, 1, 60);
            case 2 -> new Enemy("ALEXANDER", "Frostbitten Alexander", Element.FROST, hp, 70, 1, 60);
            default -> new Enemy("KIRILL", "Kirill the Diver", Element.WATER, hp, 70, 1, 60);
        };
    }

    static final DefenseContent DEFAULT = new DefenseContent(List.of(
            basic(Element.ELECTRIC, "Electric tower"), basic(Element.FROST, "Frost tower"),
            basic(Element.FIRE, "Fire tower"), basic(Element.WATER, "Water tower")), DefenseContent::enemy);

    record MapRules(int columns, int width, int height, int tile, List<List<Cell>> paths,
                    int goalHp, int teamSize, List<Cell> cells, List<Tower> towers,
                    java.util.Map<Element, Element> strongAgainst) {}
    MapRules rules() {
        var strengths = new java.util.EnumMap<Element, Element>(Element.class);
        for (Element e : Element.values()) strengths.put(e, e.strongAgainst());
        return new MapRules(COLUMNS, WIDTH, HEIGHT, TILE, PATHS, GOAL_HP, TEAM_SIZE, CELLS, towers, strengths);
    }
}
