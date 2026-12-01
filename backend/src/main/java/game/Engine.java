package game;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;

/** All mutable room state is owned by the simulation thread. */
public final class Engine {
    public static final double DT = 1.0 / 60;
    public static final int CAP = 10_000;
    public static final int DASH_TICKS = 30, INVULNERABLE_TICKS = 60, ACTOR_BYTES = 60;
    static final double PLAYER_RADIUS = 20;
    static final int DISPLACE_TICKS = 15;
    static final int KICK_FRAME_BYTES = 8;
    static final double KICK_RADIUS = 90, KICK_COOLDOWN = 1;
    public enum State { LOBBY, PLAYING, VICTORY, DEFEAT }
    enum Phase { OPENING, TURNSTILES, ABSORPTION, REVIVAL, FINAL }
    public enum TonguePhase { IDLE, WARNING, EXTENDING, CHASING, RETRACTING }
    public static final double WARNING = .6, LOCK_AT = .42, CHASE = .65, RETRACT = .25;
    public static final double MOUTH_X = 1.2, MOUTH_Y = -26.4, TONGUE_RADIUS = 9;
    public static final class Player {
        public final int id; public final String name;
        public double x, y, angle, hp, dx, dy, aimX = 960, aimY = 540, cooldown;
        public boolean fire; public long inputAt; public int sequence, tongueHitTick = -100;
        boolean inRound;
        int nextLaserHitTick;
        double beforeX, beforeY;
        public double stamina, dashX, dashY;
        public int dashUntil, invulnerableUntil;
        int stunnedUntil, pullUntil, nextKirillContactTick;
        double pullX, pullY;
        public int forcedUntil;
        public double forcedVx, forcedVy;
        boolean dashHeld, dashRequested;
        FlyClass kit = new Ace();
        final Pickups.Buff buff;
        public Player(int id, String name) { this(id,name,true); }
        Player(int id, String name, boolean combatant) { this.id = id; this.name = name; this.buff = combatant ? new Pickups.Buff() : null; }
        boolean alive() { return inRound && hp > 0; }
        boolean stunned(int now) { return now < stunnedUntil; }
        boolean pulled(int now) { return now < pullUntil; }
    }
    public static final class Bullet {
        int id, team, born, owner; double x, y, vx, vy, damage, age, travelled, edgeDistance;
        Projectiles.Definition definition = Projectiles.ACE;
        boolean acceleration;
    }
    enum HitBoss { TIMUR, BRUNO, KIRILL }
    record Impact(int id, double x, double y, double angle, double damage, int tick, HitBoss boss, int kind) { }
    private final ArrayList<Impact> impacts = new ArrayList<>();
    static final int PLAYER_HIT_HEADER_BYTES = 8, PLAYER_HIT_LIMIT = 256;
    record PlayerHit(int player, double x, double y, double angle, double damage, int tick) { }
    private final ArrayList<PlayerHit> playerHits = new ArrayList<>();
    void playerHit(Player p, double damage, double sourceX, double sourceY) {
        if (playerHits.size() >= PLAYER_HIT_LIMIT) return;
        double dx = p.x - sourceX, dy = p.y - sourceY;
        double angle = Math.hypot(dx, dy) > 1e-9 ? Math.atan2(dy, dx) : p.angle + Math.PI;
        playerHits.add(new PlayerHit(p.id, p.x - Math.cos(angle) * 20, p.y - Math.sin(angle) * 20, angle, damage, tick));
    }
    public final LinkedHashMap<Integer, Player> players = new LinkedHashMap<>();
    public final ArrayList<Bullet> bullets = new ArrayList<>(CAP);
    final ArrowRain rain = new ArrowRain();
    final Turnstiles turnstiles = new Turnstiles();
    final Bruno bruno = new Bruno();
    final Kirill kirill = new Kirill();
    final ArenaHazards hazards;
    final Classes classes;
    final CombatTargets targets = new CombatTargets(this);
    final Pickups pickups = new Pickups();
    final MatchStatistics statistics = new MatchStatistics();
    private final ArrayDeque<Bullet> pool = new ArrayDeque<>(CAP);
    private final ArrayList<Bullet> spawned = new ArrayList<>();
    private final ArrayList<Integer> removed = new ArrayList<>();
    private final ArrayList<Bullet> retired = new ArrayList<>();
    public Settings settings = Settings.defaults();
    public State state = State.LOBBY;
    BossEncounter encounter = Encounters.TIMUR;
    private final Waves waves;
    public int wave;
    boolean waveCleared;
    private long completedTicks;
    private Settings combatSettings;
    private int combatWave = -1;
    private WaveCombat combat;
    WaveCombat combat() {
        if (combatSettings != settings || combatWave != wave) {
            combat = WaveCombat.from(settings, wave); combatSettings = settings; combatWave = wave;
        }
        return combat;
    }
    double bossMaxHp() { return encounter.maxHp(this); }
    double brunoMaxHp() { return combat().brunoHp(); }

