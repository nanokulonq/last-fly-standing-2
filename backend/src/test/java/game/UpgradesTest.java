package game;

import static game.EncounterTestSupport.*;
import static game.Upgrades.Card.*;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class UpgradesTest {
    private Engine arena(String kind) {
        Engine e = new Engine(List.of(Encounters.TIMUR));
        e.join(1, "Host"); e.join(2, "Ally"); e.selectClass(1, kind); e.start(1);
        return e;
    }
    private void add(Engine.Player p, Upgrades.Card card, int count) { p.upgrades.stacks[card.ordinal()] = count; }
    private void clear(Engine e) {
        timur(e).phase = TimurEncounter.Phase.FINAL; timur(e).bruno.defeat(e); timur(e).bruno.hp = 0;
        e.body().hp = 0; e.checkWaveClear(); e.frame();
    }
    private void choose(Engine e, int id, Upgrades.Card card) { e.upgrades.choose(e, id, e.epoch, e.wave, card.name()); }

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
            chooseUpgrades(e); e.step(); assertEquals(3, e.wave);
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
        clear(e); chooseUpgrades(e); e.step();
        assertEquals(Upgrades.maxHp(e, p), p.hp); assertEquals(Upgrades.stamina(e, p), p.stamina);
        e.surrender(1); assertTrue(p.upgrades.count(HARD_TO_KILL) >= 2); assertFalse(e.upgrades.active);
        assertEquals(Upgrades.maxHp(e, p), p.hp);
        e.start(1); assertEquals(0, p.upgrades.count(HARD_TO_KILL));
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
        choose(e, 1, QUICK_FEET); chooseUpgrades(e); e.step(); clear(e);
        p.upgrades.common = List.of(QUICK_FEET, HARD_TO_KILL, EFFICIENT_DASH);
        choose(e, 1, QUICK_FEET); assertEquals(2, p.upgrades.count(QUICK_FEET));
    }
}
