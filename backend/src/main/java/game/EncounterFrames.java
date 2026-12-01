package game;

import java.nio.ByteBuffer;

/** Neutral records for the fixed Timur-era wire slots; no dormant gameplay subsystems. */
final class EncounterFrames {
    static final int ARENA_BYTES = 20 + 40 + 20 + 8;
    private EncounterFrames() { }

    static void attack(ByteBuffer out, BossEncounter.Body body) {
        out.putInt(0).putFloat(0).putInt(0).putInt(0);
        out.putFloat((float)body.x).putFloat((float)body.y).putFloat((float)body.x).putFloat((float)body.y);
    }
    static void flight(ByteBuffer out) {
        out.putInt(-1).putInt(-100).putInt(0).putInt(0).putInt(0);
        out.putInt(0).putFloat(0).putFloat(ArenaBounds.CENTER_X).putFloat(0).putInt(0);
        out.putFloat((float)(Math.PI / 2)).putFloat((float)(Math.PI / 2));
        out.putFloat(ArenaBounds.CENTER_X).putFloat(ArenaBounds.CENTER_Y).putInt(0);
    }
    static void phase(ByteBuffer out) {
        out.putInt(0).putFloat(0).putInt(0).putInt(0).putInt(0);
        out.putFloat(-1).putInt(0);
    }
}
