package game;

/** Immutable birth definitions; style IDs are wire contracts, independent of class order. */
final class Projectiles {
    static final double GUIDE_RANGE = 720;
    private static final double GUIDE_CONE = Math.toRadians(18), GUIDE_TURN = Math.toRadians(120) * Engine.DT;
    enum HitBehavior {
        NONE, INERTIA,
        FROST { @Override void hitTarget(Engine e, CombatTarget target) { Cryo.frostHit(e, target); } };
        void hitTarget(Engine e, CombatTarget target) { }
    }
    record Definition(int styleId, HitBehavior hitBehavior) { }

    static final Definition ACE = new Definition(0, HitBehavior.INERTIA);
    static final Definition QUEEN = new Definition(1, HitBehavior.NONE);
    static final Definition ICE = new Definition(2, HitBehavior.FROST);
    static final Definition VOLT = new Definition(3, HitBehavior.NONE);
    static final Definition EMPOWERED_VOLT = new Definition(4, HitBehavior.NONE);
    static final Definition SLIME = new Definition(5, HitBehavior.NONE);
    static final Definition SNOW = new Definition(6, HitBehavior.FROST);
    static final Definition SPORE = new Definition(7, HitBehavior.NONE);
    static final Definition FREEZING_RAY = new Definition(8, HitBehavior.NONE);
    static final Definition ARC = new Definition(9, HitBehavior.NONE);
    static final Definition GUIDED_ACE = new Definition(10, HitBehavior.INERTIA);
    static final Definition TRACER = new Definition(11, HitBehavior.INERTIA);
    static final Definition FAN_TRACER = new Definition(12, HitBehavior.INERTIA);
    static final Definition TRACER_BURST = new Definition(13, HitBehavior.NONE);
    static final Definition ACE_ECHO = new Definition(14, HitBehavior.NONE);
    static final Definition ACE_DISC = new Definition(15, HitBehavior.NONE);
    // Distinct birth identities for gameplay, with the same Queen style on the wire.
    static final Definition COMPANION = new Definition(QUEEN.styleId(), HitBehavior.NONE);
    static final Definition GUIDED_COMPANION = new Definition(QUEEN.styleId(), HitBehavior.NONE);

    static Definition sample(Engine e, Engine.Player p) {
        return p.kit.projectile(e, p);
    }

    static boolean guide(Engine e, Engine.Bullet shot, double range, double maximumDegrees) {
        double rangeSquared = range * range;
        double heading = Math.atan2(shot.vy, shot.vx), offset = angleDelta(heading, shot.launchAngle);
        double desired = offset, smallest = GUIDE_CONE;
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
        double maximum = Math.toRadians(maximumDegrees);
        double turn = Engine.clamp(Engine.clamp(desired, -maximum, maximum) - offset, -GUIDE_TURN, GUIDE_TURN);
        if (Math.abs(turn) < 1e-6) return false;
        double speed = Math.hypot(shot.vx, shot.vy);
        shot.vx = Math.cos(heading + turn) * speed;
        shot.vy = Math.sin(heading + turn) * speed;
        return true;
    }

    private static double angleDelta(double angle, double reference) {
        return Math.IEEEremainder(angle - reference, Math.TAU);
    }
}
