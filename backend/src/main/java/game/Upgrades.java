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
        JET_WINGS(null, "Jet Wings", "+8% dash speed; dash duration and immunity stay unchanged.", "units/s"),
        GOOD_ABSORPTION(null, "Good Absorption", "+15% healing received from hearts and abilities; excludes revival and Rewind.", "%"),
        GRIPPING_FEET(null, "Gripping Feet", "+15% pickup collection radius.", "units"),
        COASTING("ACE", "Coasting", "Inertia lasts 0.3 seconds longer without a refresh.", "s"),
        IMPACT_INERTIA("ACE", "Impact Inertia", "+0.5 percentage points of damage per Inertia stack.", "%/stack"),
        AFTERBURN_THRUST("ACE", "Afterburn Thrust", "+10 percentage points to Afterburner movement speed bonus.", "%"),
        RED_ZONE("ACE", "Red Zone", "+1 second to Overload's hit-extension limit; initial duration stays 4 seconds.", "s"),
        SELECT_BROOD("QUEEN", "Select Brood", "+12% companion damage; does not increase the owner's shot damage.", "×"),
        DENSE_MIST("CRYO", "Dense Mist", "Icy Mist lasts 1 second longer.", "s"),
        COLD_FRONT("CRYO", "Cold Front", "−10% Icy Mist cooldown.", "s"),
        DEEP_CHILL("CRYO", "Deep Chill", "+0.1 percentage points of boss maximum HP damage per Frost stack consumed by Deep Freeze.", "% boss HP/stack"),
        PERMAFROST("CRYO", "Permafrost", "Deep Freeze slow or full freeze lasts 0.5 seconds longer.", "s"),
        HIGH_VOLTAGE("VOLT", "High Voltage", "+0.15 to the full-charge weapon damage multiplier.", "×"),
        IMPULSE_ACCELERATOR("VOLT", "Impulse Accelerator", "+10% full-charge fire rate; capped at 100 shots/s.", "shots/s"),
        STABLE_OVERLOAD("VOLT", "Stable Overload", "Overvoltage lasts 1 second longer.", "s"),
        SHORT_CIRCUIT("VOLT", "Short Circuit", "−10% Blink cooldown, both normally and during Overvoltage.", "s"),
        LONG_CONTACT("SYMBIOTE", "Long Contact", "Symbiosis Mark lasts 1 second longer.", "s"),
        STRONG_LINK("SYMBIOTE", "Strong Link", "Common Cause lasts 1.5 seconds longer.", "s"),
        SHARED_BLOOD("SYMBIOTE", "Shared Blood", "+2 percentage points to Common Cause healing from boss damage.", "%"),
        GENEROUS_DONOR("SYMBIOTE", "Generous Donor", "+15% heart healing given to allies; excludes the collector's own healing.", "HP/ally"),
        RED_BULL("ACE", "Red Bull", "+1 maximum Inertia stack.", "stacks"),
        EXTRA_TANK("ACE", "Extra Tank", "Afterburner lasts 1 second longer.", "s"),
        OVERCLOCKED_REACTOR("ACE", "Overclocked Reactor", "−20% Overload cooldown.", "s"),
        BIG_FAMILY("QUEEN", "Big Family", "+1 maximum companion.", "companions"),
        FAST_HATCHING("QUEEN", "Fast Hatching", "Companions hatch 10% sooner.", "s"),
        BITTER_COLD("CRYO", "Bitter Cold", "+1% personal boss damage per Frost stack.", "%/stack"),
        WIDE_MIST("CRYO", "Wide Mist", "+10% Icy Mist radius.", "units"),
        LASTING_FROST("CRYO", "Lasting Frost", "Frost takes 1 second longer to melt each stack.", "s/stack"),
        WIDE_SPARK("VOLT", "Wide Spark", "+10% passive and Blink discharge radius.", "units"),
        LIVE_WIRE("VOLT", "Live Wire", "+20 discharge damage.", "HP"),
        LONG_SHOCK("VOLT", "Long Shock", "+0.25 seconds of discharge stun. Maximum 2 cards.", "s"),
        VITAL_SURGE("SYMBIOTE", "Vital Surge", "+20 percentage points to maximum Life Force weapon bonus.", "%"),
        DEEP_MARK("SYMBIOTE", "Deep Mark", "+10 percentage points to Symbiosis Mark damage amplification.", "%"),
        FALLEN_ALLIES("SYMBIOTE", "Fallen Allies", "Each currently fallen ally adds 0.5% of the hit boss's maximum HP to each ordinary projectile hit.", "% boss HP/ally"),
        FROST_PULSES(null, "Frequent Frost", "+8% Frost application frequency; does not increase ray DPS.", "pulses/s"),
        WIDE_RAY(null, "Wide Ray", "+10% ray hit width.", "units"),
        GROWING_COLD("CRYO", "Growing Cold", "+5% ray damage per second of contact, up to +25% per card. Resets after 0.5 seconds without contact. Maximum 10 cards.", "%/s"),
        STRONG_PIERCING("CRYO", "Strong Piercing", "+10 percentage points of ray damage to the second target, up to 100%.", "%"),
        REGENERATIVE_TISSUE(null, "Regenerative Tissue", "+20% tendril self-healing per second, before healing received bonuses.", "HP/s"),
        LONG_TENDRIL(null, "Long Tendril", "+10% tendril range.", "units"),
        FAST_METABOLISM("SYMBIOTE", "Fast Metabolism", "Insatiable reaches its maximum bonus 10% sooner.", "s"),
        VIRULENT_SPORES("SYMBIOTE", "Virulent Spores", "+10% spore drain per second, based on the enemy's current HP. Maximum 10 cards.", "% current HP/s"),
        PERSISTENT_COLONY("SYMBIOTE", "Persistent Colony", "Spore infection lasts 1 second longer. Repeat hits refresh the full duration. Maximum 10 cards.", "s"),
        SPRAWLING_COLONY("SYMBIOTE", "Sprawling Colony", "+10% Overgrowth spread radius. Maximum 10 cards.", "units"),
        ARC_WIDTH(null, "Conductive Channel", "+10% lightning hit width; does not increase DPS.", "units"),
        ARC_REACH(null, "Long Arc", "+10% lightning jump radius.", "units"),
        ARC_POWER("VOLT", "Arc Resonance", "+15% lightning damage per second. Maximum 10 cards.", "%"),
        RETURN_POWER("VOLT", "Closed Circuit", "+10 percentage points of return impulse damage, up to 100%.", "%"),
        STATIC_POWER("VOLT", "Static Potential", "+5 dash pulse damage. Maximum 10 cards.", "HP"),
        LEAD_SIGHT(null, "Lead Sight", "+10% Auto Aim acquisition range.", "units"),
        HEATED_BELT("ACE", "Heated Belt", "+0.5 percentage points to tracer chance at full Inertia, up to 5%.", "%"),
        SUSTAINED_BARRAGE("ACE", "Sustained Barrage", "Wide Front marks last 0.3 seconds longer, up to 6.5 seconds.", "s"),
        BALANCED_RIM(null, "Balanced Rim", "+10% of the base disc orbit radius, up to +50%.", "units"),
        HEAVY_RIM("ACE", "Heavy Rim", "+200 percentage points of current shot damage per launched disc contact.", "% shot damage"),
        EXTENDED_CIRCUIT("ACE", "Extended Circuit", "+100 units before discs return, up to 1,500 units.", "units"),
        REINFORCED_TEETH("ACE", "Reinforced Teeth", "+100 percentage points of current shot damage per second per embedded disc.", "% shot damage/s"),
        KEEN_ANTENNAE("QUEEN", "Keen Antennae", "+10% companion shot guidance range. Maximum 4 cards.", "units"),
        WATCH_VOLLEY("QUEEN", "Watch Volley", "+15% automatic companion fire rate. Maximum 3 cards.", "shots/s"),
        TIGHT_FORMATION("QUEEN", "Tight Formation", "+0.5 percentage points of damage reduction per companion. Maximum 3 cards.", "%/companion"),
        LAST_BULWARK("QUEEN", "Last Bulwark", "+0.25 seconds of Last Stand invulnerability. Maximum 4 cards.", "s");
        final String owner, title, description, unit;
        Card(String owner, String title, String description, String unit) {
            this.owner = owner; this.title = title; this.description = description; this.unit = unit;
        }
        String rarity() { return owner == null ? "COMMON" : "RARE"; }
        int limit() { return switch (this) {
            case LONG_SHOCK -> 2;
            case GROWING_COLD, VIRULENT_SPORES, PERSISTENT_COLONY, SPRAWLING_COLONY -> 10;
            case STRONG_PIERCING, RETURN_POWER, SUSTAINED_BARRAGE, BALANCED_RIM, EXTENDED_CIRCUIT -> 5;
            case HEATED_BELT -> 6;
            case ARC_POWER, STATIC_POWER -> 10;
            case KEEN_ANTENNAE, LAST_BULWARK -> 4;
            case WATCH_VOLLEY, TIGHT_FORMATION -> 3;
            default -> STACK_LIMIT;
        }; }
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
    static double cooldown(double base, double factor, int count) { return Math.max(1, Math.round(base * Math.pow(factor, count) * 60)) / 60.0; }
    static int ticks(double seconds) { return Math.max(1, (int)Math.round(seconds * 60)); }
    static double healingMultiplier(Engine e, Engine.Player p) { return value(e, p, Card.GOOD_ABSORPTION) / 100; }
    static double voltChargedRate(Engine e, Engine.Player p) { return p.upgrades.increased(Card.IMPULSE_ACCELERATOR, e.settings.classes().voltChargedFireRate(), .1); }
    static double voltBlinkCooldown(Engine e, Engine.Player p, boolean overvoltage) {
        double base = overvoltage ? Math.min(e.settings.classes().voltQCooldown(), e.settings.classes().voltOvervoltageQCooldown()) : e.settings.classes().voltQCooldown();
        return cooldown(base, .9, p.upgrades.count(Card.SHORT_CIRCUIT));
    }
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
    static double dischargeStun(Engine e, Engine.Player p) { return value(e, p, Card.LONG_SHOCK); }
    static int frostTicks(Engine.Player p) { return 60 * (1 + p.upgrades.count(Card.LASTING_FROST)); }
    static Card cadenceCard(Engine.Player p) { return Cryo.usesBeam(p) ? Card.FROST_PULSES : Card.QUICK_FEET; }
    static double beamWidth(Engine.Player p) { return Cryo.BEAM_WIDTH * (1 + .1 * p.upgrades.count(Card.WIDE_RAY)); }
    static double piercingFraction(Engine.Player p) { return Math.min(1, .5 + .1 * p.upgrades.count(Card.STRONG_PIERCING)); }
    static int growingColdStacks(Engine.Player p) { return Math.min(10, p.upgrades.count(Card.GROWING_COLD)); }
    static double aceGuideRange(int count) { return Projectiles.GUIDE_RANGE * (10 + count) / 10.0; }
    static double aceTracerChancePercent(int count) { return AceTracer.BASE_CHANCE_PERCENT + .5 * Math.min(count, Card.HEATED_BELT.limit()); }
    static int aceFanMarkTicks(int count) { return AceTracer.DURATION + 18 * Math.min(count, Card.SUSTAINED_BARRAGE.limit()); }
    static double queenAutoRateMultiplier(int count) { return 1 + .15 * count; }
    static boolean available(Engine.Player p, Card c) {
        return switch (c) {
            case QUICK_FEET -> !Cryo.usesBeam(p) && !SymbiotePassive.leech(p) && !VoltWeapon.active(p);
            case BALLISTICS -> available(p, Card.QUICK_FEET) && !Ace.usesGuide(p) && !Ace.usesDiscs(p);
            case LEAD_SIGHT -> Ace.usesGuide(p);
            case RED_BULL -> !Ace.usesSingleTracer(p) && !Ace.usesFan(p) && !Ace.launchesDiscs(p);
            case HEATED_BELT -> Ace.usesSingleTracer(p);
            case SUSTAINED_BARRAGE -> Ace.usesFan(p);
            case BALANCED_RIM -> Ace.usesDiscs(p);
            case HEAVY_RIM -> Ace.launchesDiscs(p) && p.equipped == MetaProgress.Node.LAUNCH_CIRCUIT;
            case EXTENDED_CIRCUIT -> Ace.launchesDiscs(p) && p.equipped == MetaProgress.Node.RETURN_TRAJECTORY;
            case REINFORCED_TEETH -> Ace.launchesDiscs(p) && p.equipped == MetaProgress.Node.CIRCULAR_SAW;
            case IMPULSE_ACCELERATOR -> !VoltWeapon.active(p);
            case ARC_WIDTH, ARC_REACH, ARC_POWER -> VoltWeapon.active(p);
            case RETURN_POWER -> VoltWeapon.active(p) && p.equipped == MetaProgress.Node.RETURN_CURRENT;
            case STATIC_POWER -> p.kit.kind == Volt.DEFINITION && (p.equipped == MetaProgress.Node.STATIC_FIELD || p.equipped == MetaProgress.Node.BREAKDOWN);
            case REGENERATIVE_TISSUE, LONG_TENDRIL -> SymbiotePassive.leech(p);
            case FAST_METABOLISM -> p.kit.kind == Symbiote.DEFINITION && p.equipped == MetaProgress.Node.INSATIABLE;
            case VIRULENT_SPORES, PERSISTENT_COLONY -> p.kit.kind == Symbiote.DEFINITION && SymbiotePassive.colony(p);
            case SPRAWLING_COLONY -> p.kit.kind == Symbiote.DEFINITION && p.equipped == MetaProgress.Node.OVERGROWTH;
            case FROST_PULSES, WIDE_RAY, GROWING_COLD -> Cryo.usesBeam(p);
            case STRONG_PIERCING -> Cryo.usesBeam(p) && p.equipped == MetaProgress.Node.WINTER_BEAM;
            case KEEN_ANTENNAE -> p.kit.kind == Queen.DEFINITION && p.equipped.swarmOffense();
            case WATCH_VOLLEY -> p.kit.kind == Queen.DEFINITION && p.equipped == MetaProgress.Node.LOCKED_IN;
            case TIGHT_FORMATION -> p.kit.kind == Queen.DEFINITION && p.equipped.swarmDefense();
            case LAST_BULWARK -> p.kit.kind == Queen.DEFINITION && p.equipped == MetaProgress.Node.LAST_STAND;
            default -> true;
        };
    }
    void reset(Engine e) { active = false; revision++; for (Engine.Player p : e.players.values()) p.upgrades.reset(); }
    void open(Engine e) {
        active = true; revision++;
        for (Engine.Player p : e.players.values()) if (p.inRound) {
            Progress u = p.upgrades;
            u.clearOffers(); u.common = offer(e, p, false);
            if (e.wave % 2 == 0) u.rare = offer(e, p, true);
        }
    }
    private List<Card> offer(Engine e, Engine.Player p, boolean rare) {
        List<Card> cards = new ArrayList<>();
        for (Card c : Card.values()) if ((rare ? p.kit.kind.name().equals(c.owner) : c.owner == null) && available(p, c)
                && p.upgrades.count(c) < c.limit() && value(e, p, c) != value(e, p, c, c.limit())) cards.add(c);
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
        stats.put("playerSpeed", value(e, p, Card.LIGHT_WINGS)); stats.put("playerRate", value(e, p, cadenceCard(p)));
        stats.put("playerDamage", p.upgrades.increased(Card.HEAVY_CALIBER, e.settings.playerDamage(), .1));
        stats.put("playerStaminaRegen", value(e, p, Card.SECOND_WIND)); stats.put("playerDashCost", value(e, p, Card.EFFICIENT_DASH));
        stats.put("playerBulletSpeed", value(e, p, Card.BALLISTICS));
        stats.put("playerDashSpeed", value(e, p, Card.JET_WINGS));
        Map<String, Object> classes = new LinkedHashMap<>();
        ClassSettings balance = e.settings.classes();
        classes.put("voltArcDps", VoltWeapon.active(p) ? VoltWeapon.permanentDps(e, p) : e.settings.classes().voltArcDps());
        classes.put("voltStaticDamage", value(e, p, Card.STATIC_POWER));
        classes.put("cryoBeamDps", Cryo.permanentBeamDps(e, p));
        classes.put("symbioteLeechDps", SymbiotePassive.permanentDps(e, p));
        classes.put("symbioteLeechHealing", value(e, p, Card.REGENERATIVE_TISSUE));
        classes.put("symbioteLeechRange", value(e, p, Card.LONG_TENDRIL));
        classes.put("symbioteInsatiableSeconds", value(e, p, Card.FAST_METABOLISM));
        classes.put("aceMaxStacks", inertiaCap(e, p)); classes.put("aceECooldown", value(e, p, Card.OVERCLOCKED_REACTOR));
        classes.put("queenMaxBrood", broodCap(e, p)); classes.put("queenSpawnInterval", broodTicks(e, p) / 60.0);
        classes.put("voltDischargeRadius", dischargeRadius(e, p)); classes.put("voltDischargeDamage", dischargeDamage(e, p));
        classes.put("voltDischargeStunDuration", dischargeStun(e, p));
        classes.put("symbioteMaxDamageBonusPercent", balance.symbioteMaxDamageBonusPercent() + 20 * p.upgrades.count(Card.VITAL_SURGE));
        classes.put("symbioteQDamageBonusPercent", balance.symbioteQDamageBonusPercent() + 10 * p.upgrades.count(Card.DEEP_MARK));
        classes.put("aceStackDamagePercent", value(e, p, Card.IMPACT_INERTIA));
        classes.put("queenCompanionDamageMultiplier", value(e, p, Card.SELECT_BROOD));
        classes.put("cryoQCooldown", value(e, p, Card.COLD_FRONT));
        classes.put("cryoFreezeDamagePercent", value(e, p, Card.DEEP_CHILL));
        classes.put("voltChargedDamageMultiplier", value(e, p, Card.HIGH_VOLTAGE));
        classes.put("voltChargedFireRate", voltChargedRate(e, p));
        classes.put("voltEDuration", value(e, p, Card.STABLE_OVERLOAD));
        classes.put("voltQCooldown", voltBlinkCooldown(e, p, false));
        classes.put("voltOvervoltageQCooldown", voltBlinkCooldown(e, p, true));
        classes.put("symbioteQDuration", value(e, p, Card.LONG_CONTACT));
        classes.put("symbioteEDuration", value(e, p, Card.STRONG_LINK));
        classes.put("symbioteLifestealPercent", value(e, p, Card.SHARED_BLOOD));
        classes.put("symbioteAllyHeartHeal", value(e, p, Card.GENEROUS_DONOR));
        result.put("inertiaSeconds", value(e, p, Card.COASTING));
        result.put("afterburnSpeedPercent", value(e, p, Card.AFTERBURN_THRUST));
        result.put("overloadMaxSeconds", value(e, p, Card.RED_ZONE));
        result.put("mistSeconds", value(e, p, Card.DENSE_MIST));
        result.put("freezeSeconds", value(e, p, Card.PERMAFROST));
        result.put("healingReceivedPercent", value(e, p, Card.GOOD_ABSORPTION));
        result.put("pickupRadius", value(e, p, Card.GRIPPING_FEET));
        result.put("stats", stats); result.put("classes", classes);
        result.put("afterburnSeconds", value(e, p, Card.EXTRA_TANK)); result.put("mistRadius", mistRadius(p));
        result.put("frostSeconds", frostTicks(p) / 60.0); result.put("frostDamagePercent", value(e, p, Card.BITTER_COLD));
        result.put("fallenDamagePercent", value(e, p, Card.FALLEN_ALLIES));
        result.put("beamWidth", beamWidth(p));
        result.put("arcWidth", value(e, p, Card.ARC_WIDTH));
        result.put("arcReach", value(e, p, Card.ARC_REACH));
        result.put("returnPercent", value(e, p, Card.RETURN_POWER));
        result.put("sporeDamagePercent", value(e, p, Card.VIRULENT_SPORES));
        result.put("sporeSeconds", value(e, p, Card.PERSISTENT_COLONY));
        result.put("sporeRadius", value(e, p, Card.SPRAWLING_COLONY));
        if (Ace.usesGuide(p)) result.put("aceGuideRange", value(e, p, Card.LEAD_SIGHT));
        if (Ace.usesSingleTracer(p) || Ace.usesFan(p)) result.put("aceTracerChancePercent", value(e, p, Card.HEATED_BELT));
        if (Ace.usesFan(p)) result.put("aceFanMarkSeconds", value(e, p, Card.SUSTAINED_BARRAGE));
        if (Ace.usesDiscs(p)) result.put("aceDiscOrbitRadius", value(e, p, Card.BALANCED_RIM));
        if (Ace.launchesDiscs(p)) result.put("aceDiscLaunchDamagePercent", value(e, p, Card.HEAVY_RIM));
        if (available(p, Card.EXTENDED_CIRCUIT)) result.put("aceDiscReturnRange", value(e, p, Card.EXTENDED_CIRCUIT));
        if (available(p, Card.REINFORCED_TEETH)) result.put("aceDiscSawDamagePercent", value(e, p, Card.REINFORCED_TEETH));
        if (available(p, Card.KEEN_ANTENNAE)) result.put("queenGuideRange", value(e, p, Card.KEEN_ANTENNAE));
        if (available(p, Card.WATCH_VOLLEY)) result.put("queenAutoRate", value(e, p, Card.WATCH_VOLLEY));
        if (available(p, Card.TIGHT_FORMATION)) result.put("queenArmorPercent", value(e, p, Card.TIGHT_FORMATION));
        if (available(p, Card.LAST_BULWARK)) result.put("queenLastStandSeconds", value(e, p, Card.LAST_BULWARK));
        result.put("common", cards(e, p, p.upgrades.common)); result.put("rare", cards(e, p, p.upgrades.rare));
        result.put("commonPick", p.upgrades.commonPick == null ? "" : p.upgrades.commonPick.name());
        result.put("rarePick", p.upgrades.rarePick == null ? "" : p.upgrades.rarePick.name());
        result.put("ready", !p.inRound || p.upgrades.done()); return result;
    }
    private List<Object> cards(Engine e, Engine.Player p, List<Card> cards) {
        List<Object> result = new ArrayList<>();
        for (Card c : cards) {
            double current = value(e, p, c), next = value(e, p, c, Math.min(c.limit(), p.upgrades.count(c) + 1));
            boolean arcDamage = c == Card.HEAVY_CALIBER && VoltWeapon.active(p);
            boolean beamDamage = c == Card.HEAVY_CALIBER && Cryo.usesBeam(p);
            boolean leechDamage = c == Card.HEAVY_CALIBER && SymbiotePassive.leech(p);
            boolean leechFallen = c == Card.FALLEN_ALLIES && SymbiotePassive.leech(p);
            Map<String, Object> card = new LinkedHashMap<>(Map.of("id", c.name(), "title", c.title, "description", arcDamage ? "+10% lightning damage per second." : beamDamage ? "+10% ray damage per second." : leechDamage ? "+10% tendril damage per second." : leechFallen ? "+15% tendril damage per currently fallen ally; excludes self, spectators and departed players." : c.description, "unit", arcDamage || beamDamage || leechDamage ? "HP/s" : leechFallen ? "%/ally" : c.unit,
                    "current", current, "next", next, "stacks", p.upgrades.count(c), "rarity", c.rarity()));
            if (c == Card.GROWING_COLD) card.put("secondary", Map.of("current", current * 5, "next", next * 5, "unit", "% maximum bonus"));
            result.add(card);
        }
        return result;
    }
    static double value(Engine e, Engine.Player p, Card c) {
        return value(e, p, c, p.upgrades.count(c));
    }
    private static double value(Engine e, Engine.Player p, Card c, int count) {
        ClassSettings s = e.settings.classes();
        return switch (c) {
            case HEAVY_CALIBER -> finite((VoltWeapon.active(p) ? s.voltArcDps() * (1 + .15 * Math.min(10, p.upgrades.count(Card.ARC_POWER))) : Cryo.usesBeam(p) ? s.cryoBeamDps() : SymbiotePassive.leech(p) ? s.symbioteLeechDps() : e.settings.playerDamage() * s.damage(p.kit.kind)) * (1 + .1 * count));
            case QUICK_FEET, FROST_PULSES -> Math.min(100, finite(e.settings.playerRate() * (1 + .08 * count)));
            case ARC_WIDTH -> 6 * (1 + .1 * count);
            case ARC_REACH -> 500 * (1 + .1 * count);
            case ARC_POWER -> 15 * Math.min(10, count);
            case LEAD_SIGHT -> aceGuideRange(count);
            case HEATED_BELT -> aceTracerChancePercent(Ace.usesSingleTracer(p) ? count : 0);
            case SUSTAINED_BARRAGE -> aceFanMarkTicks(count) / 60.0;
            case BALANCED_RIM -> s.aceDiscRadius() * (10 + Math.min(count, c.limit())) / 10;
            case HEAVY_RIM -> AceDiscs.LAUNCH_DAMAGE_PERCENT + 200.0 * count;
            case EXTENDED_CIRCUIT -> AceDiscs.RETURN_RANGE + 100.0 * Math.min(count, c.limit());
            case REINFORCED_TEETH -> AceDiscs.SAW_DAMAGE_PERCENT + 100.0 * count;
            case RETURN_POWER -> Math.min(100, 50 + 10 * count);
            case STATIC_POWER -> finite(s.voltStaticDamage() + 5 * Math.min(10, count) + 20 * p.upgrades.count(Card.LIVE_WIRE));
            case WIDE_RAY -> Cryo.BEAM_WIDTH * (1 + .1 * count);
            case GROWING_COLD -> 5 * Math.min(10, count);
            case STRONG_PIERCING -> Math.min(100, 50 + 10 * count);
            case LIGHT_WINGS -> finite(e.settings.playerSpeed() * (1 + .06 * count));
            case HARD_TO_KILL -> finite(e.settings.playerHp() + count);
            case SECOND_WIND -> finite(e.settings.playerStaminaRegen() * (1 + .12 * count));
            case EFFICIENT_DASH -> Math.max(1.0 / 60, e.settings.playerDashCost() * Math.pow(.92, count));
            case BALLISTICS -> finite(e.settings.playerBulletSpeed() * (1 + .15 * count));
            case ENERGY_RESERVE -> finite(e.settings.playerStamina() * (1 + .1 * count));
            case JET_WINGS -> finite(e.settings.playerDashSpeed() * (1 + .08 * count));
            case GOOD_ABSORPTION -> 100 + 15 * count;
            case GRIPPING_FEET -> finite(Pickups.COLLECTION_RADIUS * (1 + .15 * count));
            case COASTING -> 1.5 + .3 * count;
            case IMPACT_INERTIA -> s.aceStackDamagePercent() + .5 * count;
            case AFTERBURN_THRUST -> 60 + 10 * count;
            case RED_ZONE -> 8 + count;
            case SELECT_BROOD -> finite(s.queenCompanionDamageMultiplier() * (1 + .12 * count));
            case DENSE_MIST -> 6 + count;
            case COLD_FRONT -> cooldown(s.cryoQCooldown(), .9, count);
            case DEEP_CHILL -> s.cryoFreezeDamagePercent() + .1 * count;
            case PERMAFROST -> 5 + .5 * count;
            case HIGH_VOLTAGE -> s.voltChargedDamageMultiplier() + .15 * count;
            case IMPULSE_ACCELERATOR -> Math.min(100, p.upgrades.increased(Card.QUICK_FEET, e.settings.playerRate(), .08)
                    * finite(s.voltChargedFireRate() * (1 + .1 * count)));
            case STABLE_OVERLOAD -> s.voltEDuration() + count;
            case SHORT_CIRCUIT -> cooldown(s.voltQCooldown(), .9, count);
            case LONG_CONTACT -> s.symbioteQDuration() + count;
            case STRONG_LINK -> s.symbioteEDuration() + 1.5 * count;
            case SHARED_BLOOD -> s.symbioteLifestealPercent() + 2 * count;
            case GENEROUS_DONOR -> finite(s.symbioteAllyHeartHeal() * (1 + .15 * count));
            case RED_BULL -> s.aceMaxStacks() + count;
            case EXTRA_TANK -> 4 + count;
            case OVERCLOCKED_REACTOR -> Math.max(1, Math.round(Math.max(1.0 / 60, s.aceECooldown() * Math.pow(.8, count)) * 60)) / 60.0;
            case BIG_FAMILY -> s.queenMaxBrood() + count;
            case FAST_HATCHING -> Math.max(1, Math.round(s.queenSpawnInterval() * Math.pow(.9, count) * 60)) / 60.0;
            case KEEN_ANTENNAE -> Projectiles.GUIDE_RANGE * (10 + count) / 10;
            case WATCH_VOLLEY -> Classes.rate(e, p, queenAutoRateMultiplier(count));
            case TIGHT_FORMATION -> 10 + .5 * count;
            case LAST_BULWARK -> 1 + .25 * count;
            case BITTER_COLD -> count;
            case WIDE_MIST -> finite(Cryo.MIST_RADIUS * (1 + .1 * count));
            case LASTING_FROST -> 1 + count;
            case WIDE_SPARK -> finite(s.voltDischargeRadius() * (1 + .1 * count));
            case LIVE_WIRE -> s.voltDischargeDamage() + 20 * count;
            case LONG_SHOCK -> s.voltDischargeStunDuration() + .25 * Math.min(count, c.limit());
            case VITAL_SURGE -> s.symbioteMaxDamageBonusPercent() + 20 * count;
            case DEEP_MARK -> s.symbioteQDamageBonusPercent() + 10 * count;
            case FALLEN_ALLIES -> (SymbiotePassive.leech(p) ? 15 : .5) * count;
            case REGENERATIVE_TISSUE -> finite(s.symbioteLeechHealing() * (1 + .2 * count));
            case LONG_TENDRIL -> finite(s.symbioteLeechRange() * (1 + .1 * count));
            case FAST_METABOLISM -> cooldown(s.symbioteInsatiableSeconds(), .9, count);
            case VIRULENT_SPORES -> SymbiotePassive.SPORE_FRACTION * 100 * (1 + .1 * Math.min(10, count));
            case PERSISTENT_COLONY -> SymbiotePassive.SPORE_TICKS / 60.0 + Math.min(10, count);
            case SPRAWLING_COLONY -> SymbiotePassive.SPREAD_RADIUS * (1 + .1 * Math.min(10, count));
        };
    }
}
