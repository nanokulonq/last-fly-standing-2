package game;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Random;

/** Vlad's two lives share one target; arena combines keep their independent team clock. */
final class VladEncounter implements BossEncounter {
    static final double RX = 45, RY = 100;
    final VladFlights keys = new VladFlights(false), combines = new VladFlights(true);
    private final List<ArenaHazards.Source> sources = List.of(keys, combines);
    private final Body body = new Body();
    private final Random random = new Random();
    int phase, started, facing = 1, clock, nextKey, nextVolley, nextMelee, strike = -1000;
    double walkTime, oldX, oldY, combineClock;
    public String id() { return "VLAD"; }
    public Body body() { return body; }
    public Engine.HitBoss primaryBoss() { return Engine.HitBoss.VLAD; }
    public List<ArenaHazards.Source> hazards() { return sources; }
    public double maxHp(Engine e) { return e.combat().vladHp(); }
    double size(Engine e) { return phase == 2 ? e.settings.vladPhaseMultiplier() : 1; }
    public boolean pickupBlocked(Engine e, double x, double y) {
        return Math.abs(x - body.x) < RX * size(e) + 30 && Math.abs(y - body.y) < RY * size(e) + 30;
    }
    public List<CombatTarget> createTargets(Engine e) {
        return List.of(new CombatTarget.Primary(e) {
            double radiusX() { return RX * size(e); }
            double radiusY() { return RY * size(e); }
            void interruptAttacks(Engine engine, int now) { strike = -1000; }
        });
    }
    static int ticks(double seconds) { return Math.max(1, (int)Math.round(seconds / Engine.DT)); }
    private void cooldowns(Engine e) {
        clock = nextMelee = 0; strike = -1000;
        nextKey = ticks(e.settings.vladKeyInterval()); nextVolley = ticks(e.settings.vladVolleyInterval());
        combineClock = walkTime = 0; oldX = body.x; oldY = body.y;
    }
    public void reset(Engine e) { phase = started = 0; facing = 1; keys.reset(); combines.reset(); cooldowns(e); }
    public void clear(Engine e) { keys.clear(); combines.clear(); strike = -1000; }
    public void pause(Engine e, boolean clearShots) { clear(e); }
    public boolean cinematic(Engine e) { return phase == 1; }
    public boolean vulnerable(Engine e) { return phase != 1 && body.hp > 0; }
    public boolean defeated(Engine e) { return phase == 2 && body.hp <= 0; }
    public void advanceCutscene(Engine e) {
        double progress = (e.tick - started) * Engine.DT / e.settings.vladTransformationDuration();
        body.hp = Engine.round(maxHp(e) * Engine.clamp((progress - .5) * 2, 0, 1));
        if (progress + 1e-9 >= 1) {
            phase = 2; started = e.tick; body.hp = maxHp(e); e.targets.nextStage(); e.targets.resetEffects(); cooldowns(e);
            body.x = Engine.clamp(body.x, RX * size(e), ArenaBounds.WIDTH - RX * size(e));
            body.y = Engine.clamp(body.y, RY * size(e), ArenaBounds.HEIGHT - RY * size(e));
            oldX = body.x; oldY = body.y;
        }
    }
    public void step(Engine e) {
        if (cinematic(e)) return;
        oldX = body.x; oldY = body.y;
        boolean advance = e.classes.advance(e, e.targets.primary());
        if (advance && vulnerable(e)) {
            clock++;
            Engine.Player target = nearest(e);
            if (target != null) {
                double dx = target.x - body.x, dy = target.y - body.y, length = Math.hypot(dx, dy), s = size(e);
                double move = Math.min(e.settings.vladSpeed() * s * Engine.DT, Math.max(0, length - 65 * s));
                if (length > 0) {
                    body.angle = Math.atan2(dy, dx);
                    body.x = Engine.clamp(body.x + dx / length * move, RX * s, ArenaBounds.WIDTH - RX * s);
                    body.y = Engine.clamp(body.y + dy / length * move, RY * s, ArenaBounds.HEIGHT - RY * s);
                    if ((strike < 0 || (clock - strike) * Engine.DT >= .52) && Math.abs(dx) > 1e-6) facing = dx < 0 ? -1 : 1;
                    walkTime += Math.hypot(body.x - oldX, body.y - oldY) / (e.settings.vladSpeed() > 0 ? e.settings.vladSpeed() : 1);
                }
                if (clock >= nextKey) { nextKey = clock + ticks(e.settings.vladKeyInterval()); cone(e, target); }
            }
            if (clock >= nextVolley) {
                nextVolley = clock + ticks(e.settings.vladVolleyInterval());
                for (Engine.Player p : e.players.values()) if (p.alive()) cone(e, p);
            }
        }
        if (vulnerable(e) && e.classes.scale(e, e.targets.primary()) > 0 && clock >= nextMelee) melee(e);
        combineClock += Engine.DT * e.pickups.timeScale(e);
        if (combineClock + 1e-9 >= e.settings.vladCombineInterval()) { combineClock = 0; spawnCombine(e); }
        keys.step(e); combines.step(e);
    }
    private void cone(Engine e, Engine.Player p) {
        double angle = Math.atan2(p.y - body.y, p.x - body.x), spread = e.settings.vladKeySpread() * Math.PI / 180;
        for (int i = -1; i <= 1; i++) keys.spawn(e, body.x, body.y, angle + i * spread, size(e));
    }
    private Engine.Player nearest(Engine e) {
        Engine.Player nearest = null; double best = Double.POSITIVE_INFINITY;
        for (Engine.Player p : e.players.values()) if (p.alive()) {
            double distance = Math.hypot(p.x - body.x, p.y - body.y);
            if (distance < best) { best = distance; nearest = p; }
        }
        int decoy = e.pickups.decoyTarget(e, body.x, body.y);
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
        return new Contact(primaryBoss(), !vulnerable(e) ? Double.POSITIVE_INFINITY : Engine.ellipseEntry(
                (shot.x - oldX) / rx, (shot.y - oldY) / ry, (nx - body.x) / rx, (ny - body.y) / ry));
    }
    public double damage(Engine e, Engine.HitBoss boss, double amount) {
        if (boss != primaryBoss() || !vulnerable(e)) return 0;
        double actual = Math.min(body.hp, Engine.round(amount)); body.hp = Engine.round(body.hp - actual);
        if (body.hp <= 0 && phase == 0) { phase = 1; started = e.tick; e.targets.nextStage(); e.beginCutscene(true); }
        return actual;
    }
    public int frameSectionId() { return FrameSections.VLAD; }
    public int frameBytes(Engine e, int actors, boolean snapshot, double scale) { return 28 + keys.bytes(snapshot, scale) + combines.bytes(snapshot, scale); }
    public void frame(Engine e, ByteBuffer out, int actors, boolean snapshot, double scale) {
        out.putInt(FrameSections.VLAD).putInt(phase).putInt(started).putInt(facing).putFloat((float)walkTime)
                .putFloat(strike < 0 ? -1 : (float)((clock - strike) * Engine.DT)).putFloat((float)size(e));
        keys.frame(e, out, snapshot, scale); combines.frame(e, out, snapshot, scale);
    }
}
