package game;

import static game.EncounterTestSupport.*;

import org.junit.jupiter.api.Test;
import java.nio.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ArrowRainTest {
    Engine arena(int count) {
        Engine e = new Engine(java.util.List.of(Encounters.TIMUR)); e.settings = new Settings(100,10,10,300,700,5000,100,1,3,.06,540); for (int i = 1; i <= count; i++) e.join(i, "Fly " + i);
        EncounterTestSupport.startPlaying(e, 1); timur(e).rain.nextSpawn = 1e9; timur(e).bossCooldown = 1e9;
        for (Engine.Player p : e.players.values()) { p.x = p.beforeX = 100; p.y = p.beforeY = 1000; }
        return e;
    }
    void step(ArrowRain r, Engine e) { e.tick++; e.motionTick++; e.elapsed = e.tick * Engine.DT; r.step(e, e.body().x, e.body().y, timur(e).phase == TimurEncounter.Phase.FINAL); }
    Settings settings(double start, double end, double slow, double fast, double duration, double damage) {
        return new Settings(100,10,10,300,700,5000,100,1,3,.06,540,start,end,slow,fast,duration,damage);
    }
    @Test void settingsRejectNonFiniteReversedAndUnboundedRain() {
        for (double invalid : new double[]{Double.NaN, Double.POSITIVE_INFINITY, 0, 11})
            assertThrows(IllegalArgumentException.class, () -> settings(invalid,.16,450,900,120,1));
        assertThrows(IllegalArgumentException.class, () -> settings(.1,.2,450,900,120,1));
        assertThrows(IllegalArgumentException.class, () -> settings(.42,.16,900,450,120,1));
        assertThrows(IllegalArgumentException.class, () -> settings(.42,.16,49,900,120,1));
        assertThrows(IllegalArgumentException.class, () -> settings(.42,.16,450,3001,120,1));
        assertThrows(IllegalArgumentException.class, () -> settings(.42,.16,450,900,-1,1));
        assertThrows(IllegalArgumentException.class, () -> settings(.42,.16,450,900,120,-.1));
        assertDoesNotThrow(() -> settings(.04,.04,50,3000,0,1));
    }
    @Test void rampEasesOutAndJitterNeverExceedsConfiguredFinalIntensity() {
        Settings s = Settings.defaults(); ArrowRain r = new ArrowRain(new Random(1));
        assertEquals(0, ArrowRain.ramp(0,s)); assertEquals(.875, ArrowRain.ramp(60,s));
        assertEquals(1, ArrowRain.ramp(120,s)); assertEquals(1, ArrowRain.ramp(500,s));
        assertEquals(1, ArrowRain.ramp(0,settings(.42,.16,450,900,0,1)));
        Set<Double> speeds = new HashSet<>(), intervals = new HashSet<>();
        for (int i = 0; i < 100; i++) {
            double speed = r.speed(120,s), interval = r.interval(120,s);
            assertTrue(speed >= 810 && speed <= 900); assertTrue(interval >= .16 && interval <= .1761);
            speeds.add(speed); intervals.add(interval);
        }
        assertTrue(speeds.size() > 10 && intervals.size() > 10);
    }
    @Test void randomBirthsAreOffscreenInAllEightDirectionsAndAvoidNearbyLiveFlies() {
        Engine e = arena(1); Engine.Player p = e.players.get(1); p.x = p.beforeX = 20; p.y = p.beforeY = 540;
        ArrowRain r = new ArrowRain(new Random(7)); Set<Integer> directions = new HashSet<>();
        for (int i = 0; i < 300; i++) {
            r.reset(e.settings); r.nextSpawn = 0; step(r,e); assertEquals(1,r.arrows.size());
            ArrowRain.Arrow a = r.arrows.getFirst(); directions.add((int)Math.round(a.angle / (Math.PI/4)));
            double x = a.x[0] - a.vx * Engine.DT, y = a.y[0] - a.vy * Engine.DT;
            assertTrue(x < 0 || x > ArenaBounds.WIDTH || y < 0 || y > ArenaBounds.HEIGHT);
            assertFalse(Engine.intersects(x,y,x+a.vx*(.35+64/a.speed),y+a.vy*(.35+64/a.speed),p.x,p.y,82));
            for (int n = 0; n < 9; n++) assertTrue(a.x[n] < -22 || a.x[n] > ArenaBounds.WIDTH + 22 || a.y[n] < -22 || a.y[n] > ArenaBounds.HEIGHT + 22);
        }
        assertEquals(8,directions.size());
    }
    @Test void straightArrowsNeverSteerAtFliesOrChangeSpeed() {
        Engine e = arena(1); ArrowRain.Arrow a = timur(e).rain.spawn(e,100,200,0,450);
        for (int i = 0; i < 10; i++) { e.players.get(1).x += 10; step(timur(e).rain,e); }
        assertEquals(175,a.x[0],1e-8); assertEquals(200,a.y[0],1e-8); assertEquals(450,a.vx); assertEquals(0,a.mode);
    }
    @Test void oneFastArrowPiercesMultiplePlayersOnlyOnceAndIgnoresDeadPlayers() {
        Engine e = arena(3);
        for (Engine.Player p : e.players.values()) { p.x = p.beforeX = 300+p.id*200; p.y = p.beforeY = 200; }
        e.players.get(3).hp = 0;
        ArrowRain.Arrow a = timur(e).rain.spawn(e,300,200,0,30000);
        step(timur(e).rain,e); assertEquals(99,e.players.get(1).hp); assertEquals(99,e.players.get(2).hp); assertEquals(0,e.players.get(3).hp);
        assertTrue(timur(e).rain.arrows.contains(a)); assertEquals(2,a.hits);
        step(timur(e).rain,e); assertEquals(99,e.players.get(1).hp); assertEquals(99,e.players.get(2).hp);
    }
    @Test void movingFlyCannotTunnelThroughStationaryShaft() {
        Engine e = arena(1); Engine.Player p = e.players.get(1);
        p.beforeX = p.x = 500; p.beforeY = 0; p.y = 300;
        timur(e).rain.spawn(e,550,150,0,0); step(timur(e).rain,e); assertEquals(99,p.hp);
    }
    @Test void oneArrowRemembersEveryHitInAFullRoom() {
        Engine e = arena(Engine.MAX_PLAYERS);
        for (Engine.Player p : e.players.values()) { p.x = p.beforeX = 500; p.y = p.beforeY = 500; }
        ArrowRain.Arrow arrow = timur(e).rain.spawn(e, 500, 500, 0, 0);
        step(timur(e).rain, e); step(timur(e).rain, e);
        assertEquals(Engine.MAX_PLAYERS, arrow.hits);
        for (Engine.Player p : e.players.values()) assertEquals(99, p.hp);
    }
    @Test void arrowSurvivesUntilItsEntireTailLeavesTheArena() {
        Engine e = arena(1); ArrowRain.Arrow a = timur(e).rain.spawn(e,ArenaBounds.WIDTH + 20,200,0,900); a.entered = true;
        step(timur(e).rain,e); assertTrue(timur(e).rain.arrows.contains(a));
        for (int i = 0; i < 20; i++) step(timur(e).rain,e);
        assertTrue(timur(e).rain.arrows.isEmpty());
        a = timur(e).rain.spawn(e,-64,200,0,450); step(timur(e).rain,e); assertTrue(timur(e).rain.arrows.contains(a));
    }
    @Test void tailContactCapturesAndBendsTowardMouthAtUnchangedHeadSpeed() {
        Engine e = arena(1); ArrowRain.Arrow a = timur(e).rain.spawn(e,e.body().x+140,e.body().y,0,450);
        step(timur(e).rain,e); assertEquals(1,a.mode); assertTrue(timur(e).rain.mouthOpenUntil > e.tick);
        double x = a.x[0], y = a.y[0]; step(timur(e).rain,e);
        assertEquals(450*Engine.DT,Math.hypot(a.x[0]-x,a.y[0]-y),1e-8);
        assertNotEquals(0,a.y[0]-y); assertEquals(5000,e.body().hp);
        for (int i = 0; i < 180 && !timur(e).rain.arrows.isEmpty(); i++) step(timur(e).rain,e);
        assertTrue(timur(e).rain.arrows.isEmpty(),"Entire curved tail must eventually be swallowed");
        assertEquals(e.tick,timur(e).rain.swallowedTick); assertTrue(timur(e).rain.mouthOpenUntil > e.tick);
    }
    @Test void mouthOpensBeforeContactAndFastArrowsCannotTunnelThroughBoss() {
        Engine e = arena(1); ArrowRain.Arrow a = timur(e).rain.spawn(e,e.body().x-200,e.body().y,0,900);
        step(timur(e).rain,e); assertEquals(0,a.mode); assertTrue(timur(e).rain.mouthOpenUntil > e.tick);
        timur(e).rain.reset(e.settings); timur(e).rain.nextSpawn = 1e9;
        a = timur(e).rain.spawn(e,e.body().x-300,e.body().y,0,36000); step(timur(e).rain,e); assertEquals(1,a.mode);
    }
    @Test void deltasSendStraightBirthOnceBendsRepeatedlyAndRecycleOnlyAfterEncoding() {
        Engine e = arena(1); ArrowRain r = timur(e).rain;
        ArrowRain.Arrow a = r.spawn(e,100,200,0,450);
        ByteBuffer b = ByteBuffer.allocate(r.frameBytes(false)).order(ByteOrder.LITTLE_ENDIAN); r.frame(b,0,false);
        assertEquals(1,b.getInt(12)); assertEquals(20,r.frameBytes(false));
        a.mode = 1; assertEquals(116,r.frameBytes(false));
        r.reset(e.settings); r.nextSpawn = 1e9; a = r.spawn(e,ArenaBounds.WIDTH + 20,200,0,900); a.entered = true;
        for (int i=0;i<20;i++) step(r,e);
        ArrowRain.Arrow fresh = r.spawn(e,100,100,0,450); assertNotSame(a,fresh);
        b = ByteBuffer.allocate(r.frameBytes(false)); r.frame(b,e.tick,false);
        ArrowRain.Arrow reused = r.spawn(e,100,100,0,450); assertSame(a,reused);
    }
    @Test void capsAndHundredRestartsReuseArrowsAndClearMouthAndDamageHistory() {
        Engine e = arena(1); ArrowRain r = timur(e).rain;
        for (int i = 0; i < 140; i++) r.spawn(e,100,200,0,450);
        assertEquals(128,r.arrows.size()); int allocated = r.allocated;
        for (int round = 0; round < 100; round++) {
            e.state = Engine.State.VICTORY; EncounterTestSupport.startPlaying(e, 1);
            assertTrue(r.arrows.isEmpty()); assertEquals(-1,r.mouthOpenUntil); assertEquals(-100,r.swallowedTick);
            for (int i = 0; i < 128; i++) assertEquals(0,r.spawn(e,100,200,0,450).hits);
        }
        assertEquals(allocated,r.allocated);
        e.state = Engine.State.VICTORY; e.lobby(1); assertTrue(r.arrows.isEmpty());
        for (int i = 0; i < Engine.CAP; i++) e.spawn(0,100,100,0,0,0,0);
        assertNull(r.spawn(e,100,200,0,450));
    }
}
