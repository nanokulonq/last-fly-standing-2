package game;

import static org.junit.jupiter.api.Assertions.*;
import static game.Upgrades.Card.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class VoltProgressTest {
    @TempDir Path temp;
    private Engine arena(MetaProgress.Node node) {
        Engine e = new Engine(List.of(new Encounters.Definition("META", MetaProgressTest.Encounter::new)));
        var p = e.join(1, "Volt", 101);
        p.progress = new MetaProgress.State(180000, 10000, MetaProgress.Node.SNOW_II, 10000, 50000, 500, MetaProgress.Node.OVERGROWTH, 0, 0, node);
        e.selectClass(1, "VOLT"); EncounterTestSupport.startPlaying(e, 1);
        p.x = 100; p.y = 500; p.angle = 0; p.aimX = 1000; p.aimY = 500; p.fire = true;
        p.inputAt = System.nanoTime();
        return e;
    }
    private void aim(Engine e, int count) {
        var p = e.players.get(1);
        for (int i = 0; i < count; i++) { e.tick++; e.motionTick++; p.kit.aimWeapon(e, p); }
    }
    @Test void arcDamageScalesLinearlyWithChargeAndJumpsAtFullStrength() throws Exception {
        Engine e = arena(MetaProgress.Node.ARC_CANNON); var p = e.players.get(1); var v = (Volt)p.kit;
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        e.settings = SettingsPatch.read(json, json.readTree("{\"playerDamage\":999,\"playerRate\":100,\"classes\":{\"voltDamageMultiplier\":100}}"), e.settings);
        e.classes.shoot(e, p); assertTrue(e.bullets.isEmpty());
        aim(e, 60);
        assertEquals(997, e.targets.all().get(0).hp(), 1e-8);
        assertEquals(997, e.targets.all().get(1).hp(), 1e-8);
        assertEquals(1000, e.targets.all().get(2).hp());
        v.stacks = 5; aim(e, 60);
        assertEquals(989.5, e.targets.all().get(0).hp(), 1e-8);
        assertEquals(989.5, e.targets.all().get(1).hp(), 1e-8);
        v.stacks = e.settings.classes().voltMaxCharges(); aim(e, 60);
        assertEquals(977.5, e.targets.all().get(0).hp(), 1e-8);
        assertEquals(977.5, e.targets.all().get(1).hp(), 1e-8);
        assertEquals(1, v.weapon.mode);
    }
    @Test void fullChargeLightningMultipliesDamageByChargedDamageAndFireRateWhileShotsKeepBoth() throws Exception {
        Engine e = arena(MetaProgress.Node.ARC_CANNON); var p = e.players.get(1); var v = (Volt)p.kit;
        v.stacks = e.settings.classes().voltMaxCharges();
        assertEquals(4, v.lightningDamage(e, p), 1e-8);
        assertEquals(2, v.damage(e, p), 1e-8); assertEquals(2, v.rate(e, p), 1e-8);
        p.upgrades.stacks[HIGH_VOLTAGE.ordinal()] = 2; assertEquals(4.6, v.lightningDamage(e, p), 1e-8);
        p.upgrades.stacks[HIGH_VOLTAGE.ordinal()] = 0;
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        e.settings = SettingsPatch.read(json, json.readTree("{\"classes\":{\"voltChargedDamageMultiplier\":3,\"voltChargedFireRate\":1.5}}"), e.settings);
        assertEquals(4.5, v.lightningDamage(e, p), 1e-8);
        v.stacks = 0; assertEquals(1, v.lightningDamage(e, p));
        p.equipped = MetaProgress.Node.CAPACITOR; v.stacks = e.settings.classes().voltMaxCharges();
        assertEquals(e.settings.playerDamage() * 3, Classes.damage(e, p), 1e-8);
        assertEquals(e.settings.playerRate() * 1.5, Classes.rate(e, p), 1e-8);
    }
    @Test void returnNeedsNoSecondEligibleEnemyWithinInclusiveJumpRadius() {
        Engine e = arena(MetaProgress.Node.RETURN_CURRENT); var p = e.players.get(1); var v = (Volt)p.kit;
        var first = (MetaProgressTest.Target)e.targets.all().get(0);
        var second = (MetaProgressTest.Target)e.targets.all().get(1);
        ((MetaProgressTest.Target)e.targets.all().get(2)).enabled = false;
        second.x = 800; aim(e, 60); assertEquals(997, first.hp(), 1e-8); assertEquals(997, second.hp(), 1e-8);
        second.x = 800.01; aim(e, 60); assertEquals(992.5, first.hp(), 1e-8); assertEquals(997, second.hp(), 1e-8); assertEquals(2, v.weapon.mode);
        p.upgrades.stacks[RETURN_POWER.ordinal()] = 5; aim(e, 60); assertEquals(986.5, first.hp(), 1e-8);
        p.upgrades.stacks[ARC_REACH.ordinal()] = 1; aim(e, 60); assertEquals(983.5, first.hp(), 1e-8); assertEquals(994, second.hp(), 1e-8);
    }
    @Test void fractionsCannotMoveAcrossEnemyLivesAndReleaseDeathAndResetHideTheArc() {
        Engine e = arena(MetaProgress.Node.ARC_CANNON); var p = e.players.get(1); var v = (Volt)p.kit;
        aim(e, 1); assertEquals(1000, e.targets.primary().hp());
        e.targets.primary().nextStage(); aim(e, 1); assertEquals(1000, e.targets.primary().hp());
        aim(e, 1); assertEquals(999.9, e.targets.primary().hp(), 1e-8);
        p.fire = false; aim(e, 1); assertEquals(0, v.weapon.until);
        p.fire = true; aim(e, 1); v.died(e, p); assertEquals(0, v.weapon.until);
        aim(e, 1); v.reset(e, p); assertEquals(0, v.weapon.until);
    }
    @Test void dashBranchesStartWithZeroDamageAndOnlyBreakdownTriggersAtFullCharge() {
        for (var node : List.of(MetaProgress.Node.STATIC_FIELD, MetaProgress.Node.BREAKDOWN)) {
            Engine e = arena(node); var p = e.players.get(1); var v = (Volt)p.kit;
            v.dash(e, p); assertEquals(1000, e.targets.primary().hp());
            assertEquals(node == MetaProgress.Node.BREAKDOWN, e.targets.primary().effects.stunUntil > e.motionTick);
            assertEquals(1, e.classes.volt.effects.size());
            p.upgrades.stacks[STATIC_POWER.ordinal()] = 1;
            v.dash(e, p); assertEquals(995, e.targets.primary().hp());
            v.stacks = e.settings.classes().voltMaxCharges(); int before = e.classes.volt.effects.size();
            v.dash(e, p); assertEquals(before + (node == MetaProgress.Node.BREAKDOWN ? 1 : 0), e.classes.volt.effects.size());
            assertEquals(node == MetaProgress.Node.BREAKDOWN ? 990 : 995, e.targets.primary().hp());
            assertEquals(2, e.statistics.accountResults().getFirst().voltDashCharges());
        }
    }
    @Test void countersTrackOnlyStartingVoltActualDashGainAndMotionTimeAndStopAtCaps() {
        Engine e = arena(MetaProgress.Node.CAPACITOR); var p = e.players.get(1); var v = (Volt)p.kit;
        p.progress = new MetaProgress.State(0,0,MetaProgress.Node.FROST,0,0,0,MetaProgress.Node.LIFE_FORCE,89999,1499,MetaProgress.Node.CAPACITOR);
        e.statistics.start(List.of(p));
        v.stacks = 9; v.dash(e, p); v.dash(e, p); v.step(e, p); v.step(e, p);
        var result = e.statistics.accountResults().getFirst(); assertEquals(1, result.voltFullTicks()); assertEquals(1, result.voltDashCharges());
        e.join(2, "Waiting", 102); e.statistics.voltFull(2); e.statistics.voltCharges(2, 100);
        assertEquals(1, e.statistics.accountResults().size());
        e.finish(Engine.State.DEFEAT); e.selectClass(1,"ACE"); EncounterTestSupport.startPlaying(e, 1);
        e.statistics.voltFull(1); e.statistics.voltCharges(1,100);
        assertEquals(0, e.statistics.accountResults().getFirst().voltFullTicks()); assertEquals(0, e.statistics.accountResults().getFirst().voltDashCharges());
    }
    @Test void branchCardsReplaceIneffectiveCommonsAndRaresAndChangeActualDamage() {
        Engine e = arena(MetaProgress.Node.RETURN_CURRENT); var p = e.players.get(1);
        for (var card : List.of(QUICK_FEET, BALLISTICS, IMPULSE_ACCELERATOR, STATIC_POWER)) assertFalse(Upgrades.available(p, card));
        for (var card : List.of(ARC_WIDTH, ARC_REACH, ARC_POWER, RETURN_POWER)) assertTrue(Upgrades.available(p, card));
        p.upgrades.stacks[HEAVY_CALIBER.ordinal()] = 2; p.upgrades.stacks[ARC_POWER.ordinal()] = 2;
        assertEquals(4.68, VoltWeapon.permanentDps(e,p), 1e-8); aim(e,600); assertEquals(953.2,e.targets.primary().hp(), .10001);
        p.equipped = MetaProgress.Node.ARC_CANNON; assertFalse(Upgrades.available(p, RETURN_POWER));
        p.equipped = MetaProgress.Node.STATIC_FIELD; assertTrue(Upgrades.available(p, STATIC_POWER)); assertTrue(Upgrades.available(p, QUICK_FEET)); assertFalse(Upgrades.available(p, ARC_POWER));
    }
    @Test void progressCommitsAllMilestonesOnceAndRetainsThreeIndependentSelectionsAcrossReopen() {
        Path file = temp.resolve("volt.sqlite"); long id;
        var db = new AuthDatabase(file);
        try {
            id = db.login("issuer","volt",null).block().session().userId;
            assertThrows(AuthFailure.class, () -> db.selectProgress(id,"ARC_CANNON").block());
            var delta = new MatchStatistics.AccountResult(id,1,1,1,0,1,180000,10000,10000,50000,500,90001,1501);
            var commit = db.recordMatch(List.of(delta)).block().getFirst(); assertEquals(13, commit.achievements().size());
            assertEquals(90000, commit.progress().voltFullTicks()); assertEquals(1500, commit.progress().voltDashCharges());
            assertTrue(db.recordMatch(List.of(delta)).block().getFirst().achievements().isEmpty());
            db.selectProgress(id,"WINTER_BEAM").block(); db.selectProgress(id,"INSATIABLE").block(); db.selectProgress(id,"BREAKDOWN").block();
            assertEquals(MetaProgress.Node.RETURN_CURRENT,db.selectProgress(id,"RETURN_CURRENT").block().selectedVolt());
        } finally { db.close(); }
        var reopened = new AuthDatabase(file);
        try {
            var s = reopened.progress(id).block(); assertEquals(MetaProgress.Node.WINTER_BEAM,s.selected());
            assertEquals(MetaProgress.Node.INSATIABLE,s.selectedSymbiote()); assertEquals(MetaProgress.Node.RETURN_CURRENT,s.selectedVolt());
        } finally { reopened.close(); }
    }
    @Test void bothFramesIncludeNonConsumingBoundedLightningState() {
        Engine e = arena(MetaProgress.Node.RETURN_CURRENT); aim(e,1);
        for (boolean sectioned : List.of(false,true)) {
            byte[] frame = e.snapshotFrame(sectioned); var b = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN);
            boolean found = false;
            for (int at=0; at+48<=frame.length; at++) if (b.getInt(at)==VoltWeapon.MAGIC && b.getInt(at+4)==1 && b.getInt(at+8)==1) {
                assertEquals(e.motionTick+3,b.getInt(at+12)); assertEquals(1,b.getInt(at+16)); found=true; break;
            }
            assertTrue(found); assertArrayEquals(frame,e.snapshotFrame(sectioned));
        }
    }
}
