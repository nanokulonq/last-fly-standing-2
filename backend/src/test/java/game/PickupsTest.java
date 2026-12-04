package game;

import static game.EncounterTestSupport.*;

import org.junit.jupiter.api.Test;
import java.nio.*;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;

class PickupsTest {
    Engine arena(int count) {
        Engine e=new Engine(java.util.List.of(Encounters.TIMUR)); for(int i=1;i<=count;i++) e.join(i,"Fly "+i);EncounterTestSupport.startPlaying(e, 1);
        timur(e).rain.nextSpawn=e.pickups.nextHeart=e.pickups.nextUpgrade=1e9;timur(e).bossCooldown=1e9;
        return e;
    }
    void steps(Engine e,int n) {for(int i=0;i<n;i++) e.step();}
    void give(Engine e,Pickups.Kind k) {e.pickups.apply(e,e.players.get(1),k);}
    @Test void defaultCadenceUsesMotionClockAndBoundsKeepTheWorldFinite() {
        Engine e=arena(1); assertEquals(3,e.settings.pickupHeartInterval());assertEquals(7,e.settings.pickupUpgradeMinInterval());assertEquals(15,e.settings.pickupUpgradeMaxInterval());assertEquals(20,e.settings.pickupNukePercent());
        e.pickups.nextHeart=3;steps(e,179);assertTrue(e.pickups.drops.isEmpty());e.step();assertEquals(1,e.pickups.drops.size());
        Pickups.Drop d=e.pickups.drops.getFirst();assertEquals(Pickups.Kind.HEART,d.kind());assertTrue(d.x()>=48&&d.x()<=ArenaBounds.WIDTH-48&&d.y()>=48&&d.y()<=ArenaBounds.HEIGHT-48);
        for(int i=0;i<100;i++) e.pickups.spawn(e,Pickups.Kind.HEART,100,100);assertEquals(48,e.pickups.drops.size());
        steps(e,1800);assertTrue(e.pickups.drops.stream().noneMatch(v->v.id()==d.id()));
        for(int i=0;i<100;i++){double gap=e.pickups.upgradeInterval(e.settings);assertTrue(gap>=7&&gap<=15);}
    }
    @Test void heartsHealOneHpWithoutOverhealAndFullHealthDoesNotStealThem() {
        Engine e=arena(2); Engine.Player p=e.players.get(1),q=e.players.get(2);q.x=p.x;q.y=p.y;
        e.pickups.spawn(e,Pickups.Kind.HEART,p.x,p.y);q.hp=8.4;e.step();assertEquals(10,p.hp);assertEquals(9.4,q.hp);assertTrue(e.pickups.drops.isEmpty());
        q.hp=9.6;e.pickups.spawn(e,Pickups.Kind.HEART,q.x,q.y);e.step();assertEquals(10,q.hp);
        e.pickups.spawn(e,Pickups.Kind.HEART,p.x,p.y);e.step();assertEquals(1,e.pickups.drops.size());
    }
    @Test void heartsExpireAtFiveMotionSecondsWhileUpgradesKeepThirtySeconds() {
        Engine e=arena(1);Pickups.Drop heart=e.pickups.spawn(e,Pickups.Kind.HEART,100,100),upgrade=e.pickups.spawn(e,Pickups.Kind.COFFEE,200,100);
        assertEquals(300,heart.until());assertEquals(1800,upgrade.until());steps(e,299);assertTrue(e.pickups.drops.contains(heart));
        e.step();assertFalse(e.pickups.drops.contains(heart));assertTrue(e.pickups.drops.contains(upgrade));
        timur(e).bruno.phase=Bruno.Phase.INTRO;timur(e).bruno.started=e.tick;int motion=e.motionTick;steps(e,179);assertEquals(motion,e.motionTick);assertTrue(e.pickups.drops.contains(upgrade));
    }
    @Test void sweptCollectionWorksDuringAFastDashAndOnlyOnePlayerGetsAnUpgrade() {
        Engine e=arena(2);Engine.Player p=e.players.get(1);p.x=500;p.y=800;
        e.pickups.spawn(e,Pickups.Kind.COFFEE,550,800);e.settings=withIntervals(e.settings,3,7,15,20,5000);
        e.input(1,e.epoch,1,1,0,1800,800,false,true);e.step();
        assertEquals(e.motionTick+720,p.buff.coffeeUntil);assertEquals(0,e.players.get(2).buff.coffeeUntil);assertTrue(e.pickups.drops.isEmpty());
    }
    @Test void accelerationUsesTravelAndDirectionToEdgeAndIsImmutableAtBirth() {
        Engine e=arena(1);Engine.Player p=e.players.get(1);give(e,Pickups.Kind.ACCELERATION);p.angle=0;
        e.spawnOwned(p,100,540,10);Engine.Bullet b=e.bullets.getFirst();assertTrue(b.acceleration);assertEquals(ArenaBounds.WIDTH-125,b.edgeDistance);
        p.buff.flags=0;b.x=900;b.y=540;b.travelled=b.edgeDistance;e.body().x=960;e.body().y=540;e.body().hp=150;
        steps(e,2);assertEquals(130,e.body().hp);
        e.spawnOwned(p,100,100,10);assertFalse(e.bullets.getLast().acceleration);
    }
    @Test void nukeFallsThenDamagesTheSelectedBossAndPreservesProtectedPhaseHandoff() {
        Engine e=arena(1);give(e,Pickups.Kind.NUKE);steps(e,44);assertEquals(150,e.body().hp);e.step();assertEquals(120,e.body().hp);
        e.body().hp=80;give(e,Pickups.Kind.NUKE);steps(e,45);assertEquals(50,e.body().hp);assertEquals(Bruno.Phase.INTRO,timur(e).bruno.phase);
        timur(e).bruno.phase=Bruno.Phase.COOLDOWN;timur(e).bruno.started=e.tick;give(e,Pickups.Kind.NUKE);steps(e,45);assertEquals(120,timur(e).bruno.hp);assertEquals(50,e.body().hp);
        timur(e).bruno.hp=1;give(e,Pickups.Kind.NUKE);steps(e,45);assertEquals(Bruno.Phase.OUTRO,timur(e).bruno.phase);assertEquals(50,e.body().hp);
        timur(e).phase=TimurEncounter.Phase.FINAL;timur(e).bruno.phase=Bruno.Phase.COMPLETE;timur(e).bruno.hp=0;e.body().hp=1;give(e,Pickups.Kind.NUKE);steps(e,45);assertEquals(Engine.State.PLAYING,e.state); assertTrue(e.waveCleared);
    }
    @Test void timeSlowHalvesHazardsButKeepsPlayerMovementAndCombinesWithFrost() {
        Engine e=arena(1);Engine.Player p=e.players.get(1);give(e,Pickups.Kind.SLOW_TIME);
        assertTrue(e.pickups.slowUntil>=300&&e.pickups.slowUntil<=420);e.targets.primary().effects.stacks=10;e.targets.primary().effects.meltAt=9999;
        assertEquals(.35,e.classes.scale(e, e.targets.primary()),1e-9);
        ArrowRain.Arrow a=timur(e).rain.spawn(e,100,100,0,60);e.spawn(1,100,200,0,60,1,0);e.spawn(0,100,300,0,60,1,0);
        e.input(1,e.epoch,1,1,0,1900,p.y,false);double x=p.x;steps(e,60);
        assertEquals(x+400,p.x,1e-6);assertEquals(130,a.x[0],1e-6);assertEquals(130,e.bullets.get(0).x,1e-6);assertEquals(160,e.bullets.get(1).x,1e-6);
        e.pickups.slowUntil=e.motionTick;e.step();assertEquals(131,a.x[0],1e-6);
    }
    @Test void slowTransitionsEmitSparseVelocityCorrectionsWithoutConsumingJoinDeltas() {
        Engine e=arena(1);ArrowRain.Arrow a=timur(e).rain.spawn(e,100,100,0,60);e.frame();assertEquals(0,ByteBuffer.wrap(e.frame()).order(ByteOrder.LITTLE_ENDIAN).getInt(164));
        give(e,Pickups.Kind.SLOW_TIME);e.step();byte[] snap=e.snapshotFrame(),delta=e.frame();
        // Rain starts after header, actor and empty projectile/impact counts (152 bytes).
        ByteBuffer b=ByteBuffer.wrap(delta).order(ByteOrder.LITTLE_ENDIAN);assertEquals(1,b.getInt(164));assertEquals(30,b.getFloat(184));
        assertTrue(snap.length>=delta.length);assertEquals(0,ByteBuffer.wrap(e.frame()).order(ByteOrder.LITTLE_ENDIAN).getInt(164));
        e.pickups.slowUntil=e.motionTick;e.step();b=ByteBuffer.wrap(e.frame()).order(ByteOrder.LITTLE_ENDIAN);assertEquals(1,b.getInt(164));assertEquals(60,b.getFloat(184));assertNotNull(a);
    }
    @Test void revivalIsRareRequiresAConnectedFallenActorAndNeverActivatesLateSpectators() {
        Engine e=arena(2);Engine.Player q=e.players.get(2);e.join(3,"Waiting");
        assertNull(e.pickups.spawn(e,Pickups.Kind.REVIVE,100,100));
        q.hp=0;Pickups generator=new Pickups(new Random(4));int revives=0;
        for(int i=0;i<4900;i++)if(generator.randomKind(e)==Pickups.Kind.REVIVE)revives++;
        assertTrue(revives>60&&revives<150);give(e,Pickups.Kind.REVIVE);assertEquals(2,q.hp);assertEquals(e.players.get(1).x,q.x);assertFalse(e.vulnerable(q));assertFalse(e.players.get(3).inRound);
        q.hp=0;e.pickups.spawn(e,Pickups.Kind.REVIVE,100,100);e.leave(2);e.step();assertTrue(e.pickups.drops.isEmpty());
    }
    @Test void coffeeRefillsThenDoublesRegenerationAndStacksWithAceWithoutRefreshingForever() {
        Engine e=arena(1);Engine.Player p=e.players.get(1);p.stamina=0;give(e,Pickups.Kind.COFFEE);assertEquals(200,p.stamina);
        p.stamina=0;steps(e,60);assertEquals(20,p.stamina,1e-7);e.skill(1,e.epoch,"Q",0,0);steps(e,60);assertEquals(50,p.stamina,1e-7);
        e.motionTick=p.buff.coffeeUntil;p.kit.qUntil=0;p.stamina=0;e.step();assertEquals(10.0/60,p.stamina,1e-7);
    }
    @Test void ghostBlocksEveryDamageGateAndWeaponVolleysSpendOneQuarterSecond() {
        Engine e=arena(1);Engine.Player p=e.players.get(1);give(e,Pickups.Kind.GHOST);assertFalse(e.vulnerable(p));
        e.spawn(1,p.x,p.y,0,0,100,0);timur(e).rain.spawn(e,p.x,p.y,0,0);e.step();assertEquals(10,p.hp);
        timur(e).tonguePhase=TimurEncounter.TonguePhase.CHASING;timur(e).target=1;timur(e).tipX=p.x;timur(e).tipY=p.y;timur(e).tongueStarted=e.tick;e.step();assertEquals(10,p.hp);
        timur(e).bruno.phase=Bruno.Phase.FIRING;timur(e).bruno.started=e.tick;timur(e).bruno.x=p.x+Bruno.EYE_X;timur(e).bruno.target=1;timur(e).bruno.leftAngle=timur(e).bruno.rightAngle=Math.PI/2;e.step();assertEquals(10,p.hp);
        p.kit = Classes.QUEEN.create(e.settings.classes(), e.motionTick);((Queen)p.kit).brood=3;int end=p.buff.ghostUntil;e.classes.shoot(e,p);assertEquals(end-15,p.buff.ghostUntil);
        e.motionTick=p.buff.ghostUntil;assertTrue(e.vulnerable(p));
    }
    @Test void decoyDivertsNewTongueAndLaserTargetsThenExplodesOnlyEnemyHazards() {
        Engine e=arena(1);Engine.Player p=e.players.get(1);give(e,Pickups.Kind.DECOY);p.x=100;p.y=100;timur(e).bossCooldown=0;e.step();assertEquals(-1,timur(e).target);
        timur(e).bruno.phase=Bruno.Phase.APPROACH;timur(e).bruno.x=ArenaBounds.CENTER_X;e.step();assertEquals(-1,timur(e).bruno.target);
        timur(e).bruno.phase=Bruno.Phase.DORMANT;timur(e).bossCooldown=1e9;
        double x=p.buff.decoy.x,y=p.buff.decoy.y;e.spawn(1,x,y,0,0,1,0);e.spawn(0,x,y,0,0,1,0);timur(e).rain.spawn(e,x+100,y,0,0);
        e.motionTick=p.buff.decoyUntil-1;e.step();assertFalse(p.buff.decoy.inRound);assertNull(e.pickups.target(e,-1));assertTrue(timur(e).rain.arrows.isEmpty());assertEquals(1,e.bullets.size());assertEquals(0,e.bullets.getFirst().team);
    }
    @Test void lastChanceScalesContinuouslyAndDoesNotStackOnRepeatedCollection() {
        Engine e=arena(1);Engine.Player p=e.players.get(1);give(e,Pickups.Kind.LAST_CHANCE);assertEquals(1,Classes.damage(e,p));p.hp=5;assertEquals(2,Classes.damage(e,p));p.hp=1;assertEquals(2.8,Classes.damage(e,p),1e-9);give(e,Pickups.Kind.LAST_CHANCE);assertEquals(2.8,Classes.damage(e,p),1e-9);
    }
    @Test void rewindRestoresThreeSecondHistoryOnceAndPreventsSameTickFollowupDamage() {
        Engine e=arena(1);Engine.Player p=e.players.get(1);p.x=200;p.y=200;p.hp=8;steps(e,180);give(e,Pickups.Kind.REWIND);p.x=400;p.y=400;p.hp=1;e.step();
        Classes.hurt(e,p,100);assertEquals(8,p.hp);assertEquals(200,p.x);assertEquals(200,p.y);assertEquals(0,p.buff.flags&Pickups.REWIND);assertEquals(6,p.buff.trailCount);assertFalse(e.vulnerable(p));
        p.invulnerableUntil=0;Classes.hurt(e,p,100);assertEquals(0,p.hp);
    }
    @Test void motionClockPausesPickupsAndAllEffectsAndRestartClearsHistory() {
        Engine e=arena(1);give(e,Pickups.Kind.COFFEE);give(e,Pickups.Kind.DECOY);give(e,Pickups.Kind.REWIND);give(e,Pickups.Kind.SLOW_TIME);e.pickups.nextHeart=1;
        timur(e).bruno.phase=Bruno.Phase.INTRO;timur(e).bruno.started=e.tick;steps(e,179);assertEquals(0,e.motionTick);assertEquals(1,e.pickups.nextHeart);assertEquals(720,e.players.get(1).buff.coffeeUntil);
        e.state=Engine.State.DEFEAT;EncounterTestSupport.startPlaying(e, 1);assertEquals(0,e.players.get(1).buff.flags);assertEquals(0,e.players.get(1).buff.history);assertEquals(0,e.pickups.slowUntil);assertTrue(e.pickups.drops.isEmpty());
    }
    @Test void settingsRejectNonFiniteValuesInvertedIntervalsAndInvalidPercentages() {
        Settings s=Settings.defaults();for(double v:new double[]{0,Double.NaN,Double.POSITIVE_INFINITY,601})assertThrows(IllegalArgumentException.class,()->withIntervals(s,v,7,15,20,800));
        assertThrows(IllegalArgumentException.class,()->withIntervals(s,3,16,15,20,800));assertThrows(IllegalArgumentException.class,()->withIntervals(s,3,7,15,101,800));assertThrows(IllegalArgumentException.class,()->withIntervals(s,3,7,15,0,800));
    }
    @Test void joinSnapshotCarriesDropsBuffsDecoysAndBombsWithoutReplayingEffects() {
        Engine e=arena(1);give(e,Pickups.Kind.ACCELERATION);give(e,Pickups.Kind.DECOY);give(e,Pickups.Kind.NUKE);e.pickups.spawn(e,Pickups.Kind.HEART,100,100);
        byte[] snap=e.snapshotFrame();int size=e.pickups.frameBytes(e);assertEquals(152,size);ByteBuffer b=ByteBuffer.wrap(snap).order(ByteOrder.LITTLE_ENDIAN);int at=snap.length-size-TimurEncounter.ATTACK_FRAME_BYTES;
        assertEquals(Pickups.MAGIC,b.getInt(at));assertEquals(1,b.getInt(at+8));assertEquals(1,b.getInt(at+32));assertEquals(1,b.getInt(at+40));assertEquals(1,b.getInt(at+128));assertEquals(snap.length,e.frame().length);
    }
    @Test void nukeStartsAbsorptionAndBothNewCutscenesPausePickupTimersAndHistory() {
        Engine e=arena(1);timur(e).phase=TimurEncounter.Phase.TURNSTILES;timur(e).bruno.defeat(e);timur(e).bruno.hp=0;timur(e).turnstiles.nextSpawn=1e9;e.body().hp=1;
        give(e,Pickups.Kind.COFFEE);give(e,Pickups.Kind.GHOST);give(e,Pickups.Kind.NUKE);steps(e,45);
        assertEquals(Engine.State.PLAYING,e.state);assertEquals(TimurEncounter.Phase.ABSORPTION,timur(e).phase);
        int motion=e.motionTick,history=e.players.get(1).buff.history,coffee=e.players.get(1).buff.coffeeUntil,ghost=e.players.get(1).buff.ghostUntil;double next=e.pickups.nextHeart;
        steps(e,240);assertEquals(TimurEncounter.Phase.REVIVAL,timur(e).phase);assertEquals(motion,e.motionTick);
        steps(e,180);assertEquals(TimurEncounter.Phase.FINAL,timur(e).phase);assertEquals(motion,e.motionTick);
        assertEquals(history,e.players.get(1).buff.history);assertEquals(coffee,e.players.get(1).buff.coffeeUntil);assertEquals(ghost,e.players.get(1).buff.ghostUntil);assertEquals(next,e.pickups.nextHeart);
    }
    @Test void finaleNukesKeepTheirSelectedBossAndWaveClearRequiresBoth() {
        Engine e=arena(1);Engine.Player p=e.players.get(1);timur(e).phase=TimurEncounter.Phase.FINAL;timur(e).bruno.phase=Bruno.Phase.COOLDOWN;timur(e).bruno.started=e.tick;
        e.body().hp=timur(e).bruno.hp=1;p.x=e.body().x;p.y=e.body().y+130;give(e,Pickups.Kind.NUKE);
        Engine.HitBoss selected=e.pickups.nukes.getFirst().target.presentation;
        p.x=0; p.y=1080; steps(e,45);
        assertEquals(selected==Engine.HitBoss.TIMUR?0:1,e.body().hp);assertEquals(selected==Engine.HitBoss.BRUNO?0:1,timur(e).bruno.hp);assertEquals(Engine.State.PLAYING,e.state);
        give(e,Pickups.Kind.NUKE);assertNotEquals(selected,e.pickups.nukes.getLast().target.presentation);steps(e,45);assertEquals(Engine.State.PLAYING,e.state); assertTrue(e.waveCleared);
    }
    @Test void nukeSelectionUsesEqualRandomChoicesIndependentlyOfCollectorPosition() {
        for (boolean nearBruno : new boolean[] {false,true}) {
            Engine e=arena(1); Engine.Player p=e.players.get(1);
            timur(e).phase=TimurEncounter.Phase.FINAL; timur(e).bruno.phase=Bruno.Phase.COOLDOWN;
            p.x=nearBruno?timur(e).bruno.x:e.body().x; p.y=nearBruno?Bruno.Y:e.body().y;
            Pickups pickups=new Pickups(new Random(25)); Random expected=new Random(25);
            int bruno=0;
            for(int i=0;i<1000;i++) {
                pickups.apply(e,p,Pickups.Kind.NUKE);
                Engine.HitBoss target=expected.nextInt(2)==1?Engine.HitBoss.BRUNO:Engine.HitBoss.TIMUR;
                assertEquals(target,pickups.nukes.getFirst().target.presentation);
                if(target==Engine.HitBoss.BRUNO) bruno++;
                pickups.nukes.clear();
            }
            assertTrue(bruno>450&&bruno<550);
        }
    }
    @Test void nukeExcludesInactiveProtectedDeadAndAbsentTargetsAndKeepsItsCap() {
        Engine e=arena(1); Engine.Player p=e.players.get(1);
        timur(e).bruno.phase=Bruno.Phase.COOLDOWN; p.x=e.body().x; p.y=e.body().y;
        for(int i=0;i<20;i++) give(e,Pickups.Kind.NUKE);
        assertEquals(16,e.pickups.nukes.size());
        assertTrue(e.pickups.nukes.stream().allMatch(n->n.target.presentation==Engine.HitBoss.BRUNO));
        e.pickups.nukes.clear(); timur(e).bruno.hp=0;
        give(e,Pickups.Kind.NUKE); assertTrue(e.pickups.nukes.isEmpty());
        timur(e).phase=TimurEncounter.Phase.FINAL; give(e,Pickups.Kind.NUKE);
        assertEquals(Engine.HitBoss.TIMUR,e.pickups.nukes.getFirst().target.presentation);
        e.pickups.nukes.clear(); e.body().hp=0;
        give(e,Pickups.Kind.NUKE); assertTrue(e.pickups.nukes.isEmpty());
    }
    @Test void nukeTracksLockedTargetAndNeverTransfersAfterItsDeath() {
        Engine e=arena(1); timur(e).phase=TimurEncounter.Phase.FINAL; timur(e).bruno.phase=Bruno.Phase.COOLDOWN;
        give(e,Pickups.Kind.NUKE); Pickups.Nuke n=e.pickups.nukes.getFirst();
        e.body().x=500; e.body().y=600; timur(e).bruno.x=1400; e.motionTick=1; e.pickups.step(e);
        assertEquals(n.target.presentation==Engine.HitBoss.BRUNO?1400:500,n.x);
        assertEquals(n.target.presentation==Engine.HitBoss.BRUNO?Bruno.Y:600,n.y);
        if(n.target.presentation==Engine.HitBoss.BRUNO) {timur(e).bruno.hp=0;timur(e).bruno.phase=Bruno.Phase.COMPLETE;} else e.body().hp=0;
        e.motionTick=n.land; e.pickups.step(e);
        assertTrue(n.applied); assertEquals(0, ByteBuffer.wrap(e.frame()).order(ByteOrder.LITTLE_ENDIAN).getInt(148));
        assertEquals(n.target.presentation==Engine.HitBoss.TIMUR?0:150,e.body().hp);
        assertEquals(n.target.presentation==Engine.HitBoss.BRUNO?0:150,timur(e).bruno.hp);
    }
    @Test void nukeCannotCarryIntoKirillsNewLifeButCanFollowPreparationIntoInterview() {
        for(boolean newLife:new boolean[]{false,true}) {
            Engine e=new Engine(java.util.List.of(Encounters.KIRILL));e.join(1,"Fly");EncounterTestSupport.startPlaying(e, 1);
            e.pickups.nextHeart=e.pickups.nextUpgrade=1e9;
            give(e,Pickups.Kind.NUKE);
            if(newLife) {
                e.damageBoss(Engine.HitBoss.KIRILL,e.bossMaxHp(),0,e.body().x,e.body().y,0,0);
                steps(e,KirillSettings.ticks(e.settings.kirill().transformationDuration()));
                assertEquals(Kirill.Phase.FINAL,kirill(e).phase);
                e.frame();
            } else kirill(e).phase=Kirill.Phase.INTERVIEW;
            e.motionTick=45; e.pickups.step(e);
            assertEquals(Engine.round(e.bossMaxHp()*(newLife?1:.8)),e.body().hp);
        }
    }
    @Test void oldBombCannotDamageARevivedBossInANewEncounterPhase() {
        Engine e=arena(1);give(e,Pickups.Kind.NUKE);timur(e).enter(e, TimurEncounter.Phase.FINAL);steps(e,45);assertEquals(150,e.body().hp);
    }
    @Test void turnstileFlightSlowsWithSparseCorrectionsAndGhostAndRewindProtectFromBars() {
        Engine e=arena(1);timur(e).phase=TimurEncounter.Phase.TURNSTILES;timur(e).bruno.defeat(e);timur(e).turnstiles.nextSpawn=1e9;
        Turnstiles.Gate gate=timur(e).turnstiles.spawn(e,100,100,60,0,0);e.frame();give(e,Pickups.Kind.SLOW_TIME);steps(e,60);
        assertEquals(130,gate.x,1e-8);assertEquals(Math.PI/2,gate.angle,1e-8);
        ByteBuffer b=ByteBuffer.wrap(e.snapshotFrame()).order(ByteOrder.LITTLE_ENDIAN);int tail=e.pickups.frameBytes(e)+TimurEncounter.KICK_FRAME_BYTES+Engine.PLAYER_HIT_HEADER_BYTES+TimurEncounter.ATTACK_FRAME_BYTES,at=b.limit()-tail-36;assertEquals(30,b.getFloat(at+16),1e-6);
        b=ByteBuffer.wrap(e.frame()).order(ByteOrder.LITTLE_ENDIAN);assertEquals(1,b.getInt(b.limit()-tail-40));
        b=ByteBuffer.wrap(e.frame()).order(ByteOrder.LITTLE_ENDIAN);assertEquals(0,b.getInt(b.limit()-tail-8));
        Engine.Player p=e.players.get(1);give(e,Pickups.Kind.GHOST);p.x=500;p.y=700;timur(e).turnstiles.spawn(e,p.x+65,p.y,0,0,0);e.step();assertEquals(10,p.hp);
        p.buff.ghostUntil=0;p.hp=1;give(e,Pickups.Kind.REWIND);e.step();assertTrue(p.alive());assertEquals(0,p.buff.flags&Pickups.REWIND);
    }
    @Test void expiringDecoyClearsTurnstileBarsAndDistractsBothFinaleBosses() {
        Engine e=arena(1);Engine.Player p=e.players.get(1);timur(e).phase=TimurEncounter.Phase.FINAL;timur(e).bruno.phase=Bruno.Phase.APPROACH;timur(e).bruno.x=ArenaBounds.CENTER_X;timur(e).bossCooldown=0;
        give(e,Pickups.Kind.DECOY);e.step();assertEquals(-1,timur(e).target);assertEquals(-1,timur(e).bruno.target);
        double x=p.buff.decoy.x,y=p.buff.decoy.y;timur(e).turnstiles.spawn(e,x+200,y,0,0,0);timur(e).turnstiles.spawn(e,100,100,0,0,0);
        e.motionTick=p.buff.decoyUntil-1;e.step();assertEquals(1,timur(e).turnstiles.size());
    }
    Settings withIntervals(Settings s,double heart,double min,double max,double percent,double dash) {
        return new Settings(s.playerHp(),s.playerDamage(),s.playerRate(),s.playerSpeed(),s.playerBulletSpeed(),s.bossHp(),s.bossSpeed(),s.tongueDamage(),s.tongueCooldown(),s.tongueExtendDuration(),s.tongueChaseSpeed(),s.rainStartInterval(),s.rainEndInterval(),s.rainStartSpeed(),s.rainEndSpeed(),s.rainRampDuration(),s.rainDamage(),s.brunoHp(),s.brunoLaserSpeed(),s.playerStamina(),s.playerDashCost(),s.playerStaminaRegen(),dash,s.turnstileInterval(),s.turnstileSpeed(),s.turnstileDamage(),heart,min,max,percent);
    }
}
