package game;

/** Room settings for Kirill. Durations are specified in seconds and sampled on fixed ticks. */
public record KirillSettings(
        double preparationDuration, double interviewDuration, double transformationDuration,
        double bookWindup, double bookImpactDuration, double bookRecovery, double bookCooldown, double stunDuration,
        double bodyContactInterval, double questionInterval, double questionLifetime, double embarrassmentDuration,
        double coconutInterval, double coconutCrackDuration, double coconutPullDuration, double laserCooldown,
        double bodyRadiusX, double bodyRadiusY, double finalChaseRadius, double bookTriggerRadius, double bookSwingOffset, double bookSwingRadius,
        double bookCloseRadius, double questionBossPadding, double questionHitRadius, double keyboardHitRadius,
        double coconutRadius, double coconutBlastRadius, double coconutPullRadius, double laserRange) {
    private static final KirillSettings DEFAULTS = new KirillSettings(
            30, 30, 1, .35, .10, .32, .9, .75, .5, .65, 10, .5, 1.37, 1.5, .5, 3,
            51, 91, 86, 140, 88, 64, 48, 12, 29, 46, 32, 175, 255, 820);

    public KirillSettings {
        Settings.check(preparationDuration, .5, 600);
        Settings.check(interviewDuration, .5, 600);
        Settings.check(transformationDuration, .1, 30);
        Settings.check(bookWindup, .05, 10);
        Settings.check(bookImpactDuration, .05, 5);
        Settings.check(bookRecovery, .05, 10);
        Settings.check(bookCooldown, 0, 60);
        Settings.check(stunDuration, .05, 10);
        Settings.check(bodyContactInterval, .05, 30);
        Settings.check(questionInterval, .05, 60);
        Settings.check(questionLifetime, .25, 60);
        Settings.check(embarrassmentDuration, .05, 10);
        Settings.check(coconutInterval, .05, 60);
        Settings.check(coconutCrackDuration, .05, 30);
        Settings.check(coconutPullDuration, .05, 10);
        Settings.check(laserCooldown, .05, 60);
        Settings.check(bodyRadiusX, 10, 200);
        Settings.check(bodyRadiusY, 10, 250);
        Settings.check(finalChaseRadius, 0, 500);
        Settings.check(bookTriggerRadius, 10, 500);
        Settings.check(bookSwingOffset, 0, 400);
        Settings.check(bookSwingRadius, 10, 400);
        Settings.check(bookCloseRadius, 0, 300);
        Settings.check(questionBossPadding, 0, 100);
        Settings.check(questionHitRadius, 5, 150);
        Settings.check(keyboardHitRadius, 5, 150);
        Settings.check(coconutRadius, 10, 150);
        Settings.check(coconutBlastRadius, 10, 600);
        Settings.check(coconutPullRadius, 10, 600);
        Settings.check(laserRange, 50, 2500);
    }

    public static KirillSettings defaults() { return DEFAULTS; }
    static int ticks(double seconds) { return (int) Math.round(seconds / Engine.DT); }
}
