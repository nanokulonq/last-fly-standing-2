package game;

import static game.EncounterTestSupport.*;

import org.junit.jupiter.api.Test;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import static org.junit.jupiter.api.Assertions.*;

class ClassesTest {
    Engine arena(String kind) {
        Engine e = new Engine(java.util.List.of(Encounters.TIMUR));
        e.settings = new Settings(1000, 1, 2, 400, 500, 1000, 150, 1, 60, .1, 480);
        e.join(1, "First fly"); e.selectClass(1, kind); EncounterTestSupport.startPlaying(e, 1);
        timur(e).rain.nextSpawn = 1e9; timur(e).bossCooldown = 1000;
        timur(e).volleyIn = Integer.MAX_VALUE; // Isolate class mechanics from the independent volley.
        e.players.get(1).x = 500; e.players.get(1).y = 700;
        return e;
    }
    void steps(Engine e, int count) { for (int i=0;i<count;i++) e.step(); }
    void cast(Engine e, String slot) { e.skill(1, e.epoch, slot, e.body().x, e.body().y); }
    void hit(Engine e) { e.spawnOwned(e.players.get(1),e.body().x,e.body().y,1); e.step(); }

    @Test void classChoiceIsPersonalAndCryoReservationIsAtomicAndReleasedOnLeave() {
        Engine e=new Engine(java.util.List.of(Encounters.TIMUR)); e.join(1,"First"); e.join(2,"Second");
        e.selectClass(2,"CRYO"); assertEquals(Classes.CRYO,e.players.get(2).kit.kind);
        assertThrows(IllegalArgumentException.class,()->e.selectClass(1,"CRYO"));
        e.selectClass(1,"QUEEN"); assertThrows(IllegalArgumentException.class,()->e.selectClass(1,"unknown"));
        EncounterTestSupport.startPlaying(e, 1); assertThrows(IllegalArgumentException.class,()->e.selectClass(1,"ACE"));
        e.state=Engine.State.VICTORY; assertThrows(IllegalArgumentException.class,()->e.selectClass(1,"ACE"));
        e.state=Engine.State.DEFEAT; e.selectClass(1,"ACE");
        e.leave(2); e.selectClass(1,"CRYO"); assertEquals(Classes.CRYO,e.players.get(1).kit.kind);
    }
    @Test void inertiaOnlyRewardsVulnerableBossHitsAndExpiresAfterNinetyMotionTicks() {
        Engine e=arena("ACE"); Engine.Player p=e.players.get(1);
        hit(e); assertEquals(1,((Ace)p.kit).stacks); assertEquals(2.16,Classes.rate(e,p),1e-9);
        assertEquals(1.04,Classes.damage(e,p),1e-9);
        for(int i=0;i<12;i++) hit(e); assertEquals(10,((Ace)p.kit).stacks);
        assertEquals(3.6,Classes.rate(e,p),1e-9); assertEquals(1.4,Classes.damage(e,p),1e-9);
        steps(e,89); assertEquals(10,((Ace)p.kit).stacks); e.step(); assertEquals(0,((Ace)p.kit).stacks);
        timur(e).bruno.phase=Bruno.Phase.COOLDOWN; timur(e).bruno.started=e.tick;
        hit(e); assertEquals(0,((Ace)p.kit).stacks);
    }
    @Test void dashAddsOneStackWithoutClearingExistingStacksAndAfterburnerChangesOnlyItsSpecifiedStats() {
        Engine e=arena("ACE"); Engine.Player p=e.players.get(1); p.stamina=100;
        ((Ace)p.kit).stacks=4; ((Ace)p.kit).stackUntil=90; cast(e,"Q");
        e.input(1,e.epoch,1,1,0,1800,700,false,true); e.step();
        assertEquals(5,((Ace)p.kit).stacks); assertEquals(75.25,p.stamina,1e-8);
        assertEquals(500+800*Engine.DT,p.x,1e-8); assertEquals(720,p.kit.qReady);
        steps(e,30); double x=p.x; e.step(); assertEquals(400*1.6*Engine.DT,p.x-x,1e-8);
        int ready=p.kit.qReady; cast(e,"Q"); assertEquals(ready,p.kit.qReady);
    }
    @Test void overloadPinsStacksForUpToEightSecondsAndThenStartsTheFullCooldown() {
        Engine e=arena("ACE"); Engine.Player p=e.players.get(1); cast(e,"E");
        assertEquals(10,((Ace)p.kit).stacks); assertEquals(10.8,Classes.rate(e,p),1e-8); assertEquals(240,p.kit.eUntil);
        int cooldown = e.settings.classes().eTicks(p.kit.kind);
        assertEquals(240 + cooldown, p.kit.eReady);
        Engine.Bullet shot=new Engine.Bullet(); shot.owner=1;
        for(int i=0;i<100;i++) e.classes.hit(e,shot,e.targets.primary(),1);
        assertEquals(480,p.kit.eUntil); steps(e,479); assertEquals(10,((Ace)p.kit).stacks);
        cast(e, "E"); assertEquals(480, p.kit.eUntil);
        e.step(); assertFalse(((Ace)p.kit).overload(e));
        e.classes.hit(e,shot,e.targets.primary(),1); assertEquals(480,p.kit.eUntil);
        assertEquals(cooldown, p.kit.eReady - e.motionTick);
        steps(e, cooldown - 1); cast(e, "E"); assertEquals(480, p.kit.eUntil);
        e.step();
        e.settings=new Settings(1000,1,100,400,500,1000,0,1,60,.1,480);
        cast(e, "E"); assertEquals(e.motionTick + 240, p.kit.eUntil);
        assertEquals(100,Classes.rate(e,p));
    }
    @Test void broodRegrowsThreeSecondsAfterDamageAndOnlyActualDamageRemovesACompanion() {
        Engine e=arena("QUEEN"); Engine.Player p=e.players.get(1);
        timur(e).kickCooldown=1e9; // Isolate undamaged companion growth from boss attacks.
        assertEquals(1,((Queen)p.kit).brood); steps(e,179); assertEquals(1,((Queen)p.kit).brood);
        e.step(); assertEquals(2,((Queen)p.kit).brood); steps(e,180); assertEquals(3,((Queen)p.kit).brood);
        Classes.hurt(e,p,0); assertEquals(3,((Queen)p.kit).brood);
        Classes.hurt(e,p,.54); assertEquals(999.5,p.hp); assertEquals(2,((Queen)p.kit).brood);
        steps(e,179); assertEquals(2,((Queen)p.kit).brood); e.step(); assertEquals(3,((Queen)p.kit).brood);
        Classes.hurt(e,p,1); Classes.hurt(e,p,1); Classes.hurt(e,p,1); assertEquals(0,((Queen)p.kit).brood);
        cast(e,"Q"); assertEquals(0,p.kit.qReady);
        cast(e,"E"); assertEquals(0,p.kit.eReady);
    }
    @Test void swarmStrikeConsumesFiveCompanionsAndPoisonsInFiveExactPulses() {
        Engine e = arena("QUEEN"); Engine.Player p = e.players.get(1); Queen queen = (Queen) p.kit;
        timur(e).kickCooldown = 1e9;
        CombatTarget boss = e.targets.primary();
        double hp = boss.hp();
        queen.brood = 5;
        e.skill(1, e.epoch, "Q", 0, 0);
        assertEquals(0, queen.brood);
        assertEquals(180, queen.broodAt);
        assertEquals(900, queen.qReady);

        steps(e, SwarmStrike.DIVE_TICKS - 1);
        assertEquals(1, e.classes.movementScale(e, boss));
        e.step();
        assertEquals(.25, e.classes.movementScale(e, boss));
        assertEquals(hp, boss.hp());

        queen.brood = 2;
        queen.qReady = 0;
        cast(e, "Q");
        assertEquals(2, queen.brood);
        assertEquals(0, queen.qReady);
        for (int i = 1; i <= 5; i++) {
            steps(e, 59);
            assertEquals(hp - (i - 1) * 26.3, boss.hp(), 1e-8);
            e.step();
            assertEquals(hp - i * 26.3, boss.hp(), 1e-8);
        }
        assertEquals(1, e.classes.movementScale(e, boss));
        cast(e, "Q");
        assertTrue(queen.qReady > e.motionTick);
        e.targets.nextStage();
        steps(e, SwarmStrike.DIVE_TICKS + 60);
        assertEquals(hp - 131.5, boss.hp(), 1e-8);
        assertEquals(1, e.classes.movementScale(e, boss));
    }

