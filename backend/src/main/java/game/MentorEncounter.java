package game;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Random;

/** Mentor owns his action clock; arena beams and launched torpedoes remain independent hazards. */
final class MentorEncounter implements BossEncounter {
    static final double RX = 45, RY = 105;
    static final int BEAMS_PER_AXIS = 7;
    private final Body body = new Body();
    final MentorTorpedoes torpedoes = new MentorTorpedoes();
    private final List<ArenaHazards.Source> sources = List.of(torpedoes);
    private final Random random = new Random();
    private final Slot[] slots = new Slot[8];
    private final Money[] money = new Money[128];
    private int moneyCount, clock, nextVolley, bursts, pendingBursts;
    int beamPhase, beamAxis;
    double beamClock, beamStarted, oldX, oldY, walkTime;
    int facing = 1;
    private static final class Slot { int id, nextAura; double nextBeam; }
    private static final class Money { int player, tick; double x, y; }
    MentorEncounter() {
        for (int i = 0; i < slots.length; i++) slots[i] = new Slot();
        for (int i = 0; i < money.length; i++) money[i] = new Money();
    }
    public String id() { return "MENTOR"; }
    public Body body() { return body; }
    public Engine.HitBoss primaryBoss() { return Engine.HitBoss.MENTOR; }
    public List<ArenaHazards.Source> hazards() { return sources; }
    public double maxHp(Engine e) { return e.combat().mentorHp(); }
    public List<CombatTarget> createTargets(Engine e) {
        return List.of(new CombatTarget.Primary(e) {
            double radiusX() { return RX; }
            double radiusY() { return RY; }
        });
    }
    private static int ticks(double seconds) { return Math.max(1, (int)Math.round(seconds / Engine.DT)); }
    public void reset(Engine e) {
        torpedoes.reset(); moneyCount = clock = bursts = pendingBursts = 0;
        nextVolley = ticks(e.settings.mentorTorpedoInterval());
        beamPhase = 1; beamAxis = random.nextBoolean() ? 0 : 1; beamClock = beamStarted = walkTime = 0;
        oldX = body.x; oldY = body.y; facing = 1;
        for (Slot slot : slots) { slot.id = slot.nextAura = 0; slot.nextBeam = 0; }
    }
    public void clear(Engine e) { torpedoes.clear(); beamPhase = 0; pendingBursts = 0; }
    public boolean cinematic(Engine e) { return false; }
    public void advanceCutscene(Engine e) { }
    public boolean vulnerable(Engine e) { return body.hp > 0; }
    public boolean defeated(Engine e) { return body.hp <= 0; }
    public void step(Engine e) {
        oldX = body.x; oldY = body.y;
        for (Slot slot : slots) if (!e.players.containsKey(slot.id)) { slot.id = slot.nextAura = 0; slot.nextBeam = 0; }
        if (vulnerable(e)) {
            boolean advance = e.classes.advance(e, e.targets.primary());
            if (advance) {
                clock++;
                pursue(e);
                if (clock >= nextVolley) {
                    nextVolley = clock + ticks(e.settings.mentorTorpedoInterval());
                    for (Engine.Player p : e.players.values()) if (p.alive())
                        torpedoes.spawn(e, Math.atan2(p.y - body.y, p.x - body.x), p.id);
                }
                while (pendingBursts > 0) {
                    pendingBursts--;
                    for (int i = 0; i < 8; i++) torpedoes.spawn(e, i * Math.PI / 4, 0);
                }
            }
            if (e.classes.scale(e, e.targets.primary()) > 0) aura(e);
        }
        beams(e);
        torpedoes.step(e);
    }
    private void pursue(Engine e) {
        Engine.Player nearest = null; double best = Double.POSITIVE_INFINITY;
        for (Engine.Player p : e.players.values()) if (p.alive()) {
            double d = Math.hypot(p.x - body.x, p.y - body.y);
            if (d < best) { best = d; nearest = p; }
        }
        int decoy = e.pickups.decoyTarget(e, body.x, body.y);
        if (decoy != 0) nearest = e.pickups.target(e, decoy);
        if (nearest == null) return;
        double dx = nearest.x - body.x, dy = nearest.y - body.y, length = Math.hypot(dx, dy);
        double move = Math.min(e.settings.mentorSpeed() * Engine.DT, Math.max(0, length - 75));
        if (length == 0 || move == 0) return;
        body.angle = Math.atan2(dy, dx);
        body.x = Engine.clamp(body.x + dx / length * move, RX, ArenaBounds.WIDTH - RX);
        body.y = Engine.clamp(body.y + dy / length * move, RY, ArenaBounds.HEIGHT - RY);
        if (Math.abs(body.x - oldX) > 1e-6) facing = body.x < oldX ? -1 : 1;
        walkTime += Math.hypot(body.x - oldX, body.y - oldY) / 110;
    }
    private Slot slot(int id) {
        for (Slot slot : slots) if (slot.id == id) return slot;
        for (Slot slot : slots) if (slot.id == 0) { slot.id = id; return slot; }
        throw new IllegalStateException("Mentor player slots exhausted");
    }
    private void aura(Engine e) {
        double radius = e.settings.mentorAuraRadius();
        if (radius == 0) return;
        for (Engine.Player p : e.players.values()) {
            if (!e.targets.canAct(e.targets.primary())) break;
            if (!e.vulnerable(p)) continue;
            Slot slot = slot(p.id);
            if (clock < slot.nextAura || !Engine.intersects(p.beforeX - oldX, p.beforeY - oldY, p.x - body.x, p.y - body.y, 0, 0, radius + 20)) continue;
            double x = p.x, y = p.y;
            if (Classes.hurt(e, p, e.combat().mentorAura(), body.x, body.y) && moneyCount < money.length) {
                Money m = money[moneyCount++]; m.player = p.id; m.tick = e.motionTick; m.x = x; m.y = y;
            }
            slot.nextAura = clock + ticks(e.settings.mentorAuraInterval());
        }
    }
    private void beams(Engine e) {
        if (beamPhase == 0 && !vulnerable(e)) return;
        beamClock += e.pickups.timeScale(e);
        double duration = switch (beamPhase) {
            case 1 -> e.settings.mentorBeamWarning();
            case 2 -> e.settings.mentorBeamDuration();
            default -> e.settings.mentorBeamCooldown();
        };
        if ((beamClock - beamStarted) * Engine.DT + 1e-9 >= duration) {
            beamStarted = beamClock;
            beamPhase = (beamPhase + 1) % 3;
            if (beamPhase == 1) beamAxis = random.nextBoolean() ? 0 : 1;
            if (beamPhase == 2) for (Slot slot : slots) slot.nextBeam = 0;
        }
        if (beamPhase != 2) return;
        double radius = e.settings.mentorBeamWidth() / 2 + 20;
        for (Engine.Player p : e.players.values()) if (e.vulnerable(p)) {
            Slot slot = slot(p.id);
            if (beamClock < slot.nextBeam) continue;
            for (int i = 0; i < BEAMS_PER_AXIS; i++) {
                boolean vertical = beamAxis == 1;
                double dimension = vertical ? ArenaBounds.WIDTH : ArenaBounds.HEIGHT;
                double a = vertical ? p.beforeX : p.beforeY, b = vertical ? p.x : p.y;
                double at = dimension * (i + 1) / (BEAMS_PER_AXIS + 1);
                if (Math.min(a, b) <= at + radius && Math.max(a, b) >= at - radius) {
                    Classes.hurt(e, p, e.combat().mentorBeam(), vertical ? at : p.x, vertical ? p.y : at);
                    slot.nextBeam = beamClock + ticks(e.settings.mentorBeamHitInterval()); break;
                }
            }
        }
    }
    public Contact contact(Engine e, Engine.Bullet shot, double nx, double ny) {
        return new Contact(primaryBoss(), body.hp <= 0 ? Double.POSITIVE_INFINITY : Engine.ellipseEntry(
                (shot.x - oldX) / RX, (shot.y - oldY) / RY, (nx - body.x) / RX, (ny - body.y) / RY));
    }
    public double damage(Engine e, Engine.HitBoss boss, double amount) {
        if (boss != primaryBoss() || !vulnerable(e)) return 0;
        double actual = Math.min(body.hp, Engine.round(amount)); body.hp = Engine.round(body.hp - actual);
        // Preserve every crossed living threshold, including a large hit crossing several at once.
        while (bursts < 4 && body.hp <= maxHp(e) * (4 - bursts) / 5 + 1e-9) { bursts++; pendingBursts++; }
        if (body.hp <= 0) pendingBursts = 0;
        return actual;
    }
    public int frameSectionId() { return FrameSections.MENTOR; }
    public int frameBytes(Engine e, int actors, boolean snapshot, double scale) { return 28 + torpedoes.bytes(snapshot, scale) + (snapshot ? 0 : moneyCount * 16); }
    public void frame(Engine e, ByteBuffer out, int actors, boolean snapshot, double scale) {
        out.putInt(FrameSections.MENTOR).putInt(beamPhase).putInt(beamAxis).putFloat((float)((beamClock - beamStarted) * Engine.DT))
                .putInt(facing).putFloat((float)walkTime);
        torpedoes.frame(e, out, snapshot, scale);
        out.putInt(snapshot ? 0 : moneyCount);
        if (!snapshot) {
            for (int i = 0; i < moneyCount; i++) { Money m = money[i]; out.putInt(m.player).putInt(m.tick).putFloat((float)m.x).putFloat((float)m.y); }
            moneyCount = 0;
        }
    }
}
