package game;

import static game.EncounterTestSupport.*;
import static game.Upgrades.Card.*;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class UpgradesTest {
    private Engine arena(String kind) {
        Engine e = new Engine(List.of(Encounters.TIMUR));
        e.join(1, "Host"); e.join(2, "Ally"); e.selectClass(1, kind); EncounterTestSupport.startPlaying(e, 1);
        return e;
    }
    private void add(Engine.Player p, Upgrades.Card card, int count) { p.upgrades.stacks[card.ordinal()] = count; }
    private void clear(Engine e) {
        timur(e).phase = TimurEncounter.Phase.FINAL; timur(e).bruno.defeat(e); timur(e).bruno.hp = 0;
        e.body().hp = 0; e.checkWaveClear(); e.frame();
    }
    private void choose(Engine e, int id, Upgrades.Card card) { e.upgrades.choose(e, id, e.epoch, e.wave, card.name()); }

    @Test void heavyCaliberShowsIndependentBeamDpsAndKeepsProjectileValuesForOtherBranches() {
        Engine e = arena("CRYO"); var p = e.players.get(1); p.equipped = MetaProgress.Node.BEAM;
        p.upgrades.common = List.of(HEAVY_CALIBER); add(p, HEAVY_CALIBER, 2);
        var snapshot = (Map<?, ?>)e.upgrades.snapshot(e, p);
        var card = (Map<?, ?>)((List<?>)snapshot.get("common")).getFirst();
        assertEquals("HP/s", card.get("unit")); assertEquals("+10% ray damage per second.", card.get("description"));
        assertEquals(3.6, (double)card.get("current"), 1e-8); assertEquals(3.9, (double)card.get("next"), 1e-8);
        assertEquals(3.6, (double)((Map<?, ?>)snapshot.get("classes")).get("cryoBeamDps"), 1e-8);
        p.equipped = MetaProgress.Node.SNOW;
        card = (Map<?, ?>)((List<?>)((Map<?, ?>)e.upgrades.snapshot(e, p)).get("common")).getFirst();
        assertEquals("HP", card.get("unit")); assertEquals(1.2, (double)card.get("current"), 1e-8);
    }

    @Test void pausesEveryClockAndWaitsForDeadPlayersButNotSpectatorsOrDepartures() {
        Engine e = arena("ACE"); var host = e.players.get(1); var ally = e.players.get(2);
        ally.hp = 0; e.join(3, "Spectator"); e.tick = 123; e.motionTick = 100; e.elapsed = 123 * Engine.DT;
        clear(e); int epoch = e.epoch;
        assertTrue(e.upgrades.active); assertEquals(3, host.upgrades.common.size()); assertTrue(host.upgrades.rare.isEmpty());
        assertEquals(3, new HashSet<>(host.upgrades.common).size()); assertTrue(e.players.get(3).upgrades.common.isEmpty());
        for (int i = 0; i < 120; i++) e.step();
        assertEquals(123, e.tick); assertEquals(100, e.motionTick); assertEquals(123 * Engine.DT, e.elapsed);
        e.input(1, epoch, 4, 1, 0, 0, 0, true, true); e.skill(1, epoch, "Q", 0, 0);
        assertEquals(0, host.sequence); assertEquals(0, host.kit.qReady);
        choose(e, 1, host.upgrades.common.getFirst()); e.step(); assertEquals(1, e.wave);
        assertThrows(IllegalArgumentException.class, () -> choose(e, 3, host.upgrades.common.getFirst()));
        e.leave(2); e.step(); assertEquals(2, e.wave); assertEquals(epoch + 1, e.epoch); assertFalse(e.upgrades.active);
        assertFalse(e.players.get(3).inRound);
    }

    @Test void evenWavesOfferOnlyOwnRaresAndRequireBothCategoriesAndRejectReplay() {
        for (String kind : List.of("ACE", "QUEEN", "CRYO", "VOLT", "SYMBIOTE")) {
            Engine e = arena(kind); e.wave = 2; clear(e); var p = e.players.get(1);
            assertEquals(3, p.upgrades.rare.size()); assertEquals(3, new HashSet<>(p.upgrades.rare).size());
            assertTrue(p.upgrades.rare.stream().allMatch(c -> kind.equals(c.owner)));
            var common = p.upgrades.common.getFirst(); var rare = p.upgrades.rare.getFirst();
            assertThrows(IllegalArgumentException.class, () -> e.upgrades.choose(e, 1, e.epoch - 1, e.wave, common.name()));
            assertThrows(IllegalArgumentException.class, () -> e.upgrades.choose(e, 1, e.epoch, 1, common.name()));
            assertThrows(IllegalArgumentException.class, () -> choose(e, 1, Arrays.stream(Upgrades.Card.values()).filter(c -> c.owner == null && !p.upgrades.common.contains(c)).findFirst().orElseThrow()));
            choose(e, 1, rare); assertFalse(p.upgrades.done());
            assertThrows(IllegalArgumentException.class, () -> choose(e, 1, rare));
            choose(e, 1, common); assertTrue(p.upgrades.done()); assertEquals(1, p.upgrades.count(common));
            assertThrows(IllegalArgumentException.class, () -> choose(e, 1, common));
            chooseUpgrades(e); e.step(); finishCountdown(e); assertEquals(3, e.wave);
            clear(e); assertTrue(p.upgrades.rare.isEmpty());
        }
    }

    @Test void commonStatsStackComposeAndSurviveRevivalAndWaveRecoveryButResetWithAttempt() {
        Engine e = arena("ACE"); var p = e.players.get(1);
        for (var c : Upgrades.Card.values()) if (c.owner == null) add(p, c, 2);
        assertEquals(e.settings.playerDamage() * 1.2, Classes.damage(e, p), 1e-8);
        assertEquals(e.settings.playerRate() * 1.16, Classes.rate(e, p), 1e-8);
        assertEquals(1.12, Classes.speed(e, p), 1e-8); assertEquals(1.24, Classes.regen(e, p), 1e-8);
        assertEquals(e.settings.playerDashCost() * .92 * .92, Classes.dashCost(e, p), 1e-8);
        assertEquals(e.settings.playerHp() + 2, Upgrades.maxHp(e, p));
        assertEquals(e.settings.playerStamina() * 1.2, Upgrades.stamina(e, p), 1e-8);
        e.spawnOwned(p, p.x, p.y, Classes.damage(e, p));
        assertEquals(e.settings.playerBulletSpeed() * 1.3, Math.hypot(e.bullets.getLast().vx, e.bullets.getLast().vy), 1e-8);
        p.hp = 0; e.pickups.apply(e, e.players.get(2), Pickups.Kind.REVIVE);
        assertEquals(2, p.hp); assertEquals(2, p.upgrades.count(HARD_TO_KILL));
        assertEquals(Upgrades.stamina(e, p), p.stamina);
        Classes.heal(e, p, 100000); assertEquals(Upgrades.maxHp(e, p), p.hp);
        clear(e); chooseUpgrades(e); e.step(); finishCountdown(e);
        assertEquals(Upgrades.maxHp(e, p), p.hp); assertEquals(Upgrades.stamina(e, p), p.stamina);
        e.surrender(1); assertTrue(p.upgrades.count(HARD_TO_KILL) >= 2); assertFalse(e.upgrades.active);
        assertEquals(Upgrades.maxHp(e, p), p.hp);
        EncounterTestSupport.startPlaying(e, 1); assertEquals(0, p.upgrades.count(HARD_TO_KILL));
        assertEquals(e.settings.playerHp(), p.hp); assertEquals(e.settings.playerStamina(), p.stamina);
    }

    @Test void aceAndQueenRaresModifyRealAbilitiesIncludingFreshGrowthAfterRevival() {
        Engine e = arena("ACE"); var p = e.players.get(1);
        add(p, RED_BULL, 2); add(p, EXTRA_TANK, 2); add(p, OVERCLOCKED_REACTOR, 2);
        e.skill(1, e.epoch, "Q", 0, 0); e.skill(1, e.epoch, "E", 0, 0);
        assertEquals(360, p.kit.qUntil); assertEquals(e.settings.classes().aceMaxStacks() + 2, ((Ace)p.kit).stacks);
        assertEquals(Math.round(e.settings.classes().aceECooldown() * .64 * 60), p.kit.eReady);
        e = arena("QUEEN"); p = e.players.get(1); var q = (Queen)p.kit;
        add(p, BIG_FAMILY, 2); add(p, FAST_HATCHING, 2); add(p, DENSE_SWARM, 2);
        p.kit.reset(e, p); assertEquals(Upgrades.broodTicks(e, p), q.broodAt);
        for (int i = 0; i < 10; i++) { e.motionTick = q.broodAt; q.step(e, p); }
        assertEquals(e.settings.classes().queenMaxBrood() + 2, q.brood);
        q.castE(e, p, 0, 0); assertEquals((e.settings.classes().queenShieldCharges() + 2) * q.brood, q.shield);
        p.hp = 0; e.pickups.apply(e, e.players.get(2), Pickups.Kind.REVIVE);
        assertEquals(e.motionTick + Upgrades.broodTicks(e, p), q.broodAt);
    }

    @Test void frostRaresUseEachTargetsStacksAtImpactAndKeepMeltIntervalAfterOwnerLeaves() {
        Engine e = arena("CRYO"); var p = e.players.get(1); var target = e.targets.primary();
        timur(e).phase = TimurEncounter.Phase.FINAL; timur(e).bruno.defeat(e); timur(e).bruno.hp = 0;
        add(p, BITTER_COLD, 2); add(p, WIDE_MIST, 2); add(p, LASTING_FROST, 2);
        assertEquals(186, Upgrades.mistRadius(p), 1e-8);
        target.effects.stacks = 5; target.effects.meltAt = 10000;
        e.spawnOwned(p, e.body().x, e.body().y, 10); var shot = e.bullets.getLast(); e.step();
        assertEquals(e.bossMaxHp() - 11, e.body().hp, 1e-8); assertEquals(180, target.effects.meltInterval);
        assertEquals(6, target.effects.stacks);
        double beforeNukePath = target.hp();
        e.targets.damage(target, target.life(), 100, -1, 0, p.id);
        assertEquals(Engine.round(beforeNukePath - 112), target.hp());
        int melt = target.effects.meltAt;
        target.effects.melt(melt); assertEquals(5, target.effects.stacks); assertEquals(melt + 180, target.effects.meltAt);
        e.spawnOwned(p, e.body().x, e.body().y, 1); e.leave(1); e.step();
        assertEquals(180, target.effects.meltInterval); assertEquals(.02, shot.frostDamagePerStack);
        int stacks = target.effects.stacks;
        // A live Cryo's burst samples all consumed Frost before removing it.
        Engine second = arena("CRYO"); var caster = second.players.get(1); add(caster, BITTER_COLD, 2);
        second.targets.primary().effects.stacks = stacks;
        double before = second.body().hp;
        second.skill(1, second.epoch, "E", 0, 0);
        assertEquals(Engine.round(before - Engine.round(second.bossMaxHp() * second.settings.classes().cryoFreezeDamagePercent() / 100 * stacks * (1 + .02 * stacks))), second.body().hp);
    }

    @Test void voltRaresApplyToBlinkAndReactiveDischarge() {
        Engine e = arena("VOLT"); var p = e.players.get(1); var v = (Volt)p.kit;
        add(p, WIDE_SPARK, 2); add(p, LIVE_WIRE, 2); add(p, LONG_SHOCK, 2);
        double hp = e.body().hp; e.skill(1, e.epoch, "Q", e.body().x, e.body().y);
        assertEquals(hp - e.settings.classes().voltDischargeDamage() - 40, e.body().hp, 1e-8);
        assertEquals(Math.round((e.settings.classes().voltDischargeStunDuration() + 2) * 60), e.targets.primary().effects.stunUntil);
        assertEquals(e.settings.classes().voltDischargeRadius() * 1.2, e.classes.volt.effects.getLast().radius(), 1e-8);
        v.stacks = e.settings.classes().voltMaxCharges(); Classes.hurt(e, p, 1); e.classes.flushReactions(e);
        assertEquals(hp - 2 * (e.settings.classes().voltDischargeDamage() + 40), e.body().hp, 1e-8);
    }

    @Test void symbioteRaresUseLivingRosterHealthAndBirthSampleFallenAlliesPerHitBoss() {
        Engine e = arena("SYMBIOTE"); var p = e.players.get(1); var s = (Symbiote)p.kit;
        add(p, VITAL_SURGE, 2); add(p, DEEP_MARK, 2); add(p, FALLEN_ALLIES, 2);
        var ally = e.players.get(2); ally.hp = 0; e.join(3, "Spectator");
        assertEquals((e.settings.classes().symbioteMaxDamageBonusPercent() + 40) / 100, s.bonus(e, p), 1e-8);
        e.skill(1, e.epoch, "Q", e.body().x, e.body().y);
        assertEquals(1 + (e.settings.classes().symbioteQDamageBonusPercent() + 20) / 100, s.incomingDamage(e, p, e.targets.primary()), 1e-8);
        s.mark = null; double hp = e.body().hp;
        e.spawnOwned(p, e.body().x, e.body().y, 0); var shot = e.bullets.getLast();
        assertEquals(.01, shot.bossHpDamageFraction);
        ally.hp = 1; e.step(); assertEquals(Engine.round(hp - e.bossMaxHp() * .01), e.body().hp);
        e.spawnOwned(p, e.body().x, e.body().y, 0); assertEquals(0, e.bullets.getLast().bossHpDamageFraction);
        add(ally, HARD_TO_KILL, 2); ally.hp = Upgrades.maxHp(e, ally); assertEquals(0, s.bonus(e, p));
    }

    @Test void snapshotsShowCurrentAndNextWithoutChangingProgressAndPermitRepeatedCards() {
        Engine e = arena("ACE"); var p = e.players.get(1); clear(e);
        p.upgrades.common = List.of(QUICK_FEET, HARD_TO_KILL, EFFICIENT_DASH);
        @SuppressWarnings("unchecked") var snapshot = (Map<String, Object>)e.upgrades.snapshot(e, p);
        @SuppressWarnings("unchecked") var cards = (List<Map<String, Object>>)snapshot.get("common");
        assertEquals(e.settings.playerRate(), (double)cards.getFirst().get("current"));
        assertEquals(e.settings.playerRate() * 1.08, (double)cards.getFirst().get("next"), 1e-8);
        assertEquals(0, p.upgrades.count(QUICK_FEET));
        choose(e, 1, QUICK_FEET); chooseUpgrades(e); e.step(); finishCountdown(e); clear(e);
        p.upgrades.common = List.of(QUICK_FEET, HARD_TO_KILL, EFFICIENT_DASH);
        choose(e, 1, QUICK_FEET); assertEquals(2, p.upgrades.count(QUICK_FEET));
    }

    @Test void newCommonCardsImproveRealDashSweepsAndHealingWithoutChangingRevival() {
        Engine e = arena("ACE"); var p = e.players.get(1);
        add(p, JET_WINGS, 2); double x = p.x;
        e.input(p.id, e.epoch, 1, 1, 0, p.x + 100, p.y, false, true); e.step();
        assertEquals(x + e.settings.playerDashSpeed() * 1.16 * Engine.DT, p.x, 1e-8);
        assertEquals(e.motionTick + Engine.DASH_TICKS, p.dashUntil);
        assertEquals(e.motionTick + Engine.INVULNERABLE_TICKS, p.invulnerableUntil);
        p.beforeX = p.x - 100; p.beforeY = p.y;
        e.pickups.spawn(e, Pickups.Kind.HEART, p.x - 50, p.y + 47); p.hp = 1;
        e.pickups.step(e); assertEquals(1, e.pickups.drops.size());
        add(p, GRIPPING_FEET, 1); add(p, GOOD_ABSORPTION, 2);
        e.pickups.step(e); assertTrue(e.pickups.drops.isEmpty()); assertEquals(2.3, p.hp);
        p.hp = 0; e.pickups.apply(e, e.players.get(2), Pickups.Kind.REVIVE);
        assertEquals(2, p.hp); assertEquals(2, p.upgrades.count(GOOD_ABSORPTION));
        p.hp = 3; e.pickups.remember(e); p.hp = 1; p.buff.flags |= Pickups.REWIND;
        assertTrue(Pickups.rewind(e, p, 100)); assertEquals(3, p.hp);
    }

    @Test void newAceCardsExtendRefreshAndHitLimitButNotInitialOverloadDuration() {
        Engine e = arena("ACE"); var p = e.players.get(1); var a = (Ace)p.kit;
        for (var c : List.of(COASTING, IMPACT_INERTIA, AFTERBURN_THRUST, RED_ZONE)) add(p, c, 2);
        a.dash(e, p); assertEquals(126, a.stackUntil);
        e.motionTick = 125; a.step(e, p); assertEquals(1, a.stacks);
        e.motionTick = 126; a.step(e, p); assertEquals(0, a.stacks);
        a.castQ(e, p, 0, 0); assertEquals(1.8, a.speed(e, p), 1e-8);
        a.stacks = 5; assertEquals(1 + 5 * (e.settings.classes().aceStackDamagePercent() + 1) / 100, a.damage(e, p), 1e-8);
        a.castE(e, p, 0, 0); assertEquals(e.motionTick + 240, a.eUntil);
        var shot = new Engine.Bullet(); shot.definition = Projectiles.ACE; shot.owner = p.id;
        for (int i = 0; i < 50; i++) e.classes.hit(e, shot, e.targets.primary(), 1);
        assertEquals(a.overloadStart + 600, a.eUntil); a.step(e, p);
        assertEquals(a.eUntil + 126, a.stackUntil);
    }

    @Test void newQueenCardsAffectCompanionsOnlyAndExpandActualArrowInterception() {
        Engine e = arena("QUEEN"); var p = e.players.get(1); var q = (Queen)p.kit;
        for (var c : List.of(SELECT_BROOD, HOLD_FORMATION, COORDINATED_FIRE, WIDE_SHIELD)) add(p, c, 2);
        q.castQ(e, p, 0, 0); assertEquals(480, q.qUntil); e.classes.shoot(e, p);
        double own = Classes.damage(e, p);
        assertEquals(own, e.bullets.getFirst().damage);
        assertEquals(Engine.round(own * e.settings.classes().queenCompanionDamageMultiplier() * 1.24
                * (e.settings.classes().queenFocusDamageMultiplier() + .4)), e.bullets.getLast().damage);
        q.castE(e, p, 0, 0); var arrow = timur(e).rain.spawn(e, p.x, p.y + 114, 0, 0);
        for (int i = 0; i < ArrowRain.NODES; i++) {
            arrow.oldX[i] = arrow.x[i] = p.x + i;
            arrow.oldY[i] = arrow.y[i] = p.y + 114;
        }
        add(p, WIDE_SHIELD, 0); assertFalse(q.interceptArrow(e, p, arrow));
        add(p, WIDE_SHIELD, 2); int charges = q.shield;
        assertTrue(q.interceptArrow(e, p, arrow)); assertEquals(charges - 1, q.shield);
    }

    @Test void newCryoCardsApplyCooldownDurationDamageAndFreezeToEveryTarget() {
        Engine e = arena("CRYO"); var p = e.players.get(1); var c = (Cryo)p.kit;
        for (var card : List.of(DENSE_MIST, COLD_FRONT, DEEP_CHILL, PERMAFROST)) add(p, card, 2);
        c.castQ(e, p, 0, 0); assertEquals(480, c.mistUntil); assertEquals(480, c.qUntil);
        assertEquals(Math.round(e.settings.classes().cryoQCooldown() * .81 * 60), c.qReady);
        timur(e).phase = TimurEncounter.Phase.FINAL; timur(e).bruno.phase = Bruno.Phase.FIRING;
        e.targets.primary().effects.stacks = 10; e.targets.get(Engine.HitBoss.BRUNO).effects.stacks = 4;
        double primary = e.body().hp, secondary = timur(e).bruno.hp;
        c.castE(e, p, 0, 0);
        assertEquals(Engine.round(primary - Engine.round(e.bossMaxHp() * (e.settings.classes().cryoFreezeDamagePercent() + .2) / 100 * 10)), e.body().hp);
        assertEquals(Engine.round(secondary - Engine.round(e.combat().brunoHp() * (e.settings.classes().cryoFreezeDamagePercent() + .2) / 100 * 4)), timur(e).bruno.hp);
        assertEquals(360, e.targets.primary().effects.freezeUntil); assertEquals(360, e.targets.primary().effects.freezeStunUntil);
        assertEquals(360, e.targets.get(Engine.HitBoss.BRUNO).effects.freezeUntil); assertEquals(.4, e.targets.get(Engine.HitBoss.BRUNO).effects.freezePower, 1e-8);
        assertEquals(360, c.eUntil);
    }

    @Test void newVoltCardsSampleEmpoweredShotsAndReduceBothBlinkCooldowns() {
        Engine e = arena("VOLT"); var p = e.players.get(1); var v = (Volt)p.kit;
        for (var c : List.of(HIGH_VOLTAGE, IMPULSE_ACCELERATOR, STABLE_OVERLOAD, SHORT_CIRCUIT)) add(p, c, 2);
        v.stacks = e.settings.classes().voltMaxCharges();
        assertEquals(e.settings.playerRate() * e.settings.classes().voltChargedFireRate() * 1.2, Classes.rate(e, p), 1e-8);
        e.classes.shoot(e, p); var shot = e.bullets.getLast();
        assertEquals(Engine.round(e.settings.playerDamage() * e.settings.classes().voltDamageMultiplier()
                * (e.settings.classes().voltChargedDamageMultiplier() + .3)), shot.damage);
        assertEquals(Projectiles.EMPOWERED_VOLT, shot.definition);
        v.castQ(e, p, p.x, p.y); assertEquals(Math.round(e.settings.classes().voltQCooldown() * .81 * 60), v.qReady);
        v.castE(e, p, 0, 0); assertEquals(Math.round((e.settings.classes().voltEDuration() + 2) * 60), v.eUntil);
        long reduced = Math.round(Math.min(e.settings.classes().voltQCooldown(), e.settings.classes().voltOvervoltageQCooldown()) * .81 * 60);
        assertEquals(reduced, v.qReady); v.qReady = 0; v.castQ(e, p, p.x, p.y); assertEquals(reduced, v.qReady);
        v.stacks = 0; assertEquals(Projectiles.EMPOWERED_VOLT, shot.definition);
    }

    @Test void newSymbioteCardsComposeDonorAndRecipientHealingOnceAndPreserveFractions() {
        Engine e = arena("SYMBIOTE"); var p = e.players.get(1); var ally = e.players.get(2); var s = (Symbiote)p.kit;
        for (var c : List.of(LONG_CONTACT, STRONG_LINK, SHARED_BLOOD, GENEROUS_DONOR)) add(p, c, 2);
        add(p, GOOD_ABSORPTION, 1); add(ally, GOOD_ABSORPTION, 2);
        ally.x = p.x + 10; ally.y = p.y; p.hp = ally.hp = 1;
        s.heart(e, p);
        assertEquals(Engine.round(1 + e.settings.classes().symbioteHeartHeal() * 1.15), p.hp);
        assertEquals(Engine.round(1 + e.settings.classes().symbioteAllyHeartHeal() * 1.3 * 1.3), ally.hp);
        p.hp = Upgrades.maxHp(e, p); s.castQ(e, p, e.body().x, e.body().y);
        assertEquals(Math.round((e.settings.classes().symbioteQDuration() + 2) * 60), s.qUntil);
        s.castE(e, p, 0, 0); assertEquals(Math.round((e.settings.classes().symbioteEDuration() + 3) * 60), s.eUntil);
        ally.hp = 1;
        for (int i = 0; i < 10; i++) e.classes.dealtDamage(e, p.id, .1);
        double healing = (e.settings.classes().symbioteLifestealPercent() + 4) / 100 * 1.3;
        assertEquals(Engine.round(1 + Math.floor((healing + 1e-9) * 10) / 10), ally.hp);
        assertEquals(healing - Math.floor((healing + 1e-9) * 10) / 10, s.allyRemainder, 1e-8);
    }

    @Test void extendedPoolsKeepAllSevenRaresIncludingSoloSymbioteLinksAndSkipReachedFloors() {
        for (String kind : List.of("ACE", "QUEEN", "CRYO", "VOLT", "SYMBIOTE")) {
            Engine e = arena(kind); e.leave(2); e.wave = 2; var p = e.players.get(1);
            assertEquals(11, Arrays.stream(Upgrades.Card.values()).filter(c -> c.owner == null && Upgrades.available(p, c)).count());
            List<Upgrades.Card> pool = Arrays.stream(Upgrades.Card.values()).filter(c -> kind.equals(c.owner) && Upgrades.available(p, c)).toList();
            assertEquals(7, pool.size());
            for (var expected : pool) {
                for (var c : pool) add(p, c, c == expected ? 0 : Upgrades.STACK_LIMIT);
                e.upgrades.open(e); assertEquals(List.of(expected), p.upgrades.rare);
            }
        }
        Engine e = arena("CRYO"); var p = e.players.get(1); e.wave = 2;
        add(p, COLD_FRONT, 100); add(p, QUICK_FEET, 1000);
        assertEquals(1.0 / 60, Upgrades.value(e, p, COLD_FRONT)); assertEquals(100, Upgrades.value(e, p, QUICK_FEET));
        e.upgrades.open(e); assertFalse(p.upgrades.rare.contains(COLD_FRONT)); assertFalse(p.upgrades.common.contains(QUICK_FEET));
    }

    @Test void rayPoolsReplaceProjectileCardsAndRestrictRaresToCompatibleBranchesAndCaps() {
        for (var node : MetaProgress.Node.values()) {
            Engine e = arena("CRYO"); var p = e.players.get(1); p.equipped = node; e.wave = 2;
            boolean ray = Cryo.usesBeam(p);
            assertEquals(11, Arrays.stream(Upgrades.Card.values()).filter(c -> c.owner == null && Upgrades.available(p, c)).count());
            assertEquals(!ray, Upgrades.available(p, QUICK_FEET)); assertEquals(!ray, Upgrades.available(p, BALLISTICS));
            assertEquals(ray, Upgrades.available(p, FROST_PULSES)); assertEquals(ray, Upgrades.available(p, WIDE_RAY));
            assertEquals(ray, Upgrades.available(p, GROWING_COLD));
            assertEquals(node == MetaProgress.Node.WINTER_BEAM, Upgrades.available(p, STRONG_PIERCING));
            for (var expected : Upgrades.Card.values()) {
                p.upgrades.reset();
                for (var c : Upgrades.Card.values()) if (c != expected) add(p, c, c.limit());
                e.upgrades.open(e);
                var offers = expected.owner == null ? p.upgrades.common : p.upgrades.rare;
                if (Upgrades.available(p, expected) && (expected.owner == null || expected.owner.equals("CRYO"))) {
                    // Some zero-base cards have no effective gain and must remain excluded.
                    if (expected == GROWING_COLD || expected == STRONG_PIERCING || expected == WIDE_RAY || expected == FROST_PULSES)
                        assertEquals(List.of(expected), offers);
                } else assertFalse(offers.contains(expected));
            }
            p.upgrades.reset();
            for (var c : Upgrades.Card.values()) add(p, c, c.limit());
            add(p, GROWING_COLD, 9); e.upgrades.open(e);
            assertEquals(ray ? List.of(GROWING_COLD) : List.of(), p.upgrades.rare);
            add(p, GROWING_COLD, 10); e.upgrades.open(e); assertTrue(p.upgrades.rare.isEmpty());
        }
    }

    @Test void symbiotePoolsUseBranchCardsAndRemoveCappedOrIneffectiveBonuses() {
        for (var node : List.of(MetaProgress.Node.LIFE_FORCE, MetaProgress.Node.LEECH, MetaProgress.Node.INSATIABLE, MetaProgress.Node.NUTRIENTS, MetaProgress.Node.OVERGROWTH)) {
            Engine e = arena("SYMBIOTE"); var p = e.players.get(1); p.equipped = node; e.wave = 2;
            boolean leech = SymbiotePassive.leech(p), colony = SymbiotePassive.colony(p);
            assertEquals(11, Arrays.stream(Upgrades.Card.values()).filter(c -> c.owner == null && Upgrades.available(p, c)).count());
            assertEquals(leech, Upgrades.available(p, REGENERATIVE_TISSUE)); assertEquals(leech, Upgrades.available(p, LONG_TENDRIL));
            assertEquals(!leech, Upgrades.available(p, QUICK_FEET)); assertEquals(!leech, Upgrades.available(p, BALLISTICS));
            assertTrue(Upgrades.available(p, FALLEN_ALLIES));
            assertEquals(node == MetaProgress.Node.INSATIABLE, Upgrades.available(p, FAST_METABOLISM));
            assertEquals(colony, Upgrades.available(p, VIRULENT_SPORES)); assertEquals(colony, Upgrades.available(p, PERSISTENT_COLONY));
            assertEquals(node == MetaProgress.Node.OVERGROWTH, Upgrades.available(p, SPRAWLING_COLONY));
            for (var card : List.of(REGENERATIVE_TISSUE, LONG_TENDRIL, FAST_METABOLISM, VIRULENT_SPORES, PERSISTENT_COLONY, SPRAWLING_COLONY, FALLEN_ALLIES)) {
                p.upgrades.reset();
                for (var other : Upgrades.Card.values()) if (other != card) add(p, other, other.limit());
                e.upgrades.open(e);
                assertEquals(Upgrades.available(p, card) ? List.of(card) : List.of(), card.owner == null ? p.upgrades.common : p.upgrades.rare);
                add(p, card, card.limit()); e.upgrades.open(e);
                assertTrue(p.upgrades.common.isEmpty()); assertTrue(p.upgrades.rare.isEmpty());
            }
        }
        Engine e = arena("SYMBIOTE"); var p = e.players.get(1); p.equipped = MetaProgress.Node.LEECH;
        p.upgrades.common = List.of(REGENERATIVE_TISSUE, LONG_TENDRIL); p.upgrades.rare = List.of(FALLEN_ALLIES);
        add(p, REGENERATIVE_TISSUE, 2); add(p, LONG_TENDRIL, 2); add(p, FALLEN_ALLIES, 2);
        var snapshot = (Map<?, ?>)e.upgrades.snapshot(e, p);
        var common = (List<?>)snapshot.get("common"); var classes = (Map<?, ?>)snapshot.get("classes");
        assertEquals(.7, (double)((Map<?, ?>)common.get(0)).get("current"), 1e-8);
        assertEquals(.8, (double)((Map<?, ?>)common.get(0)).get("next"), 1e-8);
        assertEquals(480.0, classes.get("symbioteLeechRange")); assertEquals(.7, (double)classes.get("symbioteLeechHealing"), 1e-8);
        var rare = (Map<?, ?>)((List<?>)snapshot.get("rare")).getFirst();
        assertEquals("%/ally", rare.get("unit")); assertEquals(30.0, rare.get("current")); assertEquals(45.0, rare.get("next"));
        p.equipped = MetaProgress.Node.LIFE_FORCE;
        assertEquals(1.0, Upgrades.value(e, p, FALLEN_ALLIES));
    }

    @Test void growingColdCardDisplaysBothStackedGrowthAndCapAndStopsAtTen() {
        Engine e = arena("CRYO"); var p = e.players.get(1); p.equipped = MetaProgress.Node.BEAM;
        p.upgrades.rare = List.of(GROWING_COLD);
        for (int count : new int[] {0, 1, 2, 3, 9, 10}) {
            add(p, GROWING_COLD, count);
            var snapshot = (Map<?, ?>)e.upgrades.snapshot(e, p);
            var card = (Map<?, ?>)((List<?>)snapshot.get("rare")).getFirst();
            assertEquals(5.0 * count, card.get("current"));
            assertEquals(5.0 * Math.min(10, count + 1), card.get("next"));
            var cap = (Map<?, ?>)card.get("secondary");
            assertEquals(25.0 * count, cap.get("current")); assertEquals(25.0 * Math.min(10, count + 1), cap.get("next"));
        }
        add(p, FROST_PULSES, 2); add(p, QUICK_FEET, 10);
        assertEquals(e.settings.playerRate() * 1.16, Classes.rate(e, p), 1e-8);
        assertEquals(e.settings.playerRate() * 1.16, ((Map<?, ?>)((Map<?, ?>)e.upgrades.snapshot(e, p)).get("stats")).get("playerRate"));
    }

}