    @Test void swarmVulnerabilityMultipliesSymbioteMarkForShotsAndPoison() {
        var e = new Engine(java.util.List.of(new Encounters.Definition("META", MetaProgressTest.Encounter::new)));
        var queen = e.join(1, "Queen");
        e.join(2, "Symbiote");
        e.selectClass(1, "QUEEN");
        e.selectClass(2, "SYMBIOTE");
        startPlaying(e, 1);
        var target = e.targets.primary();
        queen.x = target.x(); queen.y = target.y();
        ((Queen)queen.kit).brood = 3;
        e.skill(1, e.epoch, "Q", target.x(), target.y());
        e.skill(2, e.epoch, "Q", target.x(), target.y());
        steps(e, SwarmStrike.DIVE_TICKS - 1);
        assertEquals(2, e.classes.incomingDamage(e, target));
        e.step();
        assertEquals(2.9, e.classes.incomingDamage(e, target), 1e-8);
        assertEquals(.55, e.classes.movementScale(e, target), 1e-8);
        assertEquals(1, e.classes.incomingDamage(e, e.targets.all().get(1)));

        double hp = target.hp();
        e.spawnOwned(queen, target.x() - 25, target.y(), 0, 10, Projectiles.QUEEN);
        e.step();
        assertEquals(hp - 29, target.hp(), 1e-8);
        steps(e, 59);
        assertEquals(hp - 29 - 26.1, target.hp(), 1e-8);
    }

