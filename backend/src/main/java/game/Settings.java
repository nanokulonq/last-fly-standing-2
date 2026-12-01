package game;

public record Settings(double playerHp, double playerDamage, double playerRate, double playerSpeed,
                       double playerBulletSpeed, double bossHp, double bossSpeed,
                       double tongueDamage, double tongueCooldown,
                       double tongueExtendDuration, double tongueChaseSpeed,
                       double rainStartInterval, double rainEndInterval, double rainStartSpeed,
                       double rainEndSpeed, double rainRampDuration, double rainDamage,
                       double brunoHp, double brunoLaserSpeed,
                       double playerStamina, double playerDashCost, double playerStaminaRegen, double playerDashSpeed,
                       double turnstileInterval, double turnstileSpeed, double turnstileDamage,
                       double pickupHeartInterval, double pickupUpgradeMinInterval, double pickupUpgradeMaxInterval, double pickupNukePercent,
                       double bossKickDistance, KirillSettings kirill, double kirillHp,
                       BossDamageSettings damage, WaveScalingSettings scaling, ClassSettings classes) {
    public Settings(double playerHp, double playerDamage, double playerRate, double playerSpeed,
                    double playerBulletSpeed, double bossHp, double bossSpeed, double tongueDamage,
                    double tongueCooldown, double tongueExtendDuration, double tongueChaseSpeed,
                    double rainStartInterval, double rainEndInterval, double rainStartSpeed,
                    double rainEndSpeed, double rainRampDuration, double rainDamage,
                    double brunoHp, double brunoLaserSpeed, double playerStamina, double playerDashCost,
                    double playerStaminaRegen, double playerDashSpeed,
                    double turnstileInterval, double turnstileSpeed, double turnstileDamage,
                    double pickupHeartInterval, double pickupUpgradeMinInterval, double pickupUpgradeMaxInterval, double pickupNukePercent,
                    double bossKickDistance, KirillSettings kirill, double kirillHp,
                    BossDamageSettings damage, WaveScalingSettings scaling) {
        this(playerHp, playerDamage, playerRate, playerSpeed, playerBulletSpeed, bossHp, bossSpeed,
                tongueDamage, tongueCooldown, tongueExtendDuration, tongueChaseSpeed, rainStartInterval,
                rainEndInterval, rainStartSpeed, rainEndSpeed, rainRampDuration, rainDamage, brunoHp,
                brunoLaserSpeed, playerStamina, playerDashCost, playerStaminaRegen, playerDashSpeed,
                turnstileInterval, turnstileSpeed, turnstileDamage, pickupHeartInterval,
                pickupUpgradeMinInterval, pickupUpgradeMaxInterval, pickupNukePercent, bossKickDistance,
                kirill, kirillHp, damage, scaling, ClassSettings.defaults());
    }
    public Settings(double playerHp, double playerDamage, double playerRate, double playerSpeed,
                    double playerBulletSpeed, double bossHp, double bossSpeed, double tongueDamage,
                    double tongueCooldown, double tongueExtendDuration, double tongueChaseSpeed,
                    double rainStartInterval, double rainEndInterval, double rainStartSpeed,
                    double rainEndSpeed, double rainRampDuration, double rainDamage,
                    double brunoHp, double brunoLaserSpeed, double playerStamina, double playerDashCost,
                    double playerStaminaRegen, double playerDashSpeed,
                    double turnstileInterval, double turnstileSpeed, double turnstileDamage,
                    double pickupHeartInterval, double pickupUpgradeMinInterval, double pickupUpgradeMaxInterval, double pickupNukePercent,
                    double bossKickDistance, KirillSettings kirill) {
        this(playerHp, playerDamage, playerRate, playerSpeed, playerBulletSpeed, bossHp, bossSpeed,
                tongueDamage, tongueCooldown, tongueExtendDuration, tongueChaseSpeed, rainStartInterval,
                rainEndInterval, rainStartSpeed, rainEndSpeed, rainRampDuration, rainDamage, brunoHp,
                brunoLaserSpeed, playerStamina, playerDashCost, playerStaminaRegen, playerDashSpeed,
                turnstileInterval, turnstileSpeed, turnstileDamage, pickupHeartInterval,
                pickupUpgradeMinInterval, pickupUpgradeMaxInterval, pickupNukePercent, bossKickDistance,
                kirill, bossHp, BossDamageSettings.defaults(), WaveScalingSettings.defaults());
    }
    public Settings(double playerHp, double playerDamage, double playerRate, double playerSpeed,
                    double playerBulletSpeed, double bossHp, double bossSpeed, double tongueDamage,
                    double tongueCooldown, double tongueExtendDuration, double tongueChaseSpeed,
                    double rainStartInterval, double rainEndInterval, double rainStartSpeed,
                    double rainEndSpeed, double rainRampDuration, double rainDamage,
                    double brunoHp, double brunoLaserSpeed, double playerStamina, double playerDashCost,
                    double playerStaminaRegen, double playerDashSpeed,
                    double turnstileInterval, double turnstileSpeed, double turnstileDamage,
                    double pickupHeartInterval, double pickupUpgradeMinInterval, double pickupUpgradeMaxInterval, double pickupNukePercent) {
        this(playerHp, playerDamage, playerRate, playerSpeed, playerBulletSpeed, bossHp, bossSpeed,
                tongueDamage, tongueCooldown, tongueExtendDuration, tongueChaseSpeed, rainStartInterval,
                rainEndInterval, rainStartSpeed, rainEndSpeed, rainRampDuration, rainDamage, brunoHp,
                brunoLaserSpeed, playerStamina, playerDashCost, playerStaminaRegen, playerDashSpeed,
                turnstileInterval, turnstileSpeed, turnstileDamage, pickupHeartInterval,
                pickupUpgradeMinInterval, pickupUpgradeMaxInterval, pickupNukePercent, 300);
    }
    public Settings(double playerHp, double playerDamage, double playerRate, double playerSpeed,
                    double playerBulletSpeed, double bossHp, double bossSpeed, double tongueDamage,
                    double tongueCooldown, double tongueExtendDuration, double tongueChaseSpeed,
                    double rainStartInterval, double rainEndInterval, double rainStartSpeed,
                    double rainEndSpeed, double rainRampDuration, double rainDamage,
                    double brunoHp, double brunoLaserSpeed, double playerStamina, double playerDashCost,
                    double playerStaminaRegen, double playerDashSpeed,
                    double turnstileInterval, double turnstileSpeed, double turnstileDamage,
                    double pickupHeartInterval, double pickupUpgradeMinInterval, double pickupUpgradeMaxInterval, double pickupNukePercent,
                    double bossKickDistance) {
        this(playerHp, playerDamage, playerRate, playerSpeed, playerBulletSpeed, bossHp, bossSpeed,
                tongueDamage, tongueCooldown, tongueExtendDuration, tongueChaseSpeed, rainStartInterval,
                rainEndInterval, rainStartSpeed, rainEndSpeed, rainRampDuration, rainDamage, brunoHp,
                brunoLaserSpeed, playerStamina, playerDashCost, playerStaminaRegen, playerDashSpeed,
                turnstileInterval, turnstileSpeed, turnstileDamage, pickupHeartInterval,
                pickupUpgradeMinInterval, pickupUpgradeMaxInterval, pickupNukePercent, bossKickDistance, KirillSettings.defaults());
    }
    public Settings(double playerHp, double playerDamage, double playerRate, double playerSpeed,
                    double playerBulletSpeed, double bossHp, double bossSpeed, double tongueDamage,
                    double tongueCooldown, double tongueExtendDuration, double tongueChaseSpeed,
                    double rainStartInterval, double rainEndInterval, double rainStartSpeed,
                    double rainEndSpeed, double rainRampDuration, double rainDamage,
                    double brunoHp, double brunoLaserSpeed, double playerStamina, double playerDashCost,
                    double playerStaminaRegen, double playerDashSpeed,
                    double turnstileInterval, double turnstileSpeed, double turnstileDamage) {
        this(playerHp, playerDamage, playerRate, playerSpeed, playerBulletSpeed, bossHp, bossSpeed,
                tongueDamage, tongueCooldown, tongueExtendDuration, tongueChaseSpeed, rainStartInterval,
                rainEndInterval, rainStartSpeed, rainEndSpeed, rainRampDuration, rainDamage, brunoHp,
                brunoLaserSpeed, playerStamina, playerDashCost, playerStaminaRegen, playerDashSpeed,
                turnstileInterval, turnstileSpeed, turnstileDamage, 3, 7, 15, 20);
    }
    public Settings(double playerHp, double playerDamage, double playerRate, double playerSpeed,
                    double playerBulletSpeed, double bossHp, double bossSpeed, double tongueDamage,
                    double tongueCooldown, double tongueExtendDuration, double tongueChaseSpeed,
                    double rainStartInterval, double rainEndInterval, double rainStartSpeed,
                    double rainEndSpeed, double rainRampDuration, double rainDamage,
                    double brunoHp, double brunoLaserSpeed, double playerStamina, double playerDashCost,
                    double playerStaminaRegen, double playerDashSpeed) {
        this(playerHp, playerDamage, playerRate, playerSpeed, playerBulletSpeed, bossHp, bossSpeed,
                tongueDamage, tongueCooldown, tongueExtendDuration, tongueChaseSpeed, rainStartInterval,
                rainEndInterval, rainStartSpeed, rainEndSpeed, rainRampDuration, rainDamage, brunoHp,
                brunoLaserSpeed, playerStamina, playerDashCost, playerStaminaRegen, playerDashSpeed, .65, 450, 1, 3, 7, 15, 20);
    }
    public Settings(double playerHp, double playerDamage, double playerRate, double playerSpeed,
                    double playerBulletSpeed, double bossHp, double bossSpeed, double tongueDamage,
                    double tongueCooldown, double tongueExtendDuration, double tongueChaseSpeed,
                    double rainStartInterval, double rainEndInterval, double rainStartSpeed,
                    double rainEndSpeed, double rainRampDuration, double rainDamage,
                    double brunoHp, double brunoLaserSpeed) {
        this(playerHp, playerDamage, playerRate, playerSpeed, playerBulletSpeed, bossHp, bossSpeed,
                tongueDamage, tongueCooldown, tongueExtendDuration, tongueChaseSpeed, rainStartInterval,
                rainEndInterval, rainStartSpeed, rainEndSpeed, rainRampDuration, rainDamage, brunoHp,
                brunoLaserSpeed, 200, 50, 10, 800);
    }
    public static Settings defaults() { return new Settings(10, 1, 2, 400, 500, 150, 150, 1, 3, .1, 480); }
    public Settings(double playerHp, double playerDamage, double playerRate, double playerSpeed,
                    double playerBulletSpeed, double bossHp, double bossSpeed, double tongueDamage,
                    double tongueCooldown, double tongueExtendDuration, double tongueChaseSpeed) {
        this(playerHp, playerDamage, playerRate, playerSpeed, playerBulletSpeed, bossHp, bossSpeed,
                tongueDamage, tongueCooldown, tongueExtendDuration, tongueChaseSpeed, .42, .16, 450, 900, 120, 1);
    }
    public Settings(double playerHp, double playerDamage, double playerRate, double playerSpeed,
                    double playerBulletSpeed, double bossHp, double bossSpeed, double tongueDamage,
                    double tongueCooldown, double tongueExtendDuration, double tongueChaseSpeed,
                    double rainStartInterval, double rainEndInterval, double rainStartSpeed,
                    double rainEndSpeed, double rainRampDuration, double rainDamage) {
        this(playerHp, playerDamage, playerRate, playerSpeed, playerBulletSpeed, bossHp, bossSpeed,
                tongueDamage, tongueCooldown, tongueExtendDuration, tongueChaseSpeed, rainStartInterval,
                rainEndInterval, rainStartSpeed, rainEndSpeed, rainRampDuration, rainDamage, 150, 300);
    }
    public Settings {
        if (classes == null) classes = ClassSettings.defaults();
        // Read-only values remain in room JSON for prediction and legacy full settings payloads.
        kirill = KirillSettings.defaults();
        turnstileInterval = .65; turnstileSpeed = 450; turnstileDamage = 1;
        if (damage == null) damage = BossDamageSettings.defaults();
        if (scaling == null) scaling = WaveScalingSettings.defaults();
        check(kirillHp, 1, 10_000_000); kirillHp = Engine.round(kirillHp);
        if (kirill == null) kirill = KirillSettings.defaults();
        check(playerHp, 1, 1_000_000); check(playerDamage, 1, 100_000); check(playerRate, 1, 100);
        check(playerSpeed, 1, 1000); check(playerBulletSpeed, 1, 3000); check(bossHp, 1, 10_000_000);
        check(bossSpeed, 0, 500); check(tongueDamage, 0, 100_000); check(tongueCooldown, 0, 60);
        check(bossKickDistance, 0, 1920);
        check(tongueExtendDuration, .05, 2); check(tongueChaseSpeed, 1, 5000);
        check(rainStartInterval, .04, 10); check(rainEndInterval, .04, 10);
        check(rainStartSpeed, 50, 3000); check(rainEndSpeed, 50, 3000);
        check(rainRampDuration, 0, 600); check(rainDamage, 0, 100_000);
        check(brunoHp, 1, 10_000_000); check(brunoLaserSpeed, 1, 5000);
        check(playerStamina, 1, 1_000_000); check(playerDashCost, 0, 1_000_000);
        check(playerStaminaRegen, 0, 100_000); check(playerDashSpeed, 1, 5000);
        check(turnstileInterval, .04, 10); check(turnstileSpeed, 50, 3000); check(turnstileDamage, 0, 100_000);
        check(pickupHeartInterval, .25, 600); check(pickupUpgradeMinInterval, .25, 600);
        check(pickupUpgradeMaxInterval, .25, 600); check(pickupNukePercent, .1, 100);
        if (pickupUpgradeMinInterval > pickupUpgradeMaxInterval)
            throw new IllegalArgumentException("Upgrade minimum interval cannot exceed maximum interval.");
        if (rainEndInterval > rainStartInterval || rainEndSpeed < rainStartSpeed)
            throw new IllegalArgumentException("Rain must become faster and more frequent: end interval cannot exceed start interval, and end speed cannot be lower than start speed.");
        playerHp = Engine.round(playerHp); bossHp = Engine.round(bossHp); brunoHp = Engine.round(brunoHp);
        playerDamage = Engine.round(playerDamage); tongueDamage = Engine.round(tongueDamage); rainDamage = Engine.round(rainDamage);
        turnstileDamage = Engine.round(turnstileDamage);
    }
    static void check(double v, double min, double max) {
        if (!Double.isFinite(v) || v < min || v > max) throw new IllegalArgumentException("Settings are outside the allowed range.");
    }
}
