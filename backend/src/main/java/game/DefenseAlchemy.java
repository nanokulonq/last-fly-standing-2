package game;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static game.TowerDefense.*;

/** Personal bounty effects survive tower replacement. At most TEAM_SIZE entries per victim. */
final class DefenseAlchemy {
    static final class Credit {
        final int owner;
        final Credit next;
        int markMultiplier, markUntil, markLevel, extracted, layers, gildSlow, feverStart, feverUntil, burnedTicks;
        int crucibleLevel, burnPercent, statueLevel;
        Turret mint;
        double mintDistance;
        DefenseBalance.ComboLevel tier;
        double power;
        Shell statue;

        Credit(int owner, Credit next) {
            this.owner = owner;
            this.next = next;
        }

        void clearTransient() {
            markUntil = layers = gildSlow = feverUntil = burnedTicks = burnPercent = 0;
            statue = null;
            tier = null;
            // Extraction is a lifetime limit, even across a revival.
        }

        // Settle completed seconds before a new ignition changes the rate. Keep partial seconds across gaps.
        void accrueBurn(TowerDefense game) {
            if (tier == null || burnedTicks >= 600) return;
            int total = Math.min(600, burnedTicks + Math.min(game.tick, feverUntil) - feverStart);
            int seconds = total / 60 - burnedTicks / 60;
            if (seconds > 0) burnPercent += seconds * game.alchemyGold().crucible().get(crucibleLevel - 1);
            burnedTicks = total;
        }
    }

    private static Credit credit(Creep c, int owner) {
        for (Credit e = c.credit; e != null; e = e.next) if (e.owner == owner) return e;
        return c.credit = new Credit(owner, c.credit);
    }

    static void mark(Creep c, int tick, int owner, int level) {
        mark(c, tick, owner, level, 1);
    }

    static void mark(Creep c, int tick, int owner, int level, int multiplier) {
        if (c.warded(tick)) return;
        Credit e = credit(c, owner);
        e.markMultiplier = tick < e.markUntil ? Math.max(e.markMultiplier, multiplier) : multiplier;
        e.markLevel = tick < e.markUntil ? Math.max(e.markLevel, level) : level;
        e.markUntil = tick + 300;
    }

    static int markCount(Creep c, int tick) {
        int count = 0;
        for (Credit e = c.credit; e != null; e = e.next) if (tick < e.markUntil) count++;
        return count;
    }

    private static void pay(TowerDefense game, int owner, double gold) {
        Member member = game.members.get(owner);
        if (member == null || gold <= 0) return;
        member.earn(gold);
        game.dirty = true;
    }

    static void extract(TowerDefense game, Creep c, int owner, int level) {
        if (c.bounty == 0) return;
        Credit e = credit(c, owner);
        if (e.extracted == 5) return;
        e.extracted++;
        pay(game, owner, c.bounty * game.alchemyGold().electrolysis().get(level - 1) / 100);
    }

    static void igniteArea(TowerDefense game, Lane lane, Creep center, DefenseBalance.ComboLevel tier,
                           Turret turret, double power) {
        for (int i = 0; i < lane.size; i++) {
            Creep c = lane.enemies[i];
            if (c == null || !c.targetable(game.tick)) continue;
            double dx = c.x - center.x, dy = c.y - center.y;
            if (dx * dx + dy * dy <= tier.effectRadius() * tier.effectRadius())
                ignite(game, c, tier, turret.owner, power, turret.level);
        }
    }

    static void ignite(TowerDefense game, Creep c, DefenseBalance.ComboLevel tier, int owner, double power, int level) {
        ignite(game, c, tier, owner, power, level, tier.burnDamage() * power);
    }

    static void ignite(TowerDefense game, Creep c, DefenseBalance.ComboLevel tier, int owner, double power, int level, double dps) {
        if (dps <= 0 || c.warded(game.tick)) return;
        game.burn(c, dps, owner, Element.FIRE);
        Credit e = credit(c, owner);
        // The shared strongest burn decides lethal damage. Gold has its own clock for each caster.
        e.accrueBurn(game);
        e.feverStart = game.tick;
        e.feverUntil = c.burnUntil;
        e.crucibleLevel = level;
        e.tier = tier;
        e.power = power;
    }

    static void gild(Creep c, int tick, int owner, DefenseBalance.ComboLevel tier, double power, int level, int slow) {
        if (c.ignoresSlowAndStun(tick)) return;
        Credit e = credit(c, owner);
        e.gildSlow = Math.min(100, e.gildSlow + slow);
        if (++e.layers == 5) {
            e.layers = e.gildSlow = 0;
            if (c.stun(tick, 90)) {
                c.statueUntil = c.stunUntil;
                for (Credit entry = c.credit; entry != null; entry = entry.next) entry.statue = null;
            }
            // A second caster can finish gilding the same statue without extending the stun.
            if (c.statueUntil > tick) {
                e.statue = new Shell(tier.effectRadius(), tier.skillDamage() * power, owner, Element.FROST);
                e.statueLevel = level;
            }
        }
        c.gilding = c.gildSlow = 0;
        for (Credit entry = c.credit; entry != null; entry = entry.next) {
            c.gilding = Math.max(c.gilding, entry.layers);
            c.gildSlow = Math.max(c.gildSlow, entry.gildSlow);
        }
    }

    static void death(TowerDefense game, int team, Lane lane, Creep c) {
        int tick = game.tick;
        var rates = game.alchemyGold();
        for (Credit e = c.credit; e != null; e = e.next) {
            int percent = tick < e.markUntil ? rates.neutral().get(e.markLevel - 1) * e.markMultiplier : 0;
            if (e.tier != null) {
                e.accrueBurn(game);
                percent += e.burnPercent;
                lane.fields.molten(team, c, e, tick);
            }
            if (tick < c.statueUntil && e.statue != null) {
                percent += rates.statue().get(e.statueLevel - 1);
                lane.shards.addLast(new Shatter(c, c.x, c.y, e.statue));
            }
            pay(game, e.owner, c.bounty * percent / 100);
        }
        // One piece of metal per player. Overlapping Mints of the same player use the nearest cell.
        if (c.extra || lane.mints.isEmpty()) return;
        for (int i = lane.mints.nextSetBit(0); i >= 0; i = lane.mints.nextSetBit(i + 1)) {
            Turret t = lane.towers[i];
            Cell cell = CELLS.get(i);
            double dx = c.x - cell.x(), dy = c.y - cell.y();
            double d2 = dx * dx + dy * dy;
            if (d2 > t.range() * t.range()) continue;
            Credit e = credit(c, t.owner);
            if (e.mint == null || d2 < e.mintDistance) {
                e.mint = t;
                e.mintDistance = d2;
            }
        }
        for (Credit e = c.credit; e != null; e = e.next) {
            Turret t = e.mint;
            if (t == null) continue;
            t.metalValue += c.bounty;
            if (++t.metal == 10) {
                pay(game, t.owner, t.metalValue * rates.mint().get(t.level - 1) / 100);
                t.metalValue = 0;
                t.metal = 0;
                t.pendingPools++;
            }
        }
    }
}
