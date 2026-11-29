package game;

public record Settings(double playerHp, double playerDamage, double playerRate, double playerSpeed,
                       double playerBulletSpeed, double bossHp, double bossDamage, double bossRate,
                       double bossSpeed, double bossBulletSpeed, double switchInterval) {
    public static Settings defaults() { return new Settings(100, 10, 10, 300, 700, 5000, 10, 5, 100, 350, 3); }
    public Settings {
        check(playerHp, 1, 1_000_000); check(playerDamage, 1, 100_000); check(playerRate, 1, 100);
        check(playerSpeed, 1, 1000); check(playerBulletSpeed, 1, 3000); check(bossHp, 1, 10_000_000);
        check(bossDamage, 1, 100_000); check(bossRate, 1, 1000); check(bossSpeed, 0, 500);
        check(bossBulletSpeed, 1, 3000); check(switchInterval, .1, 60);
    }
    private static void check(double v, double min, double max) {
        if (!Double.isFinite(v) || v < min || v > max) throw new IllegalArgumentException("Settings are outside the allowed range.");
    }
}
