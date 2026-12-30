package game;

import java.util.random.RandomGenerator;

/** Tower Defense fishing skill check. The server rolls each sweep and judges the reported press time. */
final class DefenseFishing {
    static final int CHARGES_PER_WAVE = 3;
    static final int MAX_CHARGES = 9;
    static final int SEGMENTS = 8, SEGMENT_MS = 500, DURATION_MS = SEGMENTS * SEGMENT_MS;
    static final double ZONE_WIDTH = .16, MIN_SPEED = .55, MAX_SPEED = 1.75;
    static final int MIN_BITE_MS = 700, MAX_BITE_MS = 1800;
    // A press may be reported up to this long after it happened. Slack covers clock and frame rounding.
    static final double MAX_LAG_MS = 1000, SLACK_MS = 50;

    private DefenseFishing() {}

    static double reward(int wave) {
        return 20 * Math.pow(1.10, Math.max(1, wave) - 1);
    }

    /** Needle speeds are in bar widths per second, one per segment. The needle starts at the left edge. */
    record Attempt(int id, int epoch, long castNanos, int wave, int biteMs, double zone, double width, double[] speeds) {
        static Attempt roll(int id, int epoch, long nanos, int wave, RandomGenerator random) {
            return roll(id, epoch, nanos, wave, random, ZONE_WIDTH);
        }

        static Attempt roll(int id, int epoch, long nanos, int wave, RandomGenerator random, double width) {
            double[] speeds = new double[SEGMENTS];
            for (int i = 0; i < SEGMENTS; i++)
                speeds[i] = Math.round(random.nextDouble(MIN_SPEED, MAX_SPEED) * 100) / 100.0;
            double zone = Math.round(random.nextDouble(.3, .95 - width) * 1000) / 1000.0;
            return new Attempt(id, epoch, nanos, wave, random.nextInt(MIN_BITE_MS, MAX_BITE_MS + 1), zone, width, speeds);
        }

        /** Triangle wave over the travelled distance, mirrored by the client renderer. */
        double position(double ms) {
            double travelled = 0;
            for (int i = 0; i < SEGMENTS && ms > 0; i++) {
                double span = Math.min(ms, SEGMENT_MS);
                travelled += speeds[i] * span / 1000;
                ms -= span;
            }
            double phase = travelled % 2;
            return phase <= 1 ? phase : 2 - phase;
        }

        /**
         * Returns whether a press at {@code ms} after the bite lands in the zone. Wall-clock time bounds the claim
         * because the simulation tick may fall behind real time under load.
         */
        boolean hit(double ms, long nanos) {
            double elapsed = (nanos - castNanos) / 1e6 - biteMs;
            if (!Double.isFinite(ms) || ms < 0 || ms > DURATION_MS || ms > elapsed + SLACK_MS || ms < elapsed - MAX_LAG_MS)
                return false;
            double at = position(ms);
            return at >= zone && at <= zone + width;
        }
    }

    record Offer(String type, int epoch, int attempt, int biteMs, double zone, double width, int segmentMs,
                 double[] speeds) {
        Offer(Attempt a) { this("fishing", a.epoch, a.id, a.biteMs, a.zone, a.width, SEGMENT_MS, a.speeds); }
    }

    enum Prize { GOLD, REPAIR, HASTE, BAIT, ORDER, EXCHANGE }

    static Prize prize(DefenseTalentSettings s, int roll) {
        if ((roll -= s.goldChance()) < 0) return Prize.GOLD;
        if ((roll -= s.repairChance()) < 0) return Prize.REPAIR;
        if ((roll -= s.hasteChance()) < 0) return Prize.HASTE;
        if ((roll -= s.baitChance()) < 0) return Prize.BAIT;
        return roll < s.orderChance() ? Prize.ORDER : Prize.EXCHANGE;
    }

    record Result(String type, int attempt, boolean caught, double gold, Prize prize) {
        Result(int attempt, double gold, Prize prize) { this("fishingResult", attempt, gold > 0, gold, prize); }
    }
}
