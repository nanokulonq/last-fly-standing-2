package game;

import java.util.List;
import java.util.function.IntFunction;
import static game.DefenseMap.*;

/** Shared map geometry and immutable definitions. Distances are local to one team area. */
record DefenseContent(List<Tower> towers, IntFunction<Wave> wave) {
    DefenseContent {
        towers = List.copyOf(towers);
        if (towers.isEmpty() || towers.stream().map(Tower::id).distinct().count() != towers.size())
            throw new IllegalArgumentException("Expected a non-empty tower catalog with unique IDs.");
    }

    static final int TEAMS = 6, TEAM_SIZE = 2, COLUMNS = 3;
    static final int GOAL_HP = 100;
    static final int START_GOLD = 250, BREAK_TICKS = 5 * 60;
    static final int INTEREST_TICKS = 10 * 60, INTEREST_PERCENT = 2;

    static double waveReward(int number) {
        return 60 * Math.pow(1.10, number - 1);
    }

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
    record Enemy(String model, String label, Element element, double hp, double speed, int damage, int attackTicks) {}
    record Wave(Enemy enemy, int countPerDoor, int intervalTicks) {
        int size() { return countPerDoor * ROUTES.size(); }
    }

    private static Tower basic(Element element, String label) {
        return new Tower(element.name() + "_BASIC", label, element, 175, 360, 10, 30);
    }

    enum EnemyType {
        TIMUR, MENTOR, ALEXANDER, KIRILL;

        Enemy enemy(Element element, int number, double speed) {
            double hp = 75 * Math.pow(1.168, number - 1);
            String label = switch (this) {
                case TIMUR -> element == Element.FIRE ? "Hot Timur" : "Timur";
                case MENTOR -> "AI Mentor";
                case ALEXANDER -> element == Element.FROST ? "Frostbitten Alexander" : "Alexander";
                case KIRILL -> element == Element.WATER ? "Kirill the Diver" : "Kirill";
            };
            return new Enemy(name(), label, element, hp, speed, 1, 60);
        }
    }

    static final List<Tower> TOWERS = List.of(
            basic(Element.ELECTRIC, "Electric tower"), basic(Element.FROST, "Frost tower"),
            basic(Element.FIRE, "Fire tower"), basic(Element.WATER, "Water tower"));

    record MapRules(int columns, int width, int height, int tile, List<List<Cell>> paths,
                    int goalHp, int teamSize, int interestTicks, int interestPercent, List<Cell> cells, List<Tower> towers,
                    java.util.Map<Element, Element> strongAgainst) {}
    MapRules rules() {
        var strengths = new java.util.EnumMap<Element, Element>(Element.class);
        for (Element e : Element.values()) strengths.put(e, e.strongAgainst());
        return new MapRules(COLUMNS, WIDTH, HEIGHT, TILE, PATHS, GOAL_HP, TEAM_SIZE,
                INTEREST_TICKS, INTEREST_PERCENT, CELLS, towers, strengths);
    }
}
