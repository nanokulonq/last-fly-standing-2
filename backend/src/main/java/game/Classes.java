package game;

import java.nio.ByteBuffer;

/** Authoritative archetypes and timers, all measured on the paused motion clock. */
final class Classes {
    enum Kind {
        ACE(0, Projectiles.ACE), QUEEN(1, Projectiles.QUEEN), CRYO(2, Projectiles.ICE), VOLT(3, Projectiles.VOLT);
        final int wireId;
        final Projectiles.Definition projectile;
        Kind(int wireId, Projectiles.Definition projectile) { this.wireId = wireId; this.projectile = projectile; }
    }
    static final int FRAME_MAGIC = 0x434C5331, PLAYER_BYTES = 48;
    static final double MIST_RADIUS = 155, SHIELD_RADIUS = 85;
    static final class Kit {
        Kind kind = Kind.ACE;
        int stacks, stackUntil, brood, broodAt, shield, qReady, eReady, qUntil, eUntil, overloadStart;
        int blinkSerial;
        int mistUntil, shieldHit = -100;
        double mistX, mistY;
        double reactivePrimaryDamage, reactiveBrunoDamage;
        boolean dischargeClearPending;
        double dischargeX, dischargeY, dischargeRadius;
        void reset(ClassSettings settings, int now) {
            stacks = stackUntil = shield = qReady = eReady = qUntil = eUntil = overloadStart = mistUntil = 0;
            blinkSerial = 0;
            reactivePrimaryDamage = reactiveBrunoDamage = 0;
            dischargeClearPending = false; dischargeX = dischargeY = dischargeRadius = 0;
            brood = kind == Kind.QUEEN ? 1 : 0; broodAt = now + settings.broodTicks(); mistX = mistY = 0; shieldHit = -100;
        }
    }
    static final class Frost {
        int stacks, meltAt, freezeUntil;
        double freezePower, remainder;
        void reset() { stacks = meltAt = freezeUntil = 0; freezePower = remainder = 0; }
        void melt(int now) { if (stacks > 0 && now >= meltAt) { stacks--; meltAt = now + 60; } }
    }
    final Frost timur = new Frost(), bruno = new Frost();
    final Volt volt = new Volt();
    void reset(Engine e) { volt.clearStuns(); timur.reset(); bruno.reset(); for (Engine.Player p : e.players.values()) p.kit.reset(e.settings.classes(), e.motionTick); }