    @Test void moltDoublesWeaponStatsAndProtectsUntilExpiryWhileTheShellRemains() {
        Engine e = arena("QUEEN"); Engine.Player p = e.players.get(1); Queen queen = (Queen) p.kit;
        timur(e).kickCooldown = 1e9;
        p.upgrades.stacks[Upgrades.Card.HARD_TO_KILL.ordinal()] = 5;
        queen.brood = 3;
        double x = p.x, y = p.y;
        cast(e, "E");
        assertEquals(0, queen.brood);
        assertEquals(360, queen.eUntil);
        assertEquals(1800, queen.eReady);
        assertEquals(4, Classes.rate(e, p));
        e.classes.shoot(e, p);
        assertEquals(1, e.bullets.size());
        assertEquals(2, e.bullets.getLast().damage);

        int targetId = e.pickups.decoyTarget(e, x, y);
        assertTrue(targetId < 0);
        Engine.Player shell = e.pickups.target(e, targetId);
        assertEquals(201, shell.hp);
        assertEquals(x, shell.x);
        assertEquals(y, shell.y);
        p.x += 200;
        var arrow = timur(e).rain.spawn(e, p.x, p.y, 0, 0);
        e.spawn(1, x, y, 0, 0, 5, 0);
        e.step();
        assertEquals(196, shell.hp);
        assertTrue(timur(e).rain.arrows.contains(arrow));

        steps(e, 358);
        assertFalse(e.vulnerable(p));
        assertFalse(Classes.hurt(e, p, 2000));
        assertEquals(1000, p.hp);
        e.step();
        assertTrue(e.vulnerable(p));
        assertEquals(2, Classes.rate(e, p));
        assertEquals(1, Classes.damage(e, p));
        assertSame(shell, e.pickups.target(e, targetId));
        assertTrue(Classes.hurt(e, shell, 200));
        assertNull(e.pickups.target(e, targetId));
    }

