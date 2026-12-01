package game;

import static game.EncounterTestSupport.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class WaveScalingTest {
    private static Settings settings(String patch) throws Exception {
        ObjectMapper json = new ObjectMapper();
        ObjectNode node = json.valueToTree(Settings.defaults());
        for (var field : json.readTree(patch).properties()) {
            if (field.getValue().isObject()) ((ObjectNode) node.get(field.getKey())).setAll((ObjectNode) field.getValue());
            else node.set(field.getKey(), field.getValue());
        }
        return json.treeToValue(node, Settings.class);
    }
    private static Engine arena(Encounters.Definition encounter, Settings settings, int wave) {
        Engine e = new Engine(List.of(encounter)); e.settings = settings;
        e.join(1, "Host"); e.start(1); e.wave = wave; e.body().hp = e.bossMaxHp();
        e.pickups.nextHeart = e.pickups.nextUpgrade = Double.POSITIVE_INFINITY;
        return e;
    }

    @Test void defaultsCompoundByGlobalWaveAndRoundOnlyTheFinalValue() {
        Settings base = Settings.defaults();
        assertEquals(150, WaveCombat.from(base, 1).timurHp());
        WaveCombat third = WaveCombat.from(base, 3);
        assertEquals(181.5, third.timurHp()); assertEquals(181.5, third.kirillHp()); assertEquals(181.5, third.brunoHp());
        assertEquals(1.2, third.tongue()); assertEquals(1.2, third.kick()); assertEquals(1.2, third.rain());
        assertEquals(1.2, third.turnstile()); assertEquals(1.2, third.laser()); assertEquals(2.4, third.book());
        assertEquals(1.2, third.contact()); assertEquals(1.2, third.question()); assertEquals(2.4, third.keyboard()); assertEquals(4.8, third.coconut());
        assertEquals(150, base.bossHp()); assertEquals(1, base.tongueDamage());
        assertEquals(1.5, WaveCombat.scale(1, 10, 5), "Do not repeatedly round the previous wave's damage");
        assertEquals(WaveCombat.LIMIT, WaveCombat.scale(150, 1000, Integer.MAX_VALUE));
        assertEquals(0, WaveCombat.scale(0, 1000, Integer.MAX_VALUE));
        assertEquals(2.3, WaveCombat.scale(2.3, 0, Integer.MAX_VALUE));
    }

    @Test void everyBossAndAttackHasIndependentBaseAndGrowth() throws Exception {
        Settings s = settings("""
                {"bossHp":100,"kirillHp":200,"brunoHp":50,"rainDamage":5,
                 "damage":{"kick":7,"coconut":12},
                 "scaling":{"timurHp":20,"kirillHp":5,"brunoHp":0,"rain":30,"kick":0,"coconut":50}}
                """);
        WaveCombat stats = WaveCombat.from(s, 3);
        assertEquals(144, stats.timurHp()); assertEquals(220.5, stats.kirillHp()); assertEquals(50, stats.brunoHp());
        assertEquals(8.5, stats.rain()); assertEquals(7, stats.kick()); assertEquals(27, stats.coconut());
        assertEquals(2.4, stats.book()); assertEquals(1.2, stats.laser());
    }

    @Test void healthRestorationAndPercentDamageUseTheScaledMaximumWithoutRescalingPhases() throws Exception {
        Engine e = arena(Encounters.TIMUR, settings("{\"bossHp\":100,\"brunoHp\":50}"), 3);
        assertEquals(121, e.body().hp);
        timur(e).phase = TimurEncounter.Phase.ABSORPTION; timur(e).phaseStarted = 0; e.tick = 240;
        e.encounter.advanceCutscene(e);
        assertEquals(121, e.body().hp); assertEquals(60.5, timur(e).bruno.hp);
        e.tick = 420; e.encounter.advanceCutscene(e);
        timur(e).bruno.defeat(e); timur(e).bruno.hp = 0;
        e.players.get(1).kit = Classes.CRYO.create(e.settings.classes(), e.motionTick); e.targets.primary().effects.stacks = 10;
        e.skill(1, e.epoch, "E", e.body().x, e.body().y);
        assertEquals(108.9, e.body().hp, 1e-8);
        e.pickups.apply(e, e.players.get(1), Pickups.Kind.NUKE);
        e.motionTick = 45; e.pickups.step(e);
        assertEquals(84.7, e.body().hp, 1e-8);

        Engine kirill = arena(Encounters.KIRILL, settings("{\"kirillHp\":200}"), 3);
        kirill(kirill).transform(kirill); kirill.body().hp = 0;
        kirill.tick = KirillSettings.ticks(kirill.settings.kirill().transformationDuration());
        kirill(kirill).advanceCutscene(kirill);
        assertEquals(242, kirill.body().hp);
        kirill.body().hp = 240;
        var coconut = kirill(kirill).hazards.spawnCoconut(kirill, kirill.body().x, kirill.body().y);
        coconut.y = kirill.body().y;
        kirill(kirill).hazards.step(kirill, kirill(kirill), kirill.body().x, kirill.body().y);
        assertEquals(242, kirill.body().hp, "Coconut healing caps at the scaled maximum");
        kirill.finish(Engine.State.DEFEAT); kirill.start(1);
        assertEquals(1, kirill.wave); assertEquals(200, kirill.body().hp);
    }

    @Test void realKickBookContactAndCoconutDamageUseTheirOwnModifiers() throws Exception {
        Settings settings = settings("""
                {"playerHp":1000,"bossSpeed":0,"damage":{"kick":5,"book":6,"contact":7,"coconut":8},
                 "scaling":{"kick":20,"book":30,"contact":40,"coconut":50}}
                """);
        Engine timur = arena(Encounters.TIMUR, settings, 2);
        Engine.Player fly = timur.players.get(1); fly.x = timur.body().x + 40; fly.y = timur.body().y;
        fly.beforeX = fly.x; fly.beforeY = fly.y;
        timur(timur).kick(timur, timur.body().x, timur.body().y); assertEquals(994, fly.hp);

        Engine kirill = arena(Encounters.KIRILL, settings, 2);
        fly = kirill.players.get(1); fly.x = fly.beforeX = kirill.body().x + 110; fly.y = fly.beforeY = kirill.body().y;
        kirill(kirill).bookTick = KirillSettings.ticks(settings.kirill().bookWindup());
        kirill(kirill).step(kirill, kirill.body().x, kirill.body().y); assertEquals(992.2, fly.hp);
        fly.x = fly.beforeX = kirill.body().x + 70; fly.stunnedUntil = 0; kirill(kirill).bookTick = 0; kirill(kirill).bookCooldown = 100;
        kirill(kirill).step(kirill, kirill.body().x, kirill.body().y); assertEquals(982.4, fly.hp);
        fly.x = fly.beforeX = 1500; fly.y = fly.beforeY = 900;
        var coconut = kirill(kirill).hazards.spawnCoconut(kirill, fly.x, fly.y);
        coconut.kind = KirillHazards.Kind.CRACKING; coconut.y = fly.y; coconut.until = 0; coconut.mock = false;
        kirill(kirill).hazards.step(kirill, kirill(kirill), kirill.body().x, kirill.body().y); assertEquals(970.4, fly.hp);
    }

    @Test void settingsPatchesPreserveOtherValuesAndRejectInvalidDamageAndGrowth() throws Exception {
        GameServer server = new GameServer(); server.shutdown(); assertTrue(server.loop.awaitTermination(1, TimeUnit.SECONDS));
        GameServer.Room room = new GameServer.Room(); room.code = "ABCDEF"; room.engine.join(1, "Host");
        GameServer.Peer peer = new GameServer.Peer(); peer.id = 1; peer.room = room; room.peers.put(1, peer);
        List<Object> sent = new ArrayList<>(); var subscription = peer.output.asFlux().subscribe(sent::add);
        try {
            server.command(peer, "{\"type\":\"settings\",\"settings\":{\"kirillHp\":321,\"damage\":{\"coconut\":9},\"scaling\":{\"coconut\":25}}}");
            assertEquals(321, room.engine.settings.kirillHp()); assertEquals(9, room.engine.settings.damage().coconut());
            assertEquals(25, room.engine.settings.scaling().coconut()); assertEquals(10, room.engine.settings.scaling().book());
            server.command(peer, "{\"type\":\"settings\",\"settings\":{\"bossHp\":456}}");
            assertEquals(456, room.engine.settings.bossHp()); assertEquals(321, room.engine.settings.kirillHp());
            assertEquals(9, room.engine.settings.damage().coconut());
            var message = server.json.readTree((String) sent.getLast());
            assertEquals(456, message.path("bossMaxHp").asDouble()); assertEquals(150, message.path("brunoMaxHp").asDouble());
            for (String invalid : List.of("{\"scaling\":{\"book\":-1}}", "{\"scaling\":{\"book\":1001}}", "{\"damage\":{\"kick\":-1}}", "{\"damage\":{\"book\":\"NaN\"}}", "{\"kirillHp\":0}")) {
                Settings before = room.engine.settings;
                server.command(peer, "{\"type\":\"settings\",\"settings\":" + invalid + "}");
                assertSame(before, room.engine.settings); assertEquals("error", server.json.readTree((String) sent.getLast()).path("type").asText());
            }
            assertEquals(0, settings("{\"damage\":{\"book\":0},\"tongueDamage\":0,\"rainDamage\":0,\"turnstileDamage\":0}").damage().book());
        } finally { subscription.dispose(); }
    }
}
