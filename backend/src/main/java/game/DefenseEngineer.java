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
        Cell origin = CELLS.get(cell);
        Dual type = t.type.dual();
        int level = t.level - 1;
        if (t.type.basic()) {
            var gun = balance.physical().get(level);
            boolean critical = game.random.nextInt(100) < gun.critChance();
            double damage = t.type.damage() * t.damagePower() * (critical ? gun.critPercent() / 100.0 : 1);
            double x = aim.x, y = aim.y;
            double bounty = game.hit(team, lane, target, damage, Element.PHYSICAL, t.owner, origin.x(), origin.y());
            if (game.shots.size() < TEAMS * CELLS.size())
                game.shots.add(new Shot(team, cell, aim.id, x, y, game.tick, bounty, List.of(), null, null,
                        false, 0, 0, null, null, critical));
            return;
        }
        if (type == Dual.CRYOCANNON) {
            double x = aim.x, y = aim.y;
            aim.slow(game.tick, 180);
            double bounty = game.hit(team, lane, target, t.type.damage() * t.damagePower(), Element.PHYSICAL, t.owner,
                    origin.x(), origin.y());
            if (aim.hp > 0 && !aim.controlImmune(game.tick) && (aim.frozenUntil == 0 || game.tick >= aim.frozenUntil + 120)
                    && game.random.nextInt(100) < FREEZE_CHANCE[level])
                aim.frozenUntil = game.tick + 180;
            if (game.shots.size() < TEAMS * CELLS.size())
                game.shots.add(new Shot(team, cell, aim.id, x, y, game.tick, bounty, List.of(), null, null));
            return;
        }

        double angle = Math.atan2(aim.y - origin.y(), aim.x - origin.x());
        double ux = Math.cos(angle), uy = Math.sin(angle);
        int tick = game.tick;
        if (t.streamTick != tick - 1) t.streamStart = tick;
        t.streamTick = tick;
        t.streamDirection = angle;
        var tier = balance.dual().get(type).get(level);
        int heat = tick - t.streamStart;
        if (heat == HEAT_TICKS) t.coolUntil = tick + COOL_TICKS;
        if (!ready) return;
        double power = t.damagePower() * (1 + .2 * (heat / 60));
        for (int slot = 0; slot < lane.size; slot++) {
            Creep c = lane.enemies[slot];
            if (c == null || !c.targetable(tick)) continue;
            double x = c.x - origin.x(), y = c.y - origin.y(), along = x * ux + y * uy;
            if (along < 0 || x * x + y * y > tier.range() * tier.range()) continue;
            double width = tier.effectRadius() * along / tier.range();
            if (Math.abs(x * uy - y * ux) > width + 1e-8) continue;
            game.burn(c, tier.burnDamage() * power, t.owner, Element.FIRE);
            game.secondaryHit(team, lane, slot, tier.damage() * power, t.type.element(), t.owner,
                    origin.x(), origin.y());
        }
    }

    // Both weapons fire along their saved bearing, including through empty lanes.
    static void fireLine(TowerDefense game, int team, Lane lane, int cell, Turret t,
                         DefenseBalance.ComboLevel tier, boolean ready) {
        Cell origin = CELLS.get(cell);
        int tick = game.tick, range = tier.range();
        boolean rail = t.type.dual() == Dual.RAILGUN;
        double ux = Math.cos(t.streamDirection), uy = Math.sin(t.streamDirection);
        double damage = t.type.damage() * t.damagePower();
        if (rail && lane.piercing.length < lane.size) lane.piercing = new long[lane.enemies.length];
        int count = 0;
        for (int slot = 0; slot < lane.size; slot++) {
            Creep c = lane.enemies[slot];
            if (c == null || !c.targetable(game.tick)) continue;
            double x = c.x - origin.x(), y = c.y - origin.y(), along = x * ux + y * uy;
            if (along < -1e-8 || x * x + y * y > range * range || Math.abs(x * uy - y * ux) > tier.effectRadius() + 1e-8) continue;
            if (rail) {
                // Sort by forward distance, then spawn order. Low 16 bits cover the lane cap and all summons.
                lane.piercing[count++] = (Math.round(along * 1_000_000) << 16) | slot;
                continue;
            }
            if (c.jetTick != tick) {
                if (c.jetTick != tick - 1) c.wetSince = tick;
                c.jetTick = tick;
                if (tick - c.wetSince >= 180 && tick >= c.pushReady) {
                    c.pushBack(tick);
                    c.pushReady = tick + 300;
                }
            }
            if (ready) game.secondaryHit(team, lane, slot, damage, Element.WATER, t.owner, origin.x(), origin.y());
        }
        if (!rail) {
            if (t.streamTick != tick - 1) t.streamStart = tick;
            t.streamTick = tick;
            return;
        }
        Arrays.sort(lane.piercing, 0, count);
        double reach = range;
        for (int i = 0; i < count; i++) {
            int slot = (int) (lane.piercing[i] & 0xffff);
            if (lane.enemies[slot].parry()) {
                reach = (lane.piercing[i] >> 16) / 1e6;
                break;
            }
            double hit = damage * (1 + .3 * Math.min(i, 10));
            game.secondaryHit(team, lane, slot, hit, Element.PHYSICAL, t.owner, origin.x(), origin.y());
        }
        if (game.shots.size() < TEAMS * CELLS.size())
            game.shots.add(new Shot(team, cell, -1, origin.x() + reach * ux, origin.y() + reach * uy,
                    game.tick, 0, List.of(), null, null));
    }
}
