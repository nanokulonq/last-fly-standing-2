package game;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import static game.EncounterTestSupport.*;
import static game.KirillSettings.ticks;
import static org.junit.jupiter.api.Assertions.*;

class StunTest {
    private Engine arena(boolean kirill, String kind) throws Exception {
        var json = new ObjectMapper();
        ObjectNode settings = json.valueToTree(Settings.defaults());
        settings.put("playerHp", 1000).put("bossHp", 100000).put("bossSpeed", 0);
        ((ObjectNode) settings.get("classes")).put("cryoFreezeDamagePercent", 0);
        Engine e = new Engine(List.of(kirill ? Encounters.KIRILL : Encounters.TIMUR));
        e.settings = json.treeToValue(settings, Settings.class);
        e.join(1, "Caster"); e.join(2, "Peer"); e.selectClass(1, kind); EncounterTestSupport.startPlaying(e, 1);
        for (var p : e.players.values()) { p.x = p.beforeX = 1800; p.y = p.beforeY = 900; }
        e.pickups.nextHeart = e.pickups.nextUpgrade = 1e9;
        if (!kirill) { timur(e).rain.nextSpawn = 1e9; timur(e).bossCooldown = 1e9; }
        return e;
    }

    private void stun(Engine e, CombatTarget target, String source) {
        var p = e.players.get(1);
        if (source.equals("CRYO")) {
            target.effects.stacks = 10;
            e.skill(1, e.epoch, "E", 0, 0);
        } else if (source.equals("BLINK")) {
            e.skill(1, e.epoch, "Q", target.x(), target.y());
        } else {
            p.x = p.beforeX = target.x(); p.y = p.beforeY = target.y();
            ((Volt) p.kit).stacks = e.settings.classes().voltDischargeCost();
            Classes.hurt(e, p, 1);
            e.classes.flushReactions(e);
        }
        assertFalse(e.targets.canAct(target));
    }

    @Test void allSourcesCancelBrunoPreparationAndFiringAndCooldownRunsThroughStun() throws Exception {
        for (String source : List.of("CRYO", "BLINK", "PASSIVE")) {
            for (Bruno.Phase phase : List.of(Bruno.Phase.APPROACH, Bruno.Phase.WARNING, Bruno.Phase.FIRING)) {
                Engine e = arena(false, source.equals("CRYO") ? "CRYO" : "VOLT");
                var b = timur(e).bruno; b.phase = phase; b.target = 2; b.strikeLocked = true; b.x = 500;
                stun(e, e.targets.get(Engine.HitBoss.BRUNO), source);
                assertEquals(Bruno.Phase.COOLDOWN, b.phase); assertEquals(0, b.target); assertFalse(b.strikeLocked);
                double hp = e.players.get(2).hp;
                int ready = source.equals("CRYO") ? 300 : 120;
                for (int i = 0; i < ready - 1; i++) {
                    double before = b.x; e.step();
                    assertTrue(Math.abs(b.x - before) <= 5 + 1e-9); // No jump from an interrupted approach.
                }
                assertEquals(Bruno.Phase.COOLDOWN, b.phase); assertEquals(hp, e.players.get(2).hp);
                e.step(); assertEquals(Bruno.Phase.WARNING, b.phase);
            }
        }
    }

    @Test void allSourcesCancelEveryTonguePhaseAndKickWithoutResumingDisplacement() throws Exception {
        for (String source : List.of("CRYO", "BLINK", "PASSIVE")) {
            for (var phase : List.of(TimurEncounter.TonguePhase.WARNING, TimurEncounter.TonguePhase.EXTENDING,
                    TimurEncounter.TonguePhase.CHASING, TimurEncounter.TonguePhase.RETRACTING)) {
                Engine e = arena(false, source.equals("CRYO") ? "CRYO" : "VOLT");
                var fight = timur(e); fight.tonguePhase = phase; fight.target = 2; fight.attackId = 7;
                fight.kickCooldown = .8; fight.kickLeft = true;
                var peer = e.players.get(2); peer.forcedUntil = 500; peer.forcedVx = 100;
                stun(e, e.targets.primary(), source);
                assertEquals(TimurEncounter.TonguePhase.IDLE, fight.tonguePhase);
                assertEquals(0, fight.target); assertEquals(0, fight.kickCooldown); assertFalse(fight.kickLeft);
                assertEquals(0, peer.forcedUntil); assertEquals(ticks(e.settings.tongueCooldown()), fight.tongueReadyAt);
                assertEquals(60, fight.kickReadyAt);
                double hp = peer.hp;
                for (int i = 0; i < 59; i++) e.step();
                assertEquals(7, fight.attackId); assertEquals(hp, peer.hp);
                assertEquals(TimurEncounter.TonguePhase.IDLE, fight.tonguePhase);
                // The old attack never returns; a new one gets a new identity after both gates expire.
                int ready = Math.max(source.equals("CRYO") ? 300 : 60, fight.tongueReadyAt);
                while (e.motionTick < ready) e.step();
                assertEquals(8, fight.attackId); assertEquals(TimurEncounter.TonguePhase.WARNING, fight.tonguePhase);
            }
        }
    }

