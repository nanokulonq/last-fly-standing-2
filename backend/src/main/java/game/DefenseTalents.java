package game;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.ArrayDeque;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static game.TowerDefense.*;

/** Personal match state. A team has at most one owner of each branch. */
final class DefenseTalents {
    enum Branch { ECONOMY, ENGINEERING, MAGIC, DEFENSE, ADVENTURE }
    enum Path {
        BANKER(Branch.ECONOMY), ENTREPRENEUR(Branch.ECONOMY),
        GUNSMITH(Branch.ENGINEERING), PRODUCTION(Branch.ENGINEERING),
        ELEMENTS(Branch.MAGIC), SPECIALIST(Branch.MAGIC),
        GUARDIAN(Branch.DEFENSE), CHRONOMANCER(Branch.DEFENSE),
        ANGLER(Branch.ADVENTURE), HUNTER(Branch.ADVENTURE);

        final Branch branch;
        Path(Branch branch) { this.branch = branch; }
    }

    final DefenseTalentSettings s;

    DefenseTalents(DefenseTalentSettings settings) { s = settings; }

    static double boost(int percent) { return 1 + percent / 100.0; }
    static double reduce(int percent) { return 1 - percent / 100.0; }

    Branch branch;
    Path path;
    Element primary;
    boolean ultimate, coupon;
    int payments, upgrades, builds, freeBuilds, firstBuildWave, towerCount, elementalKills;
    int legendaryWave, assignments, readyAt, hasteUntil, huntUntil, huntTarget = -1;
    final ArrayDeque<Turret> favorites = new ArrayDeque<>(3);
    Turret legendary;

    @JsonInclude(JsonInclude.Include.NON_DEFAULT)
    record State(Branch branch, Path path, Element primary, boolean ultimate, boolean coupon,
                 int upgrades, int builds, int freeBuilds, int payments, int elementalKills,
                 int assignments, int readyAt, int hasteUntil, int huntUntil, @JsonInclude(JsonInclude.Include.NON_NULL) Integer huntTarget,
                 boolean freeLevel) {}

    State state(int wave, int tick) {
        return branch == null ? null : new State(branch, path, primary, ultimate, coupon,
                upgrades, builds, freeBuilds, payments, elementalKills, wave == legendaryWave ? assignments : 0, readyAt,
                hasteUntil, huntUntil, huntUntil > tick ? huntTarget : null, freeLevel(wave));
    }

    boolean has(Path p) { return ultimate && path == p; }

    void choose(TowerDefense game, Member m, String value) {
        Lane lane = game.lanes[m.team];
        if (branch == null && game.wave >= s.branchWave()) {
            Branch choice = Branch.valueOf(value);
            for (Member other : game.members.values())
                if (other.team == m.team && other.talents.branch == choice)
                    throw new IllegalArgumentException("Your teammate already chose this branch.");
            branch = choice;
            if (choice == Branch.DEFENSE) {
                lane.maxHp += s.doorHp();
                lane.repair(s.doorHp());
                lane.defender = this;
            }
            if (choice == Branch.ADVENTURE) m.items.extraChoices = s.extraChoices();
        } else if (branch != null && path == null && game.wave >= s.pathWave()) {
            Path choice = Path.valueOf(value);
            if (choice.branch != branch) throw DefenseItems.invalid();
            path = choice;
            if (path == Path.GUARDIAN) {
                lane.maxHp += s.guardianHp();
                lane.shield(game.tick);
            }
            if (path == Path.HUNTER) lane.hunter = this;
            if (path == Path.ANGLER) game.grantFishing(m, false);
            ultimate = game.wave >= s.ultimateWave();
        } else if (has(Path.SPECIALIST) && primary == null) {
            Element element = Element.valueOf(value);
            if (!m.unlocked.contains(element)) throw DefenseItems.invalid();
            primary = element;
        } else throw DefenseItems.invalid();
    }

    void remove(Turret tower) {
        favorites.remove(tower);
        if (legendary == tower) legendary = null;
    }

    void designate(Turret tower, int wave, boolean promote) {
        if (path != Path.GUNSMITH) throw DefenseItems.invalid();
        if (promote) {
            if (!ultimate || legendaryWave == wave && assignments >= s.legendLimit() || !tower.type.basic() || !favorites.contains(tower)
                    || legendary == tower) throw DefenseItems.invalid();
            legendary = tower;
            assignments = wave == legendaryWave ? assignments + 1 : 1;
            legendaryWave = wave;
        } else {
            if (favorites.contains(tower)) throw DefenseItems.invalid();
            if (favorites.size() == s.favoriteLimit()) remove(favorites.getFirst());
            favorites.addLast(tower);
        }
    }

    boolean freeLevel(int wave) { return s.freeLevels() > 0 && has(Path.ENTREPRENEUR) && firstBuildWave != wave; }

    int price(Tower tower, int level, double discount) {
        double factor = (100 - discount) / 100;
        if (path == Path.ENTREPRENEUR) factor *= reduce(level == 1 ? s.buildDiscount() : s.upgradeDiscount());
        if (path == Path.PRODUCTION && level <= s.lowLevel()) factor *= reduce(s.lowDiscount());
        if (path == Path.ELEMENTS && tower.dual() != null) factor *= reduce(s.dualDiscount());
        if (level > 1 && coupon) factor *= reduce(s.couponDiscount());
        return (int) Math.round(tower.cost() * factor + 1e-9);
    }

