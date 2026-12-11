package game;

import static game.EncounterTestSupport.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class VoltTest {
    Engine arena(String patch, boolean kirill) throws Exception {
        var json = new ObjectMapper(); ObjectNode settings = json.valueToTree(Settings.defaults());
        settings.put("playerHp",1000).put("bossHp",100000).put("bossSpeed",0).put("playerDashCost",0).put("playerRate",10);
        ((ObjectNode)settings.get("classes")).setAll((ObjectNode)json.readTree(patch));
        ((ObjectNode)settings.get("kirill")).put("speed",0).put("obstacleCount",0);
        Engine e = new Engine(List.of(kirill ? Encounters.KIRILL : Encounters.TIMUR));
        e.settings = json.treeToValue(settings,Settings.class); e.join(1,"Volt"); e.join(2,"Peer");
        e.selectClass(1,"VOLT"); e.selectClass(2,"VOLT"); EncounterTestSupport.startPlaying(e, 1);
        if (e.encounter instanceof TimurEncounter fight) {
            fight.rain.nextSpawn = fight.kickCooldown = fight.bossCooldown = 1e9;
            fight.volleyIn = Integer.MAX_VALUE;
        }
        e.players.get(1).x=500; e.players.get(1).y=800;
        return e;
    }
    Engine arena() throws Exception { return arena("{}",false); }
    @Test void onlySuccessfulFreshDashesAddPersistentBoundedCharges() throws Exception {
        Engine e=arena(); var p=e.players.get(1);
        e.input(1,e.epoch,1,1,0,1800,800,false,true); e.step(); assertEquals(1,((Volt)p.kit).stacks);
        for(int i=0;i<80;i++) { e.input(1,e.epoch,i+2,0,0,1800,800,false,true); e.step(); }
        assertEquals(1,((Volt)p.kit).stacks);
        for(int i=0;i<40;i++) Classes.dash(e,p);
        assertEquals(10,((Volt)p.kit).stacks);
        for(int i=0;i<600;i++) e.step(); assertEquals(10,((Volt)p.kit).stacks);
        e.state=Engine.State.DEFEAT; EncounterTestSupport.startPlaying(e, 1); assertEquals(0,((Volt)p.kit).stacks);
    }
    @Test void partialAndFullChargeScaleWeaponStatsAndPreserveDamageAtBirth() throws Exception {
        Engine e=arena(); var p=e.players.get(1);
        assertEquals(e.settings.playerDamage(),Classes.damage(e,p));
        ((Volt)p.kit).stacks=9;
        assertEquals(e.settings.playerDamage()*1.9,Classes.damage(e,p),1e-8);
        assertEquals(e.settings.playerRate()*1.9,Classes.rate(e,p),1e-8);
        e.classes.shoot(e,p); var partial=e.bullets.getLast();
        assertSame(Projectiles.VOLT, partial.definition);
        Classes.dash(e,p); assertEquals(e.settings.playerDamage()*2,Classes.damage(e,p));
        assertEquals(e.settings.playerRate()*2,Classes.rate(e,p));
        e.classes.shoot(e,p); var shot=e.bullets.getLast(); assertEquals(4,shot.definition.styleId());
        double damage=shot.damage; Classes.hurt(e,p,1); assertEquals(8,((Volt)p.kit).stacks);
        assertEquals(Engine.round(e.settings.playerDamage()*1.9), partial.damage);
        assertEquals(e.settings.playerDamage()*1.8,Classes.damage(e,p),1e-8);
        assertEquals(4,shot.definition.styleId()); assertEquals(damage,shot.damage);
        e.leave(1); e.classes.hit(e,shot,e.targets.primary(),damage); assertEquals(0,e.targets.primary().effects.stacks);
    }
    @Test void reactiveDischargeRequiresActualDamageAndPaysEvenWithNoEnemyInRange() throws Exception {
        Engine e=arena(); var p=e.players.get(1); ((Volt)p.kit).stacks=2;
        Classes.hurt(e,p,0); assertEquals(2,((Volt)p.kit).stacks); assertTrue(e.classes.volt.effects.isEmpty());
        Classes.hurt(e,p,1); assertEquals(0,((Volt)p.kit).stacks); assertEquals(1,e.classes.volt.effects.size());
        assertFalse(e.targets.stunned(e.targets.primary()));
        Classes.hurt(e,p,1); assertEquals(1,e.classes.volt.effects.size());
        ((Volt)p.kit).stacks=2; p.invulnerableUntil=100;
        e.spawn(1,p.x,p.y,0,0,1,0); e.step(); assertEquals(2,((Volt)p.kit).stacks);
        p.invulnerableUntil=0; e.pickups.remember(e); p.hp=1; p.buff.flags|=Pickups.REWIND;
        assertFalse(Classes.hurt(e,p,1)); assertEquals(2,((Volt)p.kit).stacks); assertEquals(1,e.classes.volt.effects.size());
    }
    @Test void dischargeStunsBothNearbyBossesRefreshesWithoutChangingFrostAndExpiresExactly() throws Exception {
        Engine e=arena(); var p=e.players.get(1); timur(e).phase=TimurEncounter.Phase.FINAL;
        timur(e).bruno.phase=Bruno.Phase.FIRING; timur(e).bruno.x=e.body().x; e.body().y=Bruno.Y;
        p.x=e.body().x+200+53; p.y=e.body().y; ((Volt)p.kit).stacks=10;
        e.targets.primary().effects.stacks=3; Classes.hurt(e,p,1);
        assertTrue(e.targets.stunned(e.targets.primary())); assertTrue(e.targets.stunned(e.targets.get(Engine.HitBoss.BRUNO)));
        assertEquals(3,e.targets.primary().effects.stacks); assertEquals(0,e.targets.primary().effects.freezeUntil);
        e.motionTick=30; Classes.hurt(e,p,1); assertEquals(90,e.targets.primary().effects.stunUntil);
        e.motionTick=89; assertEquals(0,e.classes.scale(e, e.targets.primary()));
        e.motionTick=90; assertEquals(.91,e.classes.scale(e, e.targets.primary()),1e-9);
        p.x+=.01; ((Volt)p.kit).stacks=2; e.targets.all().forEach(target -> target.effects.stunUntil = 0); Classes.hurt(e,p,1);
        assertFalse(e.targets.stunned(e.targets.primary())); assertTrue(e.targets.stunned(e.targets.get(Engine.HitBoss.BRUNO)));
    }
    @Test void blinkTeleportsImmediatelyClampsDestinationCancelsDisplacementAndDoesNotSpendCharges() throws Exception {
        Engine e=arena(); var p=e.players.get(1); ((Volt)p.kit).stacks=3;
        p.dashUntil=100; p.dashRequested=true; p.forcedUntil=100; p.pullUntil=100; p.invulnerableUntil=100;
        e.skill(1,e.epoch,"Q",-100,3000);
        assertEquals(20,p.x); assertEquals(ArenaBounds.HEIGHT - 20,p.y); assertEquals(p.x,p.beforeX); assertEquals(p.y,p.beforeY);
        assertEquals(1,((Volt)p.kit).blinkSerial); assertEquals(3,((Volt)p.kit).stacks); assertFalse(p.dashRequested);
        assertEquals(0,p.dashUntil); assertEquals(0,p.pullUntil); assertEquals(0,p.forcedUntil); assertEquals(100,p.invulnerableUntil);
        assertEquals(360,p.kit.qReady); assertEquals(1,e.classes.volt.effects.getFirst().kind());
        e.skill(1,e.epoch,"Q",1000,600); assertEquals(20,p.x); assertEquals(1,((Volt)p.kit).blinkSerial);
        p.kit.qReady=0; e.skill(1,e.epoch,"Q",30,1050);
        assertEquals(30,p.x); assertEquals(1050,p.y); assertEquals(2,((Volt)p.kit).blinkSerial);
    }
    @Test void blinkRejectsStaleDeadStunnedAndCutsceneCasts() throws Exception {
        Engine e=arena(); var p=e.players.get(1); double x=p.x;
        e.skill(1,e.epoch-1,"Q",20,20); p.stunnedUntil=100; e.skill(1,e.epoch,"Q",20,20);
        assertEquals(x,p.x); p.stunnedUntil=0; p.hp=0; e.skill(1,e.epoch,"E",20,20); assertEquals(0,p.kit.eUntil);
        p.hp=10; timur(e).bruno.phase=Bruno.Phase.INTRO; e.skill(1,e.epoch,"Q",20,20); assertEquals(x,p.x);
    }
    @Test void overvoltagePinsChargesAndShortensExistingAndFutureBlinkCooldownsUntilExpiry() throws Exception {
        Engine e=arena(); var p=e.players.get(1); p.kit.qReady=360;
        e.skill(1,e.epoch,"E",0,0); assertEquals(10,((Volt)p.kit).stacks); assertEquals(600,p.kit.eUntil);
        assertEquals(3600,p.kit.eReady); assertEquals(120,p.kit.qReady);
        Classes.hurt(e,p,1); assertEquals(10,((Volt)p.kit).stacks);
        e.motionTick=120; e.skill(1,e.epoch,"Q",1800,900); assertEquals(240,p.kit.qReady);
        e.motionTick=600; Classes.hurt(e,p,1); assertEquals(8,((Volt)p.kit).stacks);
        e.skill(1,e.epoch,"Q",100,100); assertEquals(960,p.kit.qReady);
        e.skill(1,e.epoch,"E",0,0); assertEquals(8,((Volt)p.kit).stacks);
    }
    @Test void customBalanceControlsEveryVoltStatAndSharedDischargeDamage() throws Exception {
        Engine e=arena("""
                {"voltDamageMultiplier":3,"voltMaxCharges":4,"voltDashCharges":2,"voltDischargeCost":1,
                 "voltDischargeRadius":75,"voltDischargeStunDuration":2,"voltDischargeDamage":12.3,
                 "voltChargedDamageMultiplier":4,"voltChargedFireRate":20,"voltQCooldown":3,
                 "voltECooldown":8,"voltEDuration":4,"voltOvervoltageQCooldown":0.5}
                """,false); var p=e.players.get(1);
        Classes.dash(e,p); Classes.dash(e,p); assertEquals(4,((Volt)p.kit).stacks);
        assertEquals(e.settings.playerDamage()*12,Classes.damage(e,p)); assertEquals(100,Classes.rate(e,p));
        e.skill(1,e.epoch,"Q",e.body().x,e.body().y); assertEquals(180,p.kit.qReady);
        assertEquals(e.bossMaxHp()-12.3,e.body().hp); assertEquals(120,e.targets.primary().effects.stunUntil);
        e.skill(1,e.epoch,"E",0,0); assertEquals(480,p.kit.eReady); assertEquals(240,p.kit.eUntil); assertEquals(30,p.kit.qReady);
    }
    @Test void kirillStunPausesPhaseBookAndContactDamageButPreservesSolidBody() throws Exception {
        Engine e=arena("{}",true); var p=e.players.get(1); p.x=p.beforeX=e.body().x; p.y=p.beforeY=e.body().y;
        e.targets.primary().effects.stunUntil=100; double hp=p.hp; e.step();
        assertEquals(1,kirill(e).started); assertEquals(0,kirill(e).bookTick); assertEquals(hp,p.hp);
        assertTrue(Math.hypot(p.x-e.body().x,p.y-e.body().y)>20);
    }
    @Test void snapshotCarriesStunAndBlinkSerialWithoutConsumingEffectsAndPoolsAreBounded() throws Exception {
        Engine e=arena(); var p=e.players.get(1); e.skill(1,e.epoch,"Q",e.body().x,e.body().y);
        int size=e.classes.volt.frameBytes(e,true);
        ByteBuffer b=ByteBuffer.wrap(e.snapshotFrame()).order(ByteOrder.LITTLE_ENDIAN); int offset=b.limit()-size;
        assertEquals(Volt.MAGIC,b.getInt(offset)); assertEquals(60,b.getInt(offset+4));
        assertEquals(1,b.getInt(offset+20)); assertEquals(0,b.getInt(b.limit()-4)); assertEquals(1,e.classes.volt.effects.size());
        assertTrue(e.frame().length>e.snapshotFrame().length); assertTrue(e.classes.volt.effects.isEmpty());
        p.kit.eUntil=100; ((Volt)p.kit).stacks=10; for(int i=0;i<200;i++) Classes.hurt(e,p,.1);
        assertEquals(128,e.classes.volt.effects.size()); assertEquals(10,((Volt)p.kit).stacks);
        e.finish(Engine.State.DEFEAT); e.lobby(1); assertTrue(e.classes.volt.effects.isEmpty()); assertEquals(0,e.targets.primary().effects.stunUntil);
    }
    @Test void configuredBlinkDamageUsesWaveClearAndStatisticsPath() throws Exception {
        Engine e=arena("{\"voltDischargeDamage\":10}",false); timur(e).phase=TimurEncounter.Phase.FINAL;
        timur(e).bruno.phase=Bruno.Phase.COMPLETE; timur(e).bruno.hp=0; e.body().hp=1;
        e.skill(1,e.epoch,"Q",e.body().x,e.body().y); assertTrue(e.waveCleared); assertEquals(0,e.body().hp);
        assertEquals(1,e.classes.volt.effects.size());
        chooseUpgrades(e); e.step(); finishCountdown(e); assertEquals(0,((Volt)e.players.get(1).kit).stacks); assertTrue(e.classes.volt.effects.isEmpty());
    }
    @Test void reactiveDamageCannotClearAHazardListDuringItsCollisionTraversal() throws Exception {
        for(boolean lethal : new boolean[]{false,true}) {
            Engine e=arena("{\"voltDischargeDamage\":10}",false); var p=e.players.get(1);
            timur(e).bruno.phase=Bruno.Phase.FIRING; timur(e).bruno.hp=1; e.targets.get(Engine.HitBoss.BRUNO).effects.stunUntil=100;
            p.x=timur(e).bruno.x; p.y=Bruno.Y; ((Volt)p.kit).stacks=2;
            if(lethal) { p.hp=1; e.players.get(2).hp=0; }
            timur(e).rain.spawn(e,p.x,p.y,0,0);
            assertDoesNotThrow(e::step); assertTrue(timur(e).rain.arrows.isEmpty());
            assertEquals(0,timur(e).bruno.hp); assertEquals(1,e.classes.volt.effects.size());
            if(lethal) assertEquals(Engine.State.DEFEAT,e.state); else assertEquals(Bruno.Phase.OUTRO,timur(e).bruno.phase);
        }
    }
    @Test void reactiveDamageRoundsEachDischargeBeforeCombiningSameTickTotals() throws Exception {
        Engine e=arena("{\"voltDischargeDamage\":0.15}",false); var p=e.players.get(1);
        p.x=e.body().x; p.y=e.body().y; ((Volt)p.kit).stacks=4;
        Classes.hurt(e,p,.1); Classes.hurt(e,p,.1);
        assertEquals(e.bossMaxHp(),e.body().hp); e.classes.flushReactions(e);
        assertEquals(e.bossMaxHp()-.4,e.body().hp,1e-9);
    }
    @Test void blinkClearsIntersectingHazardsOnlyAtArrivalAndPreservesOrdinaryShotsAndDrops() throws Exception {
        Engine e=arena();
        var departure=timur(e).rain.spawn(e,500,800,0,0);
        var path=timur(e).rain.spawn(e,750,800,0,0);
        var near=timur(e).rain.spawn(e,1000,800,0,0);
        var touching=timur(e).rain.spawn(e,1300,800,0,0);
        var far=timur(e).rain.spawn(e,1400,800,0,0);
        var nearGate=timur(e).turnstiles.spawn(e,1100,800,0,0,0);
        var farGate=timur(e).turnstiles.spawn(e,1600,800,0,0,0);
        e.spawn(1,1000,800,0,0,1,0); int hostile=e.bullets.getLast().id;
        e.spawn(1,1600,800,0,0,1,0); int distant=e.bullets.getLast().id;
        e.spawn(0,1000,800,0,0,1,0); int friendly=e.bullets.getLast().id;
        e.pickups.spawn(e,Pickups.Kind.HEART,1000,800);
        e.frame(); e.skill(1,e.epoch,"Q",1000,800);
        assertTrue(timur(e).rain.arrows.containsAll(List.of(departure,path,far)));
        assertFalse(timur(e).rain.arrows.contains(near)); assertFalse(timur(e).rain.arrows.contains(touching));
        assertEquals(1,timur(e).turnstiles.size()); assertEquals(1,e.pickups.drops.size());
        assertEquals(2,e.bullets.size());
        assertEquals(java.util.Set.of(distant,friendly),new java.util.HashSet<>(e.bullets.stream().map(b->b.id).toList()));
        assertFalse(e.bullets.stream().anyMatch(b->b.id==hostile));
        e.snapshotFrame(); // A late join must not consume the pending removal deltas.
        ByteBuffer arrows=ByteBuffer.allocate(timur(e).rain.frameBytes(false)).order(ByteOrder.LITTLE_ENDIAN);
        timur(e).rain.frame(arrows,e.motionTick,false); arrows.flip(); arrows.position(16+arrows.getInt(12)*ArrowRain.RECORD_BYTES);
        assertEquals(2,arrows.getInt()); var ids=List.of(arrows.getInt(),arrows.getInt());
        assertTrue(ids.containsAll(List.of(near.id,touching.id)));
        ByteBuffer gates=ByteBuffer.allocate(timur(e).turnstiles.frameBytes(false,false)).order(ByteOrder.LITTLE_ENDIAN);
        timur(e).turnstiles.frame(e,gates,false,timur(e).phase,timur(e).phaseStarted); gates.flip(); gates.position(16+gates.getInt(12)*Turnstiles.RECORD_BYTES);
        assertEquals(1,gates.getInt()); assertEquals(nearGate.id,gates.getInt());
        assertNotEquals(nearGate.id,farGate.id);
    }
    @Test void blinkSilentlyClearsEveryKirillFlightWithOrdinaryRemovalDeltas() throws Exception {
        Engine e=arena("{}",true); var h=kirill(e).hazards;
        var ids=new java.util.ArrayList<Integer>();
        for(var kind : KirillHazards.Kind.values()) {
            if(kind==KirillHazards.Kind.OBSTACLE) continue;
            var f=h.spawnCoconut(e,300,300); f.kind=kind; f.y=f.oldY=300; f.until=10000; ids.add(f.id);
        }
        var course=h.spawnCoconut(e,300,420); course.kind=KirillHazards.Kind.OBSTACLE; course.y=course.oldY=420; // Inside the discharge, clear of the Blink.
        var outside=h.spawnCoconut(e,501,300); outside.y=outside.oldY=300;
        e.frame(); double hp=e.players.get(1).hp;
        e.skill(1,e.epoch,"Q",300,300);
        assertEquals(java.util.Set.of(outside,course),new java.util.HashSet<>(h.flights)); assertEquals(hp,e.players.get(1).hp);
        assertEquals(0,e.players.get(1).pullUntil);
        e.snapshotFrame();
        ByteBuffer out=ByteBuffer.allocate(h.frameBytes(false,1)).order(ByteOrder.LITTLE_ENDIAN);
        h.frame(e,out,false,1); out.flip(); out.position(8+out.getInt(4)*36);
        assertEquals(ids.size(),out.getInt()); var removed=new java.util.ArrayList<Integer>();
        for(int i=0;i<ids.size();i++) removed.add(out.getInt());
        assertTrue(removed.containsAll(ids)); assertEquals(0,out.getInt()); // No coconut outcomes or extra keyboard.
    }
    @Test void reactiveClearingIsSafeWhenArrowsGatesOrKirillFlightsAreDeliveringDamage() throws Exception {
        for(int source=0;source<3;source++) {
            Engine e=arena("{}",source==2); var p=e.players.get(1); ((Volt)p.kit).stacks=10;
            if(source==0) {
                for(int i=0;i<3;i++) timur(e).rain.spawn(e,p.x,p.y,0,0);
                timur(e).rain.spawn(e,1700,800,0,0);
                assertDoesNotThrow(e::step); assertEquals(1,timur(e).rain.arrows.size());
                assertEquals(4,((Volt)p.kit).stacks);
            } else if(source==1) {
                timur(e).phase=TimurEncounter.Phase.TURNSTILES; timur(e).turnstiles.nextSpawn=1e9;
                timur(e).turnstiles.spawn(e,p.x-65,p.y,0,0,0); timur(e).turnstiles.spawn(e,1700,800,0,0,0);
                assertDoesNotThrow(e::step); assertEquals(1,timur(e).turnstiles.size());
                assertEquals(8,((Volt)p.kit).stacks);
            } else {
                var keyboard=kirill(e).hazards.spawnCoconut(e,p.x,p.y);
                keyboard.kind=KirillHazards.Kind.KEYBOARD; keyboard.y=keyboard.oldY=p.y; keyboard.vx=keyboard.vy=0;
                var coconut=kirill(e).hazards.spawnCoconut(e,p.x+50,p.y);
                coconut.y=coconut.oldY=p.y; coconut.vy=0;
                int coconutId=coconut.id;
                assertDoesNotThrow(e::step);
                assertTrue(kirill(e).hazards.flights.stream().noneMatch(f->f.id==coconutId));
                assertEquals(8,((Volt)p.kit).stacks); assertEquals(0,p.pullUntil);
            }
            assertTrue(p.hp<1000); assertFalse(((Volt)p.kit).dischargeClearPending);
        }
    }
    @Test void insufficientChargesAndOvervoltageActivationDoNotClearHazardsAndResetsDiscardPendingAreas() throws Exception {
        Engine e=arena(); var p=e.players.get(1);
        var arrow=timur(e).rain.spawn(e,p.x,p.y,0,0); ((Volt)p.kit).stacks=1;
        Classes.hurt(e,p,1); e.classes.flushReactions(e); assertTrue(timur(e).rain.arrows.contains(arrow));
        e.skill(1,e.epoch,"E",0,0); assertTrue(timur(e).rain.arrows.contains(arrow));
        Classes.hurt(e,p,1); assertTrue(((Volt)p.kit).dischargeClearPending); assertEquals(10,((Volt)p.kit).stacks);
        e.classes.flushReactions(e); assertTrue(timur(e).rain.arrows.isEmpty());
        Classes.hurt(e,p,1); assertTrue(((Volt)p.kit).dischargeClearPending);
        p.kit.reset(e.settings.classes(),e.motionTick); assertFalse(((Volt)p.kit).dischargeClearPending);
    }
    @Test void decoyCleanupStillLeavesIncomingQuestionsAndCoconutsAlone() throws Exception {
        Engine e=arena("{}",true); var h=kirill(e).hazards;
        for(var kind : KirillHazards.Kind.values()) { var f=h.spawnCoconut(e,300,300); f.kind=kind; f.y=300; }
        e.pickups.apply(e,e.players.get(1),Pickups.Kind.DECOY);
        var b=e.players.get(1).buff; b.decoy.x=b.decoy.y=300;
        e.motionTick=b.decoyUntil; e.pickups.step(e);
        assertEquals(java.util.Set.of(KirillHazards.Kind.QUESTION,KirillHazards.Kind.COCONUT,KirillHazards.Kind.CRACKING,KirillHazards.Kind.OBSTACLE),
                new java.util.HashSet<>(h.flights.stream().map(f->f.kind).toList()));
    }
}
