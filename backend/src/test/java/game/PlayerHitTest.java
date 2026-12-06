package game;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PlayerHitTest {
    private Engine arena() {
        Engine e = new Engine(java.util.List.of(Encounters.TIMUR)); e.join(1, "Hit Fly"); EncounterTestSupport.startPlaying(e, 1); e.frame();
        return e;
    }
    // Fixtures here have no optional pickups, bullets or boss impacts.
    private ByteBuffer hits(byte[] frame, int count) {
        ByteBuffer b = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN);
        b.position(frame.length - Engine.PLAYER_HIT_HEADER_BYTES - TimurEncounter.ATTACK_FRAME_BYTES - count * 24);
        assertEquals(0x48555231, b.getInt()); assertEquals(count, b.getInt()); return b;
    }
    @Test void actualFractionalAndLethalHitsAreDeliveredOnceWithoutSnapshotConsumption() {
        Engine e = arena(); Engine.Player p = e.players.get(1); p.hp = 2;
        Classes.hurt(e, p, .34, p.x - 100, p.y);
        Classes.hurt(e, p, 100, p.x, p.y + 100);
        assertEquals(0, p.hp);
        int hitTick = e.tick;
        e.step(); assertEquals(Engine.State.DEFEAT, e.state);
        hits(e.snapshotFrame(), 0);
        ByteBuffer b = hits(e.frame(), 2);
        assertEquals(p.id, b.getInt()); assertEquals(p.x - 20, b.getFloat(), .001); assertEquals(p.y, b.getFloat(), .001);
        assertEquals(0, b.getFloat()); assertEquals(.3, b.getFloat(), .001); assertEquals(hitTick, b.getInt());
        assertEquals(p.id, b.getInt()); assertEquals(p.x, b.getFloat(), .001); assertEquals(p.y + 20, b.getFloat(), .001);
        assertEquals(-Math.PI / 2, b.getFloat(), .001); assertEquals(1.7, b.getFloat(), .001);
        hits(e.frame(), 0);
    }
    @Test void zeroDamageAndRewindProduceNoDamageEvent() {
        Engine e = arena(); Engine.Player p = e.players.get(1);
        Classes.hurt(e, p, .01); hits(e.frame(), 0);
        p.buff.flags |= Pickups.REWIND; p.buff.rewindTick = 0;
        // Rewind needs a recorded living trail; the regular simulation fills it.
        for (int i = 0; i < 2; i++) e.step();
        Classes.hurt(e, p, 100);
        assertTrue(p.hp > 0); assertEquals(0, ByteBuffer.wrap(e.frame()).order(ByteOrder.LITTLE_ENDIAN).getInt(336));
    }
    @Test void decorationIsBoundedAndRestartAndLobbyClearPendingHits() {
        Engine e = arena(); Engine.Player p = e.players.get(1);
        for (int i = 0; i < 500; i++) { p.hp = 10; Classes.hurt(e, p, .1); }
        hits(e.frame(), Engine.PLAYER_HIT_LIMIT);
        hits(e.frame(), 0);
        Classes.hurt(e, p, 1); e.state = Engine.State.DEFEAT; EncounterTestSupport.startPlaying(e, 1); hits(e.frame(), 0);
        Classes.hurt(e, p, 1); e.state = Engine.State.DEFEAT; e.lobby(1); hits(e.frame(), 0);
    }
    @Test void moltInvulnerabilityProducesNoDamageEvent() {
        Engine e = arena(); Engine.Player p = e.players.get(1);
        p.kit = Classes.QUEEN.create(e.settings.classes(), e.motionTick);
        p.kit.eUntil = Queen.MOLT_TICKS_PER_COMPANION;
        for (int i = 0; i < 3; i++) assertFalse(Classes.hurt(e, p, 100));
        assertEquals(10, p.hp); hits(e.frame(), 0);
        e.motionTick = p.kit.eUntil;
        assertTrue(Classes.hurt(e, p, 1)); hits(e.frame(), 1);
    }
    @Test void protectedEnemyProjectileProducesNoHitButOrdinaryContactDoes() {
        for (boolean protectedNow : new boolean[]{true, false}) {
            Engine e = arena(); Engine.Player p = e.players.get(1);
            p.invulnerableUntil = protectedNow ? 60 : 0;
            e.spawn(1, p.x - 100, p.y, 0, 12000, 1, 0); e.step();
            assertEquals(protectedNow ? 10 : 9, p.hp);
            hits(e.frame(), protectedNow ? 0 : 1);
        }
    }
}
