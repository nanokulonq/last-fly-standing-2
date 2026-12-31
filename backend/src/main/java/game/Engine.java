package game;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;
import java.util.function.Consumer;

/** All mutable room state is owned by the simulation thread. */
public final class Engine {
    public static final double DT = 1.0 / 60;
    static final int START_COUNTDOWN_TICKS = 4 * 60;
    public static final int MAX_PLAYERS = 10, CAP = 10_000;
    public static final int DASH_TICKS = 30, INVULNERABLE_TICKS = 60, ACTOR_BYTES = 60;
    static final double PLAYER_RADIUS = 20;
    static final double BULLET_LIFETIME = 12;
    public enum State { LOBBY, PLAYING, VICTORY, DEFEAT }
    public enum MatchMode { WAVES, BOSS }
    public static final class Player {
        public final int id; public final String name;
        final long userId;
        public double x, y, angle, hp, dx, dy, aimX = ArenaBounds.CENTER_X, aimY = ArenaBounds.CENTER_Y, cooldown;
        public boolean fire; public long inputAt; public int sequence, tongueHitTick = -100;
        boolean inRound;
        int nextLaserHitTick;
        double beforeX, beforeY;
        public double stamina, dashX, dashY;
        public int dashUntil, invulnerableUntil;
        int stunnedUntil, pullUntil, nextKirillContactTick;
        long lastYaroslavPass;
        double pullX, pullY;
        public int forcedUntil;
        public double forcedVx, forcedVy;
        boolean dashHeld, dashRequested;
        FlyClass kit = new Ace();
        MetaProgress.State progress = MetaProgress.State.EMPTY;
        MetaProgress.Node equipped = MetaProgress.Node.INERTIA;
        final Upgrades.Progress upgrades = new Upgrades.Progress();
        final Pickups.Buff buff;
        public Player(int id, String name) { this(id,name,true); }
        Player(int id, String name, boolean combatant) { this(id, name, combatant, 0); }
        Player(int id, String name, boolean combatant, long userId) { this.id = id; this.name = name; this.userId = userId; this.buff = combatant ? new Pickups.Buff() : null; }
        boolean alive() { return inRound && hp > 0; }
        boolean stunned(int now) { return now < stunnedUntil; }
        boolean pulled(int now) { return now < pullUntil; }
    }
    public static final class Bullet {
        int id, team, born, owner, bounces; double x, y, vx, vy, damage, age, travelled, edgeDistance;
        Projectiles.Definition definition = Projectiles.ACE;
        boolean acceleration;
        double bossHpDamageFraction, frostDamagePerStack;
        int frostMeltTicks = 60;
        CombatTarget ricochetTarget;
        long ricochetLife;
        boolean redirected;
        boolean sporeSpread;
        double launchAngle, guideRange;
        int fanVolley;
        boolean pendingFlight;
    }
    enum HitBoss { TIMUR, BRUNO, KIRILL, MENTOR, ALEXANDER, VLAD, GOTH_ONE, GOTH_TWO, GOTH_THREE, DIMA, YAROSLAV }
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
    final ArrayList<Player> damageTargets = new ArrayList<>(MAX_PLAYERS);
    public final ArrayList<Bullet> bullets = new ArrayList<>(CAP);
    final ArenaHazards hazards;
    final Classes classes;
    final CombatTargets targets = new CombatTargets(this);
    final Random random;
    final Pickups pickups = new Pickups();
    final Upgrades upgrades = new Upgrades();
    final MatchStatistics statistics = new MatchStatistics();
    private final Consumer<List<MatchStatistics.AccountResult>> completedStatistics;
    private final ArrayDeque<Bullet> pool = new ArrayDeque<>(CAP);
    private final ArrayList<Bullet> spawned = new ArrayList<>();
    private final ArrayList<Integer> removed = new ArrayList<>();
    private final ArrayList<Bullet> retired = new ArrayList<>();
    public Settings settings = Settings.defaults();
    public State state = State.LOBBY;
    public MatchMode mode = MatchMode.WAVES;
    public String selectedBoss;
    BossEncounter encounter;
    private final Map<String, BossEncounter> encounters = new LinkedHashMap<>();
    private final Waves waves;
    public int wave;
    boolean waveCleared;
    int clearedWaves;
    private int startCountdownTicks;
    int startCountdown() { return startCountdownTicks > 0 ? (startCountdownTicks - 1) / 60 : -1; }
    private long completedTicks;
    private Settings combatSettings;
    private int combatWave = -1;
    private int matchPlayers = 1, combatPlayers;
    int startingPlayers() { return matchPlayers; }
    private WaveCombat combat;
    WaveCombat combat() {
        if (combatSettings != settings || combatWave != wave || combatPlayers != matchPlayers) {
            combat = WaveCombat.from(settings, wave, matchPlayers);
            combatSettings = settings; combatWave = wave; combatPlayers = matchPlayers;
        }
        return combat;
    }
    double bossMaxHp() { return encounter.maxHp(this); }
    BossEncounter.Body body() { return encounter.body(); }

