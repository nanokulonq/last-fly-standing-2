package game;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Random;

import static game.KirillSettings.ticks;

/** Bounded hazard simulation with sparse flight corrections and one-shot effects. */
final class KirillHazards implements ArenaHazards.Source {
    enum Kind { QUESTION, MUMBLE, KEYBOARD, COCONUT, CRACKING }
    enum EffectKind { BAN, MOCK, MOTIVATION }

    static final int CAP = 64;
    private static final int STEER_INTERVAL = 12;
    private static final double QUESTION_SPEED = 365, QUESTION_MARGIN = 165;
    /** Phrases mumbled for every question absorbed during preparation and interview. */
    static final int MUMBLE_COUNT = 5;
    private static final double MUMBLE_SPEED = 420, MUMBLE_JITTER = .35, MUMBLE_OFFSET = 40;
    private static final double KEYBOARD_SPEED = 880, COCONUT_SPEED = 520;
    private static final double MOTIVATION_HEAL = .08;

    static final class Flight {
        int id, variant, until, hits;
        final int[] hitIds = new int[Engine.MAX_PLAYERS];
        double x, y, vx, vy, oldY, stopY;
        Kind kind;
        boolean dirty, mock;

        boolean coconut() { return kind == Kind.COCONUT || kind == Kind.CRACKING; }
    }

    private record Effect(EffectKind kind, int tick, double x, double y) { }

    final ArrayList<Flight> flights = new ArrayList<>(CAP);
    private final ArrayDeque<Flight> pool = new ArrayDeque<>(CAP);
    private final ArrayList<Integer> removed = new ArrayList<>();
    private final ArrayList<Effect> effects = new ArrayList<>();
    private final Random random = new Random();
    private int nextId, nextQuestion, nextCoconut;
    private double encodedScale = 1;

    @Override public int size() { return flights.size(); }
    @Override public void endEncounter(Engine e) { clear(); }

    void reset() {
        clear();
        removed.clear();
        nextId = 0;
        nextQuestion = nextCoconut = 1;
        encodedScale = 1;
    }

    void clear() {
        for (int i = flights.size() - 1; i >= 0; i--) destroy(null, i, ArenaHazards.RemovalCause.ENCOUNTER_END);
        effects.clear();
    }

    void beginFinal(int now) { nextQuestion = nextCoconut = now + 1; }

    private Flight spawn(Engine e, Kind kind, double x, double y) {
        if (size() >= CAP || e.projectileCount() >= Engine.CAP) return null;
        Flight f = pool.pollFirst();
        if (f == null) f = new Flight();
        f.id = ++nextId;
        f.kind = kind;
        f.variant = f.until = f.hits = 0;
        f.x = x;
        f.y = f.oldY = y;
        f.vx = f.vy = 0;
        f.dirty = true;
        flights.add(f);
        return f;
    }

    private void remove(int index) {
        Flight f = flights.get(index);
        removed.add(f.id);
        pool.addLast(f);
        flights.set(index, flights.getLast());
        flights.removeLast();
    }

    private void spawnQuestion(Engine e) {
        int edge = random.nextInt(4);
        double x = switch (edge) {
            case 0 -> -QUESTION_MARGIN;
            case 1 -> ArenaBounds.WIDTH + QUESTION_MARGIN;
            default -> random.nextDouble(85, ArenaBounds.WIDTH - 85);
        };
        double y = switch (edge) {
            case 2 -> -QUESTION_MARGIN;
            case 3 -> ArenaBounds.HEIGHT + QUESTION_MARGIN;
            default -> random.nextDouble(85, ArenaBounds.HEIGHT - 85);
        };
        Flight f = spawn(e, Kind.QUESTION, x, y);
        if (f == null) return;
        f.variant = random.nextInt(Integer.MAX_VALUE);
        f.until = e.motionTick + ticks(e.settings.kirill().questionLifetime());
        aim(f, e.body().x, e.body().y, QUESTION_SPEED);
    }

    private static void aim(Flight f, double x, double y, double speed) {
        double angle = Math.atan2(y - f.y, x - f.x);
        f.vx = Math.cos(angle) * speed;
        f.vy = Math.sin(angle) * speed;
        f.dirty = true;
    }

