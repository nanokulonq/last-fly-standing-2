package game;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Random;

import static game.KirillSettings.ticks;

/** Bounded hazard simulation with sparse flight corrections and one-shot effects. */
final class KirillHazards implements ArenaHazards.Source {
    enum Kind { QUESTION, MUMBLE, KEYBOARD, COCONUT, CRACKING, OBSTACLE, ANDREY_ITEM, DIMA_ITEM }
    /** Course labels cycle in declaration order after BAN, MOCK and MOTIVATION. */
    enum EffectKind { BAN, MOCK, MOTIVATION, PREPARATION, LEARNING, PET_PROJECTS, REVIEW }

    static final int CAP = 128;
    private static final int STEER_INTERVAL = 12;
    private static final double QUESTION_SPEED = 365, QUESTION_MARGIN = 165;
    /** Phrases mumbled for every question Kirill absorbs. */
    static final int MUMBLE_COUNT = 5;
    /** Immortal course objects: SkillBox, Java Roadmap, Yandex Practicum, ChatGPT and Claude. */
    static final int OBSTACLE_VARIANTS = 5;
    static final double OBSTACLE_SPEED = 110;
    private static final double OBSTACLE_LABEL_COOLDOWN = 1;
    private static final double MUMBLE_SPEED = 420, MUMBLE_JITTER = .35, MUMBLE_OFFSET = 40;
    private static final double KEYBOARD_SPEED = 880, COCONUT_SPEED = 520;
    /** Andrey's items: PR icon, graduation cap, resume, question marks, red diploma and red pipeline. */
    static final int ANDREY_ITEMS = 6;
    /** Dima's items: two collectible figurines and a vodka bottle. */
    static final int DIMA_ITEMS = 3;
    static final double ANDREY_ITEM_SPEED = 640, DIMA_ITEM_SPEED = 520, ITEM_HIT_RADIUS = 30, ITEM_OFFSET = 52;
    private static final double MOTIVATION_HEAL = .08;

    static final class Flight {
        int id, variant, until, hits;
        final int[] hitIds = new int[Engine.MAX_PLAYERS];
        double x, y, vx, vy, oldX, oldY, stopY;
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
    private int nextId, nextQuestion, nextCoconut, nextLabel;
    private boolean obstaclesSpawned;
    private double encodedScale = 1;

    @Override public int size() { return flights.size(); }
    @Override public void endEncounter(Engine e) { clear(); }

    void reset() {
        clear();
        removed.clear();
        nextId = 0;
        nextQuestion = nextCoconut = 1;
        nextLabel = 0;
        obstaclesSpawned = false;
        encodedScale = 1;
    }

    void clear() {
        for (int i = flights.size() - 1; i >= 0; i--) destroy(null, i, ArenaHazards.RemovalCause.ENCOUNTER_END);
        effects.clear();
    }

    /** The transformation clears combat flight while the immortal course objects remain. */
    void clearCombat() {
        for (int i = flights.size() - 1; i >= 0; i--) if (flights.get(i).kind != Kind.OBSTACLE) remove(i);
        effects.clear();
    }

    void beginFinal(int now) { nextQuestion = nextCoconut = now + 1; }
    void beginDuo(int now) { nextQuestion = now + 1; }

    void throwAndreyItem(Engine e, double angle, int variant) {
        throwItem(e, Kind.ANDREY_ITEM, e.body().x, e.body().y, angle, variant, ANDREY_ITEM_SPEED);
    }

    void throwDimaItem(Engine e, double x, double y, double angle, int variant) {
        throwItem(e, Kind.DIMA_ITEM, x, y, angle, variant, DIMA_ITEM_SPEED);
    }

    private void throwItem(Engine e, Kind kind, double x, double y, double angle, int variant, double speed) {
        double dx = Math.cos(angle), dy = Math.sin(angle);
        Flight f = spawn(e, kind, x + dx * ITEM_OFFSET, y + dy * ITEM_OFFSET);
        if (f == null) return;
        f.variant = variant;
        f.vx = dx * speed;
        f.vy = dy * speed;
    }