    public Engine() { this(Encounters.ALL, new Random()); }
    Engine(Consumer<List<MatchStatistics.AccountResult>> completedStatistics) {
        this(Encounters.ALL, new Random(), new Classes(), completedStatistics);
    }
    Engine(List<Encounters.Definition> definitions) { this(definitions, new Random()); }
    Engine(List<Encounters.Definition> definitions, Random random, ArenaHazards.Source... additionalHazards) {
        this(definitions, random, new Classes(), additionalHazards);
    }
    Engine(List<Encounters.Definition> definitions, Random random, Classes classes, ArenaHazards.Source... additionalHazards) {
        this(definitions, random, classes, ignored -> { }, additionalHazards);
    }
    private Engine(List<Encounters.Definition> definitions, Random random, Classes classes,
                   Consumer<List<MatchStatistics.AccountResult>> completedStatistics, ArenaHazards.Source... additionalHazards) {
        this.completedStatistics = completedStatistics;
        this.classes = classes;
        this.random = random;
        waves = new Waves(definitions, random);
        for (Encounters.Definition definition : definitions) encounters.put(definition.id(), definition.create());
        encounter = encounters.values().iterator().next();
        selectedBoss = encounter.id();
        var sources = new ArrayList<ArenaHazards.Source>();
        for (BossEncounter fight : encounters.values()) sources.addAll(fight.hazards());
        sources.add(new ArenaHazards.Source() {
            @Override public int size() { return bullets.size(); }
            @Override public void affectArea(Engine e, double x, double y, double radius, ArenaHazards.RemovalCause cause) {
                if (cause == ArenaHazards.RemovalCause.DISCHARGE || cause == ArenaHazards.RemovalCause.DECOY)
                    clearEnemyProjectiles(x, y, radius);
            }
            @Override public void endEncounter(Engine e) { clearBullets(); }
        });
        sources.addAll(List.of(additionalHazards));
        hazards = new ArenaHazards(sources);
    }
    public int host, epoch, tick, nextBullet;
    int nextEcho;
    long nextYaroslavPass;
    int motionTick;
    private double encodedBulletScale = 1;
    public double elapsed, tickMs;
    int allocatedBullets;

