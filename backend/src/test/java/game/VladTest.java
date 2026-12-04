package game;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VladTest {
    private Engine arena(String patch, int players) throws Exception {
        Engine e = new Engine(List.of(Encounters.VLAD));
        ObjectMapper mapper = new ObjectMapper(); e.settings = SettingsPatch.read(mapper, mapper.readTree(patch), e.settings);
        for (int id = 1; id <= players; id++) e.join(id, "Player " + id);
        e.selectMatch(1, "BOSS", "VLAD"); EncounterTestSupport.startPlaying(e, 1);
        e.pickups.nextHeart = e.pickups.nextUpgrade = 1e9;
        for (Engine.Player p : e.players.values()) { p.invulnerableUntil = 0; p.hp = 1000; }
        return e;
    }
    private VladEncounter v(Engine e) { return (VladEncounter)e.encounter; }
    private void steps(Engine e, int count) { for (int i = 0; i < count; i++) e.step(); }
    private void position(Engine.Player p, double x, double y) { p.beforeX = p.x = x; p.beforeY = p.y = y; }

    @Test void conesUseTheAggroTargetAndAllLivingFliesWithIndependentDeadlines() throws Exception {
        Engine e = arena("{\"vladSpeed\":0,\"vladKeyInterval\":3,\"vladVolleyInterval\":3,\"vladCombineInterval\":10}", 3);
        position(e.players.get(1), e.body().x + 400, e.body().y);
        position(e.players.get(2), e.body().x, e.body().y + 500); e.players.get(3).hp = 0;
        steps(e, 179); assertEquals(0, v(e).keys.size()); e.step();
        assertEquals(9, v(e).keys.size());
        assertArrayEquals(new double[]{-Math.PI/4, 0, Math.PI/4, -Math.PI/4, 0, Math.PI/4, Math.PI/4, Math.PI/2, 3*Math.PI/4},
                v(e).keys.flights.stream().mapToDouble(f -> f.angle).toArray(), 1e-9);
    }
    @Test void meleeSweepsCrossingsDealsOneHpAndNeverDisplaces() throws Exception {
        Engine e = arena("{\"vladSpeed\":0,\"vladCombineInterval\":10}", 1); Engine.Player p = e.players.get(1);
        p.beforeX = e.body().x - 250; p.x = e.body().x + 250; p.beforeY = p.y = e.body().y;
        v(e).step(e); assertEquals(999, p.hp); assertEquals(0, p.forcedUntil); assertEquals(0, v(e).strike - v(e).clock);
        position(p, e.body().x + 50, e.body().y); steps(e, 59); assertEquals(999, p.hp); e.step(); assertEquals(998, p.hp);
        e.targets.primary().stun(e.motionTick, e.motionTick + 120); e.classes.flushReactions(e);
        assertTrue(v(e).strike < 0); steps(e, 60); assertEquals(998, p.hp);
    }
    @Test void lethalOpeningHitPausesMotionInvalidatesLifeAndRestoresFullHpWithDoubledGeometryAndSpeed() throws Exception {
        Engine e = arena("{}", 1); VladEncounter v = v(e); var target = e.targets.primary(); long life = target.life();
        v.keys.spawn(e, e.body().x, e.body().y, 0, 1); v.combines.spawn(e, 100, 100, 0, 1);
        assertEquals(180, v.damage(e, e.primaryBoss(), 99999)); assertEquals(1, v.phase); assertFalse(v.defeated(e));
        assertEquals(0, e.projectileCount()); assertTrue(target.life() > life);
        int motion = e.motionTick; steps(e, 299); assertTrue(e.cinematic()); assertEquals(motion, e.motionTick);
        e.step(); assertEquals(2, v.phase); assertEquals(180, e.body().hp); assertEquals(90, target.radiusX()); assertEquals(200, target.radiusY());
        assertEquals(0, v.damage(e, Engine.HitBoss.TIMUR, 100));
        position(e.players.get(1), e.body().x - 500, e.body().y); double x = e.body().x; e.step();
        assertEquals(x - e.settings.vladSpeed() * 2 * Engine.DT, e.body().x, 1e-9); assertEquals(-1, v.facing);
        v.keys.spawn(e, e.body().x, e.body().y, 0, v.size(e));
        assertEquals(1000, v.keys.flights.getFirst().speed); assertEquals(24, v.keys.flights.getFirst().radius);
        v.damage(e, e.primaryBoss(), 99999); assertEquals(VladEncounter.ARRIVAL, v.phase); assertFalse(v.defeated(e));
    }
    @Test void keysResolveEarliestInterceptAndCombinesPierceEachFlyOnceWithRelativeSweeps() throws Exception {
        Engine e = arena("{}", 2); VladEncounter v = v(e); double x = e.body().x, y = e.body().y;
        position(e.players.get(1), x + 20, y); position(e.players.get(2), x + 100, y);
        v.keys.spawn(e, x, y, 0, 1); v.keys.step(e);
        assertEquals(999, e.players.get(1).hp); assertEquals(1000, e.players.get(2).hp); assertEquals(0, v.keys.size());
        v.combines.spawn(e, x, y, 0, 1); v.combines.step(e); v.combines.step(e);
        assertEquals(998, e.players.get(1).hp); assertEquals(999, e.players.get(2).hp); assertEquals(1, v.combines.size());
        e.hazards.affectArea(e, x, y, 80, ArenaHazards.RemovalCause.DISCHARGE); assertEquals(0, v.combines.size());
        position(e.players.get(1), x + 500, y); e.players.get(1).beforeX = x - 500;
        v.keys.spawn(e, x, y, 0, 1); v.keys.step(e); assertEquals(997, e.players.get(1).hp);
    }
    @Test void arenaCadenceIsIndependentOfStunAndFlightTimeFollowsTeamSlow() throws Exception {
        Engine e = arena("{\"vladSpeed\":0}", 1); VladEncounter v = v(e);
        e.targets.primary().stun(0, 1000); e.classes.flushReactions(e);
        steps(e, 29); assertEquals(0, v.combines.size()); e.step(); assertEquals(1, v.combines.size());
        assertEquals(0, v.keys.size());
        var f = v.combines.flights.getFirst(); double x = f.x, y = f.y;
        e.pickups.slowUntil = 1000; v.combines.step(e);
        assertEquals(f.speed * Engine.DT / 2, Math.hypot(f.x - x, f.y - y), 1e-8);
    }
    @Test void reactiveVoltCanClearACombineDuringContactWithoutMutatingTheTraversal() throws Exception {
        Engine e = arena("{\"vladSpeed\":0}", 1); Engine.Player p = e.players.get(1);
        p.kit = new Volt(); p.kit.reset(e.settings.classes(), e.motionTick);
        Volt volt = (Volt)p.kit; volt.stacks = e.settings.classes().voltMaxCharges();
        position(p, 500, 500); VladEncounter v = v(e);
        v.combines.spawn(e, p.x - 100, p.y, 0, 1);
        v.combines.spawn(e, p.x + 100, p.y, Math.PI, 1);
        v.combines.spawn(e, p.x + 1000, p.y, Math.PI, 1);
        v.combines.step(e); e.classes.flushReactions(e);
        assertEquals(1, v.combines.size()); assertTrue(v.combines.flights.getFirst().x > p.x + 900);
        assertTrue(p.hp < 1000); assertEquals(0, p.forcedUntil);
    }
    @Test void snapshotsAreNonConsumingSparseDeltasAreBoundedAndRestartResetsIds() throws Exception {
        Engine e = arena("{}", 1); VladEncounter v = v(e);
        for (int i = 0; i < 200; i++) v.keys.spawn(e, 100, 100, 0, 1);
        assertEquals(128, v.keys.size());
        byte[] snapshot = e.snapshotFrame(true); assertArrayEquals(snapshot, e.snapshotFrame(true));
        var s = FrameSectionsTest.section(snapshot, FrameSections.VLAD); assertEquals(128, s.getInt(28)); assertEquals(128, s.getInt(32));
        e.frame(true); s = FrameSectionsTest.section(e.frame(true), FrameSections.VLAD); assertEquals(0, s.getInt(32));
        e.hazards.affectArea(e, 100, 100, 1, ArenaHazards.RemovalCause.DISCHARGE);
        s = FrameSectionsTest.section(e.frame(true), FrameSections.VLAD); assertEquals(128, s.getInt(36));
        assertEquals(0, FrameSectionsTest.section(e.frame(true), FrameSections.VLAD).getInt(36));
        e.finish(Engine.State.DEFEAT); EncounterTestSupport.startPlaying(e, 1); assertSame(v, e.encounter);
        assertEquals(0, v.phase); v.keys.spawn(e, 100, 100, 0, 1); assertEquals(1, v.keys.flights.getFirst().id);
    }
    @Test void movementAndDamageUseWaveScalingAndSettingsRejectInvalidPatchesAtomically() throws Exception {
        Engine e = arena("{}", 2); assertEquals(360, e.bossMaxHp()); e.wave = 2;
        assertEquals(396, e.bossMaxHp()); assertEquals(1.1, e.combat().vladKey()); assertEquals(1.1, e.combat().vladMelee());
        ObjectMapper mapper = new ObjectMapper(); Settings before = e.settings;
        assertThrows(IllegalArgumentException.class, () -> SettingsPatch.read(mapper, mapper.readTree("{\"vladSpeed\":300,\"vladKeyInterval\":0}"), before));
        assertSame(before, e.settings);
    }
    @Test void fullRoomVolleyFitsThePoolAndDecoysReplaceOnlyTheAggroCone() throws Exception {
        Engine e = arena("{\"vladSpeed\":0,\"vladKeyInterval\":1,\"vladVolleyInterval\":1,\"vladCombineInterval\":10}", Engine.MAX_PLAYERS);
        for (Engine.Player p : e.players.values()) position(p, e.body().x + 400, e.body().y + p.id * 30);
        Engine.Player owner = e.players.get(1);
        owner.buff.decoyUntil = 1000; owner.buff.decoy.inRound = true; owner.buff.decoy.hp = 1;
        position(owner.buff.decoy, e.body().x - 400, e.body().y);
        steps(e, 60); assertEquals(3 * (Engine.MAX_PLAYERS + 1), v(e).keys.size());
        assertEquals(Math.PI, v(e).keys.flights.get(1).angle, 1e-9);
        for (int i = 3; i < 3 * (Engine.MAX_PLAYERS + 1); i += 3) assertTrue(Math.abs(v(e).keys.flights.get(i + 1).angle) < Math.PI / 2);
        assertEquals(Engine.MAX_PLAYERS, e.players.size()); assertTrue(v(e).keys.size() < VladFlights.CAP);
    }
    @Test void oneCombineRemembersEveryHitInAFullRoom() throws Exception {
        Engine e = arena("{}", Engine.MAX_PLAYERS);
        for (var p : e.players.values()) position(p, 500, 500);
        v(e).combines.spawn(e, 500, 500, 0, 1);
        v(e).combines.step(e); v(e).combines.step(e);
        for (var p : e.players.values()) assertEquals(999, p.hp);
    }
}
