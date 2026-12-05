package game;

import static game.EncounterTestSupport.*;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class WavesTest {
    private static void clear(Engine e) {
        e.body().hp = 0;
        if ((e.encounter instanceof KirillEncounter)) kirill(e).phase = Kirill.Phase.FINALE;
        else if (e.encounter instanceof TimurEncounter) { timur(e).phase = TimurEncounter.Phase.FINAL; timur(e).bruno.defeat(e); timur(e).bruno.hp = 0; }
        if (e.encounter instanceof MentorEncounter m) { m.phase = MentorEncounter.Phase.FINAL; m.assistantHp = 0; }
        if (e.encounter instanceof VladEncounter v) v.phase = VladEncounter.FINAL;
        e.checkWaveClear();
        assertTrue(e.waveCleared);
    }

    @Test void everyCycleContainsEveryBossOnceAndReshufflesWithoutGrowing() {
        for (int count : new int[] {1, 2, 3, 10}) {
            List<Encounters.Definition> bosses = new ArrayList<>();
            for (int i = 0; i < count; i++) bosses.add(training("BOSS_" + i));
            Waves waves = new Waves(bosses, new Random(73));
            Set<List<String>> orders = new HashSet<>();
            for (int cycle = 0; cycle < 100; cycle++) {
                List<String> order = new ArrayList<>();
                for (int i = 0; i < count; i++) order.add(waves.next().id());
                assertEquals(count, new HashSet<>(order).size());
                assertEquals(bosses.stream().map(Encounters.Definition::id).collect(java.util.stream.Collectors.toSet()), new HashSet<>(order));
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
        EncounterTestSupport.startPlaying(e, 1);
        Engine.Player waiting = e.join(3, "Waiting");
        for (int cycle = 0; cycle < 50; cycle++) {
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < Encounters.ALL.size(); i++) {
                assertTrue(seen.add(e.encounter.id()));
                host.hp = 1; host.stamina = 0; fallen.hp = 0;
                host.buff.flags = Pickups.ACCELERATION | Pickups.LAST_CHANCE | Pickups.REWIND;
                host.buff.ghostUntil = 500;
                e.spawn(1, 100, 100, 0, 100, 1, 0);
                if (e.encounter instanceof TimurEncounter fight) fight.rain.spawn(e, 100, 200, 0, 450);
                e.tick = 60; e.elapsed = (e.wave * 60) * Engine.DT;
                int oldEpoch = e.epoch, oldWave = e.wave;
                clear(e); e.frame(); chooseUpgrades(e); e.step(); finishCountdown(e);
                assertEquals(Engine.State.PLAYING, e.state);
                assertEquals(oldWave + 1, e.wave); assertEquals(oldEpoch + 1, e.epoch);
                assertEquals(oldWave, e.elapsed, 1e-8);
                assertEquals(0, e.tick); assertEquals(0, e.motionTick);
                assertEquals(Upgrades.maxHp(e, host), host.hp); assertEquals(Upgrades.maxHp(e, fallen), fallen.hp);
                assertEquals(Upgrades.stamina(e, host), host.stamina);
                assertEquals(Classes.QUEEN, fallen.kit.kind); assertEquals(1, ((Queen)fallen.kit).brood);
                assertEquals(7, host.buff.flags); assertEquals(0, host.buff.ghostUntil);
                assertTrue(e.bullets.isEmpty()); assertEquals(0, e.projectileCount()); assertTrue(e.pickups.drops.isEmpty()); assertTrue(e.pickups.nukes.isEmpty());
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
        EncounterTestSupport.startPlaying(e, 1);
        assertEquals(1, e.wave); assertEquals(0, e.elapsed);
        assertTrue(waiting.alive()); assertEquals(0, host.buff.flags);
    }

    @Test void intermediatePhasesDoNotClearWavesAndWipeTakesPriority() {
        Engine e = new Engine(List.of(Encounters.TIMUR)); e.join(1, "Host"); EncounterTestSupport.startPlaying(e, 1);
        timur(e).bruno.hp = 0; timur(e).bruno.phase = Bruno.Phase.COMPLETE;
        e.checkWaveClear(); assertFalse(e.waveCleared);
        e.body().hp = 0; timur(e).phase = TimurEncounter.Phase.ABSORPTION;
        e.checkWaveClear(); assertFalse(e.waveCleared);
        timur(e).phase = TimurEncounter.Phase.FINAL; e.players.get(1).hp = 0;
        e.checkWaveClear(); assertEquals(Engine.State.DEFEAT, e.state); assertEquals(1, e.wave);

        Engine kirill = new Engine(List.of(Encounters.KIRILL)); kirill.join(1, "Host"); EncounterTestSupport.startPlaying(kirill, 1);
        kirill.body().hp = 0; kirill(kirill).phase = Kirill.Phase.TRANSFORMATION;
        kirill.checkWaveClear(); assertFalse(kirill.waveCleared);
    }

    @Test void addingEncounterRulesRequiresNoWaveOrEngineBranch() {
        Engine e = new Engine(List.of(training("THIRD")));
        e.join(1, "Host"); EncounterTestSupport.startPlaying(e, 1);
        assertEquals("THIRD", e.encounter.id());
        e.body().hp = 0; e.checkWaveClear(); e.frame(); chooseUpgrades(e); e.step(); finishCountdown(e);
        assertEquals(2, e.wave); assertEquals("THIRD", e.encounter.id());
        assertEquals(e.bossMaxHp(), e.body().hp);
    }

    private static Encounters.Definition training(String id) {
        return new Encounters.Definition(id, () -> new TrainingEncounter(id));
    }
    private static final class TrainingEncounter implements BossEncounter {
        private final String id;
        private final Body body = new Body();
        TrainingEncounter(String id) { this.id = id; }
        public String id() { return id; }
        public Body body() { return body; }
        public double maxHp(Engine e) { return e.combat().timurHp(); }
        public Engine.HitBoss primaryBoss() { return Engine.HitBoss.TIMUR; }
        public void reset(Engine e) { }
        public void clear(Engine e) { }
        public boolean cinematic(Engine e) { return false; }
        public void advanceCutscene(Engine e) { }
        public boolean vulnerable(Engine e) { return e.body().hp > 0; }
        public boolean defeated(Engine e) { return e.body().hp <= 0; }
        public void step(Engine e) { }
        public Contact contact(Engine e, Engine.Bullet shot, double nx, double ny) {
            return new Contact(primaryBoss(), Double.POSITIVE_INFINITY);
        }
        public double damage(Engine e, Engine.HitBoss boss, double amount) { return 0; }
    }
}
