package game;

import java.util.*;

import static game.DefenseContent.*;

/** A room's simulation, owned exclusively by the fixed-step game loop. */
final class TowerDefense {
    static final class Member {
        final int id;
        final String name;
        int team = -1, gold, sequence, lastInput;
        double x, y, dx, dy;

        Member(int id, String name) { this.id = id; this.name = name; }
    }

    static final class Turret {
        final Tower type;
        int readyAt;
        Turret(Tower type) { this.type = type; }
    }

    static final class Creep {
        final Enemy type;
        int hp, attackAt;
        double x = SPAWN_X;
        Creep(Enemy type) { this.type = type; hp = type.hp(); }
    }

    static final class Lane {
        int hp;
        Creep enemy;
        final Turret[] towers = new Turret[CELLS.size()];

        void eliminate() { hp = 0; enemy = null; }
    }

    final Map<Integer, Member> members = new LinkedHashMap<>();
    final Lane[] lanes = new Lane[TEAMS];
    Engine.State state = Engine.State.LOBBY;
    int host, epoch, tick, wave, spawnAt;
    boolean dirty;
    final List<Shot> shots = new ArrayList<>();

    private final DefenseContent content;
    TowerDefense() { this(DefenseContent.DEFAULT); }
    TowerDefense(DefenseContent content) {
        this.content = content;
        Arrays.setAll(lanes, i -> new Lane());
    }

    void join(int id, String name) {
        if (members.size() >= TEAMS * TEAM_SIZE) throw new IllegalArgumentException("This room is full (12 players).");
        if (members.isEmpty()) host = id;
        Member member = new Member(id, name);
        members.put(id, member);
        if (state == Engine.State.LOBBY) seat(member);
    }

    private int count(int team) {
        int size = 0;
        for (Member m : members.values()) if (m.team == team) size++;
        return size;
    }

    private void seat(Member m) {
        for (int i = 0; i < TEAMS; i++) if (count(i) < TEAM_SIZE) { m.team = i; return; }
    }

    void choose(int id, int team) {
        if (state != Engine.State.LOBBY || team < 0 || team >= TEAMS || count(team) >= TEAM_SIZE)
            throw new IllegalArgumentException("Choose a free team slot in the lobby.");
        members.get(id).team = team;
    }

    void leave(int id) {
        Member m = members.remove(id);
        if (m == null) return;
        if (host == id) host = members.keySet().stream().findFirst().orElse(0);
        if (state == Engine.State.PLAYING && m.team >= 0 && count(m.team) == 0) {
            lanes[m.team].eliminate();
            checkWave();
        }
    }

    void reset(int id, boolean start) {
        if (id != host) throw new IllegalArgumentException("Only the host can do that.");
        if (state == Engine.State.PLAYING) throw new IllegalArgumentException("Wait until the match ends.");
        Arrays.setAll(lanes, i -> new Lane());
        shots.clear();
        tick = wave = 0;
        spawnAt = start ? BREAK_TICKS : 0;
        if (start) epoch++;
        state = start ? Engine.State.PLAYING : Engine.State.LOBBY;
        for (Member m : members.values()) {
            if (m.team < 0) seat(m);
            m.gold = START_GOLD;
            m.dx = m.dy = 0;
            m.sequence = m.lastInput = 0;
            m.x = WIDTH / 2.0 + (lanes[m.team].hp == 0 ? -65 : 65);
            m.y = ROAD_Y + 255;
            if (start) lanes[m.team].hp = GOAL_HP;
        }
    }

    void surrender(int id) {
        if (id != host) throw new IllegalArgumentException("Only the host can do that.");
        if (state != Engine.State.PLAYING) throw new IllegalArgumentException("No match is running.");
        state = Engine.State.DEFEAT;
        shots.clear();
    }

    boolean active(Member m) {
        return m != null && m.team >= 0 && lanes[m.team].hp > 0;
    }

    void input(int id, int epoch, int seq, double dx, double dy) {
        Member m = members.get(id);
        if (state != Engine.State.PLAYING || this.epoch != epoch || !active(m) || seq <= m.sequence
                || !Double.isFinite(dx) || !Double.isFinite(dy)) return;
        double length = Math.max(1, Math.hypot(dx, dy));
        m.dx = dx / length; m.dy = dy / length;
        m.sequence = seq; m.lastInput = tick;
    }