    @Test void kirillWindupAndActiveBookAreCancelledWithMotionClockCooldownAndPhasePause() throws Exception {
        for (String source : List.of("CRYO", "BLINK", "PASSIVE")) {
            for (int attackTick : new int[]{1, ticks(Settings.defaults().kirill().bookWindup()) + 1}) {
                Engine e = arena(true, source.equals("CRYO") ? "CRYO" : "VOLT");
                var k = kirill(e); k.bookTick = attackTick; k.chaseTarget = 2; k.bookAngle = 1;
                stun(e, e.targets.primary(), source);
                assertEquals(0, k.bookTick); assertEquals(0, k.chaseTarget); assertEquals(0, k.bookAngle);
                assertEquals(ticks(e.settings.kirill().bookCooldown()), k.bookReadyAt);
                e.players.get(1).x = e.players.get(1).beforeX = 1800;
                e.players.get(1).y = e.players.get(1).beforeY = 900;
                int until = source.equals("CRYO") ? 300 : 60;
                for (int i = 0; i < until - 1; i++) e.step();
                assertEquals(until - 1, k.started); assertEquals(0, k.bookTick);
                assertEquals(k.bookReadyAt, ticks(e.settings.kirill().bookCooldown()));
                e.step(); assertEquals(0, k.bookTick); // No old swing; players are outside trigger range.
            }
        }
    }

    @Test void partialFreezeAndMistDoNotInterruptOrBlockActions() throws Exception {
        Engine e = arena(false, "CRYO"); var fight = timur(e);
        fight.tonguePhase = TimurEncounter.TonguePhase.WARNING;
        e.skill(1, e.epoch, "Q", e.body().x, e.body().y);
        assertTrue(e.targets.canAct(e.targets.primary()));
        assertEquals(TimurEncounter.TonguePhase.WARNING, fight.tonguePhase);
        e.targets.primary().effects.stacks = 9;
        e.skill(1, e.epoch, "E", 0, 0);
        assertTrue(e.targets.canAct(e.targets.primary()));
        assertEquals(TimurEncounter.TonguePhase.WARNING, fight.tonguePhase);
        assertTrue(e.classes.scale(e, e.targets.primary()) > 0);
    }

    @Test void overlappingSourcesRefreshIndependentlyAndNeverRestartInterruptedCooldown() throws Exception {
        Engine e = arena(false, "VOLT"); var fight = timur(e); var t = e.targets.primary();
        fight.tonguePhase = TimurEncounter.TonguePhase.WARNING;
        t.stun(0, 60); e.targets.flushInterruptions(); int ready = fight.tongueReadyAt;
        e.motionTick = 30; t.freeze(30, 1, 330); e.targets.flushInterruptions();
        e.motionTick = 50; t.stun(50, 110); e.targets.flushInterruptions();
        assertEquals(ready, fight.tongueReadyAt); assertEquals(110, t.effects.stunUntil);
        e.motionTick = 110; assertFalse(e.targets.canAct(t));
        t.freeze(110, .4, 410); e.targets.flushInterruptions(); // A weaker E cannot cancel an earlier full freeze.
        assertEquals(ready, fight.tongueReadyAt);
        e.motionTick = 329; assertFalse(e.targets.canAct(t));
        e.motionTick = 330; assertTrue(e.targets.canAct(t)); assertEquals(.6, e.classes.scale(e, t), 1e-9);
        t.freeze(330, 1, 630); e.targets.flushInterruptions();
        e.motionTick = 600; t.stun(600, 660); e.targets.flushInterruptions();
        e.motionTick = 630; assertFalse(e.targets.canAct(t));
        e.motionTick = 660; assertTrue(e.targets.canAct(t));
    }

