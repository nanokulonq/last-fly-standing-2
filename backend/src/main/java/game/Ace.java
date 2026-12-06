package game;

import java.nio.ByteBuffer;

final class Ace extends FlyClass {
    static final ClassDefinition DEFINITION = new ClassDefinition("ACE", 0, Engine.MAX_PLAYERS, Projectiles.ACE, Ace::new,
            ClassSettings::aceDamageMultiplier, ClassSettings::aceQCooldown, ClassSettings::aceECooldown);
    int stacks, stackUntil, overloadStart, dashHitsUntil;
    AceTracer tracer;
    AceEcho echoes;
    AceDiscs discs;
    Ace() { super(DEFINITION); }
    @Override void resetState(ClassSettings settings, int now) {
        stacks = stackUntil = overloadStart = dashHitsUntil = 0;
        if (tracer != null) tracer.clear();
        clearDeployables();
    }
    @Override void died(Engine e, Engine.Player p) {
        if (overload(e)) eReady -= eUntil - e.motionTick;
        super.died(e, p);
        dashHitsUntil = 0;
        if (tracer != null) tracer.clear();
        clearDeployables();
    }
    @Override void clearDeployables() {
        if (echoes != null) echoes.clear();
        if (discs != null) discs.clear();
    }
    static boolean usesGuide(Engine.Player p) {
        return p.kit.kind == DEFINITION && switch (p.equipped) {
            case AUTO_AIM, TRACER_BELT, ZEROED_TARGET, WIDE_FRONT -> true;
            default -> false;
        };
    }
    static boolean usesSingleTracer(Engine.Player p) {
        return p.kit.kind == DEFINITION && (p.equipped == MetaProgress.Node.TRACER_BELT || p.equipped == MetaProgress.Node.ZEROED_TARGET);
    }
    static boolean usesFan(Engine.Player p) { return p.kit.kind == DEFINITION && p.equipped == MetaProgress.Node.WIDE_FRONT; }
    static boolean usesDiscs(Engine.Player p) { return p.kit.kind == DEFINITION && p.equipped.discs(); }
    static boolean launchesDiscs(Engine.Player p) { return usesDiscs(p) && p.equipped != MetaProgress.Node.KINETIC_DISCS; }
    boolean full(Engine e, Engine.Player p) { return stacks == Upgrades.inertiaCap(e, p) && e.motionTick < stackUntil; }
    boolean overload(Engine e) { return e.motionTick < eUntil; }
    private boolean afterburner(Engine e) { return e.motionTick < qUntil; }
    private void addInertia(Engine e, Engine.Player p) {
        stacks = Math.min(Upgrades.inertiaCap(e, p), stacks + 1); stackUntil = e.motionTick + Upgrades.ticks(Upgrades.value(e, p, Upgrades.Card.COASTING));
    }
    @Override void step(Engine e, Engine.Player p) {
        if (overload(e)) { stacks = Upgrades.inertiaCap(e, p); stackUntil = eUntil + Upgrades.ticks(Upgrades.value(e, p, Upgrades.Card.COASTING)); }
        else if (e.motionTick >= stackUntil) stacks = 0;
        if (full(e, p)) e.statistics.aceFull(p.id);
        if (tracer != null) tracer.prune(e);
    }
    @Override void aimWeapon(Engine e, Engine.Player p) {
        if (echoes != null) echoes.step(e, p, Classes.rate(e, p, inertiaRate()));
        if (discs != null) discs.step(e, p, stacks);
    }
    private AceEcho echoes() {
        if (echoes == null) echoes = new AceEcho();
        return echoes;
    }
    @Override void dash(Engine e, Engine.Player p) {
        addInertia(e, p);
        e.statistics.aceDash(p.id);
        dashHitsUntil = e.motionTick + AceEcho.DASH_WINDOW;
        if (p.equipped.echo()) echoes().spawn(e, p);
        if (discs != null) discs.launch(p);
    }
    @Override boolean weapon(Engine e, Engine.Player p) {
        if (!usesGuide(p) || !full(e, p)) return super.weapon(e, p);
        boolean tracerShot = p.equipped != MetaProgress.Node.AUTO_AIM && e.projectileCount() < Engine.CAP
                && e.random.nextDouble() < Upgrades.value(e, p, Upgrades.Card.HEATED_BELT) / 100;
        return AceTracer.fire(e, p, tracerShot);
    }
    @Override void hit(Engine e, Engine.Player p, Engine.Bullet shot, CombatTarget target, long life, double actual) {
        if (shot.definition == Projectiles.ACE_ECHO) {
            e.statistics.aceEchoHit(p.id);
            if (p.equipped == MetaProgress.Node.COORDINATED_VOLLEY_II) echoes().onHit(e, p);
            return;
        }
        if (shot.definition.hitBehavior() != Projectiles.HitBehavior.INERTIA) return;
        boolean full = full(e, p);
        e.statistics.aceHit(p.id, full, e.motionTick < dashHitsUntil);
        if (p.equipped == MetaProgress.Node.COORDINATED_VOLLEY_II) echoes().onHit(e, p);
        addInertia(e, p);
        if (p.equipped.discs() && actual > 0 && !e.cinematic()) {
            if (discs == null) discs = new AceDiscs();
            discs.charge(e, p);
        }
        if (overload(e)) {
            int extendedUntil = Math.min(overloadStart + Upgrades.ticks(Upgrades.value(e, p, Upgrades.Card.RED_ZONE)), eUntil + 12);
            eReady += extendedUntil - eUntil;
            eUntil = extendedUntil;
        }
        if (!full || target == null || !e.targets.current(target, life) || !target.eligible() || e.cinematic()) return;
        if (shot.definition == Projectiles.TRACER && p.equipped == MetaProgress.Node.ZEROED_TARGET
                || shot.definition == Projectiles.FAN_TRACER && p.equipped == MetaProgress.Node.WIDE_FRONT) {
            if (tracer == null) tracer = new AceTracer();
            tracer.attach(e, p, target, shot);
        } else if (tracer != null && (shot.definition == Projectiles.ACE || shot.definition == Projectiles.GUIDED_ACE)) {
            tracer.charge(e, p, target);
        }
    }
    @Override void castQ(Engine e, Engine.Player p, double x, double y) {
        qReady = e.motionTick + e.settings.classes().qTicks(kind); qUntil = e.motionTick + 240 + 60 * p.upgrades.count(Upgrades.Card.EXTRA_TANK);
    }
    @Override void castE(Engine e, Engine.Player p, double x, double y) {
        overloadStart = e.motionTick;
        eUntil = overloadStart + 240;
        eReady = eUntil + Upgrades.ticks(Upgrades.value(e, p, Upgrades.Card.OVERCLOCKED_REACTOR));
        stacks = Upgrades.inertiaCap(e, p);
        stackUntil = eUntil + Upgrades.ticks(Upgrades.value(e, p, Upgrades.Card.COASTING));
    }
    @Override double speed(Engine e, Engine.Player p) { return afterburner(e) ? 1 + Upgrades.value(e, p, Upgrades.Card.AFTERBURN_THRUST) / 100 : 1; }
    @Override double dashCost(Engine e, Engine.Player p) { return afterburner(e) ? .5 : 1; }
    @Override double regen(Engine e, Engine.Player p) { return afterburner(e) ? 1.5 : 1; }
    private double inertiaRate() { return 1 + .08 * stacks; }
    @Override double rate(Engine e, Engine.Player p) {
        return inertiaRate() * (overload(e) ? e.settings.classes().aceOverloadRate() : 1);
    }
    @Override double damage(Engine e, Engine.Player p) {
        return 1 + Upgrades.value(e, p, Upgrades.Card.IMPACT_INERTIA) / 100 * stacks;
    }
    @Override void resources(ByteBuffer out) { out.putInt(stacks).putInt(0).putInt(0); }
}