    public Engine() { this(Encounters.ALL, new Random()); }
    Engine(List<BossEncounter> encounters) { this(encounters, new Random()); }
    Engine(List<BossEncounter> encounters, Random random, ArenaHazards.Source... additionalHazards) {
        this(encounters, random, new Classes(), additionalHazards);
    }
    Engine(List<BossEncounter> encounters, Random random, Classes classes, ArenaHazards.Source... additionalHazards) {
        this.classes = classes;
        waves = new Waves(encounters, random);
        var sources = new ArrayList<ArenaHazards.Source>(List.of(rain, turnstiles, kirill.hazards, new ArenaHazards.Source() {
            @Override public int size() { return bullets.size(); }
            @Override public void affectArea(Engine e, double x, double y, double radius, ArenaHazards.RemovalCause cause) {
                if (cause == ArenaHazards.RemovalCause.DISCHARGE || cause == ArenaHazards.RemovalCause.DECOY)
                    clearEnemyProjectiles(x, y, radius);
            }
            @Override public void endEncounter(Engine e) { clearBullets(); }
        }));
        sources.addAll(List.of(additionalHazards));
        hazards = new ArenaHazards(sources);
    }
    Phase phase = Phase.OPENING;
    int phaseStarted;
    public int host, epoch, tick, target, nextBullet;
    int motionTick;
    private double encodedBulletScale = 1;
    public double bossX, bossY, bossAngle, bossHp, elapsed, bossCooldown, tickMs;
    public TonguePhase tonguePhase = TonguePhase.IDLE;
    public int tongueStarted, attackId;
    public double strikeX, strikeY, tipX, tipY;
    private double retractX, retractY;
    private boolean strikeLocked;
    private final Set<Integer> tongueHits = new HashSet<>();
    double kickCooldown;
    boolean kickLeft;
    int allocatedBullets;

    public Player join(int id, String name) {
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
        if (state == State.PLAYING && players.values().stream().noneMatch(Player::alive)) finish(State.DEFEAT);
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
        statistics.clear();
        hazards.endEncounter(this);
        for (Player p : players.values()) p.inRound = false;
        clearBullets(); impacts.clear(); playerHits.clear(); classes.volt.clearEvents(); rain.reset(settings); resetTongue(); bruno.reset(settings); classes.reset(this); pickups.reset(this); state = State.LOBBY;
        resetEncounter(); waveCleared = false;
    }
    public void start(int id) {
        authorize(id);
        if (state == State.PLAYING) throw new IllegalArgumentException("The match is already running.");
        waves.reset(); wave = 0; completedTicks = 0; elapsed = 0;
        statistics.start(players.values());
        for (Player p : players.values()) p.inRound = true;
        beginWave();
    }
    private void beginWave() {
        boolean continuing = wave > 0;
        hazards.endEncounter(this);
        encounter.clear(this);
        encounter = waves.next(); wave++; waveCleared = false;
        clearBullets(); impacts.clear(); playerHits.clear(); classes.volt.clearEvents(); epoch++; tick = motionTick = 0; nextBullet = 0; target = 0;
        encodedBulletScale = 1;
        bossX = 960; bossY = 540; bossHp = bossMaxHp(); bossCooldown = settings.tongueCooldown(); bossAngle = 0;
        resetTongue(); rain.reset(settings); bruno.reset(settings); classes.reset(this); pickups.reset(this, continuing); attackId = 0;
        resetEncounter();
        int count = (int) players.values().stream().filter(p -> p.inRound).count(), i = 0;
        for (Player p : players.values()) {
            if (!p.inRound) continue;
            double angle = Math.PI / 2 + 2 * Math.PI * i++ / count;
            p.x = p.beforeX = 960 + Math.cos(angle) * 400; p.y = p.beforeY = 540 + Math.sin(angle) * 400;
            p.angle = Math.atan2(540 - p.y, 960 - p.x); p.aimX = 960; p.aimY = 540;
            p.hp = round(settings.playerHp()); p.cooldown = 0; p.dx = p.dy = 0; p.fire = false; p.sequence = 0; p.tongueHitTick = -100;
            p.stamina = settings.playerStamina(); p.dashUntil = p.invulnerableUntil = 0;
            p.dashX = p.dashY = 0; p.dashHeld = p.dashRequested = false; p.nextLaserHitTick = 0;
        }
        state = State.PLAYING;
    }
    private void clearBullets() {
        pool.addAll(bullets); pool.addAll(retired); retired.clear(); bullets.clear(); spawned.clear(); removed.clear();
    }
    private void resetEncounter() { phase = Phase.OPENING; phaseStarted = 0; kickCooldown = 0; turnstiles.reset(); resetKirill(); encounter.reset(this); targets.beginEncounter(); }
    private void resetKirill() {
        kirill.reset();
        for (Player p : players.values()) p.stunnedUntil = p.pullUntil = p.nextKirillContactTick = 0;
    }
    void finish(State result) {
        statistics.finish();
        hazards.endEncounter(this);
        waveCleared = false; encounter.clear(this);
        state = result; clearBullets(); rain.reset(settings); resetTongue(); turnstiles.reset(); classes.reset(this); pickups.reset(this); resetKirill();
    }
    boolean kirillRound() { return encounter == Encounters.KIRILL; }
    HitBoss primaryBoss() { return encounter.primaryBoss(); }
    boolean cinematic() { return encounter.cinematic(this); }
    boolean primaryVulnerable() { return encounter.vulnerable(this); }
    double tongueCooldown() { return phase == Phase.TURNSTILES ? .5 : settings.tongueCooldown(); }
    void enter(Phase next) { if (phase != next) targets.nextStage(); phase = next; phaseStarted = tick; }

