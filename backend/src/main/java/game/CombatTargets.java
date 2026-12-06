package game;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

/** Bounded current-encounter targets and life-bound damage, owned by the simulation thread. */
final class CombatTargets {
    static final int LIMIT = 16;
    private final Engine engine;
    private List<CombatTarget> all = List.of();

    CombatTargets(Engine engine) { this.engine = engine; }
    List<CombatTarget> all() { return all; }
    void beginEncounter() {
        List<CombatTarget> next = engine.encounter.createTargets(engine);
        if (next.isEmpty() || next.size() > LIMIT) throw new IllegalArgumentException("Invalid combat target count.");
        var ids = new HashSet<String>();
        for (CombatTarget target : next)
            if (target == null || target.id == null || target.id.isBlank() || !ids.add(target.id))
                throw new IllegalArgumentException("Combat targets require unique stable IDs.");
        all = List.copyOf(next);
    }
    CombatTarget get(Engine.HitBoss presentation) {
        for (int i = 0; i < all.size(); i++) {
            CombatTarget target = all.get(i);
            if (target.presentation == presentation) return target;
        }
        return null;
    }
    CombatTarget primary() { return get(engine.primaryBoss()); }
    CombatTarget nearestEligible(double x, double y) {
        CombatTarget nearest = null;
        double distance = Double.POSITIVE_INFINITY;
        for (int i = 0; i < all.size(); i++) {
            CombatTarget target = all.get(i);
            if (!target.eligible()) continue;
            double dx = target.x() - x, dy = target.y() - y, squared = dx * dx + dy * dy;
            if (squared < distance) { distance = squared; nearest = target; }
        }
        return nearest;
    }
    void nextStage() { for (CombatTarget target : all) target.nextStage(); }
    void resetEffects() { for (CombatTarget target : all) target.resetEffects(); }
    void flushInterruptions() {
        for (int i = 0; i < all.size(); i++) all.get(i).flushInterruption(engine);
    }
    boolean current(CombatTarget target, long life) {
        for (CombatTarget registered : all) if (registered == target) return target.life() == life;
        return false;
    }
    boolean stunned(CombatTarget target) { return target != null && target.effects.stunned(engine.motionTick); }
    boolean canAct(CombatTarget target) { return target == null || target.canAct(engine.motionTick); }
    int stunUntil(CombatTarget target) { return target == null ? 0 : target.effects.stunUntil; }
    double damage(CombatTarget target, long life, double amount, int id, int style, int owner) {
        if (!current(target, life) || engine.cinematic() || !target.eligible()) return 0;
        return engine.damageBoss(target, amount, id, style, owner);
    }
    double damage(CombatTarget target, long life, double amount, int id, int style, int owner, double x, double y, double angle) {
        if (!current(target, life) || engine.cinematic() || !target.eligible()) return 0;
        return engine.damageBoss(target, amount, id, style, owner, x, y, angle);
    }

    /** Coalesce by identity and life; never transfer deferred hits to a replacement or revived target. */
    static final class DamageBatch {
        private final CombatTarget[] targets = new CombatTarget[LIMIT];
        private final long[] lives = new long[LIMIT];
        private final double[] amounts = new double[LIMIT];
        private int size;
        void add(CombatTarget target, double amount) {
            for (int i = 0; i < size; i++) if (targets[i] == target && lives[i] == target.life()) {
                amounts[i] = Math.min(WaveCombat.LIMIT, amounts[i] + amount); return;
            }
            if (size == LIMIT) return;
            targets[size] = target; lives[size] = target.life(); amounts[size++] = amount;
        }
        void clear() { Arrays.fill(targets, 0, size, null); size = 0; }
        void apply(Engine e, int id, int style, int owner) {
            int count = size; size = 0;
            for (int i = 0; i < count; i++) {
                CombatTarget target = targets[i]; targets[i] = null;
                e.targets.damage(target, lives[i], amounts[i], id, style, owner);
            }
        }
    }
}
