package game;

import java.nio.ByteBuffer;

import static game.KirillSettings.ticks;

/** One warning and straight pass at a time, with a bounded hit history for the current pass. */
final class YaroslavCar {
    enum Phase { COOLDOWN, WARNING, DRIVING }

    static final int BYTES = 52;
    private static final int COOLDOWN = ticks(1.35), WARNING = ticks(.65);
    private static final double OVERSHOOT = 190, MAX_PASS = 1050, KNOCKBACK = 112, SPAWN_OFFSET = 245;
    private final int[] hits = new int[Engine.MAX_PLAYERS];
    private int hitCount, remaining, readyAt;
    Phase phase = Phase.COOLDOWN;
    double x, y, oldX, oldY, hp, angle, endX, endY;

    void reset() {
        x = y = oldX = oldY = hp = angle = endX = endY = 0;
        readyAt = 0;
        cooldown();
    }

    void place(Engine e) {
        KirillSettings settings = e.settings.kirill();
        double rx = settings.yaroslavRadiusX(), ry = settings.yaroslavRadiusY();
        x = oldX = endX = Engine.clamp(e.body().x, rx, ArenaBounds.WIDTH - rx);
        double direction = e.body().y < ArenaBounds.CENTER_Y ? 1 : -1;
        y = oldY = endY = Engine.clamp(e.body().y + direction * SPAWN_OFFSET, ry, ArenaBounds.HEIGHT - ry);
        angle = x < ArenaBounds.CENTER_X ? 0 : Math.PI;
    }

    void begin(Engine e) { hp = e.combat().yaroslavHp(); }
    boolean alive() { return hp > 0; }

    private void cooldown() {
        phase = Phase.COOLDOWN;
        remaining = COOLDOWN;
        hitCount = 0;
    }

    void interrupt(int now) {
        if (phase == Phase.COOLDOWN) return;
        cooldown();
        remaining = 0;
        readyAt = now + COOLDOWN;
    }

    double damage(double amount) {
        double actual = Math.min(hp, Engine.round(amount));
        hp = Engine.round(hp - actual);
        if (!alive()) cooldown();
        return actual;
    }

    void step(Engine e, CombatTarget target) {
        oldX = x;
        oldY = y;
        if (!alive() || !e.targets.canAct(target)) return;
        boolean advance = e.classes.advance(e, target);
        KirillSettings settings = e.settings.kirill();
        switch (phase) {
            case COOLDOWN -> {
                if (advance && remaining > 0) remaining--;
                if (advance && remaining == 0 && e.motionTick >= readyAt && settings.yaroslavSpeed() > 0)
                    aim(e, settings);
            }
            case WARNING -> {
                if (advance && --remaining == 0) phase = Phase.DRIVING;
            }
            case DRIVING -> {
                double distance = Math.hypot(endX - x, endY - y);
                double travel = advance ? settings.yaroslavSpeed() * Engine.DT * e.classes.movementScale(e, target) : 0;
                if (travel >= distance) {
                    x = endX;
                    y = endY;
                } else if (travel > 0) {
                    x += (endX - x) * travel / distance;
                    y += (endY - y) * travel / distance;
                }
                runOver(e, target);
                if (travel >= distance) cooldown();
            }
        }
    }

    private void aim(Engine e, KirillSettings settings) {
        Engine.Player fly = MentorEncounter.nearest(e, x, y);
        if (fly == null) return;
        double dx = fly.x - x, dy = fly.y - y;
        double distance = Math.hypot(dx, dy);
        // Aim inward if the target overlaps the car or is beyond a wall the car is already touching.
        double dirX = distance > 1e-6 ? dx / distance : 0, dirY = distance > 1e-6 ? dy / distance : 0;
        double length = passLength(dirX, dirY, distance, settings);
        if (length < 1) {
            dx = ArenaBounds.CENTER_X - x;
            dy = ArenaBounds.CENTER_Y - y;
            double center = Math.hypot(dx, dy);
            dirX = center > 1e-6 ? dx / center : 1;
            dirY = center > 1e-6 ? dy / center : 0;
            length = passLength(dirX, dirY, distance, settings);
        }
        angle = Math.atan2(dirY, dirX);
        endX = x + dirX * length;
        endY = y + dirY * length;
        phase = Phase.WARNING;
        remaining = WARNING;
    }

    private double passLength(double dx, double dy, double distance, KirillSettings settings) {
        if (dx == 0 && dy == 0) return 0;
        double rx = settings.yaroslavRadiusX(), ry = settings.yaroslavRadiusY();
        double wallX = dx > 0 ? (ArenaBounds.WIDTH - rx - x) / dx : dx < 0 ? (rx - x) / dx : MAX_PASS;
        double wallY = dy > 0 ? (ArenaBounds.HEIGHT - ry - y) / dy : dy < 0 ? (ry - y) / dy : MAX_PASS;
        return Math.min(Math.min(wallX, wallY), Math.min(MAX_PASS, distance + OVERSHOOT));
    }

    double entry(KirillSettings settings, double fromX, double fromY, double toX, double toY, double padding) {
        double rx = settings.yaroslavRadiusX() + padding, ry = settings.yaroslavRadiusY() + padding;
        return Engine.ellipseEntry((fromX - oldX) / rx, (fromY - oldY) / ry, (toX - x) / rx, (toY - y) / ry);
    }

    private void runOver(Engine e, CombatTarget target) {
        for (Engine.Player p : e.players.values()) {
            if (!e.targets.canAct(target)) break;
            if (!e.vulnerable(p) || hitCount == hits.length || alreadyHit(p.id)
                    || !Double.isFinite(entry(e.settings.kirill(), p.beforeX, p.beforeY, p.x, p.y, Engine.PLAYER_RADIUS))) continue;
            hits[hitCount++] = p.id;
            if (Classes.hurt(e, p, e.combat().yaroslavRunover(), oldX, oldY) && e.vulnerable(p)
                    && e.motionTick >= p.forcedUntil)
                e.displace(p, Math.cos(angle) * KNOCKBACK, Math.sin(angle) * KNOCKBACK, 15);
        }
    }

    private boolean alreadyHit(int id) {
        for (int i = 0; i < hitCount; i++) if (hits[i] == id) return true;
        return false;
    }

    void frame(Engine e, ByteBuffer out, CombatTarget target) {
        out.putFloat((float) x).putFloat((float) y).putFloat((float) hp).putFloat((float) e.combat().yaroslavHp())
                .putFloat((float) angle).putFloat((float) endX).putFloat((float) endY).putInt(phase.ordinal());
        CombatTarget.Effects f = target.effects;
        boolean frozen = f.frozen(e.motionTick);
        out.putInt(f.stacks).putInt(frozen ? Math.max(f.freezeStunUntil, f.freezePower >= 1 ? f.freezeUntil : 0) : f.freezeUntil)
                .putFloat(frozen ? 1 : (float) f.freezePower).putFloat((float) e.classes.scale(e, target)).putInt(f.stunUntil);
    }
}
