package game;

import java.nio.ByteBuffer;

/** Autonomous, stationary Ace copies. Only the taunt endpoint participates in hostile collision. */
final class AceEcho {
    static final int MAGIC = 0x41434532, RECORD_BYTES = 36, LIMIT = 10, DURATION = 180, DASH_WINDOW = 120;
    static final double HIT_CHANCE = .10, TAUNT_HP = .10;
    private final Echo[] slots = new Echo[LIMIT];
    private int count;

    private static final class Echo {
        int id, until, lastShot;
        double x, y, angle, cooldown, maxHp;
        Engine.Player decoy;
        boolean active(int now) { return decoy == null ? until > now : decoy.alive(); }
        void clear() {
            until = 0;
            if (decoy != null) decoy.inRound = false;
            decoy = null;
        }
    }

    void clear() {
        for (int i = 0; i < count; i++) slots[i].clear();
        count = 0;
    }

    private void prune(int now) {
        for (int i = count - 1; i >= 0; i--) {
            Echo echo = slots[i];
            if (echo.active(now)) continue;
            echo.clear();
            slots[i] = slots[--count];
            slots[count] = echo;
        }
    }

    void spawn(Engine e, Engine.Player p) {
        prune(e.motionTick);
        if (p.equipped == MetaProgress.Node.KINETIC_ECHO) clear();
        int limit = p.equipped == MetaProgress.Node.COORDINATED_VOLLEY_II ? LIMIT : 4;
        if (count >= limit) return;
        Echo echo = slots[count];
        if (echo == null) slots[count] = echo = new Echo();
        count++;
        boolean partingGift = p.equipped == MetaProgress.Node.PARTING_GIFT;
        echo.id = ++e.nextEcho;
        echo.until = partingGift ? 0 : e.motionTick + DURATION;
        echo.lastShot = -1;
        echo.x = p.x;
        echo.y = p.y;
        echo.angle = p.angle;
        echo.cooldown = 0;
        echo.maxHp = 0;
        if (partingGift) {
            var decoy = new Engine.Player(targetId(echo.id), "Echo", false);
            decoy.x = decoy.beforeX = echo.x;
            decoy.y = decoy.beforeY = echo.y;
            decoy.hp = echo.maxHp = Upgrades.maxHp(e, p) * TAUNT_HP;
            decoy.inRound = true;
            echo.decoy = decoy;
            e.damageTargets.add(decoy);
        }
    }

    static int targetId(int id) { return Integer.MIN_VALUE + id; }
    void onHit(Engine e, Engine.Player p) {
        if (p.equipped != MetaProgress.Node.COORDINATED_VOLLEY_II || e.cinematic()) return;
        prune(e.motionTick);
        if (count < LIMIT && e.random.nextDouble() < HIT_CHANCE) spawn(e, p);
    }

    void step(Engine e, Engine.Player p) {
        prune(e.motionTick);
        if (count == 0) return;
        double interval = 1 / Classes.rate(e, p);
        double damage = Classes.damage(e, p) * (e.settings.classes().aceEchoDamagePercent() / 100);
        for (int i = 0; i < count; i++) {
            Echo echo = slots[i];
            CombatTarget target = nearest(e, echo.x, echo.y);
            if (target == null) {
                echo.cooldown = Math.max(0, echo.cooldown - Engine.DT);
                continue;
            }
            echo.angle = Math.atan2(target.y() - echo.y, target.x() - echo.x);
            echo.cooldown -= Engine.DT;
            while (echo.cooldown < 0) {
                echo.cooldown += interval;
                if (e.spawnOwned(p, echo.x, echo.y, echo.angle, damage, Projectiles.ACE_ECHO) != null) echo.lastShot = e.motionTick;
            }
        }
    }

    private static CombatTarget nearest(Engine e, double x, double y) {
        CombatTarget nearest = null;
        double distance = Double.POSITIVE_INFINITY;
        var targets = e.targets.all();
        for (int i = 0; i < targets.size(); i++) {
            CombatTarget target = targets.get(i);
            if (!target.eligible()) continue;
            double dx = target.x() - x, dy = target.y() - y, squared = dx * dx + dy * dy;
            if (squared < distance) { distance = squared; nearest = target; }
        }
        return nearest;
    }

    static int frameCount(Engine e) {
        if (e.state != Engine.State.PLAYING || e.waveCleared) return 0;
        int count = 0;
        for (Engine.Player p : e.players.values()) if (p.alive() && p.kit instanceof Ace ace && ace.echoes != null) {
            for (int i = 0; i < ace.echoes.count; i++) if (ace.echoes.slots[i].active(e.motionTick)) count++;
        }
        return count;
    }

    static void frame(Engine e, ByteBuffer out, int count) {
        out.putInt(MAGIC).putInt(count);
        for (Engine.Player p : e.players.values()) if (p.alive() && p.kit instanceof Ace ace && ace.echoes != null) {
            for (int i = 0; i < ace.echoes.count; i++) {
                Echo echo = ace.echoes.slots[i];
                if (!echo.active(e.motionTick)) continue;
                out.putInt(echo.id).putInt(p.id).putInt(echo.until).putInt(echo.lastShot)
                        .putFloat((float)echo.x).putFloat((float)echo.y).putFloat((float)echo.angle)
                        .putFloat((float)(echo.decoy == null ? 0 : echo.decoy.hp)).putFloat((float)echo.maxHp);
            }
        }
    }
}
