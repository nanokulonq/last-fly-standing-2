package game;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.*;
import java.util.function.Consumer;
import java.util.random.RandomGenerator;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static game.DefenseTalents.Branch.*;
import static game.DefenseTalents.boost;
import static game.DefenseTalents.reduce;
import static game.DefenseTalents.Path.*;
import static game.DefenseMercenaries.Kind.*;
import static game.DefenseMutation.*;
import static game.DefenseItems.*;
import static game.DefenseItems.Reward.*;

/** A room's simulation, owned exclusively by the fixed-step game loop. */
final class TowerDefense {
    static final class Member {
        final int id;
        final long userId;
        String name;
        boolean online = true;
        int team = -1, gold, waveStartGold, sequence, charges, orbPurchases;
        double damageDealt, goldEarned;
        int catches, fishingChances, survivedWaves;
        DefenseFishing.Attempt fishing;
        boolean doubleCatch;
        Inventory items = new Inventory();
        DefenseTalents talents = new DefenseTalents(DefenseTalentSettings.DEFAULT);
        int maxTowers, interestStart;
        DefenseItems.Settings settings = DefenseItems.Settings.DEFAULT;
        final EnumSet<Element> unlocked = EnumSet.noneOf(Element.class);
        final EnumSet<Element> summoned = EnumSet.noneOf(Element.class);
        private double fractionalGold;
        DefenseClass flyClass = DefenseClass.VOLT;
        double x, y, targetX, targetY;

        Member(int id, String name, long userId) { this.id = id; this.name = name; this.userId = userId; }

        int interestPercent() {
            if (items.equipped(DEPOSITS)) return 0;
            return (talents.path == BANKER ? talents.s.rate() : INTEREST_PERCENT) * (items.equipped(COIN) ? settings.coinMultiplier() : 1);
        }

        double interest() {
            double balance = gold + fractionalGold;
            double weightedGold = Math.min(balance, FULL_RATE_LIMIT)
                    + Math.max(0, Math.min(balance, HALF_RATE_LIMIT) - FULL_RATE_LIMIT) * .5
                    + Math.max(0, balance - HALF_RATE_LIMIT) * .2;
            boolean bonus = talents.has(BANKER) && talents.payments + 1 == talents.s.paymentStep();
            return weightedGold * interestPercent() / 100 * (bonus ? talents.s.paymentFactor() : 1);
        }

        int interval(int base) {
            double seconds = items.equipped(MEDAL) ? Math.min(settings.medalCap(), maxTowers * settings.medalSeconds()) : 0;
            return Math.max(60, (int) Math.round((base - Math.round(seconds * 60)) * (talents.path == BANKER ? reduce(talents.s.intervalReduction()) : 1)));
        }

        double discount(boolean sale) {
            int personal = items.equipped(DEPOSITS) ? settings.discount() : 0;
            return sale ? 20 + personal * 8 / 10.0 : personal;
        }

        int price(Tower tower, int level, Lane lane) {
            return talents.price(tower, level, discount(lane.has(SALE)));
        }

        void earn(double amount) {
            goldEarned += amount;
            credit(amount);
        }

        private void credit(double amount) {
            // Carry sub-gold rewards across kills and waves, tolerating roundoff at integer boundaries.
            fractionalGold += amount;
            int whole = (int) (fractionalGold + 1e-9);
            fractionalGold -= whole;
            gold = (int) Math.min(Integer.MAX_VALUE, (long) gold + whole);
        }
    }

    record Weakness(int stacks, double factor, int until) {
        static final int RADIUS = 500, DURATION = 5 * 60;
    }

    /** NEAREST picks the closest enemy every shot. FIRST keeps its last target until it leaves range. */
    enum Targeting { NEAREST, FIRST }

    static final class Turret {
        Tower type;
        Weakness weakness;
        Targeting targeting = Targeting.NEAREST;
        // Identity survives slot compaction. A removed or replaced enemy is never found again.
        Creep locked;
        private double powerBeforeHit;
        final int owner;
        int builtAt, phaseUntil, resonance, fireResonance;
        Element phase;
        int invested, disabledUntil, injectionUntil, injection = 1;
        int beamAt, updateAt;
        int charges, empReadyAt;
        Set<Integer> markedBy;
        int metal, pendingPools;
        // The current shot's damage factor. Stays 1 without Boolean logic.
        int logicUntil, logic = 1, movedAt;
        double metalValue;
        int streamStart, streamTick = -1, coolUntil;
        double direction = -Math.PI / 2, streamDirection;
        Creep beerTarget;
        boolean missedStream;
        double readyAt;
        int readyTick = -1;
        final BitSet fireHits = new BitSet();
        boolean hot;
        int level = 1;
        final DefenseTalents talents;
        Turret(Tower type, int owner) { this(type, owner, new DefenseTalents(DefenseTalentSettings.DEFAULT)); }

        Turret(Tower type, int owner, DefenseTalents talents) {
            this.type = type;
            this.owner = owner;
            this.talents = talents;
            invested = type.cost();
        }
        double talentPower = 1, capital = 1;
        double refund(Lane lane) { return lane.has(BLACK_FRIDAY) ? invested : invested * (talents.branch == ECONOMY ? talents.s.refund() / 100.0 : .8); }
        int range() { return talents.range(type); }
        boolean legendary() { return talents.legendary == this; }

        double direct(DefenseBalance balance) {
            if (!legendary() || type.element() == Element.NEUTRAL) return type.damage();
            var s = talents.s;
            double multiplier = switch (type.element()) {
                case FIRE -> s.firePower();
                case WATER -> s.waterPower();
                case ELECTRIC -> s.electricPower();
                case FROST -> s.frostPower();
                case PHYSICAL -> s.gunPower();
                default -> 1;
            };
            return balance.tier(type, 3).damage() * multiplier;
        }

        void disable(int tick, int duration) {
            double recovery = talents.branch == ENGINEERING ? boost(talents.s.recovery()) : 1;
            double factor = talents.favorites.contains(this) ? reduce(talents.s.disableReduction()) : 1;
            disabledUntil = Math.max(disabledUntil, tick + (int) Math.ceil(duration * factor / recovery));
        }
        boolean manualAim() { return type.dual() == Dual.RAILGUN || type.dual() == Dual.HYDROCANNON; }

        void reload(int tick) {
            // Carry the fractional deadline across continuous shots, never bank missed shots while idle.
            readyAt = (readyTick == tick ? readyAt : tick) + type.reloadTicks();
        }

        double power() { return weakness == null ? 1 : weakness.factor(); }

        double damagePower() {
            int bonus = type.dual() == Dual.THERMAL && hot ? fireResonance : resonance;
            return injection * logic * power() * (1 + bonus / 100.0) * talentPower * capital;
        }

        void weaken(int tick) {
            // Multiple deaths on this tick must not change the reload time already elapsed.
            if (weakness == null || weakness.until() != tick + Weakness.DURATION) powerBeforeHit = power();
            if (weakness != null && weakness.until() <= tick) weakness = null;
            int stacks = weakness == null ? 1 : weakness.stacks() + 1;
            weakness = new Weakness(stacks, Math.max(Double.MIN_NORMAL, power() * .8), tick + Weakness.DURATION);
        }

        double reloadPower(int tick) {
            return weakness != null && weakness.until() == tick + Weakness.DURATION ? powerBeforeHit : power();
        }
    }

    // Sample after combat. The slot being read during combat still holds exactly five seconds ago.
    private static final class History {
        static final int WINDOW = 5 * 60, COOLDOWN = 20 * 60;
        final double[] health = new double[WINDOW];
        final double[] travel = new double[WINDOW];
        int readyAt;
        Rewind rewind;

        History(int tick) { readyAt = tick + COOLDOWN; }

        void remember(Creep c, int tick) {
            health[tick % WINDOW] = c.hp;
            travel[tick % WINDOW] = c.travelTenths;
        }

        void rewindIfReady(Creep c, int tick) {
            if (tick < readyAt || c.hp > c.maxHp() * .1) return;
            int sample = tick % WINDOW;
            if (health[sample] <= c.hp) return;
            rewind = new Rewind(tick, c.x, c.y);
            readyAt = tick + COOLDOWN;
            c.hp = health[sample];
            c.travelTenths = travel[sample];
            c.segment = 0;
            c.locate(tick);
        }
    }

    record Summon(int owner, Element element, double maxHp) {}

    static class Adaptation {
        private final int[] resistance = new int[Element.values().length];
        private final int[] until = new int[resistance.length];
        private Element last;
        private int streak;

        double adapt(Element element, double damage, int tick, int hits, int gain, int cap, int seconds) {
            if (element != last) streak = 0;
            last = element;
            if (!Element.STRONG_AGAINST.containsKey(element)) return damage;
            int i = element.ordinal();
            if (tick >= until[i] && resistance[i] > 0) {
                resistance[i] = 0;
                streak = 0;
            }
            // The threshold hit uses the previous resistance. Refresh even at the cap.
            double taken = damage * (100 - resistance[i]) / 100;
            if (++streak == hits) {
                resistance[i] = Math.min(cap, resistance[i] + gain);
                streak = 0;
            }
            until[i] = tick + seconds * 60;
            return taken;
        }

        Map<Element, Integer> activeResistance(int tick) {
            var active = new EnumMap<Element, Integer>(Element.class);
            for (Element element : Element.STRONG_AGAINST.keySet()) {
                int i = element.ordinal();
                if (tick < until[i] && resistance[i] > 0) active.put(element, resistance[i]);
            }
            return active;
        }
    }

    private static final class GreedyMentor extends Adaptation {
        private int pulseReadyAt;
        private Rewind jump;
    }

    enum VadimUnit { DRONE, EGG, MINI }

    static final class Creep {
        private static final int SHIELD_DURATION = 3 * 60, SHIELD_COOLDOWN = 10 * 60;
        private static final int DASH_TICKS = 18;
        private int dashUntil; // Zero before the first trigger, -1 if interrupted or already spent on the original.
        private int shieldReadyAt, shieldUntil;
        DefenseMercenaries.Unit merc;
        Creep protectedBy;
        int drumUntil, tauntUntil;
        boolean infected, unarmored;

        boolean is(DefenseMercenaries.Kind kind) { return merc != null && merc.kind == kind; }

        void place(double distance, int tick) {
            travelTenths = distance / stride();
            segment = 0;
            locate(tick);
        }

        final Summon summon;
        int laserCell = -1;
        final Enemy type;
        final EnemyType model;
        DefenseMutation mutation, waveMutation;
        Adaptation adaptation;
        Creep partner;
        boolean pairSplit;
        int linkUntil, kin, hits;
        boolean secondWind, reachedDoor, general, doll;
        double barrier, speedFactor = 1;
        VadimUnit unit;
        private final History history;
        DefenseTalents.Travel travelHistory;
        Rewind timeJump;
        boolean bossWave, eliteBase;
        // Any unique owner of these skills: a summoned boss or the same elemental in a wave.
        final Element elemental;
        private Slow slows;
        private int tenthsLost, rushUntil, wardUntil;
        int vulnerableUntil, vulnerablePercent, blastUntil, blastOwner;
        DefenseChaos.Combo combo;
        DefenseBait bait;
        int baitStrike;
        double returnX, returnY;
        boolean diverted;

        void reposition(double progress, int tick) {
            timeJump = new Rewind(tick, x, y);
            diverted = false;
            bait = null;
            travelTenths = progress;
            segment = 0;
            locate(tick);
        }
        private final GreedyMentor mentor;
        int reviveAt, ghostUntil;
        final int id, wave, group, routeIndex, child;
        final double bounty;
        double hp;
        int attackAt, segment;
        int stunUntil, slowUntil, iceTicks, iceSlow, frozenUntil, freezeReadyAt;
        private int bottleUntil, screamUntil, fearUntil;
        private boolean retreating;
        private int knives;
        // Remains absorbed by Said and the tenths of goal damage left over from his earlier strikes.
        private static final int FEAST_RADIUS = 500, FEAST_LIMIT = 10;
        int absorbed;
        private int spareTenths;
        Stele wall;
        int wetSince, jetTick = -1, pushReady;
        int thermalUntil, shifts, charge, plasma;
        int cascade;
        Shell shell;
        Element temperature, burnElement;
        DefenseFields.Field steam;
        double travelTenths, honeySpeed = 1;
        boolean extra;
        // A portal copy pays nothing, never splits, never counts and cannot be copied again.
        boolean echo, carried;
        DefenseAlchemy.Credit credit;
        int gilding, gildSlow, statueUntil, corrosion, acidTicks, acidUntil;
        int burnUntil, nextBurn, burnOwner;
        DefenseEngineer.Napalm napalm;
        double burnDamage;
        final int spawnedAt;
        final List<Knot> route;
        double x, y;

        Creep(Enemy type, int tick, List<Knot> route, int id, int wave, double bounty) {
            this(type, tick, route, id, wave, 0, bounty, 0, null, ROUTES.indexOf(route));
        }

        private Creep(Enemy type, int tick, List<Knot> route, int id, int wave, int group, double bounty, int child,
                      Summon summon, int routeIndex) {
            this(type, tick, route, id, wave, group, bounty, child, summon, routeIndex, true);
        }

        Creep(Enemy type, int tick, List<Knot> route, int id, int wave, int group, double bounty, int child,
              Summon summon, int routeIndex, boolean abilities) {
            this.summon = summon;
            this.id = id;
            this.child = child;
            this.wave = wave;
            this.group = group;
            this.bounty = bounty;
            this.route = route;
            this.routeIndex = routeIndex;
            x = route.getFirst().x();
            y = route.getFirst().y();
            this.type = type;
            model = abilities && summon == null ? EnemyType.valueOf(type.model()) : null;
            elemental = summon != null ? summon.element : model == null ? null : model.elemental;
            if (model == EnemyType.VLAD || boss(Element.FIRE)) shieldReadyAt = tick + SHIELD_COOLDOWN;
            if (model == EnemyType.ILYA) knives = 3;
            history = model == EnemyType.ALEXANDER ? new History(tick) : null;
            mentor = boss(Element.NEUTRAL) ? new GreedyMentor() : null;
            hp = maxHp();
            spawnedAt = tick;
        }

        // Keep the original wave definition for snapshots, even for airborne units.
        private Creep(Creep parent, int tick, int id, VadimUnit unit) {
            this(parent.type, tick, unit == VadimUnit.DRONE ? parent.flightPath() : parent.route,
                    id, parent.wave, parent.group, 0, 0, null, parent.routeIndex);
            this.unit = unit;
            eliteBase = parent.eliteBase;
            extra = parent.extra;
            x = parent.x;
            y = parent.y;
            if (unit == VadimUnit.EGG) {
                travelTenths = parent.travelTenths;
                segment = parent.segment;
            }
            hp = maxHp();
        }

        private List<Knot> flightPath() {
            Knot goal = route.getLast();
            return List.of(new Knot(x, y, 0), new Knot(goal.x(), goal.y(), Math.hypot(goal.x() - x, goal.y() - y)));
        }

        private Creep ghost(int tick, int id) {
            Creep copy = new Creep(type, tick, flightPath(), id, wave, group, 0, 0, null, routeIndex);
            copy.ghostUntil = tick + 3 * 60;
            return copy;
        }

        // Descendants use the parent's base HP for their fractions, without elite control resistance.
        boolean elite() { return eliteBase && child == 0 && unit == null && !echo; }

        double maxHp() {
            double base = type.hp() * (eliteBase ? 2 : 1);
            if (unit == VadimUnit.DRONE) return base * .01;
            if (unit != null) return base * .1;
            base *= general ? 10 : doll ? .25 : child == 0 ? 1 : .5;
            return base * (mutation == HEAVYWEIGHT ? 1.5 : 1 + .05 * kin) * (1 + .1 * absorbed);
        }

        /** Said grows from every enemy that finally dies near him. The new maximum HP arrives as healing. */
        void feast(Creep fallen) {
            if (model != EnemyType.SAID || absorbed == FEAST_LIMIT || hp <= 0) return;
            double dx = x - fallen.x, dy = y - fallen.y;
            if (dx * dx + dy * dy > FEAST_RADIUS * FEAST_RADIUS) return;
            double previous = maxHp();
            absorbed++;
            hp += maxHp() - previous;
        }

        /** Structures have whole HP, so the fraction of a strengthened strike carries over to the next one. */
        int strikeDamage(int damage) {
            spareTenths += damage * absorbed;
            int bonus = spareTenths / 10;
            spareTenths %= 10;
            return damage + bonus;
        }

        Creep offspring(int tick, int id, int index) {
            boolean miniature = mutation == MATRYOSHKA && index != 0 || doll;
            Creep copy = new Creep(type, tick, route, id, wave, group, 0, index, null, routeIndex, !miniature);
            copy.doll = miniature;
            copy.bossWave = bossWave;
            copy.eliteBase = eliteBase;
            copy.hp = copy.maxHp();
            copy.extra = extra;
            copy.travelTenths = travelTenths;
            copy.segment = segment;
            copy.locate(tick);
            return copy;
        }

        /** Continues where the original fell. Once-per-life abilities it already used stay used. */
        Creep echo(int tick, int id) {
            Creep copy = offspring(tick, id, child);
            copy.echo = copy.extra = true;
            copy.absorbed = absorbed;
            copy.hp = copy.maxHp() * DefenseElementals.ECHO_HP;
            copy.reviveAt = reviveAt;
            copy.bottleUntil = bottleUntil;
            if (dashUntil != 0) copy.dashUntil = -1;
            // The missing health of a copy is not a loss it can react to.
            copy.tenthsLost = Math.max(tenthsLost, copy.missingTenths());
            copy.screamUntil = screamUntil;
            copy.knives = knives;
            return copy;
        }

        /** A wave enemy or Arthur's child, but not an elemental, Vadim's creation or Zhabych's ghost. */
        boolean ordinary() { return merc == null && elemental == null && unit == null && ghostUntil == 0 && !general; }

