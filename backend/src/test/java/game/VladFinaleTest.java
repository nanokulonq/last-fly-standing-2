package game;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VladFinaleTest {
    Engine arena(int players, String patch) throws Exception {
        Engine e = new Engine(List.of(Encounters.VLAD)); var mapper = new ObjectMapper();
        e.settings = SettingsPatch.read(mapper, mapper.readTree(patch), e.settings);
        for (int id = 1; id <= players; id++) e.join(id, "Player " + id);
        e.selectMatch(1, "BOSS", "VLAD"); EncounterTestSupport.startPlaying(e, 1);
        e.pickups.nextHeart = e.pickups.nextUpgrade = 1e9;
        for (var p : e.players.values()) { p.hp = 1000; p.invulnerableUntil = 0; }
        return e;
    }
    VladEncounter v(Engine e) { return (VladEncounter)e.encounter; }
    void steps(Engine e, int count) { for (int i = 0; i < count; i++) e.step(); }
    void linked(Engine e) {
        var v = v(e); v.damage(e, e.primaryBoss(), 1e10); steps(e, 300);
        v.damage(e, e.primaryBoss(), 1e10); steps(e, 360); assertEquals(VladEncounter.LINKED, v.phase);
    }
    void killGoths(Engine e) { for (int i = 0; i < 3; i++) { e.motionTick = Math.max(e.motionTick, v(e).rageUntil); v(e).goths.damage(e, i, 1e10); } }
    void position(Engine.Player p, double x, double y) { p.beforeX = p.x = x; p.beforeY = p.y = y; }

    @Test void arrivalPausesMotionRestoresHealthAndReturnsToOpeningGeometry() throws Exception {
        Engine e = arena(4, "{}"); var v = v(e); v.damage(e, e.primaryBoss(), 1e10); steps(e, 300);
        v.damage(e, e.primaryBoss(), 1e10); int motion = e.motionTick; long generation = e.targets.primary().life();
        steps(e, 359); assertEquals(motion, e.motionTick); assertTrue(e.cinematic());
        e.step(); assertEquals(VladEncounter.LINKED, v.phase); assertEquals(720, e.body().hp); assertEquals(1, v.size(e));
        assertTrue(e.targets.primary().life() > generation); assertEquals(4, e.targets.all().size());
        for (int i = 0; i < 3; i++) {
            var g = v.goths.all[i]; assertEquals(400, g.hp); assertEquals(300, Math.hypot(g.x - e.body().x, g.y - e.body().y), 1e-8);
            assertTrue(e.targets.get(VladGoths.IDS[i]).eligible());
        }
    }
    @Test void actualKissAndAuraDamageHealByTenTimesTheStartingRosterOnly() throws Exception {
        Engine e = arena(4, "{\"vladSpeed\":0,\"vladGothSpeed\":0}"); linked(e); var v = v(e);
        Engine.Player p = e.players.get(1); position(p, 500, 500); e.body().hp = 100;
        v.goths.kisses.spawn(e, 490, 500, 0, 1, 0); v.goths.kisses.step(e);
        assertEquals(999, p.hp); assertEquals(140, e.body().hp);
        e.leave(4); e.join(5, "Spectator"); v.goths.heal(e, 0, 1); assertEquals(180, e.body().hp);
        p.invulnerableUntil = 1000; v.goths.kisses.spawn(e, 490, 500, 0, 1, 0); v.goths.kisses.step(e); assertEquals(180, e.body().hp);
        p.invulnerableUntil = 0; v.goths.kisses.clear();
        for (int i = 1; i < 3; i++) { v.goths.all[i].x = 3500; v.goths.all[i].y = 1900; }
        var g = v.goths.all[0]; g.x = g.oldX = 500; g.y = g.oldY = 500;
        v.goths.step(e); assertEquals(220, e.body().hp); assertEquals(998, p.hp);
        v.goths.step(e); assertEquals(220, e.body().hp);
        v.goths.heal(e, 0, 100000); assertEquals(e.bossMaxHp(), e.body().hp);
    }
    @Test void vladAndCombineDamageNeverHealAndADeadGothsKissCannotUseABrokenLink() throws Exception {
        Engine e = arena(1, "{\"vladSpeed\":0}"); linked(e); var v = v(e); var p = e.players.get(1);
        position(p, 500, 500); e.body().hp = 50;
        v.keys.spawn(e, 490, 500, 0, 1); v.keys.step(e);
        v.combines.spawn(e, 490, 500, 0, 1); v.combines.step(e); assertEquals(50, e.body().hp);
        v.goths.damage(e, 0, 1e10); v.goths.kisses.spawn(e, 490, 500, 0, 1, 0); v.goths.kisses.step(e);
        assertEquals(50, e.body().hp); assertEquals(0, v.goths.all[0].hp);
        v.damage(e, e.primaryBoss(), 1e10); v.goths.heal(e, 1, 100); assertEquals(0, e.body().hp); assertFalse(v.defeated(e));
    }
    @Test void everyDeathRefreshesTenSecondRageAndShieldsSurvivorsWithoutStoppingTheirAttacks() throws Exception {
        Engine e = arena(1, "{\"vladSpeed\":0,\"vladGothSpeed\":0}"); linked(e); var v = v(e);
        assertTrue(v.goths.damage(e, 0, 1e10) > 0); assertEquals(e.motionTick + 600, v.rageUntil); assertEquals(2, v.rate(e));
        assertEquals(0, v.goths.damage(e, 1, 10)); assertFalse(e.targets.get(VladGoths.IDS[1]).eligible());
        double clock = v.clock; steps(e, 30); assertEquals(clock + 60, v.clock); assertTrue(v.goths.kisses.size() >= 2);
        e.motionTick = v.rageUntil; assertEquals(1, v.rate(e)); assertTrue(v.goths.damage(e, 1, 1e10) > 0);
        assertEquals(e.motionTick + 600, v.rageUntil);
    }
    @Test void bothKillOrdersReachTheSwordFinaleAndOnlyDeadVladIsRefilled() throws Exception {
        for (boolean killVlad : new boolean[]{false, true}) {
            Engine e = arena(1, "{}"); linked(e); var v = v(e); e.body().hp = 73;
            if (killVlad) v.damage(e, e.primaryBoss(), 1e10);
            killGoths(e); assertEquals(VladEncounter.REVEAL, v.phase); assertEquals(killVlad, v.revenge);
            int motion = e.motionTick; steps(e, 180); assertEquals(VladEncounter.FINAL, v.phase); assertEquals(motion, e.motionTick);
            assertEquals(killVlad ? 180 : 73, e.body().hp); assertEquals(2, v.size(e));
            assertEquals(0, e.projectileCount()); assertEquals(0, v.sword.ghostCount());
            v.damage(e, e.primaryBoss(), 1e10); assertTrue(v.defeated(e));
        }
    }
    @Test void swordSwingsOncePerAnimationCanBeDodgedAndStunCancelsDashWithoutInvulnerability() throws Exception {
        Engine e = arena(1, "{\"vladSpeed\":0}"); var v = v(e); v.phase = VladEncounter.FINAL; v.sword.reset(e);
        var p = e.players.get(1); position(p, e.body().x + 200, e.body().y + 40);
        steps(e, 16); assertEquals(998, p.hp); assertEquals(0, p.forcedUntil);
        steps(e, 8); assertEquals(998, p.hp); position(p, e.body().x + 700, e.body().y); steps(e, 10); assertEquals(998, p.hp);
        v.sword.nextDash = v.clock; e.step(); assertEquals(1, v.sword.phase);
        double hp = e.body().hp; assertEquals(1, v.damage(e, e.primaryBoss(), 1)); assertEquals(hp - 1, e.body().hp);
        e.targets.primary().stun(e.motionTick, e.motionTick + 90); e.classes.flushReactions(e);
        assertEquals(0, v.sword.phase); double x = e.body().x; steps(e, 89); assertEquals(x, e.body().x);
        assertEquals(0, v.sword.phase); e.step(); assertEquals(0, v.sword.phase);
    }
    @Test void phantomsAreBoundedSweptSingleHitsAndSurviveOwnerStunButNotCleanup() throws Exception {
        Engine e = arena(1, "{\"vladSpeed\":0}"); var v = v(e); v.phase = VladEncounter.FINAL;
        var p = e.players.get(1); position(p, 500, 500);
        v.sword.spawnGhost(e, p); for (int i = 0; i < 60; i++) v.sword.ghosts(e);
        assertEquals(998, p.hp); assertEquals(0, v.sword.ghostCount());
        for (int i = 0; i < 100; i++) v.sword.spawnGhost(e, p); assertEquals(VladSword.CAP, v.sword.ghostCount());
        e.targets.primary().stun(e.motionTick, e.motionTick + 120); e.classes.flushReactions(e);
        v.sword.ghosts(e); assertTrue(v.sword.ghosts[0].age > 0);
        v.clear(e); assertEquals(0, v.sword.ghostCount()); assertEquals(0, e.projectileCount());
    }
    @Test void swordCollisionOriginMatchesTheArticulatedHandInEveryFacing() throws Exception {
        Engine e = arena(1, "{}"); double[] hand = new double[2];
        double[][] samples = {{0,-5.034538629868567,14.40979772774134},{Math.PI,5.034538629868567,14.409797727741351},{Math.PI/2,-106.56979772774132,18.00546137013145}};
        for (double[] sample : samples) {
            VladSword.grip(e, 500, 700, sample[0], .18, hand);
            assertEquals(500 + sample[1], hand[0], 1e-8); assertEquals(700 + sample[2], hand[1], 1e-8);
        }
    }
    @Test void rewindRescuesNeverFeedTheLinksAndZeroRageDisablesShields() throws Exception {
        Engine e=arena(1,"{\"vladRageDuration\":0}");linked(e);var v=v(e);var p=e.players.get(1);
        position(p,500,500);p.hp=.5;p.buff.flags=Pickups.REWIND;p.buff.history=1;p.buff.cursor=1;
        p.buff.hx[0]=500;p.buff.hy[0]=500;p.buff.hp[0]=8;e.body().hp=50;
        v.goths.kisses.spawn(e,490,500,0,1,0);v.goths.kisses.step(e);
        assertEquals(8,p.hp);assertEquals(50,e.body().hp);
        v.goths.damage(e,0,1e10);assertFalse(v.raging(e));assertTrue(e.targets.get(VladGoths.IDS[1]).eligible());
    }
}
