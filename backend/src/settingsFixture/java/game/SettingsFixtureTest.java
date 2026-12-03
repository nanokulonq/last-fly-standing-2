package game;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.TimeUnit;

/** Uses generated probe accessors unavailable in the production settings universe. */
public class SettingsFixtureTest {
    static final class Probe extends FlyClass {
        static final ClassDefinition DEFINITION = new ClassDefinition("SETTINGS_PROBE", 17, 8,
                new Projectiles.Definition(42, Projectiles.HitBehavior.NONE), Probe::new,
                ClassSettings::probeDamage, ClassSettings::probeCooldown, ClassSettings::probeCooldown);
        int resource;
        Probe() { super(DEFINITION); }
        @Override void resetState(ClassSettings settings, int now) { resource = settings.probeLimit(); }
        @Override void castQ(Engine e, Engine.Player p, double x, double y) {
            int cost = e.settings.classes().probeCost();
            if (resource < cost) return;
            resource -= cost;
            qReady = e.motionTick + e.settings.classes().qTicks(kind);
        }
    }

    static final class ProbeBoss implements BossEncounter {
        final Body body = new Body();
        public String id() { return "SETTINGS_PROBE_BOSS"; }
        public Body body() { return body; }
        public Engine.HitBoss primaryBoss() { return Engine.HitBoss.TIMUR; }
        public double maxHp(Engine e) { return e.combat().probeHp(); }
        public void reset(Engine e) {}
        public void clear(Engine e) {}
        public boolean cinematic(Engine e) { return false; }
        public void advanceCutscene(Engine e) {}
        public boolean vulnerable(Engine e) { return body.hp > 0; }
        public boolean defeated(Engine e) { return body.hp <= 0; }
        public void step(Engine e) {
            if (e.motionTick == 1) Classes.hurt(e, e.players.get(1), e.combat().probeAttack(), body.x, body.y);
        }
        public Contact contact(Engine e, Engine.Bullet shot, double nx, double ny) { return null; }
        public double damage(Engine e, Engine.HitBoss target, double amount) {
            double actual = Math.min(body.hp, Engine.round(amount)); body.hp = Engine.round(body.hp - actual); return actual;
        }
    }

    public static void main(String[] args) throws Exception {
        ObjectMapper json = new ObjectMapper();
        // Initialize a nested defaults record first to catch static initialization cycles.
        equal(5, ClassSettings.defaults().probeLimit());
        Settings defaults = Settings.defaults();
        check(defaults.classes() != null, "Missing class defaults");
        equal(4, defaults.damage().probeAttack());
        equal(200, defaults.probeHp());
        equal(7, defaults.probeFixed());
        Settings changed = SettingsPatch.read(json, json.readTree("""
                {"classes":{"probeLimit":8,"probeCost":3,"probeDamage":6,"probeCooldown":0.2},
                 "damage":{"probeAttack":5.25},"scaling":{"probeAttack":20},"probeHp":300}
                """), defaults);
        equal(5.3, changed.damage().probeAttack());
        equal(6.4, WaveCombat.from(changed, 2).probeAttack());
        equal(330, WaveCombat.from(changed, 2).probeHp());
        equal(990, WaveCombat.from(changed, 2, 3).probeHp());
        equal(6.4, WaveCombat.from(changed, 2, 3).probeAttack());
        equal(defaults.classes().voltQCooldown(), changed.classes().voltQCooldown());
        check(SettingsPatch.read(json, json.valueToTree(changed), changed).equals(changed), "Full payload roundtrip");

        var definitions = new ArrayList<>(Classes.ALL); definitions.add(Probe.DEFINITION);
        Engine engine = new Engine(List.of(Encounters.TIMUR), new Random(1), new Classes(definitions));
        engine.settings = changed; engine.join(1, "Probe"); engine.selectClass(1, "SETTINGS_PROBE"); engine.start(1); while (engine.startCountdown() >= 0) engine.step();
        var player = engine.players.get(1);
        equal(8, ((Probe) player.kit).resource);
        engine.classes.shoot(engine, player);
        equal(6, engine.bullets.getFirst().damage);
        engine.classes.cast(engine, player, "Q", 0, 0);
        equal(5, ((Probe) player.kit).resource); equal(12, player.kit.qReady);
        engine.finish(Engine.State.DEFEAT); engine.start(1); while (engine.startCountdown() >= 0) engine.step();
        equal(8, ((Probe) player.kit).resource); equal(0, player.kit.qReady);

        Engine bossRoom = new Engine(List.of(new Encounters.Definition("SETTINGS_PROBE_BOSS", ProbeBoss::new)));
        bossRoom.settings = changed; bossRoom.join(1, "Boss probe"); bossRoom.start(1); while (bossRoom.startCountdown() >= 0) bossRoom.step();
        equal(300, bossRoom.body().hp); bossRoom.step(); equal(4.7, bossRoom.players.get(1).hp);
        bossRoom.body().hp = 0; bossRoom.waveCleared = true; bossRoom.step();
        equal(330, bossRoom.body().hp); while (bossRoom.startCountdown() >= 0) bossRoom.step(); bossRoom.step(); equal(3.6, bossRoom.players.get(1).hp);
        bossRoom.finish(Engine.State.DEFEAT); bossRoom.start(1); while (bossRoom.startCountdown() >= 0) bossRoom.step(); equal(300, bossRoom.body().hp);

        GameServer server = new GameServer(); server.shutdown();
        check(server.loop.awaitTermination(2, TimeUnit.SECONDS), "Loop stopped");
        GameServer.Room room = new GameServer.Room(); room.code = "PROBE"; room.engine = engine;
        GameServer.Peer peer = new GameServer.Peer(); peer.id = 1; peer.room = room; room.peers.put(1, peer);
        peer.auth = new AuthSession("test", "csrf", 1, "Host", "admin", Long.MAX_VALUE);
        var subscription = peer.output.asFlux().subscribe(ignored -> {});
        try {
            engine.finish(Engine.State.DEFEAT);
            for (String invalid : List.of("{\"classes\":{\"probeLimit\":2.5}}", "{\"classes\":{\"probeCost\":9}}",
                    "{\"classes\":{\"probeDamage\":11}}", "{\"probeFixed\":8}", "{\"damage\":{\"missing\":1}}")) {
                Settings before = engine.settings;
                server.command(peer, "{\"type\":\"settings\",\"settings\":" + invalid + "}");
                check(before == engine.settings, "Invalid probe patch was not atomic: " + invalid);
            }
            server.command(peer, "{\"type\":\"settings\",\"settings\":{\"classes\":{\"probeLimit\":9}}}");
            equal(9, engine.settings.classes().probeLimit());
            equal(3, engine.settings.classes().probeCost());
        } finally { subscription.dispose(); }
        System.out.println("Settings fixture: generated class/boss/attack defaults, patches, scaling, gameplay and lifecycle passed");
    }
    static void equal(double expected, double actual) { check(expected == actual, expected + " != " + actual); }
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