    public void selectClass(int id, String kind) { classes.select(this, id, kind); }
    public void skill(int id, int inputEpoch, String slot, double x, double y) {
        Player p = players.get(id);
        if (p == null || !p.alive() || p.stunned(motionTick) || state != State.PLAYING || waveCleared || cinematic()
                || inputEpoch != epoch || !Double.isFinite(x + y)) return;
        classes.cast(this, p, slot, x, y);
    }
    public void input(int id, int inputEpoch, int seq, double dx, double dy, double ax, double ay, boolean fire) {
        input(id, inputEpoch, seq, dx, dy, ax, ay, fire, false);
    }
    public void input(int id, int inputEpoch, int seq, double dx, double dy, double ax, double ay, boolean fire, boolean dash) {
        Player p = players.get(id);
        if (p == null || !p.alive() || state != State.PLAYING || waveCleared || cinematic() || inputEpoch != epoch || seq <= p.sequence) return;
        if (!Double.isFinite(dx + dy + ax + ay)) return;
        p.dx = clamp(dx, -1, 1); p.dy = clamp(dy, -1, 1); p.aimX = clamp(ax, 0, 1920); p.aimY = clamp(ay, 0, 1080);
        p.fire = fire; p.sequence = seq; p.inputAt = System.nanoTime();
        if (dash && !p.dashHeld && !p.dashRequested && !p.stunned(motionTick) && !p.pulled(motionTick)
                && motionTick >= p.dashUntil && p.stamina >= Classes.dashCost(this, p)) {
            double mx = p.dx, my = p.dy, length = Math.hypot(mx, my);
            if (length == 0) { mx = p.aimX - p.x; my = p.aimY - p.y; length = Math.hypot(mx, my); }
            if (length == 0) { mx = Math.cos(p.angle); my = Math.sin(p.angle); length = 1; }
            p.dashX = mx / length; p.dashY = my / length; p.dashRequested = true;
        }
        p.dashHeld = dash;
    }
    boolean vulnerable(Player p) { return p.alive() && motionTick >= p.invulnerableUntil && motionTick >= p.buff.ghostUntil; }
    public void step() {
        if (state != State.PLAYING) return;
        if (waveCleared) {
            if (players.values().stream().noneMatch(Player::alive)) { finish(State.DEFEAT); return; }
            completedTicks += tick;
            beginWave();
            return;
        }
        tick++; elapsed = (completedTicks + tick) * DT;
        statistics.step(players.values());
        if (cinematic()) { encounter.advanceCutscene(this); return; }
        motionTick++;
        pickups.remember(this);
        classes.step(this);
        long now = System.nanoTime();
        for (Player p : players.values()) {
            if (!p.alive()) continue;
            p.beforeX = p.x; p.beforeY = p.y;
            if (now - p.inputAt > 500_000_000L) { p.dx = p.dy = 0; p.fire = false; p.dashRequested = false; }
            p.stamina = Math.min(settings.playerStamina(), p.stamina + settings.playerStaminaRegen() * Classes.regen(this, p) * (motionTick < p.buff.coffeeUntil ? 2 : 1) * DT);
            boolean stunned = p.stunned(motionTick), pulled = p.pulled(motionTick);
            if (p.dashRequested) {
                p.dashRequested = false;
                if (!stunned && !pulled && motionTick >= p.dashUntil && p.stamina >= Classes.dashCost(this, p)) {
                    p.stamina -= Classes.dashCost(this, p);
                    Classes.dash(this, p);
                    p.dashUntil = motionTick + DASH_TICKS;
                    p.invulnerableUntil = motionTick + INVULNERABLE_TICKS;
                    clearDisplacement(p);
                }
            }
            if (pulled) {
                int remaining = p.pullUntil - motionTick;
                p.x += (p.pullX - p.x) / remaining;
                p.y += (p.pullY - p.y) / remaining;
            } else if (motionTick < p.forcedUntil) {
                p.x = clamp(p.x + p.forcedVx * DT, PLAYER_RADIUS, 1920 - PLAYER_RADIUS);
                p.y = clamp(p.y + p.forcedVy * DT, PLAYER_RADIUS, 1080 - PLAYER_RADIUS);
            } else if (!stunned) {
                double length = Math.max(1, Math.hypot(p.dx, p.dy));
                boolean dashing = motionTick < p.dashUntil;
                double vx = dashing ? p.dashX * settings.playerDashSpeed() : p.dx / length * settings.playerSpeed() * Classes.speed(this, p);
                double vy = dashing ? p.dashY * settings.playerDashSpeed() : p.dy / length * settings.playerSpeed() * Classes.speed(this, p);
                p.x = clamp(p.x + vx * DT, PLAYER_RADIUS, 1920 - PLAYER_RADIUS);
                p.y = clamp(p.y + vy * DT, PLAYER_RADIUS, 1080 - PLAYER_RADIUS);
            }
            p.angle = Math.atan2(p.aimY - p.y, p.aimX - p.x);
            p.cooldown -= DT;
            if (p.fire && !stunned) {
                while (p.cooldown <= 0) { classes.shoot(this, p); p.cooldown += 1 / Classes.rate(this, p); }
            } else p.cooldown = Math.max(0, p.cooldown);
        }
        if (players.values().stream().noneMatch(Player::alive)) { finish(State.DEFEAT); return; }
        pickups.step(this);
        checkWaveClear();
        if (state != State.PLAYING || waveCleared || cinematic()) return;
        double oldBossX = bossX, oldBossY = bossY, oldBrunoX = bruno.x;
        encounter.step(this, oldBossX, oldBossY, oldBrunoX);
        classes.flushReactions(this);
        checkWaveClear();
        if (state != State.PLAYING || waveCleared || cinematic()) {
            if (state == State.PLAYING && players.values().stream().noneMatch(Player::alive)) finish(State.DEFEAT);
            return;
        }
        for (int i = bullets.size() - 1; i >= 0; i--) {
            Bullet b = bullets.get(i); double scale = b.team == 0 ? 1 : pickups.timeScale(this);
            double nx = b.x + b.vx * DT * scale, ny = b.y + b.vy * DT * scale; boolean hit = false;
            if (b.team == 0) hit = hitBoss(b, nx, ny, oldBossX, oldBossY, oldBrunoX);
            else for (Player p : players.values()) {
                if (vulnerable(p) && intersects(b.x, b.y, nx, ny, p.x, p.y, 23)) {
                    Classes.hurt(this, p, b.damage, p.x - b.vx, p.y - b.vy); hit = true; break;
                }
            }
            // These cutscenes discard all shots, including the triggering shot.
            if (cinematic() && bruno.phase != Bruno.Phase.INTRO) break;
            b.travelled += Math.hypot(nx-b.x,ny-b.y); b.x = nx; b.y = ny; b.age += DT * scale;
            if (hit || nx < 0 || nx > 1920 || ny < 0 || ny > 1080 || b.age >= 12) {
                removed.add(b.id); int last = bullets.size() - 1; bullets.set(i, bullets.get(last)); bullets.remove(last);
                retired.add(b);
                // Recycle only after a frame is encoded: spawned holds these objects until then.
            }
            if (cinematic()) break;
        }
        classes.flushReactions(this);
        checkWaveClear();
        if (state == State.PLAYING && players.values().stream().noneMatch(Player::alive)) finish(State.DEFEAT);
    }

