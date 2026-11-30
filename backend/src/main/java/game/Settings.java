package game;

public record Settings(double playerHp, double playerDamage, double playerRate, double playerSpeed,
                       double playerBulletSpeed, double bossHp, double bossSpeed,
                       double tongueDamage, double tongueCooldown,
                       double tongueExtendDuration, double tongueChaseMultiplier,
                       double rainStartInterval, double rainEndInterval, double rainStartSpeed,
                       double rainEndSpeed, double rainRampDuration, double rainDamage) {
    public static Settings defaults() { return new Settings(100, 10, 10, 300, 700, 5000, 100, 1, 3, .06, 1.8); }
    public Settings(double playerHp, double playerDamage, double playerRate, double playerSpeed,
                    double playerBulletSpeed, double bossHp, double bossSpeed, double tongueDamage,
                    double tongueCooldown, double tongueExtendDuration, double tongueChaseMultiplier) {
        this(playerHp, playerDamage, playerRate, playerSpeed, playerBulletSpeed, bossHp, bossSpeed,
                tongueDamage, tongueCooldown, tongueExtendDuration, tongueChaseMultiplier, .42, .16, 450, 900, 120, 1);
    }
    public Settings {
        check(playerHp, 1, 1_000_000); check(playerDamage, 1, 100_000); check(playerRate, 1, 100);
        check(playerSpeed, 1, 1000); check(playerBulletSpeed, 1, 3000); check(bossHp, 1, 10_000_000);
        check(bossSpeed, 0, 500); check(tongueDamage, 1, 100_000); check(tongueCooldown, 0, 60);
        check(tongueExtendDuration, .05, 2); check(tongueChaseMultiplier, .1, 5);
        check(rainStartInterval, .04, 10); check(rainEndInterval, .04, 10);
        check(rainStartSpeed, 50, 3000); check(rainEndSpeed, 50, 3000);
        check(rainRampDuration, 0, 600); check(rainDamage, 1, 100_000);
        if (rainEndInterval > rainStartInterval || rainEndSpeed < rainStartSpeed)
            throw new IllegalArgumentException("Rain must become faster and more frequent: end interval cannot exceed start interval, and end speed cannot be lower than start speed.");
    }
    private static void check(double v, double min, double max) {
        if (!Double.isFinite(v) || v < min || v > max) throw new IllegalArgumentException("Settings are outside the allowed range.");
    }
}
