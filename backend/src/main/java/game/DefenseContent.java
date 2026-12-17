package game;

import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.function.BiFunction;
import static game.DefenseMap.*;

/** Shared map geometry and immutable definitions. Distances are local to one team area. */
record DefenseContent(List<Tower> towers, BiFunction<Integer, Integer, Wave> rotation, DefenseBalance balance) {
    DefenseContent(List<Tower> towers, IntFunction<Wave> wave) {
        this(towers, (number, hp) -> wave.apply(number), DefenseBalance.DEFAULT);
    }

    IntFunction<Wave> wave() { return number -> rotation.apply(number, balance.enemyHp()); }

    DefenseContent withBalance(DefenseBalance saved) {
        return new DefenseContent(towers.stream().map(t -> t.id().equals("FIRE_BASIC")
                ? saved.fireTower(0) : t).toList(), rotation, saved);
    }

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
        ELECTRIC, FROST, FIRE, WATER, NONE;

        static final Map<Element, Element> STRONG_AGAINST = Map.of(
                ELECTRIC, WATER, FROST, ELECTRIC, FIRE, FROST, WATER, FIRE);

        double multiplier(Element target) {
            if (STRONG_AGAINST.get(this) == target) return 2;
            if (STRONG_AGAINST.get(target) == this) return .5;
            return 1;
        }
    }

    enum DefenseClass { VOLT, CRYO, PYROMANCER, AQUARIUS }
    record Tower(String id, String label, Element element, int cost, int range, int damage, double reloadTicks) {}
    record Enemy(String model, String label, Element element, double hp, double speed, int damage, int attackTicks) {}
    record Wave(Enemy enemy, int countPerDoor, int intervalTicks) {
        int size() { return countPerDoor * ROUTES.size(); }
    }

    private static Tower basic(Element element, String label) {
        return new Tower(element.name() + "_BASIC", label, element, 175, 360, 10, 30);
    }

    enum EnemyType {
        TIMUR("Timur"), MENTOR("Mentor"), ALEXANDER("Alexander"), KIRILL("Kirill");

        private final String baseName;

        EnemyType(String baseName) {
            this.baseName = baseName;
        }

        Enemy enemy(Element element, int number, double speed) {
            return enemy(element, number, speed, DefenseBalance.DEFAULT.enemyHp());
        }

        Enemy enemy(Element element, int number, double speed, int startingHp) {
            double hp = startingHp * Math.pow(1.168, number - 1);
            String label = switch (element) {
                case NONE -> baseName;
                case ELECTRIC -> "AI " + baseName;
                case FROST -> "Frostbitten " + baseName;
                case FIRE -> "Hot " + baseName;
                case WATER -> baseName + " the Diver";
            };
            return new Enemy(name(), label, element, hp, speed, 1, 60);
        }
    }

    static final List<Tower> TOWERS = List.of(
            basic(Element.ELECTRIC, "Electric tower"), basic(Element.FROST, "Frost tower"),
            DefenseBalance.DEFAULT.fireTower(0), basic(Element.WATER, "Water tower"));

    record MapRules(int columns, int width, int height, int tile, List<List<Cell>> paths,
                    int goalHp, int teamSize, int interestTicks, int interestPercent, List<Cell> cells, List<Tower> towers,
                    Map<Element, Element> strongAgainst, DefenseBalance balance) {}
    MapRules rules() {
        return new MapRules(COLUMNS, WIDTH, HEIGHT, TILE, PATHS, GOAL_HP, TEAM_SIZE,
                INTEREST_TICKS, INTEREST_PERCENT, CELLS, towers, Element.STRONG_AGAINST, balance);
    }
}