    void build(int id, int epoch, int team, int cell, String type) {
        Member m = members.get(id);
        if (state != Engine.State.PLAYING || this.epoch != epoch || !active(m) || team != m.team
                || cell < 0 || cell >= CELLS.size() || lanes[team].towers[cell] != null)
            throw new IllegalArgumentException("Choose a free cell in your area.");
        Tower tower = content.towers().stream().filter(t -> t.id().equals(type)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown tower."));
        if (m.gold < tower.cost()) throw new IllegalArgumentException("Not enough gold.");
        m.gold -= tower.cost();
        lanes[team].towers[cell] = new Turret(tower);
        dirty = true;
    }

    void step() {
        if (state != Engine.State.PLAYING) return;
        tick++;
        for (Member m : members.values()) {
            if (!active(m) || tick - m.lastInput > 30) continue;
            m.x = Math.clamp(m.x + m.dx * 300 * Engine.DT, 30, WIDTH - 30);
            m.y = Math.clamp(m.y + m.dy * 300 * Engine.DT, 30, HEIGHT - 30);
        }
        if (spawnAt > 0) {
            if (tick < spawnAt) return;
            Enemy type = content.wave().apply(++wave);
            for (Lane lane : lanes) if (lane.hp > 0) lane.enemy = new Creep(type);
            spawnAt = 0;
            dirty = true;
            return;
        }
        for (int i = 0; i < TEAMS; i++) {
            Lane lane = lanes[i];
            if (lane.enemy != null) fight(i, lane, lane.enemy);
        }
        checkWave();
    }

    private void fight(int team, Lane lane, Creep creep) {
        if (creep.x < GOAL_X) {
            creep.x = Math.min(GOAL_X, creep.x + creep.type.speed() * Engine.DT);
            if (creep.x == GOAL_X) creep.attackAt = tick + creep.type.attackTicks();
        }
        fireTowers(team, lane, creep);
        if (creep.hp > 0 && creep.x == GOAL_X && tick >= creep.attackAt) {
            creep.attackAt = tick + creep.type.attackTicks();
            lane.hp -= creep.type.damage();
            if (lane.hp <= 0) lane.eliminate();
            dirty = true;
        }
    }

    private void fireTowers(int team, Lane lane, Creep creep) {
        for (int i = 0; i < lane.towers.length; i++) {
            Turret turret = lane.towers[i];
            if (turret == null || turret.readyAt > tick) continue;
            Cell cell = CELLS.get(i);
            if (Math.hypot(cell.x() - creep.x, cell.y() - ROAD_Y) > turret.type.range()) continue;
            turret.readyAt = tick + turret.type.reloadTicks();
            if (shots.size() < TEAMS * CELLS.size()) shots.add(new Shot(team, i, creep.x, tick));
            creep.hp -= turret.type.damage();
            if (creep.hp <= 0) { lane.enemy = null; return; }
        }
    }

    private void checkWave() {
        boolean alive = false;
        for (Lane lane : lanes) {
            if (lane.enemy != null) return;
            if (lane.hp > 0) alive = true;
        }
        if (!alive) {
            state = Engine.State.DEFEAT;
            dirty = true;
        } else if (spawnAt == 0) {
            for (Member m : members.values()) if (active(m)) m.gold += REWARD;
            spawnAt = tick + BREAK_TICKS;
            dirty = true;
        }
    }

    // Only structural changes require the roster, economy and built cells.
    record Player(int id, String name, int team, int gold) {}
    record Building(int cell, String type) {}
    record Area(int hp, List<Building> towers) {}
    record Position(int id, double x, double y) {}
    record Target(int team, String type, double x, int hp, int maxHp) {}
    record Shot(int team, int cell, double x, int tick) {}
    record Frame(String type, int epoch, int tick, List<Position> actors, List<Target> enemies, List<Shot> shots) {}
    record Snapshot(String type, String game, String code, int host, Engine.State state, int epoch,
                    int wave, int spawnAt, MapRules rules, List<Player> players, List<Area> areas, Frame frame) {}

    Frame frame(boolean snapshot) {
        List<Position> actors = new ArrayList<>();
        for (Member m : members.values()) if (active(m)) actors.add(new Position(m.id, m.x, m.y));
        List<Target> enemies = new ArrayList<>();
        for (int i = 0; i < TEAMS; i++) {
            Creep c = lanes[i].enemy;
            if (c != null) enemies.add(new Target(i, c.type.id(), c.x, c.hp, c.type.hp()));
        }
        return new Frame("defense", epoch, tick, actors, enemies, snapshot ? List.of() : List.copyOf(shots));
    }

    Snapshot snapshot(String code) {
        List<Area> areas = new ArrayList<>();
        for (Lane lane : lanes) {
            List<Building> built = new ArrayList<>();
            for (int i = 0; i < lane.towers.length; i++)
                if (lane.towers[i] != null) built.add(new Building(i, lane.towers[i].type.id()));
            areas.add(new Area(lane.hp, built));
        }
        return new Snapshot("room", "TOWER_DEFENSE", code, host, state, epoch, wave, spawnAt, content.rules(),
                members.values().stream().map(m -> new Player(m.id, m.name, m.team, m.gold)).toList(), areas, frame(true));
    }
}
