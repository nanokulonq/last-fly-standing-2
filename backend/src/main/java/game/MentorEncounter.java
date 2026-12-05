package game;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Random;

/** Mentor owns his action clock; arena beams and launched torpedoes remain independent hazards. */
final class MentorEncounter implements BossEncounter {
    static final double RX = 45, RY = 105;
    static final int BEAMS_PER_AXIS = 7;
    enum Phase { OPENING, ARRIVAL, DUO, GHOSTS, FINAL }
    Phase phase = Phase.OPENING;
    int phaseStarted, assistantFacing = 1, assistantClock, nextPlane, nextPlanes;
    double assistantX, assistantY, assistantHp, assistantOldX, assistantOldY, arrivalX, arrivalY, arrivalEndX, arrivalEndY, flightTime;
    final MentorEyes mentorEyes = new MentorEyes(), assistantEyes = new MentorEyes();
    final MentorTorpedoes planes = new MentorTorpedoes(true);
    private final Body body = new Body();
    final MentorTorpedoes torpedoes = new MentorTorpedoes();
    private final List<ArenaHazards.Source> sources = List.of(torpedoes, planes);
    private final Random random = new Random();
    private final Slot[] slots = new Slot[Engine.MAX_PLAYERS];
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
            void interruptAttacks(Engine engine, int now) { mentorEyes.interrupt(engine, now); }
        }, new CombatTarget("MENTOR/alexander", Engine.HitBoss.ALEXANDER) {
            double x() { return assistantX; }
            double y() { return assistantY; }
            double radiusX() { return 88; }
            double radiusY() { return 108; }
            double hp() { return assistantHp; }
            double maxHp() { return e.combat().alexanderHp(); }
            boolean active() { return phase == Phase.DUO || phase == Phase.FINAL; }
            boolean vulnerable() { return active() && assistantHp > 0; }
            double damage(double amount) { return MentorEncounter.this.damage(e, presentation, amount); }
            void interruptAttacks(Engine engine, int now) { assistantEyes.interrupt(engine, now); }
        });
    }
    private static int ticks(double seconds) { return Math.max(1, (int)Math.round(seconds / Engine.DT)); }
    public void reset(Engine e) {
        torpedoes.reset(); moneyCount = clock = bursts = pendingBursts = 0;
        nextVolley = ticks(e.settings.mentorTorpedoInterval());
        beamPhase = 1; beamAxis = random.nextBoolean() ? 0 : 1; beamClock = beamStarted = walkTime = 0;
        oldX = body.x; oldY = body.y; facing = 1;
        phase = Phase.OPENING; phaseStarted = assistantClock = 0;
        assistantHp = 0; assistantX = assistantOldX = 180; assistantY = assistantOldY = 180; assistantFacing = 1; flightTime = 0;
        planes.reset(); mentorEyes.reset(); assistantEyes.reset();
        nextPlane = ticks(e.settings.alexanderPlaneInterval()); nextPlanes = ticks(e.settings.alexanderVolleyInterval());
        for (Slot slot : slots) { slot.id = slot.nextAura = 0; slot.nextBeam = 0; }
    }
    public void clear(Engine e) { torpedoes.clear(); planes.clear(); mentorEyes.reset(); assistantEyes.reset(); beamPhase = 0; pendingBursts = 0; }
    public boolean cinematic(Engine e) { return phase == Phase.ARRIVAL || phase == Phase.GHOSTS; }
    public void pause(Engine e, boolean clearShots) { clear(e); moneyCount = 0; }
    public void advanceCutscene(Engine e) {
        int age = e.tick - phaseStarted;
        if (phase == Phase.ARRIVAL) {
            double t = Engine.clamp((age - 90) / 180.0, 0, 1); t = t * t * (3 - 2 * t);
            assistantX = arrivalX + (arrivalEndX - arrivalX) * t; assistantY = arrivalY + (arrivalEndY - arrivalY) * t;
            assistantFacing = arrivalEndX < arrivalX ? -1 : 1;
            flightTime = age * Engine.DT;
            body.hp = Engine.round(maxHp(e) * Engine.clamp((age - 270) / 120.0, 0, 1));
            if (age >= 570) resume(e, Phase.DUO);
        } else if (phase == Phase.GHOSTS) {
            // Each named spirit is visible for 1.5 s before entering its recipient.
            if (age >= 360) body.hp = maxHp(e);
            if (age >= 450) assistantHp = e.combat().alexanderHp();
            if (age >= 540) resume(e, Phase.FINAL);
        }
    }
    private void resume(Engine e, Phase next) {
        phase = next; phaseStarted = e.tick; e.targets.nextStage(); e.targets.resetEffects();
        body.hp = maxHp(e); assistantHp = e.combat().alexanderHp();
        oldX = body.x; oldY = body.y; assistantOldX = assistantX; assistantOldY = assistantY;
        clock = assistantClock = bursts = pendingBursts = 0;
        nextVolley = ticks(e.settings.mentorTorpedoInterval());
        nextPlane = ticks(e.settings.alexanderPlaneInterval()); nextPlanes = ticks(e.settings.alexanderVolleyInterval());
        beamPhase = 1; beamClock = beamStarted = 0;
        mentorEyes.reset(); assistantEyes.reset();
        for (Slot slot : slots) { slot.nextAura = 0; slot.nextBeam = 0; }
    }
    private void cutscene(Engine e, Phase next) {
        phase = next; phaseStarted = e.tick; e.targets.nextStage(); e.beginCutscene(true);
        if (next == Phase.ARRIVAL) {
            arrivalX = random.nextBoolean() ? 180 : ArenaBounds.WIDTH - 180;
            arrivalY = random.nextBoolean() ? 180 : ArenaBounds.HEIGHT - 180;
            assistantX = arrivalX; assistantY = arrivalY; assistantHp = e.combat().alexanderHp();
            arrivalEndX = Engine.clamp(body.x + (body.x < ArenaBounds.CENTER_X ? 220 : -220), 100, ArenaBounds.WIDTH - 100);
            arrivalEndY = Engine.clamp(body.y, 120, ArenaBounds.HEIGHT - 120);
        }
    }
    public boolean vulnerable(Engine e) { return !cinematic(e) && body.hp > 0; }
    public boolean defeated(Engine e) { return phase == Phase.FINAL && body.hp <= 0 && assistantHp <= 0; }
    public void step(Engine e) {
        if (cinematic(e)) return;
        oldX = body.x; oldY = body.y;
        for (Slot slot : slots) if (!e.players.containsKey(slot.id)) { slot.id = slot.nextAura = 0; slot.nextBeam = 0; }
        if (vulnerable(e)) {
            boolean advance = e.classes.advance(e, e.targets.primary());
            if (advance) {
                clock++;
                if (mentorEyes.phase == 0) pursue(e);
                if (clock >= nextVolley) {
                    nextVolley = clock + ticks(e.settings.mentorTorpedoInterval());
                    Engine.Player focus = e.pickups.target(e, e.pickups.decoyTarget(e, body.x, body.y));
                    if (focus != null && focus.id < 0) torpedoes.spawn(e, Math.atan2(focus.y - body.y, focus.x - body.x), focus.id);
                    else for (Engine.Player p : e.players.values()) if (p.alive())
                            torpedoes.spawn(e, Math.atan2(p.y - body.y, p.x - body.x), p.id);
                }
                while (pendingBursts > 0) {
                    pendingBursts--;
                    for (int i = 0; i < 8; i++) torpedoes.spawn(e, i * Math.PI / 4, 0);
                }
            }
            if (e.classes.scale(e, e.targets.primary()) > 0) aura(e);
            if (phase == Phase.FINAL) mentorEyes.step(e, e.targets.primary(), body.x - 9.75 * facing, body.x + 11.05 * facing, body.y - 61.75, advance);
        }
        assistantOldX = assistantX; assistantOldY = assistantY;
        CombatTarget assistant = e.targets.get(Engine.HitBoss.ALEXANDER);
        if (assistant.eligible()) {
            boolean advance = e.classes.advance(e, assistant);
            if (advance) {
                assistantClock++;
                Engine.Player target = nearest(e, assistantX, assistantY);
                if (target != null) {
                    double dx = target.x - assistantX, dy = target.y - assistantY, length = Math.hypot(dx, dy);
                    double move = Math.min(e.settings.alexanderSpeed() * Engine.DT * e.classes.movementScale(e, assistant), Math.max(0, length - 130));
                    if (length > 0 && assistantEyes.phase == 0) {
                        assistantX = Engine.clamp(assistantX + dx / length * move, 88, ArenaBounds.WIDTH - 88);
                        assistantY = Engine.clamp(assistantY + dy / length * move, 108, ArenaBounds.HEIGHT - 108);
                        if (Math.abs(dx) > 1e-6) assistantFacing = dx < 0 ? -1 : 1;
                    }
                    if (assistantClock >= nextPlane) { nextPlane = assistantClock + ticks(e.settings.alexanderPlaneInterval()); plane(e, target); }
                }
                if (assistantClock >= nextPlanes) {
                    nextPlanes = assistantClock + ticks(e.settings.alexanderVolleyInterval());
                    if (target != null && target.id < 0) plane(e, target);
                    else for (Engine.Player p : e.players.values()) if (p.alive()) plane(e, p);
                }
                if (assistantEyes.phase == 0) flightTime += Engine.DT;
            }
            if (phase == Phase.FINAL) assistantEyes.step(e, assistant, assistantX - 12.35 * assistantFacing, assistantX + 11.7 * assistantFacing, assistantY - 62.4, advance);
        }
        beams(e);
        torpedoes.step(e);
        planes.step(e);
    }
    private void plane(Engine e, Engine.Player p) { planes.spawn(e, assistantX, assistantY, Math.atan2(p.y - assistantY, p.x - assistantX), 0); }
    static Engine.Player nearest(Engine e, double x, double y) {
        Engine.Player nearest = null; double best = Double.POSITIVE_INFINITY;
        for (Engine.Player p : e.players.values()) if (p.alive()) {
            double d = Math.hypot(p.x - x, p.y - y);
            if (d < best) { best = d; nearest = p; }
        }
        int decoy = e.pickups.decoyTarget(e, x, y);
        return decoy != 0 ? e.pickups.target(e, decoy) : nearest;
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
        double move = Math.min(e.settings.mentorSpeed() * Engine.DT * e.classes.movementScale(e, e.targets.primary()), Math.max(0, length - 75));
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
        return contact(e, shot, nx, ny, 0);
    }
    public Contact contact(Engine e, Engine.Bullet shot, double nx, double ny, double padding) {
        double primary = !vulnerable(e) ? Double.POSITIVE_INFINITY : Engine.ellipseEntry(
                (shot.x - oldX) / (RX + padding), (shot.y - oldY) / (RY + padding), (nx - body.x) / (RX + padding), (ny - body.y) / (RY + padding));
        double secondary = !e.targets.get(Engine.HitBoss.ALEXANDER).eligible() ? Double.POSITIVE_INFINITY : Engine.ellipseEntry(
                (shot.x - assistantOldX) / (88 + padding), (shot.y - assistantOldY) / (108 + padding), (nx - assistantX) / (88 + padding), (ny - assistantY) / (108 + padding));
        return secondary < primary ? new Contact(Engine.HitBoss.ALEXANDER, secondary) : new Contact(primaryBoss(), primary);
    }
    public double damage(Engine e, Engine.HitBoss boss, double amount) {
        if (cinematic(e)) return 0;
        if (boss == Engine.HitBoss.ALEXANDER) {
            if (!e.targets.get(boss).eligible()) return 0;
            double actual = Math.min(assistantHp, Engine.round(amount)); assistantHp = Engine.round(assistantHp - actual);
            if (assistantHp <= 0) assistantEyes.reset();
            if (phase == Phase.DUO && assistantHp <= 0 && body.hp <= 0) cutscene(e, Phase.GHOSTS);
            return actual;
        }
        if (boss != primaryBoss() || !vulnerable(e)) return 0;
        double actual = Math.min(body.hp, Engine.round(amount)); body.hp = Engine.round(body.hp - actual);
        // Preserve every crossed living threshold, including a large hit crossing several at once.
        while (bursts < 4 && body.hp <= maxHp(e) * (4 - bursts) / 5 + 1e-9) { bursts++; pendingBursts++; }
        if (body.hp <= 0) {
            pendingBursts = 0; mentorEyes.reset(); beamPhase = 0; torpedoes.clear();
            if (phase == Phase.OPENING) cutscene(e, Phase.ARRIVAL);
            else if (phase == Phase.DUO && assistantHp <= 0) cutscene(e, Phase.GHOSTS);
        }
        return actual;
    }
    public int frameSectionId() { return FrameSections.MENTOR; }
    public int frameBytes(Engine e, int actors, boolean snapshot, double scale) { return 28 + torpedoes.bytes(snapshot, scale) + (snapshot ? 0 : moneyCount * 16) + 56 + 2 * MentorEyes.BYTES + planes.bytes(snapshot, scale); }
    public void frame(Engine e, ByteBuffer out, int actors, boolean snapshot, double scale) {
        out.putInt(FrameSections.MENTOR).putInt(beamPhase).putInt(beamAxis).putFloat((float)((beamClock - beamStarted) * Engine.DT))
                .putInt(facing).putFloat((float)walkTime);
        torpedoes.frame(e, out, snapshot, scale);
        out.putInt(snapshot ? 0 : moneyCount);
        if (!snapshot) {
            for (int i = 0; i < moneyCount; i++) { Money m = money[i]; out.putInt(m.player).putInt(m.tick).putFloat((float)m.x).putFloat((float)m.y); }
            moneyCount = 0;
        }
        out.putInt(phase.ordinal()).putInt(phaseStarted).putFloat((float)assistantX).putFloat((float)assistantY)
                .putFloat((float)assistantHp).putFloat((float)e.combat().alexanderHp()).putInt(assistantFacing).putFloat((float)flightTime);
        CombatTarget assistant = e.targets.get(Engine.HitBoss.ALEXANDER);
        CombatTarget.Effects f = assistant.effects;
        boolean frozen = f.frozen(e.motionTick);
        out.putInt(f.stacks).putInt(frozen ? Math.max(f.freezeStunUntil, f.freezePower >= 1 ? f.freezeUntil : 0) : f.freezeUntil)
                .putFloat(frozen ? 1 : (float)f.freezePower).putFloat((float)e.classes.scale(e, assistant))
                .putInt(f.stunUntil).putInt(e.targets.stunUntil(e.targets.primary()));
        mentorEyes.frame(out); assistantEyes.frame(out); planes.frame(e, out, snapshot, scale);
    }
}
