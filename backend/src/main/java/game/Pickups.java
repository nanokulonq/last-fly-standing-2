package game;

import java.nio.ByteBuffer;
import java.util.*;
import java.util.random.RandomGenerator;

/** Bounded, authoritative world drops and round upgrades; timers use the motion clock. */
final class Pickups {
    enum Kind { HEART, ACCELERATION, NUKE, SLOW_TIME, REVIVE, COFFEE, GHOST, DECOY, LAST_CHANCE, REWIND }
    static final int MAGIC = 0x50555031, CAP = 48, BUFF_BYTES = 92;
    static final int ACCELERATION = 1, LAST_CHANCE = 2, REWIND = 4;
    record Drop(int id, Kind kind, double x, double y, int until) { }
    static final class Buff {
        int flags, coffeeUntil, ghostUntil, decoyUntil, rewindTick = -100, lastKind, lastTick = -1000;
        final Engine.Player decoy = new Engine.Player(0, "Decoy", false);
        final double[] hx = new double[181], hy = new double[181], hp = new double[181], trail = new double[12];
        int history, cursor, trailCount;
        void reset() {
            flags = coffeeUntil = ghostUntil = decoyUntil = history = cursor = trailCount = lastKind = 0;
            rewindTick = -100; lastTick = -1000; decoy.inRound = false;
        }
    }
    static final class Nuke {
        int id, owner, land; boolean applied, kirillFinal; Engine.HitBoss boss; Engine.Phase phase; double x, y;
    }
    final ArrayList<Drop> drops = new ArrayList<>();
    final ArrayList<Nuke> nukes = new ArrayList<>();
    final RandomGenerator random;
    int nextId, slowUntil;
    double nextHeart, nextUpgrade;
    Pickups() { this(new Random()); }
    Pickups(RandomGenerator random) { this.random = random; }
    void reset(Engine e) { reset(e, false); }
    void reset(Engine e, boolean preserveUpgrades) {
        drops.clear(); nukes.clear(); nextId = slowUntil = 0;
        nextHeart = e.settings.pickupHeartInterval(); nextUpgrade = upgradeInterval(e.settings);
        for (Engine.Player p : e.players.values()) {
            int flags = preserveUpgrades ? p.buff.flags : 0;
            p.buff.reset();
            p.buff.flags = flags;
        }
    }
    double upgradeInterval(Settings s) {
        return s.pickupUpgradeMinInterval() + random.nextDouble() * (s.pickupUpgradeMaxInterval() - s.pickupUpgradeMinInterval());
    }
    double timeScale(Engine e) { return e.motionTick < slowUntil ? .5 : 1; }
    void remember(Engine e) {
        for (Engine.Player p : e.players.values()) if (p.alive()) {
            Buff b = p.buff; b.hx[b.cursor] = p.x; b.hy[b.cursor] = p.y; b.hp[b.cursor] = p.hp;
            b.cursor = (b.cursor + 1) % 181; b.history = Math.min(181, b.history + 1);
        }
    }
    Drop spawn(Engine e, Kind kind, double x, double y) {
        if (drops.size() >= CAP || kind == Kind.REVIVE && dead(e).isEmpty()) return null;
        Drop d = new Drop(++nextId, kind, Engine.clamp(x, 48, 1872), Engine.clamp(y, 48, 1032), e.motionTick + (kind == Kind.HEART ? 300 : 1800));
        drops.add(d); return d;
    }
    private void randomSpawn(Engine e, Kind kind) {
        for (int i = 0; i < 24; i++) {
            double x = random.nextDouble(60, 1860), y = random.nextDouble(60, 1020);
            if (Math.abs(x-e.bossX) < 110 && Math.abs(y-e.bossY) < 160 || e.bruno.active() && Math.hypot(x-e.bruno.x,y-Bruno.Y) < 130) continue;
            if (drops.stream().anyMatch(d -> Math.hypot(x-d.x,y-d.y) < 64)) continue;
            spawn(e, kind, x, y); return;
        }
    }
    Kind randomKind(Engine e) {
        // Eight ordinary upgrades have weight six; revival has weight one and needs a fallen teammate.
        int roll = random.nextInt(dead(e).isEmpty() ? 48 : 49);
        if (roll == 48) return Kind.REVIVE;
        Kind[] ordinary = { Kind.ACCELERATION, Kind.NUKE, Kind.SLOW_TIME, Kind.COFFEE, Kind.GHOST, Kind.DECOY, Kind.LAST_CHANCE, Kind.REWIND };
        return ordinary[roll / 6];
    }
    private List<Engine.Player> dead(Engine e) {
        return e.players.values().stream().filter(p -> p.inRound && !p.alive()).toList();
    }
    void step(Engine e) {
        nextHeart -= Engine.DT; nextUpgrade -= Engine.DT;
        if (nextHeart <= 1e-9) { randomSpawn(e, Kind.HEART); nextHeart += e.settings.pickupHeartInterval(); }
        if (nextUpgrade <= 1e-9) { randomSpawn(e, randomKind(e)); nextUpgrade += upgradeInterval(e.settings); }
        for (Engine.Player p : e.players.values()) {
            Buff b = p.buff;
            if (b.decoy.inRound && e.motionTick >= b.decoyUntil) {
                b.decoy.inRound = false;
                e.clearEnemyProjectiles(b.decoy.x, b.decoy.y, 220);
                e.rain.clearNear(b.decoy.x, b.decoy.y, 220);
                e.turnstiles.clearNear(b.decoy.x, b.decoy.y, 220);
                e.kirill.hazards.clearNear(b.decoy.x, b.decoy.y, 220);
            }
        }
        for (Iterator<Drop> it = drops.iterator(); it.hasNext();) {
            Drop d = it.next();
            if (e.motionTick >= d.until || d.kind == Kind.REVIVE && dead(e).isEmpty()) { it.remove(); continue; }
            for (Engine.Player p : e.players.values()) if (p.alive() && (d.kind != Kind.HEART || p.hp < e.settings.playerHp())
                    && Engine.intersects(p.beforeX,p.beforeY,p.x,p.y,d.x,d.y,42)) {
                apply(e,p,d.kind); it.remove(); break;
            }
            if (e.cinematic()) break;
        }
        for (Nuke n : nukes) if (!n.applied) {
            n.x = n.boss == Engine.HitBoss.BRUNO ? e.bruno.x : e.bossX;
            n.y = n.boss == Engine.HitBoss.BRUNO ? Bruno.Y : e.bossY;
            if (e.motionTick < n.land) continue;
            n.applied = true;
            // A blast belongs to the boss selected when collected, never to a new encounter phase.
            boolean samePhase = n.boss == Engine.HitBoss.KIRILL ? n.kirillFinal == (e.kirill.phase == Kirill.Phase.FINAL) : n.phase == e.phase;
            if (!e.cinematic() && samePhase && (n.boss == Engine.HitBoss.BRUNO ? e.bruno.active() && e.bruno.hp > 0 : e.primaryVulnerable()))
                e.damageBoss(n.boss, (n.boss == Engine.HitBoss.BRUNO ? e.brunoMaxHp() : e.bossMaxHp()) * e.settings.pickupNukePercent()/100,
                        -n.id, n.x,n.y,0,0,n.owner);
            if (e.cinematic()) break;
        }
        nukes.removeIf(n -> e.motionTick >= n.land + 60);
    }
    void apply(Engine e, Engine.Player p, Kind kind) {
        Buff b = p.buff; int now = e.motionTick; b.lastKind = kind.ordinal(); b.lastTick = now;
        switch (kind) {
            case HEART -> p.hp = Engine.round(Math.min(e.settings.playerHp(),p.hp+1));
            case ACCELERATION -> b.flags |= ACCELERATION;
            case LAST_CHANCE -> b.flags |= LAST_CHANCE;
            case REWIND -> b.flags |= REWIND;
            case COFFEE -> { p.stamina = e.settings.playerStamina(); b.coffeeUntil = now + 720; }
            case GHOST -> b.ghostUntil = now + 480;
            case SLOW_TIME -> slowUntil = now + 300 + random.nextInt(121);
            case DECOY -> {
                b.decoyUntil = now + 360; b.decoy.inRound = true; b.decoy.hp = 1;
                b.decoy.x = b.decoy.beforeX = p.x; b.decoy.y = b.decoy.beforeY = p.y;
            }
            case REVIVE -> {
                List<Engine.Player> fallen = dead(e);
                if (!fallen.isEmpty()) {
                    Engine.Player ally = fallen.get(random.nextInt(fallen.size()));
                    ally.buff.reset(); ally.kit.reset(e.settings.classes(), e.motionTick); ally.hp = Engine.round(Math.min(2,e.settings.playerHp()));
                    ally.x = ally.beforeX = p.x; ally.y = ally.beforeY = p.y;
                    ally.dx = ally.dy = 0; ally.fire = ally.dashHeld = ally.dashRequested = false;
                    ally.stunnedUntil = ally.pullUntil = 0;
                    ally.dashUntil = 0; ally.invulnerableUntil = now + 60; ally.stamina = e.settings.playerStamina(); ally.cooldown = 0;
                    Engine.clearDisplacement(ally);
                }
            }
            case NUKE -> {
                if (nukes.size() >= 16 || e.cinematic()) break;
                boolean primary = e.primaryVulnerable(), bruno = e.bruno.active() && e.bruno.hp > 0;
                if (!primary && !bruno) break;
                boolean gem = bruno && (!primary || random.nextInt(2) == 1);
                Nuke n = new Nuke(); n.id = ++nextId; n.owner = p.id; n.phase = e.phase;
                n.boss = gem ? Engine.HitBoss.BRUNO : e.primaryBoss();
                n.kirillFinal = e.kirill.phase == Kirill.Phase.FINAL;
                n.x = n.boss == Engine.HitBoss.BRUNO ? e.bruno.x : e.bossX; n.y = n.boss == Engine.HitBoss.BRUNO ? Bruno.Y : e.bossY;
                n.land = now + 45; nukes.add(n);
            }
        }
    }
    static double damage(Engine e, Engine.Player p) {
        return (p.buff.flags & LAST_CHANCE) != 0 ? 1 + 2 * (1 - Engine.clamp(p.hp/e.settings.playerHp(),0,1)) : 1;
    }
    static boolean rewind(Engine e, Engine.Player p, double damage) {
        Buff b = p.buff;
        if (damage < p.hp || (b.flags & REWIND) == 0 || b.history == 0) return false;
        b.flags &= ~REWIND;
        int index = (b.cursor - b.history + 181) % 181;
        for (int i = 0; i < 6; i++) {
            int at = (index + (b.history-1)*i/5) % 181;
            b.trail[i*2] = b.hx[at]; b.trail[i*2+1] = b.hy[at];
        }
        b.trailCount = 6; b.rewindTick = e.motionTick;
        p.x = p.beforeX = b.hx[index]; p.y = p.beforeY = b.hy[index]; p.hp = Engine.round(Math.min(e.settings.playerHp(), b.hp[index]));
        if (e.kirillRound() && Kirill.separateFromBody(e, p, e.bossX, e.bossY)) {
            p.beforeX = p.x;
            p.beforeY = p.y;
        }
        p.invulnerableUntil = e.motionTick + 60; p.dashUntil = 0; p.dashRequested = false;
        p.stunnedUntil = p.pullUntil = 0;
        Engine.clearDisplacement(p);
        b.history = b.cursor = 0;
        return true;
    }
    Engine.Player target(Engine e, int id) {
        if (id >= 0) return e.players.get(id);
        Engine.Player owner = e.players.get(-id);
        return owner != null && owner.buff.decoy.inRound ? owner.buff.decoy : null;
    }
    int decoyTarget(Engine e, double x, double y) {
        int id = 0; double nearest = Double.POSITIVE_INFINITY;
        for (Engine.Player p : e.players.values()) if (p.buff.decoy.inRound) {
            double d = Math.hypot(p.buff.decoy.x-x,p.buff.decoy.y-y);
            if (d < nearest) { nearest = d; id = -p.id; }
        }
        return id;
    }
    private boolean hasFrame(Engine e) {
        return !drops.isEmpty() || !nukes.isEmpty() || slowUntil > e.motionTick || e.players.values().stream().anyMatch(p -> {
            Buff b=p.buff; return b.flags != 0 || b.coffeeUntil > e.motionTick || b.ghostUntil > e.motionTick || b.decoyUntil+30 > e.motionTick && b.decoyUntil > 0
                    || b.rewindTick+45 > e.motionTick || b.lastTick+180 > e.motionTick;
        });
    }
    int frameBytes(Engine e) { return hasFrame(e) ? 20 + drops.size()*20 + (int)e.players.values().stream().filter(p->p.inRound).count()*BUFF_BYTES + nukes.size()*20 : 0; }
    void frame(Engine e, ByteBuffer out) {
        if (!hasFrame(e)) return;
        out.putInt(MAGIC).putInt(slowUntil).putInt(drops.size());
        for (Drop d : drops) out.putInt(d.id).putInt(d.kind.ordinal()).putFloat((float)d.x).putFloat((float)d.y).putInt(d.until);
        out.putInt((int)e.players.values().stream().filter(p->p.inRound).count());
        for (Engine.Player p : e.players.values()) if (p.inRound) {
            Buff b=p.buff;
            out.putInt(p.id).putInt(b.flags).putInt(b.coffeeUntil).putInt(b.ghostUntil).putInt(b.decoyUntil)
                    .putFloat((float)b.decoy.x).putFloat((float)b.decoy.y).putInt(b.rewindTick).putInt(b.trailCount).putInt(b.lastKind).putInt(b.lastTick);
            for (double pos : b.trail) out.putFloat((float)pos);
        }
        out.putInt(nukes.size());
        for (Nuke n : nukes) out.putInt(n.id).putInt(n.boss.ordinal()).putFloat((float)n.x).putFloat((float)n.y).putInt(n.land);
    }
}