        boolean targetable(int tick) {
            if (ghostUntil != 0) return tick < ghostUntil;
            if (linkUntil != 0 || phased(this, tick)) return false;
            return unit != VadimUnit.EGG && spawnedAt < tick && (reviveAt == 0 || reviveAt < tick);
        }

        boolean thermalHit(int tick, Element hit) {
            if (tick >= thermalUntil) {
                shifts = 0;
                temperature = null;
            }
            thermalUntil = tick + 5 * 60;
            if (temperature == null || temperature == hit) {
                temperature = hit;
                return false;
            }
            temperature = null;
            if (++shifts < 3) return false;
            shifts = 0;
            return true;
        }

        boolean controlImmune(int tick) {
            return mutation == HEAVYWEIGHT || ghostUntil != 0 || tick < bottleUntil || warded(tick);
        }

        boolean ignoresSlowAndStun(int tick) {
            return protectedBy != null || controlImmune(tick);
        }

        void bind(Creep protector, int tick) {
            protectedBy = protector;
            clearSlows();
            honeySpeed = 1;
            stunUntil = Math.min(stunUntil, tick);
            statueUntil = 0;
        }

        /** Rejects every new negative effect, not only control. Damage still applies. */
        boolean warded(int tick) { return tick < wardUntil; }

        boolean rushing(int tick) { return tick < rushUntil; }

        // Damage follows movement, so the last protected step is on the expiry tick.
        boolean ignoresAreaSlow(int tick) {
            return protectedBy != null || tick <= bottleUntil || tick <= wardUntil || mutation == HEAVYWEIGHT;
        }

        /** Zhabych sheds everything whenever he releases a ghost. */
        private void ward(int tick) {
            clearEffects(tick);
            wardUntil = rushUntil = tick + 3 * 60;
        }

        private int missingTenths() { return (int) Math.floor((1 - hp / maxHp()) * 10 + 1e-9); }

        private int controlTicks(int duration) {
            return elite() ? (duration * 7 + 5) / 10 : duration;
        }

        void scare(int tick, int duration) {
            if (ghostUntil == 0 && tick >= bottleUntil && !warded(tick)) fearUntil = tick + controlTicks(duration);
        }

        /** Distance walked from the entrance, never beyond the exit. */
        double distance() { return Math.min(route.getLast().distance(), travelTenths * stride()); }

        private double stride() { return Engine.DT * type.speed() / 10; }

        /** Every strength keeps its own deadline. The strongest active one applies. */
        void slow(int tick, int duration, int percent) {
            if (ignoresSlowAndStun(tick)) return;
            int until = tick + controlTicks(duration);
            // Combos follow the timer even when the slow itself is disabled in settings.
            slowUntil = Math.max(slowUntil, until);
            if (percent == 0) return;
            // Weaker entries always last longer, so expired ones come first.
            while (slows != null && slows.until < tick) slows = slows.next;
            Slow stronger = null, entry = slows;
            while (entry != null && entry.percent > percent) {
                if (entry.until >= until) return;
                stronger = entry;
                entry = entry.next;
            }
            if (entry != null && entry.percent == percent) entry.until = Math.max(entry.until, until);
            else {
                entry = new Slow(percent, until, entry);
                if (stronger == null) slows = entry;
                else stronger.next = entry;
            }
            while (entry.next != null && entry.next.until <= entry.until) entry.next = entry.next.next;
        }

        /** Percentage of movement speed removed by the strongest personal slow. */
        double slowPercent(int tick) {
            Slow entry = slows;
            while (entry != null && entry.until < tick) entry = entry.next;
            double ice = iceSlow * Math.min(60, (iceTicks + 19) / 20 * 10) / 60.0;
            return Math.max(entry == null ? 0 : entry.percent, Math.max(ice, gildSlow));
        }

        void clearSlows() {
            slows = null;
            slowUntil = iceTicks = gilding = gildSlow = 0;
            for (var entry = credit; entry != null; entry = entry.next) entry.layers = entry.gildSlow = 0;
        }

        boolean freezable(int tick) { return !controlImmune(tick) && tick >= freezeReadyAt; }

        /** Callers check {@link #freezable}. Elemental Chaos deliberately ignores the cooldown. */
        void freeze(int tick, int duration) {
            frozenUntil = Math.max(frozenUntil, tick + controlTicks(duration));
            freezeReadyAt = Math.max(freezeReadyAt, frozenUntil + FREEZE_COOLDOWN_TICKS);
        }

        void stun(int tick) { stun(tick, STUN_TICKS); }

        boolean stun(int tick, int duration) {
            if (ignoresSlowAndStun(tick) || stunUntil != 0 && tick - stunUntil < STUN_COOLDOWN_TICKS) return false;
            stunUntil = tick + controlTicks(duration);
            if (tick < dashUntil) dashUntil = -1;
            return true;
        }

        boolean boss(Element element) {
            return elemental == element;
        }

        boolean invulnerable(int tick) {
            return ghostUntil != 0 || phased(this, tick) || tick < dashUntil
                    || tick < shieldUntil && tick >= shieldUntil - SHIELD_DURATION;
        }

        boolean driving(int tick) {
            if (model != EnemyType.YARIK && !boss(Element.WATER)) return false;
            int age = tick - spawnedAt;
            return age >= 10 * 60 && age % (10 * 60) < 3 * 60;
        }

        void advance(int tick) { advance(tick, List.of()); }

        void advance(int tick, List<Stele> walls) {
            if (unit == VadimUnit.EGG) {
                if (tick - spawnedAt == 3 * 60) {
                    unit = VadimUnit.MINI;
                    locate(tick);
                }
                return;
            }
            if (reviveAt > tick) return;
            if (reviveAt == tick && reviveAt != 0) {
                hp = maxHp();
                if (attackAt != 0) attackAt = tick + type.attackTicks();
                return;
            }
            if (model == EnemyType.GOTH) hp = Math.min(maxHp(), hp + maxHp() * .07 * Engine.DT);
            // Damage follows movement. Hold for 60 steps, then travel a fixed route distance over 18 steps.
            if (tick <= dashUntil && dashUntil > 0) {
                if (dashUntil - tick >= DASH_TICKS) return;
                if (attackAt != 0) { dashUntil = -1; return; }
                if (tick <= frozenUntil) { dashUntil++; return; }
                forward(tick, 5.0 * TILE / DASH_TICKS / stride(), walls);
                if (attackAt != 0) dashUntil = -1;
                return;
            }
            boolean fleeing = !carried && tick <= fearUntil;
            if (attackAt != 0 && !fleeing && bait == null || !carried && (tick <= stunUntil || tick <= frozenUntil)) return;
            double step = 15;
            if (carried) step = DefenseElementals.SURGE_SPEED * Engine.DT / stride();
            // Damage follows movement, so the last boosted step is on the expiry tick.
            else if (tick > bottleUntil) {
                double speed = 10 - slowPercent(tick) / 10;
                double multiplier = unit != null || driving(tick) ? 2 : tick <= screamUntil ? 1.5 : 1;
                step = speed * honeySpeed * multiplier;
            }
            if (!carried) step *= doll ? 1.5 : speedFactor;
            if (!carried && eliteBase && unit == null && !echo) step *= 1.1;
            if (tick <= drumUntil) step *= 1.5;
            if (!carried && tick <= rushUntil) step *= 1.3;
            if (unarmored) step *= 2;
            if (diverted && DefenseBait.walk(this, step * stride(), tick)) return;
            retreating = fleeing;
            if (fleeing) {
                flee(step, walls);
                locate(tick);
            } else forward(tick, step, walls);
        }

        private void forward(int tick, double step, List<Stele> walls) {
            double from = distance();
            travelTenths += step;
            Stele blocked = walls.isEmpty() || unit == VadimUnit.DRONE ? null : block(from, walls);
            locate(tick);
            if (blocked != null) {
                wall = blocked;
                attackAt = tick + type.attackTicks();
            }
        }

        private void flee(double step, List<Stele> walls) {
            double from = distance(), to = Math.max(0, from - step * stride());
            if (unit != VadimUnit.DRONE) for (Stele s : walls)
                if (s.at[routeIndex] < from) to = Math.max(to, Math.min(from, s.at[routeIndex] + Stele.STANDOFF));
            travelTenths = to / stride();
            segment = 0;
        }

        // Stop in front of the first wall ahead. Leaps over a wall leave it behind.
        private Stele block(double from, List<Stele> walls) {
            double to = travelTenths * stride();
            Stele first = null;
            for (Stele s : walls) {
                double at = s.at[routeIndex], stop = Math.max(from, at - Stele.STANDOFF);
                if (!(at > from && to >= stop)) continue;
                to = stop;
                first = s;
            }
            if (first != null) travelTenths = to / stride();
            return first;
        }

        void pushBack(int tick, int distance) {
            if (mutation == HEAVYWEIGHT || is(BUS) || tick < dashUntil || warded(tick)) return;
            double progress = Math.min(route.getLast().distance(), travelTenths / 10.0 * Engine.DT * type.speed());
            travelTenths = Math.round(Math.max(0, progress - distance) * 10 / (Engine.DT * type.speed()));
            segment = 0;
            locate(tick);
        }

        private void locate(int tick) {
            wall = null;
            // Absolute distance preserves speed and any remaining step across corners.
            double distance = travelTenths / 10.0 * Engine.DT * type.speed();
            if (distance >= route.getLast().distance()) {
                x = route.getLast().x();
                y = route.getLast().y();
                reachedDoor = true;
                if (attackAt == 0) attackAt = unit == VadimUnit.DRONE ? tick : tick + type.attackTicks();
            } else {
                attackAt = 0;
                while (route.get(segment + 1).distance() < distance) segment++;
                Knot from = route.get(segment), to = route.get(segment + 1);
                double t = (distance - from.distance()) / (to.distance() - from.distance());
                x = from.x() + (to.x() - from.x()) * t;
                y = from.y() + (to.y() - from.y()) * t;
            }
            // A compact triangle follows the same route progress, including at the exit.
            if (child != 0) {
                x += doll ? (child == 1 ? -24 : 24) : (child - 2) * 34;
                if (!doll) y += child == 2 ? -46 : 32;
            }
        }

        /** Damage share let through by Chepukh's shell, in quarter sectors around his heading. */
        double shellFactor(double fromX, double fromY) {
            if (model != EnemyType.NIKON_CHEPUKH) return 1;
            // The segment index stays behind when the last step reaches the exit.
            int i = distance() >= route.getLast().distance() ? route.size() - 2 : segment;
            Knot from = route.get(i), to = route.get(i + 1);
            double side = retreating ? -1 : 1;
            double ux = side * (to.x() - from.x()), uy = side * (to.y() - from.y());
            double dx = fromX - x, dy = fromY - y;
            double along = ux * dx + uy * dy, across = Math.abs(ux * dy - uy * dx);
            // A source at his own position has no direction and counts as frontal.
            if (along >= across) return 1;
            return -along >= across ? .25 : .65;
        }

        /** Spends one of Ilya's knives to stop a projectile or lightning strike before any of its effects. */
        boolean parry() {
            if (knives == 0) return false;
            knives--;
            return true;
        }

        boolean applyDamage(double damage, int tick) {
            return applyDamage(damage, tick, null);
        }

        // Credit HP lost before any rewind or revival. Only final deaths release the slot.
        boolean applyDamage(double damage, int tick, Member attacker) {
            if (invulnerable(tick)) return false;
            return loseHealth(incoming(damage, tick), tick, attacker);
        }

        double incoming(double damage, int tick) {
            if (tick < frozenUntil) damage *= 2;
            if (tick < acidUntil) damage *= 1 + .05 * corrosion;
            if (tick < screamUntil) damage *= .5;
            return damage;
        }

        double absorb(double damage) {
            double absorbed = Math.min(damage, barrier);
            barrier -= absorbed;
            return damage - absorbed;
        }

        boolean loseHealth(double damage, int tick, Member attacker) {
            if (attacker != null) attacker.damageDealt += Math.min(hp, damage);
            hp -= damage;
            if (model == EnemyType.YURA && dashUntil == 0 && damage > 0 && hp > 0 && hp < maxHp() * .3) {
                // Electric hits can apply their stun before resolving damage.
                dashUntil = tick < stunUntil ? -1 : tick + 60 + DASH_TICKS;
            }
            // Repeated fractional hits on armor can leave a rounding residue after a full health bar.
            if (boss(Element.PHYSICAL) && hp < maxHp() * 1e-12) hp = 0;
            if (mutation == SECOND_WIND && !secondWind && hp > 0 && hp < maxHp() * .2) {
                secondWind = true;
                clearEffects(tick);
                hp += maxHp() * .2;
            }
            if (model == EnemyType.RITA && screamUntil == 0 && damage > 0 && hp > 0 && hp <= maxHp() * .5)
                screamUntil = tick + 15 * 60;
            if (model == EnemyType.VADIM_UA && unit == null && hp > 0 && missingTenths() > tenthsLost) {
                tenthsLost = missingTenths();
                clearEffects(tick);
                rushUntil = tick + 3 * 60;
            }
            if (model == EnemyType.DIMA && bottleUntil == 0 && damage > 0 && hp > 0 && hp < maxHp() * .5) {
                clearEffects(tick);
                bottleUntil = tick + 3 * 60;
            }
            // A hit in the last second of cooldown schedules the shield for the first ready tick.
            // Otherwise a ready shield starts immediately after the triggering hit.
            if (shieldReadyAt != 0 && damage > 0 && hp > 0 && shieldReadyAt - tick <= 60) {
                shieldUntil = Math.max(shieldReadyAt, tick) + SHIELD_DURATION;
                shieldReadyAt = shieldUntil + SHIELD_COOLDOWN;
            }
            if (history != null) history.rewindIfReady(this, tick);
            if (hp > 0) return false;
            if (model != EnemyType.KIRILL || reviveAt != 0) return true;
            hp = 0;
            reviveAt = tick + 3 * 60;
            pushReady = 0;
            clearEffects(tick);
            return false;
        }

        private void clearEffects(int tick) {
            napalm = null;
            jetTick = -1;
            honeySpeed = 1;
            statueUntil = corrosion = acidTicks = acidUntil = 0;
            for (var entry = credit; entry != null; entry = entry.next) entry.clearTransient();
            clearSlows();
            vulnerableUntil = blastUntil = 0;
            if (combo != null) Arrays.fill(combo.until, 0);
            // Cleansing ends control early. The ban on repeating it still runs from that moment.
            stunUntil = Math.min(stunUntil, tick);
            freezeReadyAt = Math.min(freezeReadyAt, tick + FREEZE_COOLDOWN_TICKS);
            fearUntil = frozenUntil = nextBurn = burnUntil = 0;
            thermalUntil = shifts = charge = plasma = cascade = 0;
            shell = null;
            temperature = null;
            steam = null;
        }
    }

    private static final class Slow {
        final int percent;
        int until;
        Slow next;

        Slow(int percent, int until, Slow next) {
            this.percent = percent;
            this.until = until;
            this.next = next;
        }
    }

    record Shell(int radius, double damage, int owner, Element element, boolean percent) {
        Shell(int radius, double damage, int owner, Element element) { this(radius, damage, owner, element, false); }
    }
    record Shatter(Creep source, double x, double y, Shell shell) {}

    private record Flood(int due, long order, double x, double y, int radius, double damage, int owner) {}

    static final class Lane {
        // Includes slots reserved for the children of living Arthurs.
        static final int CAPACITY = 2 * DefenseWaves.MAX_PER_DOOR * ROUTES.size();
        final DefenseMercenaries mercs = new DefenseMercenaries();
        DefenseTalents defender, hunter;
        int maxHp = GOAL_HP, roadmapHp, shieldHp, shieldUntil, saved, nextSaveWave, boostUntil;
        final List<DefenseBait> baits = new ArrayList<>();
        final ArrayDeque<DefenseChaos.Event> reactions = new ArrayDeque<>();
        int hp, kills, size, occupiedSlots, spawned, nextPairAt, nextId;
        int group, pairsInGroup;
        DefenseMutation mutation;
        // Count required deaths across overlapping waves, including unreleased groups.
        private final EnumMap<DefenseMutation, Integer> effects = new EnumMap<>(DefenseMutation.class);

        boolean has(DefenseMutation effect) { return effects.containsKey(effect); }

        double multiplier(Element attack, Element target) {
            double normal = attack.multiplier(target);
            return attack != Element.NEUTRAL && has(INVERSION) ? 1 / normal : normal;
        }
        final BitSet ghostSlots = new BitSet();
        boolean doubleNext, doubled, roadmapActive;
        int lockUntil, smokeUntil, nextWall;
        final List<Stele> walls = new ArrayList<>();
        int waveSize;
        final Map<Integer, Integer> bossKillsLeft = new HashMap<>();
        final List<Cast> casts = new ArrayList<>();
        final DefenseBeer beer = new DefenseBeer();
        final DefenseElementals elementals = new DefenseElementals();
        final List<Creep> bosses = new ArrayList<>();
        // Every living frost elemental, summoned or released with a wave.
        final List<Creep> chillers = new ArrayList<>();
        final List<Creep> splits = new ArrayList<>();
        final List<Creep> launches = new ArrayList<>();
        Creep[] enemies = new Creep[0];
        long[] piercing = new long[0];
        final Turret[] towers = new Turret[CELLS.size()];
        final BitSet mints = new BitSet();
        int nextPhase = Integer.MAX_VALUE;
        // At most one obsidian shell and one statue per owner on each victim.
        final ArrayDeque<Shatter> shards = new ArrayDeque<>();
        final DefenseFields fields = new DefenseFields();

        // Match settings bound both the number and lifetime of delayed pulses.
        long floodOrder;
        final PriorityQueue<Flood> floods = new PriorityQueue<>(Comparator.comparingInt(Flood::due).thenComparingLong(Flood::order));

        int repairLimit() { return roadmapActive ? roadmapHp : maxHp; }
        void repair(int amount) { hp = Math.min(repairLimit(), hp + amount); }

        void shield(int tick) {
            shieldHp = defender.s.shieldHp();
            shieldUntil = tick + defender.s.shieldSeconds() * 60;
        }