    Flight spawnCoconut(Engine e, double x, double stopY) {
        Flight f = spawn(e, Kind.COCONUT, x, -e.settings.kirill().coconutRadius());
        if (f == null) return null;
        f.stopY = stopY;
        f.vy = COCONUT_SPEED;
        f.variant = random.nextInt(3, 6);
        f.mock = random.nextBoolean();
        return f;
    }

    void throwKeyboard(Engine e, Engine.Player target) {
        if (!e.targets.canAct(e.targets.primary())) return;
        double angle = target == null ? e.body().angle : Math.atan2(target.y - e.body().y, target.x - e.body().x);
        double dx = Math.cos(angle), dy = Math.sin(angle);
        Flight f = spawn(e, Kind.KEYBOARD, e.body().x + dx * 52, e.body().y + dy * 52);
        if (f == null) return;
        f.vx = dx * KEYBOARD_SPEED;
        f.vy = dy * KEYBOARD_SPEED;
    }

    void step(Engine e, Kirill boss, double oldBossX, double oldBossY) {
        KirillSettings settings = e.settings.kirill();
        if (e.motionTick >= nextQuestion) {
            spawnQuestion(e);
            nextQuestion = e.motionTick + ticks(settings.questionInterval());
        }
        if (boss.phase == Kirill.Phase.FINAL && e.motionTick >= nextCoconut) {
            double margin = Math.max(72, settings.coconutRadius());
            spawnCoconut(e, random.nextDouble(margin, ArenaBounds.WIDTH - margin), random.nextDouble(160, Math.min(ArenaBounds.HEIGHT - 88, ArenaBounds.HEIGHT - margin)));
            nextCoconut = e.motionTick + ticks(settings.coconutInterval());
        }
        double dt = Engine.DT * e.pickups.timeScale(e);
        for (int i = flights.size() - 1; i >= 0; i--) {
            Flight f = flights.get(i);
            switch (f.kind) {
                case QUESTION -> { if (question(e, boss, f, oldBossX, oldBossY, dt, settings)) remove(i); }
                case MUMBLE, KEYBOARD -> { if (hostile(e, f, dt, settings)) remove(i); }
                case COCONUT -> { if (fall(e, f, oldBossX, oldBossY, dt, settings)) remove(i); }
                case CRACKING -> { if (e.motionTick >= f.until) burst(e, i, f.mock); }
            }
        }
    }

    private boolean question(Engine e, Kirill boss, Flight f, double oldX, double oldY, double dt, KirillSettings settings) {
        if (e.motionTick >= f.until) return true;
        double nx = f.x + f.vx * dt, ny = f.y + f.vy * dt;
        double hit = e.targets.canAct(e.targets.primary())
                ? Kirill.entry(settings, f.x, f.y, nx, ny, oldX, oldY, e.body().x, e.body().y, settings.questionBossPadding())
                : Double.POSITIVE_INFINITY;
        damageQuestion(e, f, nx, ny, settings.questionHitRadius(), hit);
        if (Double.isFinite(hit) && e.targets.canAct(e.targets.primary())) {
            boss.embarrassedUntil = e.motionTick + ticks(settings.embarrassmentDuration());
            if (boss.phase == Kirill.Phase.PREPARATION || boss.phase == Kirill.Phase.INTERVIEW) mumble(e);
            return true;
        }
        f.x = nx;
        f.y = ny;
        if ((e.motionTick + f.id) % STEER_INTERVAL == 0) {
            double dx = e.body().x - nx, dy = e.body().y - ny;
            double angle = Math.atan2(dy, dx) - Math.atan2(f.vy, f.vx);
            if (Math.cos(angle) < .9998) aim(f, e.body().x, e.body().y, QUESTION_SPEED);
        }
        return false;
    }

