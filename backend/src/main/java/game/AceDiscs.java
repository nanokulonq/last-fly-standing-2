package game;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;

/** Three fixed slots per Ace, including discs in flight or embedded in a target. */
final class AceDiscs {
    static final int MAGIC = 0x41434533, RECORD_BYTES = 24, LIMIT = 3;
    static final int ORBIT = 1, OUTBOUND = 2, RETURNING = 3, EMBEDDED = 4;
    static final double LAUNCH_DAMAGE_PERCENT = 1000, RETURN_RANGE = 1000, SAW_DAMAGE_PERCENT = 700;
    private static final double ORBIT_DAMAGE_PERCENT = 200;
    private static final double RADIUS = 15, SPEED = 960, CATCH_RADIUS = 24;
    private static final int SAW_DURATION = 180, SAW_INTERVAL = 30;
    private final Disc[] slots = {new Disc(), new Disc(), new Disc()};
    private final int[] salvoMasks = new int[CombatTargets.LIMIT];
    private final long[] salvoLives = new long[CombatTargets.LIMIT];
    private int charge;
    private boolean salvoCredited;
    private double angle;

    private static final class Disc {
        int mode, sawUntil, sawNext, contacts;
        double x, y, angle, distance, offsetX, offsetY;
        boolean fullSalvo;
        CombatTarget target;
        long targetLife;
        final long[] contactLives = new long[CombatTargets.LIMIT];

        void clear() {
            mode = contacts = 0;
            fullSalvo = false;
            target = null;
        }
    }

    void clear() {
        angle = charge = 0;
        for (Disc disc : slots) disc.clear();
    }

    void charge(Engine e, Engine.Player p) {
        int free = -1;
        for (int i = LIMIT - 1; i >= 0; i--) {
            int mode = slots[i].mode;
            if (mode > ORBIT) return;
            if (mode == 0) free = i;
        }
        if (free < 0 || ++charge < 5) return;
        charge = 0;
        orbit(e, p, slots[free], free);
    }

    void launch(Engine.Player p) {
        if (p.equipped == MetaProgress.Node.KINETIC_DISCS) return;
        boolean full = true;
        for (Disc disc : slots) full &= disc.mode == ORBIT;
        if (full) {
            Arrays.fill(salvoMasks, 0);
            salvoCredited = false;
        }
        for (Disc disc : slots) {
            if (disc.mode != ORBIT) continue;
            double dx = p.aimX - disc.x, dy = p.aimY - disc.y;
            disc.angle = dx == 0 && dy == 0 ? p.angle : Math.atan2(dy, dx);
            disc.mode = OUTBOUND;
            disc.distance = disc.contacts = 0;
            disc.fullSalvo = full;
        }
    }

    void step(Engine e, Engine.Player p, int inertia) {
        angle = (angle + (1.8 + .14 * inertia) * Engine.DT) % Math.TAU;
        for (int slot = 0; slot < LIMIT && !e.cinematic(); slot++) {
            Disc disc = slots[slot];
            switch (disc.mode) {
                case ORBIT -> {
                    double fromX = disc.x, fromY = disc.y;
                    positionOnOrbit(e, p, disc, slot);
                    contact(e, p, disc, slot, fromX, fromY, disc.x, disc.y);
                }
                case OUTBOUND -> outbound(e, p, disc, slot);
                case RETURNING -> returning(e, p, disc, slot);
                case EMBEDDED -> saw(e, p, disc, slot);
                default -> { }
            }
        }
    }

    private void orbit(Engine e, Engine.Player p, Disc disc, int slot) {
        disc.clear();
        disc.mode = ORBIT;
        positionOnOrbit(e, p, disc, slot);
    }

    private void positionOnOrbit(Engine e, Engine.Player p, Disc disc, int slot) {
        double phase = angle + slot * Math.TAU / LIMIT, radius = Upgrades.value(e, p, Upgrades.Card.BALANCED_RIM);
        disc.angle = Math.IEEEremainder(phase + Math.PI / 2, Math.TAU);
        disc.x = Engine.clamp(p.x + Math.cos(phase) * radius, 0, ArenaBounds.WIDTH);
        disc.y = Engine.clamp(p.y + Math.sin(phase) * radius, 0, ArenaBounds.HEIGHT);
    }