        boolean chrono() { return defender != null && defender.path == CHRONOMANCER; }

        /** Returns true when the goal falls. */
        boolean strike(int damage, int tick, int wave) {
            if (tick <= lockUntil) return false;
            if (tick < shieldUntil) {
                int absorbed = Math.min(damage, shieldHp);
                shieldHp -= absorbed;
                damage -= absorbed;
                if (damage == 0) return false;
            }
            mercs.damaged = true;
            hp -= damage;
            if (hp <= 0 && defender != null && defender.has(GUARDIAN) && saved < defender.s.saves()
                    && wave >= nextSaveWave) {
                var s = defender.s;
                saved++;
                nextSaveWave = saved < s.saves() ? wave + s.saveCooldownWaves() : 0;
                hp = s.saveHp();
                repair(s.saveRepair());
                lockUntil = tick + s.saveSeconds() * 60;
                boostUntil = tick + s.teamSeconds() * 60;
                for (int i = 0; i < size; i++) {
                    Creep c = enemies[i];
                    if (c == null || c.ghostUntil != 0) continue;
                    double start = c.unit == VadimUnit.DRONE ? 0 : corridor(c.routeIndex);
                    if (c.distance() > start) c.reposition(start / c.stride(), tick);
                }
            }
            return hp <= 0;
        }

        void strike(Stele wall, int damage) {
            wall.hp -= damage;
            if (wall.hp > 0 || !walls.remove(wall)) return;
            for (int i = 0; i < size; i++) {
                Creep c = enemies[i];
                if (c == null || c.wall != wall) continue;
                c.wall = null;
                c.attackAt = 0;
            }
        }

        void eliminate() {
            hp = size = occupiedSlots = 0;
            ghostSlots.clear();
            lockUntil = smokeUntil = 0;
            walls.clear();
            baits.clear();
            reactions.clear();
            shieldHp = boostUntil = 0;
            for (Turret turret : towers) if (turret != null) {
                turret.weakness = null;
                turret.beamAt = 0;
                turret.markedBy = null;
            }
            bosses.clear();
            chillers.clear();
            mercs.clear();
            casts.clear();
            beer.clear();
            elementals.clear();
            bossKillsLeft.clear();
            effects.clear();
            Arrays.fill(enemies, null);
            floods.clear();
            shards.clear();
            fields.clear();
            splits.clear();
            launches.clear();
        }

        void beginWave(int tick, int number, Wave wave, DefenseMutation effect) {
            mercs.damaged = false;
            if (defender != null) {
                repair(defender.s.repair());
                if (defender.path == GUARDIAN) shield(tick);
            }
            mutation = effect;
            doubled = doubleNext;
            doubleNext = false;
            waveSize = DefenseMutation.kills(wave, mutation, doubled);
            if (mutation != null && (mutation.areaEffect() || mutation == KINSHIP))
                effects.merge(mutation, waveSize, Integer::sum);
            if (wave.boss() || mutation == EMPLOYER) bossKillsLeft.put(number, waveSize);
            kills = spawned = group = pairsInGroup = 0;
            nextPairAt = tick;
            for (Turret turret : towers) if (turret != null) turret.fireHits.clear();
            compact(false);
            int capacity = bosses.size() + Math.min(CAPACITY, occupiedSlots + waveSize);
            if (enemies.length < capacity) enemies = Arrays.copyOf(enemies, capacity);
        }

        // Summons use separate capacity so they can never delay releases or splits.
        void summon(Creep boss) {
            bosses.add(boss);
            if (boss.boss(Element.FROST)) chillers.add(boss);
            // Preserve all slots already reserved for this wave, including future releases.
            enemies = Arrays.copyOf(enemies, enemies.length + 1);
            enemies[size++] = boss;
        }

        // Keep spawn order for targeting ties. Network IDs never depend on storage slots.
        private void compact(boolean preserveHits) {
            int dest = 0;
            for (int src = 0; src < size; src++) {
                if (enemies[src] == null) continue;
                enemies[dest] = enemies[src];
                if (preserveHits && src != dest) for (Turret turret : towers)
                    if (turret != null) turret.fireHits.set(dest, turret.fireHits.get(src));
                dest++;
            }
            Arrays.fill(enemies, dest, size, null);
            if (preserveHits) for (Turret turret : towers) if (turret != null) turret.fireHits.clear(dest, size);
            size = dest;
        }

        void makeRoom(int count) {
            if (size + count <= enemies.length) return;
            compact(true);
            if (size + count > enemies.length)
                enemies = Arrays.copyOf(enemies, Math.min(CAPACITY + bosses.size() + mercs.count, Math.max(size + count, 2 * enemies.length)));
        }

        void launch(Creep parent, int tick, VadimUnit unit) {
            if (occupiedSlots >= CAPACITY) return;
            occupiedSlots++;
            launches.add(new Creep(parent, tick, nextId++, unit));
        }

        void echo(Creep fallen, int tick) {
            if (occupiedSlots >= CAPACITY) return;
            occupiedSlots++;
            launches.add(fallen.echo(tick, nextId++));
        }

        boolean finished(Wave wave) {
            return group == wave.groups().size() - 1 && pairsInGroup == wave.groups().get(group).countPerDoor();
        }

        void release(int tick, int wave, Wave definition, byte[] elites, double baseBounty, RandomGenerator random, double gold) {
            if (tick < nextPairAt || finished(definition)) return;
            int next = pairsInGroup == definition.groups().get(group).countPerDoor() ? group + 1 : group;
            EnemyGroup batch = definition.groups().get(next);
            // Reserve enough slots for every possible split, even through later waves.
            int count = ROUTES.size() * (doubled ? 2 : 1);
            int generals = spawned == 0 && mutation == ESCORT ? ROUTES.size() : 0;
            int slots = generals + count * (mutation == MATRYOSHKA ? 2 : Math.max(1, batch.enemy().offspring()));
            if (occupiedSlots + slots > CAPACITY) return;
            if (group != next) {
                group = next;
                pairsInGroup = 0;
            }
            occupiedSlots += slots;
            makeRoom(count + generals);
            for (int route = 0; route < generals; route++) {
                var general = new Creep(batch.enemy(), tick, ROUTES.get(route), nextId++, wave, group, 0, 0, null, route, false);
                general.general = general.extra = true;
                assign(general, mutation, random, gold);
                enemies[size++] = general;
            }
            int eliteCount = elites[spawned / ROUTES.size()];
            for (int i = 0; i < count; i++) {
                int route = i % ROUTES.size();
                boolean extra = i >= ROUTES.size();
                boolean elite = eliteCount > (extra ? 1 : 0);
                double bounty = extra ? 0 : baseBounty * batch.goldMultiplier() * (elite ? 1.5 : 1);
                var creep = new Creep(batch.enemy(), tick, ROUTES.get(route), nextId++, wave, group, bounty, 0, null, route);
                creep.extra = extra;
                creep.bossWave = definition.boss();
                creep.eliteBase = elite;
                if (creep.boss(Element.FROST)) chillers.add(creep);
                assign(creep, mutation, random, gold);
                if (mutation == LINK && route == 1) pair(enemies[size - 1], creep);
                enemies[size++] = creep;
            }
            if (mercs.lastWave == wave) mercs.board(this, size - count);
            spawned += ROUTES.size();
            nextPairAt = tick + (++pairsInGroup == batch.countPerDoor() ? GROUP_GAP_TICKS : batch.intervalTicks());
        }

        // Compact only after combat so a multi-target attack never changes slots mid-hit.
        void splitAfterCombat(int tick, RandomGenerator random, double gold) {
            for (Creep parent : splits) {
                boolean dolls = parent.mutation == MATRYOSHKA;
                int count = dolls ? 2 : parent.type.offspring();
                makeRoom(count);
                for (int i = 1; i <= count; i++) {
                    Creep child = parent.offspring(tick, nextId++, i);
                    if (dolls) child.extra = true;
                    else assign(child, parent.waveMutation, random, gold);
                    // Linked Arthurs resolve together. Their children follow in two consecutive trios.
                    if (parent.pairSplit) pair(enemies[size - count], child);
                    enemies[size++] = child;
                }
            }
            splits.clear();
        }
    }

    final Map<Integer, Member> members = new LinkedHashMap<>();
    final Lane[] lanes = new Lane[TEAMS];
    Engine.State state = Engine.State.LOBBY;
    int host, epoch, tick, wave, spawnAt;
    private int waveEndsAt, waveSize;
    private Wave currentWave;
    private byte[] eliteReleases;
    DefenseMutation mutation;
    private DefenseMutation nextMutation;
    private double baseBounty;
    boolean dirty, paused;
    final List<Shot> shots = new ArrayList<>();

    private DefenseContent content;
    private boolean training;
    private List<MatchStats> matchResults = List.of();
    boolean training() { return training; }
    List<MatchStats> results() { return matchResults; }
    RandomGenerator random = new SplittableRandom();
    private int attempts;
    private final Consumer<List<AccountResult>> completed;

    TowerDefense(DefenseContent content) { this(content, results -> {}); }

    /** The callback receives one immutable batch per finished regular match. It must not block. */
    TowerDefense(DefenseContent content, Consumer<List<AccountResult>> completed) {
        this.content = content;
        this.completed = completed;
        Arrays.setAll(lanes, i -> new Lane());
    }

    int slowPercent(Slowing tower, int level) { return content.balance().slowPercent().get(tower).get(level - 1); }

    DefenseBalance.AlchemyGold alchemyGold() { return content.balance().alchemyGold(); }

    void join(int id, String name) {
        join(id, name, id);
    }

    int join(int id, String name, long userId) {
        // A reserved seat already counts towards capacity. Keep its ID for every pending effect.
        for (Member m : members.values()) if (m.userId == userId) {
            if (m.online) throw new IllegalArgumentException("You are already in this room in another tab.");
            m.online = true;
            m.name = name;
            if (host == 0) host = m.id;
            keepPause();
            return m.id;
        }
        if (members.size() >= TEAMS * TEAM_SIZE) throw new IllegalArgumentException("This room is full (12 players).");
        if (host == 0) host = id;
        Member member = new Member(id, name, userId);
        members.put(id, member);
        if (state == Engine.State.LOBBY) seat(member);
        return id;
    }

    private int count(int team) {
        int size = 0;
        for (Member m : members.values()) if (m.team == team) size++;
        return size;
    }

    private int goldShares(int team) {
        return count(team) == 1 ? 2 : 1;
    }

    private void seat(Member m) {
        for (int i = 0; i < TEAMS; i++) if (count(i) < TEAM_SIZE) { m.team = i; return; }
    }

    void choose(int id, int team) {
        if (state != Engine.State.LOBBY || team < 0 || team >= TEAMS || count(team) >= TEAM_SIZE)
            throw new IllegalArgumentException("Choose a free team slot in the lobby.");
        members.get(id).team = team;
    }

    void chooseClass(int id, String name) {
        if (state != Engine.State.LOBBY && state != Engine.State.DEFEAT)
            throw new IllegalArgumentException("Choose a class before the match.");
        try {
            members.get(id).flyClass = DefenseClass.valueOf(name);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unknown class.");
        }
    }

    void shuffle(int id) {
        if (id != host) throw new IllegalArgumentException("Only the host can do that.");
        if (state != Engine.State.LOBBY) throw new IllegalArgumentException("Shuffle teams in the lobby.");
        // Keep join order intact for host migration. Only the team assignments change.
        List<Member> order = new ArrayList<>(members.values());
        Collections.shuffle(order);
        if (order.size() > TEAM_SIZE && samePairs(order)) Collections.swap(order, 0, order.size() - 1);
        for (int i = 0; i < order.size(); i++) order.get(i).team = i / TEAM_SIZE;
    }

    private static boolean samePairs(List<Member> order) {
        for (int i = 1; i < order.size(); i += TEAM_SIZE)
            if (order.get(i - 1).team != order.get(i).team) return false;
        return true;
    }

    void leave(int id) {
        Member m = members.get(id);
        if (m == null || !m.online) return;
        m.online = false;
        if (state != Engine.State.PLAYING || m.team < 0) members.remove(id);
        else {
            m.targetX = m.x;
            m.targetY = m.y;
            m.sequence = 0;
            m.fishing = null;
        }
        if (host == id) host = members.values().stream().filter(p -> p.online).mapToInt(p -> p.id).findFirst().orElse(0);
        keepPause();
    }

    /** The only connected defender still in the match, or null. Spectators and reserved seats do not play. */
    private Member soloDefender() {
        Member solo = null;
        for (Member m : members.values()) if (m.online && active(m)) {
            if (solo != null) return null;
            solo = m;
        }
        return solo;
    }

    /** A returning teammate or the departure of the paused player resumes the match. */
    private void keepPause() {
        paused &= soloDefender() != null;
    }

    void pause(int id, int epoch, boolean pause) {
        if (state != Engine.State.PLAYING || this.epoch != epoch) throw new IllegalArgumentException("No match is running.");
        Member solo = soloDefender();
        if (solo == null || solo.id != id) throw new IllegalArgumentException("Only a player defending alone can pause the match.");
        paused = pause;
        // Fishing runs on wall-clock time and cannot be suspended.
        if (pause) solo.fishing = null;
    }

    /** Whether gameplay commands for this match are accepted now. */
    private boolean accepts(int epoch) {
        return state == Engine.State.PLAYING && this.epoch == epoch && !paused;
    }

    void requireReset(int id) {
        if (id != host) throw new IllegalArgumentException("Only the host can do that.");
        if (state == Engine.State.PLAYING) throw new IllegalArgumentException("Wait until the match ends.");
    }

    void start(int id, DefenseContent saved) {
        start(id, saved, false);
    }

    void start(int id, DefenseContent saved, boolean training) {
        requireReset(id);
        content = saved;
        reset(true, training);
    }

    void reset(int id, boolean start) {
        requireReset(id);
        reset(start, false);
    }

    private void reset(boolean start, boolean training) {
        this.training = training;
        paused = false;
        matchResults = List.of();
        Arrays.setAll(lanes, i -> new Lane());
        shots.clear();
        firstClear = null;
        tick = wave = waveEndsAt = 0;
        currentWave = start ? content.wave().apply(1) : null;
        mutation = nextMutation = null;
        waveSize = start ? DefenseMutation.kills(currentWave, mutation, false) : 0;
        spawnAt = start ? OPENING_TICKS : 0;
        if (start) epoch++;
        state = start ? Engine.State.PLAYING : Engine.State.LOBBY;
        // Seat every waiting player before evaluating the starting roster of each team.
        for (Member m : members.values()) if (m.team < 0) seat(m);
        for (Member m : members.values()) {
            m.gold = training ? TRAINING_GOLD : START_GOLD * (start ? goldShares(m.team) : 1);
            m.waveStartGold = m.gold;
            m.fractionalGold = 0;
            m.damageDealt = m.goldEarned = 0;
            m.catches = m.fishingChances = m.survivedWaves = 0;
            m.sequence = m.charges = m.orbPurchases = 0;
            m.fishing = null;
            m.items = new Inventory();
            m.talents = new DefenseTalents(content.balance().talents());
            m.settings = content.balance().items();
            m.interestStart = m.maxTowers = 0;
            lanes[m.team].waveSize = waveSize;
            m.summoned.clear();
            m.unlocked.clear();
            m.unlocked.add(m.flyClass.element);
            m.targetX = m.x = WIDTH / 2.0 + (lanes[m.team].hp == 0 ? -TILE : TILE) / 2.0;
            m.targetY = m.y = 2 * TILE;
            if (start) lanes[m.team].hp = GOAL_HP;
        }
    }

    void surrender(int id) {
        if (id != host) throw new IllegalArgumentException("Only the host can do that.");
        if (state != Engine.State.PLAYING) throw new IllegalArgumentException("No match is running.");
        defeat();
    }

    private void defeat() {
        state = Engine.State.DEFEAT;
        paused = false;
        matchResults = members.values().stream().filter(m -> m.team >= 0)
                .sorted(Comparator.comparingInt(m -> m.team))
                .map(m -> new MatchStats(m.id, m.name, m.team, m.damageDealt, m.goldEarned, m.catches, m.fishingChances))
                .toList();
        // Training starts with extra gold, so its results never reach lifetime statistics.
        if (!training) completed.accept(members.values().stream().filter(m -> m.team >= 0)
                .map(m -> new AccountResult(m.userId, m.survivedWaves, m.damageDealt, m.goldEarned, m.catches)).toList());
        members.values().removeIf(m -> !m.online);
        shots.clear();
        dirty = true;
    }

    /** Ends a running match when its last connected member leaves and the room is discarded. */
    void abandon() {
        if (state == Engine.State.PLAYING) defeat();
    }

    /** Checks one chat line for relaying. Nothing is stored. Returns null once the match it was written for is over. */
    Chat chat(int id, int epoch, String scope, String text) {
        Member m = members.get(id);
        if (state != Engine.State.PLAYING || this.epoch != epoch || m == null) return null;
        // Control and bidirectional override characters could disguise the sender or break the line.
        String line = text.replaceAll("[\\p{Cc}\\s\\u202A-\\u202E\\u2066-\\u2069]+", " ").strip();
        boolean team = scope.equals("TEAM");
        if (line.isEmpty() || line.length() > CHAT_LENGTH || !team && !scope.equals("ALL") || team && m.team < 0)
            throw new IllegalArgumentException("Invalid message or settings.");
        return new Chat("chat", epoch, m.id, m.name, m.team, scope, line);
    }

    /** Whether a member receives the line. Eliminated defenders keep their team channel. */
    boolean hears(int id, Chat line) {
        Member m = members.get(id);
        return m != null && (line.scope.equals("ALL") || m.team == line.team);
    }

    boolean active(Member m) {
        return m != null && m.team >= 0 && lanes[m.team].hp > 0;
    }

