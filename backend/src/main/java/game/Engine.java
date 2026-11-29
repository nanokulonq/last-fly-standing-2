package game;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;

/** All mutable room state is owned by the simulation thread. */
public final class Engine {
    public static final double DT = 1.0 / 60;
    public static final int CAP = 10_000;
    public enum State { LOBBY, PLAYING, VICTORY, DEFEAT }
    public static final class Player {
        public final int id; public final String name;
        public double x, y, angle, hp, dx, dy, aimX = 960, aimY = 540, cooldown;
        public boolean fire; public long inputAt; public int sequence;
        public Player(int id, String name) { this.id = id; this.name = name; }
    }
    public static final class Bullet {
        int id, team, born; double x, y, vx, vy, damage, age;
    }
    public final LinkedHashMap<Integer, Player> players = new LinkedHashMap<>();
    public final ArrayList<Bullet> bullets = new ArrayList<>(CAP);
    private final ArrayDeque<Bullet> pool = new ArrayDeque<>(CAP);
    private final ArrayList<Bullet> spawned = new ArrayList<>();
    private final ArrayList<Integer> removed = new ArrayList<>();
    private final ArrayList<Bullet> retired = new ArrayList<>();
    private final Random random;
    public Settings settings = Settings.defaults();
    public State state = State.LOBBY;
    public int host, epoch, tick, target, nextBullet;
    public double bossX, bossY, bossAngle, bossHp, elapsed, switchAt, bossCooldown, tickMs;
    public int playerBullets, bossBullets;
    int allocatedBullets;

