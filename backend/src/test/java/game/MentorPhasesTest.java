package game;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MentorPhasesTest {
    private Engine arena(int players) throws Exception {
        Engine e = new Engine(List.of(Encounters.MENTOR));
        var mapper = new ObjectMapper();
        e.settings = SettingsPatch.read(mapper, mapper.readTree("{\"mentorSpeed\":0,\"alexanderSpeed\":0,\"mentorAuraRadius\":0,\"mentorTorpedoInterval\":60}"), e.settings);
        for (int i=1;i<=players;i++) e.join(i,"Player " + i);
        e.selectMatch(1,"BOSS","MENTOR"); EncounterTestSupport.startPlaying(e, 1);
        for (Engine.Player p:e.players.values()) { p.hp=1000; p.invulnerableUntil=100000; p.x=p.beforeX=100; p.y=p.beforeY=100; }
        e.pickups.nextHeart=e.pickups.nextUpgrade=1e9;
        return e;
    }
    private void steps(Engine e,int ticks) { for(int i=0;i<ticks;i++) e.step(); }
    private MentorEncounter mentor(Engine e) { return (MentorEncounter)e.encounter; }
    private void kill(Engine e,Engine.HitBoss boss) { e.damageBoss(boss,1e9,1,100,100,0,0,1); e.checkWaveClear(); }
    private void duo(Engine e) { kill(e,Engine.HitBoss.MENTOR); steps(e,570); }
    private void finale(Engine e) { duo(e); kill(e,Engine.HitBoss.MENTOR); kill(e,Engine.HitBoss.ALEXANDER); steps(e,540); }

    @Test void firstLethalHitPausesThenFliesFromACornerTransfersLifeAndResumes() throws Exception {
        Engine e=arena(2); MentorEncounter m=mentor(e); CombatTarget primary=e.targets.primary(); long life=primary.life();
        Engine.Player p=e.players.get(1); p.dx=1;p.fire=true;p.dashHeld=p.dashRequested=true;
        kill(e,Engine.HitBoss.MENTOR);
        assertEquals(MentorEncounter.Phase.ARRIVAL,m.phase);assertEquals(0,e.body().hp);assertFalse(m.defeated(e));
        assertEquals(300,m.assistantHp);assertTrue(m.assistantX==180||m.assistantX==ArenaBounds.WIDTH-180);
        assertEquals(0,p.dx);assertFalse(p.fire||p.dashHeld||p.dashRequested);assertTrue(primary.life()>life);
        int motion=e.motionTick;double x=p.x, ax=m.assistantX;
        steps(e,90);assertEquals(ax,m.assistantX);steps(e,90);assertNotEquals(ax,m.assistantX);
        steps(e,90);assertEquals(m.arrivalEndX,m.assistantX);assertEquals(0,e.body().hp);
        steps(e,120);assertEquals(300,e.body().hp);assertTrue(e.cinematic());
        steps(e,180);assertEquals(MentorEncounter.Phase.DUO,m.phase);assertEquals(motion,e.motionTick);assertEquals(x,p.x);
        assertTrue(e.targets.get(Engine.HitBoss.ALEXANDER).eligible());assertEquals(0,m.planes.size());
    }
    @Test void bothKillOrdersRequireBothLivesAndGhostRevivalThenBothFinalDeaths() throws Exception {
        for(boolean assistantFirst:List.of(false,true)) {
            Engine e=arena(1);duo(e);MentorEncounter m=mentor(e);
            Engine.HitBoss first=assistantFirst?Engine.HitBoss.ALEXANDER:Engine.HitBoss.MENTOR;
            Engine.HitBoss second=assistantFirst?Engine.HitBoss.MENTOR:Engine.HitBoss.ALEXANDER;
            kill(e,first);assertEquals(MentorEncounter.Phase.DUO,m.phase);assertFalse(e.cinematic());
            kill(e,second);assertEquals(MentorEncounter.Phase.GHOSTS,m.phase);assertEquals(Engine.State.PLAYING,e.state);
            int motion=e.motionTick;steps(e,359);assertEquals(0,e.body().hp);e.step();assertEquals(e.bossMaxHp(),e.body().hp);
            steps(e,89);assertEquals(0,m.assistantHp);e.step();assertEquals(e.combat().alexanderHp(),m.assistantHp);
            steps(e,90);assertEquals(MentorEncounter.Phase.FINAL,m.phase);assertEquals(motion,e.motionTick);
            kill(e,first);assertEquals(Engine.State.PLAYING,e.state);kill(e,second);assertEquals(Engine.State.VICTORY,e.state);
            assertEquals(0,e.projectileCount());assertEquals(0,m.mentorEyes.phase);assertEquals(0,m.assistantEyes.phase);
            EncounterTestSupport.startPlaying(e, 1);assertEquals(MentorEncounter.Phase.OPENING,m.phase);assertEquals(0,m.assistantHp);
        }
    }
    @Test void planesUseSeparateTwoAndFiveSecondClocksAndAimAtEveryLivingPlayer() throws Exception {
        Engine e=arena(3);duo(e);MentorEncounter m=mentor(e);
        steps(e,119);assertEquals(0,m.planes.size());e.step();assertEquals(1,m.planes.size());
        m.planes.clear();steps(e,120);assertEquals(1,m.planes.size());m.planes.clear();
        e.players.get(3).hp=0;steps(e,60);assertEquals(2,m.planes.size());
        assertTrue(m.planes.flights.stream().allMatch(f->f.target==0));
        var target=e.targets.get(Engine.HitBoss.ALEXANDER);target.stun(e.motionTick,e.motionTick+120);e.classes.flushReactions(e);
        int clock=m.assistantClock;double x=m.planes.flights.getFirst().x;steps(e,60);assertEquals(clock,m.assistantClock);
        assertNotEquals(x,m.planes.flights.getFirst().x);
        e.hazards.affectArea(e,m.assistantX,m.assistantY,10000,ArenaHazards.RemovalCause.DISCHARGE);assertEquals(0,m.planes.size());
    }
    @Test void finaleLasersCoexistWithPlanesCancelOnStunAndKeepIndependentCooldowns() throws Exception {
        Engine e=arena(1);finale(e);MentorEncounter m=mentor(e);
        steps(e,179);assertEquals(0,m.mentorEyes.phase);assertEquals(1,m.planes.size());
        e.step();assertEquals(1,m.mentorEyes.phase);assertEquals(1,m.assistantEyes.phase);
        steps(e,36);assertEquals(2,m.mentorEyes.phase);assertEquals(2,m.assistantEyes.phase);
        CombatTarget assistant=e.targets.get(Engine.HitBoss.ALEXANDER);
        assistant.stun(e.motionTick,e.motionTick+120);e.classes.flushReactions(e);
        assertEquals(0,m.assistantEyes.phase);assertEquals(2,m.mentorEyes.phase);
        steps(e,180);assertEquals(0,m.mentorEyes.phase);assertEquals(1,m.assistantEyes.phase);
        steps(e,180);assertEquals(1,m.mentorEyes.phase);assertTrue(m.planes.size()>0);
    }
    @Test void snapshotsAreNonConsumingAndSecondaryTargetHasSeparateLifeAndFrost() throws Exception {
        Engine e=arena(1);duo(e);MentorEncounter m=mentor(e);CombatTarget a=e.targets.get(Engine.HitBoss.ALEXANDER);
        a.effects.stacks=7;assertEquals(0,e.targets.primary().effects.stacks);long life=a.life();
        m.planes.spawn(e,m.assistantX,m.assistantY,0,0);
        byte[] snapshot=e.snapshotFrame(true);assertArrayEquals(snapshot,e.snapshotFrame(true));
        assertTrue(FrameSectionsTest.section(snapshot,FrameSections.MENTOR).remaining()>120);
        kill(e,Engine.HitBoss.MENTOR);kill(e,Engine.HitBoss.ALEXANDER);steps(e,540);
        assertTrue(a.life()>life);assertEquals(0,a.effects.stacks);assertEquals(0,m.planes.size());
        assertEquals(0,e.targets.damage(a,life,100,1,0,1));
    }
    @Test void bothEyePairsDamageOnTheirFirstFiringTickWithSeparateHalfSecondIntervals() throws Exception {
        Engine e=arena(1); MentorEncounter m=mentor(e); m.phase=MentorEncounter.Phase.FINAL;
        m.assistantHp=e.combat().alexanderHp();m.assistantX=e.body().x+220;m.assistantY=e.body().y;
        m.beamPhase=0;
        Engine.Player p=e.players.get(1);p.invulnerableUntil=0;p.x=p.beforeX=e.body().x;p.y=p.beforeY=e.body().y+300;
        for(MentorEyes eyes:List.of(m.mentorEyes,m.assistantEyes)) {
            eyes.phase=1;eyes.clock=35;eyes.started=0;eyes.target=1;eyes.locked=true;eyes.strikeX=p.x;eyes.strikeY=p.y;
            eyes.left=eyes.right=-Math.PI/2;
        }
        e.step();assertEquals(998,p.hp);assertEquals(2,m.mentorEyes.phase);assertEquals(2,m.assistantEyes.phase);
        steps(e,29);assertEquals(998,p.hp);e.step();assertEquals(996,p.hp);
        kill(e,Engine.HitBoss.MENTOR);assertEquals(0,m.mentorEyes.phase);
        assertEquals(2,m.assistantEyes.phase);assertEquals(Engine.State.PLAYING,e.state);
    }
    @Test void woodPlanesSweepAgainstBystandersRespectProtectionAndRetainThePool() throws Exception {
        Engine e=arena(2);duo(e);MentorEncounter m=mentor(e);Engine.Player p=e.players.get(1);
        p.invulnerableUntil=0;p.x=p.beforeX=m.assistantX+35;p.y=p.beforeY=m.assistantY;
        m.planes.spawn(e,m.assistantX,m.assistantY,0,0);m.planes.step(e);
        assertEquals(999,p.hp);assertEquals(0,m.planes.size());
        p.invulnerableUntil=100000;m.planes.spawn(e,m.assistantX,m.assistantY,0,0);
        var flight=m.planes.flights.getFirst();double x=flight.x;e.pickups.slowUntil=e.motionTick+100;
        m.planes.step(e);assertEquals(1,m.planes.size());assertEquals(999,p.hp);
        assertEquals(x+e.settings.alexanderPlaneSpeed()*Engine.DT/2,flight.x,1e-9);
        m.planes.clear();m.planes.spawn(e,m.assistantX,m.assistantY,0,0);assertSame(flight,m.planes.flights.getFirst());
        for(int i=0;i<200;i++)m.planes.spawn(e,m.assistantX,m.assistantY,0,0);
        assertEquals(128,m.planes.size());
    }
    @Test void mentorDeathRemovesEveryTorpedoWhileAlexanderAndHisPlanesKeepFighting() throws Exception {
        for(boolean finalPhase:List.of(false,true)) {
            Engine e=arena(1);if(finalPhase)finale(e);else duo(e);
            MentorEncounter m=mentor(e);
            m.torpedoes.spawn(e,0,1);m.torpedoes.spawn(e,Math.PI,0);
            m.planes.spawn(e,m.assistantX,m.assistantY,0,0);
            e.frame(true);
            kill(e,Engine.HitBoss.MENTOR);
            assertEquals(0,m.torpedoes.size());assertEquals(1,m.planes.size());assertEquals(0,m.beamPhase);
            assertEquals(Engine.State.PLAYING,e.state);assertFalse(e.cinematic());assertTrue(m.assistantHp>0);
            var delta=FrameSectionsTest.section(e.frame(true),FrameSections.MENTOR);
            assertEquals(0,delta.getInt(24));assertEquals(2,delta.getInt(32));
            steps(e,200);assertEquals(0,m.torpedoes.size());assertTrue(m.assistantClock>=200);
        }
    }
}
