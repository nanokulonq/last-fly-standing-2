package game;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class WavesTest {
    private static void clear(Engine e) {
        e.bossHp = 0;
        if (e.kirillRound()) e.kirill.phase = Kirill.Phase.FINAL;
        else { e.phase = Engine.Phase.FINAL; e.bruno.defeat(e); e.bruno.hp = 0; }
        e.checkWaveClear();
        assertTrue(e.waveCleared);
    }

    @Test void everyCycleContainsEveryBossOnceAndReshufflesWithoutGrowing() {
        for (int count : new int[] {1, 2, 3, 10}) {
            List<BossEncounter> bosses = new ArrayList<>();
            for (int i = 0; i < count; i++) bosses.add(new TrainingEncounter("BOSS_" + i));
            Waves waves = new Waves(bosses, new Random(73));
            Set<List<String>> orders = new HashSet<>();
            for (int cycle = 0; cycle < 100; cycle++) {
                List<String> order = new ArrayList<>();
                for (int i = 0; i < count; i++) order.add(waves.next().id());
                assertEquals(count, new HashSet<>(order).size());
                assertEquals(bosses.stream().map(BossEncounter::id).collect(java.util.stream.Collectors.toSet()), new HashSet<>(order));
                orders.add(order);
            }
            if (count > 1) assertTrue(orders.size() > 1);
            waves.reset();
            assertNotNull(waves.next());
        }
        assertThrows(IllegalArgumentException.class, () -> new Waves(List.of(), new Random()));
        assertThrows(IllegalArgumentException.class, () -> new Waves(List.of(Encounters.TIMUR, Encounters.TIMUR), new Random()));
    }

    @Test void realBossesCycleForeverAndReviveOnlyMatchParticipants() {
        Engine e = new Engine(Encounters.ALL, new Random(4));
        Engine.Player host = e.join(1, "Host"), fallen = e.join(2, "Fallen");
        e.selectClass(2, "QUEEN");
        e.start(1);
        Engine.Player waiting = e.join(3, "Waiting");
        for (int cycle = 0; cycle < 50; cycle++) {
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < Encounters.ALL.size(); i++) {
                assertTrue(seen.add(e.encounter.id()));
                host.hp = 1; host.stamina = 0; fallen.hp = 0;
                host.buff.flags = Pickups.ACCELERATION | Pickups.LAST_CHANCE | Pickups.REWIND;
                host.buff.ghostUntil = 500;
                e.spawn(1, 100, 100, 0, 100, 1, 0);
                e.rain.spawn(e, 100, 200, 0, 450);
                e.tick = 60; e.elapsed = (e.wave * 60) * Engine.DT;
                int oldEpoch = e.epoch, oldWave = e.wave;
                clear(e); e.frame(); e.step();
                assertEquals(Engine.State.PLAYING, e.state);
                assertEquals(oldWave + 1, e.wave); assertEquals(oldEpoch + 1, e.epoch);
                assertEquals(oldWave, e.elapsed, 1e-8);
                assertEquals(0, e.tick); assertEquals(0, e.motionTick);
                assertEquals(e.settings.playerHp(), host.hp); assertEquals(e.settings.playerHp(), fallen.hp);
                assertEquals(e.settings.playerStamina(), host.stamina);
                assertEquals(Classes.Kind.QUEEN, fallen.kit.kind); assertEquals(1, fallen.kit.brood);
                assertEquals(7, host.buff.flags); assertEquals(0, host.buff.ghostUntil);
                assertTrue(e.bullets.isEmpty()); assertTrue(e.rain.arrows.isEmpty());
                assertEquals(0, e.turnstiles.size()); assertTrue(e.pickups.drops.isEmpty()); assertTrue(e.pickups.nukes.isEmpty());
                assertFalse(waiting.inRound); assertFalse(waiting.alive());
                e.input(1, oldEpoch, 500, 1, 0, 0, 0, true, true);
                assertEquals(0, host.sequence); assertFalse(host.fire); assertFalse(host.dashRequested);
            }
        }
        assertTrue(e.allocatedBullets <= 1, "Waves reuse the projectile pool");
        host.hp = fallen.hp = 0; e.step();
        assertEquals(Engine.State.DEFEAT, e.state);
        int reached = e.wave; double duration = e.elapsed;
        e.step(); assertEquals(reached, e.wave); assertEquals(duration, e.elapsed);
        e.start(1);
        assertEquals(1, e.wave); assertEquals(0, e.elapsed);
        assertTrue(waiting.alive()); assertEquals(0, host.buff.flags);
    }

    @Test void intermediatePhasesDoNotClearWavesAndWipeTakesPriority() {
        Engine e = new Engine(List.of(Encounters.TIMUR)); e.join(1, "Host"); e.start(1);
        e.bruno.hp = 0; e.bruno.phase = Bruno.Phase.COMPLETE;
        e.checkWaveClear(); assertFalse(e.waveCleared);
        e.bossHp = 0; e.phase = Engine.Phase.ABSORPTION;
        e.checkWaveClear(); assertFalse(e.waveCleared);
        e.phase = Engine.Phase.FINAL; e.players.get(1).hp = 0;
        e.checkWaveClear(); assertEquals(Engine.State.DEFEAT, e.state); assertEquals(1, e.wave);

        Engine kirill = new Engine(List.of(Encounters.KIRILL)); kirill.join(1, "Host"); kirill.start(1);
        kirill.bossHp = 0; kirill.kirill.phase = Kirill.Phase.TRANSFORMATION;
        kirill.checkWaveClear(); assertFalse(kirill.waveCleared);
    }

    @Test void addingEncounterRulesRequiresNoWaveOrEngineBranch() {
        Engine e = new Engine(List.of(new TrainingEncounter("THIRD")));
        e.join(1, "Host"); e.start(1);
        assertEquals("THIRD", e.encounter.id());
        e.bossHp = 0; e.checkWaveClear(); e.frame(); e.step();
        assertEquals(2, e.wave); assertEquals("THIRD", e.encounter.id());
        assertEquals(e.settings.bossHp(), e.bossHp);
    }

    private record TrainingEncounter(String id) implements BossEncounter {
        public Engine.HitBoss primaryBoss() { return Engine.HitBoss.TIMUR; }
        public void reset(Engine e) { }
        public void clear(Engine e) { }
        public boolean cinematic(Engine e) { return false; }
        public void advanceCutscene(Engine e) { }
        public boolean vulnerable(Engine e) { return e.bossHp > 0; }
        public boolean defeated(Engine e) { return e.bossHp <= 0; }
        public void step(Engine e, double oldX, double oldY, double oldBrunoX) { }
        public Contact contact(Engine e, Engine.Bullet shot, double nx, double ny, double oldX, double oldY, double oldBrunoX) {
            return new Contact(primaryBoss(), Double.POSITIVE_INFINITY);
        }
        public double damage(Engine e, Engine.HitBoss boss, double amount) { return 0; }
    }
}
