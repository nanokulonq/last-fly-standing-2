package game;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/** Three independent combat targets; only their actual damage feeds the persistent life links. */
final class VladGoths {
    static final int COUNT = 3, BYTES = 44;
    static final double RX = 40, RY = 100;
    // Keep the entire arrival inside one fixed viewport, including overhead health.
    static final double FRAME_X = 860, FRAME_Y = 440, START_X = 780, START_Y = 300;
    static final Engine.HitBoss[] IDS = { Engine.HitBoss.GOTH_ONE, Engine.HitBoss.GOTH_TWO, Engine.HitBoss.GOTH_THREE };
    static final class Goth {
        double x, y, oldX, oldY, hp, walk, startX, startY, endX, endY;
        int facing = 1, clock, nextKiss, nextVolley;
        final int[] players = new int[Engine.MAX_PLAYERS], nextAura = new int[Engine.MAX_PLAYERS];
    }
    final Goth[] all = { new Goth(), new Goth(), new Goth() };
    final VladFlights kisses = new VladFlights(false, true);
    private final VladEncounter owner;
    VladGoths(VladEncounter owner) { this.owner = owner; }
    List<CombatTarget> targets(Engine e, CombatTarget primary) {
        var result = new ArrayList<CombatTarget>(COUNT + 1); result.add(primary);
        for (int i = 0; i < COUNT; i++) {
            final int slot = i; final Goth g = all[i];
            result.add(new CombatTarget("VLAD/goth-" + i, IDS[i]) {
                double x() { return g.x; } double y() { return g.y; }
                double radiusX() { return RX; } double radiusY() { return RY; }
                double hp() { return g.hp; } double maxHp() { return e.combat().vladGothHp(); }
                boolean active() { return owner.phase == VladEncounter.LINKED; }
                boolean vulnerable() { return active() && g.hp > 0 && !owner.raging(e); }
                double damage(double amount) { return VladGoths.this.damage(e, slot, amount); }
            });
        }
        return List.copyOf(result);
    }
    void reset() {
        kisses.reset();
        for (Goth g : all) { g.x = g.oldX = ArenaBounds.CENTER_X; g.y = g.oldY = ArenaBounds.CENTER_Y; g.hp = g.walk = 0; g.facing = 1; g.clock = 0; }
    }
    void beginArrival(Engine e) {
        double focusX = Engine.clamp(owner.body().x, FRAME_X, ArenaBounds.WIDTH - FRAME_X);
        double focusY = Engine.clamp(owner.body().y, FRAME_Y, ArenaBounds.HEIGHT - FRAME_Y);
        double side = owner.body().x < ArenaBounds.CENTER_X ? -1 : 1;
        double radius = e.settings.vladGothArrivalRadius();
        double minX = Math.max(RX, focusX - START_X), maxX = Math.min(ArenaBounds.WIDTH - RX, focusX + START_X);
        double minY = Math.max(RY, focusY - START_Y), maxY = Math.min(ArenaBounds.HEIGHT - RY, focusY + START_Y);
        int inwardX = owner.body().x - radius < minX || owner.body().x + radius > maxX ? (owner.body().x <= focusX ? 1 : -1) : 0;
        int inwardY = owner.body().y - radius < minY || owner.body().y + radius > maxY ? (owner.body().y <= focusY ? 1 : -1) : 0;
        boolean edge = inwardX != 0 || inwardY != 0;
        double heading = Math.atan2(inwardY, inwardX), spread = inwardX != 0 && inwardY != 0 ? Math.PI / 4 : Math.PI / 2;
        for (int i = 0; i < COUNT; i++) {
            Goth g = all[i];
            // At a wall, fan into the available floor instead of stacking on Vlad.
            double angle = edge ? heading + (i - 1) * spread : -Math.PI / 2 + i * Math.PI * 2 / COUNT;
            g.x = g.startX = focusX + (i == 1 ? START_X : -START_X) * side;
            g.y = g.startY = focusY + (i == 2 ? START_Y : -START_Y);
            g.oldX = g.x; g.oldY = g.y;
            g.endX = Engine.clamp(owner.body().x + Math.cos(angle) * radius, minX, maxX);
            g.endY = Engine.clamp(owner.body().y + Math.sin(angle) * radius, minY, maxY);
            g.hp = e.combat().vladGothHp(); g.walk = 0; cooldowns(e, g);
            g.facing = g.endX < g.x ? -1 : 1;
        }
    }
    private void cooldowns(Engine e, Goth g) {
        g.clock = 0; g.nextKiss = VladEncounter.ticks(e.settings.vladGothKissInterval());
        g.nextVolley = VladEncounter.ticks(e.settings.vladGothVolleyInterval());
        java.util.Arrays.fill(g.players, 0); java.util.Arrays.fill(g.nextAura, 0);
    }
    void arrival(Engine e, double progress) {
        double duration = e.settings.vladGothArrivalDuration();
        // Let the camera settle before all three start their simultaneous approach.
        double t = Engine.clamp((progress * duration - .4) / (duration * .55 - .4), 0, 1);
        t = t * t * (3 - 2 * t);
        for (Goth g : all) {
            double x = g.startX + (g.endX - g.startX) * t, y = g.startY + (g.endY - g.startY) * t;
            if (Math.abs(x - g.x) > .001) g.facing = x < g.x ? -1 : 1;
            g.walk += Math.hypot(x - g.x, y - g.y) / 270;
            g.x = g.oldX = x; g.y = g.oldY = y;
        }
    }
    boolean dead() { for (Goth g : all) if (g.hp > 0) return false; return true; }
    double damage(Engine e, int i, double amount) {
        if (owner.phase != VladEncounter.LINKED || owner.raging(e) || all[i].hp <= 0) return 0;
        Goth g = all[i]; double actual = Math.min(g.hp, Engine.round(amount)); g.hp = Engine.round(g.hp - actual);
        if (g.hp <= 0) {
            e.targets.get(IDS[i]).nextStage();
            owner.rageUntil = e.motionTick + (int)Math.round(e.settings.vladRageDuration() / Engine.DT);
            if (dead()) owner.beginFinale(e);
        }
        return actual;
    }
    void heal(Engine e, int slot, double actual) {
        if (slot < 0 || slot >= COUNT || all[slot].hp <= 0 || owner.phase != VladEncounter.LINKED || owner.body().hp <= 0 || actual <= 0) return;
        owner.body().hp = Engine.round(Math.min(owner.maxHp(e), owner.body().hp + actual * e.settings.vladGothLifesteal() * e.startingPlayers()));
    }
    private int playerSlot(Goth g, int id) {
        for (int i = 0; i < g.players.length; i++) if (g.players[i] == id) return i;
        for (int i = 0; i < g.players.length; i++) if (g.players[i] == 0) { g.players[i] = id; return i; }
        throw new IllegalStateException("Goth player slots exhausted");
    }
    void step(Engine e) {
        for (int i = 0; i < COUNT; i++) {
            Goth g = all[i]; g.oldX = g.x; g.oldY = g.y;
            if (g.hp <= 0 || owner.phase != VladEncounter.LINKED) continue;
            CombatTarget target = e.targets.get(IDS[i]);
            // Shields protect against incoming damage; they do not stop the owner's actions.
            if (e.classes.advance(e, target)) {
                g.clock++;
                Engine.Player p = VladEncounter.nearest(e, g.x, g.y);
                if (p != null) {
                    double dx = p.x - g.x, dy = p.y - g.y, length = Math.hypot(dx, dy);
                    double move = Math.min(e.settings.vladGothSpeed() * Engine.DT * e.classes.movementScale(e, target), Math.max(0, length - 75));
                    if (length > 0) {
                        g.x = Engine.clamp(g.x + dx / length * move, RX, ArenaBounds.WIDTH - RX);
                        g.y = Engine.clamp(g.y + dy / length * move, RY, ArenaBounds.HEIGHT - RY);
                        if (Math.abs(dx) > .001) g.facing = dx < 0 ? -1 : 1;
                        g.walk += Math.hypot(g.x - g.oldX, g.y - g.oldY) / 270;
                    }
                    if (g.clock >= g.nextKiss) { g.nextKiss = g.clock + VladEncounter.ticks(e.settings.vladGothKissInterval()); kiss(e, i, p); }
                }
                if (g.clock >= g.nextVolley) {
                    g.nextVolley = g.clock + VladEncounter.ticks(e.settings.vladGothVolleyInterval());
                    if (p != null && p.id < 0) kiss(e, i, p);
                    else for (Engine.Player fly : e.players.values()) if (fly.alive()) kiss(e, i, fly);
                }
            }
            if (e.classes.scale(e, target) > 0 && e.settings.vladGothAuraRadius() > 0) for (Engine.Player p : e.players.values()) {
                if (!e.targets.canAct(target)) break;
                if (!e.vulnerable(p)) continue;
                int slot = playerSlot(g, p.id);
                if (g.clock < g.nextAura[slot] || !Engine.intersects(p.beforeX - g.oldX, p.beforeY - g.oldY, p.x - g.x, p.y - g.y, 0, 0, e.settings.vladGothAuraRadius() + Engine.PLAYER_RADIUS)) continue;
                double before = p.hp;
                if (Classes.hurt(e, p, e.combat().vladGothAura(), g.x, g.y)) heal(e, i, Math.max(0, before - p.hp));
                g.nextAura[slot] = g.clock + VladEncounter.ticks(e.settings.vladGothAuraInterval());
            }
        }
        kisses.step(e);
    }
    private void kiss(Engine e, int slot, Engine.Player p) {
        Goth g = all[slot]; kisses.spawn(e, g.x, g.y, Math.atan2(p.y - g.y, p.x - g.x), 1, slot);
    }
    void frame(Engine e, ByteBuffer out) {
        for (int i = 0; i < COUNT; i++) {
            Goth g = all[i]; CombatTarget target = e.targets.get(IDS[i]); var f = target.effects;
            boolean frozen = f.frozen(e.motionTick);
            out.putFloat((float)g.x).putFloat((float)g.y).putFloat((float)g.hp).putFloat((float)e.combat().vladGothHp())
                    .putInt(g.facing).putFloat((float)g.walk).putInt(f.stacks)
                    .putInt(frozen ? Math.max(f.freezeStunUntil, f.freezePower >= 1 ? f.freezeUntil : 0) : f.freezeUntil)
                    .putFloat(frozen ? 1 : (float)f.freezePower).putFloat((float)e.classes.scale(e, target)).putInt(f.stunUntil);
        }
    }
}