    void move(int id, int epoch, int seq, double x, double y) {
        Member m = members.get(id);
        if (!accepts(epoch) || !active(m) || seq <= m.sequence
                || !Double.isFinite(x) || !Double.isFinite(y) || x < 0 || y < 0 || x > WIDTH || y > HEIGHT) return;
        int margin = 30;
        m.targetX = Math.clamp(x, LEFT + margin, RIGHT - margin);
        m.targetY = Math.clamp(y, TOP + margin, BOTTOM - margin);
        m.sequence = seq;
    }

    private static void advanceMember(Member m) {
        double dx = m.targetX - m.x, dy = m.targetY - m.y;
        if (dx == 0 && dy == 0) return;
        double distance = Math.hypot(dx, dy), step = 300 * Engine.DT;
        if (distance <= step) {
            m.x = m.targetX;
            m.y = m.targetY;
        } else {
            m.x += dx * step / distance;
            m.y += dy * step / distance;
        }
    }

    void talent(int id, int epoch, String action, String value, int target) {
        Member m = itemUser(id, epoch);
        switch (action) {
            case "choose" -> m.talents.choose(this, m, value);
            case "favorite", "legendary" -> m.talents.designate(ownedTower(id, epoch, m.team, target),
                    wave, action.equals("legendary"));
            case "activate" -> m.talents.activate(lanes[m.team], target, tick);
            default -> throw invalid();
        }
        dirty = true;
    }

    void build(int id, int epoch, int team, int cell, String type) {
        build(id, epoch, team, cell, type, false);
    }