    private void outbound(Engine e, Engine.Player p, Disc disc, int slot) {
        boolean returns = p.equipped == MetaProgress.Node.RETURN_TRAJECTORY;
        double range = returns ? Upgrades.value(e, p, Upgrades.Card.EXTENDED_CIRCUIT) : 0;
        double distance = returns ? Math.min(SPEED * Engine.DT, range - disc.distance) : SPEED * Engine.DT;
        double dx = Math.cos(disc.angle), dy = Math.sin(disc.angle);
        double toX = disc.x + dx * distance, toY = disc.y + dy * distance;
        boolean edge = toX < 0 || toX > ArenaBounds.WIDTH || toY < 0 || toY > ArenaBounds.HEIGHT;
        if (edge) {
            if (dx != 0) distance = Math.min(distance, ((dx > 0 ? ArenaBounds.WIDTH : 0) - disc.x) / dx);
            if (dy != 0) distance = Math.min(distance, ((dy > 0 ? ArenaBounds.HEIGHT : 0) - disc.y) / dy);
        }
        travel(e, p, disc, slot, disc.x + dx * distance, disc.y + dy * distance);
        if (disc.mode != OUTBOUND) return;
        disc.distance += distance;
        if (returns && (edge || disc.distance >= range)) {
            disc.mode = RETURNING;
            disc.contacts = 0;
        } else if (edge) disc.clear();
    }

    private void returning(Engine e, Engine.Player p, Disc disc, int slot) {
        double dx = p.x - disc.x, dy = p.y - disc.y, distance = Math.hypot(dx, dy);
        double move = Math.min(distance, (SPEED + e.settings.playerSpeed()) * Engine.DT);
        if (distance > 0) {
            disc.angle = Math.atan2(dy, dx);
            travel(e, p, disc, slot, disc.x + move * dx / distance, disc.y + move * dy / distance);
        }
        if (distance - move <= CATCH_RADIUS) orbit(e, p, disc, slot);
    }

    private void travel(Engine e, Engine.Player p, Disc disc, int slot, double x, double y) {
        x = Engine.clamp(x, 0, ArenaBounds.WIDTH);
        y = Engine.clamp(y, 0, ArenaBounds.HEIGHT);
        contact(e, p, disc, slot, disc.x, disc.y, x, y);
        if (disc.mode != EMBEDDED) { disc.x = x; disc.y = y; }
    }

    private void contact(Engine e, Engine.Player p, Disc disc, int slot, double fromX, double fromY, double toX, double toY) {
        boolean orbiting = disc.mode == ORBIT;
        boolean saw = disc.mode == OUTBOUND && p.equipped == MetaProgress.Node.CIRCULAR_SAW;
        double damagePercent = orbiting ? ORBIT_DAMAGE_PERCENT : Upgrades.value(e, p, Upgrades.Card.HEAVY_RIM);
        List<CombatTarget> targets = e.targets.all();
        int touching = 0;
        while (!e.cinematic()) {
            int first = -1;
            double entry = Double.POSITIVE_INFINITY;
            for (int i = 0; i < targets.size(); i++) {
                CombatTarget target = targets.get(i);
                if (!target.eligible()) continue;
                int bit = 1 << i;
                double rx = target.radiusX() + RADIUS, ry = target.radiusY() + RADIUS;
                double x = (toX - target.x()) / rx, y = (toY - target.y()) / ry;
                if (orbiting && x * x + y * y <= 1) touching |= bit;
                if ((disc.contacts & bit) != 0 && disc.contactLives[i] == target.life()) continue;
                double hit = Engine.ellipseEntry((fromX - target.x()) / rx, (fromY - target.y()) / ry, x, y);
                if (hit < entry) { entry = hit; first = i; }
            }
            if (first < 0) break;
            CombatTarget target = targets.get(first);
            long life = target.life();
            disc.contacts |= 1 << first;
            disc.contactLives[first] = life;
            double x = fromX + (toX - fromX) * entry, y = fromY + (toY - fromY) * entry;
            double actual = e.targets.damage(target, life, Classes.damage(e, p) * damagePercent / 100, impactId(p, slot),
                    Projectiles.ACE_DISC.styleId(), p.id, x, y, disc.angle);
            if (actual > 0) {
                if (orbiting) e.statistics.aceOrbitHit(p.id);
                else {
                    e.statistics.aceLaunchHit(p.id);
                    if (disc.mode == OUTBOUND && disc.fullSalvo) salvo(e, p, slot, first, life);
                }
            }
            if (saw) {
                if (!e.targets.current(target, life) || !target.eligible() || e.cinematic()) disc.clear();
                else embed(e, disc, target, life, x, y);
                return;
            }
        }
        if (orbiting) disc.contacts &= touching;
    }

