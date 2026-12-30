package game;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class StatisticsQueryTest {
    @TempDir Path temp;

    private long account(AuthDatabase db, String name) {
        var login = db.login("issuer", name, null).block();
        db.chooseUsername(login.session(), name).block();
        return login.session().userId;
    }

    @Test void personalStatisticsDefaultToZeroAndLeaderboardsSortEveryMetricWithoutLeakingPendingProfiles() {
        AuthDatabase db = new AuthDatabase(temp.resolve("game.sqlite"));
        try {
            long first = account(db, "First"), second = account(db, "Second"), third = account(db, "Third");
            long pending = db.login("issuer", "pending", null).block().session().userId;
            assertEquals(new AuthDatabase.Statistics(0, 0, 0, 0, 0), db.statistics(first).block());
            assertTrue(db.leaderboard(AuthDatabase.StatisticMetric.maxWave).block().isEmpty());
            db.recordStatistics(List.of(
                    new MatchStatistics.AccountResult(first, 9, 12, 1_234_567_890.1, 0, 8),
                    new MatchStatistics.AccountResult(second, 9, 20, 7.7, 1, 8),
                    new MatchStatistics.AccountResult(third, 2, 5, 50, 3, 10),
                    new MatchStatistics.AccountResult(pending, 99, 99, 9_999_999_999.9, 99, 99))).block();
            assertEquals(new AuthDatabase.Statistics(9, 12, 1_234_567_890.1, 0, 8), db.statistics(first).block());
            for (var metric : AuthDatabase.StatisticMetric.values()) {
                List<Long> expected = switch (metric) {
                    case maxWave, kd -> List.of(first, second, third);
                    case totalWaves -> List.of(second, first, third);
                    case damage -> List.of(first, third, second);
                    case deaths, kills -> List.of(third, metric == AuthDatabase.StatisticMetric.deaths ? second : first,
                            metric == AuthDatabase.StatisticMetric.deaths ? first : second);
                };
                var result = db.leaderboard(metric).block();
                assertEquals(expected, result.stream().map(AuthDatabase.LeaderboardEntry::id).toList(), metric.name());
                assertTrue(result.stream().allMatch(entry -> entry.username() != null));
            }
        } finally { db.close(); }
    }

    @Test void defenseResultsAccumulateSeparatelyAndRankEveryMetric() {
        AuthDatabase db = new AuthDatabase(temp.resolve("defense.sqlite"));
        try {
            long first = account(db, "First"), second = account(db, "Second");
            long pending = db.login("issuer", "pending", null).block().session().userId;
            assertEquals(new AuthDatabase.DefenseStatistics(0, 0, 0, 0, 0, 0), db.defenseStatistics(first).block());
            db.recordDefense(List.of(
                    new TowerDefense.AccountResult(first, 7, 10.26, 300.5, 1),
                    new TowerDefense.AccountResult(second, 8, 5, 900, 4),
                    new TowerDefense.AccountResult(pending, 99, 99, 9999, 99))).block();
            db.recordDefense(List.of(new TowerDefense.AccountResult(first, 3, 1.5, 100, 0))).block();
            assertEquals(new AuthDatabase.DefenseStatistics(7, 10, 11.8, 400.5, 1, 2), db.defenseStatistics(first).block());
            assertEquals(new AuthDatabase.Statistics(0, 0, 0, 0, 0), db.statistics(first).block());
            assertTrue(db.leaderboard(AuthDatabase.StatisticMetric.maxWave).block().isEmpty());
            for (var metric : AuthDatabase.DefenseMetric.values()) {
                List<Long> expected = switch (metric) {
                    case maxWave, gold, catches -> List.of(second, first);
                    case totalWaves, damage, matches -> List.of(first, second);
                };
                assertEquals(expected, db.defenseLeaderboard(metric).block().stream().map(AuthDatabase.LeaderboardEntry::id).toList(), metric.name());
            }
        } finally { db.close(); }
    }

    @Test void leaderboardIsBoundedToOneHundredAndOrdersEqualTotalsByAccountId() {
        AuthDatabase db = new AuthDatabase(temp.resolve("bounded.sqlite"));
        try {
            var batch = new ArrayList<MatchStatistics.AccountResult>();
            for (int i = 0; i < 103; i++) batch.add(new MatchStatistics.AccountResult(account(db, "Fly_" + i), 1, 1, 1, 1, 1));
            db.recordStatistics(batch).block();
            for (var metric : AuthDatabase.StatisticMetric.values()) {
                var result = db.leaderboard(metric).block();
                assertEquals(100, result.size());
                assertEquals(batch.subList(0, 100).stream().map(MatchStatistics.AccountResult::userId).toList(),
                        result.stream().map(AuthDatabase.LeaderboardEntry::id).toList());
            }
        } finally { db.close(); }
    }
}