    /** Fans mumbled phrases from Kirill, each aimed with jitter at a random living fly. */
    private void mumble(Engine e) {
        int alive = 0;
        for (Engine.Player p : e.players.values()) if (p.alive()) alive++;
        double bx = e.body().x, by = e.body().y;
        for (int n = 0; n < MUMBLE_COUNT; n++) {
            double angle = random.nextDouble(-Math.PI, Math.PI);
            if (alive > 0) {
                int pick = random.nextInt(alive);
                for (Engine.Player p : e.players.values()) {
                    if (p.alive() && pick-- == 0) {
                        angle = Math.atan2(p.y - by, p.x - bx) + random.nextDouble(-MUMBLE_JITTER, MUMBLE_JITTER);
                        break;
                    }
                }
            }
            double dx = Math.cos(angle), dy = Math.sin(angle);
            Flight f = spawn(e, Kind.MUMBLE, bx + dx * MUMBLE_OFFSET, by + dy * MUMBLE_OFFSET);
            if (f == null) return;
            f.variant = random.nextInt(Integer.MAX_VALUE);
            f.vx = dx * MUMBLE_SPEED;
            f.vy = dy * MUMBLE_SPEED;
        }
    }

    private static boolean hostile(Engine e, Flight f, double dt, KirillSettings settings) {
        boolean keyboard = f.kind == Kind.KEYBOARD;
        double radius = keyboard ? settings.keyboardHitRadius() : settings.questionHitRadius();
        double nx = f.x + f.vx * dt, ny = f.y + f.vy * dt;
        if (keyboard) {
            if (hitPlayer(e, f, nx, ny, radius, e.combat().keyboard(), Double.POSITIVE_INFINITY)) return true;
        } else damageQuestion(e, f, nx, ny, radius, Double.POSITIVE_INFINITY);
        f.x = nx;
        f.y = ny;
        return nx < -QUESTION_MARGIN || nx > ArenaBounds.WIDTH + QUESTION_MARGIN || ny < -QUESTION_MARGIN || ny > ArenaBounds.HEIGHT + QUESTION_MARGIN;
    }

    private static void damageQuestion(Engine e, Flight f, double nx, double ny, double radius, double bossEntry) {
        CombatTarget target = e.targets.primary();
        for (Engine.Player p : e.players.values()) {
            if (!e.vulnerable(p)) continue;
            boolean already = false;
            for (int h = 0; h < f.hits; h++) if (f.hitIds[h] == p.id) { already = true; break; }
            if (already) continue;
            double t = circleEntry(f.x, f.y, nx, ny, p.beforeX, p.beforeY, p.x, p.y, radius);
            if (t < (e.targets.canAct(target) ? bossEntry : Double.POSITIVE_INFINITY)) {
                Classes.hurt(e, p, e.combat().question(), p.x - f.vx, p.y - f.vy);
                f.hitIds[f.hits++] = p.id;
            }
        }
    }

    private static boolean hitPlayer(Engine e, Flight f, double nx, double ny, double radius, double damage, double first) {
        Engine.Player hit = null;
        for (Engine.Player p : e.players.values()) {
            if (!e.vulnerable(p)) continue;
            double t = circleEntry(f.x, f.y, nx, ny, p.beforeX, p.beforeY, p.x, p.y, radius);
            if (t < first) { first = t; hit = p; }
        }
        if (hit != null) {
            Classes.hurt(e, hit, damage, hit.x - f.vx, hit.y - f.vy);
            return true;
        }
        return false;
    }

    private boolean fall(Engine e, Flight f, double oldX, double oldY, double dt, KirillSettings settings) {
        f.oldY = f.y;
        double ny = Math.min(f.y + f.vy * dt, f.stopY);
        double hit = Kirill.entry(settings, f.x, f.y, f.x, ny, oldX, oldY, e.body().x, e.body().y, settings.coconutRadius());
        if (Double.isFinite(hit)) {
            e.body().hp = Math.min(e.bossMaxHp(), Engine.round(e.body().hp + e.bossMaxHp() * MOTIVATION_HEAL));
            effect(EffectKind.MOTIVATION, e.motionTick, e.body().x, e.body().y - 72);
            return true;
        }
        f.y = ny;
        if (ny == f.stopY) {
            f.kind = Kind.CRACKING;
            f.vy = 0;
            f.until = e.motionTick + ticks(settings.coconutCrackDuration());
            f.dirty = true;
        }
        return false;
    }

