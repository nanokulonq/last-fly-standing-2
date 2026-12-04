package game;

import static game.Upgrades.Card.*;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class CryoUpgradesTest {
    private Engine arena(MetaProgress.Node node, double dps) throws Exception {
        Engine e = MetaProgressTest.arena(node, 180000, 10000);
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        e.settings = SettingsPatch.read(json, json.readTree("{\"classes\":{\"cryoBeamDps\":" + dps + "}}"), e.settings);
        e.players.get(1).fire = true;
        return e;
    }
    private void hit(Engine e) { e.motionTick++; e.players.get(1).kit.aimWeapon(e, e.players.get(1)); }
    private void hits(Engine e, int count) { for (int i = 0; i < count; i++) hit(e); }

    @Test void tenStackGrowthScalesBothPerSecondGainAndFiveSecondCap() throws Exception {
        for (int cards : new int[] {1, 2, 3, 10}) {
            Engine e = arena(MetaProgress.Node.BEAM, 60); var p = e.players.get(1); var target = e.targets.all().getFirst();
            p.upgrades.stacks[GROWING_COLD.ordinal()] = cards;
            hits(e, 59); double hp = target.hp(); hit(e);
            assertEquals(1 + .05 * cards, hp - target.hp(), .100001);
            hits(e, 240); hp = target.hp(); hit(e);
            assertEquals(1 + .25 * cards, hp - target.hp(), .100001);
            hits(e, 10); hp = target.hp(); hit(e);
            assertEquals(1 + .25 * cards, hp - target.hp(), .100001);
        }
    }

    @Test void contactGraceUsesMotionTimeAndResetsOnLifeDeathAndKitReset() throws Exception {
        Engine e = arena(MetaProgress.Node.BEAM, 60); var p = e.players.get(1); var target = e.targets.all().getFirst();
        p.upgrades.stacks[GROWING_COLD.ordinal()] = 10;
        hits(e, 300);
        double hp = target.hp(); e.motionTick += 29; hit(e); assertEquals(3.5, hp - target.hp(), 1e-8);
        // A paused simulation does not expire or advance contact time.
        e.tick += 600; hp = target.hp(); hit(e); assertEquals(3.5, hp - target.hp(), 1e-8);
        e.motionTick += 30; hp = target.hp(); hit(e); assertEquals(1, hp - target.hp(), 1e-8);
        hits(e, 120); target.nextStage(); hp = target.hp(); hit(e); assertEquals(1, hp - target.hp(), 1e-8);
        hits(e, 60); p.kit.died(e, p); hp = target.hp(); hit(e); assertEquals(1, hp - target.hp(), 1e-8);
        hits(e, 60); p.kit.reset(e, p); hp = target.hp(); hit(e); assertEquals(1, hp - target.hp(), 1e-8);
        assertEquals(10, p.upgrades.count(GROWING_COLD));
    }

    @Test void piercingTargetsKeepIndependentContactAndNeverShareAccumulatedBonuses() throws Exception {
        Engine e = arena(MetaProgress.Node.WINTER_BEAM, 60); var p = e.players.get(1);
        ((MetaProgressTest.Target)e.targets.all().get(2)).enabled = false;
        p.upgrades.stacks[GROWING_COLD.ordinal()] = 10;
        hits(e, 300);
        var first = (MetaProgressTest.Target)e.targets.all().get(0); var second = e.targets.all().get(1);
        first.enabled = false; hits(e, 31); first.enabled = true;
        double a = first.hp(), b = second.hp(); hit(e);
        assertEquals(1, a - first.hp(), 1e-8);
        assertEquals(1.75, b - second.hp(), .100001);
        assertEquals(1000, e.targets.all().get(2).hp());
    }

    @Test void strongPiercingStacksToFullSecondTargetDamageAndNeverHitsThird() throws Exception {
        for (int cards = 0; cards <= 6; cards++) {
            Engine e = arena(MetaProgress.Node.WINTER_BEAM, 3); var p = e.players.get(1);
            p.upgrades.stacks[STRONG_PIERCING.ordinal()] = cards;
            hits(e, 60);
            assertEquals(997, e.targets.all().get(0).hp(), 1e-8);
            assertEquals(1000 - 3 * Math.min(1, .5 + cards * .1), e.targets.all().get(1).hp(), 1e-8);
            assertEquals(1000, e.targets.all().get(2).hp());
        }
    }

    @Test void wideRayChangesActualHitGeometryWithoutChangingDps() throws Exception {
        Engine e = arena(MetaProgress.Node.BEAM, 3); var p = e.players.get(1); p.y = 524;
        hits(e, 60); assertEquals(1000, e.targets.all().getFirst().hp());
        p.upgrades.stacks[WIDE_RAY.ordinal()] = 10;
        hits(e, 60); assertEquals(997, e.targets.all().getFirst().hp(), 1e-8);
        assertEquals(12, Upgrades.beamWidth(p), 1e-8);
        // Projectile traces still use point geometry; the expanded contact is ray-only.
        var ray = new Engine.Bullet(); ray.x = 100; ray.y = 524;
        assertFalse(Double.isFinite(e.encounter.contact(e, ray, 1000, 524).entry()));
        assertTrue(Double.isFinite(e.encounter.contact(e, ray, 1000, 524, 6).entry()));
    }
}