    void checkWaveClear() {
        if (waveCleared || !encounter.defeated(this)) return;
        if (players.values().stream().noneMatch(Player::alive)) { finish(State.DEFEAT); return; }
        waveCleared = true;
        hazards.endEncounter(this);
        encounter.clear(this);
        clearBullets(); rain.reset(settings); resetTongue(); turnstiles.reset(); resetKirill();
    }

    private boolean hitBoss(Bullet shot, double nx, double ny, double oldBossX, double oldBossY, double oldBrunoX) {
        BossEncounter.Contact contact = encounter.contact(this, shot, nx, ny, oldBossX, oldBossY, oldBrunoX);
        if (contact.absorbed()) return true;
        double entry = contact.entry();
        HitBoss boss = contact.boss();
        if (!Double.isFinite(entry)) return false;

        double growth = shot.acceleration ? 1 + clamp((shot.travelled + Math.hypot(nx-shot.x,ny-shot.y)*entry)/shot.edgeDistance,0,1) : 1;
        double damage = damageBoss(boss, shot.damage * growth, shot.id, shot.x + (nx - shot.x) * entry,
                shot.y + (ny - shot.y) * entry, Math.atan2(shot.vy, shot.vx), shot.definition.styleId(), shot.owner);
        classes.hit(this, shot, targets.get(boss), damage);
        return true;
    }