    void select(Engine e, int id, String name) {
        if (e.state != Engine.State.LOBBY && e.state != Engine.State.DEFEAT)
            throw new IllegalArgumentException("Choose a class in the lobby or after defeat.");
        Engine.Player p = e.players.get(id);
        if (p == null) throw new IllegalArgumentException("Player is not in the room.");
        Kind kind;
        try { kind = Kind.valueOf(name); } catch (Exception ex) { throw new IllegalArgumentException("Unknown class."); }
        if (kind == Kind.CRYO && e.players.values().stream().anyMatch(other -> other.id != id && other.kit.kind == Kind.CRYO))
            throw new IllegalArgumentException("Cryofly is already selected by another player.");
        p.kit.kind = kind; p.kit.reset(e.settings.classes(), e.motionTick);
    }
    static boolean q(Engine e, Engine.Player p) { return e.motionTick < p.kit.qUntil; }
    static boolean overload(Engine e, Engine.Player p) { return p.kit.kind == Kind.ACE && e.motionTick < p.kit.eUntil; }
    static double dashCost(Engine e, Engine.Player p) { return e.settings.playerDashCost() * (p.kit.kind == Kind.ACE && q(e, p) ? .5 : 1); }
    static double speed(Engine e, Engine.Player p) { return p.kit.kind == Kind.ACE && q(e, p) ? 1.6 : 1; }
    static double regen(Engine e, Engine.Player p) { return p.kit.kind == Kind.ACE && q(e, p) ? 1.5 : 1; }
    static double rate(Engine e, Engine.Player p) {
        return Math.min(100, e.settings.playerRate() * (p.kit.kind == Kind.ACE ? (1 + .08 * p.kit.stacks) * (overload(e, p) ? e.settings.classes().aceOverloadRate() : 1) : Volt.charged(e, p) ? e.settings.classes().voltChargedFireRate() : 1));
    }
    static double damage(Engine e, Engine.Player p) { return e.settings.playerDamage() * e.settings.classes().damage(p.kit.kind) * (p.kit.kind == Kind.ACE ? 1 + e.settings.classes().aceStackDamagePercent() / 100 * p.kit.stacks : Volt.charged(e, p) ? e.settings.classes().voltChargedDamageMultiplier() : 1) * Pickups.damage(e,p); }
    static void dash(Engine e, Engine.Player p) { if (p.kit.kind == Kind.ACE) addInertia(e, p); else if (p.kit.kind == Kind.VOLT) p.kit.stacks = Math.min(e.settings.classes().voltMaxCharges(), p.kit.stacks + e.settings.classes().voltDashCharges()); }
    private static void addInertia(Engine e, Engine.Player p) { p.kit.stacks = Math.min(e.settings.classes().aceMaxStacks(), p.kit.stacks + 1); p.kit.stackUntil = e.motionTick + 90; }
    void step(Engine e) {
        timur.melt(e.motionTick); bruno.melt(e.motionTick);
        for (Engine.Player p : e.players.values()) if (p.alive()) {
            Kit k = p.kit;
            if (k.kind == Kind.ACE) {
                if (overload(e, p)) { k.stacks = e.settings.classes().aceMaxStacks(); k.stackUntil = k.eUntil + 90; }
                else if (e.motionTick >= k.stackUntil) k.stacks = 0;
            }
            if (k.kind == Kind.VOLT && Volt.overvoltage(e, p)) k.stacks = e.settings.classes().voltMaxCharges();
            if (k.kind == Kind.QUEEN && e.motionTick >= k.broodAt) { k.brood = Math.min(e.settings.classes().queenMaxBrood(), k.brood + 1); k.broodAt = e.motionTick + e.settings.classes().broodTicks(); }
            if (e.motionTick >= k.eUntil) k.shield = 0;
        }
    }
    void hit(Engine e, Engine.Bullet shot, Engine.HitBoss boss, double actual) {
        if (actual <= 0) return;
        if (shot.definition.hitBehavior() == Projectiles.HitBehavior.FROST) {
            Frost f = boss == Engine.HitBoss.BRUNO ? bruno : timur;
            f.stacks = Math.min(e.settings.classes().cryoMaxStacks(), f.stacks + 1); f.meltAt = e.motionTick + 60;
        }
        Engine.Player p = e.players.get(shot.owner);
        if (p == null || !p.alive()) return;
        if (shot.definition.hitBehavior() == Projectiles.HitBehavior.INERTIA && p.kit.kind == Kind.ACE) {
            addInertia(e, p);
            if (overload(e, p)) p.kit.eUntil = Math.min(p.kit.overloadStart + 480, p.kit.eUntil + 12);
        }
    }
    static boolean hurt(Engine e, Engine.Player p, double amount) {
        return hurt(e, p, amount, e.bossX, e.bossY);
    }
    static boolean hurt(Engine e, Engine.Player p, double amount, double sourceX, double sourceY) {
        double damage = Math.min(p.hp, Engine.round(amount));
        if (Pickups.rewind(e,p,damage)) return false;
        p.hp = Engine.round(Math.max(0, p.hp - damage));
        if (damage > 0) { e.playerHit(p, damage, sourceX, sourceY); e.classes.volt.hurt(e, p); }
        if (damage > 0 && p.kit.kind == Kind.QUEEN) { p.kit.brood = Math.max(0, p.kit.brood - 1); p.kit.broodAt = e.motionTick + e.settings.classes().broodTicks(); }
        if (!p.alive()) { p.kit.shield = 0; p.kit.mistUntil = p.kit.qUntil = p.kit.eUntil = 0; Engine.clearDisplacement(p); }
        return damage > 0;
    }
    void cast(Engine e, Engine.Player p, String slot, double x, double y) {
        Kit k = p.kit; int now = e.motionTick;
        if (k.kind == Kind.VOLT) { volt.cast(e, p, slot, x, y); return; }
        if (slot.equals("Q")) {
            if (now < k.qReady) return;
            k.qReady = now + e.settings.classes().qTicks(k.kind); k.qUntil = now + (k.kind == Kind.ACE ? 240 : 360);
            if (k.kind == Kind.CRYO) { k.mistX = Engine.clamp(x, 0, 1920); k.mistY = Engine.clamp(y, 0, 1080); k.mistUntil = now + 360; }
        } else if (slot.equals("E")) {
            if (now < k.eReady || k.kind == Kind.QUEEN && k.brood == 0) return;
            if (k.kind == Kind.ACE) { k.eReady = now + e.settings.classes().eTicks(k.kind); k.overloadStart = now; k.eUntil = now + 240; k.stacks = e.settings.classes().aceMaxStacks(); k.stackUntil = k.eUntil + 90; }
            else if (k.kind == Kind.QUEEN) { k.eReady = now + e.settings.classes().eTicks(k.kind); k.eUntil = now + 900; k.shield = e.settings.classes().queenShieldCharges() * k.brood; }
            else {
                boolean targetPrimary = e.primaryVulnerable() && timur.stacks > 0;
                boolean targetBruno = e.bruno.active() && e.bruno.hp > 0 && bruno.stacks > 0;
                if (!targetPrimary && !targetBruno) return;
                k.eReady = now + e.settings.classes().eTicks(k.kind); k.eUntil = now + 300;
                if (targetPrimary) deepFreeze(e, p, false);
                if (targetBruno) deepFreeze(e, p, true);
                e.checkWaveClear();
            }
        }
    }
    private void deepFreeze(Engine e, Engine.Player p, boolean gem) {
        Frost f = gem ? bruno : timur;
        int stacks = f.stacks; f.stacks = 0; f.freezeUntil = e.motionTick + 300; f.freezePower = Math.min(1, stacks * .1);
        e.damageBoss(gem ? Engine.HitBoss.BRUNO : e.primaryBoss(),
                Engine.round((gem ? e.brunoMaxHp() : e.bossMaxHp()) * e.settings.classes().cryoFreezeDamagePercent() / 100 * stacks),
                -p.id, gem ? e.bruno.x : e.bossX, gem ? Bruno.Y : e.bossY, 0, Projectiles.ICE.styleId(), p.id);
    }
    /** Whole boss ticks preserve the fixed-step attack sweeps while scaling every boss timer. */
    boolean advance(Engine e, boolean gem) {
        Frost f = gem ? bruno : timur;
        f.remainder += scale(e, gem);
        if (f.remainder + 1e-9 >= 1) { f.remainder = Math.max(0, f.remainder - 1); return true; }
        if (gem) { e.bruno.started++; for (Engine.Player p : e.players.values()) if (p.nextLaserHitTick > e.tick) p.nextLaserHitTick++; }
        else if (!e.kirillRound()) e.tongueStarted++;
        return false;
    }
    double scale(Engine e, boolean gem) {
        Frost f = gem ? bruno : timur;
        if (volt.stunned(e, gem)) return 0;
        double speed = 1 - .03 * f.stacks;
        if (e.motionTick < f.freezeUntil) speed *= Math.max(0, 1 - f.freezePower);
        double x = gem ? e.bruno.x : e.bossX, y = gem ? Bruno.Y : e.bossY;
        double rx = gem ? 70 : e.kirillRound() ? e.settings.kirill().bodyRadiusX() : 53;
        double ry = gem ? 53 : e.kirillRound() ? e.settings.kirill().bodyRadiusY() : 105;
        for (Engine.Player p : e.players.values()) if (p.alive() && p.kit.kind == Kind.CRYO && e.motionTick < p.kit.mistUntil) {
            double dx = Math.max(0, Math.abs(x-p.kit.mistX)-rx);
            double dy = Math.max(0, Math.abs(y-p.kit.mistY)-ry);
            if (dx*dx+dy*dy <= MIST_RADIUS*MIST_RADIUS) { speed *= .5; break; }
        }
        return speed * e.pickups.timeScale(e);
    }
    void shoot(Engine e, Engine.Player p) {
        e.spawnOwned(p, p.x, p.y, damage(e, p));
        if (e.motionTick < p.buff.ghostUntil) p.buff.ghostUntil = Math.max(e.motionTick,p.buff.ghostUntil-15);
        if (p.kit.kind != Kind.QUEEN || p.kit.shield > 0) return;
        for (int i = 0; i < p.kit.brood; i++) {
            double x, y;
            if (q(e, p)) { double side = (i - (p.kit.brood - 1) / 2.0) * 52;
                x = p.x + Math.cos(p.angle) * 50 - Math.sin(p.angle) * side;
                y = p.y + Math.sin(p.angle) * 50 + Math.cos(p.angle) * side;
            } else { double a = e.motionTick * Engine.DT * 2 + i * Math.PI * 2 / p.kit.brood;
                x = p.x + Math.cos(a) * 65; y = p.y + Math.sin(a) * 65; }
            e.spawnOwned(p, x, y, damage(e, p) * e.settings.classes().queenCompanionDamageMultiplier() * (q(e, p) ? e.settings.classes().queenFocusDamageMultiplier() : 1));
        }
    }
    int frameBytes(int actors, int shots, int hits) { return 40 + actors * PLAYER_BYTES + (shots + hits) * 4; }
    void frame(Engine e, ByteBuffer b, int count) {
        b.putInt(FRAME_MAGIC).putInt(count);
        for (Engine.Player p : e.players.values()) if (p.inRound) {
            Kit k = p.kit;
            b.putInt(p.id).putInt(k.kind.wireId).putInt(k.stacks).putInt(k.brood).putInt(k.shield)
                    .putInt(k.qReady).putInt(k.eReady).putInt(k.qUntil).putInt(k.eUntil)
                    .putFloat((float)k.mistX).putFloat((float)k.mistY).putInt(k.mistUntil);
        }
        frostFrame(e, b, timur, false); frostFrame(e, b, bruno, true);
    }
    private void frostFrame(Engine e, ByteBuffer b, Frost f, boolean gem) {
        b.putInt(f.stacks).putInt(f.freezeUntil).putFloat((float)f.freezePower).putFloat((float)scale(e, gem));
    }
}
