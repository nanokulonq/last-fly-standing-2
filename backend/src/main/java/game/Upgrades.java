package game;

import java.util.*;

/** Fixed-size attempt progression and server-owned between-wave choices. */
final class Upgrades {
    static final int STACK_LIMIT = 10_000;
    static final double VALUE_LIMIT = 1_000_000_000;
    enum Card {
        HEAVY_CALIBER(null, "Heavy Caliber", "+10% ordinary projectile damage.", "HP"),
        QUICK_FEET(null, "Quick Feet", "+8% fire rate.", "shots/s"),
        LIGHT_WINGS(null, "Light Wings", "+6% movement speed.", "units/s"),
        HARD_TO_KILL(null, "Hard to Kill", "+1 maximum HP.", "HP"),
        SECOND_WIND(null, "Second Wind", "+12% stamina regeneration.", "stamina/s"),
        EFFICIENT_DASH(null, "Efficient Dash", "−8% dash cost.", "stamina"),
        BALLISTICS(null, "Ballistics", "+15% projectile speed.", "units/s"),
        ENERGY_RESERVE(null, "Energy Reserve", "+10% maximum stamina.", "stamina"),
        RED_BULL("ACE", "Red Bull", "+1 maximum Inertia stack.", "stacks"),
        EXTRA_TANK("ACE", "Extra Tank", "Afterburner lasts 1 second longer.", "s"),
        OVERCLOCKED_REACTOR("ACE", "Overclocked Reactor", "−20% Overload cooldown.", "s"),
        BIG_FAMILY("QUEEN", "Big Family", "+1 maximum companion.", "companions"),
        FAST_HATCHING("QUEEN", "Fast Hatching", "Companions hatch 10% sooner.", "s"),
        DENSE_SWARM("QUEEN", "Dense Swarm", "+1 Defensive Swarm charge per companion.", "charges/companion"),
        BITTER_COLD("CRYO", "Bitter Cold", "+1% personal boss damage per Frost stack.", "%/stack"),
        WIDE_MIST("CRYO", "Wide Mist", "+10% Icy Mist radius.", "units"),
        LASTING_FROST("CRYO", "Lasting Frost", "Frost takes 1 second longer to melt each stack.", "s/stack"),
        WIDE_SPARK("VOLT", "Wide Spark", "+10% passive and Blink discharge radius.", "units"),
        LIVE_WIRE("VOLT", "Live Wire", "+20 discharge damage.", "HP"),
        LONG_SHOCK("VOLT", "Long Shock", "+1 second discharge stun.", "s"),
        VITAL_SURGE("SYMBIOTE", "Vital Surge", "+20 percentage points to maximum Life Force weapon bonus.", "%"),
        DEEP_MARK("SYMBIOTE", "Deep Mark", "+10 percentage points to Symbiosis Mark damage amplification.", "%"),
        FALLEN_ALLIES("SYMBIOTE", "Fallen Allies", "Each currently fallen ally adds 0.5% of the hit boss's maximum HP to each ordinary projectile hit.", "% boss HP/ally");
        final String owner, title, description, unit;
        Card(String owner, String title, String description, String unit) {
            this.owner = owner; this.title = title; this.description = description; this.unit = unit;
        }
        String rarity() { return owner == null ? "COMMON" : "RARE"; }
    }
    static final class Progress {
        final int[] stacks = new int[Card.values().length];
        List<Card> common = List.of(), rare = List.of();
        Card commonPick, rarePick;
        int count(Card c) { return stacks[c.ordinal()]; }
        double increased(Card c, double base, double amount) { return finite(base * (1 + amount * count(c))); }
        double reduced(Card c, double base, double factor) { return Math.max(1.0 / 60, base * Math.pow(factor, count(c))); }
        void clearOffers() { common = rare = List.of(); commonPick = rarePick = null; }
        void reset() { Arrays.fill(stacks, 0); clearOffers(); }
        boolean done() { return (common.isEmpty() || commonPick != null) && (rare.isEmpty() || rarePick != null); }
    }
    private final Random random = new Random();
    boolean active;
    int revision;
    static double finite(double value) { return Math.min(VALUE_LIMIT, Math.max(0, value)); }
    static double maxHp(Engine e, Engine.Player p) { return finite(e.settings.playerHp() + p.upgrades.count(Card.HARD_TO_KILL)); }
    static double stamina(Engine e, Engine.Player p) { return p.upgrades.increased(Card.ENERGY_RESERVE, e.settings.playerStamina(), .1); }
    static int broodTicks(Engine e, Engine.Player p) {
        return Math.max(1, (int)Math.round(p.upgrades.reduced(Card.FAST_HATCHING, e.settings.classes().queenSpawnInterval(), .9) * 60));
    }
    static int broodCap(Engine e, Engine.Player p) { return e.settings.classes().queenMaxBrood() + p.upgrades.count(Card.BIG_FAMILY); }
    static int inertiaCap(Engine e, Engine.Player p) { return e.settings.classes().aceMaxStacks() + p.upgrades.count(Card.RED_BULL); }
    static double mistRadius(Engine.Player p) { return p.upgrades.increased(Card.WIDE_MIST, Cryo.MIST_RADIUS, .1); }
    static double dischargeRadius(Engine e, Engine.Player p) { return p.upgrades.increased(Card.WIDE_SPARK, e.settings.classes().voltDischargeRadius(), .1); }
    static double dischargeDamage(Engine e, Engine.Player p) { return e.settings.classes().voltDischargeDamage() + 20 * p.upgrades.count(Card.LIVE_WIRE); }
    static double dischargeStun(Engine e, Engine.Player p) { return e.settings.classes().voltDischargeStunDuration() + p.upgrades.count(Card.LONG_SHOCK); }
    static int frostTicks(Engine.Player p) { return 60 * (1 + p.upgrades.count(Card.LASTING_FROST)); }
    void reset(Engine e) { active = false; revision++; for (Engine.Player p : e.players.values()) p.upgrades.reset(); }
    void open(Engine e) {
        active = true; revision++;
        for (Engine.Player p : e.players.values()) if (p.inRound) {
            Progress u = p.upgrades;
            u.clearOffers(); u.common = offer(p, false);
            if (e.wave % 2 == 0) u.rare = offer(p, true);
        }
    }
    private List<Card> offer(Engine.Player p, boolean rare) {
        List<Card> cards = new ArrayList<>();
        for (Card c : Card.values()) if ((rare ? p.kit.kind.name().equals(c.owner) : c.owner == null) && p.upgrades.count(c) < STACK_LIMIT) cards.add(c);
        Collections.shuffle(cards, random);
        return List.copyOf(cards.subList(0, Math.min(3, cards.size())));
    }
    boolean complete(Engine e) { return e.players.values().stream().filter(p -> p.inRound).allMatch(p -> p.upgrades.done()); }
    void choose(Engine e, int id, int epoch, int wave, String name) {
        Engine.Player p = e.players.get(id);
        if (e.state != Engine.State.PLAYING || !active || epoch != e.epoch || wave != e.wave || p == null || !p.inRound)
            throw new IllegalArgumentException("No upgrade choice is available.");
        Card card;
        try { card = Card.valueOf(name); } catch (IllegalArgumentException | NullPointerException ex) { throw new IllegalArgumentException("Unknown upgrade."); }
        Progress u = p.upgrades; boolean common = card.owner == null;
        if (!(common ? u.common : u.rare).contains(card) || (common ? u.commonPick : u.rarePick) != null)
            throw new IllegalArgumentException("Choose one offered card per category.");
        u.stacks[card.ordinal()]++;
        if (common) u.commonPick = card; else u.rarePick = card;
        revision++;
    }
    void close(Engine e) { active = false; revision++; for (Engine.Player p : e.players.values()) p.upgrades.clearOffers(); }
    Object snapshot(Engine e, Engine.Player p) {
        Map<String, Object> result = new LinkedHashMap<>(); Map<String, Integer> stacks = new LinkedHashMap<>();
        for (Card c : Card.values()) if (p.upgrades.count(c) > 0) stacks.put(c.name(), p.upgrades.count(c));
        result.put("stacks", stacks);
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("playerHp", maxHp(e, p)); stats.put("playerStamina", stamina(e, p));
        stats.put("playerSpeed", value(e, p, Card.LIGHT_WINGS)); stats.put("playerRate", value(e, p, Card.QUICK_FEET));
        stats.put("playerDamage", p.upgrades.increased(Card.HEAVY_CALIBER, e.settings.playerDamage(), .1));
        stats.put("playerStaminaRegen", value(e, p, Card.SECOND_WIND)); stats.put("playerDashCost", value(e, p, Card.EFFICIENT_DASH));
        stats.put("playerBulletSpeed", value(e, p, Card.BALLISTICS));
        Map<String, Object> classes = new LinkedHashMap<>();
        ClassSettings balance = e.settings.classes();
        classes.put("aceMaxStacks", inertiaCap(e, p)); classes.put("aceECooldown", value(e, p, Card.OVERCLOCKED_REACTOR));
        classes.put("queenMaxBrood", broodCap(e, p)); classes.put("queenSpawnInterval", broodTicks(e, p) / 60.0);
        classes.put("queenShieldCharges", value(e, p, Card.DENSE_SWARM));
        classes.put("voltDischargeRadius", dischargeRadius(e, p)); classes.put("voltDischargeDamage", dischargeDamage(e, p));
        classes.put("voltDischargeStunDuration", dischargeStun(e, p));
        classes.put("symbioteMaxDamageBonusPercent", balance.symbioteMaxDamageBonusPercent() + 20 * p.upgrades.count(Card.VITAL_SURGE));
        classes.put("symbioteQDamageBonusPercent", balance.symbioteQDamageBonusPercent() + 10 * p.upgrades.count(Card.DEEP_MARK));
        result.put("stats", stats); result.put("classes", classes);
        result.put("afterburnSeconds", value(e, p, Card.EXTRA_TANK)); result.put("mistRadius", mistRadius(p));
        result.put("frostSeconds", frostTicks(p) / 60.0); result.put("frostDamagePercent", value(e, p, Card.BITTER_COLD));
        result.put("fallenDamagePercent", value(e, p, Card.FALLEN_ALLIES));
        result.put("common", cards(e, p, p.upgrades.common)); result.put("rare", cards(e, p, p.upgrades.rare));
        result.put("commonPick", p.upgrades.commonPick == null ? "" : p.upgrades.commonPick.name());
        result.put("rarePick", p.upgrades.rarePick == null ? "" : p.upgrades.rarePick.name());
        result.put("ready", !p.inRound || p.upgrades.done()); return result;
    }
    private List<Object> cards(Engine e, Engine.Player p, List<Card> cards) {
        List<Object> result = new ArrayList<>();
        for (Card c : cards) {
            double current = value(e, p, c), next = value(e, p, c, p.upgrades.count(c) + 1);
            result.add(Map.of("id", c.name(), "title", c.title, "description", c.description, "unit", c.unit,
                    "current", current, "next", next, "stacks", p.upgrades.count(c), "rarity", c.rarity()));
        }
        return result;
    }
    private double value(Engine e, Engine.Player p, Card c) {
        return value(e, p, c, p.upgrades.count(c));
    }
    private double value(Engine e, Engine.Player p, Card c, int count) {
        ClassSettings s = e.settings.classes();
        return switch (c) {
            case HEAVY_CALIBER -> finite(e.settings.playerDamage() * s.damage(p.kit.kind) * (1 + .1 * count));
            case QUICK_FEET -> Math.min(100, finite(e.settings.playerRate() * (1 + .08 * count)));
            case LIGHT_WINGS -> finite(e.settings.playerSpeed() * (1 + .06 * count));
            case HARD_TO_KILL -> finite(e.settings.playerHp() + count);
            case SECOND_WIND -> finite(e.settings.playerStaminaRegen() * (1 + .12 * count));
            case EFFICIENT_DASH -> Math.max(1.0 / 60, e.settings.playerDashCost() * Math.pow(.92, count));
            case BALLISTICS -> finite(e.settings.playerBulletSpeed() * (1 + .15 * count));
            case ENERGY_RESERVE -> finite(e.settings.playerStamina() * (1 + .1 * count));
            case RED_BULL -> s.aceMaxStacks() + count;
            case EXTRA_TANK -> 4 + count;
            case OVERCLOCKED_REACTOR -> Math.max(1, Math.round(Math.max(1.0 / 60, s.aceECooldown() * Math.pow(.8, count)) * 60)) / 60.0;
            case BIG_FAMILY -> s.queenMaxBrood() + count;
            case FAST_HATCHING -> Math.max(1, Math.round(s.queenSpawnInterval() * Math.pow(.9, count) * 60)) / 60.0;
            case DENSE_SWARM -> s.queenShieldCharges() + count;
            case BITTER_COLD -> count;
            case WIDE_MIST -> finite(Cryo.MIST_RADIUS * (1 + .1 * count));
            case LASTING_FROST -> 1 + count;
            case WIDE_SPARK -> finite(s.voltDischargeRadius() * (1 + .1 * count));
            case LIVE_WIRE -> s.voltDischargeDamage() + 20 * count;
            case LONG_SHOCK -> s.voltDischargeStunDuration() + count;
            case VITAL_SURGE -> s.symbioteMaxDamageBonusPercent() + 20 * count;
            case DEEP_MARK -> s.symbioteQDamageBonusPercent() + 10 * count;
            case FALLEN_ALLIES -> .5 * count;
        };
    }
}