    private void burst(Engine e, int index, boolean mock) {
        Flight f = flights.get(index);
        double x = f.x, y = Math.max(20, f.y);
        remove(index);
        effect(mock ? EffectKind.MOCK : EffectKind.BAN, e.motionTick, x, y);
        KirillSettings settings = e.settings.kirill();
        double radius = mock ? settings.coconutPullRadius() : settings.coconutBlastRadius();
        for (Engine.Player p : e.players.values()) {
            if (!p.alive() || Math.hypot(p.x - x, p.y - y) > radius) continue;
            if (mock) {
                p.pullX = x;
                p.pullY = y;
                p.pullUntil = e.motionTick + ticks(settings.coconutPullDuration()) + 1;
                p.dashRequested = false;
            } else if (e.vulnerable(p)) Classes.hurt(e, p, e.combat().coconut(), x, y);
        }
        throwKeyboard(e, Kirill.target(e, false));
    }

    boolean hitCoconut(Engine e, double x, double y, double nx, double ny, double first) {
        return hitCoconut(e, x, y, nx, ny, first, 0);
    }
    boolean hitCoconut(Engine e, double x, double y, double nx, double ny, double first, double padding) {
        double radius = e.settings.kirill().coconutRadius() + padding;
        int hit = -1;
        for (int i = 0; i < flights.size(); i++) {
            Flight f = flights.get(i);
            if (!f.coconut()) continue;
            double t = circleEntry(x, y, nx, ny, f.x, f.oldY, f.x, f.y, radius);
            if (t < first) { first = t; hit = i; }
        }
        if (hit < 0) return false;
        Flight f = flights.get(hit);
        if (--f.variant == 0) destroy(e, hit, ArenaHazards.RemovalCause.HIT);
        else f.dirty = true;
        return true;
    }

    private static double circleEntry(double x, double y, double nx, double ny, double cx, double cy,
                                      double ncx, double ncy, double radius) {
        return Engine.ellipseEntry((x - cx) / radius, (y - cy) / radius, (nx - ncx) / radius, (ny - ncy) / radius);
    }

    private void destroy(Engine e, int index, ArenaHazards.RemovalCause cause) {
        // Only a depleted shell hit by a projectile forces the damaging coconut outcome.
        if (cause == ArenaHazards.RemovalCause.HIT && flights.get(index).coconut()) burst(e, index, false);
        else remove(index);
    }

    @Override public void affectArea(Engine e, double x, double y, double radius, ArenaHazards.RemovalCause cause) {
        if (cause != ArenaHazards.RemovalCause.DISCHARGE && cause != ArenaHazards.RemovalCause.DECOY) return;
        for (int i = flights.size() - 1; i >= 0; i--) {
            Flight f = flights.get(i);
            boolean eligible = cause == ArenaHazards.RemovalCause.DISCHARGE || f.kind == Kind.MUMBLE || f.kind == Kind.KEYBOARD;
            if (eligible && Math.hypot(f.x - x, f.y - y) <= radius) destroy(e, i, cause);
        }
    }

    private void effect(EffectKind kind, int tick, double x, double y) {
        if (effects.size() < 128) effects.add(new Effect(kind, tick, x, y));
    }

    private int updates(boolean full) {
        if (full) return size();
        int count = 0;
        for (Flight f : flights) if (f.dirty) count++;
        return count;
    }

    int frameBytes(boolean snapshot, double scale) {
        return 16 + updates(snapshot || scale != encodedScale) * 36 + (snapshot ? 0 : removed.size() * 4 + effects.size() * 16);
    }

    void frame(Engine e, ByteBuffer out, boolean snapshot, double scale) {
        boolean full = snapshot || scale != encodedScale;
        out.putInt(size()).putInt(updates(full));
        for (Flight f : flights) if (full || f.dirty) {
            out.putInt(f.id).putInt(f.kind.ordinal()).putInt(f.variant).putInt(e.motionTick)
                    .putFloat((float) f.x).putFloat((float) f.y).putFloat((float) (f.vx * scale)).putFloat((float) (f.vy * scale))
                    .putInt(f.until);
            if (!snapshot) f.dirty = false;
        }
        out.putInt(snapshot ? 0 : removed.size());
        if (!snapshot) for (int id : removed) out.putInt(id);
        out.putInt(snapshot ? 0 : effects.size());
        if (!snapshot) {
            for (Effect event : effects) {
                out.putInt(event.kind.ordinal()).putInt(event.tick).putFloat((float) event.x).putFloat((float) event.y);
            }
            removed.clear();
            effects.clear();
            encodedScale = scale;
        }
    }
}
