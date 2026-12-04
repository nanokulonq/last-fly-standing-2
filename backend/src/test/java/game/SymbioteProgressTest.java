package game;

import static org.junit.jupiter.api.Assertions.*;
import static game.Upgrades.Card.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SymbioteProgressTest {
    @TempDir Path temp;
    private static class Database implements AutoCloseable {
        final AuthDatabase value; Database(Path file) { value = new AuthDatabase(file); }
        public void close() { value.close(); }
    }
    private Engine arena(MetaProgress.Node node) {
        Engine e = new Engine(List.of(new Encounters.Definition("META", MetaProgressTest.Encounter::new)));
        var p = e.join(1, "Symbiote", 101);
        p.progress = new MetaProgress.State(180000, 10000, MetaProgress.Node.SNOW_II, 10000, 50000, 500, node);
        e.selectClass(1, "SYMBIOTE"); EncounterTestSupport.startPlaying(e, 1);
        p.x = 100; p.y = 500; p.angle = 0; p.aimX = 1000; p.aimY = 500; p.fire = true;
        p.inputAt = System.nanoTime(); e.pickups.nextHeart = e.pickups.nextUpgrade = 1e9;
        return e;
    }
    private void aim(Engine e, int ticks) {
        var p = e.players.get(1);
        for (int i = 0; i < ticks; i++) { e.motionTick++; e.tick++; p.kit.aimWeapon(e, p); }
    }
    private void patch(Engine e, String patch) throws Exception {
        var json = new com.fasterxml.jackson.databind.ObjectMapper(); e.settings = SettingsPatch.read(json, json.readTree(patch), e.settings);
    }
    @Test void tendrilCardsExtendActualContactAndComposeHealingWithoutChangingCadence() {
        Engine e = arena(MetaProgress.Node.LEECH); var p = e.players.get(1); p.hp = 1;
        var target = (MetaProgressTest.Target)e.targets.primary(); target.x = 550;
        for (var other : e.targets.all()) if (other != target) ((MetaProgressTest.Target)other).enabled = false;
        aim(e, 60); assertEquals(1000, target.hp()); assertEquals(1, p.hp);
        p.upgrades.stacks[LONG_TENDRIL.ordinal()] = 2;
        p.upgrades.stacks[REGENERATIVE_TISSUE.ordinal()] = 3;
        p.upgrades.stacks[GOOD_ABSORPTION.ordinal()] = 2;
        aim(e, 600);
        assertEquals(980, target.hp(), 1e-8);
        assertEquals(Upgrades.maxHp(e, p), p.hp);
        p.hp = 1; aim(e, 60); assertEquals(2, p.hp, 1e-8); // 0.5 × 1.6 × 1.3, retaining the fractional remainder.
        assertTrue(e.bullets.isEmpty());
        p.kit.reset(e, p); assertEquals(2, p.upgrades.count(LONG_TENDRIL));
        assertEquals(480, Upgrades.value(e, p, LONG_TENDRIL));
    }
    @Test void fallenAlliesBoostTendrilDpsWithoutAddingBossHealthDamageOrHealing() {
        Engine e = arena(MetaProgress.Node.LEECH); var p = e.players.get(1); p.hp = 1;
        var ally = e.join(2, "Waiting", 102); ally.hp = 0;
        p.upgrades.stacks[FALLEN_ALLIES.ordinal()] = 2;
        aim(e, 60); assertEquals(998, e.targets.primary().hp(), 1e-8); assertEquals(1.5, p.hp, 1e-8);
        ally.inRound = true;
        double hp = e.targets.primary().hp(), own = p.hp, dps = SymbiotePassive.permanentDps(e, p) * p.kit.damage(e, p) * 1.3;
        aim(e, 60); assertEquals(dps, hp - e.targets.primary().hp(), .10001); assertEquals(.5, p.hp - own, .10001);
        ally.hp = Upgrades.maxHp(e, ally); hp = e.targets.primary().hp();
        aim(e, 60); assertEquals(2, hp - e.targets.primary().hp(), .10001);
        ally.hp = 0; e.leave(2); hp = e.targets.primary().hp();
        aim(e, 60); assertEquals(2, hp - e.targets.primary().hp(), .10001);
    }
    @Test void metabolismShortensInsatiableRampAndKeepsBothMaximumRatesAndContactReset() throws Exception {
        Engine e = arena(MetaProgress.Node.INSATIABLE); var p = e.players.get(1);
        patch(e, "{\"playerHp\":1000}"); p.hp = 1;
        p.upgrades.stacks[FAST_METABOLISM.ordinal()] = 2;
        assertEquals(8.1, Upgrades.value(e, p, FAST_METABOLISM));
        aim(e, 486); double hp = e.targets.primary().hp(), own = p.hp;
        aim(e, 60); assertEquals(4, hp - e.targets.primary().hp(), .10001); assertEquals(1, p.hp - own, .10001);
        p.fire = false; aim(e, 1); p.fire = true; hp = e.targets.primary().hp();
        aim(e, 60); assertTrue(hp - e.targets.primary().hp() < 2.4);
        p.upgrades.stacks[FAST_METABOLISM.ordinal()] = FAST_METABOLISM.limit();
        assertEquals(1.0 / 60, Upgrades.value(e, p, FAST_METABOLISM));
    }
    @Test void colonyCardsIncreaseCurrentHealthDrainRefreshDurationAndNonRecursiveSpread() {
        Engine e = arena(MetaProgress.Node.OVERGROWTH); var p = e.players.get(1); var s = (Symbiote)p.kit;
        var primary = (MetaProgressTest.Target)e.targets.primary(); primary.health = 500;
        ((MetaProgressTest.Target)e.targets.all().get(1)).x = 750;
        ((MetaProgressTest.Target)e.targets.all().get(2)).x = 1150;
        p.upgrades.stacks[VIRULENT_SPORES.ordinal()] = 2;
        p.upgrades.stacks[PERSISTENT_COLONY.ordinal()] = 2;
        p.upgrades.stacks[SPRAWLING_COLONY.ordinal()] = 2;
        p.upgrades.stacks[HEAVY_CALIBER.ordinal()] = 100;
        s.passive.infect(e, p, primary, true);
        for (int i = 1; i <= 360; i++) { e.motionTick = i; s.passive.step(e, p); }
        assertEquals(500 * Math.pow(1 - .048 / 60, 360), primary.hp(), .11);
        assertTrue(e.targets.all().get(1).hp() < 1000); assertEquals(1000, e.targets.all().get(2).hp());
        var out = ByteBuffer.allocate(SymbiotePassive.frameBytes(e)).order(ByteOrder.LITTLE_ENDIAN);
        SymbiotePassive.frame(e, out); assertEquals(420, out.getInt(52));
        s.passive.infect(e, p, primary, false); s.passive.infect(e, p, primary, false);
        out.clear(); SymbiotePassive.frame(e, out); assertEquals(780, out.getInt(52));
        double hp = primary.hp(); e.motionTick = 361; s.passive.step(e, p);
        assertEquals(.048 / 60 * hp, hp - primary.hp(), .10001);
        hp = primary.hp(); e.motionTick = 781; s.passive.step(e, p); assertEquals(hp, primary.hp());
        p.upgrades.stacks[PERSISTENT_COLONY.ordinal()] = PERSISTENT_COLONY.limit();
        s.passive.infect(e, p, primary, false); out.clear(); SymbiotePassive.frame(e, out); assertEquals(1681, out.getInt(52));
        assertDoesNotThrow(() -> e.snapshotFrame(true)); assertDoesNotThrow(() -> e.snapshotFrame(false));
    }
    @Test void newAchievementsCommitTogetherCapAndPersistBothIndependentLoadouts() {
        Path file = temp.resolve("symbiote.sqlite"); long id;
        try (var resource = new Database(file)) {
            var db = resource.value;
            id = db.login("issuer", "symbiote", null).block().session().userId;
            assertThrows(AuthFailure.class, () -> db.selectProgress(id, "INSATIABLE").block());
            var delta = new MatchStatistics.AccountResult(id, 1, 1, 10, 0, 1, 180000, 10000, 10001, 50001, 501);
            var commit = db.recordMatch(List.of(delta)).block().getFirst();
            assertEquals(9, commit.achievements().size());
            assertTrue(commit.achievements().containsAll(List.of("SELF_NOURISHMENT", "INSATIABLE_APPETITE", "NOURISHING_COLONY", "THRIVING_COLONY")));
            assertTrue(db.recordMatch(List.of(delta)).block().getFirst().achievements().isEmpty());
            db.selectProgress(id, "SNOW_II").block(); db.selectProgress(id, "OVERGROWTH").block();
            var selected = db.selectProgress(id, "INSATIABLE").block();
            assertEquals(MetaProgress.Node.SNOW_II, selected.selected()); assertEquals(MetaProgress.Node.INSATIABLE, selected.selectedSymbiote());
            assertEquals(10000, selected.symbioteHeartHealing()); assertEquals(50000, selected.symbioteHealing()); assertEquals(500, selected.symbioteHearts());
        }
        try (var resource = new Database(file)) {
            var db = resource.value;
            var state = db.progress(id).block(); assertEquals(MetaProgress.Node.INSATIABLE, state.selectedSymbiote());
            assertEquals(MetaProgress.Node.SNOW_II, state.selected());
        }
    }
    @Test void migrationPreservesExistingCryoflyProgressAndDefaultsTheNewClass() throws Exception {
        Path file = temp.resolve("old-progress.sqlite");
        org.flywaydb.core.Flyway.configure().dataSource("jdbc:sqlite:" + file, null, null).locations("classpath:db/migration").target("3").load().migrate();
        try (var connection = java.sql.DriverManager.getConnection("jdbc:sqlite:" + file); var sql = connection.createStatement()) {
            sql.execute("INSERT INTO users(id,telegram_issuer,telegram_sub,created_at,last_login_at) VALUES(1,'issuer','old',0,0)");
            sql.execute("INSERT INTO meta_progress(user_id,slow_ticks,shots,selected) VALUES(1,180000,10000,'WINTER_BEAM')");
        }
        try (var resource = new Database(file)) {
            var state = resource.value.progress(1).block();
            assertEquals(180000, state.slowTicks()); assertEquals(10000, state.shots()); assertEquals(MetaProgress.Node.WINTER_BEAM, state.selected());
            assertEquals(0, state.symbioteHeartHealing()); assertEquals(0, state.symbioteHealing()); assertEquals(0, state.symbioteHearts());
            assertEquals(MetaProgress.Node.LIFE_FORCE, state.selectedSymbiote());
        }
    }
    @Test void classSelectionAndMatchStartUseEachClassOwnPath() {
        Engine e = arena(MetaProgress.Node.INSATIABLE); var p = e.players.get(1);
        assertEquals(MetaProgress.Node.INSATIABLE, p.equipped);
        e.surrender(1); e.selectClass(1, "CRYO"); assertEquals(MetaProgress.Node.SNOW_II, p.equipped);
        e.selectClass(1, "SYMBIOTE"); EncounterTestSupport.startPlaying(e, 1); assertEquals(MetaProgress.Node.INSATIABLE, p.equipped);
    }
    @Test void heartsCountActualSelfHealingAndOneCollectionForAnyNumberOfHealedAllies() {
        Engine e = arena(MetaProgress.Node.LIFE_FORCE); var p = e.players.get(1);
        p.progress = MetaProgress.State.EMPTY; e.join(2, "Ally", 102); e.join(3, "Ally two", 103);
        e.surrender(1); EncounterTestSupport.startPlaying(e, 1);
        for (var player : e.players.values()) { player.x = 100; player.y = 500; }
        p.hp = 9.9; e.players.get(2).hp = e.players.get(3).hp = 5;
        p.kit.heart(e, p);
        var stats = e.statistics.accountResults().getFirst();
        assertEquals(1, stats.symbioteHeartHealing()); assertEquals(1, stats.symbioteHealing()); assertEquals(1, stats.symbioteHearts());
        p.kit.heart(e, p); stats = e.statistics.accountResults().getFirst();
        assertEquals(1, stats.symbioteHeartHealing()); assertEquals(2, stats.symbioteHearts());
        for (var player : e.players.values()) player.hp = Upgrades.maxHp(e, player);
        p.kit.heart(e, p); assertEquals(2, e.statistics.accountResults().getFirst().symbioteHearts());
        e.players.get(2).kit.heart(e, e.players.get(2));
        assertEquals(0, e.statistics.accountResults().get(1).symbioteHearts());
    }
    @Test void countersStopAtIndividualCapsAndNeverCreditOtherClassesOrSpectators() {
        Engine e = arena(MetaProgress.Node.LEECH); var p = e.players.get(1);
        p.progress = new MetaProgress.State(0, 0, MetaProgress.Node.FROST, 9999, 49999, 499, MetaProgress.Node.LEECH);
        e.statistics.start(e.players.values());
        for (int i = 0; i < 10; i++) { e.statistics.symbioteHeart(1, 100, true); e.statistics.symbioteHealing(1, 100); }
        var stats = e.statistics.accountResults().getFirst();
        assertEquals(1, stats.symbioteHeartHealing()); assertEquals(1, stats.symbioteHealing()); assertEquals(1, stats.symbioteHearts());
        e.join(2, "Waiting", 102); e.statistics.symbioteHeart(2, 100, true); assertEquals(1, e.statistics.accountResults().size());
        e.surrender(1); e.selectClass(1, "ACE"); EncounterTestSupport.startPlaying(e, 1);
        e.statistics.symbioteHeart(1, 100, true); e.statistics.symbioteHealing(1, 100);
        assertEquals(0, e.statistics.accountResults().getFirst().symbioteHealing());
    }
    @Test void leechHasIndependentDpsHealingAndRangeAndPreservesFractionalValues() throws Exception {
        Engine e = arena(MetaProgress.Node.LEECH); var p = e.players.get(1); p.hp = 1;
        patch(e, "{\"playerDamage\":999,\"playerRate\":100,\"classes\":{\"symbioteDamageMultiplier\":100}}");
        aim(e, 600); assertEquals(980, e.targets.all().getFirst().hp(), 1e-8); assertEquals(6, p.hp, 1e-8); assertTrue(e.bullets.isEmpty());
        p.x = 800; p.angle = 0; double hp = p.hp, enemy = e.targets.all().getFirst().hp();
        aim(e, 120); assertEquals(hp, p.hp); assertEquals(enemy, e.targets.all().getFirst().hp());
        p.x = 100; patch(e, "{\"classes\":{\"symbioteLeechDps\":0.1,\"symbioteLeechHealing\":0.1}}");
        aim(e, 600); assertEquals(enemy - 1, e.targets.all().getFirst().hp(), 1e-8); assertEquals(hp + 1, p.hp, 1e-8);
    }
    @Test void insatiableDoublesBothDamageAndHealingAfterTenSecondsAndBreakResetsBoth() throws Exception {
        Engine e = arena(MetaProgress.Node.INSATIABLE); var p = e.players.get(1);
        patch(e, "{\"playerHp\":1000}"); p.hp = 1;
        aim(e, 600); double enemy = e.targets.all().getFirst().hp(), own = p.hp;
        aim(e, 600); assertEquals(40, enemy - e.targets.all().getFirst().hp(), .10001); assertEquals(10, p.hp - own, .10001);
        p.fire = false; aim(e, 1); p.fire = true; enemy = e.targets.all().getFirst().hp(); own = p.hp;
        aim(e, 60); assertTrue(enemy - e.targets.all().getFirst().hp() < 2.3); assertTrue(p.hp - own < .7);
        p.angle = Math.PI; aim(e, 1); p.angle = 0; enemy = e.targets.all().getFirst().hp();
        aim(e, 60); assertTrue(enemy - e.targets.all().getFirst().hp() < 2.3);
    }
    @Test void tendrilComposesCardAndTargetModifiersAndZeroDamageDoesNotHeal() throws Exception {
        Engine e = arena(MetaProgress.Node.LEECH); var p = e.players.get(1); p.hp = 5;
        p.upgrades.stacks[Upgrades.Card.HEAVY_CALIBER.ordinal()] = 2;
        p.upgrades.stacks[Upgrades.Card.GOOD_ABSORPTION.ordinal()] = 2;
        var s = (Symbiote)p.kit; s.castQ(e, p, 300, 500);
        double hp = p.hp; aim(e, 60);
        assertEquals(995.2, e.targets.all().getFirst().hp(), 1e-8); assertEquals(hp + .6, p.hp, 1e-8);
        patch(e, "{\"classes\":{\"symbioteLeechDps\":0}}"); hp = p.hp;
        aim(e, 120); assertEquals(hp, p.hp); assertEquals(995.2, e.targets.all().getFirst().hp(), 1e-8);
        assertFalse(Upgrades.available(p, Upgrades.Card.BALLISTICS)); assertFalse(Upgrades.available(p, Upgrades.Card.QUICK_FEET)); assertTrue(Upgrades.available(p, Upgrades.Card.FALLEN_ALLIES));
    }
    @Test void selfHealingFromHeartChargesOneSporeAndCapFailureKeepsTheCharge() {
        Engine e = arena(MetaProgress.Node.NUTRIENTS); var p = e.players.get(1); var s = (Symbiote)p.kit;
        p.hp = 5; p.kit.heart(e, p); assertTrue(s.passive.charged);
        while (e.projectileCount() < Engine.CAP) e.spawnOwned(p, p.x, p.y, 0, Projectiles.SLIME);
        assertFalse(p.kit.weapon(e, p)); assertTrue(s.passive.charged);
        e.finish(Engine.State.DEFEAT); assertFalse(s.passive.charged);
        e = arena(MetaProgress.Node.NUTRIENTS); p = e.players.get(1); s = (Symbiote)p.kit;
        p.hp = 5; p.kit.heart(e, p); assertTrue(p.kit.weapon(e, p));
        assertEquals(Projectiles.SPORE, e.bullets.getLast().definition); assertEquals(0, e.bullets.getLast().damage); assertFalse(s.passive.charged);
        p.kit.weapon(e, p); assertEquals(Projectiles.SLIME, e.bullets.getLast().definition);
    }
    @Test void sporeUsesCurrentHealthRefreshesWithoutStackingAndSpreadsOnlyFromOriginalTarget() {
        Engine e = arena(MetaProgress.Node.OVERGROWTH); var p = e.players.get(1); var s = (Symbiote)p.kit;
        var targets = e.targets.all(); ((MetaProgressTest.Target)targets.get(0)).health = 500;
        ((MetaProgressTest.Target)targets.get(2)).x = 701;
        s.passive.infect(e, p, targets.get(0), true);
        for (int i = 1; i <= 60; i++) { e.motionTick = i; s.passive.step(e, p); }
        assertEquals(500 * Math.exp(-.04), targets.get(0).hp(), .11);
        assertEquals(1000 * Math.exp(-.04), targets.get(1).hp(), .11); assertEquals(1000, targets.get(2).hp());
        s.passive.infect(e, p, targets.get(0), false); s.passive.infect(e, p, targets.get(0), false);
        double hp = targets.get(0).hp();
        for (int i = 61; i <= 120; i++) { e.motionTick = i; s.passive.step(e, p); }
        assertEquals(hp * Math.exp(-.04), targets.get(0).hp(), .11);
        targets.get(0).nextStage(); hp = targets.get(0).hp(); e.motionTick++; s.passive.step(e, p); assertEquals(hp, targets.get(0).hp());
        e.motionTick = 361; hp = targets.get(1).hp(); s.passive.step(e, p); assertEquals(hp, targets.get(1).hp());
    }
    @Test void chargedProjectileAttachesOnCollisionAndBothFrameFormatsIncludeCurrentState() {
        Engine e = arena(MetaProgress.Node.OVERGROWTH); var p = e.players.get(1); p.fire = false; p.hp = 5;
        p.kit.heart(e, p); p.kit.weapon(e, p);
        for (int i = 0; i < 30; i++) { e.step(); e.frame(); }
        assertTrue(e.targets.all().getFirst().hp() < 1000); assertTrue(e.targets.all().get(1).hp() < 1000);
        var out = ByteBuffer.allocate(SymbiotePassive.frameBytes(e)).order(ByteOrder.LITTLE_ENDIAN);
        SymbiotePassive.frame(e, out); assertEquals(out.capacity(), out.position());
        assertDoesNotThrow(() -> e.snapshotFrame(true)); assertDoesNotThrow(() -> e.snapshotFrame(false));
        p.kit.died(e, p); assertEquals(48, SymbiotePassive.frameBytes(e));
    }
    @Test void sporeStartingACutsceneStopsTheSameTicksMovementAndOtherOwnerUpdates() {
        Engine e = new Engine(List.of(Encounters.TIMUR));
        e.join(1, "First"); e.join(2, "Second"); e.selectClass(1, "SYMBIOTE"); e.selectClass(2, "SYMBIOTE");
        EncounterTestSupport.startPlaying(e, 1);
        var first = e.players.get(1); var second = e.players.get(2);
        e.body().hp = e.bossMaxHp() / 2;
        var a = (Symbiote)first.kit; var b = (Symbiote)second.kit;
        a.castQ(e, first, e.body().x, e.body().y);
        a.passive.infect(e, e.players.get(1), e.targets.primary(), false); b.passive.infect(e, e.players.get(2), e.targets.primary(), false);
        first.dx = second.dx = 1; first.inputAt = second.inputAt = System.nanoTime();
        first.stamina = second.stamina = 0;
        double x = first.x, otherX = second.x; int motion = e.motionTick;
        e.step(); assertTrue(e.cinematic()); assertEquals(x, first.x); assertEquals(otherX, second.x);
        assertEquals(0, first.stamina); assertEquals(0, second.stamina);
        assertEquals(motion + 1, e.motionTick);
        double hp = e.body().hp; e.step(); assertEquals(hp, e.body().hp); assertEquals(motion + 1, e.motionTick);
    }
}
