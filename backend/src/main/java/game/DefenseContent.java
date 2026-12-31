package game;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Arrays;
import java.util.List;
import java.util.random.RandomGenerator;
import java.util.stream.Stream;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.function.BiFunction;
import static game.DefenseMap.*;

/** Shared map geometry and immutable definitions. Distances are local to one team area. */
record DefenseContent(List<Tower> towers, BiFunction<Integer, DefenseBalance, Wave> rotation, DefenseBalance balance) {
    DefenseContent(List<Tower> towers, IntFunction<Wave> wave) {
        this(towers, (number, balance) -> wave.apply(number), DefenseBalance.DEFAULT);
    }

    IntFunction<Wave> wave() { return number -> rotation.apply(number, balance); }

    DefenseContent withBalance(DefenseBalance saved) {
        return new DefenseContent(towers.stream().map(t -> saved.tier(t, 0)).toList(), rotation, saved);
    }

    DefenseContent {
        towers = List.copyOf(towers);
        if (towers.isEmpty() || towers.stream().map(Tower::id).distinct().count() != towers.size())
            throw new IllegalArgumentException("Expected a non-empty tower catalog with unique IDs.");
    }

    static final int TEAMS = 6, TEAM_SIZE = 2, COLUMNS = 3;
    static final int GOAL_HP = 100;
    static final int START_GOLD = 250, TRAINING_GOLD = 100_000;
    static final int STUN_TICKS = 30, STUN_COOLDOWN_TICKS = 2 * 60, FREEZE_COOLDOWN_TICKS = 3 * 60;
    static final int OPENING_TICKS = 5 * 60, BREAK_TICKS = 3 * 60, AFTER_LAST_SPAWN_TICKS = 15 * 60;
    static final int INTEREST_PERCENT = 2;
    static final int FULL_RATE_LIMIT = 50_000, HALF_RATE_LIMIT = 200_000;

    enum Element implements DefenseItems.Item {
        ELECTRIC, FROST, FIRE, WATER, PHYSICAL, NEUTRAL, NONE;

        static final Map<Element, Element> STRONG_AGAINST = Map.of(
                ELECTRIC, WATER, FROST, ELECTRIC, FIRE, FROST, WATER, FIRE);

        double multiplier(Element target) {
            if (this == NEUTRAL) return .5;
            if (STRONG_AGAINST.get(this) == target) return 2;
            if (STRONG_AGAINST.get(target) == this) return .5;
            return 1;
        }
    }

    enum DefenseClass {
        VOLT(Element.ELECTRIC), CRYO(Element.FROST), PYROMANCER(Element.FIRE), AQUARIUS(Element.WATER), ENGINEER(Element.PHYSICAL),
        ALCHEMIST(Element.NEUTRAL);

        final Element element;
        DefenseClass(Element element) { this.element = element; }
    }

    sealed interface Combination permits Dual, Triple {}

    enum Triple implements Combination {
        INSTABILITY("Instability Reactor", Element.ELECTRIC, Element.FROST, Element.FIRE),
        CYCLONE("Eye of the Storm", Element.FROST, Element.WATER, Element.ELECTRIC),
        GEYSER("Obsidian Geyser", Element.FIRE, Element.FROST, Element.WATER),
        ION("Ion Storm", Element.WATER, Element.FIRE, Element.ELECTRIC);

        final String label;
        final Element damage;
        final List<Element> required;

        Triple(String label, Element damage, Element second, Element third) {
            this.label = label;
            this.damage = damage;
            required = List.of(damage, second, third);
        }
    }

