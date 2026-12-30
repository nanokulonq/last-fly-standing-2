package game;

import static game.TowerDefense.*;

/** Enemy detours leave route progress untouched. After the bait is gone, walk back to the departure point. */
final class DefenseBait {
    enum Item implements DefenseItems.Item { BAIT }
    record View(double x, double y, int hp, int until) {}

    final double x, y;
    final int radius, until;
    int hp;

    DefenseBait(double x, double y, DefenseTalentSettings s, int tick) {
        if (!(x >= 0 && x <= DefenseMap.WIDTH && y >= 0 && y <= DefenseMap.HEIGHT)) throw DefenseItems.invalid();
        this.x = x;
        this.y = y;
        hp = s.baitHp();
        radius = s.baitRadius();
        until = tick + s.baitSeconds() * 60;
    }

    View view() { return new View(x, y, hp, until); }

    static void attract(Creep c, Lane lane, int tick) {
        if (!c.targetable(tick) || c.carried) return;
        if (c.bait != null && c.bait.hp > 0 && tick < c.bait.until) return;
        c.bait = null;
        c.baitStrike = 0;
        double nearest = Double.POSITIVE_INFINITY;
        for (DefenseBait bait : lane.baits) {
            double d = Math.hypot(c.x - bait.x, c.y - bait.y);
            if (d > bait.radius || d >= nearest || bait.hp <= 0) continue;
            c.bait = bait;
            nearest = d;
        }
        if (c.bait != null && !c.diverted) {
            c.returnX = c.x;
            c.returnY = c.y;
            c.diverted = true;
            c.wall = null;
            c.attackAt = 0;
        }
    }

    static boolean walk(Creep c, double step, int tick) {
        double x = c.bait == null ? c.returnX : c.bait.x;
        double y = c.bait == null ? c.returnY : c.bait.y;
        double distance = Math.hypot(x - c.x, y - c.y);
        if (distance > step) {
            c.x += step * (x - c.x) / distance;
            c.y += step * (y - c.y) / distance;
        } else {
            c.x = x;
            c.y = y;
            if (c.bait == null) {
                c.diverted = false;
                return false;
            }
            if (c.baitStrike == 0) c.baitStrike = tick + c.type.attackTicks();
        }
        return true;
    }

    static boolean strike(Creep c, int tick) {
        if (c.bait == null || c.bait.hp <= 0 || c.baitStrike == 0) return false;
        if (c.stunUntil > tick || c.frozenUntil > tick) c.baitStrike++;
        if (tick < c.baitStrike) return false;
        c.baitStrike = tick + c.type.attackTicks();
        c.bait.hp = Math.max(0, c.bait.hp - c.strikeDamage(c.type.damage()));
        return true;
    }
}
