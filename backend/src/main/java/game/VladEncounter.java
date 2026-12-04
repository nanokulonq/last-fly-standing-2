package game;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Random;

/** Four combat stages; linked Goths retain independent HP and action clocks. */
final class VladEncounter implements BossEncounter {
    static final int OPENING = 0, STIMULANT = 1, ENLARGED = 2, ARRIVAL = 3, LINKED = 4, REVEAL = 5, FINAL = 6;
    static final double RX = 45, RY = 100;
    final VladFlights keys = new VladFlights(false), combines = new VladFlights(true);
    final VladGoths goths = new VladGoths(this);
    final VladSword sword = new VladSword();
    private final List<ArenaHazards.Source> sources = List.of(keys, combines, goths.kisses);
    private final Body body = new Body();
    private final Random random = new Random();
    int phase, started, facing = 1;
    double clock, nextKey, nextVolley, nextMelee, strike = -1000;
    double walkTime, oldX, oldY, combineClock, revealHp;
    int rageUntil;
    boolean revenge;
    public String id() { return "VLAD"; }
    public Body body() { return body; }
    public Engine.HitBoss primaryBoss() { return Engine.HitBoss.VLAD; }
    public List<ArenaHazards.Source> hazards() { return sources; }
    public double maxHp(Engine e) { return e.combat().vladHp(); }
    double size(Engine e) { return phase == ENLARGED || phase == REVEAL || phase == FINAL ? e.settings.vladPhaseMultiplier() : 1; }
    boolean raging(Engine e) { return e.motionTick < rageUntil; }
    double rate(Engine e) { return raging(e) ? e.settings.vladRageMultiplier() : 1; }
    public boolean pickupBlocked(Engine e, double x, double y) {
        return Math.abs(x - body.x) < RX * size(e) + 30 && Math.abs(y - body.y) < RY * size(e) + 30;
    }
    public List<CombatTarget> createTargets(Engine e) {
        return goths.targets(e, new CombatTarget.Primary(e) {
            double radiusX() { return RX * size(e); }
            double radiusY() { return RY * size(e); }
            void interruptAttacks(Engine engine, int now) { strike = -1000; sword.interrupt(engine, now, clock); }
        });
    }
    static int ticks(double seconds) { return Math.max(1, (int)Math.round(seconds / Engine.DT)); }
    private void cooldowns(Engine e) {
        clock = nextMelee = 0; strike = -1000;
        nextKey = ticks(e.settings.vladKeyInterval()); nextVolley = ticks(e.settings.vladVolleyInterval());
        combineClock = walkTime = 0; oldX = body.x; oldY = body.y;
    }
    public void reset(Engine e) { phase = started = rageUntil = 0; revealHp = 0; revenge = false; facing = 1; keys.reset(); combines.reset(); goths.reset(); sword.reset(e); cooldowns(e); }
    public void clear(Engine e) { keys.clear(); combines.clear(); goths.kisses.clear(); sword.clear(); strike = -1000; }
    public void pause(Engine e, boolean clearShots) { clear(e); }
    public boolean cinematic(Engine e) { return phase == STIMULANT || phase == ARRIVAL || phase == REVEAL; }
    public boolean vulnerable(Engine e) { return !cinematic(e) && body.hp > 0; }
    public boolean defeated(Engine e) { return phase == FINAL && body.hp <= 0; }
    public void advanceCutscene(Engine e) {
        double duration = phase == STIMULANT ? e.settings.vladTransformationDuration() : phase == ARRIVAL ? e.settings.vladGothArrivalDuration() : e.settings.vladFinaleDuration();
        double progress = (e.tick - started) * Engine.DT / duration;
        if (phase == ARRIVAL) goths.arrival(e, progress);
        double fromHp = phase == REVEAL ? revealHp : 0;
        body.hp = Engine.round(fromHp + (maxHp(e) - fromHp) * (phase == ARRIVAL
                ? Engine.clamp((progress - .55) / .45, 0, 1) : Engine.clamp((progress - .5) * 2, 0, 1)));
        if (progress + 1e-9 >= 1) {
            phase = phase == STIMULANT ? ENLARGED : phase == ARRIVAL ? LINKED : FINAL;
            started = e.tick; body.hp = maxHp(e); e.targets.nextStage(); e.targets.resetEffects(); cooldowns(e); sword.reset(e);
            body.x = Engine.clamp(body.x, RX * size(e), ArenaBounds.WIDTH - RX * size(e));
            body.y = Engine.clamp(body.y, RY * size(e), ArenaBounds.HEIGHT - RY * size(e));
            oldX = body.x; oldY = body.y;
        }
    }
    void beginFinale(Engine e) {
        revealHp = body.hp; revenge = body.hp <= 0; phase = REVEAL; started = e.tick; e.targets.nextStage(); e.beginCutscene(true);
    }
    public void step(Engine e) {
        if (cinematic(e)) return;
        oldX = body.x; oldY = body.y;
        boolean advance = e.classes.advance(e, e.targets.primary());
        if (advance && vulnerable(e)) {
            clock += rate(e);
        }
        if (phase == FINAL) {
            sword.step(e, this, advance, rate(e));
        }
        if (advance && vulnerable(e) && (phase != FINAL || sword.phase == 0)) {
            Engine.Player target = nearest(e, body.x, body.y);
            if (target != null) {
                double dx = target.x - body.x, dy = target.y - body.y, length = Math.hypot(dx, dy), s = size(e);
                double move = Math.min(e.settings.vladSpeed() * s * rate(e) * Engine.DT * e.classes.movementScale(e, e.targets.primary()), Math.max(0, length - 65 * s));
                if (length > 0) {
                    body.angle = Math.atan2(dy, dx);
                    body.x = Engine.clamp(body.x + dx / length * move, RX * s, ArenaBounds.WIDTH - RX * s);
                    body.y = Engine.clamp(body.y + dy / length * move, RY * s, ArenaBounds.HEIGHT - RY * s);
                    if ((strike < 0 || (clock - strike) * Engine.DT >= .52) && Math.abs(dx) > 1e-6) facing = dx < 0 ? -1 : 1;
                    walkTime += Math.hypot(body.x - oldX, body.y - oldY) / (e.settings.vladSpeed() > 0 ? e.settings.vladSpeed() : 1);
                }
                if (phase != FINAL && clock >= nextKey) { nextKey = clock + ticks(e.settings.vladKeyInterval()); cone(e, target); }
            }
            if (phase != FINAL && clock >= nextVolley) {
                nextVolley = clock + ticks(e.settings.vladVolleyInterval());
                for (Engine.Player p : e.players.values()) if (p.alive()) cone(e, p);
            }
        }
        if (phase != FINAL && vulnerable(e) && e.classes.scale(e, e.targets.primary()) > 0 && clock >= nextMelee) melee(e);
        if (phase != FINAL && body.hp > 0) {
            combineClock += Engine.DT * e.pickups.timeScale(e);
            if (combineClock + 1e-9 >= e.settings.vladCombineInterval()) { combineClock = 0; spawnCombine(e); }
        }
        keys.step(e); combines.step(e);
        if (phase == LINKED) goths.step(e);
        if (phase == FINAL) sword.ghosts(e);
    }
    private void cone(Engine e, Engine.Player p) {
        double angle = Math.atan2(p.y - body.y, p.x - body.x), spread = e.settings.vladKeySpread() * Math.PI / 180;
        for (int i = -1; i <= 1; i++) keys.spawn(e, body.x, body.y, angle + i * spread, size(e));
    }
    static Engine.Player nearest(Engine e, double x, double y) {
        Engine.Player nearest = null; double best = Double.POSITIVE_INFINITY;
        for (Engine.Player p : e.players.values()) if (p.alive()) {
            double distance = Math.hypot(p.x - x, p.y - y);
            if (distance < best) { best = distance; nearest = p; }
        }
        int decoy = e.pickups.decoyTarget(e, x, y);
        return decoy != 0 ? e.pickups.target(e, decoy) : nearest;
    }
    private void melee(Engine e) {
        if (e.settings.vladMeleeRadius() <= 0) return;
        boolean struck = false; double nearest = Double.POSITIVE_INFINITY; int side = facing, selected = Integer.MAX_VALUE;
        for (Engine.Player p : e.players.values()) {
            if (!e.targets.canAct(e.targets.primary())) break;
            if (!e.vulnerable(p) || !Engine.intersects(p.beforeX - oldX, p.beforeY - oldY, p.x - body.x, p.y - body.y, 0, 0, e.settings.vladMeleeRadius() * size(e))) continue;
            double distance = Math.hypot(p.x - body.x, p.y - body.y);
            if (distance < nearest || distance == nearest && p.id < selected) { nearest = distance; selected = p.id; side = p.x < body.x ? -1 : 1; }
            Classes.hurt(e, p, e.combat().vladMelee(), body.x, body.y); struck = true;
        }
        if (struck) { facing = side; strike = clock; nextMelee = clock + ticks(e.settings.vladMeleeInterval()); }
    }
    private void spawnCombine(Engine e) {
        double r = e.settings.vladCombineRadius(), margin = r * 1.5;
        // Eight compass directions, with compatible entry edges. Never aim at a fly.
        for (int attempt = 0; attempt < 12; attempt++) {
            int direction = random.nextInt(8); double angle = direction * Math.PI / 4;
            double dx = Math.cos(angle), dy = Math.sin(angle), x, y;
            if (Math.abs(dx) > .1 && (Math.abs(dy) < .1 || random.nextBoolean())) {
                x = dx > 0 ? -margin : ArenaBounds.WIDTH + margin; y = random.nextDouble() * ArenaBounds.HEIGHT;
            } else { y = dy > 0 ? -margin : ArenaBounds.HEIGHT + margin; x = random.nextDouble() * ArenaBounds.WIDTH; }
            boolean safe = true;
            double approach = e.settings.vladCombineSpeed() * .6;
            for (Engine.Player p : e.players.values()) if (p.alive() && Engine.intersects(x, y, x + dx * approach, y + dy * approach, p.x, p.y, r + 60)) { safe = false; break; }
            if (safe) { combines.spawn(e, x, y, angle, 1); return; }
        }
    }
    public Contact contact(Engine e, Engine.Bullet shot, double nx, double ny) { return contact(e, shot, nx, ny, 0); }
    public Contact contact(Engine e, Engine.Bullet shot, double nx, double ny, double padding) {
        double rx = RX * size(e) + padding, ry = RY * size(e) + padding;
        double best = !vulnerable(e) ? Double.POSITIVE_INFINITY : Engine.ellipseEntry(
                (shot.x - oldX) / rx, (shot.y - oldY) / ry, (nx - body.x) / rx, (ny - body.y) / ry);
        Engine.HitBoss boss = primaryBoss();
        if (phase == LINKED) for (int i = 0; i < VladGoths.COUNT; i++) {
            var g = goths.all[i]; if (g.hp <= 0) continue;
            double entry = Engine.ellipseEntry((shot.x - g.oldX) / (VladGoths.RX + padding), (shot.y - g.oldY) / (VladGoths.RY + padding),
                    (nx - g.x) / (VladGoths.RX + padding), (ny - g.y) / (VladGoths.RY + padding));
            if (entry < best) { best = entry; boss = VladGoths.IDS[i]; }
        }
        return new Contact(boss, best);
    }
    public double damage(Engine e, Engine.HitBoss boss, double amount) {
        for (int i = 0; i < VladGoths.COUNT; i++) if (boss == VladGoths.IDS[i]) return goths.damage(e, i, amount);
        if (boss != primaryBoss() || !vulnerable(e)) return 0;
        double actual = Math.min(body.hp, Engine.round(amount)); body.hp = Engine.round(body.hp - actual);
        if (body.hp <= 0 && (phase == OPENING || phase == ENLARGED)) {
            phase = phase == OPENING ? STIMULANT : ARRIVAL; started = e.tick; e.targets.nextStage(); e.beginCutscene(true);
            if (phase == ARRIVAL) goths.beginArrival(e);
        }
        return actual;
    }
    public int frameSectionId() { return FrameSections.VLAD; }
    public int frameBytes(Engine e, int actors, boolean snapshot, double scale) { return 28 + keys.bytes(snapshot, scale) + combines.bytes(snapshot, scale)
            + 12 + VladGoths.COUNT * VladGoths.BYTES + goths.kisses.bytes(snapshot, scale) + 24 + sword.ghostCount() * VladSword.GHOST_BYTES; }
    public void frame(Engine e, ByteBuffer out, int actors, boolean snapshot, double scale) {
        out.putInt(FrameSections.VLAD).putInt(phase).putInt(started).putInt(facing).putFloat((float)walkTime)
                .putFloat(strike < 0 ? -1 : (float)((clock - strike) * Engine.DT)).putFloat((float)size(e));
        keys.frame(e, out, snapshot, scale); combines.frame(e, out, snapshot, scale);
        out.putInt(rageUntil).putInt(revenge ? 1 : 0).putFloat((float)rate(e)); goths.frame(e, out);
        goths.kisses.frame(e, out, snapshot, scale); sword.frame(out);
    }
}
