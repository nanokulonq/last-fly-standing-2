package game;

/** Immutable birth definitions; style IDs are wire contracts, independent of class order. */
final class Projectiles {
    enum HitBehavior { NONE, INERTIA, FROST }
    record Definition(int styleId, HitBehavior hitBehavior) { }

    static final Definition ACE = new Definition(0, HitBehavior.INERTIA);
    static final Definition QUEEN = new Definition(1, HitBehavior.NONE);
    static final Definition ICE = new Definition(2, HitBehavior.FROST);
    static final Definition VOLT = new Definition(3, HitBehavior.NONE);
    static final Definition EMPOWERED_VOLT = new Definition(4, HitBehavior.NONE);

    static Definition sample(Engine e, Engine.Player p) {
        return Volt.charged(e, p) ? EMPOWERED_VOLT : p.kit.kind.projectile;
    }
}