    public Engine() { this(new Random()); }
    Engine(Random random) { this.random = random; }
    public Player join(int id, String name) {
        if (state != State.LOBBY) throw new IllegalArgumentException("This match has already started.");
        if (players.size() >= 8) throw new IllegalArgumentException("This room is full (8 players).");
        if (name == null || name.strip().length() < 2 || name.strip().length() > 20)
            throw new IllegalArgumentException("Use a nickname with 2–20 characters.");
        Player p = new Player(id, name.strip()); players.put(id, p);
        if (players.size() == 1) host = id;
        return p;
    }
    public void leave(int id) {
        players.remove(id);
        if (host == id) host = players.keySet().stream().findFirst().orElse(0);
        if (state == State.PLAYING && players.values().stream().noneMatch(p -> p.hp > 0)) finish(State.DEFEAT);
    }
    public void authorize(int id) { if (id != host) throw new IllegalArgumentException("Only the host can do that."); }
    public void configure(int id, Settings s) {
        authorize(id);
        if (state == State.PLAYING) throw new IllegalArgumentException("Settings are locked during a match.");
        settings = s;
    }
    public void lobby(int id) {
        authorize(id);
        if (state == State.PLAYING) throw new IllegalArgumentException("Wait until the match ends.");
        clearBullets(); state = State.LOBBY;
    }
    public void start(int id) {
        authorize(id);
        if (state == State.PLAYING) throw new IllegalArgumentException("The match is already running.");
        clearBullets(); epoch++; tick = 0; nextBullet = 0; elapsed = 0; switchAt = 0; target = 0;
        bossX = 960; bossY = 540; bossHp = settings.bossHp(); bossCooldown = 0; bossAngle = 0;
        int i = 0;
        for (Player p : players.values()) {
            double angle = Math.PI / 2 + 2 * Math.PI * i++ / players.size();
            p.x = 960 + Math.cos(angle) * 400; p.y = 540 + Math.sin(angle) * 400;
            p.hp = settings.playerHp(); p.cooldown = 0; p.dx = p.dy = 0; p.fire = false; p.sequence = 0;
        }
        state = State.PLAYING;
    }
    private void clearBullets() {
        pool.addAll(bullets); pool.addAll(retired); retired.clear(); bullets.clear(); spawned.clear(); removed.clear(); playerBullets = bossBullets = 0;
    }
    private void finish(State result) { state = result; clearBullets(); }
    public void input(int id, int inputEpoch, int seq, double dx, double dy, double ax, double ay, boolean fire) {
        Player p = players.get(id);
        if (p == null || state != State.PLAYING || inputEpoch != epoch || seq <= p.sequence) return;
        if (!Double.isFinite(dx + dy + ax + ay)) return;
        p.dx = clamp(dx, -1, 1); p.dy = clamp(dy, -1, 1); p.aimX = clamp(ax, 0, 1920); p.aimY = clamp(ay, 0, 1080);
        p.fire = fire; p.sequence = seq; p.inputAt = System.nanoTime();
    }
    public void step() {
        if (state != State.PLAYING) return;
        tick++; elapsed = tick * DT;
        long now = System.nanoTime();
        for (Player p : players.values()) {
            if (p.hp <= 0) continue;
            if (now - p.inputAt > 500_000_000L) { p.dx = p.dy = 0; p.fire = false; }
            double length = Math.max(1, Math.hypot(p.dx, p.dy));
            p.x = clamp(p.x + p.dx / length * settings.playerSpeed() * DT, 20, 1900);
            p.y = clamp(p.y + p.dy / length * settings.playerSpeed() * DT, 20, 1060);
            p.angle = Math.atan2(p.aimY - p.y, p.aimX - p.x);
            p.cooldown -= DT;
            if (p.fire) {
                while (p.cooldown <= 0) { spawn(0, p.x, p.y, p.angle, settings.playerBulletSpeed(), settings.playerDamage(), 25); p.cooldown += 1 / settings.playerRate(); }
            } else p.cooldown = Math.max(0, p.cooldown);
        }
        Player victim = players.get(target);
        if (victim == null || victim.hp <= 0 || elapsed >= switchAt) {
            List<Player> living = players.values().stream().filter(p -> p.hp > 0 && p.id != target).toList();
            if (living.isEmpty()) living = players.values().stream().filter(p -> p.hp > 0).toList();
            if (living.isEmpty()) { finish(State.DEFEAT); return; }
            victim = living.get(random.nextInt(living.size())); target = victim.id; switchAt = elapsed + settings.switchInterval();
        }
        bossAngle = Math.atan2(victim.y - bossY, victim.x - bossX);
        double move = Math.min(settings.bossSpeed() * DT, Math.max(0, Math.hypot(victim.x - bossX, victim.y - bossY) - 85));
        bossX = clamp(bossX + Math.cos(bossAngle) * move, 60, 1860);
        bossY = clamp(bossY + Math.sin(bossAngle) * move, 60, 1020);
        bossCooldown -= DT;
        while (bossCooldown <= 0) { spawn(1, bossX, bossY, bossAngle, settings.bossBulletSpeed(), settings.bossDamage(), 65); bossCooldown += 1 / settings.bossRate(); }
        for (int i = bullets.size() - 1; i >= 0; i--) {
            Bullet b = bullets.get(i); double nx = b.x + b.vx * DT, ny = b.y + b.vy * DT; boolean hit = false;
            if (b.team == 0) {
                if (intersects(b.x, b.y, nx, ny, bossX, bossY, 59)) { bossHp = Math.max(0, bossHp - b.damage); hit = true; }
            } else {
                for (Player p : players.values()) if (p.hp > 0 && intersects(b.x, b.y, nx, ny, p.x, p.y, 23)) {
                    p.hp = Math.max(0, p.hp - b.damage); hit = true; break;
                }
            }
            b.x = nx; b.y = ny; b.age += DT;
            if (hit || nx < 0 || nx > 1920 || ny < 0 || ny > 1080 || b.age >= 12) {
                removed.add(b.id); int last = bullets.size() - 1; bullets.set(i, bullets.get(last)); bullets.remove(last);
                retired.add(b);
                // Recycle only after a frame is encoded: spawned holds these objects until then.
            }
        }
        if (bossHp <= 0) finish(State.VICTORY);
        else if (players.values().stream().noneMatch(p -> p.hp > 0)) finish(State.DEFEAT);
    }
    void spawn(int team, double x, double y, double angle, double speed, double damage, double offset) {
        if (bullets.size() >= CAP) return;
        Bullet b = pool.pollFirst(); if (b == null) { b = new Bullet(); allocatedBullets++; }
        b.id = ++nextBullet; b.team = team; b.born = tick; b.vx = Math.cos(angle) * speed; b.vy = Math.sin(angle) * speed;
        b.x = x + Math.cos(angle) * offset; b.y = y + Math.sin(angle) * offset; b.damage = damage; b.age = 0;
        bullets.add(b); spawned.add(b);
    }
    /** Binary delta: actors + new projectiles + removed IDs; no repeated projectile snapshots. */
    public byte[] frame() {
        ByteBuffer b = ByteBuffer.allocate(80 + players.size() * 24 + spawned.size() * 25 + removed.size() * 4).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(epoch).putInt(tick).putInt(state.ordinal()).putFloat((float) elapsed);
        b.putFloat((float) bossX).putFloat((float) bossY).putFloat((float) bossAngle).putFloat((float) bossHp).putFloat((float) tickMs);
        playerBullets = 0; bossBullets = 0;
        for (Bullet shot : bullets) { if (shot.team == 0) playerBullets++; else bossBullets++; }
        b.putInt(playerBullets).putInt(bossBullets).putInt(players.size());
        for (Player p : players.values()) b.putInt(p.id).putFloat((float)p.x).putFloat((float)p.y).putFloat((float)p.angle).putFloat((float)p.hp).putInt(p.sequence);
        b.putInt(spawned.size());
        for (Bullet shot : spawned) b.putInt(shot.id).put((byte)shot.team).putFloat((float)shot.x).putFloat((float)shot.y).putFloat((float)shot.vx).putFloat((float)shot.vy).putInt(tick);
        b.putInt(removed.size()); for (int id : removed) b.putInt(id);
        spawned.clear(); removed.clear(); pool.addAll(retired); retired.clear();
        return Arrays.copyOf(b.array(), b.position());
    }
    public static boolean intersects(double x, double y, double nx, double ny, double cx, double cy, double r) {
        double dx = nx - x, dy = ny - y, len = dx * dx + dy * dy;
        double t = len == 0 ? 0 : clamp(((cx - x) * dx + (cy - y) * dy) / len, 0, 1);
        double ox = x + t * dx - cx, oy = y + t * dy - cy; return ox * ox + oy * oy <= r * r;
    }
    public static double clamp(double value, double min, double max) { return Math.max(min, Math.min(max, value)); }
}
