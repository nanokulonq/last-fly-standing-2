package game;

import static game.EncounterTestSupport.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class ClassSettingsTest {
    private Engine arena(String kind, String patch) throws Exception {
        ObjectMapper json = new ObjectMapper();
        ObjectNode settings = json.valueToTree(Settings.defaults());
        ((ObjectNode) settings.get("classes")).setAll((ObjectNode) json.readTree(patch));
        Engine e = new Engine(List.of(Encounters.TIMUR));
        e.settings = json.treeToValue(settings, Settings.class);
        e.join(1, "Host"); e.selectClass(1, kind); EncounterTestSupport.startPlaying(e, 1);
        timur(e).rain.nextSpawn = timur(e).kickCooldown = timur(e).bossCooldown = 1e9;
        return e;
    }
    @Test void aceBalanceControlsWeaponPassiveAndBothCooldowns() throws Exception {
        Engine e = arena("ACE", """
                {"aceDamageMultiplier":2,"aceMaxStacks":15,"aceStackDamagePercent":10,
                 "aceQCooldown":2,"aceECooldown":3,"aceOverloadRate":4}
                """);
        var p = e.players.get(1);
        for (int i = 0; i < 20; i++) Classes.dash(e, p);
        assertEquals(15, ((Ace)p.kit).stacks); assertEquals(5, Classes.damage(e, p));
        e.classes.cast(e, p, "Q", 0, 0); e.classes.cast(e, p, "E", 0, 0);
        assertEquals(120, p.kit.qReady); assertEquals(180, p.kit.eReady - p.kit.eUntil);
        assertEquals(17.6, Classes.rate(e, p), 1e-9); assertEquals(15, ((Ace)p.kit).stacks);
        e.classes.step(e); assertEquals(15, ((Ace)p.kit).stacks);
        e.motionTick = 180;
        e.classes.cast(e, p, "E", 0, 0);
        assertEquals(240, p.kit.eUntil);
        assertTrue(Classes.hurt(e, p, p.hp));
        assertEquals(0, p.kit.eUntil);
        assertEquals(180, p.kit.eReady - e.motionTick);
    }
    @Test void broodBalanceControlsGrowthDamageCooldownsAndRestart() throws Exception {
        Engine e = arena("QUEEN", """
                {"queenDamageMultiplier":2,"queenMaxBrood":12,"queenSpawnInterval":0.1,
                 "queenCompanionDamageMultiplier":0.75,
                 "queenQCooldown":2,"queenECooldown":4}
                """);
        var p = e.players.get(1);
        assertEquals(6, ((Queen)p.kit).broodAt);
        for (int i = 0; i < 80; i++) e.step();
        assertEquals(12, ((Queen)p.kit).brood);
        e.classes.shoot(e, p); assertEquals(13, e.bullets.size());
        assertEquals(2, e.bullets.getFirst().damage); assertEquals(1.5, e.bullets.getLast().damage);
        e.classes.cast(e, p, "Q", 0, 0); e.classes.shoot(e, p);
        assertEquals(14, e.bullets.size()); assertEquals(e.motionTick + 120, p.kit.qReady);
        assertEquals(0, ((Queen)p.kit).brood);
        e.classes.cast(e, p, "E", 0, 0);
        assertEquals(0, p.kit.eReady);
        for (int i = 0; i < 6; i++) e.step();
        assertEquals(1, ((Queen)p.kit).brood);
        e.classes.cast(e, p, "E", 0, 0);
        assertEquals(0, ((Queen)p.kit).brood); assertEquals(e.motionTick + 240, p.kit.eReady);
        assertEquals(e.motionTick + 120, p.kit.eUntil);
        assertEquals(4, Classes.damage(e, p));
        int growth = ((Queen)p.kit).broodAt;
        assertFalse(Classes.hurt(e, p, 1));
        assertEquals(growth, ((Queen)p.kit).broodAt);
        e.finish(Engine.State.DEFEAT); EncounterTestSupport.startPlaying(e, 1);
        assertEquals(1, ((Queen)p.kit).brood); assertEquals(6, ((Queen)p.kit).broodAt); assertEquals(0, p.kit.eReady);
    }
    @Test void cryoBalanceCapsFrostAndFreezePowerAndControlsPercentDamage() throws Exception {
        Engine e = arena("CRYO", """
                {"cryoMaxStacks":30,"cryoDamageMultiplier":3,"cryoFreezeDamagePercent":2,
                 "cryoQCooldown":3,"cryoECooldown":4}
                """);
        var p = e.players.get(1); var shot = new Engine.Bullet(); shot.definition = Projectiles.ICE; shot.owner = p.id;
        for (int i = 0; i < 35; i++) e.classes.hit(e, shot, e.targets.primary(), 1);
        assertEquals(30, e.targets.primary().effects.stacks); assertEquals(.1, e.classes.scale(e, e.targets.primary()), 1e-9);
        assertEquals(3, Classes.damage(e, p)); e.classes.cast(e, p, "Q", 0, 0);
        e.classes.cast(e, p, "E", e.body().x, e.body().y);
        assertEquals(60, e.body().hp); assertEquals(1, e.targets.primary().effects.freezePower);
        assertEquals(180, p.kit.qReady); assertEquals(240, p.kit.eReady);
        assertEquals(0, e.classes.scale(e, e.targets.primary()));
    }
    @Test void revivalStartsANewConfiguredGrowthIntervalAtTheCurrentMotionTick() throws Exception {
        Engine e = arena("QUEEN", "{\"queenSpawnInterval\":2}");
        var queen = e.players.get(1);
        var ally = e.join(2, "Ally"); ally.inRound = true; ally.hp = 10;
        queen.hp = 0; ((Queen)queen.kit).brood = 8; e.motionTick = 500;
        e.pickups.apply(e, ally, Pickups.Kind.REVIVE);
        assertEquals(1, ((Queen)queen.kit).brood); assertEquals(620, ((Queen)queen.kit).broodAt);
        e.classes.step(e); assertEquals(1, ((Queen)queen.kit).brood);
        e.motionTick = 619; e.classes.step(e); assertEquals(1, ((Queen)queen.kit).brood);
        e.motionTick = 620; e.classes.step(e); assertEquals(2, ((Queen)queen.kit).brood);
    }
    @Test void patchesValidateAtomicallyPreserveDefaultsAndKeepEncounterConstantsReadOnly() throws Exception {
        GameServer server = new GameServer(); server.shutdown(); assertTrue(server.loop.awaitTermination(1, TimeUnit.SECONDS));
        GameServer.Room room = new GameServer.Room(); room.code = "ABCDEF"; room.engine.join(1, "Host"); room.engine.join(2, "Guest");
        GameServer.Peer peer = new GameServer.Peer(); peer.id = 1; peer.room = room; room.peers.put(1, peer);
        peer.auth = new AuthSession("test", "csrf", 1, "Host", "admin", Long.MAX_VALUE);
        List<Object> sent = new ArrayList<>(); var subscription = peer.output.asFlux().subscribe(sent::add);
        try {
            server.command(peer, "{\"type\":\"settings\",\"settings\":{\"classes\":{\"queenMaxBrood\":8,\"aceQCooldown\":1.5}}}");
            assertEquals(8, room.engine.settings.classes().queenMaxBrood());
            assertEquals(1.5, room.engine.settings.classes().aceQCooldown());
            assertEquals(25, room.engine.settings.classes().cryoECooldown());
            // JSON numbers from browsers omit .0, including in the read-only compatibility payload.
            String complete = server.json.writeValueAsString(room.engine.settings).replaceAll("([0-9])\\.0([,}])", "$1$2");
            server.command(peer, "{\"type\":\"settings\",\"settings\":" + complete + "}");
            assertEquals("room", server.json.readTree((String) sent.getLast()).path("type").asText());
            for (String invalid : List.of("{\"classes\":{\"voltMaxCharges\":31}}", "{\"classes\":{\"voltDischargeCost\":2.5}}", "{\"classes\":{\"voltDischargeCost\":11}}", "{\"classes\":{\"voltQCooldown\":0}}", "{\"classes\":{\"voltDischargeRadius\":1001}}", "{\"classes\":{\"queenMaxBrood\":13}}", "{\"classes\":{\"aceMaxStacks\":2.5}}",
                    "{\"classes\":{\"cryoECooldown\":0}}", "{\"classes\":{\"aceDamageMultiplier\":-1}}",
                    "{\"classes\":{\"unknown\":1}}", "{\"kirill\":{\"stunDuration\":1}}", "{\"turnstileSpeed\":600}",
                    "{\"turnstileDamage\":2}", "{\"scaling\":{\"turnstile\":20}}")) {
                Settings before = room.engine.settings;
                server.command(peer, "{\"type\":\"settings\",\"settings\":" + invalid + "}");
                assertSame(before, room.engine.settings);
                assertEquals("error", server.json.readTree((String) sent.getLast()).path("type").asText());
            }
            peer.id = 2; Settings before = room.engine.settings;
            peer.auth = new AuthSession("test", "csrf", 2, "Guest", "user", Long.MAX_VALUE);
            server.command(peer, "{\"type\":\"settings\",\"settings\":{\"classes\":{\"aceQCooldown\":2}}}");
            assertSame(before, room.engine.settings);
            peer.id = 1; EncounterTestSupport.startPlaying(room.engine, 1);
            peer.auth = new AuthSession("test", "csrf", 1, "Host", "admin", Long.MAX_VALUE);
            server.command(peer, "{\"type\":\"settings\",\"settings\":{\"classes\":{\"aceQCooldown\":2}}}");
            assertSame(before, room.engine.settings);
        } finally { subscription.dispose(); }
    }
}