    int orb(int cost) {
        int discount = branch == Branch.MAGIC ? s.magicOrb() : branch == Branch.ECONOMY ? s.economyOrb() : 0;
        return (int) Math.round(cost * (100 - discount) / 100.0);
    }

    void paidUpgrade() {
        if (!has(Path.ENTREPRENEUR)) return;
        coupon = ++upgrades == s.couponStep();
        if (coupon) upgrades = 0;
    }

    void built(boolean free, int price) {
        towerCount++;
        if (free) freeBuilds--;
        else if (has(Path.PRODUCTION) && price > 0 && ++builds == s.copyStep()) {
            builds = 0;
            freeBuilds++;
        }
    }

    int range(Tower tower) {
        return branch == Branch.ENGINEERING ? (int) Math.round(tower.range() * boost(s.engineeringRange())) : tower.range();
    }

    int slow(int duration) {
        int percent = branch == Branch.MAGIC ? s.magicSlow() : path == Path.CHRONOMANCER ? s.chronoSlow() : 0;
        return duration + (duration * percent + 99) / 100;
    }

    boolean nearExit(Cell cell) {
        return Math.hypot(cell.x() - WIDTH / 2.0, cell.y() - TOP) <= s.doorRadius();
    }

    double speed(Turret t, Cell cell, int tick) {
        double rate = branch == Branch.ENGINEERING ? boost(s.engineeringSpeed()) : 1;
        if (path == Path.PRODUCTION) rate *= boost(Math.min(s.massCap(), s.massSpeed() * (towerCount / s.massStep())));
        if (path == Path.SPECIALIST && t.type.basic()) rate *= boost(s.basicSpeed());
        if (path == Path.GUARDIAN && nearExit(cell)) rate *= boost(s.doorSpeed());
        return tick < hasteUntil ? rate * boost(s.hasteSpeed()) : rate;
    }

    double power(Member m, Turret t, Cell cell) {
        if (branch == Branch.DEFENSE && nearExit(cell)) return boost(s.doorDamage());
        if (path == Path.GUNSMITH && favorites.contains(t)) return boost(s.favoriteDamage());
        if (has(Path.PRODUCTION) && t.level <= s.lowLevel()) return boost(s.lowPower());
        if (path == Path.ELEMENTS) return boost(s.openPower() * m.unlocked.size());
        if (path == Path.SPECIALIST) return boost(s.closedPower() * (6 - m.unlocked.size()));
        if (path == Path.HUNTER) return boost(s.killPower() * elementalKills);
        return 1;
    }

    double capital(int gold) {
        return has(Path.BANKER) ? boost((int) Math.min(s.capitalCap(), (long) s.capitalPower() * (gold / s.capitalStep()))) : 1;
    }

    double affinity(Element element, double factor) {
        if (branch != Branch.MAGIC) return factor;
        if (factor == 2) factor = s.advantage() / 100.0;
        if (primary != element) return factor;
        return element == Element.NEUTRAL ? s.neutralFactor() / 100.0 : boost(s.primaryPower()) * Math.max(1, factor);
    }

    double prey(Creep c) {
        if (branch != Branch.ADVENTURE) return 1;
        boolean special = c.summon != null || c.merc != null;
        return (special ? boost(s.specialDamage()) : 1) * (path == Path.HUNTER && (special || c.bossWave) ? boost(s.hunterDamage()) : 1);
    }

    void activate(Lane lane, int target, int tick) {
        if (tick < readyAt) throw DefenseItems.invalid();
        if (has(Path.CHRONOMANCER)) {
            for (int i = 0; i < lane.size; i++) {
                Creep c = lane.enemies[i];
                if (c != null && c.travelHistory != null) c.travelHistory.restore(c, tick);
            }
            readyAt = tick + s.rewindCooldown() * 60;
            return;
        }
        if (has(Path.HUNTER)) for (int i = 0; i < lane.size; i++) {
            Creep c = lane.enemies[i];
            if (c == null || c.id != target || c.ghostUntil != 0 || !c.targetable(tick)) continue;
            huntTarget = target;
            huntUntil = tick + s.huntSeconds() * 60;
            readyAt = tick + s.huntCooldown() * 60;
            return;
        }
        throw DefenseItems.invalid();
    }

    boolean hunting(Creep c, int tick) { return huntUntil > tick && huntTarget == c.id; }

    /** Route history for rewind. Allocate off-road coordinates only during a bait detour. */
    static final class Travel {
        private final double[] positions;
        private final int start;
        private double[] x, y;
        private boolean[] detours;

        Travel(int start, int seconds) {
            this.start = start;
            positions = new double[seconds * 60 + 1];
        }

        void remember(Creep c, int tick) {
            int at = tick % positions.length;
            positions[at] = c.travelTenths;
            if (c.diverted) {
                if (detours == null) {
                    detours = new boolean[positions.length];
                    x = new double[positions.length];
                    y = new double[positions.length];
                }
                x[at] = c.x;
                y[at] = c.y;
            }
            if (detours != null) detours[at] = c.diverted;
        }

        void restore(Creep c, int tick) {
            int at = Math.max(start, tick - positions.length + 1);
            int slot = at % positions.length;
            c.reposition(positions[slot], tick);
            if (detours != null && detours[slot]) {
                c.diverted = true;
                c.returnX = c.x;
                c.returnY = c.y;
                c.x = x[slot];
                c.y = y[slot];
                c.attackAt = 0;
            }
        }
    }
}
