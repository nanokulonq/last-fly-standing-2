package game;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.ByteBuffer;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MentorTest {
    private Engine arena(String patch, int players) throws Exception {
        Engine e = new Engine(List.of(Encounters.MENTOR));
        ObjectMapper mapper = new ObjectMapper();
        e.settings = SettingsPatch.read(mapper, mapper.readTree(patch), e.settings);
        for (int id = 1; id <= players; id++) e.join(id, "Player " + id);
        e.selectMatch(1, "BOSS", "MENTOR"); EncounterTestSupport.startPlaying(e, 1);
        e.pickups.nextHeart = e.pickups.nextUpgrade = 1e9;
        for (Engine.Player p : e.players.values()) { p.invulnerableUntil = 0; p.hp = 1000; p.beforeX = p.x; p.beforeY = p.y; }
        return e;
    }
    private MentorEncounter mentor(Engine e) { return (MentorEncounter)e.encounter; }
    private void steps(Engine e, int count) { for (int i = 0; i < count; i++) e.step(); }
    private void position(Engine.Player p, double x, double y) { p.beforeX = p.x = x; p.beforeY = p.y = y; }

    @Test void auraTracksIndependentDamageIntervalsForAFullRoom() throws Exception {
        Engine e = arena("{\"mentorSpeed\":0,\"mentorBeamCooldown\":60,\"mentorTorpedoInterval\":60}", Engine.MAX_PLAYERS);
        for (var p : e.players.values()) position(p, e.body().x, e.body().y);
        e.step(); e.step();
        for (var p : e.players.values()) assertEquals(999, p.hp);
    }

    @Test void beamsProjectThenFireForFiveSecondsAndCooldownOnlyAfterCompletion() throws Exception {
        Engine e = arena("{\"mentorSpeed\":0,\"mentorAuraRadius\":0,\"mentorTorpedoInterval\":60}", 1);
        MentorEncounter m = mentor(e); m.beamAxis = 0;
        Engine.Player p = e.players.get(1); position(p, 100, ArenaBounds.HEIGHT / 2.0);
        steps(e, 59); assertEquals(1, m.beamPhase); assertEquals(1000, p.hp);
        e.step(); assertEquals(2, m.beamPhase); assertEquals(999, p.hp);
        steps(e, 29); assertEquals(999, p.hp); e.step(); assertEquals(998, p.hp);
        steps(e, 269); assertEquals(2, m.beamPhase); e.step(); assertEquals(0, m.beamPhase);
        double hp = p.hp; steps(e, 179); assertEquals(0, m.beamPhase); assertEquals(hp, p.hp);
        e.step(); assertEquals(1, m.beamPhase); steps(e, 59); assertEquals(1, m.beamPhase); e.step(); assertEquals(2, m.beamPhase);
    }
    @Test void bothBeamAxesCatchACompleteCrossingAndShareTheirHitInterval() throws Exception {
        for (int axis = 0; axis <= 1; axis++) {
            Engine e = arena("{\"mentorSpeed\":0,\"mentorAuraRadius\":0,\"mentorTorpedoInterval\":60}", 1);
            MentorEncounter m = mentor(e); m.beamAxis = axis; m.beamPhase = 2;
            Engine.Player p = e.players.get(1);
            p.beforeX = p.beforeY = 100;
            p.x = axis == 0 ? 100 : ArenaBounds.WIDTH - 100;
            p.y = axis == 0 ? ArenaBounds.HEIGHT - 100 : 100;
            m.step(e); assertEquals(999, p.hp);
            m.step(e); assertEquals(999, p.hp);
            p.invulnerableUntil = 100; steps(e, 60); assertEquals(999, p.hp);
        }
    }
    @Test void volleyTargetsEveryLivingParticipantAndRadialThresholdsCannotBeSkipped() throws Exception {
        Engine e = arena("{\"mentorSpeed\":0,\"mentorAuraRadius\":0}", 3);
        Engine.Player dead = e.players.get(3); dead.hp = 0;
        steps(e, 179); assertEquals(0, mentor(e).torpedoes.size()); e.step();
        assertEquals(2, mentor(e).torpedoes.size());
        assertEquals(List.of(1, 2), mentor(e).torpedoes.flights.stream().map(f -> f.target).toList());
        MentorEncounter m = mentor(e); m.torpedoes.clear();
        double max = e.bossMaxHp(); m.damage(e, e.primaryBoss(), max * .61); m.step(e);
        assertEquals(24, m.torpedoes.size());
        assertTrue(m.torpedoes.flights.stream().allMatch(f -> f.target == 0));
        m.step(e); assertEquals(24, m.torpedoes.size());
        m.damage(e, e.primaryBoss(), max * .2); m.step(e); assertEquals(32, m.torpedoes.size());
    }
    @Test void torpedoTurnsGraduallyHitsTheFirstBystanderAndDisappears() throws Exception {
        Engine e = arena("{\"mentorSpeed\":0,\"mentorAuraRadius\":0}", 2);
        MentorTorpedoes t = mentor(e).torpedoes;
        position(e.players.get(1), e.body().x + 400, e.body().y + 400);
        position(e.players.get(2), e.body().x + 30, e.body().y);
        t.spawn(e, 0, 1); t.step(e);
        assertEquals(0, t.size()); assertEquals(1000, e.players.get(1).hp); assertEquals(999, e.players.get(2).hp);
        position(e.players.get(2), 100, 100); t.spawn(e, 0, 1); t.step(e);
        assertEquals(.65 * Engine.DT, t.flights.getFirst().angle, 1e-9);
        e.players.get(1).hp = 0; double angle = t.flights.getFirst().angle; t.step(e); assertEquals(angle, t.flights.getFirst().angle);
    }
    @Test void auraHitsImmediatelyOnSweptEntryThenEveryHalfSecondAndHonorsStun() throws Exception {
        Engine e = arena("{\"mentorSpeed\":0,\"mentorTorpedoInterval\":60}", 1);
        MentorEncounter m = mentor(e); m.beamPhase = 0;
        Engine.Player p = e.players.get(1);
        p.beforeX = e.body().x - 450; p.x = e.body().x + 450; p.beforeY = p.y = e.body().y;
        m.step(e); assertEquals(999, p.hp);
        position(p, e.body().x, e.body().y); steps(e, 29); assertEquals(999, p.hp); e.step(); assertEquals(998, p.hp);
        e.targets.primary().stun(e.motionTick, e.motionTick + 120); e.classes.flushReactions(e);
        double hp = p.hp; steps(e, 60); assertEquals(hp, p.hp);
    }
    @Test void snapshotPreservesPendingFlightsAndMoneyAndBroadcastConsumesOnlyDeltas() throws Exception {
        Engine e = arena("{\"mentorSpeed\":0}", 1);
        MentorEncounter m = mentor(e); position(e.players.get(1), e.body().x, e.body().y); m.step(e);
        m.torpedoes.spawn(e, 0, 1);
        byte[] snapshot = e.snapshotFrame(true);
        assertArrayEquals(snapshot, e.snapshotFrame(true));
        ByteBuffer s = FrameSectionsTest.section(snapshot, FrameSections.MENTOR);
        assertEquals(1, s.getInt(24)); assertEquals(1, s.getInt(28)); assertEquals(0, s.getInt(68));
        ByteBuffer delta = FrameSectionsTest.section(e.frame(true), FrameSections.MENTOR);
        assertEquals(1, delta.getInt(68));
        ByteBuffer next = FrameSectionsTest.section(e.frame(true), FrameSections.MENTOR);
        assertEquals(0, next.getInt(28)); assertEquals(0, next.getInt(36));
    }
    @Test void independentHazardsSurviveStunButDischargeClearsTorpedoesAndRestartReusesPools() throws Exception {
        Engine e = arena("{\"mentorSpeed\":0,\"mentorAuraRadius\":0}", 1);
        MentorEncounter m = mentor(e); m.beamPhase = 2;
        m.torpedoes.spawn(e, 0, 1); var flight = m.torpedoes.flights.getFirst();
        e.targets.primary().stun(0, 600); e.classes.flushReactions(e); e.step();
        assertEquals(2, m.beamPhase); assertTrue(flight.x > e.body().x);
        e.hazards.affectArea(e, flight.x, flight.y, 100, ArenaHazards.RemovalCause.DISCHARGE); assertEquals(0, m.torpedoes.size());
        for (int i = 0; i < 200; i++) m.torpedoes.spawn(e, 0, 0); assertEquals(MentorTorpedoes.CAP, m.torpedoes.size());
        e.finish(Engine.State.DEFEAT); assertEquals(0, e.projectileCount()); EncounterTestSupport.startPlaying(e, 1);
        assertSame(m, e.encounter); assertEquals(1, m.beamPhase); assertEquals(150, e.body().hp);
        m.torpedoes.spawn(e, 0, 1); assertEquals(1, m.torpedoes.flights.getFirst().id);
    }
    @Test void movementMirrorsFacingAndWaveValuesUseSharedScaling() throws Exception {
        Engine e = arena("{}", 2); MentorEncounter m = mentor(e);
        position(e.players.get(1), e.body().x - 400, e.body().y); position(e.players.get(2), 100, 100);
        double x = e.body().x; e.step(); assertTrue(e.body().x < x); assertEquals(-1, m.facing); assertTrue(m.walkTime > 0);
        assertEquals(300, e.bossMaxHp()); e.wave = 2; assertEquals(330, e.bossMaxHp());
        assertEquals(1.1, e.combat().mentorAura()); assertEquals(1.1, e.combat().mentorTorpedo()); assertEquals(1.1, e.combat().mentorBeam());
    }
    @Test void thresholdReactionsWaitThroughStunAndTorpedoesRespectProtectionAndSlowTime() throws Exception {
        Engine e = arena("{\"mentorSpeed\":0,\"mentorAuraRadius\":0}", 1);
        MentorEncounter m = mentor(e);
        e.targets.primary().stun(0, 60); m.damage(e, e.primaryBoss(), 30); e.classes.flushReactions(e);
        steps(e, 59); assertEquals(0, m.torpedoes.size()); e.step(); assertEquals(8, m.torpedoes.size());
        assertEquals(8, m.torpedoes.flights.stream().map(f -> Math.round(f.angle * 1e6)).distinct().count());
        m.torpedoes.clear();
        Engine.Player p = e.players.get(1); position(p, e.body().x + 30, e.body().y); p.invulnerableUntil = 1000;
        double health = p.hp;
        m.torpedoes.spawn(e, 0, 0); var f = m.torpedoes.flights.getFirst();
        double x = f.x; e.pickups.slowUntil = 1000; m.torpedoes.step(e);
        assertEquals(1, m.torpedoes.size()); assertEquals(health, p.hp);
        assertEquals(x + e.settings.mentorTorpedoSpeed() * Engine.DT / 2, f.x, 1e-9);
    }
    @Test void stunPausesAnIdleVolleyCooldownWithoutRestartingIt() throws Exception {
        Engine e = arena("{\"mentorSpeed\":0,\"mentorAuraRadius\":0}", 1);
        steps(e, 170);
        e.targets.primary().stun(e.motionTick, e.motionTick + 61); e.classes.flushReactions(e);
        steps(e, 60); assertEquals(0, mentor(e).torpedoes.size());
        steps(e, 9); assertEquals(0, mentor(e).torpedoes.size()); e.step(); assertEquals(1, mentor(e).torpedoes.size());
    }
    @Test void sevenBeamsUseOnlyTheSelectedAxisAndShareOneDamageInterval() throws Exception {
        for (int axis = 0; axis < 2; axis++) for (int i = 1; i <= 7; i++) {
            Engine e = arena("{\"mentorSpeed\":0,\"mentorAuraRadius\":0,\"mentorTorpedoInterval\":60}", 1);
            MentorEncounter m = mentor(e); m.beamAxis = axis; m.beamPhase = 2;
            Engine.Player p = e.players.get(1);
            position(p, axis == 0 ? ArenaBounds.WIDTH * i / 8.0 : 100, axis == 0 ? 100 : ArenaBounds.HEIGHT * i / 8.0);
            m.step(e); assertEquals(1000, p.hp, "The other orientation must remain harmless");
            position(p, axis == 0 ? 100 : ArenaBounds.WIDTH * i / 8.0, axis == 0 ? ArenaBounds.HEIGHT * i / 8.0 : 100);
            m.step(e); assertEquals(999, p.hp, "Every beam on the selected axis must be active");
            position(p, ArenaBounds.CENTER_X, ArenaBounds.CENTER_Y);
            m.step(e); assertEquals(999, p.hp, "Moving to another beam cannot bypass the shared hit interval");
        }
        Engine e = arena("{\"mentorSpeed\":0,\"mentorAuraRadius\":0}", 1);
        mentor(e).beamPhase = 2; position(e.players.get(1), ArenaBounds.CENTER_X, ArenaBounds.CENTER_Y);
        mentor(e).step(e); assertEquals(999, e.players.get(1).hp);
    }
    @Test void flySizedTorpedoHitsAtItsNewEdgeAndExpiresAfterTwentySeconds() throws Exception {
        Engine e = arena("{\"mentorSpeed\":0,\"mentorAuraRadius\":0,\"mentorTorpedoSpeed\":10}", 1);
        MentorTorpedoes t = mentor(e).torpedoes;
        position(e.players.get(1), e.body().x, e.body().y + 38);
        t.spawn(e, 0, 0); t.step(e); assertEquals(999, e.players.get(1).hp); assertEquals(0, t.size());
        position(e.players.get(1), 100, 100); t.spawn(e, 0, 0);
        for (int i = 0; i < 1199; i++) t.step(e);
        assertEquals(1, t.size()); t.step(e); assertEquals(0, t.size());
    }
}