    private Flight spawn(Engine e, Kind kind, double x, double y) {
        if (size() >= CAP || e.projectileCount() >= Engine.CAP) return null;
        Flight f = pool.pollFirst();
        if (f == null) f = new Flight();
        f.id = ++nextId;
        f.kind = kind;
        f.variant = f.until = f.hits = 0;
        f.x = f.oldX = x;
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

    private void spawnQuestion(Engine e, Kirill boss) {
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
        double[] target = questionTarget(e, boss);
        aim(f, target[0], target[1], QUESTION_SPEED);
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

    private void spawnObstacles(Engine e, KirillSettings settings) {
        obstaclesSpawned = true;
        double r = settings.obstacleRadius();
        int[] variants = new int[OBSTACLE_VARIANTS];
        for (int i = 0; i < variants.length; i++) variants[i] = i;
        for (int i = variants.length - 1; i > 0; i--) {
            int j = random.nextInt(i + 1), swap = variants[i];
            variants[i] = variants[j];
            variants[j] = swap;
        }
        for (int n = 0; n < settings.obstacleCount(); n++) {
            double x = 0, y = 0;
            for (int attempt = 0; attempt < 40; attempt++) {
                x = random.nextDouble(r, Math.max(r + 1, ArenaBounds.WIDTH - r));
                y = random.nextDouble(r, Math.max(r + 1, ArenaBounds.HEIGHT - r));
                if (obstacleSpawnClear(e, settings, x, y, r)) break;
            }
            Flight f = spawn(e, Kind.OBSTACLE, x, y);
            if (f == null) return;
            f.variant = variants[n];
            double angle = random.nextDouble(-Math.PI, Math.PI);
            f.vx = Math.cos(angle) * OBSTACLE_SPEED;
            f.vy = Math.sin(angle) * OBSTACLE_SPEED;
        }
    }

    private boolean obstacleSpawnClear(Engine e, KirillSettings settings, double x, double y, double r) {
        double rx = settings.bodyRadiusX() + r + 60, ry = settings.bodyRadiusY() + r + 60;
        if (Math.hypot((x - e.body().x) / rx, (y - e.body().y) / ry) < 1) return false;
        for (Flight f : flights) if (f.kind == Kind.OBSTACLE && Math.hypot(f.x - x, f.y - y) < 2 * r + 20) return false;
        for (Engine.Player p : e.players.values()) if (p.alive() && Math.hypot(p.x - x, p.y - y) < r + Engine.PLAYER_RADIUS + 40) return false;
        return true;
    }

    void step(Engine e, Kirill boss, double oldBossX, double oldBossY) {
        KirillSettings settings = e.settings.kirill();
        if (!obstaclesSpawned) spawnObstacles(e, settings);
        if (e.motionTick >= nextQuestion) {
            spawnQuestion(e, boss);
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
                case OBSTACLE -> drift(e, boss, f, dt, settings);
                case ANDREY_ITEM, DIMA_ITEM -> { if (thrown(e, boss, f, dt)) remove(i); }
            }
        }
        bounceObstacles(settings.obstacleRadius());
    }

    /** Course objects drift at constant speed, bounce off the arena edges and Kirill's body. */
    private void drift(Engine e, Kirill boss, Flight f, double dt, KirillSettings settings) {
        double r = settings.obstacleRadius();
        f.oldX = f.x;
        f.oldY = f.y;
        f.x += f.vx * dt;
        f.y += f.vy * dt;
        double rx = settings.bodyRadiusX() + r, ry = settings.bodyRadiusY() + r;
        if (boss.phase == Kirill.Phase.FINALE) {
            if (boss.duo.andreyAlive(e)) bounceOffBody(f, e.body().x, e.body().y, rx, ry);
            if (boss.duo.dimaAlive()) bounceOffBody(f, boss.duo.dimaX, boss.duo.dimaY, rx, ry);
            if (boss.car.alive()) bounceOffBody(f, boss.car.x, boss.car.y, settings.yaroslavRadiusX() + r, settings.yaroslavRadiusY() + r);
        } else if (bounceOffBody(f, e.body().x, e.body().y, rx, ry)) {
            if (e.targets.canAct(e.targets.primary()) && e.motionTick >= f.until) {
                f.until = e.motionTick + ticks(OBSTACLE_LABEL_COOLDOWN);
                boss.boostUntil = e.motionTick + ticks(settings.boostDuration());
                effect(EffectKind.values()[EffectKind.PREPARATION.ordinal() + nextLabel], e.motionTick, f.x, f.y - r);
                nextLabel = (nextLabel + 1) % 4;
            }
        }
        bounceOffWalls(f, r);
    }

    private static void bounceOffWalls(Flight f, double r) {
        if (f.x < r || f.x > ArenaBounds.WIDTH - r) {
            f.x = Engine.clamp(f.x, r, ArenaBounds.WIDTH - r);
            f.vx = f.x <= r ? Math.abs(f.vx) : -Math.abs(f.vx);
            f.dirty = true;
        }
        if (f.y < r || f.y > ArenaBounds.HEIGHT - r) {
            f.y = Engine.clamp(f.y, r, ArenaBounds.HEIGHT - r);
            f.vy = f.y <= r ? Math.abs(f.vy) : -Math.abs(f.vy);
            f.dirty = true;
        }
    }

    /** Pushes a course object out of a boss ellipse and reflects its velocity; true on contact. */
    private static boolean bounceOffBody(Flight f, double bx, double by, double rx, double ry) {
        double u = (f.x - bx) / rx, v = (f.y - by) / ry, distance = Math.hypot(u, v);
        if (distance >= 1) return false;
        if (distance == 0) { u = 1; distance = 1; }
        f.x = bx + u / distance * rx;
        f.y = by + v / distance * ry;
        double nx = u / rx, ny = v / ry, length = Math.hypot(nx, ny);
        nx /= length;
        ny /= length;
        double into = f.vx * nx + f.vy * ny;
        if (into < 0) {
            f.vx -= 2 * into * nx;
            f.vy -= 2 * into * ny;
        }
        f.dirty = true;
        return true;
    }

    /** Equal-mass collisions between course objects, preserving their drift speed. */
    private void bounceObstacles(double r) {
        for (int i = 0; i < flights.size(); i++) {
            Flight a = flights.get(i);
            if (a.kind != Kind.OBSTACLE) continue;
            for (int j = i + 1; j < flights.size(); j++) {
                Flight b = flights.get(j);
                if (b.kind != Kind.OBSTACLE) continue;
                double dx = b.x - a.x, dy = b.y - a.y, distance = Math.hypot(dx, dy);
                if (distance >= 2 * r) continue;
                if (distance == 0) { dx = 1; distance = 1; }
                double nx = dx / distance, ny = dy / distance, overlap = (2 * r - distance) / 2;
                a.x -= nx * overlap;
                a.y -= ny * overlap;
                b.x += nx * overlap;
                b.y += ny * overlap;
                double closing = (a.vx - b.vx) * nx + (a.vy - b.vy) * ny;
                if (closing > 0) {
                    a.vx -= closing * nx;
                    a.vy -= closing * ny;
                    b.vx += closing * nx;
                    b.vy += closing * ny;
                    normalize(a);
                    normalize(b);
                }
                // Pair separation can push a circle through a wall after its drift step.
                bounceOffWalls(a, r);
                bounceOffWalls(b, r);
                a.dirty = b.dirty = true;
            }
        }
    }

    private static void normalize(Flight f) {
        double speed = Math.hypot(f.vx, f.vy);
        if (speed < 1e-9) { f.vx = OBSTACLE_SPEED; f.vy = 0; return; }
        f.vx *= OBSTACLE_SPEED / speed;
        f.vy *= OBSTACLE_SPEED / speed;
    }

    /** Pushes living flies out of every course object, sweeping each object's motion like Kirill's body. */
    void separatePlayers(Engine e) {
        double r = e.settings.kirill().obstacleRadius() + Engine.PLAYER_RADIUS;
        for (Flight f : flights) if (f.kind == Kind.OBSTACLE) {
            for (Engine.Player p : e.players.values()) if (p.alive()) Kirill.separate(p, f.oldX, f.oldY, f.x, f.y, r, r);
        }
    }

    void separateTeleport(Engine e, Engine.Player p) {
        double r = e.settings.kirill().obstacleRadius() + Engine.PLAYER_RADIUS;
        for (Flight f : flights) if (f.kind == Kind.OBSTACLE) Kirill.separate(p, f.x, f.y, f.x, f.y, r, r);
    }

    /** First sweep entry into a course object; objects absorb player shots without taking damage. */
    double obstacleEntry(Engine e, double x, double y, double nx, double ny, double first, double padding) {
        double radius = e.settings.kirill().obstacleRadius() + padding;
        for (Flight f : flights) if (f.kind == Kind.OBSTACLE) {
            double t = circleEntry(x, y, nx, ny, f.oldX, f.oldY, f.x, f.y, radius);
            if (t < first) first = t;
        }
        return first;
    }

    /** Questions home on the first surviving boss in cast order. */
    private static double[] questionTarget(Engine e, Kirill boss) {
        if (boss.phase == Kirill.Phase.FINALE && !boss.duo.andreyAlive(e)) {
            if (boss.duo.dimaAlive()) return new double[] { boss.duo.dimaX, boss.duo.dimaY };
            if (boss.car.alive()) return new double[] { boss.car.x, boss.car.y };
        }
        return new double[] { e.body().x, e.body().y };
    }

    private boolean question(Engine e, Kirill boss, Flight f, double oldX, double oldY, double dt, KirillSettings settings) {
        if (e.motionTick >= f.until) return true;
        if (boss.phase == Kirill.Phase.FINALE) return finaleQuestion(e, boss, f, oldX, oldY, dt, settings);
        double nx = f.x + f.vx * dt, ny = f.y + f.vy * dt;
        double hit = e.targets.canAct(e.targets.primary())
                ? Kirill.entry(settings, f.x, f.y, nx, ny, oldX, oldY, e.body().x, e.body().y, settings.questionBossPadding())
                : Double.POSITIVE_INFINITY;
        damageQuestion(e, f, nx, ny, settings.questionHitRadius(), hit, false);
        if (Double.isFinite(hit) && e.targets.canAct(e.targets.primary())) {
            boss.embarrassedUntil = e.motionTick + ticks(settings.embarrassmentDuration());
            mumble(e);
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

    /** The remaining bosses consume questions without answering them. */
    private boolean finaleQuestion(Engine e, Kirill boss, Flight f, double oldX, double oldY, double dt, KirillSettings settings) {
        double nx = f.x + f.vx * dt, ny = f.y + f.vy * dt;
        KirillDuo duo = boss.duo;
        double hit = Double.POSITIVE_INFINITY;
        if (duo.andreyAlive(e) && e.targets.canAct(e.targets.primary()))
            hit = Kirill.entry(settings, f.x, f.y, nx, ny, oldX, oldY, e.body().x, e.body().y, settings.questionBossPadding());
        if (duo.dimaAlive() && e.targets.canAct(e.targets.get(Engine.HitBoss.DIMA)))
            hit = Math.min(hit, Kirill.entry(settings, f.x, f.y, nx, ny, duo.dimaOldX, duo.dimaOldY, duo.dimaX, duo.dimaY, settings.questionBossPadding()));
        if (boss.car.alive() && e.targets.canAct(e.targets.get(Engine.HitBoss.YAROSLAV)))
            hit = Math.min(hit, boss.car.entry(settings, f.x, f.y, nx, ny, settings.questionBossPadding()));
        damageQuestion(e, f, nx, ny, settings.questionHitRadius(), hit, true);
        if (Double.isFinite(hit)) return true;
        f.x = nx;
        f.y = ny;
        if ((e.motionTick + f.id) % STEER_INTERVAL == 0) {
            double[] target = questionTarget(e, boss);
            double angle = Math.atan2(target[1] - ny, target[0] - nx) - Math.atan2(f.vy, f.vx);
            if (Math.cos(angle) < .9998) aim(f, target[0], target[1], QUESTION_SPEED);
        }
        return false;
    }

    /** Thrown items stop at the first vulnerable fly; Dima's hits heal him and a kill heals both bosses. */
    private static boolean thrown(Engine e, Kirill boss, Flight f, double dt) {
        boolean dima = f.kind == Kind.DIMA_ITEM;
        double nx = f.x + f.vx * dt, ny = f.y + f.vy * dt;
        Engine.Player hit = firstPlayer(e, f, nx, ny, ITEM_HIT_RADIUS, Double.POSITIVE_INFINITY);
        if (hit != null) {
            boolean alive = hit.alive();
            if (Classes.hurt(e, hit, dima ? e.combat().dimaItem() : e.combat().andreyItem(), hit.x - f.vx, hit.y - f.vy) && dima && hit.id > 0)
                boss.duo.dimaHit(e, alive && !hit.alive());
            return true;
        }
        f.x = nx;
        f.y = ny;
        return nx < -QUESTION_MARGIN || nx > ArenaBounds.WIDTH + QUESTION_MARGIN || ny < -QUESTION_MARGIN || ny > ArenaBounds.HEIGHT + QUESTION_MARGIN;
    }

    /** Fans mumbled phrases from Kirill, each aimed with jitter at a random living fly, or all at an active decoy. */
    private void mumble(Engine e) {
        int alive = 0;
        for (Engine.Player p : e.players.values()) if (p.alive()) alive++;
        double bx = e.body().x, by = e.body().y;
        Engine.Player decoy = Kirill.decoy(e);
        for (int n = 0; n < MUMBLE_COUNT; n++) {
            double angle = random.nextDouble(-Math.PI, Math.PI);
            if (decoy != null) angle = Math.atan2(decoy.y - by, decoy.x - bx) + random.nextDouble(-MUMBLE_JITTER, MUMBLE_JITTER);
            else if (alive > 0) {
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
        } else {
            Engine.Player decoy = null;
            double entry = Double.POSITIVE_INFINITY;
            if (e.damageTargets.size() > e.players.size()) for (Engine.Player p : e.damageTargets) if (p.id < 0 && e.vulnerable(p)) {
                double t = circleEntry(f.x, f.y, nx, ny, p.x, p.y, p.x, p.y, radius);
                if (t < entry) { entry = t; decoy = p; }
            }
            damageQuestion(e, f, nx, ny, radius, entry, decoy != null);
            if (decoy != null) {
                Classes.hurt(e, decoy, e.combat().question());
                return true;
            }
        }
        f.x = nx;
        f.y = ny;
        return nx < -QUESTION_MARGIN || nx > ArenaBounds.WIDTH + QUESTION_MARGIN || ny < -QUESTION_MARGIN || ny > ArenaBounds.HEIGHT + QUESTION_MARGIN;
    }

    /** Damages flies swept before the boss entry; {@code gated} entries were already filtered by the boss stun gate. */
    private static void damageQuestion(Engine e, Flight f, double nx, double ny, double radius, double bossEntry, boolean gated) {
        CombatTarget target = e.targets.primary();
        for (Engine.Player p : e.players.values()) {
            if (!e.vulnerable(p)) continue;
            boolean already = false;
            for (int h = 0; h < f.hits; h++) if (f.hitIds[h] == p.id) { already = true; break; }
            if (already) continue;
            double t = circleEntry(f.x, f.y, nx, ny, p.beforeX, p.beforeY, p.x, p.y, radius);
            if (t < (gated || e.targets.canAct(target) ? bossEntry : Double.POSITIVE_INFINITY)) {
                Classes.hurt(e, p, e.combat().question(), p.x - f.vx, p.y - f.vy);
                f.hitIds[f.hits++] = p.id;
            }
        }
    }

    private static boolean hitPlayer(Engine e, Flight f, double nx, double ny, double radius, double damage, double first) {
        Engine.Player hit = firstPlayer(e, f, nx, ny, radius, first);
        if (hit == null) return false;
        Classes.hurt(e, hit, damage, hit.x - f.vx, hit.y - f.vy);
        return true;
    }

    private static Engine.Player firstPlayer(Engine e, Flight f, double nx, double ny, double radius, double first) {
        Engine.Player hit = null;
        for (Engine.Player p : e.damageTargets) {
            if (!e.vulnerable(p)) continue;
            double t = circleEntry(f.x, f.y, nx, ny, p.beforeX, p.beforeY, p.x, p.y, radius);
            if (t < first) { first = t; hit = p; }
        }
        return hit;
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
            if (f.kind == Kind.OBSTACLE) continue;
            boolean eligible = cause == ArenaHazards.RemovalCause.DISCHARGE || f.kind == Kind.MUMBLE || f.kind == Kind.KEYBOARD
                    || f.kind == Kind.ANDREY_ITEM || f.kind == Kind.DIMA_ITEM;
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
