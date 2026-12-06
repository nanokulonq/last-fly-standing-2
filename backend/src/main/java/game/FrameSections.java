package game;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Versioned section envelope; payloads retain the version-one record and enum IDs. */
final class FrameSections {
    static final int MAGIC = 0x4c465332, VERSION = 2;
    static final int CORE = 1, FLIGHT = 2, PHASE = 3;
    static final int CLASSES = 0x434c5331, HITS = 0x48555231, PICKUPS = 0x50555031,
            KIRILL = 0x4b495233, MENTOR = 0x4d4e5432, VLAD = 0x564c4432, VOLT = 0x564c5431, BRUNO_POSITION = 0x42525031, TIMUR_ATTACKS = 0x544d5231, SYMBIOTE = Symbiote.MAGIC;
    static final int HEADER_BYTES = 12, SECTION_BYTES = 12, REQUIRED = 1;
    private FrameSections() { }

    static int begin(ByteBuffer out, boolean sections, int id) {
        if (!sections) return -1;
        int at = out.position();
        out.putInt(id).putInt(0).putInt(REQUIRED);
        return at;
    }
    static void end(ByteBuffer out, int at) {
        if (at >= 0) out.putInt(at + 4, out.position() - at - SECTION_BYTES);
    }

    /** Only mixed-version rooms need this copy; encode/consume simulation deltas once. */
    static byte[] legacy(byte[] frame) {
        ByteBuffer in = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN);
        if (in.getInt() != MAGIC || in.getInt() != VERSION) throw new IllegalArgumentException("Invalid frame envelope");
        int count = in.getInt(), bytes = frame.length - HEADER_BYTES - count * SECTION_BYTES;
        byte[] result = new byte[bytes];
        int target = 0;
        for (int i = 0; i < count; i++) {
            in.getInt(); int length = in.getInt(); in.getInt();
            System.arraycopy(frame, in.position(), result, target, length);
            target += length; in.position(in.position() + length);
        }
        return result;
    }
}