    public Player join(int id, String name) {
        return join(id, name, 0);
    }
    Player join(int id, String name, long userId) {
        if (players.size() >= MAX_PLAYERS) throw new IllegalArgumentException("This room is full (" + MAX_PLAYERS + " players).");
        if (name == null || name.strip().length() < 2 || name.strip().length() > 20)
            throw new IllegalArgumentException("Use a nickname with 2–20 characters.");
        Player p = new Player(id, name.strip(), true, userId); players.put(id, p);
        damageTargets.add(p);
        if (players.size() == 1) host = id;
        return p;
    }
    public void leave(int id) {
        Player leaving = players.get(id);
        if (state == State.PLAYING && !waveCleared && leaving != null && leaving.alive()) statistics.death(id);
        players.remove(id);
        damageTargets.remove(leaving);
        if (leaving != null) leaving.kit.clearDeployables();
        pruneDamageTargets();
        classes.memberLost(this, id);
        if (host == id) host = players.keySet().stream().findFirst().orElse(0);
        if (state == State.PLAYING && players.values().stream().noneMatch(Player::alive)) finish(State.DEFEAT);
    }
    public void authorize(int id) { if (id != host) throw new IllegalArgumentException("Only the host can do that."); }
    public void configure(int id, Settings s) {
        // Account permissions are checked at the authenticated command boundary.
        if (!players.containsKey(id)) throw new IllegalArgumentException("Join the room before changing settings.");
        if (state == State.PLAYING) throw new IllegalArgumentException("Settings are locked during a match.");
        settings = s;
    }
    public void selectMatch(int id, String mode, String boss) {
        authorize(id);
        if (state != State.LOBBY) throw new IllegalArgumentException("Choose a match mode in the lobby.");
        MatchMode selected;
        try { selected = MatchMode.valueOf(mode); }
        catch (IllegalArgumentException | NullPointerException ex) { throw new IllegalArgumentException("Unknown match mode."); }
        if (!encounters.containsKey(boss)) throw new IllegalArgumentException("Unknown boss.");
        this.mode = selected;
        selectedBoss = boss;
    }
    public void lobby(int id) {
        authorize(id);
        if (state == State.PLAYING) throw new IllegalArgumentException("Wait until the match ends.");
        statistics.clear(); upgrades.reset(this);
        hazards.endEncounter(this);
        for (Player p : players.values()) p.inRound = false;
        clearBullets(); impacts.clear(); playerHits.clear(); classes.volt.clearEvents(); classes.symbiote.clearEvents(); encounter.clear(this); classes.reset(this); pickups.reset(this); state = State.LOBBY;
        matchPlayers = 1;
        resetEncounter(); waveCleared = false;
    }
    public void start(int id) {
        authorize(id);
        if (state == State.PLAYING) throw new IllegalArgumentException("The match is already running.");
        upgrades.reset(this); waves.reset(); wave = 0; clearedWaves = 0; completedTicks = 0; elapsed = 0;
        matchPlayers = Math.max(1, players.size());
        statistics.start(players.values());
        for (Player p : players.values()) { p.inRound = true; p.equipped = p.progress.selectedFor(p.kit.kind); }
        beginWave();
    }
    public void surrender(int id) {
        authorize(id);
        if (state != State.PLAYING) throw new IllegalArgumentException("No match is running.");
        for (Player p : players.values()) if (p.alive()) statistics.death(p.id);
        finish(State.DEFEAT);
    }
    private void beginWave() {
        boolean continuing = wave > 0;
        startCountdownTicks = continuing ? 2 * 60 : START_COUNTDOWN_TICKS;
        upgrades.close(this);
        hazards.endEncounter(this);
        encounter.clear(this);
        encounter = encounters.get(mode == MatchMode.BOSS ? selectedBoss : waves.next().id()); wave++; waveCleared = false;
        clearBullets(); impacts.clear(); playerHits.clear(); classes.volt.clearEvents(); classes.symbiote.clearEvents(); epoch++; tick = motionTick = 0; nextBullet = nextEcho = 0;
        encodedBulletScale = 1;
        body().reset(bossMaxHp());
        classes.reset(this); pickups.reset(this, continuing);
        resetEncounter();
        int count = (int) players.values().stream().filter(p -> p.inRound).count(), i = 0;
        for (Player p : players.values()) {
            if (!p.inRound) continue;
            double angle = Math.PI / 2 + 2 * Math.PI * i++ / count;
            p.x = p.beforeX = ArenaBounds.CENTER_X + Math.cos(angle) * 400; p.y = p.beforeY = ArenaBounds.CENTER_Y + Math.sin(angle) * 400;
            p.angle = Math.atan2(ArenaBounds.CENTER_Y - p.y, ArenaBounds.CENTER_X - p.x); p.aimX = ArenaBounds.CENTER_X; p.aimY = ArenaBounds.CENTER_Y;
            p.hp = round(Upgrades.maxHp(this, p)); p.cooldown = 0; p.dx = p.dy = 0; p.fire = false; p.sequence = 0; p.tongueHitTick = -100;
            p.stamina = Upgrades.stamina(this, p); p.dashUntil = p.invulnerableUntil = 0;
            p.dashX = p.dashY = 0; p.dashHeld = p.dashRequested = false; p.nextLaserHitTick = 0;
        }
        state = State.PLAYING;
    }
    private void clearBullets() {
        pool.addAll(bullets); pool.addAll(retired); retired.clear(); bullets.clear(); spawned.clear(); removed.clear();
    }
    private void resetEncounter() {
        resetPlayerEffects();
        encounter.reset(this); targets.beginEncounter();
    }
    void finish(State result) {
        if (state != State.PLAYING) return;
        statistics.finish();
        hazards.endEncounter(this);
        startCountdownTicks = 0;
        waveCleared = false; upgrades.close(this); encounter.clear(this);
        state = result; clearBullets(); classes.reset(this); pickups.reset(this); resetPlayerEffects();
        completedStatistics.accept(statistics.accountResults());
    }
    HitBoss primaryBoss() { return encounter.primaryBoss(); }
    boolean cinematic() { return encounter.cinematic(this); }
    boolean primaryVulnerable() { return encounter.vulnerable(this); }