    double damageBoss(HitBoss boss, double amount, int id, double x, double y, double angle, int kind) {
        return damageBoss(boss, amount, id, x, y, angle, kind, 0);
    }
    double damageBoss(HitBoss boss, double amount, int id, double x, double y, double angle, int kind, int owner) {
        double damage = encounter.damage(this, boss, amount);
        if (state == State.PLAYING) statistics.damage(owner, round(damage));
        impacts.add(new Impact(id, x, y, angle, round(damage), tick, boss, kind));
        return round(damage);
    }

    double damageBoss(CombatTarget target, double amount, int id, int style, int owner) {
        double x = target.x(), y = target.y();
        double damage = round(target.damage(amount));
        if (state == State.PLAYING) statistics.damage(owner, damage);
        impacts.add(new Impact(id, x, y, 0, damage, tick, target.presentation, style));
        return damage;
    }

    void beginCutscene(boolean clearHazards) {
        resetTongue();
        if (clearHazards) {
            for (Bullet shot : bullets) removed.add(shot.id);
            retired.addAll(bullets); bullets.clear(); spawned.clear();
            rain.clear();
        }
        for (Player p : players.values()) { p.dx = p.dy = 0; p.fire = false; p.dashRequested = p.dashHeld = false; }
    }

    void resetTongue() {
        tonguePhase = TonguePhase.IDLE; tongueStarted = tick; target = 0;
        tipX = strikeX = bossX + MOUTH_X; tipY = strikeY = bossY + MOUTH_Y;
        strikeLocked = false; tongueHits.clear();
        kickCooldown = 0; kickLeft = false;
        for (Player p : players.values()) clearDisplacement(p);
    }
    static void clearDisplacement(Player p) { p.forcedUntil = 0; p.forcedVx = p.forcedVy = 0; }
    private void displace(Player p, double dx, double dy) {
        p.forcedVx = dx / (DISPLACE_TICKS * DT); p.forcedVy = dy / (DISPLACE_TICKS * DT);
        p.forcedUntil = motionTick + DISPLACE_TICKS + 1;
    }
    void kick(double oldBossX, double oldBossY) {
        if (targets.stunned(targets.primary()) || kickCooldown > 1e-9 || settings.bossKickDistance() == 0) return;
        boolean kicked = false;
        double closest = Double.POSITIVE_INFINITY;
        int closestId = Integer.MAX_VALUE;
        for (Player p : players.values()) {
            if (targets.stunned(targets.primary())) break;
            if (!vulnerable(p) || motionTick < p.forcedUntil) continue;
            if (!intersects(p.beforeX - oldBossX, p.beforeY - oldBossY,
                    p.x - bossX, p.y - bossY, 0, 0, KICK_RADIUS)) continue;
            double dx = p.x - bossX, dy = p.y - bossY, distance = Math.hypot(dx, dy);
            if (distance < closest || distance == closest && p.id < closestId) {
                closest = distance; closestId = p.id; kickLeft = dx < 0;
            }
            if (distance < 1e-9) { dx = Math.cos(bossAngle); dy = Math.sin(bossAngle); distance = 1; }
            Classes.hurt(this, p, combat().kick());
            if (vulnerable(p)) displace(p, dx / distance * settings.bossKickDistance(), dy / distance * settings.bossKickDistance());
            kicked = true;
        }
        if (kicked) kickCooldown = KICK_COOLDOWN;
    }
    private Player nearestToMouth() {
        int decoy = pickups.decoyTarget(this, bossX + MOUTH_X, bossY + MOUTH_Y);
        if (decoy != 0) return pickups.target(this, decoy);
        Player nearest = null; double best = Double.POSITIVE_INFINITY;
        for (Player p : players.values()) if (p.alive()) {
            double d = Math.hypot(p.x - bossX - MOUTH_X, p.y - bossY - MOUTH_Y);
            if (d < best) { best = d; nearest = p; }
        }
        return nearest;
    }
    private void phase(TonguePhase next) { tonguePhase = next; tongueStarted = tick; }
    private void retract() {
        retractX = tipX; retractY = tipY; phase(TonguePhase.RETRACTING);
    }
    void stepTimur() {
        double mouthX = bossX + MOUTH_X, mouthY = bossY + MOUTH_Y;
        double age = (tick - tongueStarted) * DT;
        if (tonguePhase == TonguePhase.IDLE) {
            Player victim = nearestToMouth();
            if (victim == null) return;
            target = victim.id == 0 ? pickups.decoyTarget(this,mouthX,mouthY) : victim.id;
            bossAngle = Math.atan2(victim.y - mouthY, victim.x - mouthX);
            bossCooldown = Math.max(0, bossCooldown - DT);
            if (bossCooldown <= 1e-9) {
                attackId++; tongueHits.clear(); strikeLocked = false;
                strikeX = victim.x; strikeY = victim.y; tipX = mouthX; tipY = mouthY;
                phase(TonguePhase.WARNING);
            } else {
                double move = Math.min(settings.bossSpeed() * DT, Math.max(0, Math.hypot(victim.x - bossX, victim.y - bossY) - 85));
                bossX = clamp(bossX + Math.cos(bossAngle) * move, 60, 1860);
                bossY = clamp(bossY + Math.sin(bossAngle) * move, 110, 970);
                tipX = bossX + MOUTH_X; tipY = bossY + MOUTH_Y;
            }
            return;
        }
        Player victim = pickups.target(this, target);
        if (tonguePhase != TonguePhase.RETRACTING && (victim == null || !victim.alive())) {
            // Do not transfer an in-progress attack to another fly.
            retract(); return;
        }
        double oldX = tipX, oldY = tipY;
        switch (tonguePhase) {
            case WARNING -> {
                if (!strikeLocked) {
                    // Sample the exact lock instant inside the fixed step that crosses it.
                    double t = clamp((LOCK_AT - (age - DT)) / DT, 0, 1);
                    strikeX = victim.beforeX + (victim.x - victim.beforeX) * t;
                    strikeY = victim.beforeY + (victim.y - victim.beforeY) * t;
                    if (age + 1e-9 >= LOCK_AT) strikeLocked = true;
                }
                bossAngle = Math.atan2(strikeY - mouthY, strikeX - mouthX);
                if (age + 1e-9 >= WARNING) phase(TonguePhase.EXTENDING);
            }
            case EXTENDING -> {
                double t = Math.min(1, age / settings.tongueExtendDuration());
                tipX = mouthX + (strikeX - mouthX) * t; tipY = mouthY + (strikeY - mouthY) * t;
                damageTongue(oldX, oldY);
                if (age + 1e-9 >= settings.tongueExtendDuration()) phase(TonguePhase.CHASING);
            }
            case CHASING -> {
                double dx = victim.x - tipX, dy = victim.y - tipY, distance = Math.hypot(dx, dy);
                double move = Math.min(distance, settings.tongueChaseSpeed() * DT);
                if (distance > 0) { tipX += dx / distance * move; tipY += dy / distance * move; }
                damageTongue(oldX, oldY);
                if (age + 1e-9 >= CHASE || victim.hp <= 0) retract();
            }
            case RETRACTING -> {
                double t = Math.min(1, age / RETRACT);
                tipX = retractX + (mouthX - retractX) * t; tipY = retractY + (mouthY - retractY) * t;
                if (age + 1e-9 >= RETRACT) {
                    phase(TonguePhase.IDLE); target = 0; bossCooldown = tongueCooldown();
                }
            }
            default -> { }
        }
    }
    void damageTongue(double oldTipX, double oldTipY) {
        double mx = bossX + MOUTH_X, my = bossY + MOUTH_Y;
        for (Player p : players.values()) if (vulnerable(p) && !tongueHits.contains(p.id)) {
            if (targets.stunned(targets.primary())) break;
            // Substeps sweep both the curved shaft and the tip against a moving fly.
            double travel = Math.hypot(tipX - oldTipX, tipY - oldTipY) + Math.hypot(p.x - p.beforeX, p.y - p.beforeY);
            int steps = Math.max(1, (int)Math.ceil(travel / 4));
            boolean hit = false;
            for (int s = 0; s <= steps && !hit; s++) {
                double t = (double)s / steps, ex = oldTipX + (tipX - oldTipX) * t, ey = oldTipY + (tipY - oldTipY) * t;
                double dx = ex - mx, dy = ey - my;
                // Rotated version of the reference Q(96,12) for a (192,64) tongue.
                double cx = mx + .46875 * dx + .09375 * dy, cy = my + .46875 * dy - .09375 * dx;
                double px = p.beforeX + (p.x - p.beforeX) * t, py = p.beforeY + (p.y - p.beforeY) * t;
                double x = mx, y = my;
                for (int i = 1; i <= 24; i++) {
                    double u = i / 24.0, v = 1 - u;
                    double nx = v * v * mx + 2 * v * u * cx + u * u * ex;
                    double ny = v * v * my + 2 * v * u * cy + u * u * ey;
                    if (intersects(x, y, nx, ny, px, py, 20 + TONGUE_RADIUS + .5)) { hit = true; break; }
                    x = nx; y = ny;
                }
            }
            if (hit) {
                Classes.hurt(this, p, combat().tongue(), mx, my); p.tongueHitTick = tick; tongueHits.add(p.id);
                // Rewind and lethal hits must not drag a rescued/dead fly back into danger.
                if (vulnerable(p)) displace(p, mx - p.x, my - p.y);
            }
        }
    }
    void spawn(int team, double x, double y, double angle, double speed, double damage, double offset) {
        spawn(team, x, y, angle, speed, damage, offset, null, Projectiles.ACE);
    }
    void spawnOwned(Player p, double x, double y, double damage) {
        spawnOwned(p, x, y, damage, Projectiles.sample(this, p));
    }
    void spawnOwned(Player p, double x, double y, double damage, Projectiles.Definition definition) {
        spawn(0, x, y, p.angle, settings.playerBulletSpeed(), damage, 25, p, definition);
    }
    int projectileCount() { return hazards.size(); }
    private void spawn(int team, double x, double y, double angle, double speed, double damage, double offset, Player player, Projectiles.Definition definition) {
        if (projectileCount() >= CAP) return;
        Bullet b = pool.pollFirst(); if (b == null) { b = new Bullet(); allocatedBullets++; }
        b.id = ++nextBullet; b.team = team; b.born = tick; b.owner = player == null ? 0 : player.id; b.vx = Math.cos(angle) * speed; b.vy = Math.sin(angle) * speed;
        b.x = x + Math.cos(angle) * offset; b.y = y + Math.sin(angle) * offset; b.damage = round(damage); b.age = 0;
        b.definition = definition;
        b.acceleration = player != null && (player.buff.flags & Pickups.ACCELERATION) != 0; b.travelled = 0;
        double ux = Math.cos(angle), uy = Math.sin(angle);
        b.edgeDistance = Math.max(1, Math.min(Math.abs(ux) < 1e-9 ? Double.POSITIVE_INFINITY : ((ux > 0 ? 1920 : 0)-b.x)/ux,
                Math.abs(uy) < 1e-9 ? Double.POSITIVE_INFINITY : ((uy > 0 ? 1080 : 0)-b.y)/uy));
        bullets.add(b); spawned.add(b);
    }
    private void clearEnemyProjectiles(double x, double y, double radius) {
        for (int i=bullets.size()-1;i>=0;i--) {
            Bullet b=bullets.get(i);
            if (b.team == 0 || Math.hypot(b.x-x,b.y-y) > radius) continue;
            removed.add(b.id); retired.add(b); bullets.set(i,bullets.getLast()); bullets.removeLast();
        }
    }
    /** Binary delta: actors + new projectiles + removed IDs; no repeated projectile snapshots. */
    public byte[] frame() {
        byte[] frame = encodeFrame(false);
        impacts.clear(); playerHits.clear(); classes.volt.clearEvents();
        spawned.clear(); removed.clear(); pool.addAll(retired); retired.clear();
        return frame;
    }
    /** Initial state for a new peer, leaving pending broadcast deltas intact. */
    byte[] snapshotFrame() { return encodeFrame(true); }