    enum Dual implements Combination {
        THERMAL("Thermal Shock", Element.FROST, Element.FIRE),
        SUPERCONDUCTOR("Superconductor", Element.ELECTRIC, Element.FROST),
        TIDE("Ice Tide", Element.FROST, Element.WATER),
        PLASMA("Plasma Reactor", Element.ELECTRIC, Element.FIRE),
        STORM("Thunderstorm", Element.WATER, Element.ELECTRIC),
        STEAM("Steam Reactor", Element.FIRE, Element.WATER),
        FLAMETHROWER("Flamethrower", Element.FIRE, Element.PHYSICAL),
        CRYOCANNON("Cryocannon", Element.PHYSICAL, Element.FROST),
        RAILGUN("Railgun", Element.PHYSICAL, Element.ELECTRIC),
        HYDROCANNON("Hydrocannon", Element.WATER, Element.PHYSICAL),
        CRUCIBLE("Golden Crucible", Element.FIRE, Element.NEUTRAL),
        STATUE("Golden Statue", Element.FROST, Element.NEUTRAL),
        ELECTROLYSIS("Electrolysis", Element.ELECTRIC, Element.NEUTRAL),
        ACID("Acid Bath", Element.NEUTRAL, Element.WATER),
        MINT("Mint", Element.PHYSICAL, Element.NEUTRAL);

        final String label;
        final Element damage, other;

        Dual(String label, Element damage, Element other) {
            this.label = label;
            this.damage = damage;
            this.other = other;
        }
    }

    /** Towers with a movement slow. Names match the tower IDs used by the editor. */
    enum Slowing { FROST, SUPERCONDUCTOR, TIDE, CRYOCANNON, STATUE, INSTABILITY, CYCLONE, SYNTHESIZER }

    record Tower(String id, String label, Element element, int cost, int range, int damage, double reloadTicks,
                 @JsonInclude(JsonInclude.Include.NON_NULL) Dual dual,
                 @JsonInclude(JsonInclude.Include.NON_NULL) Triple triple) {
        Tower(String id, String label, Element element, int cost, int range, int damage, double reloadTicks) {
            this(id, label, element, cost, range, damage, reloadTicks, null, null);
        }

        boolean synthesizer() { return id.equals("SYNTHESIZER"); }
        boolean basic() { return id.equals(element.name() + "_BASIC"); }
    }
    record Enemy(String model, String label, Element element, double hp, double speed, int damage, int attackTicks) {
        int offspring() { return model.equals(EnemyType.ARTHUR.name()) ? 3 : 0; }
    }
    static final int GROUP_GAP_TICKS = 60;

    record EnemyGroup(Enemy enemy, int countPerDoor, int intervalTicks, double goldMultiplier) {
        int killCount() { return countPerDoor * ROUTES.size() * (1 + enemy.offspring()); }
    }

    record Wave(List<EnemyGroup> groups, boolean boss, boolean mutation) {
        Wave { groups = List.copyOf(groups); }

        Wave(Enemy enemy, int countPerDoor, int intervalTicks, double goldMultiplier, boolean boss) {
            this(List.of(new EnemyGroup(enemy, countPerDoor, intervalTicks, goldMultiplier)), boss, false);
        }

        Wave(Enemy enemy, int countPerDoor, int intervalTicks) {
            this(enemy, countPerDoor, intervalTicks, 1, false);
        }

        Enemy enemy() { return groups.getFirst().enemy(); }
        int killCount() { return groups.stream().mapToInt(EnemyGroup::killCount).sum(); }

        /** Elite enemies per door at each release: 0, 1, or 2 if the extra pair is elite too. */
        byte[] eliteReleases(int number, RandomGenerator random) {
            var selected = new byte[groups.stream().mapToInt(EnemyGroup::countPerDoor).sum()];
            if (boss || number < 26) return selected;
            int percent = Math.min(5, 1 + (number - 26) / 10) * 5;
            int[] slots = new int[selected.length];
            int eligible = 0, offset = 0;
            for (var group : groups) {
                int count = group.countPerDoor();
                if (EnemyType.valueOf(group.enemy().model()).elemental == null)
                    for (int i = 0; i < count; i++) slots[eligible++] = offset + i;
                offset += count;
            }
            int count = Math.ceilDiv(eligible * percent, 100);
            // Round once per door even when an item doubles the releases in just one area.
            int extras = Math.ceilDiv(2 * eligible * percent, 100) - count;
            for (int i = 0; i < count; i++) {
                int pick = random.nextInt(eligible);
                selected[slots[pick]] = (byte) (i < extras ? 2 : 1);
                slots[pick] = slots[--eligible];
            }
            return selected;
        }
    }

