package game;

import java.nio.ByteBuffer;
import java.util.Random;

import static game.KirillSettings.ticks;

/**
 * Andrey and Dima replace Kirill after the angel carries him away. Andrey uses the encounter's primary body,
 * Dima is a separate combat target. Their thrown items live in {@link KirillHazards}.
 */
final class KirillDuo {
    /** Andrey keeps this distance from the cluster he targets; Dima closes in to this distance. */
    static final double ANDREY_RANGE = 320, DIMA_RANGE = 90, CLUSTER_RADIUS = 300, SPAWN_OFFSET = 300;
    /** A fly death caused by Dima heals both bosses by this fraction of their current HP. */
    static final double KILL_HEAL = .2;
    static final int BYTES = 56;

    double dimaX, dimaY, dimaOldX, dimaOldY, dimaHp;
    int andreyFacing = 1, dimaFacing = 1, andreyClock, dimaClock, nextThrow, nextVolley, andreyThrowTick, dimaThrowTick;
    private final Random random = new Random();

    void reset() {
        dimaX = dimaY = dimaOldX = dimaOldY = dimaHp = 0;
        andreyFacing = dimaFacing = 1;
        andreyClock = dimaClock = andreyThrowTick = dimaThrowTick = 0;
        nextThrow = nextVolley = 0;
    }

    /** Dima's entry point is fixed when the angel arrives so the cutscene can walk him in. */
    void place(Engine e) {
        double x = e.body().x;
        dimaX = dimaOldX = Engine.clamp(x + (x < ArenaBounds.CENTER_X ? SPAWN_OFFSET : -SPAWN_OFFSET), 120, ArenaBounds.WIDTH - 120);
        dimaY = dimaOldY = e.body().y;
    }

    void begin(Engine e) {
        KirillSettings settings = e.settings.kirill();
        e.body().hp = e.bossMaxHp();
        dimaHp = e.combat().dimaHp();
        andreyClock = dimaClock = 0;
        nextThrow = ticks(settings.andreyThrowInterval());
        nextVolley = ticks(settings.dimaVolleyInterval());
        dimaOldX = dimaX;
        dimaOldY = dimaY;
    }

    boolean andreyAlive(Engine e) { return e.body().hp > 0; }
    boolean dimaAlive() { return dimaHp > 0; }

    void interruptAndrey(Engine e, int now) { nextThrow = andreyClock + ticks(e.settings.kirill().andreyThrowInterval()); }
    void interruptDima(Engine e, int now) { nextVolley = dimaClock + ticks(e.settings.kirill().dimaVolleyInterval()); }

    void step(Engine e, KirillHazards hazards, CombatTarget dima) {
        KirillSettings settings = e.settings.kirill();
        dimaOldX = dimaX;
        dimaOldY = dimaY;
        CombatTarget andrey = e.targets.primary();
        if (andreyAlive(e) && e.classes.advance(e, andrey)) {
            andreyClock++;
            double[] aim = cluster(e, e.body().x, e.body().y);
            if (aim != null) {
                double dx = aim[0] - e.body().x, dy = aim[1] - e.body().y, length = Math.hypot(dx, dy);
                double move = Math.min(settings.andreySpeed() * Engine.DT * e.classes.movementScale(e, andrey), Math.max(0, length - ANDREY_RANGE));
                if (length > 0) {
                    e.body().angle = Math.atan2(dy, dx);
                    e.body().x = Engine.clamp(e.body().x + dx / length * move, settings.bodyRadiusX(), ArenaBounds.WIDTH - settings.bodyRadiusX());
                    e.body().y = Engine.clamp(e.body().y + dy / length * move, settings.bodyRadiusY(), ArenaBounds.HEIGHT - settings.bodyRadiusY());
                    if (Math.abs(dx) > 1e-6) andreyFacing = dx < 0 ? -1 : 1;
                }
                if (andreyClock >= nextThrow) {
                    nextThrow = andreyClock + ticks(settings.andreyThrowInterval());
                    andreyThrowTick = e.motionTick;
                    hazards.throwAndreyItem(e, Math.atan2(aim[1] - e.body().y, aim[0] - e.body().x), random.nextInt(KirillHazards.ANDREY_ITEMS));
                }
            }
        }
        if (dimaAlive() && e.classes.advance(e, dima)) {
            dimaClock++;
            Engine.Player target = MentorEncounter.nearest(e, dimaX, dimaY);
            if (target != null) {
                double dx = target.x - dimaX, dy = target.y - dimaY, length = Math.hypot(dx, dy);
                double move = Math.min(settings.dimaSpeed() * Engine.DT * e.classes.movementScale(e, dima), Math.max(0, length - DIMA_RANGE));
                if (length > 0) {
                    dimaX = Engine.clamp(dimaX + dx / length * move, settings.bodyRadiusX(), ArenaBounds.WIDTH - settings.bodyRadiusX());
                    dimaY = Engine.clamp(dimaY + dy / length * move, settings.bodyRadiusY(), ArenaBounds.HEIGHT - settings.bodyRadiusY());
                    if (Math.abs(dx) > 1e-6) dimaFacing = dx < 0 ? -1 : 1;
                }
            }
            if (dimaClock >= nextVolley) {
                nextVolley = dimaClock + ticks(settings.dimaVolleyInterval());
                dimaThrowTick = e.motionTick;
                int count = settings.dimaVolleyCount();
                double offset = random.nextDouble(0, Math.PI * 2);
                for (int i = 0; i < count; i++)
                    hazards.throwDimaItem(e, dimaX, dimaY, offset + i * Math.PI * 2 / count, random.nextInt(KirillHazards.DIMA_ITEMS));
            }
        }
    }