    private byte[] encodeFrame(boolean snapshot) {
        double flightScale = pickups.timeScale(this);
        List<Bullet> projectiles = snapshot ? bullets : spawned;
        if (!snapshot && encodedBulletScale != flightScale) {
            projectiles = new ArrayList<>(spawned);
            for (Bullet shot : bullets) if (shot.team != 0 && !spawned.contains(shot)) projectiles.add(shot);
        }
        List<Integer> removedIds = snapshot ? List.of() : removed;
        List<Impact> hits = snapshot ? List.of() : impacts;
        List<PlayerHit> hurts = snapshot ? List.of() : playerHits;
        int actorCount = 0;
        for (Player p : players.values()) if (p.inRound) actorCount++;
        ByteBuffer b = ByteBuffer.allocate(96 + Bruno.FRAME_BYTES + actorCount * ACTOR_BYTES + projectiles.size() * 33
                + removedIds.size() * 4 + hits.size() * 28 + rain.frameBytes(snapshot)
                + classes.frameBytes(actorCount, projectiles.size(), hits.size())
                + pickups.frameBytes(this) + turnstiles.frameBytes(snapshot, phase == Phase.ABSORPTION) + KICK_FRAME_BYTES
                + PLAYER_HIT_HEADER_BYTES + hurts.size() * 24
                + classes.volt.frameBytes(this, snapshot)
                + encounter.frameBytes(this, actorCount, snapshot, flightScale)).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(epoch).putInt(tick).putInt(state.ordinal()).putFloat((float) elapsed);
        b.putFloat((float) bossX).putFloat((float) bossY).putFloat((float) bossAngle).putFloat((float) bossHp).putFloat((float) tickMs);
        int playerBullets = 0;
        for (Bullet shot : bullets) if (shot.team == 0) playerBullets++;
        b.putInt(playerBullets).putInt(bullets.size() - playerBullets);
        b.putInt(tonguePhase.ordinal()).putFloat((float)((tick - tongueStarted) * DT)).putInt(target).putInt(attackId);
        b.putFloat((float)strikeX).putFloat((float)strikeY).putFloat((float)tipX).putFloat((float)tipY);
        b.putInt(actorCount);
        for (Player p : players.values()) if (p.inRound) {
            b.putInt(p.id).putFloat((float)p.x).putFloat((float)p.y).putFloat((float)p.angle)
                    .putFloat((float)p.hp).putInt(p.sequence).putInt(p.tongueHitTick)
                    .putFloat((float)p.stamina).putInt(p.dashUntil).putInt(p.invulnerableUntil)
                    .putFloat((float)p.dashX).putFloat((float)p.dashY)
                    .putInt(p.forcedUntil).putFloat((float)p.forcedVx).putFloat((float)p.forcedVy);
        }
        b.putInt(projectiles.size());
        for (Bullet shot : projectiles) {
            double scale = shot.team == 0 ? 1 : flightScale;
            b.putInt(shot.id).put((byte)shot.team).putFloat((float)shot.x).putFloat((float)shot.y).putFloat((float)(shot.vx*scale)).putFloat((float)(shot.vy*scale)).putInt(motionTick).putInt(shot.owner).putInt(shot.born);
        }
        b.putInt(removedIds.size()); for (int id : removedIds) b.putInt(id);
        b.putInt(hits.size());
        for (Impact hit : hits) b.putInt(hit.id).putFloat((float)hit.x).putFloat((float)hit.y).putFloat((float)hit.angle)
                .putFloat((float)hit.damage).putInt(hit.tick).putInt(hit.boss.ordinal());
        rain.frame(b, motionTick, snapshot);
        bruno.frame(b, tick);
        b.putInt(motionTick);
        classes.frame(this, b, actorCount);
        for (Bullet shot : projectiles) b.putInt(shot.definition.styleId());
        for (Impact hit : hits) b.putInt(hit.kind);
        turnstiles.frame(this, b, snapshot);
        b.putFloat((float)(kickCooldown > 0 ? KICK_COOLDOWN - kickCooldown : -1));
        b.putInt(kickLeft ? 1 : 0);
        b.putInt(0x48555231).putInt(hurts.size());
        for (PlayerHit hit : hurts) b.putInt(hit.player).putFloat((float)hit.x).putFloat((float)hit.y)
                .putFloat((float)hit.angle).putFloat((float)hit.damage).putInt(hit.tick);
        pickups.frame(this, b);
        encounter.frame(this, b, actorCount, snapshot, flightScale);
        classes.volt.frame(this, b, snapshot);
        if (!snapshot) encodedBulletScale = flightScale;
        return b.array();
    }
    static double ellipseEntry(double x, double y, double nx, double ny) {
        double dx = nx - x, dy = ny - y;
        double a = dx * dx + dy * dy, c = x * x + y * y - 1;
        if (c <= 0) return 0;
        double b = x * dx + y * dy, discriminant = b * b - a * c;
        if (a == 0 || b >= 0 || discriminant < 0) return Double.POSITIVE_INFINITY;
        double entry = (-b - Math.sqrt(discriminant)) / a;
        return entry <= 1 ? entry : Double.POSITIVE_INFINITY;
    }
    public static boolean intersects(double x, double y, double nx, double ny, double cx, double cy, double r) {
        double dx = nx - x, dy = ny - y, len = dx * dx + dy * dy;
        double t = len == 0 ? 0 : clamp(((cx - x) * dx + (cy - y) * dy) / len, 0, 1);
        double ox = x + t * dx - cx, oy = y + t * dy - cy; return ox * ox + oy * oy <= r * r;
    }
    public static double clamp(double value, double min, double max) { return Math.max(min, Math.min(max, value)); }
    public static double round(double value) { return Math.round(value * 10) / 10.0; }
}