    enum EnemyType {
        TIMUR("Timur"), MENTOR("Mentor"), ALEXANDER("Alexander"), KIRILL("Kirill"),
        VLAD("Vlad Levchik"), DIMA("Dima"), ANDREY("Andrey"), YARIK("Yarik"), GOTH("Goth girl"),
        ARTHUR("Arthur"), NIKON("Nikon"), VADIM_UA("Vadim UA"), RITA("Rita the Chicken"),
        NIKON_CHEPUKH("Nikon Chepukh"), ILYA("Convict Ilya"), NSVI_ZHABYCH("NSVI Zhabych"),
        YURA("Nerdy Yura"), SAID("Said"),
        RAGING_VLAD("Raging Vlad", Element.FIRE), BRUNO("Bruno", Element.ELECTRIC),
        FROST_ALEXANDER("Frostbitten Alexander", Element.FROST), WATER_TIMUR("Timur the Water Carrier", Element.WATER),
        COMBINE("Gomselmash Combine", Element.PHYSICAL), GREEDY_MENTOR("Greedy Mentor", Element.NEUTRAL);

        private final String baseName;
        /** The summoned boss whose abilities this model shares. The wave still sets its own damage matchup. */
        final Element elemental;

        EnemyType(String baseName) { this(baseName, null); }

        EnemyType(String baseName, Element elemental) {
            this.baseName = baseName;
            this.elemental = elemental;
        }

        Enemy enemy(Element element, int number, double speed) {
            return enemy(element, number, speed, DefenseBalance.DEFAULT, 1);
        }

        Enemy enemy(Element element, int number, double speed, DefenseBalance balance, double hpMultiplier) {
            double hp = balance.enemyHp() * Math.pow(balance.enemyHpMultiplier(), number - 1) * hpMultiplier;
            if (this == TIMUR) hp *= 2;
            String label = switch (element) {
                case NONE -> baseName;
                case PHYSICAL, NEUTRAL -> throw new IllegalArgumentException(element.name());
                case ELECTRIC -> "AI " + baseName;
                case FROST -> "Frostbitten " + baseName;
                case FIRE -> "Hot " + baseName;
                case WATER -> baseName + " the Diver";
            };
            return new Enemy(name(), elemental == null ? label : baseName, element, hp, speed, 1, 60);
        }
    }

    static final List<Tower> TOWERS = Stream.of(Stream.of(
            DefenseBalance.DEFAULT.tower(Element.ELECTRIC, 0), DefenseBalance.DEFAULT.tower(Element.FROST, 0),
            DefenseBalance.DEFAULT.tower(Element.FIRE, 0), DefenseBalance.DEFAULT.tower(Element.WATER, 0),
            DefenseBalance.DEFAULT.tower(Element.PHYSICAL, 0), DefenseBalance.DEFAULT.tower(Element.NEUTRAL, 0)),
            Arrays.stream(Dual.values()).map(d -> DefenseBalance.DEFAULT.tower(d, 0)),
            Arrays.stream(Triple.values()).map(t -> DefenseBalance.DEFAULT.tower(t, 0)),
            Stream.of(DefenseBalance.DEFAULT.synthesizer().getFirst().tower()))
            .flatMap(stream -> stream).toList();

    record MapRules(int columns, int width, int height, int tile, List<List<Cell>> paths,
                    int goalHp, int teamSize, int steleLimit, int interestTicks, int interestPercent, List<Cell> cells, List<Tower> towers,
                    Map<Element, Element> strongAgainst, List<DefenseMutation.Odds> mutationOdds, DefenseBalance balance) {}
    MapRules rules() {
        return new MapRules(COLUMNS, WIDTH, HEIGHT, TILE, PATHS, GOAL_HP, TEAM_SIZE, DefenseItems.Stele.LIMIT_PER_PLAYER,
                balance.interestTicks(), INTEREST_PERCENT, CELLS, towers, Element.STRONG_AGAINST, DefenseMutation.ODDS, balance);
    }
}