    void build(int id, int epoch, int team, int cell, String type, boolean free) {
        Member m = members.get(id);
        if (!accepts(epoch) || !active(m) || team != m.team
                || cell < 0 || cell >= CELLS.size() || lanes[team].towers[cell] != null)
            throw new IllegalArgumentException("Choose a free cell in your area.");
        Tower tower = content.towers().stream().filter(t -> t.id().equals(type)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown tower."));
        requireElements(m, tower);
        if (free && m.talents.freeBuilds == 0) throw invalid();
        boolean promote = m.talents.freeLevel(wave);
        Tower placed = promote ? content.balance().tier(tower, m.talents.s.freeLevels()) : tower;
        checkSpacing(lanes[team], cell, placed, m.talents);
        int price = free ? 0 : m.price(tower, 1, lanes[team]);
        if (m.gold < price) throw new IllegalArgumentException("Not enough gold.");
        m.gold -= price;
        Turret turret = new Turret(placed, id, m.talents);
        m.talents.built(free, price);
        if (promote) {
            turret.level = 1 + m.talents.s.freeLevels();
            if (turret.level == 4) m.maxTowers++;
            m.talents.firstBuildWave = wave;
        }
        turret.invested = price;
        turret.builtAt = tick;
        lanes[team].towers[cell] = turret;
        if (tower.dual() == Dual.MINT) lanes[team].mints.set(cell);
        if (tower.synthesizer() || lanes[team].nextPhase != Integer.MAX_VALUE)
            DefenseResonance.refresh(lanes[team], content.balance(), tick);
        dirty = true;
    }

    private static void requireElements(Member member, Tower tower) {
        if (!member.unlocked.contains(tower.element()) ||
                tower.synthesizer() && !member.unlocked.containsAll(Element.STRONG_AGAINST.keySet()) ||
                tower.dual() != null && !member.unlocked.contains(tower.dual().other) ||
                tower.triple() != null && !member.unlocked.containsAll(tower.triple().required))
            throw new IllegalArgumentException("Element locked.");
    }

    private static void checkSpacing(Lane lane, int cell, Tower tower, DefenseTalents talents) {
        if (tower.dual() != Dual.THERMAL) return;
        Cell center = CELLS.get(cell);
        for (int i = 0; i < lane.towers.length; i++) {
            Turret other = lane.towers[i];
            if (i == cell || other == null || other.type.dual() != Dual.THERMAL) continue;
            Cell p = CELLS.get(i);
            if (Math.hypot(center.x() - p.x(), center.y() - p.y()) <= talents.range(tower) + other.range())
                throw new IllegalArgumentException("Thermal Shock ranges must not overlap.");
        }
    }

    private Turret ownedTower(int id, int epoch, int team, int cell, int level) {
        Turret turret = ownedTower(id, epoch, team, cell);
        if (turret.level != level) throw new IllegalArgumentException("Cannot change this tower.");
        return turret;
    }

    private Turret ownedTower(int id, int epoch, int team, int cell) {
        Member m = members.get(id);
        if (!accepts(epoch) || !active(m) || team != m.team
                || cell < 0 || cell >= CELLS.size())
            throw new IllegalArgumentException("Cannot change this tower.");
        Turret turret = lanes[team].towers[cell];
        if (turret == null || turret.owner != id)
            throw new IllegalArgumentException("Cannot change this tower.");
        return turret;
    }

    void target(int id, int epoch, int team, int cell, String mode) {
        Turret turret = ownedTower(id, epoch, team, cell);
        if (turret.manualAim() || turret.type.dual() == Dual.MINT) throw new IllegalArgumentException("Cannot change this tower.");
        Targeting targeting;
        try {
            targeting = Targeting.valueOf(mode);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unknown targeting mode.");
        }
        if (turret.targeting == targeting) return;
        turret.targeting = targeting;
        turret.locked = null;
        dirty = true;
    }

    void aim(int id, int epoch, int team, int cell, double direction) {
        Turret turret = ownedTower(id, epoch, team, cell);
        if (!turret.manualAim() || !Double.isFinite(direction) || Math.abs(direction) > Math.PI)
            throw new IllegalArgumentException("Cannot change this tower.");
        if (turret.direction == direction) return;
        turret.direction = direction;
        dirty = true;
    }

    void sell(int id, int epoch, int team, int cell, int level) {
        Turret turret = ownedTower(id, epoch, team, cell, level);
        members.get(id).credit(turret.refund(lanes[team]));
        turret.talents.remove(turret);
        turret.talents.towerCount--;
        if (level == 4) members.get(id).maxTowers--;
        lanes[team].towers[cell] = null;
        lanes[team].mints.clear(cell);
        if (turret.type.synthesizer()) DefenseResonance.refresh(lanes[team], content.balance(), tick);
        dirty = true;
    }

    void upgrade(int id, int epoch, int team, int cell, int level) {
        upgrade(id, epoch, team, cell, level, false);
    }

    private void upgrade(int id, int epoch, int team, int cell, int level, boolean free) {
        Turret turret = ownedTower(id, epoch, team, cell, level);
        Member m = members.get(id);
        if ((!turret.type.basic() && turret.type.dual() == null && turret.type.triple() == null && !turret.type.synthesizer()) || level >= 4)
            throw new IllegalArgumentException("Cannot upgrade this tower.");
        Tower next = content.balance().tier(turret.type, level);
        if (!next.basic()) requireElements(m, next);
        checkSpacing(lanes[team], cell, next, m.talents);
        int price = free ? 0 : m.price(next, level + 1, lanes[team]);
        if (m.gold < price) throw new IllegalArgumentException("Not enough gold.");
        m.gold -= price;
        turret.type = next;
        turret.invested += price;
        if (price > 0) m.talents.paidUpgrade();
        else if (!free && next.cost() > 0 && m.talents.coupon && m.talents.s.couponDiscount() == 100)
            m.talents.coupon = false;
        if (++turret.level == 4) m.maxTowers++;
        if (next.synthesizer()) DefenseResonance.refresh(lanes[team], content.balance(), tick);
        dirty = true;
    }

    private Member itemUser(int id, int epoch) {
        Member m = members.get(id);
        if (!accepts(epoch) || !active(m)) throw invalid();
        return m;
    }

    void buyMercenary(int id, int epoch, String name) {
        Member m = itemUser(id, epoch);
        DefenseMercenaries.Kind item;
        try {
            item = DefenseMercenaries.Kind.valueOf(name);
        } catch (IllegalArgumentException ex) {
            throw invalid();
        }
        var bank = lanes[m.team].mercs;
        int slot = Arrays.asList(m.items.slots).indexOf(null);
        if (wave < 5 || item.cost == 0 || bank.tapes < item.cost || slot < 0) throw invalid();
        bank.tapes -= item.cost;
        m.items.slots[slot] = item;
        dirty = true;
    }

    void sendMercenary(int id, int epoch, int slot, String expected, int team, int route, int next) {
        Member m = itemUser(id, epoch);
        if (!(m.items.ready(slot, expected, tick) instanceof DefenseMercenaries.Kind item)
                || next != wave + 1 || route < 0 || route >= ROUTES.size()
                || team < 0 || team >= TEAMS || team == m.team || lanes[team].hp <= 0) throw invalid();
        var target = lanes[team].mercs;
        if (!target.available(wave) || item == ZHUKOV && target.orders.stream().anyMatch(o -> o.item() == ZHUKOV))
            throw invalid();
        target.orders.add(new DefenseMercenaries.Order(item, route, m.team));
        m.items.slots[slot] = null;
        dirty = true;
    }

    void buyOrb(int id, int epoch, String name) {
        Member m = itemUser(id, epoch);
        Element element;
        try {
            element = Element.valueOf(name);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Cannot use or buy this orb.");
        }
        var costs = content.balance().orbCosts();
        var slots = Arrays.asList(m.items.slots);
        int slot = slots.indexOf(null);
        if (element == Element.NONE || m.unlocked.contains(element) || m.summoned.contains(element)
                || slots.contains(element) || slot < 0 || m.orbPurchases >= costs.size())
            throw new IllegalArgumentException("Cannot use or buy this orb.");
        int cost = m.talents.orb(costs.get(m.orbPurchases));
        if (m.gold < cost) throw new IllegalArgumentException("Not enough gold.");
        m.gold -= cost;
        m.orbPurchases++;
        m.items.slots[slot] = element;
        dirty = true;
    }

    void useOrb(int id, int epoch, int slot, String expected) {
        Member m = itemUser(id, epoch);
        useOrb(id, epoch, slot, expected, m.x, m.y);
    }

    void useOrb(int id, int epoch, int slot, String expected, double x, double y) {
        Member m = itemUser(id, epoch);
        if (!(m.items.ready(slot, expected, tick) instanceof Element element)
                || !(x >= 0 && x <= WIDTH && y >= 0 && y <= HEIGHT)) throw invalid();
        var stats = content.balance().elementals().get(element);
        Lane lane = lanes[m.team];
        double hp = stats.hpMultiplier() * currentWave.groups().get(spawnAt == 0 ? lane.group : 0).enemy().hp();
        var type = new Enemy(element.name(), element.name(), element, hp, stats.speed(), stats.damage(), 60);
        var route = ROUTES.stream().min(Comparator.comparingDouble(path ->
                Math.hypot(path.getFirst().x() - x, path.getFirst().y() - y))).orElseThrow();
        var summon = new Summon(id, element, hp);
        lane.summon(new Creep(type, tick, route, lane.nextId++, 0, 0, 0, 0, summon, ROUTES.indexOf(route)));
        m.items.slots[slot] = null;
        m.summoned.add(element);
        dirty = true;
    }

    void moveItem(int id, int epoch, int slot, int to, String item, String other) {
        Member m = itemUser(id, epoch);
        Lane lane = lanes[m.team];
        if (m.items.move(slot, to, item, other, lane.roadmapActive)) {
            lane.roadmapActive = true;
            lane.roadmapHp = m.settings.roadmapHp();
            lane.hp = Math.min(lane.hp, m.settings.roadmapHp());
        }
        dirty = true;
    }

    void chooseItem(int id, int epoch, String item) {
        itemUser(id, epoch).items.choose(item, random);
        dirty = true;
    }

    void useItem(int id, int epoch, int slot, String item, int team, int cell, int level, double x, double y) {
        useItem(id, epoch, slot, item, team, cell, level, -1, x, y);
    }

    void useItem(int id, int epoch, int slot, String item, int team, int cell, int level, int to, double x, double y) {
        Member m = itemUser(id, epoch);
        Item selected = m.items.ready(slot, item, tick);
        if (selected == DefenseBait.Item.BAIT) {
            if (team != m.team) throw invalid();
            lanes[team].baits.add(new DefenseBait(x, y, m.talents.s, tick));
            m.items.slots[slot] = null;
            dirty = true;
            return;
        }
        if (!(selected instanceof Reward reward)) throw invalid();
        var s = m.settings;
        switch (reward) {
            case HONEY, TORPEDO -> {
                if (team != m.team) throw invalid();
                DefenseItems.launch(lanes[team], m, reward, x, y, tick, s);
            }
            case HANDS -> {
                if (team < 0 || team >= TEAMS || team == m.team || lanes[team].hp <= 0 || lanes[team].doubleNext)
                    throw invalid();
                lanes[team].doubleNext = true;
                m.items.slots[slot] = null;
            }
            case ORDER -> {
                upgrade(id, epoch, team, cell, level, true);
                m.items.slots[slot] = null;
            }
            case INJECTION -> {
                Turret tower = ownedTower(id, epoch, team, cell, level);
                if (tower.type.dual() == Dual.MINT) throw invalid();
                tower.injectionUntil = tick + s.injectionDuration() * 60;
                tower.injection = s.injectionMultiplier();
                m.items.cooldowns.put(reward, tick + s.injectionCooldown() * 60);
            }
            case LOGIC -> {
                ownedTower(id, epoch, team, cell, level).logicUntil = tick + s.logicDuration() * 60;
                m.items.cooldowns.put(reward, tick + s.logicCooldown() * 60);
            }
            case WRENCH -> {
                relocate(ownedTower(id, epoch, team, cell, level), lanes[team], cell, to);
                m.items.cooldowns.put(reward, tick + s.wrenchCooldown() * 60);
            }
            case STELE -> {
                if (team != m.team) throw invalid();
                Stele.place(lanes[team], id, x, y, s.steleHp());
                m.items.cooldowns.put(reward, tick + s.steleCooldown() * 60);
            }
            case GEYSERBEAM -> {
                if (team != m.team) throw invalid();
                DefenseItems.beam(lanes[team], m, x, y, tick, s);
                m.items.cooldowns.put(reward, tick + s.geyserbeamCooldown() * 60);
            }
            // A teammate's shorter use never cuts an active effect.
            case KEYCLOAK -> {
                if (team != m.team) throw invalid();
                lanes[team].lockUntil = Math.max(lanes[team].lockUntil, tick + s.keycloakDuration() * 60);
                m.items.cooldowns.put(reward, tick + s.keycloakCooldown() * 60);
            }
            case CIGAR -> {
                if (team != m.team) throw invalid();
                lanes[team].smokeUntil = Math.max(lanes[team].smokeUntil, tick + m.talents.slow(s.cigarDuration() * 60));
                m.items.cooldowns.put(reward, tick + s.cigarCooldown() * 60);
            }
            case EXCHANGE -> m.items.exchange(slot, tick, s.exchangeDuration() * 60, random);
            default -> throw invalid();
        }
        if (m.talents.path == HUNTER)
            m.items.cooldowns.computeIfPresent(reward, (key, end) -> tick + (int) Math.round((end - tick) * reduce(m.talents.s.cooldownReduction())));
        dirty = true;
    }

    // The turret object moves whole, keeping its level, spending, stored metal, timers and buffs.
    private void relocate(Turret turret, Lane lane, int from, int to) {
        if (to < 0 || to >= CELLS.size() || lane.towers[to] != null) throw invalid();
        lane.towers[from] = null;
        try {
            checkSpacing(lane, to, turret.type, turret.talents);
        } catch (IllegalArgumentException ex) {
            lane.towers[from] = turret;
            throw ex;
        }
        lane.towers[to] = turret;
        turret.movedAt = tick;
        if (lane.mints.get(from)) {
            lane.mints.clear(from);
            lane.mints.set(to);
        }
        if (lane.nextPhase != Integer.MAX_VALUE) DefenseResonance.refresh(lane, content.balance(), tick);
    }

    /** Spends one charge and replaces any unfinished attempt of the same player. */
    DefenseFishing.Offer cast(int id, int epoch, long nanos) {
        Member m = members.get(id);
        if (!accepts(epoch) || !active(m))
            throw new IllegalArgumentException("You cannot fish now.");
        if (m.charges <= 0) throw new IllegalArgumentException("No fishing charges left.");
        m.charges--;
        m.doubleCatch = lanes[m.team].has(FISHING);
        m.fishing = DefenseFishing.Attempt.roll(++attempts, epoch, nanos, wave, random,
                DefenseFishing.ZONE_WIDTH * (m.talents.path == ANGLER ? boost(m.talents.s.zoneBonus()) : 1));
        dirty = true;
        return new DefenseFishing.Offer(m.fishing);
    }

    /** Resolve each attempt once, including the rod's independent consolation roll. */
    DefenseFishing.Result hook(int id, int attempt, double elapsedMs, long nanos) {
        Member m = members.get(id);
        DefenseFishing.Attempt pending = m == null ? null : m.fishing;
        if (pending == null || pending.id() != attempt) throw new IllegalArgumentException("No fish on the line.");
        m.fishing = null;
        double gold = 0;
        DefenseFishing.Prize prize = null;
        if (state == Engine.State.PLAYING && epoch == pending.epoch() && active(m)
                && (pending.hit(elapsedMs, nanos) || m.items.equipped(ROD) && random.nextInt(100) < m.settings.rodChance())) {
            gold = DefenseFishing.reward(pending.wave()) * goldShares(m.team) * (m.doubleCatch ? 2 : 1) * (m.talents.branch == ADVENTURE ? boost(m.talents.s.fishBonus()) : 1);
            if (m.talents.has(ANGLER)) {
                var s = m.talents.s;
                prize = DefenseFishing.prize(s, random.nextInt(100));
                switch (prize) {
                    case GOLD -> gold *= s.fishFactor();
                    case REPAIR -> lanes[m.team].repair(s.fishRepair());
                    case HASTE -> m.talents.hasteUntil = tick + s.hasteSeconds() * 60;
                    case BAIT, ORDER, EXCHANGE -> {
                        Item item = prize == DefenseFishing.Prize.BAIT ? DefenseBait.Item.BAIT : Reward.valueOf(prize.name());
                        m.items.pendingCatches.merge(item, 1, Integer::sum);
                        m.items.deliver();
                    }
                }
            }
            m.catches++;
            m.earn(gold);
            dirty = true;
        }
        return new DefenseFishing.Result(attempt, gold, prize);
    }

    void step() {
        if (state != Engine.State.PLAYING || paused) return;
        tick++;
        boolean starting = tick == spawnAt;
        for (Member m : members.values()) if (active(m)) {
            if (m.talents.hasteUntil == tick || lanes[m.team].boostUntil == tick || lanes[m.team].shieldUntil == tick)
                dirty = true;
            advanceMember(m);
            if (!m.items.pendingCatches.isEmpty() && Arrays.asList(m.items.slots).contains(null)) {
                m.items.deliver();
                dirty = true;
            }
            if (starting) {
                m.items.locked.clear();
                m.items.lockedContracts.clear();
            }
            if (!m.items.equipped(PLATING)) m.items.platingTicks = 0;
            else if (++m.items.platingTicks >= m.settings.platingInterval() * 60) {
                m.items.platingTicks = 0;
                Lane lane = lanes[m.team];
                int repairLimit = lane.repairLimit();
                if (lane.hp < repairLimit) {
                    lane.hp = Math.min(repairLimit, lane.hp + m.settings.platingHp());
                    dirty = true;
                }
            }
            if (m.items.equipped(DEPOSITS)) m.interestStart++;
            else if (tick - m.interestStart >= m.interval(content.balance().interestTicks())) {
                m.interestStart = tick;
                m.earn(m.interest());
                if (m.talents.has(BANKER)) m.talents.payments = (m.talents.payments + 1) % m.talents.s.paymentStep();
                dirty = true;
            }
        }
        if (starting) {
            wave++;
            eliteReleases = currentWave.eliteReleases(wave, random);
            // Interest for this tick has been paid. No releases or combat rewards have run yet.
            for (Member m : members.values()) if (active(m)) m.waveStartGold = m.gold;
            baseBounty = content.balance().enemyGold() * Math.pow(1.10, wave - 1);
            waveSize = DefenseMutation.kills(currentWave, mutation, false);
            for (Lane lane : lanes) if (lane.hp > 0) {
                lane.beginWave(tick, wave, currentWave, mutation);
                lane.mercs.begin(lane, wave, currentWave, content.balance(), tick, random);
            }
            for (Member m : members.values()) if (active(m)) {
                if (wave >= m.talents.s.ultimateWave() && m.talents.path != null) m.talents.ultimate = true;
                grantFishing(m, true);
            }
            spawnAt = 0;
            dirty = true;
        }
        for (int i = 0; i < TEAMS; i++) {
            Lane lane = lanes[i];
            if (lane.hp <= 0) continue;
            lane.mercs.release(lane, tick);
            if (spawnAt == 0 && waveEndsAt == 0) {
                int previous = lane.group;
                lane.release(tick, wave, currentWave, eliteReleases, baseBounty, random, mutation == WEALTH_TAX ? teamGold(i) : 0);
                if (previous != lane.group) dirty = true;
            }
            if (tick >= lane.nextPhase) {
                DefenseResonance.refresh(lane, content.balance(), tick);
                dirty = true;
            }
            if (lane.baits.removeIf(b -> b.until <= tick || b.hp <= 0)) dirty = true;
            fight(i, lane);
            // A delayed specialization can unlock rewind immediately. Keep history while that choice is still possible.
            if (wave >= content.balance().talents().ultimateWave() - 1 && (lane.defender == null ||
                    lane.defender.path == null || lane.chrono())) for (int slot = 0; slot < lane.size; slot++) {
                Creep c = lane.enemies[slot];
                if (c == null || c.ghostUntil != 0) continue;
                if (c.travelHistory == null)
                    c.travelHistory = new DefenseTalents.Travel(tick, content.balance().talents().rewindSeconds());
                c.travelHistory.remember(c, tick);
            }
            dirty |= lane.mercs.flush(lane);
            lane.fields.flushMolten();
            if (!lane.splits.isEmpty()) lane.splitAfterCombat(tick, random, teamGold(i));
        }
        checkWave();
    }

    void grantFishing(Member m, boolean includeBase) {
        int grant = includeBase ? DefenseFishing.CHARGES_PER_WAVE : 0;
        if (m.talents.path == ANGLER) grant += count(m.team) == 1 ? m.talents.s.extraSolo() : m.talents.s.extraCharges();
        m.fishingChances += grant;
        m.charges = Math.min(DefenseFishing.MAX_CHARGES, m.charges + grant);
    }

    private double teamGold(int team) {
        double gold = 0;
        for (Member m : members.values()) if (m.team == team) gold += m.gold + m.fractionalGold;
        return gold;
    }

    private static int nearestTower(Lane lane, Creep source) {
        double nearest = Double.POSITIVE_INFINITY;
        int target = -1;
        for (int i = 0; i < lane.towers.length; i++) {
            if (lane.towers[i] == null) continue;
            Cell cell = CELLS.get(i);
            double distance = Math.hypot(cell.x() - source.x, cell.y() - source.y);
            if (distance < nearest) {
                nearest = distance;
                target = i;
            }
        }
        return target;
    }

    private void laser(Lane lane, Creep bruno) {
        bruno.laserCell = nearestTower(lane, bruno);
        if (bruno.laserCell >= 0) {
            Turret tower = lane.towers[bruno.laserCell];
            tower.disable(tick, 180);
            dirty = true;
        }
    }

    private static final int BEAM_LOCK = 6 * 60;

    private void markTowers(Lane lane, int caster) {
        Turret first = null, second = null;
        for (Turret tower : lane.towers) {
            if (tower == null || tower.markedBy != null && tower.markedBy.contains(caster)) continue;
            if (first == null || tower.invested > first.invested) {
                second = first;
                first = tower;
            } else if (second == null || tower.invested > second.invested) second = tower;
        }
        // An overlapping cast skips each busy target without redirecting to a cheaper tower.
        markTower(first, caster);
        markTower(second, caster);
    }

    private void markTower(Turret tower, int caster) {
        if (tower == null || tower.beamAt != 0 && tick < tower.beamAt + BEAM_LOCK) return;
        if (tower.markedBy == null) tower.markedBy = new HashSet<>();
        tower.markedBy.add(caster);
        tower.beamAt = tick + 5 * 60;
        dirty = true;
    }

    private static int nearestGhost(Lane lane, Cell cell, int range) {
        int target = -1;
        double nearest = Double.POSITIVE_INFINITY;
        for (int slot = lane.ghostSlots.nextSetBit(0); slot >= 0; slot = lane.ghostSlots.nextSetBit(slot + 1)) {
            Creep creep = lane.enemies[slot];
            double dx = cell.x() - creep.x, dy = cell.y() - creep.y;
            double distance = dx * dx + dy * dy;
            if (distance <= range * range && distance < nearest) {
                target = slot;
                nearest = distance;
            }
        }
        return target;
    }

    private void mentorPulse(int team, Lane lane, Creep c, DefenseBalance.MentorSkills skills) {
        c.mentor.pulseReadyAt = tick + skills.cooldownSeconds() * 60;
        int radius = skills.pulseRadius(), until = tick + skills.disableSeconds() * 60;
        for (int i = 0; i < lane.towers.length; i++) {
            Turret tower = lane.towers[i];
            if (tower == null || tower.disabledUntil >= until) continue;
            Cell cell = CELLS.get(i);
            double dx = c.x - cell.x(), dy = c.y - cell.y();
            if (dx * dx + dy * dy > radius * radius) continue;
            tower.disable(tick, until - tick);
            dirty = true;
        }
        if (shots.size() < TEAMS * CELLS.size())
            shots.add(new Shot(team, -1, c.id, c.x, c.y, tick, 0, List.of(), null, null,
                    false, radius, 0, null, Element.NEUTRAL, false));
    }

    private static boolean chilled(Lane lane, Cell cell) {
        for (int i = 0; i < lane.chillers.size(); i++) {
            Creep c = lane.chillers.get(i);
            if (c.linkUntil != 0) continue;
            double dx = c.x - cell.x(), dy = c.y - cell.y();
            if (dx * dx + dy * dy <= 480 * 480) return true;
        }
        return false;
    }

    private int selectTarget(Lane lane, Cell cell, Turret turret, boolean drunk, boolean ready) {
        int target = -1, count = 0;
        double nearest = Double.POSITIVE_INFINITY;
        int range = turret.range();
        Creep lock = drunk ? turret.beerTarget : turret.locked;
        for (int slot = 0; slot < lane.size; slot++) {
            Creep creep = lane.enemies[slot];
            if (creep == null || !creep.targetable(tick)) continue;
            double dx = cell.x() - creep.x, dy = cell.y() - creep.y;
            double distance = dx * dx + dy * dy;
            if (distance > range * range) continue;
            if (!drunk && lane.hunter != null && lane.hunter.hunting(creep, tick)) return slot;
            if (drunk && ready) {
                // Reservoir sampling gives every eligible enemy equal odds without a per-shot list.
                if (++count == 1 || random.nextInt(count) == 0) target = slot;
            } else if (creep == lock) {
                target = slot;
                nearest = -1;
            } else if (distance < nearest) {
                target = slot;
                nearest = distance;
            }
        }
        return target;
    }

    private void miss(int team, int cell, Turret turret, Creep aim) {
        Cell origin = CELLS.get(cell);
        if (aim != null) miss(team, cell, aim.x, aim.y);
        else miss(team, cell, origin.x() + turret.range() * Math.cos(turret.direction),
                origin.y() + turret.range() * Math.sin(turret.direction));
    }

    private void miss(int team, int cell, double x, double y) {
        if (shots.size() >= TEAMS * CELLS.size()) return;
        Cell origin = CELLS.get(cell);
        double angle = Math.atan2(y - origin.y(), x - origin.x());
        double distance = Math.hypot(x - origin.x(), y - origin.y());
        shots.add(new Shot(team, cell, -2, origin.x() + distance * Math.cos(angle + .35),
                origin.y() + distance * Math.sin(angle + .35), tick, 0, List.of(), null, null));
    }

    private void fight(int team, Lane lane) {
        boolean occupied = false;
        for (int slot = 0; slot < lane.size; slot++) {
            Creep creep = lane.enemies[slot];
            if (creep == null || creep.spawnedAt == tick) continue;
            if (creep.ghostUntil != 0) {
                if (tick >= creep.ghostUntil) {
                    lane.enemies[slot] = null;
                    lane.occupiedSlots--;
                } else {
                    Knot from = creep.route.getFirst(), goal = creep.route.getLast();
                    double progress = (double) (tick - creep.spawnedAt) / (creep.ghostUntil - creep.spawnedAt);
                    creep.x = from.x() + (goal.x() - from.x()) * progress;
                    creep.y = from.y() + (goal.y() - from.y()) * progress;
                }
                continue;
            }
            if (creep.linkUntil != 0) {
                if (tick < creep.linkUntil) continue;
                unlink(creep);
                creep.linkUntil = 0;
                creep.hp = creep.maxHp() * .5;
                if (creep.attackAt != 0) creep.attackAt = tick + creep.type.attackTicks();
            }
            if (creep.mutation != null) creep.speedFactor = speed(creep, lane, tick);
            if (creep.napalm != null) creep.napalm.expire(tick);
            creep.honeySpeed = lane.casts.isEmpty() || creep.ignoresAreaSlow(tick) ? 1 :
                    honeyFactor(lane, creep, tick, 1 - content.balance().items().honeySlow() / 100.0);
            if (tick <= lane.smokeUntil && !creep.ignoresAreaSlow(tick))
                creep.honeySpeed *= 1 - content.balance().items().cigarSlow() / 100.0;
            creep.carried = creep.attackAt == 0 && lane.elementals.carries(creep, tick);
            if (lane.chrono() && !creep.controlImmune(tick) && !creep.ignoresAreaSlow(tick) && creep.unit != VadimUnit.DRONE
                    && creep.distance() >= corridor(creep.routeIndex))
                creep.honeySpeed *= reduce(lane.defender.s.corridorSlow());
            if (!lane.baits.isEmpty() || creep.diverted) DefenseBait.attract(creep, lane, tick);
            creep.advance(tick, lane.walls);
            if (creep.elemental != null) dirty |= lane.elementals.cast(creep, lane, tick, random);
            if (creep.model == EnemyType.NSVI_ZHABYCH) {
                int age = tick - creep.spawnedAt;
                if (age % (20 * 60) == 0) markTowers(lane, creep.id);
                if (age % (10 * 60) == 0 && lane.occupiedSlots < Lane.CAPACITY) {
                    lane.occupiedSlots++;
                    lane.launches.add(creep.ghost(tick, lane.nextId++));
                    creep.ward(tick);
                }
            }
            if (creep.model == EnemyType.RITA && (tick - creep.spawnedAt) % 600 == 0) {
                int cell = nearestTower(lane, creep);
                if (cell >= 0) {
                    lane.beer.launch(creep, cell, tick);
                    dirty = true;
                }
            }
            if (creep.model == EnemyType.VADIM_UA && creep.unit == null) {
                int age = tick - creep.spawnedAt;
                if (age % (3 * 60) == 0) lane.launch(creep, tick, VadimUnit.DRONE);
                if (age % (5 * 60) == 0) lane.launch(creep, tick, VadimUnit.EGG);
            }
            if (creep.boss(Element.ELECTRIC) && (tick - creep.spawnedAt) % 600 == 0)
                laser(lane, creep);
            if (creep.targetable(tick)) occupied = true;
        }
        if (lane.mercs.count > 0) lane.mercs.act(this, team, lane, content.balance());
        lane.beer.step(tick);
        dirty |= lane.elementals.step(lane, tick);
        // Defer compaction until every existing enemy has moved exactly once.
        if (!lane.launches.isEmpty()) {
            lane.makeRoom(lane.launches.size());
            for (Creep unit : lane.launches) lane.enemies[lane.size++] = unit;
            lane.launches.clear();
        }
        if (!lane.casts.isEmpty()) {
            lane.casts.removeIf(cast -> cast.until() <= tick);
            DefenseItems.impacts(this, team, lane, content.balance().items());
        }
        // Death pulses must see the current positions of later spawns too.
        // Index invulnerable targets once after launch compaction. Slots stay fixed through tower fire.
        lane.ghostSlots.clear();
        for (int slot = 0; slot < lane.size; slot++) {
            Creep creep = lane.enemies[slot];
            if (creep == null) continue;
            if (creep.ghostUntil != 0) {
                lane.ghostSlots.set(slot);
                occupied = true;
                continue;
            }
            if (creep.nextBurn == tick) {
                creep.nextBurn += 60;
                double paid = hit(team, lane, slot, burnDamage(lane, creep), creep.burnElement, creep.burnOwner);
                if (paid > 0) recordShot(team, creep, paid);
                resolveShards(team, lane);
            }
            if (creep.burnUntil == tick) creep.nextBurn = 0;
        }
        resolveFloods(team, lane);
        lane.fields.step(this, team, lane, content.balance());

        for (int i = 0; i < lane.towers.length; i++) {
            Turret turret = lane.towers[i];
            if (turret == null) continue;
            int first = shots.size();
            if (turret.updateAt == tick) {
                turret.disable(tick, 300);
                turret.updateAt = 0;
                dirty = true;
            }
            if (turret.beamAt == tick) {
                turret.disable(tick, BEAM_LOCK);
                dirty = true;
            } else if (turret.beamAt != 0 && tick == turret.beamAt + BEAM_LOCK) {
                turret.beamAt = 0;
                dirty = true;
            }
            fire(team, lane, i, turret, occupied);
            if (turret.logicUntil == 0) continue;
            for (int j = first; j < shots.size(); j++)
                if (shots.get(j).cell == i) shots.set(j, shots.get(j).withLogic(turret.logic));
        }
        strikeGoal(team, lane);
    }

    // Each shot settles its own damage factor before any direct, splash or lingering effect reads it.
    private void rollLogic(Turret turret) {
        if (turret.logicUntil == 0) return;
        var s = content.balance().items();
        turret.logic = random.nextInt(100) < s.logicChance() ? s.logicMultiplier() : 0;
    }

    private void fire(int team, Lane lane, int i, Turret turret, boolean occupied) {
        Cell cell = CELLS.get(i);
        if (turret.readyAt > tick - 1) {
            double rate = turret.talents.speed(turret, cell, tick) * turret.injection * turret.reloadPower(tick) * (chilled(lane, cell) ? .5 : 1);
            turret.readyAt += 1 - rate;
            // Repeated fractional delays can land just above an exact firing tick.
            if (Math.abs(turret.readyAt - tick) < 1e-7) turret.readyAt = tick;
            // Boosted reloads may overshoot by several base ticks. Carry that progress only on this tick.
            if (turret.readyAt <= tick) turret.readyTick = tick;
        }
        if (turret.injectionUntil != 0 && turret.injectionUntil <= tick) {
            turret.injectionUntil = 0;
            turret.injection = 1;
            dirty = true;
        }
        if (turret.logicUntil != 0 && turret.logicUntil <= tick) {
            turret.logicUntil = 0;
            turret.logic = 1;
            dirty = true;
        }
        if (turret.weakness != null && turret.weakness.until() <= tick) {
            turret.weakness = null;
            dirty = true;
        }
        if (turret.disabledUntil > tick || turret.coolUntil > tick) return;
        boolean ready = turret.readyAt <= tick;
        boolean drunk = lane.beer.covers(i, tick);
        if (!ready && turret.type.dual() != Dual.HYDROCANNON
                && !(turret.type.dual() == Dual.FLAMETHROWER && turret.streamTick == tick - 1)) return;
        if (turret.talents.branch != null) {
            Member owner = members.get(turret.owner);
            turret.talentPower = turret.talents.power(owner, turret, cell);
            turret.capital = turret.talents.capital(owner.gold);
        } else turret.talentPower = 1;
        if (tick < lane.boostUntil) turret.talentPower *= boost(lane.defender.s.teamDamage());
        int ghost = lane.ghostSlots.isEmpty() ? -1 : nearestGhost(lane, cell, turret.range());
        int forced = lane.mercs.count == 0 ? -1 : lane.mercs.taunt(lane, cell, tick);
        if (forced >= 0) ghost = forced;
        if (turret.manualAim()) {
            var tier = content.balance().dual().get(turret.type.dual()).get(turret.level - 1);
            if (ready) {
                turret.reload(tick);
                rollLogic(turret);
            }
            if (ghost >= 0) {
                Creep aim = lane.enemies[ghost];
                turret.streamDirection = Math.atan2(aim.y - cell.y(), aim.x - cell.x());
                turret.missedStream = false;
            } else if (!drunk) {
                turret.streamDirection = turret.direction;
                turret.missedStream = false;
            } else if (ready) {
                int slot = selectTarget(lane, cell, turret, true, true);
                Creep aim = slot < 0 ? null : lane.enemies[slot];
                turret.streamDirection = aim == null ? turret.direction : Math.atan2(aim.y - cell.y(), aim.x - cell.x());
                turret.missedStream = random.nextBoolean();
                if (turret.missedStream) miss(team, i, turret, aim);
            }
            if (turret.missedStream) return;
            var sword = lane.elementals.guarding(i, Math.cos(turret.streamDirection), Math.sin(turret.streamDirection));
            if (sword != null) {
                if (ready) strikeSword(team, lane, i, turret, sword);
                return;
            }
            if (ready) dirty |= lane.elementals.pierce(i, turret.streamDirection, turret.range(), tier.effectRadius());
            DefenseEngineer.fireLine(this, team, lane, i, turret, tier, ready, (int) Math.round(content.balance().engineerSkills().pushDistance().get(turret.level - 1)
                    * (turret.talents.path == CHRONOMANCER ? boost(turret.talents.s.pushPower()) : 1)));
            resolveShards(team, lane);
            return;
        }
        if (turret.type.dual() == Dual.MINT && turret.pendingPools == 0) return;
        boolean stream = turret.type.dual() == Dual.FLAMETHROWER;
        if (!occupied && !lane.elementals.hasSwords()) return;
        int target = ghost >= 0 ? ghost : selectTarget(lane, cell, turret, drunk, ready);
        if (!drunk && ghost < 0) turret.locked = null;
        turret.beerTarget = null;
        if (target < 0) {
            var idle = ready && turret.type.dual() != Dual.MINT ? lane.elementals.target(i, turret.range()) : null;
            if (idle == null) return;
            turret.reload(tick);
            rollLogic(turret);
            if (drunk && random.nextBoolean()) miss(team, i, idle.x(), idle.y());
            else strikeSword(team, lane, i, turret, idle);
            return;
        }
        Creep creep = lane.enemies[target];
        // A Mint keeps its pool until the enemy leaves the covered side.
        var sword = lane.elementals.guarding(i, creep.x - cell.x(), creep.y - cell.y());
        if (sword != null && (!ready || turret.type.dual() == Dual.MINT)) return;
        if (drunk && stream) turret.beerTarget = creep;
        if (!drunk && ghost < 0 && turret.targeting == Targeting.FIRST) turret.locked = creep;
        if (ready) {
            turret.reload(tick);
            rollLogic(turret);
            if (drunk && ghost < 0 && random.nextBoolean()) {
                if (turret.type.dual() == Dual.MINT) {
                    turret.pendingPools--;
                    dirty = true;
                }
                if (stream && sword == null) DefenseEngineer.attack(this, team, lane, i, target, turret, content.balance(), false);
                miss(team, i, turret, creep);
                return;
            }
        }
        if (sword != null) {
            strikeSword(team, lane, i, turret, sword);
            return;
        }
        if (turret.legendary() && (turret.type.element() == Element.PHYSICAL || turret.type.element() == Element.NEUTRAL)) {
            volley(team, lane, i, target, turret);
            resolveShards(team, lane);
            return;
        }
        // Streams and Mint pools are continuous damage, so knives only stop the remaining towers.
        if (!stream && turret.type.dual() != Dual.MINT && creep.parry()) {
            blocked(team, i, turret, creep.id, creep.x, creep.y);
            return;
        }
        // Secondary kills can weaken the firing tower. Use one damage value for the whole shot.
        if (stream || turret.type.dual() == Dual.CRYOCANNON
                || turret.type.basic() && turret.type.element() == Element.PHYSICAL) {
            DefenseEngineer.attack(this, team, lane, i, target, turret, content.balance(), ready);
            resolveShards(team, lane);
            return;
        }
        if (turret.type.synthesizer()) {
            DefenseResonance.attack(this, team, lane, i, target, turret, content.balance().synthesizer().get(turret.level - 1));
            resolveShards(team, lane);
            return;
        }
        if (turret.type.dual() != null || turret.type.triple() != null) {
            comboAttack(team, lane, i, target, turret, creep);
            resolveShards(team, lane);
            return;
        }
        double baseDamage = turret.direct(content.balance()) * turret.damagePower();
        List<Link> links = turret.type.basic() ? skill(team, lane, target, turret, creep, baseDamage) : List.of();
        double x = creep.x, y = creep.y;
        double damage = baseDamage * turret.talents.affinity(turret.type.element(), lane.multiplier(turret.type.element(), creep.type.element()));
        Cell origin = CELLS.get(i);
        double paid = hit(team, lane, target, damage, turret.type.element(), turret.owner, origin.x(), origin.y());
        resolveShards(team, lane);
        if (shots.size() < TEAMS * CELLS.size())
            shots.add(new Shot(team, i, creep.id, x, y, tick, paid, links, null, null));
    }

    private void volley(int team, Lane lane, int cell, int target, Turret t) {
        boolean gun = t.type.element() == Element.PHYSICAL;
        int count = gun ? t.talents.s.gunTargets() : t.talents.s.markTargets();
        Cell origin = CELLS.get(cell);
        int[] slots = closest(lane, lane.enemies[target], origin.x(), origin.y(), t.range(), count - 1);
        for (int n = -1; n < slots.length; n++) {
            int slot = n < 0 ? target : slots[n];
            if (slot < 0) break;
            Creep c = lane.enemies[slot];
            if (c == null || !c.targetable(tick)) continue;
            var sword = lane.elementals.guarding(cell, c.x - origin.x(), c.y - origin.y());
            if (sword != null) strikeSword(team, lane, cell, t, sword);
            else if (c.parry()) blocked(team, cell, t, c.id, c.x, c.y);
            else if (gun) DefenseEngineer.attack(this, team, lane, cell, slot, t, content.balance(), true);
            else {
                DefenseAlchemy.mark(c, tick, t.owner, 4, t.talents.s.markPower());
                double damage = t.direct(content.balance()) * t.damagePower() * lane.multiplier(Element.NEUTRAL, c.type.element());
                double paid = hit(team, lane, slot, damage, Element.NEUTRAL, t.owner, origin.x(), origin.y());
                if (shots.size() < TEAMS * CELLS.size())
                    shots.add(new Shot(team, cell, c.id, c.x, c.y, tick, paid, List.of(), null, null));
            }
        }
    }

    private void strikeSword(int team, Lane lane, int cell, Turret turret, DefenseElementals.Sword sword) {
        lane.elementals.strike(sword);
        dirty = true;
        blocked(team, cell, turret, -1, sword.x(), sword.y());
    }

    private void blocked(int team, int cell, Turret turret, int target, double x, double y) {
        boolean hot = turret.type.dual() == Dual.THERMAL && turret.hot;
        if (turret.type.dual() == Dual.THERMAL) turret.hot = !turret.hot;
        if (shots.size() < TEAMS * CELLS.size())
            shots.add(new Shot(team, cell, target, x, y, tick, 0, List.of(), null, null,
                    hot, 0, 0, null, turret.type.synthesizer() ? turret.phase : null, false));
    }

    private void strikeGoal(int team, Lane lane) {
        for (int slot = 0; slot < lane.size; slot++) {
            Creep creep = lane.enemies[slot];
            if (creep != null && (creep.unit == VadimUnit.DRONE || creep.is(BUS) && creep.reachedDoor)) {
                if (creep.attackAt == 0 && creep.route.getLast().distance() > 0) continue;
                lane.enemies[slot] = null;
                if (creep.is(BUS)) lane.mercs.fallen(this, team, lane, creep);
                else lane.occupiedSlots--;
                if (shots.size() < TEAMS * CELLS.size())
                    shots.add(new Shot(team, -1, creep.id, creep.x, creep.y, tick, 0, List.of(), null, null,
                            false, 110, 0, null, Element.FIRE, false));
                dirty = true;
                if (lane.strike(1, tick, wave)) { lane.eliminate(); break; }
                continue;
            }
            if (creep == null || !creep.targetable(tick)) continue;
            if (creep.diverted) {
                dirty |= DefenseBait.strike(creep, tick);
                continue;
            }
            if (creep.history != null) {
                // Low HP can persist until the cooldown expires without another hit.
                creep.history.rewindIfReady(creep, tick);
                creep.history.remember(creep, tick);
            }
            if (creep.attackAt == 0) continue;
            if (creep.stunUntil > tick || creep.frozenUntil > tick) { creep.attackAt++; continue; }
            if (tick < creep.attackAt) continue;
            creep.attackAt = tick + creep.type.attackTicks();
            dirty = true;
            if (creep.wall != null) lane.strike(creep.wall, creep.strikeDamage(creep.type.damage()));
            else if (lane.strike(creep.strikeDamage(creep.type.damage() * (creep.mutation == BERSERK ? 2 : 1)), tick, wave)) { lane.eliminate(); break; }
        }
    }

    private void comboAttack(int team, Lane lane, int cell, int target, Turret turret, Creep creep) {
        Dual type = turret.type.dual();
        Triple triple = turret.type.triple();
        var tier = (type != null ? content.balance().dual().get(type) : content.balance().triple().get(triple))
                .get(turret.level - 1);
        double x = creep.x, y = creep.y, power = turret.damagePower();
        Element element = turret.type.element();
        double damage = tier.damage(), maxHpDamage = 0;
        int burst = 0;
        int stage = 0;
        List<Link> links = List.of();
        if (triple != null) switch (triple) {
            case INSTABILITY -> {
                if (creep.warded(tick)) break;
                if (creep.slowUntil <= tick) creep.cascade = 0;
                if (creep.cascade == 2 && creep.nextBurn == 0) creep.cascade = 1;
                stage = ++creep.cascade;
                if (stage == 1) creep.slow(tick, turret.talents.slow(180), slowPercent(Slowing.INSTABILITY, turret.level));
                else if (stage == 2) burn(creep, tier.burnDamage() * power, turret.owner, element);
                else {
                    creep.cascade = 0;
                    burst = tier.effectRadius();
                    damage += tier.skillDamage();
                    explode(team, lane, creep, tier, turret.owner, power, true);
                }
            }
            case GEYSER -> {
                if (!creep.warded(tick))
                    creep.shell = new Shell(tier.effectRadius(), tier.skillDamage() * power, turret.owner, element);
            }
            case CYCLONE -> lane.fields.place(team, cell, triple, creep, tier, turret.owner, power, tick)
                    .slow = slowPercent(Slowing.CYCLONE, turret.level);
            case ION -> lane.fields.place(team, cell, triple, creep, tier, turret.owner, power, tick);
        }
        else switch (type) {
            case THERMAL -> {
                element = turret.hot ? Element.FIRE : Element.FROST;
                turret.hot = !turret.hot;
                if (!creep.warded(tick) && creep.thermalHit(tick, element)) {
                    maxHpDamage = creep.maxHp() * tier.skillDamage() / 100;
                    if (creep.bossWave || creep.elemental != null) maxHpDamage *= 0.5;
                    burst = 90;
                }
            }
            case SUPERCONDUCTOR -> {
                creep.slow(tick, turret.talents.slow(180), slowPercent(Slowing.SUPERCONDUCTOR, turret.level));
                if (!creep.warded(tick) && ++creep.charge == 4) {
                    creep.charge = 0;
                    creep.stun(tick, 90);
                    damage += tier.skillDamage();
                    burst = 70;
                }
            }
            case PLASMA -> {
                if (!creep.warded(tick) && ++creep.plasma == 5) {
                    creep.plasma = 0;
                    damage += tier.skillDamage();
                    burst = tier.effectRadius();
                    explode(team, lane, creep, tier, turret.owner, power, false);
                }
            }
            case CRUCIBLE -> {
                burst = tier.effectRadius();
                DefenseAlchemy.igniteArea(this, lane, creep, tier, turret, power);
            }
            case STATUE -> DefenseAlchemy.gild(creep, tick, turret.owner, tier, power, turret.level,
                    slowPercent(Slowing.STATUE, turret.level));
            case ELECTROLYSIS -> links = DefenseResonance.chain(this, team, lane, creep, tier.effectRadius(),
                    damage * power, turret);
            case MINT -> {
                turret.pendingPools--;
                dirty = true;
                var pool = lane.fields.place(team, cell, type, creep, tier, turret.owner, power, tick);
                pool.until = tick + content.balance().mintPool().durationSeconds() * 60;
                if (shots.size() < TEAMS * CELLS.size())
                    shots.add(new Shot(team, cell, -1, x, y, tick, 0, List.of(), null, null));
                return;
            }
            case TIDE -> lane.fields.place(team, cell, type, creep, tier, turret.owner, power, tick)
                    .slow = slowPercent(Slowing.TIDE, turret.level);
            case STORM, STEAM, ACID -> lane.fields.place(team, cell, type, creep, tier, turret.owner, power, tick);
        }
        double total = power * (damage * turret.talents.affinity(element, lane.multiplier(element, creep.type.element()))
                + maxHpDamage / turret.capital);
        Cell origin = CELLS.get(cell);
        double paid = hit(team, lane, target, total, element, turret.owner, origin.x(), origin.y());
        if (shots.size() < TEAMS * CELLS.size())
            shots.add(new Shot(team, cell, creep.id, x, y, tick, paid, links, null, null,
                    type == Dual.THERMAL && element == Element.FIRE, burst, stage, null, null, false));
    }

    private void explode(int team, Lane lane, Creep center, DefenseBalance.ComboLevel tier,
                         int owner, double power, boolean cascade) {
        center.stun(tick, 60);
        for (int slot = 0; slot < lane.size; slot++) {
            Creep other = lane.enemies[slot];
            if (other == null || other == center || !other.targetable(tick)) continue;
            double dx = other.x - center.x, dy = other.y - center.y;
            if (dx * dx + dy * dy > tier.effectRadius() * tier.effectRadius()) continue;
            if (cascade) other.stun(tick, 60);
            else burn(other, tier.burnDamage() * power, owner, Element.ELECTRIC);
            secondaryHit(team, lane, slot, tier.skillDamage() * power, Element.ELECTRIC, owner, center.x, center.y);
        }
    }

    private List<Link> skill(int team, Lane lane, int target, Turret turret, Creep creep, double baseDamage) {
        DefenseBalance balance = content.balance();
        int index = turret.level - 1;
        switch (turret.type.element()) {
            case NEUTRAL -> DefenseAlchemy.mark(creep, tick, turret.owner, turret.level);
            case FIRE -> {
                if (turret.fireHits.get(target)) ignite(lane, creep, turret);
                else turret.fireHits.set(target);
            }
            case WATER -> {
                int radius = balance.water().get(index).effectRadius();
                var s = turret.talents.s;
                int count = turret.legendary() ? s.floodCount() : 1;
                int delay = turret.legendary() ? (int) Math.round(s.floodDelay() * .06) : 30;
                double damage = baseDamage * (turret.legendary() ? s.floodDamage() : balance.floodPercent()) / 100;
                for (int i = 1; i <= count; i++)
                    lane.floods.add(new Flood(tick + delay * i, lane.floodOrder++, creep.x, creep.y, radius, damage, turret.owner));
            }
            case ELECTRIC, FROST -> {
                boolean stun = turret.type.element() == Element.ELECTRIC;
                int radius = (stun ? balance.electric() : balance.frost()).get(index).effectRadius();
                if (stun) creep.stun(tick);
                else chill(creep, turret);
                return strikeNeighbors(team, lane, creep, radius, turret, stun, baseDamage);
            }
        }
        return List.of();
    }

    private void resolveFloods(int team, Lane lane) {
        while (!lane.floods.isEmpty() && lane.floods.peek().due <= tick) {
            Flood flood = lane.floods.remove();
            if (shots.size() < TEAMS * CELLS.size())
                shots.add(new Shot(team, -1, -1, flood.x, flood.y, tick, 0, List.of(), flood.radius, null));
            for (int slot = 0; slot < lane.size; slot++) {
                Creep c = lane.enemies[slot];
                if (c == null || !c.targetable(tick)) continue;
                double dx = c.x - flood.x, dy = c.y - flood.y;
                if (dx * dx + dy * dy <= flood.radius * flood.radius)
                    secondaryHit(team, lane, slot, flood.damage, Element.WATER, flood.owner, flood.x, flood.y);
            }
            resolveShards(team, lane);
        }
    }

    private void chill(Creep c, Turret t) {
        if (t.legendary()) c.slow(tick, 180, t.talents.s.frostSlow());
        else c.slow(tick, t.talents.slow(180), slowPercent(Slowing.FROST, t.level));
    }

    // Stable insertion keeps spawn order on ties without sorting the entire lane.
    private int[] closest(Lane lane, Creep except, double x, double y, int radius, int count) {
        int[] slots = new int[count];
        Arrays.fill(slots, -1);
        if (count == 0) return slots;
        double[] distances = new double[count];
        for (int i = 0; i < lane.size; i++) {
            Creep c = lane.enemies[i];
            if (c == null || c == except || !c.targetable(tick)) continue;
            double dx = c.x - x, dy = c.y - y, d = dx * dx + dy * dy;
            int k = count - 1;
            if (d > radius * radius || slots[k] >= 0 && distances[k] <= d) continue;
            while (k > 0 && (slots[k - 1] < 0 || distances[k - 1] > d)) {
                distances[k] = distances[k - 1];
                slots[k] = slots[k - 1];
                k--;
            }
            slots[k] = i;
            distances[k] = d;
        }
        return slots;
    }

    private List<Link> strikeNeighbors(int team, Lane lane, Creep center, int radius, Turret turret, boolean stun,
                                       double baseDamage) {
        int count = !turret.legendary() ? 2 : stun ? turret.talents.s.electricTargets() - 1 : turret.talents.s.frostBounces();
        if (turret.legendary() && stun) radius = WIDTH + HEIGHT;
        int[] slots = closest(lane, center, center.x, center.y, radius, count);
        if (slots.length == 0 || slots[0] < 0) return List.of();
        int damagePercent = stun ? 30 : content.balance().bouncePercent();
        double damage = baseDamage * damagePercent / 100.0;
        List<Link> links = new ArrayList<>(2);
        for (int slot : slots) {
            if (slot < 0) continue;
            Creep c = lane.enemies[slot];
            if (c == null || !c.targetable(tick)) continue;
            links.add(new Link(c.id, c.x, c.y));
            if (c.parry()) continue;
            if (stun) c.stun(tick);
            else chill(c, turret);
            secondaryHit(team, lane, slot, damage, turret.type.element(), turret.owner, center.x, center.y);
        }
        return links;
    }

    /** The origin is where this effect started: a tower, blast center, field center or previous chain victim. */
    void secondaryHit(int team, Lane lane, int slot, double damage, Element element, int owner,
                      double fromX, double fromY) {
        secondaryHit(team, lane, slot, damage, element, owner, fromX, fromY, 0);
    }

    void secondaryHit(int team, Lane lane, int slot, double damage, Element element, int owner,
                      double fromX, double fromY, int napalmPercent) {
        Creep c = lane.enemies[slot];
        double factor = lane.multiplier(element, c.type.element());
        Member source = members.get(owner);
        if (source != null) factor = source.talents.affinity(element, factor);
        double paid = hit(team, lane, slot, damage * factor, element, owner, fromX, fromY, napalmPercent);
        if (paid > 0) recordShot(team, c, paid);
    }

    double chaosBurn() { return content.balance().fire().getLast().burnDamage(); }

    void effectHit(int team, Lane lane, int slot, double damage, Element element, int owner, double x, double y) {
        Creep c = lane.enemies[slot];
        double paid = hit(team, lane, slot, damage, element, owner, x, y, -1);
        if (paid > 0) recordShot(team, c, paid);
    }

    /** Damage without a direction, such as burning. */
    double hit(int team, Lane lane, int slot, double damage, Element element, int owner) {
        Creep c = lane.enemies[slot];
        return hit(team, lane, slot, damage, element, owner, c.x, c.y);
    }

    double hit(int team, Lane lane, int slot, double damage, Element element, int owner, double fromX, double fromY) {
        return hit(team, lane, slot, damage, element, owner, fromX, fromY, 0);
    }

    private double hit(int team, Lane lane, int slot, double damage, Element element, int owner,
                       double fromX, double fromY, int napalmPercent) {
        Creep c = lane.enemies[slot];
        // A previous bounce or splash can kill the primary target through shared damage.
        if (c == null || c.linkUntil != 0 || c.hp <= 0 || c.invulnerable(tick)) return 0;
        Member attacker = members.get(owner);
        boolean towerHit = napalmPercent >= 0;
        if (towerHit && attacker != null) {
            damage *= attacker.talents.prey(c);
            if (lane.hunter != null && lane.hunter.hunting(c, tick)) damage *= boost(lane.hunter.s.huntDamage());
        }
        if (c.vulnerableUntil > tick) damage *= boost(c.vulnerablePercent);
        damage *= c.shellFactor(fromX, fromY);
        Shell shell = c.shell;
        double x = c.x, y = c.y;
        boolean shatter = shell != null && element == Element.ELECTRIC && damage > 0;
        if (c.mentor != null && damage > 0) {
            var skills = content.balance().mentorSkills();
            damage = c.mentor.adapt(element, damage, tick, skills.hits(), skills.resistancePercent(),
                    skills.capPercent(), skills.resistanceSeconds());
            if (damage > 0 && tick >= c.mentor.pulseReadyAt) mentorPulse(team, lane, c, skills);
        }
        if (!lane.casts.isEmpty() && !c.warded(tick))
            damage *= honeyFactor(lane, c, tick, 1 + content.balance().items().honeyVulnerability() / 100.0);
        if (element == Element.FIRE && c.napalm != null) damage *= 1 + c.napalm.totalPercent / 100.0;
        // The triggering hit uses the previous stacks. Damage reactions may immediately cleanse the new one.
        if (napalmPercent > 0 && damage > 0 && !c.warded(tick)) {
            var skills = content.balance().engineerSkills();
            if (c.napalm == null) c.napalm = new DefenseEngineer.Napalm(skills.napalmMaxStacks());
            c.napalm.add(tick + skills.napalmSeconds() * 60, napalmPercent);
        }
        damage = c.incoming(damage, tick);
        // Armor resolves each projectile or effect once per victim, after the damage bonuses above.
        if (c.boss(Element.PHYSICAL)) damage = Math.min(damage, c.maxHp() * content.balance().armorPercent() / 100);
        if (c.mutation != null && damage > 0) {
            damage = mitigate(c, lane, damage, element, tick);
            if (c.mutation == ONE_FOR_ALL) damage = shareDamage(team, lane, c, damage, attacker);
        }
        if (tick < c.tauntUntil) damage *= .5;
        if (damage > 0 && c.is(MIRROR)) damage = c.merc.resist(damage, element, tick);
        if (c.is(BUS) && !c.unarmored) damage = Math.min(damage, c.maxHp() * .02);
        Creep guard = damage > 0 && lane.mercs.count > 0 ? lane.mercs.guard(c, tick) : null;
        if (guard != null) {
            damage *= .5;
            if (guard.loseHealth(guard.absorb(damage), tick, attacker)) {
                if (guard.shell != null) lane.shards.addLast(new Shatter(guard, guard.x, guard.y, guard.shell));
                for (int i = 0; i < lane.size; i++) if (lane.enemies[i] == guard) {
                    kill(team, lane, i);
                    break;
                }
            }
        }
        if (towerHit && attacker != null && attacker.talents.has(ELEMENTS))
            DefenseChaos.register(this, lane, c, attacker, element, damage);
        boolean dead = c.loseHealth(c.absorb(damage), tick, attacker);
        if (c.is(BUS) && c.hp <= c.maxHp() * .5 + c.maxHp() * 1e-12) c.unarmored = true;
        if (c.is(ZHUKOV)) lane.mercs.shield(lane, c);
        if (dead && futureMentees(c)) dead = false;
        if (shell != null && (dead || shatter)) {
            c.shell = null;
            lane.shards.addLast(new Shatter(c, x, y, shell));
        }
        return dead ? kill(team, lane, slot) : 0;
    }

    private boolean futureMentees(Creep c) {
        if (c.mentor == null || c.mentor.jump != null) return false;
        var skills = content.balance().mentorSkills();
        c.mentor.jump = new Rewind(tick, c.x, c.y);
        c.hp = c.maxHp() * skills.revivePercent() / 100;
        c.travelTenths += skills.jumpTiles() * TILE * 10 / (Engine.DT * c.type.speed());
        c.locate(tick);
        return true;
    }

    // Transfer resolved HP damage once. This isn't another elemental or directional hit.
    private double shareDamage(int team, Lane lane, Creep source, double damage, Member attacker) {
        int count = 0;
        for (int i = 0; i < lane.size; i++) if (shares(source, lane.enemies[i])) count++;
        if (count == 0) return damage;
        double amount = damage / (2 * count);
        for (int i = 0; i < lane.size; i++) {
            Creep other = lane.enemies[i];
            if (!shares(source, other)) continue;
            Shell shell = other.shell;
            if (!other.loseHealth(other.absorb(amount), tick, attacker) || futureMentees(other)) continue;
            if (shell != null) lane.shards.addLast(new Shatter(other, other.x, other.y, shell));
            double paid = kill(team, lane, i);
            if (paid > 0) recordShot(team, other, paid);
        }
        return damage * .5;
    }

    private boolean shares(Creep source, Creep c) {
        return c != null && c != source && c.wave == source.wave && c.mutation == ONE_FOR_ALL
                && c.hp > 0 && !c.invulnerable(tick);
    }

    // Finish a multi-target attack before its secondary deaths can invalidate the selected slots.
    void resolveShards(int team, Lane lane) {
        while (!lane.shards.isEmpty() || !lane.reactions.isEmpty()) {
            if (lane.shards.isEmpty()) {
                DefenseChaos.resolve(this, lane, team, lane.reactions.removeFirst());
                continue;
            }
            var event = lane.shards.removeFirst();
            Shell shell = event.shell;
            if (shots.size() < TEAMS * CELLS.size())
                shots.add(new Shot(team, -1, -1, event.x, event.y, tick, 0, List.of(), null, null,
                        false, 0, 0, shell.radius, shell.element == Element.FROST ? shell.element : null, false));
            for (int i = 0; i < lane.size; i++) {
                Creep c = lane.enemies[i];
                if (c == null || c == event.source || !c.targetable(tick)) continue;
                double dx = c.x - event.x, dy = c.y - event.y;
                if (dx * dx + dy * dy > shell.radius * shell.radius) continue;
                if (shell.percent) effectHit(team, lane, i, shell.damage, shell.element, shell.owner, event.x, event.y);
                else secondaryHit(team, lane, i, shell.damage, shell.element, shell.owner, event.x, event.y);
            }
        }
    }

    private void ignite(Lane lane, Creep target, Turret turret) {
        var level = content.balance().fire().get(turret.legendary() ? 3 : turret.level - 1);
        if (level.burnDamage() == 0) return;
        int radiusSquared = level.burnRadius() * level.burnRadius();
        for (int slot = 0; slot < lane.size; slot++) {
            Creep c = lane.enemies[slot];
            if (c == null || !c.targetable(tick)) continue;
            double dx = target.x - c.x, dy = target.y - c.y;
            if (dx * dx + dy * dy > radiusSquared) continue;
            double power = turret.damagePower() * (turret.legendary() ? turret.talents.s.burnPower() : 1);
            burn(c, level.burnDamage() * power, turret.owner, Element.FIRE);
            if (turret.legendary() && power > 0 && !c.warded(tick)) {
                c.blastOwner = turret.owner;
                c.blastUntil = tick + content.balance().burnSeconds() * 60;
            }
        }
    }

    // Store burns at the normal matchup so lingering ticks follow changes to the lane table.
    private double burnDamage(Lane lane, Creep c) {
        if (c.burnElement == null) return c.burnDamage;
        Element target = c.type.element();
        double factor = lane.multiplier(c.burnElement, target);
        Member source = members.get(c.burnOwner);
        if (source != null) factor = source.talents.affinity(c.burnElement, factor);
        return c.burnDamage * factor / c.burnElement.multiplier(target);
    }

    void burn(Creep c, double base, int owner, Element element) {
        if (base <= 0 || c.warded(tick)) return;
        double damage = base * element.multiplier(c.type.element());
        if (c.nextBurn == 0 || damage > c.burnDamage) {
            c.burnOwner = owner;
            c.burnElement = element;
            c.burnDamage = damage;
        }
        if (c.nextBurn == 0) c.nextBurn = tick + 60;
        Member source = members.get(owner);
        double duration = source != null && source.talents.branch == MAGIC ? boost(source.talents.s.burnDuration()) : 1;
        c.burnUntil = Math.max(c.burnUntil, tick + (int) Math.round(content.balance().burnSeconds() * 60 * duration));
    }

    private double kill(int team, Lane lane, int slot) {
        Creep creep = lane.enemies[slot];
        if (creep.partner != null) {
            Creep partner = creep.partner;
            if (partner.linkUntil == 0) {
                // Keep the reservation and defer rewards and death effects until the pair resolves.
                creep.hp = 0;
                creep.clearEffects(tick);
                creep.linkUntil = tick + 360;
                return 0;
            }
            if (creep.type.offspring() > 0) creep.pairSplit = true;
            unlink(creep);
            for (int i = 0; i < lane.size; i++) if (lane.enemies[i] == partner) {
                double paid = kill(team, lane, i);
                if (paid > 0) recordShot(team, partner, paid);
                break;
            }
        }
        lane.enemies[slot] = null;
        if (creep.boss(Element.FROST)) lane.chillers.remove(creep);
        if (creep.blastUntil != 0 && creep.blastUntil >= tick) {
            var s = content.balance().talents();
            lane.shards.addLast(new Shatter(creep, creep.x, creep.y,
                    new Shell(s.deathRadius(), creep.maxHp() * s.deathBlast() / 100, creep.blastOwner, Element.FIRE, true)));
        }
        if (lane.hunter != null && lane.hunter.hunting(creep, tick)) {
            var hunter = lane.hunter;
            hunter.huntUntil = 0;
            hunter.readyAt = Math.max(tick, hunter.readyAt - (int) Math.round(hunter.s.huntCooldown() * .6 * hunter.s.huntRefund()));
            dirty = true;
        }
        lane.fields.death(creep, tick, content.balance().tripleSkills());
        lane.elementals.fallen(creep, tick);
        DefenseAlchemy.death(this, team, lane, creep);
        for (int i = 0; i < lane.size; i++) if (lane.enemies[i] != null) lane.enemies[i].feast(creep);
        if (creep.merc != null || creep.infected) lane.mercs.fallen(this, team, lane, creep);
        if (creep.merc != null) return 0;
        if (lane.has(KINSHIP)) strengthen(lane, creep);
        if (creep.summon != null) {
            lane.bosses.remove(creep);
            if (lane.hunter != null) lane.hunter.elementalKills++;
            Member summoner = members.get(creep.summon.owner);
            if (summoner != null) {
                summoner.summoned.remove(creep.summon.element);
                summoner.unlocked.add(creep.summon.element);
            }
            dirty = true;
            return 0;
        }
        if (creep.mutation == EMP) {
            int cell = nearestTower(lane, creep);
            if (cell >= 0) charge(lane.towers[cell], tick);
        }
        if (creep.model == EnemyType.NIKON) {
            for (int i = 0; i < lane.towers.length; i++) {
                Turret turret = lane.towers[i];
                if (turret == null) continue;
                Cell cell = CELLS.get(i);
                double dx = creep.x - cell.x(), dy = creep.y - cell.y();
                if (dx * dx + dy * dy > Weakness.RADIUS * Weakness.RADIUS) continue;
                turret.weaken(tick);
            }
        }
        if (creep.model == EnemyType.NSVI_ZHABYCH) {
            for (Turret turret : lane.towers)
                if (turret != null && turret.markedBy != null) turret.markedBy.remove(creep.id);
        }
        if (creep.model == EnemyType.MENTOR) {
            for (Creep ally : lane.enemies) {
                if (ally == null || !ally.targetable(tick)) continue;
                double dx = creep.x - ally.x, dy = creep.y - ally.y;
                if (dx * dx + dy * dy <= TILE * TILE)
                    ally.hp = Math.min(ally.maxHp(), ally.hp + ally.maxHp() * .2);
            }
            if (shots.size() < TEAMS * CELLS.size())
                shots.add(new Shot(team, -1, creep.id, creep.x, creep.y, tick, 0, List.of(), null, TILE));
        }
        if (creep.child == 0 && !creep.echo && !creep.general
                && (creep.type.offspring() > 0 || creep.mutation == MATRYOSHKA)) lane.splits.add(creep);
        else lane.occupiedSlots--;
        if (creep.unit != null || creep.echo) return 0;
        if (creep.mutation != null && !lane.effects.isEmpty())
            lane.effects.computeIfPresent(creep.mutation, (key, left) -> left == 1 ? null : left - 1);
        if (spawnAt == 0 && creep.wave == wave) lane.kills++;
        Integer remaining = lane.bossKillsLeft.get(creep.wave);
        if (remaining != null) {
            if (remaining > 1) lane.bossKillsLeft.put(creep.wave, remaining - 1);
            else {
                lane.bossKillsLeft.remove(creep.wave);
                for (Member player : members.values()) if (player.team == team) player.items.cleared(random);
            }
        }
        dirty = true;
        if (creep.bounty == 0) return 0;
        double reward = creep.bounty * (creep.mutation == GOLD_RUSH ? 2 : 1)
                * (lane.roadmapActive ? content.balance().items().roadmapMultiplier() : 1);
        return payTeam(team, lane.mercs.tax(creep, reward));
    }

    double payTeam(int team, double reward) {
        if (reward <= 0 || lanes[team].hp <= 0) return 0;
        dirty = true;
        double share = reward / count(team);
        for (Member player : members.values()) if (player.team == team) player.earn(share * (player.talents.branch == ECONOMY ? boost(player.talents.s.killGold()) : 1));
        return share;
    }

    private void recordShot(int team, Creep creep, double paid) {
        if (shots.size() < TEAMS * CELLS.size())
            shots.add(new Shot(team, -1, creep.id, creep.x, creep.y, tick, paid, List.of(), null, null));
    }

    private Lane firstClear;

    private void checkWave() {
        boolean alive = false, cleared = false, allSpawned = true, pendingSpecial = false;
        for (Lane lane : lanes) {
            if (lane.hp <= 0) continue;
            alive = true;
            if (spawnAt == 0 && !lane.finished(currentWave)) {
                allSpawned = false;
                pendingSpecial |= currentWave.boss() || lane.doubled || mutation != null;
            }
            if (lane.kills == lane.waveSize && spawnAt == 0) {
                if (firstClear == null) firstClear = lane;
                cleared = true;
            }
        }
        if (!alive) {
            defeat();
            return;
        }
        if (spawnAt != 0) return;
        if (waveEndsAt == 0 && allSpawned) {
            waveEndsAt = tick + AFTER_LAST_SPAWN_TICKS;
            dirty = true;
        }
        if (cleared && !pendingSpecial || (waveEndsAt != 0 && tick >= waveEndsAt)) {
            for (Lane lane : lanes) if (lane.hp > 0) {
                var bank = lane.mercs;
                bank.tapes = Math.min(500, bank.tapes + 50 + (firstClear == lane ? 20 : 0) + (bank.damaged ? 0 : 10));
            }
            for (Member m : members.values()) if (active(m)) m.survivedWaves = wave;
            firstClear = null;
            waveEndsAt = 0;
            currentWave = content.wave().apply(wave + 1);
            mutation = nextMutation;
            nextMutation = roll(wave + 2, content.wave().apply(wave + 2), random);
            spawnAt = tick + BREAK_TICKS;
            dirty = true;
        }
    }

    // Only structural changes require the roster, economy and built cells.
    record Player(int id, String name, boolean online, int team, int gold, double interest, DefenseClass flyClass, int charges,
                  int orbPurchases, Set<Element> unlocked, Set<Element> summoned, List<Item> inventory,
                  int interestStart, int interestTicks, int interestPercent, double discount,
                  @JsonInclude(JsonInclude.Include.NON_EMPTY) Set<Item> locked,
                  @JsonInclude(JsonInclude.Include.NON_EMPTY) Set<Integer> lockedContracts,
                  @JsonInclude(JsonInclude.Include.NON_EMPTY) Map<Reward, Integer> cooldowns,
                  @JsonInclude(JsonInclude.Include.NON_EMPTY) List<Reward> offer,
                  @JsonInclude(JsonInclude.Include.NON_NULL) Spin spin,
                  @JsonInclude(JsonInclude.Include.NON_NULL) DefenseTalents.State talents) {}
    record Building(int cell, String type, int level, int owner, double refund,
                    @JsonInclude(JsonInclude.Include.NON_NULL) Targeting targeting,
                    @JsonInclude(JsonInclude.Include.NON_NULL) Double direction,
                    @JsonInclude(JsonInclude.Include.NON_DEFAULT) int empCharges,
                    @JsonInclude(JsonInclude.Include.NON_DEFAULT) int disabledUntil,
                    @JsonInclude(JsonInclude.Include.NON_DEFAULT) int beamAt,
                    @JsonInclude(JsonInclude.Include.NON_DEFAULT) int updateAt,
                    @JsonInclude(JsonInclude.Include.NON_NULL) Weakness weakness,
                    @JsonInclude(JsonInclude.Include.NON_NULL) Element phase,
                    @JsonInclude(JsonInclude.Include.NON_DEFAULT) int phaseUntil,
                    @JsonInclude(JsonInclude.Include.NON_DEFAULT) int resonance,
                    @JsonInclude(JsonInclude.Include.NON_DEFAULT) int fireResonance,
                    @JsonInclude(JsonInclude.Include.NON_DEFAULT) int metal,
                    @JsonInclude(JsonInclude.Include.NON_DEFAULT) int injectionUntil,
                    @JsonInclude(JsonInclude.Include.NON_DEFAULT) int logicUntil,
                    @JsonInclude(JsonInclude.Include.NON_DEFAULT) int movedAt,
                    @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean favorite,
                    @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean legendary,
                    @JsonInclude(JsonInclude.Include.NON_DEFAULT) double talentPower,
                    @JsonInclude(JsonInclude.Include.NON_DEFAULT) double talentSpeed) {}
    record Area(int hp, int kills, int waveSize, List<Building> towers,
                int tapes, boolean mercenaryOpen,
                @JsonInclude(JsonInclude.Include.NON_EMPTY) List<DefenseMercenaries.Order> incoming,
                @JsonInclude(JsonInclude.Include.NON_DEFAULT) int group,
                @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean inverted,
                @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean doubleCatch,
                @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean fullRefund,
                @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean doubleNext,
                @JsonInclude(JsonInclude.Include.NON_EMPTY) List<Cast> casts,
                @JsonInclude(JsonInclude.Include.NON_EMPTY) List<DefenseBeer.Bottle> beer,
                @JsonInclude(JsonInclude.Include.NON_DEFAULT) int lockUntil,
                @JsonInclude(JsonInclude.Include.NON_DEFAULT) int smokeUntil,
                @JsonInclude(JsonInclude.Include.NON_EMPTY) List<Wall> walls,
                @JsonInclude(JsonInclude.Include.NON_EMPTY) List<DefenseElementals.Sword> swords,
                @JsonInclude(JsonInclude.Include.NON_EMPTY) List<DefenseElementals.Portal> portals,
                int maxHp,
                @JsonInclude(JsonInclude.Include.NON_DEFAULT) int shieldHp,
                @JsonInclude(JsonInclude.Include.NON_DEFAULT) int shieldUntil,
                @JsonInclude(JsonInclude.Include.NON_DEFAULT) int boostUntil,
                @JsonInclude(JsonInclude.Include.NON_DEFAULT) int savesUsed,
                @JsonInclude(JsonInclude.Include.NON_DEFAULT) int nextSaveWave,
                @JsonInclude(JsonInclude.Include.NON_EMPTY) List<DefenseBait.View> baits) {}
    record Position(int id, double x, double y) {}
    record Rewind(int tick, double x, double y) {}
    record Target(int team, int id, int wave, int route, double x, double y, double hp,
                  @JsonInclude(JsonInclude.Include.NON_NULL) DefenseMercenaries.Kind merc,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) int born,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean infected,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean drumming,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean taunting,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean unarmored,
                  @JsonInclude(JsonInclude.Include.NON_NULL) Integer protector,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) int group,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean general,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean elite,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean phased,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) double maxHp,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) double barrier,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) int bond,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) int linkUntil,
                  @JsonInclude(JsonInclude.Include.NON_NULL) Summon summon,
                  @JsonInclude(JsonInclude.Include.NON_EMPTY) Map<Element, Integer> resistance,
                  @JsonInclude(JsonInclude.Include.NON_NULL) Integer laserCell,
                  @JsonInclude(JsonInclude.Include.NON_NULL) VadimUnit unit,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean small,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean atGoal,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean burning,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) int napalm,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean stunned,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean slowed,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean frozen,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean obsidian,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) int marked,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean golden,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) int gilding,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) int corrosion,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) int reviveAt,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean invulnerable,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean driving,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) int bottleUntil,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) int dashUntil,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) int screamUntil,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) int ghostUntil,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean scared,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) int knives,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) int absorbed,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean echo,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean rushing,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean warded,
                  @JsonInclude(JsonInclude.Include.NON_NULL) Rewind rewind) {}
    record Link(int target, double x, double y) {}
    record Shot(int team, int cell, int target, double x, double y, int tick,
                @JsonInclude(JsonInclude.Include.NON_DEFAULT) double bounty,
                @JsonInclude(JsonInclude.Include.NON_EMPTY) List<Link> links,
                @JsonInclude(JsonInclude.Include.NON_NULL) Integer floodRadius,
                @JsonInclude(JsonInclude.Include.NON_NULL) Integer healRadius,
                @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean hot,
                @JsonInclude(JsonInclude.Include.NON_DEFAULT) int burst,
                @JsonInclude(JsonInclude.Include.NON_DEFAULT) int stage,
                @JsonInclude(JsonInclude.Include.NON_NULL) Integer shardRadius,
                @JsonInclude(JsonInclude.Include.NON_NULL) Element phase,
                @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean critical,
                @JsonInclude(JsonInclude.Include.NON_NULL) Integer logic) {
        Shot(int team, int cell, int target, double x, double y, int tick, double bounty, List<Link> links,
             Integer floodRadius, Integer healRadius, boolean hot, int burst, int stage, Integer shardRadius,
             Element phase, boolean critical) {
            this(team, cell, target, x, y, tick, bounty, links, floodRadius, healRadius, hot, burst, stage,
                    shardRadius, phase, critical, null);
        }

        Shot withLogic(int factor) {
            return new Shot(team, cell, target, x, y, tick, bounty, links, floodRadius, healRadius, hot, burst,
                    stage, shardRadius, phase, critical, factor);
        }

        Shot(int team, int cell, int target, double x, double y, int tick, double bounty, List<Link> links,
             Integer floodRadius, Integer healRadius) {
            this(team, cell, target, x, y, tick, bounty, links, floodRadius, healRadius, false, 0, 0, null, null, false);
        }
    }
    record Jet(int team, int cell, double direction, int heat, int cooling) {}
    record Frame(String type, int epoch, int tick, List<Position> actors, List<Target> enemies, List<Shot> shots,
                 @JsonInclude(JsonInclude.Include.NON_EMPTY) List<DefenseFields.Zone> zones,
                 @JsonInclude(JsonInclude.Include.NON_EMPTY) List<Jet> jets,
                 @JsonInclude(JsonInclude.Include.NON_EMPTY) List<DefenseElementals.Surge> surges) {}
    static final int CHAT_LENGTH = 200;
    record Chat(String type, int epoch, int id, String name, int team, String scope, String text) {}
    record AccountResult(long userId, int waves, double damage, double gold, int catches) {}
    record MatchStats(int id, String name, int team, double damageDealt, double goldEarned, int catches, int fishingChances) {}
    record Snapshot(String type, String game, String code, int host, Engine.State state, int epoch, boolean training,
                    @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean paused,
                    int wave, int waveSize, int spawnAt, int waveEndsAt, boolean bossWave, double fishGold, Enemy enemy,
                    @JsonInclude(JsonInclude.Include.NON_NULL) DefenseMutation mutation,
                    @JsonInclude(JsonInclude.Include.NON_NULL) DefenseMutation nextMutation,
                    @JsonInclude(JsonInclude.Include.NON_DEFAULT) int additionalGroups, Map<String, Enemy> enemyTypes,
                    MapRules rules, List<Player> players, List<Area> areas, Frame frame,
                    MusicPlayback.State music, @JsonInclude(JsonInclude.Include.NON_EMPTY) List<MatchStats> matchResults) {}

    Frame frame(boolean snapshot) {
        List<Position> actors = new ArrayList<>();
        for (Member m : members.values()) if (active(m)) actors.add(new Position(m.id, m.x, m.y));
        List<Target> enemies = new ArrayList<>();
        List<DefenseFields.Zone> zones = new ArrayList<>();
        List<Jet> jets = new ArrayList<>();
        List<DefenseElementals.Surge> surges = new ArrayList<>();
        for (int i = 0; i < TEAMS; i++) {
            if (lanes[i].hp <= 0) continue;
            lanes[i].fields.sample(zones, snapshot);
            lanes[i].elementals.sample(i, surges);
            for (int cell = 0; cell < lanes[i].towers.length; cell++) {
                Turret t = lanes[i].towers[cell];
                if (t != null && (t.streamTick == tick || t.coolUntil > tick))
                    jets.add(new Jet(i, cell, t.streamDirection, t.streamTick - t.streamStart, Math.max(0, t.coolUntil - tick)));
            }
            for (int slot = 0; slot < lanes[i].size; slot++) {
                Creep c = lanes[i].enemies[slot];
                if (c == null) continue;
                Rewind rewind = c.timeJump != null && tick - c.timeJump.tick < 60 ? c.timeJump : c.mentor != null ? c.mentor.jump : c.history == null ? null : c.history.rewind;
                enemies.add(new Target(i, c.id, c.wave, c.routeIndex, c.x, c.y, c.hp,
                        c.merc == null ? null : c.merc.kind, c.merc == null ? 0 : c.spawnedAt,
                        c.infected, c.drumUntil > tick, c.tauntUntil > tick, c.unarmored,
                        c.protectedBy == null ? null : c.protectedBy.id, c.group,
                        c.general, c.elite(), phased(c, tick),
                        c.eliteBase || c.merc != null || c.general || c.doll || c.kin > 0 || c.absorbed > 0 || c.mutation == HEAVYWEIGHT ? c.maxHp() : 0,
                        c.barrier, c.partner == null ? 0 : 1 + Math.min(c.id, c.partner.id), c.linkUntil, c.summon,
                        c.is(MIRROR) ? c.merc.resistance(tick) : c.adaptation != null ? c.adaptation.activeResistance(tick) :
                                c.mentor == null ? null : c.mentor.activeResistance(tick),
                        c.laserCell >= 0 && (tick - c.spawnedAt) % 600 < 30 ? c.laserCell : null,
                        c.unit, c.child != 0, c.wall != null || c.child != 0 && c.attackAt != 0, c.nextBurn != 0,
                        c.napalm == null ? 0 : c.napalm.count,
                        c.stunUntil > tick, c.slowPercent(tick + 1) > 0 || c.honeySpeed < 1, c.frozenUntil > tick, c.shell != null,
                        DefenseAlchemy.markCount(c, tick), c.statueUntil > tick, c.gilding, tick < c.acidUntil ? c.corrosion : 0,
                        c.reviveAt, c.invulnerable(tick), c.driving(tick),
                        c.controlImmune(tick) ? c.bottleUntil : 0,
                        tick < c.dashUntil ? c.dashUntil : 0,
                        tick < c.screamUntil ? c.screamUntil : 0, c.ghostUntil, tick < c.fearUntil, c.knives, c.absorbed, c.echo,
                        c.rushing(tick), c.warded(tick),
                        rewind != null && tick - rewind.tick < 60 ? rewind : null));
            }
        }
        return new Frame("defense", epoch, tick, actors, enemies, snapshot ? List.of() : List.copyOf(shots), zones, jets, surges);
    }

    private static String typeKey(int wave, int group) {
        return group == 0 ? Integer.toString(wave) : wave + ":" + group;
    }

    private double previewPower(Turret turret, Lane lane, Cell cell) {
        Member owner = members.get(turret.owner);
        if (owner == null) return 0;
        double power = turret.talents.power(owner, turret, cell) * turret.talents.capital(owner.gold);
        if (lane.boostUntil > tick) power *= boost(lane.defender.s.teamDamage());
        return power == 1 ? 0 : power;
    }

    private double previewSpeed(Turret turret, Cell cell) {
        double speed = turret.talents.speed(turret, cell, tick);
        return speed == 1 ? 0 : speed;
    }

    Snapshot snapshot(String code) {
        return snapshot(code, null);
    }

    Snapshot snapshot(String code, MusicPlayback.State music) {
        List<Area> areas = new ArrayList<>();
        Map<String, Enemy> enemyTypes = new HashMap<>();
        for (int team = 0; team < lanes.length; team++) {
            Lane lane = lanes[team];
            for (Creep creep : lane.enemies) if (creep != null && creep.merc == null && creep.summon == null && (spawnAt != 0 || creep.wave != wave))
                enemyTypes.put(typeKey(creep.wave, creep.group), creep.type);
            List<Building> built = new ArrayList<>();
            for (int i = 0; i < lane.towers.length; i++) {
                Turret turret = lane.towers[i];
                if (turret != null) built.add(new Building(i, turret.type.id(), turret.level, turret.owner,
                        turret.refund(lane), turret.targeting == Targeting.FIRST ? Targeting.FIRST : null,
                        turret.manualAim() ? turret.direction : null, turret.charges, turret.disabledUntil > tick ? turret.disabledUntil : 0,
                        turret.beamAt, turret.updateAt, turret.weakness, turret.phase, turret.phaseUntil, turret.resonance, turret.fireResonance,
                        turret.pendingPools > 0 ? 10 : turret.metal, turret.injectionUntil,
                        turret.logicUntil, turret.movedAt != 0 && tick - turret.movedAt < 60 ? turret.movedAt : 0,
                        turret.talents.favorites.contains(turret), turret.legendary(),
                        previewPower(turret, lane, CELLS.get(i)), previewSpeed(turret, CELLS.get(i))));
            }
            areas.add(new Area(lane.hp, lane.kills, lane.waveSize, built, lane.mercs.tapes,
                    lane.mercs.available(wave), List.copyOf(lane.mercs.orders), spawnAt == 0 ? lane.group : 0,
                    lane.has(INVERSION), lane.has(FISHING), lane.has(BLACK_FRIDAY), lane.doubleNext, List.copyOf(lane.casts),
                    lane.beer.snapshot(),
                    lane.lockUntil > tick ? lane.lockUntil : 0, lane.smokeUntil > tick ? lane.smokeUntil : 0,
                    lane.walls.stream().map(w -> new Wall(w.id, w.owner, w.x, w.y, w.hp, w.maxHp)).toList(),
                    lane.elementals.swords(), lane.elementals.portals(), lane.maxHp,
                    tick < lane.shieldUntil ? lane.shieldHp : 0, lane.shieldUntil, lane.boostUntil, lane.saved,
                    lane.nextSaveWave > wave ? lane.nextSaveWave : 0,
                    lane.baits.stream().filter(b -> b.hp > 0).map(DefenseBait::view).toList()));
        }
        int additional = currentWave == null ? 0 : currentWave.groups().size() - 1;
        if (spawnAt == 0 && currentWave != null) enemyTypes.put(typeKey(wave, 0), currentWave.enemy());
        for (int i = 1; i <= additional; i++)
            enemyTypes.put(typeKey(spawnAt == 0 ? wave : wave + 1, i), currentWave.groups().get(i).enemy());
        return new Snapshot("room", "TOWER_DEFENSE", code, host, state, epoch, training, paused, wave, waveSize, spawnAt, waveEndsAt,
                currentWave != null && currentWave.boss(), DefenseFishing.reward(wave),
                currentWave == null ? null : currentWave.enemy(), mutation, nextMutation, additional, enemyTypes, content.rules(),
                members.values().stream().map(m -> new Player(m.id, m.name, m.online, m.team, m.gold,
                        active(m) ? m.interest() : 0, m.flyClass, m.charges, m.orbPurchases,
                        m.unlocked.clone(), m.summoned.clone(), Arrays.asList(m.items.slots.clone()),
                        m.interestStart, m.interval(content.balance().interestTicks()), m.interestPercent(), m.discount(active(m) && lanes[m.team].has(SALE)),
                        Set.copyOf(m.items.locked), Set.copyOf(m.items.lockedContracts), Map.copyOf(m.items.cooldowns), m.items.offer,
                        m.items.spin != null && m.items.spin.until() > tick ? m.items.spin : null, m.talents.state(wave, tick))).toList(), areas, frame(true), music, matchResults);
    }
}
