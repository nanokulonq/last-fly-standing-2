package game;

import java.nio.ByteBuffer;

/** One reserved dive or active poison per combat target and life stage. */
final class SwarmStrike {
    static final int RECORD_BYTES = 32, DIVE_TICKS = 30, POISON_TICKS = 300;
    private static final int PULSE_TICKS = 60;
    private static final int EFFECT_PERCENT_PER_COMPANION = 15;
    private int impactAt, nextPulse, brood, owner;
    private double originX, originY;

    void launch(int now, Engine.Player source, int count) {
        impactAt = now + DIVE_TICKS;
        nextPulse = impactAt + PULSE_TICKS;
        brood = count;
        owner = source.id;
        originX = source.x;
        originY = source.y;
    }

    void clear() { brood = 0; }

    boolean active(int now) { return brood > 0 && now < impactAt + POISON_TICKS; }
    boolean visible(int now, CombatTarget target) { return active(now) && target.eligible(); }

    double speed(int now) {
        return now >= impactAt && active(now) ? Math.max(0, 100 - EFFECT_PERCENT_PER_COMPANION * brood) / 100.0 : 1;
    }
    double incomingDamage(int now) {
        // The last poison pulse still receives the debuff before clearing it.
        return brood > 0 && now >= impactAt && now <= impactAt + POISON_TICKS ? 1 + EFFECT_PERCENT_PER_COMPANION * brood / 100.0 : 1;
    }

    boolean step(Engine e, CombatTarget target) {
        if (brood == 0) return false;
        if (!target.eligible()) {
            clear();
            return false;
        }
        int now = e.motionTick;
        if (now != nextPulse) return false;
        nextPulse += PULSE_TICKS;
        e.targets.damage(target, target.life(), 3.0 * brood, -now, Projectiles.QUEEN.styleId(), owner);
        if (now >= impactAt + POISON_TICKS) clear();
        return e.cinematic() || e.encounter.defeated(e);
    }

    void frame(ByteBuffer out, CombatTarget target) {
        out.putInt(target.presentation.ordinal()).putInt(owner).putInt(impactAt).putInt(brood)
                .putFloat((float) originX).putFloat((float) originY).putFloat((float) target.x()).putFloat((float) target.y());
    }
}
