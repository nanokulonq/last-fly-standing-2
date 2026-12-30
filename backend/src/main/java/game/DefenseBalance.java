package game;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static game.DefenseContent.*;

/** Installation-wide saved values. A match keeps one immutable snapshot. */
record DefenseBalance(int enemyHp, double enemyHpMultiplier, double enemyGold, int interestSeconds, int burnSeconds, List<Level> fire,
                      List<SkillLevel> water, List<SkillLevel> electric, List<SkillLevel> frost,
                      int floodPercent, int bouncePercent, List<Integer> orbCosts, Map<Element, Elemental> elementals,
                      Map<Dual, List<ComboLevel>> dual, Map<Triple, List<ComboLevel>> triple,
                      TripleSkills tripleSkills, List<SynthLevel> synthesizer, List<GunLevel> physical,
                      double armorPercent, List<BasicLevel> neutral, MentorSkills mentorSkills, MintPool mintPool,
                      AlchemyGold alchemyGold, DefenseItems.Settings items, EngineerSkills engineerSkills,
                      Map<DefenseMercenaries.Kind, DefenseMercenaries.Stats> mercenaries, DefenseTalentSettings talents,
                      Map<Slowing, List<Integer>> slowPercent) {
    static final DefenseBalance DEFAULT = defaults(1.214);

    static DefenseBalance defaults(double enemyHpMultiplier) {
        return new DefenseBalance(75, enemyHpMultiplier, 2, 15, 3, List.of(
                new Level(10, 3, 360, 180, 175, 3.2),
                new Level(70, 21, 360, 180, 700, 3.2),
                new Level(490, 150, 360, 180, 2500, 3.2),
                new Level(4900, 1500, 360, 180, 8000, 3.2)),
                levels(180, 1, 35, 245, 1720, 17200),
                levels(1500, .5, 50, 350, 2450, 24500),
                levels(360, 1, 20, 210, 1470, 14700), 50, 50,
                List.of(100, 200, 300, 400, 500),
                Map.of(Element.FIRE, new Elemental(80, 5, 12),
                        Element.ELECTRIC, new Elemental(110, 5, 12),
                        Element.FROST, new Elemental(70, 5, 12),
                        Element.WATER, new Elemental(90, 5, 12),
                        Element.PHYSICAL, new Elemental(80, 5, 12),
                        Element.NEUTRAL, new Elemental(80, 5, 12)),
                Map.ofEntries(
                        Map.entry(Dual.THERMAL, List.of(
                                new ComboLevel(150, 2, 360, 1000, 0, 2, 0),
                                new ComboLevel(1050, 2, 360, 3000, 0, 4, 0),
                                new ComboLevel(7350, 2, 360, 9000, 0, 7, 0),
                                new ComboLevel(73500, 2, 360, 27000, 0, 15, 0))),
                        Map.entry(Dual.SUPERCONDUCTOR, dualLevels(110, 2, 390, 0, 320, 0)),
                        Map.entry(Dual.TIDE, dualLevels(180, 1.2, 400, 150, 0, 0)),
                        Map.entry(Dual.PLASMA, dualLevels(125, 1.5, 380, 210, 450, 45)),
                        Map.entry(Dual.STORM, dualLevels(105, 1, 420, 150, 65, 0)),
                        Map.entry(Dual.STEAM, dualLevels(90, 1, 370, 150, 75, 55)),
                        Map.entry(Dual.FLAMETHROWER, dualLevels(36, 5, 335, 170, 0, 40)),
                        Map.entry(Dual.CRYOCANNON, dualLevels(220, 1.2, 410, 0, 0, 0)),
                        Map.entry(Dual.RAILGUN, dualLevels(600, .5, 850, 32, 0, 0)),
                        Map.entry(Dual.HYDROCANNON, dualLevels(45, 5, 455, 44, 0, 0)),
                        Map.entry(Dual.CRUCIBLE, dualLevels(80, 1, 380, 150, 60, 60)),
                        Map.entry(Dual.STATUE, dualLevels(70, 2.5, 390, 175, 300, 0)),
                        Map.entry(Dual.ELECTROLYSIS, dualLevels(55, 1, 385, 220, 0, 0)),
                        Map.entry(Dual.ACID, dualLevels(90, .7, 400, 165, 55, 0)),
                        Map.entry(Dual.MINT, dualLevels(140, 2, 440, 150, 0, 0))),
                Map.of(Triple.INSTABILITY, tripleLevels(360, 2, 430, 225, 900, 120),
                        Triple.CYCLONE, tripleLevels(475, .8, 460, 210, 235, 0),
                        Triple.GEYSER, tripleLevels(650, 1.4, 420, 230, 1050, 0),
                        Triple.ION, tripleLevels(400, .8, 440, 200, 180, 0)),
                new TripleSkills(6, 25, 6, 30), List.of(
                        new SynthLevel(3600, 1.5, 460, 15000, 220, 5200, 1900, 380, 25),
                        new SynthLevel(10800, 1.5, 470, 30000, 230, 15600, 5700, 400, 50),
                        new SynthLevel(32400, 1.5, 480, 60000, 240, 46800, 17100, 420, 75),
                        new SynthLevel(97200, 1.5, 490, 120000, 250, 140400, 51300, 440, 100)), List.of(
                        new GunLevel(6, 5, 360, 175, 10, 200),
                        new GunLevel(42, 5, 360, 700, 15, 200),
                        new GunLevel(294, 5, 360, 2500, 20, 225),
                        new GunLevel(2940, 5, 360, 8000, 25, 250)), 1, List.of(
                        new BasicLevel(24, 2, 360, 175), new BasicLevel(168, 2, 360, 700),
                        new BasicLevel(1176, 2, 360, 2500), new BasicLevel(11760, 2, 360, 8000)),
                new MentorSkills(3, 15, 60, 10, DefenseMap.TILE, 1, 5, 3, 15), new MintPool(.5, 10),
                new AlchemyGold(List.of(50, 100, 150, 200), List.of(5, 5, 5, 5), List.of(50, 50, 50, 50),
                        List.of(10, 10, 10, 10), List.of(20, 20, 20, 20)), DefenseItems.Settings.DEFAULT,
                new EngineerSkills(List.of(2, 4, 6, 8), 20, 5, java.util.Collections.nCopies(4, DefenseMap.TILE / 3)), DefenseMercenaries.defaults(),
                DefenseTalentSettings.DEFAULT, slows());
    }

    // Ice Tide stores its cap and Golden Statue the share of one layer. Every other tower applies its value at once.
    private static Map<Slowing, List<Integer>> slows() {
        var slows = new EnumMap<Slowing, List<Integer>>(Slowing.class);
        for (Slowing tower : Slowing.values())
            slows.put(tower, java.util.Collections.nCopies(4, tower == Slowing.TIDE ? 60 : tower == Slowing.STATUE ? 5 : 30));
        return slows;
    }

    record EngineerSkills(List<Integer> napalmPercent, int napalmMaxStacks, int napalmSeconds, List<Integer> pushDistance) {
        EngineerSkills {
            napalmPercent = List.copyOf(napalmPercent);
            pushDistance = List.copyOf(pushDistance);
            if (napalmPercent.size() != 4 || napalmPercent.stream().anyMatch(value -> value < 0 || value > 100)
                    || napalmMaxStacks < 1 || napalmMaxStacks > 100 || napalmSeconds < 1 || napalmSeconds > 60
                    || pushDistance.size() != 4 || pushDistance.stream().anyMatch(value -> value < 0 || value > 5000))
                throw new IllegalArgumentException("Invalid defense settings.");
        }
    }

    record AlchemyGold(List<Integer> neutral, List<Integer> crucible, List<Integer> statue,
                       List<Integer> electrolysis, List<Integer> mint) {
        AlchemyGold {
            neutral = percentages(neutral);
            crucible = percentages(crucible);
            statue = percentages(statue);
            electrolysis = percentages(electrolysis);
            mint = percentages(mint);
        }

        private static List<Integer> percentages(List<Integer> levels) {
            if (levels.size() != 4 || levels.stream().anyMatch(value -> value < 0 || value > 1000))
                throw new IllegalArgumentException("Invalid defense settings.");
            return List.copyOf(levels);
        }
    }

    record MintPool(double intervalSeconds, int durationSeconds) {
        static final int MAX_SECONDS = 60;

        MintPool {
            if (durationSeconds < 1 || durationSeconds > MAX_SECONDS
                    || !(intervalSeconds >= .1 && intervalSeconds <= durationSeconds)
                    || Math.round(intervalSeconds * 10) / 10.0 != intervalSeconds)
                throw new IllegalArgumentException("Invalid defense settings.");
        }

        int intervalTicks() { return (int) Math.round(intervalSeconds * 60); }
    }

    record MentorSkills(int hits, int resistancePercent, int capPercent, int resistanceSeconds,
                        int pulseRadius, int disableSeconds, int cooldownSeconds, int jumpTiles, int revivePercent) {
        MentorSkills {
            if (hits < 1 || hits > 100 || resistancePercent < 1 || resistancePercent > 100
                    || capPercent < 1 || capPercent > 100 || resistanceSeconds < 1 || resistanceSeconds > 60
                    || pulseRadius < 1 || pulseRadius > 5000 || disableSeconds < 1 || disableSeconds > 60
                    || cooldownSeconds < 1 || cooldownSeconds > 60 || jumpTiles < 1 || jumpTiles > 50
                    || revivePercent < 1 || revivePercent > 100)
                throw new IllegalArgumentException("Invalid defense settings.");
        }
    }

    record BasicLevel(int damage, double attacksPerSecond, int range, int cost) {
        BasicLevel { validate(damage, range, 0, cost, attacksPerSecond); }
    }

    record GunLevel(int damage, double attacksPerSecond, int range, int cost, int critChance, int critPercent) {
        GunLevel {
            validate(damage, range, 0, cost, attacksPerSecond);
            if (critChance < 0 || critChance > 100 || critPercent < 100 || critPercent > 1000)
                throw new IllegalArgumentException("Invalid defense settings.");
        }
    }

    record SynthLevel(int damage, double attacksPerSecond, int range, int cost, int effectRadius,
                      int skillDamage, int burnDamage, int auraRadius, int bonusPercent) {
        SynthLevel {
            validate(damage, range, effectRadius, cost, attacksPerSecond);
            if (skillDamage < 0 || skillDamage > 1_000_000 || burnDamage < 0 || burnDamage > 1_000_000
                    || auraRadius < 0 || auraRadius > 5000 || bonusPercent < 0 || bonusPercent > 1000)
                throw new IllegalArgumentException("Invalid defense settings.");
        }

        Tower tower() {
            return new Tower("SYNTHESIZER", "Elemental Synthesizer", Element.FROST,
                    cost, range, damage, 60 / attacksPerSecond);
        }
    }

    record TripleSkills(int cycloneMaxRate, int ionBonusPercent, int ionMaxStacks, int ionPulseTicks) {
        TripleSkills {
            if (cycloneMaxRate < 1 || cycloneMaxRate > 20 || ionBonusPercent < 1 || ionBonusPercent > 1000
                    || ionMaxStacks < 1 || ionMaxStacks > 10 || ionPulseTicks < 6 || ionPulseTicks > 180)
                throw new IllegalArgumentException("Invalid defense settings.");
        }
    }

    private static List<ComboLevel> tripleLevels(int hit, double rate, int range, int radius, int skill, int burn) {
        return List.of(new ComboLevel(hit, rate, range, 3000, radius, skill, burn),
                new ComboLevel(hit * 6, rate, range, 9000, radius, skill * 6, burn * 6),
                new ComboLevel(hit * 36, rate, range, 27000, radius, skill * 36, burn * 36),
                new ComboLevel(hit * 360, rate, range, 81000, radius, skill * 360, burn * 360));
    }

    private static List<ComboLevel> dualLevels(int hit, double rate, int range, int radius, int skill, int burn) {
        return List.of(new ComboLevel(hit, rate, range, 1000, radius, skill, burn),
                new ComboLevel(hit * 7, rate, range, 3000, radius, skill * 7, burn * 7),
                new ComboLevel(hit * 49, rate, range, 9000, radius, skill * 49, burn * 49),
                new ComboLevel(hit * 490, rate, range, 27000, radius, skill * 490, burn * 490));
    }

    record Elemental(double speed, int damage, double hpMultiplier) {
        Elemental {
            if (!(speed > 0 && speed <= 5000)
                    || damage < 1 || damage > GOAL_HP || !(hpMultiplier > 0 && hpMultiplier <= 10000))
                throw new IllegalArgumentException("Invalid defense settings.");
        }
    }

    private static List<SkillLevel> levels(int radius, double rate, int first, int second, int third, int fourth) {
        return List.of(new SkillLevel(first, 360, radius, 175, rate), new SkillLevel(second, 360, radius, 700, rate),
                new SkillLevel(third, 360, radius, 2500, rate), new SkillLevel(fourth, 360, radius, 8000, rate));
    }

    DefenseBalance {
        if (enemyHp < 1 || enemyHp > 1_000_000 || burnSeconds < 1 || burnSeconds > 60 || fire.size() != 4
                || !(enemyGold >= 0 && enemyGold <= 1_000_000)
                || interestSeconds < 1 || interestSeconds > Integer.MAX_VALUE / 60
                || !(enemyHpMultiplier >= 1 && enemyHpMultiplier <= 10)
                || Math.round(enemyHpMultiplier * 1000) / 1000.0 != enemyHpMultiplier
                || water.size() != 4 || electric.size() != 4 || frost.size() != 4
                || floodPercent < 0 || floodPercent > 100 || bouncePercent < 0 || bouncePercent > 100)
            throw new IllegalArgumentException("Invalid defense settings.");
        orbCosts = List.copyOf(orbCosts);
        if (orbCosts.size() != DefenseClass.values().length - 1 || orbCosts.stream().anyMatch(cost -> cost < 0 || cost > 1_000_000))
            throw new IllegalArgumentException("Invalid defense settings.");
        mercenaries = Map.copyOf(mercenaries);
        if (!mercenaries.keySet().equals(DefenseMercenaries.defaults().keySet()))
            throw new IllegalArgumentException("Invalid defense settings.");
        elementals = Map.copyOf(elementals);
        if (elementals.size() != DefenseClass.values().length || elementals.containsKey(Element.NONE)
                || !(armorPercent >= .01 && armorPercent <= 100)
                || Math.round(armorPercent * 100) / 100.0 != armorPercent)
            throw new IllegalArgumentException("Invalid defense settings.");
        dual = copyTiers(dual, Dual.class);
        triple = copyTiers(triple, Triple.class);
        java.util.Objects.requireNonNull(tripleSkills);
        java.util.Objects.requireNonNull(mentorSkills);
        java.util.Objects.requireNonNull(mintPool);
        java.util.Objects.requireNonNull(alchemyGold);
        java.util.Objects.requireNonNull(items);
        java.util.Objects.requireNonNull(engineerSkills);
        java.util.Objects.requireNonNull(talents);
        var slows = new EnumMap<Slowing, List<Integer>>(Slowing.class);
        for (Slowing tower : Slowing.values()) {
            var levels = slowPercent.get(tower);
            if (levels == null || levels.size() != 4 || levels.stream().anyMatch(value -> value < 0 || value > 100))
                throw new IllegalArgumentException("Invalid defense settings.");
            slows.put(tower, List.copyOf(levels));
        }
        slowPercent = Map.copyOf(slows);
        physical = List.copyOf(physical);
        neutral = List.copyOf(neutral);
        synthesizer = List.copyOf(synthesizer);
        if (neutral.size() != 4 || physical.size() != 4 || synthesizer.size() != 4) throw new IllegalArgumentException("Invalid defense settings.");
        if (dual.get(Dual.THERMAL).stream().anyMatch(l -> l.skillDamage > 100)
                || dual.get(Dual.MINT).stream().anyMatch(l -> l.effectRadius < 1))
            throw new IllegalArgumentException("Invalid defense settings.");
        fire = List.copyOf(fire);
        water = List.copyOf(water);
        electric = List.copyOf(electric);
        frost = List.copyOf(frost);
    }

    private static <T extends Enum<T>> Map<T, List<ComboLevel>> copyTiers(Map<T, List<ComboLevel>> source, Class<T> key) {
        var tiers = new EnumMap<T, List<ComboLevel>>(key);
        for (T type : key.getEnumConstants()) {
            var levels = source.get(type);
            if (levels == null || levels.size() != 4) throw new IllegalArgumentException("Invalid defense settings.");
            tiers.put(type, List.copyOf(levels));
        }
        return Map.copyOf(tiers);
    }

    int interestTicks() { return interestSeconds * 60; }

    // Thermal Shock uses skillDamage as a percentage of maximum HP.
    record ComboLevel(int damage, double attacksPerSecond, int range, int cost,
                     int effectRadius, int skillDamage, int burnDamage) {
        ComboLevel {
            validate(damage, range, effectRadius, cost, attacksPerSecond);
            if (skillDamage < 0 || skillDamage > 1_000_000 || burnDamage < 0 || burnDamage > 1_000_000)
                throw new IllegalArgumentException("Invalid defense settings.");
        }
    }

    Tower tier(Tower base, int index) {
        if (base.synthesizer()) return synthesizer.get(index).tower();
        if (base.triple() != null) return tower(base.triple(), index);
        if (base.dual() != null) return tower(base.dual(), index);
        return base.basic() ? tower(base.element(), index) : base;
    }

    Tower tower(Dual type, int index) {
        var tier = dual.get(type).get(index);
        return new Tower(type.name(), type.label, type.damage, tier.cost, tier.range, tier.damage,
                60 / tier.attacksPerSecond, type, null);
    }

    Tower tower(Triple type, int index) {
        var tier = triple.get(type).get(index);
        return new Tower(type.name(), type.label, type.damage, tier.cost, tier.range, tier.damage,
                60 / tier.attacksPerSecond, null, type);
    }

    Tower tower(Element element, int index) {
        return switch (element) {
            case FIRE -> {
                Level level = fire.get(index);
                yield new Tower("FIRE_BASIC", "Fire fly", element, level.cost, level.range, level.damage, 60 / level.attacksPerSecond);
            }
            case WATER -> water.get(index).tower(element, "Water fly");
            case ELECTRIC -> electric.get(index).tower(element, "Electric fly");
            case FROST -> frost.get(index).tower(element, "Cryofly");
            case NEUTRAL -> {
                var tier = neutral.get(index);
                yield new Tower("NEUTRAL_BASIC", "Transmuter", element, tier.cost, tier.range, tier.damage, 60 / tier.attacksPerSecond);
            }
            case PHYSICAL -> {
                var tier = physical.get(index);
                yield new Tower("PHYSICAL_BASIC", "Machine Gun", element, tier.cost, tier.range, tier.damage, 60 / tier.attacksPerSecond);
            }
            case NONE -> throw new IllegalArgumentException("Unknown tower.");
        };
    }

    record SkillLevel(int damage, int range, int effectRadius, int cost, double attacksPerSecond) {
        SkillLevel {
            validate(damage, range, effectRadius, cost, attacksPerSecond);
        }

        Tower tower(Element element, String label) {
            return new Tower(element.name() + "_BASIC", label, element, cost, range, damage, 60 / attacksPerSecond);
        }
    }

    private static void validate(int damage, int range, int radius, int cost, double attacksPerSecond) {
        if (damage < 1 || damage > 1_000_000 || range < 1 || range > 5000 || radius < 0 || radius > 5000
                || cost < 0 || cost > 1_000_000 || !(attacksPerSecond >= .1 && attacksPerSecond <= 5)
                || Math.round(attacksPerSecond * 10) / 10.0 != attacksPerSecond)
            throw new IllegalArgumentException("Invalid defense settings.");
    }

    record Level(int damage, int burnDamage, int range, int burnRadius, int cost, double attacksPerSecond) {
        Level {
            validate(damage, range, burnRadius, cost, attacksPerSecond);
            if (burnDamage < 0 || burnDamage > 1_000_000)
                throw new IllegalArgumentException("Invalid defense settings.");
        }
    }
}