    private void salvo(Engine e, Engine.Player p, int slot, int target, long life) {
        if (salvoCredited) return;
        if (salvoLives[target] != life) { salvoLives[target] = life; salvoMasks[target] = 0; }
        salvoMasks[target] |= 1 << slot;
        if (salvoMasks[target] == (1 << LIMIT) - 1) {
            salvoCredited = true;
            e.statistics.aceFullSalvo(p.id);
        }
    }

    private void embed(Engine e, Disc disc, CombatTarget target, long life, double x, double y) {
        disc.mode = EMBEDDED;
        disc.target = target;
        disc.targetLife = life;
        disc.x = x; disc.y = y;
        disc.offsetX = x - target.x(); disc.offsetY = y - target.y();
        disc.sawNext = e.motionTick + SAW_INTERVAL;
        disc.sawUntil = e.motionTick + SAW_DURATION;
    }

    private void saw(Engine e, Engine.Player p, Disc disc, int slot) {
        CombatTarget target = disc.target;
        if (!e.targets.current(target, disc.targetLife) || !target.active() || target.hp() <= 0) { disc.clear(); return; }
        disc.x = Engine.clamp(target.x() + disc.offsetX, 0, ArenaBounds.WIDTH);
        disc.y = Engine.clamp(target.y() + disc.offsetY, 0, ArenaBounds.HEIGHT);
        if (e.motionTick >= disc.sawNext) {
            disc.sawNext += SAW_INTERVAL;
            double pulse = Classes.damage(e, p) * Upgrades.value(e, p, Upgrades.Card.REINFORCED_TEETH) / 100 * SAW_INTERVAL * Engine.DT;
            e.targets.damage(target, disc.targetLife, pulse, impactId(p, slot),
                    Projectiles.ACE_DISC.styleId(), p.id, disc.x, disc.y, disc.angle);
        }
        if (e.motionTick >= disc.sawUntil || !e.targets.current(target, disc.targetLife) || target.hp() <= 0) disc.clear();
    }

    private static int impactId(Engine.Player p, int slot) { return -p.id * LIMIT - slot; }

    static int frameCount(Engine e) {
        if (e.state != Engine.State.PLAYING || e.waveCleared) return 0;
        int count = 0;
        for (Engine.Player p : e.players.values()) if (p.alive() && p.kit instanceof Ace ace && ace.discs != null)
            for (Disc disc : ace.discs.slots) if (disc.mode != 0) count++;
        return count;
    }

    static void frame(Engine e, ByteBuffer out, int count) {
        out.putInt(MAGIC).putInt(count);
        for (Engine.Player p : e.players.values()) if (p.alive() && p.kit instanceof Ace ace && ace.discs != null) {
            for (int i = 0; i < LIMIT; i++) {
                Disc disc = ace.discs.slots[i];
                if (disc.mode == 0) continue;
                out.putInt(p.id).putInt(i).putInt(disc.mode)
                        .putFloat((float)disc.x).putFloat((float)disc.y).putFloat((float)disc.angle);
            }
        }
    }
}
