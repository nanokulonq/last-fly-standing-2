package game;

/** A simulation-owned enemy identity. Encounter adapters own geometry and eligibility rules. */
abstract class CombatTarget {
    final String id;
    final Engine.HitBoss presentation;
    final Effects effects = new Effects();
    private long life;

    CombatTarget(String id, Engine.HitBoss presentation) {
        this.id = id;
        this.presentation = presentation;
    }

    final long life() { return life; }
    final void nextStage() { life++; }
    abstract double x();
    abstract double y();
    abstract double radiusX();
    abstract double radiusY();
    abstract double hp();
    abstract double maxHp();
    abstract boolean active();
    abstract boolean vulnerable();
    abstract double damage(double amount);

    final boolean eligible() { return active() && hp() > 0 && vulnerable(); }
    final boolean touches(double x, double y, double radius) {
        double dx = Math.max(0, Math.abs(x - x()) - radiusX());
        double dy = Math.max(0, Math.abs(y - y()) - radiusY());
        return dx * dx + dy * dy <= radius * radius;
    }

    static final class Effects {
        int stacks, meltAt, freezeUntil, stunUntil;
        double freezePower, remainder;
        void resetFrost() { stacks = meltAt = freezeUntil = 0; freezePower = remainder = 0; }
        void reset() { resetFrost(); stunUntil = 0; }
        void melt(int now) { if (stacks > 0 && now >= meltAt) { stacks--; meltAt = now + 60; } }
        boolean stunned(int now) { return now < stunUntil; }
    }

    /** Common storage adapter; it contains no boss-specific eligibility or phase checks. */
    static class Primary extends CombatTarget {
        final Engine engine;
        Primary(Engine e) { super(e.encounter.id() + "/body", e.primaryBoss()); engine = e; }
        double x() { return engine.body().x; }
        double y() { return engine.body().y; }
        double radiusX() { return 53; }
        double radiusY() { return 105; }
        double hp() { return engine.body().hp; }
        double maxHp() { return engine.bossMaxHp(); }
        boolean active() { return true; }
        boolean vulnerable() { return engine.primaryVulnerable(); }
        double damage(double amount) { return engine.encounter.damage(engine, presentation, amount); }
    }
}