    @Test void stunnedTimurDoesNotCaptureButCapturedAndFreeTapeKeepTheirSimulationAndSparseDeltas() throws Exception {
        Engine e = arena(false, "CRYO"); var rain = timur(e).rain;
        var captured = rain.spawn(e, e.body().x, e.body().y, 0, 600); captured.mode = 1;
        var free = rain.spawn(e, e.body().x, e.body().y + 60, 0, 60);
        var distant = rain.spawn(e, 200, 200, 0, 60);
        e.targets.primary().freeze(0, 1, 300); e.targets.flushInterruptions();
        double x = free.x[0], dx = distant.x[0];
        e.step(); assertEquals(0, free.mode); assertEquals(x + 1, free.x[0]); assertEquals(dx + 1, distant.x[0]);
        for (int i = 0; i < 150; i++) { e.step(); e.frame(); }
        assertFalse(rain.arrows.contains(captured)); assertTrue(rain.swallowedTick > 0);
        assertEquals(0, free.mode); assertEquals(0, distant.mode);
        assertEquals(20, rain.frameBytes(false)); // Announced free tapes need no updates.
    }

    private KirillHazards.Flight question(Engine e) {
        var f = new KirillHazards.Flight(); f.id = 999; f.kind = KirillHazards.Kind.QUESTION;
        f.x = e.body().x; f.y = e.body().y; f.vx = 365; f.until = 10000;
        kirill(e).hazards.flights.add(f); return f;
    }

    @Test void kirillCannotAbsorbMumbleOrThrowWhileIndependentFlightsAndCoconutsContinue() throws Exception {
        for (var phase : List.of(Kirill.Phase.PREPARATION, Kirill.Phase.INTERVIEW, Kirill.Phase.FINAL)) {
            Engine e = arena(true, "CRYO"); var k = kirill(e); k.phase = phase;
            e.targets.primary().freeze(0, 1, 300); e.targets.flushInterruptions();
            var f = question(e); double x = f.x;
            var coconut = k.hazards.spawnCoconut(e, 200, 400);
            coconut.y = coconut.stopY; coconut.kind = KirillHazards.Kind.CRACKING; coconut.until = 1;
            coconut.mock = true;
            e.step(); assertTrue(k.hazards.flights.contains(f)); assertEquals(KirillHazards.Kind.QUESTION, f.kind);
            assertEquals(x + 365 * Engine.DT, f.x, 1e-9); assertEquals(0, k.embarrassedUntil);
            assertFalse(k.hazards.flights.contains(coconut));
            assertTrue(k.hazards.flights.stream().noneMatch(flight -> flight.kind == KirillHazards.Kind.KEYBOARD || flight.kind == KirillHazards.Kind.MUMBLE));
            k.hazards.clear(); // Isolate solid-body contact from the independently damaging question.
            var peer = e.players.get(2); peer.x = peer.beforeX = e.body().x; peer.y = peer.beforeY = e.body().y;
            double hp = peer.hp; e.step(); assertEquals(hp, peer.hp);
            assertTrue(Math.hypot(peer.x - e.body().x, peer.y - e.body().y) > 20);
        }
    }

    @Test void reactiveStunDuringAttackTraversalStopsLaterVictimsAndCannotResumeOldAttack() throws Exception {
        for (boolean kirill : new boolean[]{false, true}) {
            Engine e = arena(kirill, "VOLT"); var first = e.players.get(1); var second = e.players.get(2);
            first.x = first.beforeX = second.x = second.beforeX = e.body().x + 80;
            first.y = first.beforeY = second.y = second.beforeY = e.body().y;
            ((Volt) first.kit).stacks = 2; double hp = second.hp;
            if (kirill) {
                kirill(e).bookTick = ticks(e.settings.kirill().bookWindup());
                kirill(e).bookAngle = 0;
            } else {
                timur(e).tonguePhase = TimurEncounter.TonguePhase.CHASING;
                timur(e).target = 1; timur(e).tipX = first.x; timur(e).tipY = first.y;
                timur(e).tongueStarted = e.tick;
            }
            assertDoesNotThrow(e::step); assertTrue(first.hp < 1000); assertEquals(hp, second.hp);
            assertFalse(e.targets.canAct(e.targets.primary()));
            if (kirill) assertEquals(0, kirill(e).bookTick);
            else assertEquals(TimurEncounter.TonguePhase.IDLE, timur(e).tonguePhase);
        }
    }

