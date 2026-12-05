package game;

/** Immutable birth definitions; style IDs are wire contracts, independent of class order. */
final class Projectiles {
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

    static Definition sample(Engine e, Engine.Player p) {
        return p.kit.projectile(e, p);
    }
}
