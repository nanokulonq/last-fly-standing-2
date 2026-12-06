package game;

/** A simulation-owned enemy identity. Encounter adapters own geometry and eligibility rules. */
abstract class CombatTarget {
    final String id;
    final Engine.HitBoss presentation;
    final Effects effects = new Effects();
    final SwarmStrike swarm = new SwarmStrike();
    private long life;
    private boolean interruptionPending;
    private int interruptedAt;

    CombatTarget(String id, Engine.HitBoss presentation) {
        this.id = id;
        this.presentation = presentation;
    }

    final long life() { return life; }
    final void nextStage() { life++; interruptionPending = false; swarm.clear(); }
    /** Called only outside collision traversals; must not remove independent arena objects. */
    void interruptAttacks(Engine e, int now) { }
    final boolean canAct(int now) { return !effects.stunned(now); }
    final void stun(int now, int until) {
        boolean allowed = canAct(now);
        effects.stunUntil = Math.max(effects.stunUntil, until);
        queueInterruption(now, allowed);
    }
    final void freeze(int now, double power, int until) {
        boolean allowed = canAct(now);
        effects.freezePower = power; effects.freezeUntil = until;
        if (power >= 1) effects.freezeStunUntil = Math.max(effects.freezeStunUntil, until);
        queueInterruption(now, allowed);
    }
    private void queueInterruption(int now, boolean previouslyAllowed) {
        if (previouslyAllowed && !canAct(now) && !interruptionPending) {
            interruptionPending = true; interruptedAt = now;
        }
    }
    final void flushInterruption(Engine e) {
        if (!interruptionPending) return;
        interruptionPending = false;
        interruptAttacks(e, interruptedAt);
    }
    final void resetEffects() { effects.reset(); swarm.clear(); interruptionPending = false; }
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
        int meltInterval = 60;
        int stacks, meltAt, freezeUntil, freezeStunUntil, stunUntil, frostOwner, freezeOwner;
        double freezePower, remainder;
        void resetFrost() { meltInterval = 60; stacks = meltAt = freezeUntil = freezeStunUntil = frostOwner = freezeOwner = 0; freezePower = remainder = 0; }
        void reset() { resetFrost(); stunUntil = 0; }
        void melt(int now) { if (stacks > 0 && now >= meltAt) { stacks--; meltAt = now + meltInterval; } }
        boolean frozen(int now) { return now < freezeStunUntil || now < freezeUntil && freezePower >= 1; }
        boolean stunned(int now) { return now < stunUntil || frozen(now); }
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