    public void selectClass(int id, String kind) { classes.select(this, id, kind); }
    public void skill(int id, int inputEpoch, String slot, double x, double y) {
        Player p = players.get(id);
        if (p == null || !p.alive() || p.stunned(motionTick) || state != State.PLAYING || startCountdownTicks > 0 || waveCleared || cinematic()
                || inputEpoch != epoch || !Double.isFinite(x + y)) return;
        classes.cast(this, p, slot, x, y);
    }
    public void input(int id, int inputEpoch, int seq, double dx, double dy, double ax, double ay, boolean fire) {
        input(id, inputEpoch, seq, dx, dy, ax, ay, fire, false);
    }
    public void input(int id, int inputEpoch, int seq, double dx, double dy, double ax, double ay, boolean fire, boolean dash) {
        Player p = players.get(id);
        if (p == null || !p.alive() || state != State.PLAYING || startCountdownTicks > 0 || waveCleared || cinematic() || inputEpoch != epoch || seq <= p.sequence) return;
        if (!Double.isFinite(dx + dy + ax + ay)) return;
        p.dx = clamp(dx, -1, 1); p.dy = clamp(dy, -1, 1); p.aimX = clamp(ax, -ArenaBounds.WIDTH, 2 * ArenaBounds.WIDTH); p.aimY = clamp(ay, -ArenaBounds.HEIGHT, 2 * ArenaBounds.HEIGHT);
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
    boolean vulnerable(Player p) {
        return p.alive() && motionTick >= p.invulnerableUntil && !p.kit.damageImmune(this)
                && (p.buff == null || motionTick >= p.buff.ghostUntil);
    }
    Player spawnTaunt(Player owner, String name, double hp) {
        var decoy = new Player(Integer.MIN_VALUE + ++nextEcho, name, false);
        decoy.x = decoy.beforeX = owner.x;
        decoy.y = decoy.beforeY = owner.y;
        decoy.angle = owner.angle;
        decoy.hp = hp;
        decoy.inRound = true;
        damageTargets.add(decoy);
        return decoy;
    }
    private void pruneDamageTargets() {
        if (damageTargets.size() > players.size()) damageTargets.removeIf(p -> p.id < 0 && !p.alive());
    }
    public void step() {
        if (state != State.PLAYING) return;
        if (startCountdownTicks > 0) { startCountdownTicks--; return; }
        if (waveCleared) {
            if (players.values().stream().noneMatch(Player::alive)) { finish(State.DEFEAT); return; }
            if (!upgrades.complete(this)) return;
            completedTicks += tick;
            beginWave();
            return;
        }
        tick++; elapsed = (completedTicks + tick) * DT;
        statistics.step(players.values());
        if (cinematic()) { encounter.advanceCutscene(this); return; }
        motionTick++;
        pruneDamageTargets();
        pickups.remember(this);
        classes.step(this);
        if (cinematic()) return;
        checkWaveClear();
        if (state != State.PLAYING || waveCleared) return;
        long now = System.nanoTime();
        for (Player p : players.values()) {
            if (!p.alive()) continue;
            p.beforeX = p.x; p.beforeY = p.y;
            if (now - p.inputAt > 500_000_000L) { p.dx = p.dy = 0; p.fire = false; p.dashRequested = false; }
            p.stamina = Math.min(Upgrades.stamina(this, p), p.stamina + settings.playerStaminaRegen() * Classes.regen(this, p) * (motionTick < p.buff.coffeeUntil ? 2 : 1) * DT);
            boolean stunned = p.stunned(motionTick), pulled = p.pulled(motionTick);
            if (p.dashRequested) {
                p.dashRequested = false;
                if (!stunned && !pulled && motionTick >= p.dashUntil && p.stamina >= Classes.dashCost(this, p)) {
                    p.stamina -= Classes.dashCost(this, p);
                    Classes.dash(this, p);
                    if (cinematic()) return;
                    checkWaveClear();
                    if (state != State.PLAYING || waveCleared) return;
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
                p.x = clamp(p.x + p.forcedVx * DT, PLAYER_RADIUS, ArenaBounds.WIDTH - PLAYER_RADIUS);
                p.y = clamp(p.y + p.forcedVy * DT, PLAYER_RADIUS, ArenaBounds.HEIGHT - PLAYER_RADIUS);
            } else if (!stunned) {
                double length = Math.max(1, Math.hypot(p.dx, p.dy));
                boolean dashing = motionTick < p.dashUntil;
                double vx = dashing ? p.dashX * Upgrades.value(this, p, Upgrades.Card.JET_WINGS) : p.dx / length * settings.playerSpeed() * Classes.speed(this, p);
                double vy = dashing ? p.dashY * Upgrades.value(this, p, Upgrades.Card.JET_WINGS) : p.dy / length * settings.playerSpeed() * Classes.speed(this, p);
                p.x = clamp(p.x + vx * DT, PLAYER_RADIUS, ArenaBounds.WIDTH - PLAYER_RADIUS);
                p.y = clamp(p.y + vy * DT, PLAYER_RADIUS, ArenaBounds.HEIGHT - PLAYER_RADIUS);
            }
            p.angle = Math.atan2(p.aimY - p.y, p.aimX - p.x);
            p.kit.aimWeapon(this, p);
            if (cinematic()) return;
            checkWaveClear();
            if (state != State.PLAYING || waveCleared) return;
            p.cooldown -= DT;
            if (!stunned && (p.fire || p.kit.autoFire(this, p))) {
                while (p.cooldown <= 0) {
                    boolean manualFire = p.fire;
                    if (manualFire) classes.shoot(this, p);
                    else classes.autoShoot(this, p);
                    double rate = manualFire ? Classes.rate(this, p) : Classes.rate(this, p, p.kit.autoRate(this, p));
                    p.cooldown += 1 / rate;
                    if (cinematic() || state != State.PLAYING || waveCleared) break;
                }
            } else p.cooldown = Math.max(0, p.cooldown);
        }
        if (players.values().stream().noneMatch(Player::alive)) { finish(State.DEFEAT); return; }
        pickups.step(this);
        checkWaveClear();
        if (state != State.PLAYING || waveCleared || cinematic()) return;
        encounter.step(this);
        classes.flushReactions(this);
        checkWaveClear();
        if (state != State.PLAYING || waveCleared || cinematic()) {
            if (state == State.PLAYING && players.values().stream().noneMatch(Player::alive)) finish(State.DEFEAT);
            return;
        }
        for (int i = bullets.size() - 1; i >= 0; i--) {
            Bullet b = bullets.get(i); double scale = b.team == 0 ? 1 : pickups.timeScale(this);
            b.redirected = false;
            boolean guided = b.definition == Projectiles.GUIDED_COMPANION
                    ? Projectiles.guide(this, b, b.guideRange, 14)
                    : AceTracer.guide(this, b);
            if (b.ricochetTarget != null && targets.current(b.ricochetTarget, b.ricochetLife) && b.ricochetTarget.eligible()) {
                double angle = Math.atan2(b.ricochetTarget.y() - b.y, b.ricochetTarget.x() - b.x), speed = Math.hypot(b.vx, b.vy);
                b.vx = Math.cos(angle) * speed; b.vy = Math.sin(angle) * speed;
            }
            double nx = b.x + b.vx * DT * scale, ny = b.y + b.vy * DT * scale; boolean hit = false;
            if (b.team == 0) hit = hitBoss(b, nx, ny);
            else for (Player p : damageTargets) {
                if (vulnerable(p) && intersects(b.x, b.y, nx, ny, p.x, p.y, 23)) {
                    Classes.hurt(this, p, b.damage, p.x - b.vx, p.y - b.vy); hit = true; break;
                }
            }
            // These cutscenes discard all shots, including the triggering shot.
            if (bullets.isEmpty()) break;
            if (b.redirected) { nx = b.x; ny = b.y; }
            if ((b.ricochetTarget != null || guided) && !b.pendingFlight) {
                b.pendingFlight = true;
                spawned.add(b);
            }
            b.travelled += Math.hypot(nx-b.x,ny-b.y); b.x = nx; b.y = ny; b.age += DT * scale;
            if (hit || nx < 0 || nx > ArenaBounds.WIDTH || ny < 0 || ny > ArenaBounds.HEIGHT || b.age >= BULLET_LIFETIME) {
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
        if (state != State.PLAYING || waveCleared || !encounter.defeated(this)) return;
        if (players.values().stream().noneMatch(Player::alive)) { finish(State.DEFEAT); return; }
        statistics.clearWave(players.values(), wave);
        clearedWaves = wave;
        if (mode == MatchMode.BOSS) { finish(State.VICTORY); return; }
        waveCleared = true;
        hazards.endEncounter(this);
        encounter.clear(this);
        clearBullets(); resetPlayerEffects();
        for (Player p : players.values()) { p.dx = p.dy = 0; p.fire = p.dashRequested = p.dashHeld = false; }
        upgrades.open(this);
    }

    private boolean hitBoss(Bullet shot, double nx, double ny) {
        BossEncounter.Contact contact;
        if (shot.ricochetTarget != null) {
            CombatTarget target = shot.ricochetTarget;
            if (!targets.current(target, shot.ricochetLife) || !target.eligible()) return true;
            contact = new BossEncounter.Contact(target.presentation, ellipseEntry((shot.x-target.x())/target.radiusX(), (shot.y-target.y())/target.radiusY(),
                    (nx-target.x())/target.radiusX(), (ny-target.y())/target.radiusY()));
        } else contact = encounter.contact(this, shot, nx, ny);
        if (contact.absorbed()) return true;
        double entry = contact.entry();
        HitBoss boss = contact.boss();
        if (!Double.isFinite(entry)) return false;
        CombatTarget struck = targets.get(boss);
        if (shot.definition == Projectiles.SPORE) { SymbiotePassive.hit(this, shot, struck); return true; }
        long life = struck == null ? 0 : struck.life();

        double growth = shot.acceleration ? 1 + clamp((shot.travelled + Math.hypot(nx-shot.x,ny-shot.y)*entry)/shot.edgeDistance,0,1) : 1;
        double amount = shot.definition == Projectiles.FAN_TRACER ? (struck == null ? 0 : struck.hp() * AceTracer.PELLET_FRACTION)
                : shot.damage * growth * (1 + shot.frostDamagePerStack * (struck == null ? 0 : struck.effects.stacks))
                + (struck == null ? 0 : struck.maxHp() * shot.bossHpDamageFraction);
        double damage = applyBossDamage(boss, amount, shot.id, shot.x + (nx - shot.x) * entry,
                shot.y + (ny - shot.y) * entry, Math.atan2(shot.vy, shot.vx), shot.definition.styleId(), shot.owner);
        classes.hit(this, shot, struck, life, damage);
        if (damage > 0 && shot.bounces > 0 && !cinematic()) {
            double x = shot.x + (nx - shot.x) * entry, y = shot.y + (ny - shot.y) * entry;
            CombatTarget next = null;
            double nearest = 400 * 400;
            for (CombatTarget target : targets.all()) if (target != targets.get(boss) && target.eligible()) {
                double distance = Math.pow(target.x() - x, 2) + Math.pow(target.y() - y, 2);
                if (distance <= nearest) { nearest = distance; next = target; }
            }
            if (next != null) {
                shot.bounces--; shot.ricochetTarget = next; shot.ricochetLife = next.life(); shot.x = x; shot.y = y;
                double angle = Math.atan2(next.y() - y, next.x() - x), speed = Math.hypot(shot.vx, shot.vy);
                shot.vx = Math.cos(angle) * speed; shot.vy = Math.sin(angle) * speed; shot.redirected = true;
                return false;
            }
        }
        return true;
    }

    double damageBoss(HitBoss boss, double amount, int id, double x, double y, double angle, int kind) {
        return damageBoss(boss, amount, id, x, y, angle, kind, 0);
    }
    double damageBoss(HitBoss boss, double amount, int id, double x, double y, double angle, int kind, int owner) {
        return applyBossDamage(boss, amount * classes.bossDamage(this, owner, targets.get(boss)), id, x, y, angle, kind, owner);
    }
    private double applyBossDamage(HitBoss boss, double amount, int id, double x, double y, double angle, int kind, int owner) {
        double damage = encounter.damage(this, boss, amount * classes.incomingDamage(this, targets.get(boss)));
        if (state == State.PLAYING) statistics.damage(owner, round(damage));
        classes.dealtDamage(this, owner, round(damage));
        impacts.add(new Impact(id, x, y, angle, round(damage), tick, boss, kind));
        return round(damage);
    }

    double damageBoss(CombatTarget target, double amount, int id, int style, int owner) {
        return damageBoss(target, amount, id, style, owner, target.x(), target.y(), 0);
    }
    double damageBoss(CombatTarget target, double amount, int id, int style, int owner, double x, double y, double angle) {
        return damageBossFinal(target, amount * classes.bossDamage(this, owner, target) * classes.incomingDamage(this, target), id, style, owner, x, y, angle);
    }
    /** Amount already includes owner/target multipliers; encounter protections and actual HP loss still apply. */
    double damageBossFinal(CombatTarget target, double amount, int id, int style, int owner) {
        return damageBossFinal(target, amount, id, style, owner, target.x(), target.y(), 0);
    }
    private double damageBossFinal(CombatTarget target, double amount, int id, int style, int owner, double x, double y, double angle) {
        double damage = round(target.damage(amount));
        if (state == State.PLAYING) statistics.damage(owner, damage);
        classes.dealtDamage(this, owner, damage);
        impacts.add(new Impact(id, x, y, angle, damage, tick, target.presentation, style));
        return damage;
    }

    void beginCutscene(boolean clearShots) {
        encounter.pause(this, clearShots);
        if (clearShots) {
            for (Bullet shot : bullets) removed.add(shot.id);
            retired.addAll(bullets); bullets.clear(); spawned.clear();
        }
        for (Player p : players.values()) {
            p.dx = p.dy = 0; p.fire = false; p.dashRequested = p.dashHeld = false;
            clearDisplacement(p);
        }
    }
    private void resetPlayerEffects() {
        for (Player p : players.values()) {
            p.stunnedUntil = p.pullUntil = p.nextKirillContactTick = 0; clearDisplacement(p);
        }
        pruneDamageTargets();
    }

    void displace(Player p, double dx, double dy, int duration) {
        p.forcedVx = dx / (duration * DT);
        p.forcedVy = dy / (duration * DT);
        p.forcedUntil = motionTick + duration + 1;
    }
    static void clearDisplacement(Player p) { p.forcedUntil = 0; p.forcedVx = p.forcedVy = 0; }
    void spawn(int team, double x, double y, double angle, double speed, double damage, double offset) {
        spawn(team, x, y, angle, speed, damage, offset, null, Projectiles.ACE);
    }
    void spawnOwned(Player p, double x, double y, double damage) {
        spawnOwned(p, x, y, damage, Projectiles.sample(this, p));
    }
    void spawnOwned(Player p, double x, double y, double damage, Projectiles.Definition definition) {
        spawnOwned(p, x, y, p.angle, damage, definition);
    }
    Bullet spawnOwned(Player p, double x, double y, double angle, double damage, Projectiles.Definition definition) {
        return spawn(0, x, y, angle, p.upgrades.increased(Upgrades.Card.BALLISTICS, settings.playerBulletSpeed(), .15), damage, 25, p, definition);
    }
    int projectileCount() { return hazards.size(); }
    private Bullet spawn(int team, double x, double y, double angle, double speed, double damage, double offset, Player player, Projectiles.Definition definition) {
        if (projectileCount() >= CAP) return null;
        Bullet b = pool.pollFirst(); if (b == null) { b = new Bullet(); allocatedBullets++; }
        b.id = ++nextBullet; b.team = team; b.born = tick; b.owner = player == null ? 0 : player.id; b.vx = Math.cos(angle) * speed; b.vy = Math.sin(angle) * speed;
        b.x = x + Math.cos(angle) * offset; b.y = y + Math.sin(angle) * offset; b.damage = round(damage); b.age = 0;
        b.definition = definition;
        b.guideRange = definition == Projectiles.GUIDED_COMPANION
                ? Upgrades.value(this, player, Upgrades.Card.KEEN_ANTENNAE) : 0;
        b.launchAngle = angle; b.fanVolley = 0; b.pendingFlight = true;
        b.sporeSpread = definition == Projectiles.SPORE && player != null && player.equipped == MetaProgress.Node.OVERGROWTH;
        b.bounces = player == null ? 0 : player.kit.bounces(player);
        b.ricochetTarget = null; b.ricochetLife = 0; b.redirected = false;
        b.bossHpDamageFraction = player == null || definition == Projectiles.SPORE ? 0 : player.kit.projectileBossHpFraction(this, player);
        b.frostDamagePerStack = player == null ? 0 : player.kit.projectileFrostDamage(this, player);
        b.frostMeltTicks = player == null ? 60 : player.kit.projectileFrostTicks(this, player);
        b.acceleration = player != null && (player.buff.flags & Pickups.ACCELERATION) != 0; b.travelled = 0;
        double ux = Math.cos(angle), uy = Math.sin(angle);
        b.edgeDistance = Math.max(1, Math.min(Math.abs(ux) < 1e-9 ? Double.POSITIVE_INFINITY : ((ux > 0 ? ArenaBounds.WIDTH : 0)-b.x)/ux,
                Math.abs(uy) < 1e-9 ? Double.POSITIVE_INFINITY : ((uy > 0 ? ArenaBounds.HEIGHT : 0)-b.y)/uy));
        bullets.add(b); spawned.add(b);
        return b;
    }
    private void clearEnemyProjectiles(double x, double y, double radius) {
        for (int i=bullets.size()-1;i>=0;i--) {
            Bullet b=bullets.get(i);
            if (b.team == 0 || Math.hypot(b.x-x,b.y-y) > radius) continue;
            removed.add(b.id); retired.add(b); bullets.set(i,bullets.getLast()); bullets.removeLast();
        }
    }
    /** Binary delta: actors + new projectiles + removed IDs; no repeated projectile snapshots. */
    public byte[] frame() { return frame(false); }
    byte[] frame(boolean sections) {
        byte[] frame = encodeFrame(false, sections);
        impacts.clear(); playerHits.clear(); classes.volt.clearEvents(); classes.symbiote.clearEvents();
        for (Bullet shot : spawned) shot.pendingFlight = false;
        spawned.clear(); removed.clear(); pool.addAll(retired); retired.clear();
        return frame;
    }
    /** Initial state for a new peer, leaving pending broadcast deltas intact. */
    byte[] snapshotFrame() { return snapshotFrame(false); }
    byte[] snapshotFrame(boolean sections) { return encodeFrame(true, sections); }

    private byte[] encodeFrame(boolean snapshot, boolean sections) {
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
        int pickupBytes = pickups.frameBytes(this);
        int encounterBytes = encounter.frameBytes(this, actorCount, snapshot, flightScale);
        int voltBytes = classes.volt.frameBytes(this, snapshot);
        int symbioteBytes = classes.symbiote.frameBytes(this, snapshot);
        int cryoBytes = Cryo.frameBytes(this);
        int parasiteBytes = SymbiotePassive.frameBytes(this);
        int arcBytes = VoltWeapon.frameBytes(this);
        int tracerMarks = AceTracer.frameCount(this), tracerBytes = tracerMarks == 0 ? 0 : 8 + tracerMarks * AceTracer.RECORD_BYTES;
        int echoCount = AceEcho.frameCount(this), echoBytes = echoCount == 0 ? 0 : 8 + echoCount * AceEcho.RECORD_BYTES;
        int discCount = AceDiscs.frameCount(this), discBytes = discCount == 0 ? 0 : 8 + discCount * AceDiscs.RECORD_BYTES;
        int queenBytes = Queen.frameBytes(this);
        int sectionCount = 5 + (pickupBytes > 0 ? 1 : 0) + (encounterBytes > 0 ? 1 : 0) + (voltBytes > 0 ? 1 : 0) + (symbioteBytes > 0 ? 1 : 0) + (cryoBytes > 0 ? 1 : 0) + (parasiteBytes > 0 ? 1 : 0) + (arcBytes > 0 ? 1 : 0) + (tracerMarks > 0 ? 1 : 0) + (echoCount > 0 ? 1 : 0) + (queenBytes > 0 ? 1 : 0) + (discCount > 0 ? 1 : 0);
        ByteBuffer b = ByteBuffer.allocate((sections ? FrameSections.HEADER_BYTES + sectionCount * FrameSections.SECTION_BYTES : 0) + 96 + encounter.arenaFrameBytes(this, snapshot) + actorCount * ACTOR_BYTES + projectiles.size() * 33
                + removedIds.size() * 4 + hits.size() * 28
                + classes.frameBytes(actorCount, projectiles.size(), hits.size())
                + pickupBytes
                + PLAYER_HIT_HEADER_BYTES + hurts.size() * 24
                + voltBytes + symbioteBytes + cryoBytes + parasiteBytes + arcBytes + tracerBytes + echoBytes + queenBytes + discBytes
                + encounterBytes).order(ByteOrder.LITTLE_ENDIAN);
        if (sections) b.putInt(FrameSections.MAGIC).putInt(FrameSections.VERSION).putInt(sectionCount);
        int section = FrameSections.begin(b, sections, FrameSections.CORE);
        b.putInt(epoch).putInt(tick).putInt(state.ordinal()).putFloat((float) elapsed);
        b.putFloat((float) body().x).putFloat((float) body().y).putFloat((float) body().angle).putFloat((float) body().hp).putFloat((float) tickMs);
        int playerBullets = 0;
        for (Bullet shot : bullets) if (shot.team == 0) playerBullets++;
        b.putInt(playerBullets).putInt(bullets.size() - playerBullets);
        encounter.attackFrame(this, b);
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
        FrameSections.end(b, section);
        section = FrameSections.begin(b, sections, FrameSections.FLIGHT);
        encounter.flightFrame(this, b, snapshot);
        b.putInt(motionTick);
        FrameSections.end(b, section);
        section = FrameSections.begin(b, sections, FrameSections.CLASSES);
        classes.frame(this, b, actorCount);
        for (Bullet shot : projectiles) b.putInt(shot.definition.styleId());
        for (Impact hit : hits) b.putInt(hit.kind);
        FrameSections.end(b, section);
        section = FrameSections.begin(b, sections, FrameSections.PHASE);
        encounter.phaseFrame(this, b, snapshot);
        FrameSections.end(b, section);
        section = FrameSections.begin(b, sections, FrameSections.HITS);
        b.putInt(0x48555231).putInt(hurts.size());
        for (PlayerHit hit : hurts) b.putInt(hit.player).putFloat((float)hit.x).putFloat((float)hit.y)
                .putFloat((float)hit.angle).putFloat((float)hit.damage).putInt(hit.tick);
        FrameSections.end(b, section);
        if (pickupBytes > 0) {
            section = FrameSections.begin(b, sections, FrameSections.PICKUPS);
            pickups.frame(this, b);
            FrameSections.end(b, section);
        }
        if (encounterBytes > 0) {
            section = FrameSections.begin(b, sections, sections ? encounter.frameSectionId() : 0);
            encounter.frame(this, b, actorCount, snapshot, flightScale);
            FrameSections.end(b, section);
        }
        if (voltBytes > 0) {
            section = FrameSections.begin(b, sections, FrameSections.VOLT);
            classes.volt.frame(this, b, snapshot);
            FrameSections.end(b, section);
        }
        if (symbioteBytes > 0) {
            section = FrameSections.begin(b, sections, FrameSections.SYMBIOTE);
            classes.symbiote.frame(this, b, snapshot);
            FrameSections.end(b, section);
        }
        if (cryoBytes > 0) {
            section = FrameSections.begin(b, sections, Cryo.MAGIC); Cryo.frame(this, b); FrameSections.end(b, section);
        }
        if (parasiteBytes > 0) {
            section = FrameSections.begin(b, sections, SymbiotePassive.MAGIC); SymbiotePassive.frame(this, b); FrameSections.end(b, section);
        }
        if (arcBytes > 0) {
            section = FrameSections.begin(b, sections, VoltWeapon.MAGIC); VoltWeapon.frame(this, b); FrameSections.end(b, section);
        }
        if (tracerMarks > 0) {
            section = FrameSections.begin(b, sections, AceTracer.MAGIC); AceTracer.frame(this, b, tracerMarks); FrameSections.end(b, section);
        }
        if (echoCount > 0) {
            section = FrameSections.begin(b, sections, AceEcho.MAGIC); AceEcho.frame(this, b, echoCount); FrameSections.end(b, section);
        }
        if (queenBytes > 0) {
            section = FrameSections.begin(b, sections, Queen.MAGIC); Queen.frame(this, b); FrameSections.end(b, section);
        }
        if (discCount > 0) {
            section = FrameSections.begin(b, sections, AceDiscs.MAGIC); AceDiscs.frame(this, b, discCount); FrameSections.end(b, section);
        }
        if (b.hasRemaining()) throw new IllegalStateException("Frame size mismatch");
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