    /**
     * Center of the densest group of living flies: the fly with the most neighbors inside {@link #CLUSTER_RADIUS}
     * (ties go to the fly nearest the thrower), averaged with those neighbors. An active decoy overrides it.
     */
    static double[] cluster(Engine e, double x, double y) {
        int decoy = e.pickups.decoyTarget(e, x, y);
        if (decoy != 0) {
            Engine.Player p = e.pickups.target(e, decoy);
            if (p != null) return new double[] { p.x, p.y };
        }
        Engine.Player best = null;
        int bestCount = 0;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (Engine.Player p : e.players.values()) {
            if (!p.alive()) continue;
            int count = 0;
            for (Engine.Player q : e.players.values()) if (q.alive() && Math.hypot(q.x - p.x, q.y - p.y) <= CLUSTER_RADIUS) count++;
            double distance = Math.hypot(p.x - x, p.y - y);
            if (count > bestCount || count == bestCount && distance < bestDistance) {
                best = p;
                bestCount = count;
                bestDistance = distance;
            }
        }
        if (best == null) return null;
        double sx = 0, sy = 0;
        for (Engine.Player q : e.players.values()) if (q.alive() && Math.hypot(q.x - best.x, q.y - best.y) <= CLUSTER_RADIUS) {
            sx += q.x;
            sy += q.y;
        }
        return new double[] { sx / bestCount, sy / bestCount };
    }

    /** Dima heals part of his maximum HP for each damaging hit; a kill heals both bosses by 20% of their current HP. */
    void dimaHit(Engine e, boolean killed) {
        if (!dimaAlive()) return;
        double max = e.combat().dimaHp();
        dimaHp = Math.min(max, Engine.round(dimaHp + max * e.settings.kirill().dimaHitHeal() / 100));
        if (!killed) return;
        dimaHp = Math.min(max, Engine.round(dimaHp * (1 + KILL_HEAL)));
        if (andreyAlive(e)) e.body().hp = Math.min(e.bossMaxHp(), Engine.round(e.body().hp * (1 + KILL_HEAL)));
    }

    double damageDima(double amount) {
        double actual = Math.min(dimaHp, Engine.round(amount));
        dimaHp = Engine.round(dimaHp - actual);
        return actual;
    }

    void frame(Engine e, ByteBuffer out, CombatTarget dima) {
        out.putFloat((float) dimaX).putFloat((float) dimaY).putFloat((float) dimaHp).putFloat((float) e.combat().dimaHp())
                .putFloat((float) e.combat().andreyHp()).putInt(andreyFacing).putInt(dimaFacing)
                .putInt(andreyThrowTick).putInt(dimaThrowTick);
        CombatTarget.Effects f = dima.effects;
        boolean frozen = f.frozen(e.motionTick);
        out.putInt(f.stacks).putInt(frozen ? Math.max(f.freezeStunUntil, f.freezePower >= 1 ? f.freezeUntil : 0) : f.freezeUntil)
                .putFloat(frozen ? 1 : (float) f.freezePower).putFloat((float) e.classes.scale(e, dima)).putInt(f.stunUntil);
    }
}
