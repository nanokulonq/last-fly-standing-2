package game;

import static game.EncounterTestSupport.*;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class MatchStatisticsTest {
    private Engine arena() {
        Engine e = new Engine(List.of(Encounters.TIMUR));
        e.join(1, "First fly"); e.join(2, "Second fly"); EncounterTestSupport.startPlaying(e, 1);
        timur(e).rain.nextSpawn = 1e9; timur(e).bossCooldown = 1e9; timur(e).kickCooldown = 1e9;
        return e;
    }
    private void steps(Engine e, int count) { for (int i = 0; i < count; i++) e.step(); }
    private MatchStatistics.Result result(Engine e, int id) {
        return e.statistics.results().stream().filter(r -> r.id() == id).findFirst().orElseThrow();
    }
    private void defeat(Engine e) { e.players.values().forEach(p -> p.hp = 0); e.step(); }

    @Test void livingTimeIncludesCutscenesButExcludesDeadAndDisconnectedTimeAndResumesAfterRevival() {
        Engine e = arena();
        steps(e, 6);
        Engine.Player second = e.players.get(2);
        Classes.hurt(e, second, second.hp);
        steps(e, 6);
        e.pickups.apply(e, e.players.get(1), Pickups.Kind.REVIVE);
        timur(e).bruno.intro(e); e.beginCutscene(false);
        steps(e, 6);
        e.leave(2);
        e.join(3, "Waiting fly");
        steps(e, 6);
        assertTrue(e.statistics.results().isEmpty());
        // Disconnecting the last living participant must publish results even in a cutscene.
        e.leave(1);
        assertEquals(Engine.State.DEFEAT, e.state);
        assertEquals(.4, result(e, 1).survivalSeconds(), 1e-9);
        assertEquals(.2, result(e, 2).survivalSeconds(), 1e-9);
        assertEquals(2, e.statistics.results().size());
        assertEquals("Second fly", result(e, 2).name());
        var frozen = e.statistics.results();
        e.step(); e.snapshotFrame();
        assertEquals(frozen, e.statistics.results());
    }

    @Test void damageCreditsActualHpLossAcrossBothBossesAndIgnoresDeflectionsAndOverkill() {
        Engine e = arena();
        e.damageBoss(Engine.HitBoss.TIMUR, 1.26, 1, 960, 540, 0, 0, 1);
        timur(e).bruno.phase = Bruno.Phase.COOLDOWN; timur(e).bruno.hp = 2.4;
        assertEquals(0, e.damageBoss(Engine.HitBoss.TIMUR, 100, 2, 960, 540, 0, 0, 2));
        timur(e).phase = TimurEncounter.Phase.FINAL;
        e.damageBoss(Engine.HitBoss.BRUNO, 1000, 3, 960, Bruno.Y, 0, 0, 2);
        e.body().hp = 3.2;
        e.damageBoss(Engine.HitBoss.TIMUR, 1000, 4, 960, 540, 0, 0, 1);
        defeat(e);
        assertEquals(4.5, result(e, 1).damage());
        assertEquals(2.4, result(e, 2).damage());
    }

    @Test void queenCompanionShotsAndDepartedOwnerShotsRetainCredit() {
        Engine e = arena(); Engine.Player p = e.players.get(1);
        p.kit = Classes.QUEEN.create(e.settings.classes(), e.motionTick); ((Queen)p.kit).brood = 3;
        e.classes.shoot(e, p);
        double expected = e.bullets.stream().mapToDouble(b -> b.damage).sum();
        // Place every emitted shot inside the boss to verify attribution independently of flight geometry.
        for (Engine.Bullet shot : e.bullets) { shot.x = e.body().x; shot.y = e.body().y; }
        e.leave(1); e.step(); defeat(e);
        assertEquals(Engine.round(expected), result(e, 1).damage());
        assertEquals(0, result(e, 2).damage());
    }

    @Test void cryoBurstAndNukeUseTheirOwnersRatherThanImpactIds() {
        Engine e = arena(); Engine.Player first = e.players.get(1);
        first.kit = Classes.CRYO.create(e.settings.classes(), e.motionTick); e.targets.primary().effects.stacks = 2;
        double burst = Engine.round(e.bossMaxHp() * .02);
        e.skill(1, e.epoch, "E", e.body().x, e.body().y);
        e.pickups.apply(e, e.players.get(2), Pickups.Kind.NUKE);
        e.pickups.nukes.getFirst().land = e.motionTick;
        e.leave(2); e.pickups.step(e);
        double nuke = Engine.round(e.bossMaxHp() * e.settings.pickupNukePercent() / 100);
        defeat(e);
        assertEquals(burst, result(e, 1).damage());
        assertEquals(nuke, result(e, 2).damage());
    }

    @Test void wavesKeepCountersAndRevivePlayersWhileLobbyAndNewMatchesResetTheRoster() {
        Engine e = arena();
        steps(e, 6); e.players.get(2).hp = 0;
        steps(e, 6);
        timur(e).phase = TimurEncounter.Phase.FINAL; timur(e).bruno.defeat(e); timur(e).bruno.hp = 0;
        e.damageBoss(Engine.HitBoss.TIMUR, 1e6, 1, 960, 540, 0, 0, 1);
        double damage = e.bossMaxHp();
        e.checkWaveClear(); e.frame(); chooseUpgrades(e);
        assertTrue(e.statistics.results().isEmpty());
        e.step(); finishCountdown(e); assertEquals(2, e.wave); assertTrue(e.players.get(2).alive());
        steps(e, 6); defeat(e);
        assertEquals(.3, result(e, 1).survivalSeconds(), 1e-9);
        assertEquals(.2, result(e, 2).survivalSeconds(), 1e-9);
        assertEquals(damage, result(e, 1).damage());
        e.leave(2); e.join(3, "Next fly"); EncounterTestSupport.startPlaying(e, 1);
        assertTrue(e.statistics.results().isEmpty());
        defeat(e);
        assertEquals(List.of(1, 3), e.statistics.results().stream().map(MatchStatistics.Result::id).toList());
        assertEquals(0, result(e, 1).damage());
        assertEquals(0, result(e, 1).survivalSeconds());
        e.lobby(1); assertTrue(e.statistics.results().isEmpty());
    }

    @Test void roomBroadcastDeliversIdenticalFrozenResultsToPlayersAndWaitingMembers() throws Exception {
        GameServer server = new GameServer(); server.shutdown();
        assertTrue(server.loop.awaitTermination(1, TimeUnit.SECONDS));
        GameServer.Room room = new GameServer.Room(); room.code = "ABCDEF"; room.engine = arena();
        room.engine.join(3, "Observer");
        var subscriptions = new ArrayList<reactor.core.Disposable>();
        List<List<Object>> messages = new ArrayList<>();
        try {
            for (int id : new int[] {1, 2, 3}) {
                GameServer.Peer peer = new GameServer.Peer(); peer.id = id; peer.room = room;
                room.peers.put(id, peer); List<Object> sent = new ArrayList<>(); messages.add(sent);
                subscriptions.add(peer.output.asFlux().subscribe(sent::add));
            }
            server.broadcast(room);
            assertTrue(server.json.readTree((String) messages.getFirst().getLast()).path("matchResults").isEmpty());
            steps(room.engine, 6); defeat(room.engine); server.broadcast(room);
            String json = (String) messages.getFirst().getLast();
            for (var sent : messages) assertEquals(json, sent.getLast());
            var results = server.json.readTree(json).path("matchResults");
            assertEquals(2, results.size()); assertEquals(.1, results.get(0).path("survivalSeconds").asDouble(), 1e-9);
            room.engine.selectClass(1, "QUEEN"); server.broadcast(room);
            assertEquals(results, server.json.readTree((String) messages.getFirst().getLast()).path("matchResults"));
        } finally { subscriptions.forEach(reactor.core.Disposable::dispose); }
    }
}
