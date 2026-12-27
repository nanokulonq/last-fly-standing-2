package game;

import java.util.Arrays;
import java.util.List;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static game.TowerDefense.*;

/** Engineer shots are resolved instantly. Continuous weapons track contact even between damage ticks. */
final class DefenseEngineer {
    private static final int[] FREEZE_CHANCE = {2, 5, 10, 15};
    private static final int HEAT_TICKS = 5 * 60, COOL_TICKS = 90;

    static void attack(TowerDefense game, int team, Lane lane, int cell, int target, Turret t,
                       DefenseBalance balance, boolean ready) {
        Creep aim = lane.enemies[target];
        Dual type = t.type.dual();
        int level = t.level - 1;
        if (type == Dual.CRYOCANNON) {
            double x = aim.x, y = aim.y;
            aim.slowUntil = game.tick + 180;
            double bounty = game.hit(team, lane, target, t.type.damage() * t.damagePower(), Element.PHYSICAL, t.owner);
            if (aim.hp > 0 && (aim.frozenUntil == 0 || game.tick >= aim.frozenUntil + 120)
                    && game.random.nextInt(100) < FREEZE_CHANCE[level])
                aim.frozenUntil = game.tick + 180;
            if (game.shots.size() < TEAMS * CELLS.size())
                game.shots.add(new Shot(team, cell, aim.id, x, y, game.tick, bounty, List.of(), null, null));
            return;
        }

        Cell origin = CELLS.get(cell);
        double angle = Math.atan2(aim.y - origin.y(), aim.x - origin.x());
        double ux = Math.cos(angle), uy = Math.sin(angle);
        if (type == null || type == Dual.RAILGUN) {
            pierce(game, team, lane, t, cell, ux, uy, balance);
            return;
        }

        int tick = game.tick;
        if (t.streamTick != tick - 1) t.streamStart = tick;
        t.streamTick = tick;
        t.direction = angle;
        var tier = balance.dual().get(type).get(level);
        boolean flame = type == Dual.FLAMETHROWER;
        int heat = tick - t.streamStart;
        if (flame && heat == HEAT_TICKS) t.coolUntil = tick + COOL_TICKS;
        if (flame && !ready) return;
        double power = t.damagePower() * (flame ? 1 + .2 * (heat / 60) : 1);
        for (int slot = 0; slot < lane.size; slot++) {
            Creep c = lane.enemies[slot];
            if (c == null || !c.targetable(tick)) continue;
            double x = c.x - origin.x(), y = c.y - origin.y(), along = x * ux + y * uy;
            if (along < 0 || x * x + y * y > tier.range() * tier.range()) continue;
            double width = flame ? tier.effectRadius() * along / tier.range() : tier.effectRadius();
            if (Math.abs(x * uy - y * ux) > width + 1e-8) continue;
            if (flame) game.burn(c, tier.burnDamage() * power, t.owner, Element.FIRE);
            else if (c.jetTick != tick) {
                if (c.jetTick != tick - 1) c.wetSince = tick;
                c.jetTick = tick;
                if (tick - c.wetSince >= 180 && tick >= c.pushReady) {
                    c.pushBack(tick);
                    c.pushReady = tick + 300;
                }
            }
            if (ready) game.secondaryHit(team, lane, slot, tier.damage() * power, t.type.element(), t.owner);
        }
    }

    private static void pierce(TowerDefense game, int team, Lane lane, Turret t, int cell,
                               double ux, double uy, DefenseBalance balance) {
        Cell origin = CELLS.get(cell);
        int level = t.level - 1, range = t.type.range();
        var gun = t.type.basic() ? balance.physical().get(level) : null;
        int radius = gun == null ? balance.dual().get(Dual.RAILGUN).get(level).effectRadius() : gun.effectRadius();
        boolean critical = gun != null && game.random.nextInt(100) < gun.critChance();
        double damage = t.type.damage() * t.damagePower() * (critical ? gun.critPercent() / 100.0 : 1);
        if (lane.piercing.length < lane.size) lane.piercing = new long[lane.enemies.length];
        int count = 0;
        for (int slot = 0; slot < lane.size; slot++) {
            Creep c = lane.enemies[slot];
            if (c == null || !c.targetable(game.tick)) continue;
            double x = c.x - origin.x(), y = c.y - origin.y(), along = x * ux + y * uy;
            if (along < 0 || x * x + y * y > range * range || Math.abs(x * uy - y * ux) > radius + 1e-8) continue;
            // Sort by forward distance, then spawn order. Low 16 bits cover the lane cap and all summons.
            lane.piercing[count++] = (Math.round(along * 1_000_000) << 16) | slot;
        }
        Arrays.sort(lane.piercing, 0, count);
        double end = range;
        for (int i = 0; i < count; i++) {
            int slot = (int) (lane.piercing[i] & 0xffff);
            double hit = gun == null ? damage * (1 + .3 * Math.min(i, 10)) : damage;
            game.secondaryHit(team, lane, slot, hit, Element.PHYSICAL, t.owner);
            if (gun != null && i + 1 == gun.targets()) {
                end = (lane.piercing[i] >>> 16) / 1_000_000.0;
                break;
            }
            if (gun != null) damage *= .75;
        }
        if (game.shots.size() < TEAMS * CELLS.size())
            game.shots.add(new Shot(team, cell, -1, origin.x() + end * ux, origin.y() + end * uy,
                    game.tick, 0, List.of(), null, null, false, 0, 0, null, null, critical));
    }
}