    @Test void frostHitsCapAtTenAndMeltOnePerSecondAfterTheLastHit() {
        Engine e=arena("CRYO");
        for(int i=0;i<12;i++) hit(e); assertEquals(10,e.targets.primary().effects.stacks);
        assertEquals(.7,e.classes.scale(e, e.targets.primary()),1e-9); steps(e,59); assertEquals(10,e.targets.primary().effects.stacks);
        e.step(); assertEquals(9,e.targets.primary().effects.stacks); steps(e,60); assertEquals(8,e.targets.primary().effects.stacks);
        timur(e).bruno.phase=Bruno.Phase.COOLDOWN; timur(e).bruno.started=e.tick; int stacks=e.targets.primary().effects.stacks;
        hit(e); assertEquals(stacks,e.targets.primary().effects.stacks); assertEquals(0,e.targets.get(Engine.HitBoss.BRUNO).effects.stacks);
    }
    @Test void mistOnlySlowsBossesTouchingItsZoneAndMultipliesThePassiveSlow() {
        Engine e=arena("CRYO"); cast(e,"Q"); e.targets.primary().effects.stacks=10; e.targets.primary().effects.meltAt=9999;
        assertEquals(.35,e.classes.scale(e, e.targets.primary()),1e-9); ((Cryo)e.players.get(1).kit).mistX=0; assertEquals(.7,e.classes.scale(e, e.targets.primary()),1e-9);
        ((Cryo)e.players.get(1).kit).mistX=e.body().x; ((Cryo)e.players.get(1).kit).mistY=e.body().y+255;
        assertEquals(.35,e.classes.scale(e, e.targets.primary()),1e-9); ((Cryo)e.players.get(1).kit).mistY=e.body().y+261;
        assertEquals(.7,e.classes.scale(e, e.targets.primary()),1e-9); ((Cryo)e.players.get(1).kit).mistY=e.body().y;
        ((Cryo)e.players.get(1).kit).mistX=e.body().x; steps(e,360); assertEquals(.7,e.classes.scale(e, e.targets.primary()),1e-9);
    }
    @Test void deepFreezeConsumesStacksDealsRoundedPercentDamageAndStopsTimurForFiveSeconds() {
        Engine e=arena("CRYO"); Engine.Player p=e.players.get(1); e.targets.primary().effects.stacks=10;
        cast(e,"E"); assertEquals(900,e.body().hp); assertEquals(0,e.targets.primary().effects.stacks); assertEquals(1500,p.kit.eReady);
        double x=e.body().x,y=e.body().y,cooldown=timur(e).bossCooldown; steps(e,299);
        assertEquals(x,e.body().x); assertEquals(y,e.body().y); assertEquals(cooldown,timur(e).bossCooldown);
        e.step(); assertTrue(Math.hypot(e.body().x-x,e.body().y-y)>0);
    }
    @Test void fullFreezeCancelsAnActiveTongueWithoutDamageButArrowsContinue() {
        Engine e=arena("CRYO"); Engine.Player p=e.players.get(1); e.targets.primary().effects.stacks=10;
        timur(e).tonguePhase=TimurEncounter.TonguePhase.CHASING; timur(e).target=1; timur(e).tipX=p.x; timur(e).tipY=p.y; timur(e).tongueStarted=e.tick;
        cast(e,"E"); ArrowRain.Arrow arrow=timur(e).rain.spawn(e,100,100,0,60);
        steps(e,60); assertEquals(1000,p.hp); assertEquals(TimurEncounter.TonguePhase.IDLE,timur(e).tonguePhase);
        assertEquals(0,e.tick-timur(e).tongueStarted); assertEquals(160,arrow.x[0],1e-8);
    }
    @Test void fullFreezeStopsBrunoMovementPhaseClockBeamsAndDamage() {
        Engine e=arena("CRYO"); Engine.Player p=e.players.get(1);
        timur(e).bruno.phase=Bruno.Phase.FIRING; timur(e).bruno.started=e.tick; timur(e).bruno.x=p.x+Bruno.EYE_X;
        timur(e).bruno.target=1; timur(e).bruno.leftAngle=timur(e).bruno.rightAngle=Math.PI/2; e.targets.get(Engine.HitBoss.BRUNO).effects.stacks=10;
        cast(e,"E"); assertEquals(135,timur(e).bruno.hp);
        double angle=timur(e).bruno.leftAngle; steps(e,299); assertEquals(angle,timur(e).bruno.leftAngle); assertEquals(1000,p.hp); assertEquals(0,e.tick-timur(e).bruno.started);
        e.step(); assertEquals(1000,p.hp); assertEquals(Bruno.Phase.WARNING,timur(e).bruno.phase);
    }
    @Test void partialFreezeSlowsBossMotionWithoutChangingAttackCooldown() {
        Engine normal=arena("CRYO"), slow=arena("CRYO"); slow.targets.primary().effects.stacks=5; cast(slow,"E");
        double x=normal.body().x,y=normal.body().y; steps(normal,60); steps(slow,60);
        assertEquals(Math.hypot(normal.body().x-x,normal.body().y-y)/2,Math.hypot(slow.body().x-x,slow.body().y-y),1e-7);
        assertEquals(timur(normal).bossCooldown,timur(slow).bossCooldown,1e-8);
    }
    @Test void skillRequestsRejectSpectatorsDeadPlayersStaleEpochsAndCutscenes() {
        Engine e=arena("CRYO"); Engine.Player p=e.players.get(1); e.join(2,"Waiting");
        e.skill(2,e.epoch,"Q",1,1); assertEquals(0,e.players.get(2).kit.qReady);
        e.skill(1,e.epoch-1,"Q",1,1); e.skill(1,e.epoch,"Q",Double.NaN,1); assertEquals(0,p.kit.qReady);
        timur(e).bruno.phase=Bruno.Phase.INTRO; cast(e,"Q"); assertEquals(0,p.kit.qReady);
        timur(e).bruno.phase=Bruno.Phase.DORMANT; cast(e,"E"); assertEquals(0,p.kit.eReady);
        p.hp=0; cast(e,"Q"); assertEquals(0,p.kit.qReady);
    }
    @Test void cutscenesPauseAllClassTimersAndRestartAndLobbyClearThem() {
        Engine e=arena("CRYO"); Engine.Player p=e.players.get(1); cast(e,"Q"); e.targets.primary().effects.stacks=10; cast(e,"E");
        timur(e).bruno.phase=Bruno.Phase.INTRO; timur(e).bruno.started=e.tick; steps(e,179);
        assertEquals(0,e.motionTick); assertEquals(300,e.targets.primary().effects.freezeUntil); assertEquals(360,((Cryo)p.kit).mistUntil);
        e.state=Engine.State.DEFEAT; EncounterTestSupport.startPlaying(e, 1); assertEquals(Classes.CRYO,p.kit.kind);
        assertEquals(0,p.kit.eReady); assertEquals(0,((Cryo)p.kit).mistUntil); assertEquals(0,e.targets.primary().effects.freezeUntil);
        e.state=Engine.State.DEFEAT; e.lobby(1); assertEquals(0,e.targets.get(Engine.HitBoss.BRUNO).effects.stacks);
    }
    @Test void classSnapshotCarriesTimersZonesFrostAndImmutableProjectileStyles() {
        Engine e=arena("CRYO"); Engine.Player p=e.players.get(1); cast(e,"Q"); hit(e);
        e.spawnOwned(p,100,100,1); ByteBuffer b=ByteBuffer.wrap(e.snapshotFrame()).order(ByteOrder.LITTLE_ENDIAN);
        int end=b.limit()-(Turnstiles.HEADER_BYTES + TimurEncounter.KICK_FRAME_BYTES + Engine.PLAYER_HIT_HEADER_BYTES + TimurEncounter.ATTACK_FRAME_BYTES), extension=end-e.classes.frameBytes(1,e.bullets.size(),0);
        assertEquals(Classes.FRAME_MAGIC,b.getInt(extension)); assertEquals(1,b.getInt(extension+4));
        assertEquals(1,b.getInt(extension+8)); assertEquals(2,b.getInt(extension+12));
        assertEquals(720,b.getInt(extension+8+20)); assertEquals(360,b.getInt(extension+8+44));
        assertEquals(1,b.getInt(extension+56)); assertEquals(2,b.getInt(end-4));
    }
    @Test void everyHealthAndDamageMutationRoundsToOneDecimalWithoutFloatingPointDrift() {
        Engine e=arena("QUEEN"); Engine.Player p=e.players.get(1);
        for(int i=0;i<100;i++) Classes.hurt(e,p,.14); assertEquals(990,p.hp);
        e.spawnOwned(p,100,100,1.26); assertEquals(1.3,e.bullets.getLast().damage);
        e.targets.primary().effects.stacks=3; p.kit = Classes.CRYO.create(e.settings.classes(), e.motionTick); e.body().hp=90.1; timur(e).bruno.phase=Bruno.Phase.COMPLETE;
        cast(e,"E"); assertEquals(60.1,e.body().hp);
        Settings s=new Settings(10.24,1.26,2,400,500,1000.24,0,1.26,60,.1,480);
        assertEquals(10.2,s.playerHp()); assertEquals(1.3,s.playerDamage()); assertEquals(1000.2,s.bossHp()); assertEquals(1.3,s.tongueDamage());
    }
    @Test void instantFreezeCanFinishTheFinalPhaseAndRetainsOneActualDamageEvent() {
        Engine e=arena("CRYO"); timur(e).phase=TimurEncounter.Phase.FINAL; timur(e).bruno.defeat(e); timur(e).bruno.hp=0; e.body().hp=9.3; e.targets.primary().effects.stacks=10;
        cast(e,"E"); assertEquals(Engine.State.PLAYING,e.state); assertTrue(e.waveCleared); assertEquals(0,e.body().hp);
        ByteBuffer b=ByteBuffer.wrap(e.frame()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(1,b.getInt(148)); assertEquals(9.3,b.getFloat(168),1e-5);
        assertEquals(2,b.getInt(b.limit()-(Turnstiles.HEADER_BYTES + TimurEncounter.KICK_FRAME_BYTES + Engine.PLAYER_HIT_HEADER_BYTES + TimurEncounter.ATTACK_FRAME_BYTES)-4)); assertEquals(368,e.frame().length);
    }
    @Test void deepFreezeHitsBothBossesWithIndependentStacksRegardlessOfCursorOrDistance() {
        for (double[] cursor : new double[][] {{960, Bruno.Y}, {960, 540}, {0, 1080}, {-10000, 10000}}) {
            Engine e = arena("CRYO");
            timur(e).phase = TimurEncounter.Phase.FINAL;
            timur(e).bruno.hp = 150; timur(e).bruno.phase = Bruno.Phase.WARNING;
            timur(e).tonguePhase = TimurEncounter.TonguePhase.WARNING; timur(e).target = 1;
            e.targets.primary().effects.stacks = 10; e.targets.get(Engine.HitBoss.BRUNO).effects.stacks = 4;
            e.targets.primary().effects.meltAt = e.targets.get(Engine.HitBoss.BRUNO).effects.meltAt = 60;
            e.skill(1, e.epoch, "E", cursor[0], cursor[1]);
            assertEquals(144, timur(e).bruno.hp); assertEquals(900, e.body().hp);
            assertEquals(0, e.targets.primary().effects.stacks); assertEquals(0, e.targets.get(Engine.HitBoss.BRUNO).effects.stacks);
            assertEquals(1, e.targets.primary().effects.freezePower); assertEquals(.4, e.targets.get(Engine.HitBoss.BRUNO).effects.freezePower);
            assertEquals(300, e.targets.primary().effects.freezeUntil); assertEquals(300, e.targets.get(Engine.HitBoss.BRUNO).effects.freezeUntil);
            assertEquals(1500, e.players.get(1).kit.eReady);
            assertEquals(2, ByteBuffer.wrap(e.frame()).order(ByteOrder.LITTLE_ENDIAN).getInt(148));
            e.targets.primary().effects.stacks = 1; cast(e, "E");
            assertEquals(1, e.targets.primary().effects.stacks); assertEquals(900, e.body().hp);
            e.targets.primary().effects.stacks = 0;
            steps(e, 3);
            assertEquals(0, e.tick - timur(e).tongueStarted);
            assertEquals(3, e.tick - timur(e).bruno.started);
        }
    }
    @Test void deepFreezeRequiresEligibleFrostAndLeavesProtectedOrDeadBossStacksUntouched() {
        Engine e = arena("CRYO"); e.targets.primary().effects.stacks = 10;
        timur(e).bruno.phase = Bruno.Phase.COOLDOWN;
        cast(e, "E");
        assertEquals(0, e.players.get(1).kit.eReady); assertEquals(10, e.targets.primary().effects.stacks);
        assertEquals(1000, e.body().hp); assertEquals(0, ByteBuffer.wrap(e.frame()).order(ByteOrder.LITTLE_ENDIAN).getInt(148));
        e.targets.get(Engine.HitBoss.BRUNO).effects.stacks = 3; cast(e, "E");
        assertEquals(145.5, timur(e).bruno.hp); assertEquals(1000, e.body().hp);
        assertEquals(10, e.targets.primary().effects.stacks); assertEquals(0, e.targets.primary().effects.freezeUntil);
        e = arena("CRYO"); timur(e).phase = TimurEncounter.Phase.FINAL; timur(e).bruno.hp = 0; timur(e).bruno.phase = Bruno.Phase.COMPLETE;
        e.targets.get(Engine.HitBoss.BRUNO).effects.stacks = 10; cast(e, "E");
        assertEquals(0, e.players.get(1).kit.eReady); assertEquals(10, e.targets.get(Engine.HitBoss.BRUNO).effects.stacks);
    }
    @Test void deepFreezeCanKillBothFinaleBossesInOneCastAndCannotSkipOpeningProtection() {
        Engine e = arena("CRYO"); timur(e).phase = TimurEncounter.Phase.FINAL; timur(e).bruno.phase = Bruno.Phase.COOLDOWN;
        e.body().hp = timur(e).bruno.hp = 1; e.targets.primary().effects.stacks = e.targets.get(Engine.HitBoss.BRUNO).effects.stacks = 10;
        cast(e, "E");
        assertEquals(0, e.body().hp); assertEquals(0, timur(e).bruno.hp); assertTrue(e.waveCleared);
        assertEquals(2, ByteBuffer.wrap(e.frame()).order(ByteOrder.LITTLE_ENDIAN).getInt(148)); assertEquals(1500, e.players.get(1).kit.eReady);
        e = arena("CRYO"); e.body().hp = 1; e.targets.primary().effects.stacks = 10;
        cast(e, "E");
        assertEquals(1, e.body().hp); assertEquals(Bruno.Phase.INTRO, timur(e).bruno.phase); assertFalse(e.waveCleared);
    }
    @Test void anAlreadyFiredIceShotKeepsItsStyleAndFrostAfterItsOwnerLeaves() {
        Engine e=new Engine(java.util.List.of(Encounters.TIMUR)); e.join(1,"Cryo");e.join(2,"Ace");e.selectClass(1,"CRYO");EncounterTestSupport.startPlaying(e, 1);timur(e).rain.nextSpawn=1e9;
        e.spawnOwned(e.players.get(1),e.body().x,e.body().y,1); assertEquals(2,e.bullets.getFirst().definition.styleId());
        e.leave(1);e.step();assertEquals(1,e.targets.primary().effects.stacks);
        ByteBuffer frame=ByteBuffer.wrap(e.frame()).order(ByteOrder.LITTLE_ENDIAN);assertEquals(2,frame.getInt(frame.limit()-(Turnstiles.HEADER_BYTES + TimurEncounter.KICK_FRAME_BYTES + Engine.PLAYER_HIT_HEADER_BYTES + TimurEncounter.ATTACK_FRAME_BYTES)-4));
    }
}