    @Test void pendingInterruptionsAreBoundToStageAndResetAtLifecycleBoundaries() throws Exception {
        Engine e = arena(false, "VOLT"); var fight = timur(e); var t = e.targets.primary();
        fight.tonguePhase = TimurEncounter.TonguePhase.WARNING; t.stun(0, 100);
        t.nextStage(); fight.resetTongue(e); fight.bossCooldown = 7;
        e.targets.flushInterruptions(); assertEquals(7, fight.bossCooldown); assertFalse(t.canAct(0));
        e.targets.resetEffects(); assertTrue(t.canAct(0));
        t.stun(0, 100); e.targets.resetEffects(); e.targets.flushInterruptions(); assertEquals(7, fight.bossCooldown);
        e.state = Engine.State.DEFEAT; EncounterTestSupport.startPlaying(e, 1);
        assertNotSame(t, e.targets.primary()); assertTrue(e.targets.canAct(e.targets.primary()));
    }

    @Test void reactiveLaserAndKickStunsStopTheCurrentTraversalBeforeLaterVictims() throws Exception {
        for (boolean laser : new boolean[]{false, true}) {
            Engine e = arena(false, "VOLT"); var first = e.players.get(1); var second = e.players.get(2);
            var fight = timur(e);
            if (laser) {
                fight.bruno.phase = Bruno.Phase.FIRING;
                fight.bruno.leftAngle = fight.bruno.rightAngle = Math.PI / 2;
                first.x = second.x = fight.bruno.x - Bruno.EYE_X; first.y = second.y = Bruno.Y + 100;
            } else {
                first.x = second.x = e.body().x + 80; first.y = second.y = e.body().y;
            }
            first.beforeX = first.x; first.beforeY = first.y; second.beforeX = second.x; second.beforeY = second.y;
            ((Volt)first.kit).stacks = 2;
            assertDoesNotThrow(e::step); assertTrue(first.hp < 1000); assertEquals(1000, second.hp);
            if (laser) assertEquals(Bruno.Phase.COOLDOWN, fight.bruno.phase);
            else { assertEquals(0, fight.kickCooldown); assertEquals(0, first.forcedUntil); }
        }
    }

    @Test void transformationDropsPendingInterruptionAndKeepsVoltDeadlineAcrossPausedMotion() throws Exception {
        Engine e = arena(true, "VOLT"); var t = e.targets.primary(); var k = kirill(e);
        k.bookTick = 5; t.stun(e.motionTick, 100);
        e.encounter.damage(e, Engine.HitBoss.KIRILL, e.body().hp);
        assertTrue(e.cinematic()); e.classes.flushReactions(e);
        assertEquals(0, k.bookReadyAt); assertEquals(0, k.bookTick);
        for (int i = 0; i < ticks(e.settings.kirill().transformationDuration()); i++) e.step();
        assertEquals(Kirill.Phase.FINAL, k.phase); assertEquals(0, e.motionTick);
        assertFalse(e.targets.canAct(t)); assertEquals(100, t.effects.stunUntil);
        double x = e.body().x; e.step(); assertEquals(x, e.body().x);
    }

    @Test void cancellationUsesExistingAttackRecordsAndKeepsIceAndElectricalPresentationSeparate() throws Exception {
        Engine e = arena(false, "CRYO"); var fight = timur(e);
        fight.tonguePhase = TimurEncounter.TonguePhase.CHASING; fight.kickCooldown = .9;
        stun(e, e.targets.primary(), "CRYO");
        var out = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN); fight.attackFrame(e, out);
        assertEquals(0, out.getInt(0)); assertEquals(0, out.getInt(8));
        assertEquals(0, e.classes.volt.frameBytes(e, true));
        assertEquals(1, e.targets.primary().effects.freezePower); assertEquals(0, e.targets.primary().effects.stunUntil);
        Engine k = arena(true, "VOLT"); kirill(k).bookTick = 1;
        stun(k, k.targets.primary(), "BLINK");
        var bytes = ByteBuffer.wrap(k.snapshotFrame()).order(ByteOrder.LITTLE_ENDIAN);
        int section = -1; for (int i = 0; i <= bytes.limit() - 4; i++) if (bytes.getInt(i) == Kirill.MAGIC) { section = i; break; }
        assertTrue(section > 0); assertEquals(0, bytes.getInt(section + 16));
        assertEquals(0, k.targets.primary().effects.freezeUntil);
    }
}
