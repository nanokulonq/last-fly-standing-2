package game;

import java.util.Arrays;
import java.util.List;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static game.TowerDefense.*;

/** Personal bounty effects survive tower replacement. At most TEAM_SIZE entries per victim. */
final class DefenseAlchemy {
    static final class Credit {
        final int owner;
        final Credit next;
        int markUntil, markLevel, extracted, layers, feverStart, feverUntil, burnedTicks;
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
            markUntil = layers = feverUntil = burnedTicks = 0;
            statue = null;
            tier = null;
            // Extraction is a lifetime limit, even across a revival.
        }
    }

    private static Credit credit(Creep c, int owner) {
        for (Credit e = c.credit; e != null; e = e.next) if (e.owner == owner) return e;
        return c.credit = new Credit(owner, c.credit);
    }

    static void mark(Creep c, int tick, int owner, int level) {
        Credit e = credit(c, owner);
        e.markLevel = tick < e.markUntil ? Math.max(e.markLevel, level) : level;
        e.markUntil = tick + 300;
    }

    static boolean marked(Creep c, int tick) {
        for (Credit e = c.credit; e != null; e = e.next) if (tick < e.markUntil) return true;
        return false;
    }

    private static void pay(TowerDefense game, int owner, double gold) {
        Member member = game.members.get(owner);
        if (member == null || gold <= 0) return;
        member.earn(gold);
        game.dirty = true;
    }

    static void extract(TowerDefense game, Creep c, int owner) {
        if (c.bounty == 0) return;
        Credit e = credit(c, owner);
        if (e.extracted == 5) return;
        e.extracted++;
        pay(game, owner, c.bounty * .1);
    }

    static void igniteArea(TowerDefense game, Lane lane, Creep center, DefenseBalance.ComboLevel tier,
                           int owner, double power) {
        for (int i = 0; i < lane.size; i++) {
            Creep c = lane.enemies[i];
            if (c == null || !c.targetable(game.tick)) continue;
            double dx = c.x - center.x, dy = c.y - center.y;
            if (dx * dx + dy * dy <= tier.effectRadius() * tier.effectRadius())
                ignite(game, c, tier, owner, power);
        }
    }

    static void ignite(TowerDefense game, Creep c, DefenseBalance.ComboLevel tier, int owner, double power) {
        if (tier.burnDamage() == 0) return;
        game.burn(c, tier.burnDamage() * power, owner, Element.FIRE);
        Credit e = credit(c, owner);
        if (e.tier == null || game.tick > e.feverUntil) {
            if (e.tier != null) e.burnedTicks = Math.min(600, e.burnedTicks + e.feverUntil - e.feverStart);
            e.feverStart = game.tick;
        }
        // The shared strongest burn decides lethal damage. Gold has its own clock for each caster.
        e.feverUntil = c.burnUntil;
        e.tier = tier;
        e.power = power;
    }

    static void gild(Creep c, int tick, int owner, DefenseBalance.ComboLevel tier, double power) {
        Credit e = credit(c, owner);
        if (++e.layers == 5) {
            e.layers = 0;
            if (c.stun(tick, 90)) {
                c.statueUntil = c.stunUntil;
                for (Credit entry = c.credit; entry != null; entry = entry.next) entry.statue = null;
            }
            // A second caster can finish gilding the same statue without extending the stun.
            if (c.statueUntil > tick)
                e.statue = new Shell(tier.effectRadius(), tier.skillDamage() * power, owner, Element.FROST);
        }
        c.gilding = 0;
        for (Credit entry = c.credit; entry != null; entry = entry.next)
            c.gilding = Math.max(c.gilding, entry.layers);
    }

    static void death(TowerDefense game, int team, Lane lane, Creep c) {
        int tick = game.tick;
        for (Credit e = c.credit; e != null; e = e.next) {
            double bonus = tick < e.markUntil ? .5 * e.markLevel : 0;
            if (e.tier != null) {
                int duration = e.burnedTicks + (Math.min(tick, e.feverUntil) - e.feverStart);
                bonus += .05 * Math.min(10, duration / 60);
                lane.fields.molten(team, c, e, tick);
            }
            if (tick < c.statueUntil && e.statue != null) {
                bonus += .5;
                lane.shards.addLast(new Shatter(c, c.x, c.y, e.statue));
            }
            pay(game, e.owner, bonus * c.bounty);
        }
        // One piece of metal per player. Overlapping Mints of the same player use the nearest cell.
        if (lane.mints.isEmpty()) return;
        for (int i = lane.mints.nextSetBit(0); i >= 0; i = lane.mints.nextSetBit(i + 1)) {
            Turret t = lane.towers[i];
            Cell cell = CELLS.get(i);
            double dx = c.x - cell.x(), dy = c.y - cell.y();
            double d2 = dx * dx + dy * dy;
            if (d2 > t.type.range() * t.type.range()) continue;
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
                pay(game, t.owner, t.metalValue * .2);
                t.metalValue = 0;
                t.metal = 0;
                t.volleys++;
            }
        }
    }

    // Aim all ten coins before applying damage. Each pierces the first three living targets on its ray.
    static boolean volley(TowerDefense game, int team, Lane lane, int cell, Turret t, DefenseBalance.ComboLevel tier) {
        Cell origin = CELLS.get(cell);
        if (lane.piercing.length < lane.size) lane.piercing = new long[lane.enemies.length];
        int count = 0;
        for (int i = 0; i < lane.size; i++) {
            Creep c = lane.enemies[i];
            if (c == null || !c.targetable(game.tick)) continue;
            double dx = c.x - origin.x(), dy = c.y - origin.y();
            double d2 = dx * dx + dy * dy;
            if (d2 <= tier.range() * tier.range())
                lane.piercing[count++] = (Math.round(d2 * 1_000_000) << 16) | i;
        }
        if (count == 0) return false;
        Arrays.sort(lane.piercing, 0, count);
        double[] angles = new double[Math.min(10, count)];
        for (int i = 0; i < angles.length; i++) {
            Creep aim = lane.enemies[(int) lane.piercing[i] & 0xffff];
            angles[i] = Math.atan2(aim.y - origin.y(), aim.x - origin.x());
        }
        t.volleys--;
        game.dirty = true;
        double damage = tier.damage() * t.damagePower();
        for (int n = 0; n < 10; n++) {
            double angle = angles[n % angles.length], ux = Math.cos(angle), uy = Math.sin(angle);
            boolean critical = game.random.nextInt(100) < 30;
            double amount = critical ? damage * (1 + tier.skillDamage() / 100.0) : damage;
            int hits = 0;
            for (int j = 0; j < count && hits < 3; j++) {
                int slot = (int) lane.piercing[j] & 0xffff;
                Creep c = lane.enemies[slot];
                if (c == null || !c.targetable(game.tick)) continue;
                double x = c.x - origin.x(), y = c.y - origin.y();
                if (x * ux + y * uy < -1e-8 || Math.abs(x * uy - y * ux) > tier.effectRadius() + 1e-8) continue;
                game.secondaryHit(team, lane, slot, amount, Element.PHYSICAL, t.owner);
                hits++;
            }
            if (game.shots.size() < TEAMS * CELLS.size())
                game.shots.add(new Shot(team, cell, -1, origin.x() + tier.range() * ux, origin.y() + tier.range() * uy,
                        game.tick, 0, List.of(), null, null, false, 0, n + 1, null, null, critical));
        }
        return true;
    }
}
