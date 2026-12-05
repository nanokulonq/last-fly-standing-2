package game;

import java.nio.ByteBuffer;

/** Full-Inertia weapon extensions and bounded, life-bound tracer marks. */
final class AceTracer {
    static final int MAGIC = 0x41434531, RECORD_BYTES = 36, LIMIT = 32, DURATION = 5 * 60, PELLETS = 5, HITS_PER_STACK = 3;
    static final double BASE_CHANCE_PERCENT = 2, GUIDE_RANGE = 720, PELLET_FRACTION = .05, BURST_FRACTION = .15;
    private static final double FAN_STEP = Math.toRadians(8), CONE = Math.toRadians(18), TURN = Math.toRadians(120) * Engine.DT;

    private static final class Mark {
        CombatTarget target;
        long life;
        int volley, until, keepUntil, pellets, hits;
        boolean fan;

        boolean valid(Engine e) {
            return target != null && target.eligible() && e.targets.current(target, life);
        }
        boolean active(Engine e) {
            return (!fan || pellets >= 2) && hits >= 0 && until > e.motionTick && valid(e);
        }
    }

    private final Mark[] marks = new Mark[LIMIT];
    AceTracer() { for (int i = 0; i < LIMIT; i++) marks[i] = new Mark(); }
    void clear() { for (Mark mark : marks) mark.target = null; }
    void prune(Engine e) {
        for (Mark mark : marks) if (mark.target != null && (mark.keepUntil <= e.motionTick || !mark.valid(e))) mark.target = null;
    }

    static boolean fire(Engine e, Engine.Player p, boolean proc) {
        if (proc && p.equipped == MetaProgress.Node.WIDE_FRONT) {
            if (e.projectileCount() <= Engine.CAP - PELLETS) {
                int volley = e.nextBullet + 1;
                for (int i = 0; i < PELLETS; i++) {
                    double angle = p.angle + (i - PELLETS / 2) * FAN_STEP;
                    e.spawnOwned(p, p.x, p.y, angle, 0, Projectiles.FAN_TRACER).fanVolley = volley;
                }
                return true;
            }
            proc = false;
        }
        double damage = Classes.damage(e, p) * (proc ? 10 : 1);
        return e.spawnOwned(p, p.x, p.y, p.angle, damage, proc ? Projectiles.TRACER : Projectiles.GUIDED_ACE) != null;
    }

    static boolean guide(Engine e, Engine.Bullet shot) {
        boolean fan = shot.definition == Projectiles.FAN_TRACER;
        if (!fan && shot.definition != Projectiles.GUIDED_ACE && shot.definition != Projectiles.TRACER) return false;
        Engine.Player owner = e.players.get(shot.owner);
        if (owner == null || !owner.alive() || !(owner.kit instanceof Ace ace) || !ace.full(e, owner)) return false;
        double range = Upgrades.aceGuideRange(owner.upgrades.count(Upgrades.Card.LEAD_SIGHT));
        double rangeSquared = range * range;
        double heading = Math.atan2(shot.vy, shot.vx), offset = angleDelta(heading, shot.launchAngle);
        double desired = offset, smallest = CONE;
        var targets = e.targets.all();
        for (int i = 0; i < targets.size(); i++) {
            CombatTarget target = targets.get(i);
            if (!target.eligible()) continue;
            double dx = target.x() - shot.x, dy = target.y() - shot.y;
            if (dx * dx + dy * dy > rangeSquared || dx * shot.vx + dy * shot.vy <= 0) continue;
            double direction = angleDelta(Math.atan2(dy, dx), shot.launchAngle);
            if (Math.abs(direction) < smallest) {
                smallest = Math.abs(direction);
                desired = direction;
            }
        }
        double maximum = Math.toRadians(fan ? 6 : 14);
        double turn = Engine.clamp(Engine.clamp(desired, -maximum, maximum) - offset, -TURN, TURN);
        if (Math.abs(turn) < 1e-6) return false;
        double speed = Math.hypot(shot.vx, shot.vy);
        shot.vx = Math.cos(heading + turn) * speed;
        shot.vy = Math.sin(heading + turn) * speed;
        return true;
    }

    private static double angleDelta(double angle, double reference) {
        return Math.IEEEremainder(angle - reference, Math.TAU);
    }

    void attach(Engine e, Engine.Player owner, CombatTarget target, Engine.Bullet shot) {
        boolean fan = shot.definition == Projectiles.FAN_TRACER;
        int volley = fan ? shot.fanVolley : shot.id;
        Mark free = null;
        for (Mark mark : marks) {
            if (mark.target == target && mark.life == target.life() && mark.volley == volley) {
                if (fan && mark.hits >= 0) {
                    if (mark.pellets == 1) {
                        mark.until = e.motionTick + Upgrades.aceFanMarkTicks(owner.upgrades.count(Upgrades.Card.SUSTAINED_BARRAGE));
                        mark.keepUntil = Math.max(mark.keepUntil, mark.until);
                        mark.pellets++;
                    } else if (e.motionTick < mark.until) mark.pellets++;
                }
                return;
            }
            if (free == null && (mark.target == null || mark.keepUntil <= e.motionTick || !mark.valid(e))) free = mark;
        }
        if (free == null) return;
        free.target = target; free.life = target.life(); free.volley = volley;
        free.until = fan ? 0 : e.motionTick + DURATION;
        // Keep a fan's identity until its last possible pellet expires, including after detonation.
        free.keepUntil = fan ? e.motionTick + (int)Math.ceil((Engine.BULLET_LIFETIME - shot.age) / Engine.DT) + 1 : free.until;
        free.fan = fan;
        free.pellets = 1;
        free.hits = 0;
    }

    void charge(Engine e, Engine.Player p, CombatTarget target) {
        for (Mark mark : marks) {
            if (mark.target != target || !mark.active(e)) continue;
            if (++mark.hits < required(mark)) continue;
            if (mark.fan) mark.hits = -1;
            else mark.target = null;
            e.targets.damage(target, mark.life, target.hp() * BURST_FRACTION, -mark.volley, Projectiles.TRACER_BURST.styleId(), p.id);
            if (e.cinematic()) return;
        }
    }

    private static int required(Mark mark) {
        return HITS_PER_STACK * mark.pellets;
    }

    static int frameCount(Engine e) {
        if (e.state != Engine.State.PLAYING || e.waveCleared) return 0;
        int count = 0;
        for (Engine.Player p : e.players.values()) if (p.alive() && p.kit instanceof Ace ace && ace.tracer != null)
            for (Mark mark : ace.tracer.marks) if (mark.active(e)) count++;
        return count;
    }

    static void frame(Engine e, ByteBuffer out, int count) {
        out.putInt(MAGIC).putInt(count);
        for (Engine.Player p : e.players.values()) if (p.alive() && p.kit instanceof Ace ace && ace.tracer != null)
            for (Mark mark : ace.tracer.marks) if (mark.active(e)) {
                out.putInt(p.id).putInt(mark.volley).putInt(mark.target.presentation.ordinal()).putInt(mark.until)
                        .putInt(mark.hits).putInt(required(mark))
                        .putFloat((float)Engine.clamp(mark.target.x(), 0, ArenaBounds.WIDTH))
                        .putFloat((float)Engine.clamp(mark.target.y(), 0, ArenaBounds.HEIGHT))
                        .putFloat((float)Math.max(1, Math.max(mark.target.radiusX(), mark.target.radiusY())));
            }
    }
}
