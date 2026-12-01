package game;

/** Shared room balance for each personal class. Cooldowns and growth use motion time. */
public record ClassSettings(
        double aceDamageMultiplier, double aceQCooldown, double aceECooldown, int aceMaxStacks,
        double aceStackDamagePercent, double aceOverloadRate,
        double queenDamageMultiplier, double queenQCooldown, double queenECooldown, int queenMaxBrood,
        double queenSpawnInterval, double queenCompanionDamageMultiplier, double queenFocusDamageMultiplier,
        int queenShieldCharges,
        double cryoDamageMultiplier, double cryoQCooldown, double cryoECooldown, int cryoMaxStacks,
        double cryoFreezeDamagePercent) {
    public ClassSettings {
        for (double value : new double[] {aceDamageMultiplier, queenDamageMultiplier, cryoDamageMultiplier,
                queenCompanionDamageMultiplier, queenFocusDamageMultiplier}) Settings.check(value, 0, 100);
        for (double value : new double[] {aceQCooldown, aceECooldown, queenQCooldown, queenECooldown,
                cryoQCooldown, cryoECooldown}) Settings.check(value, .1, 600);
        Settings.check(aceMaxStacks, 1, 30); Settings.check(cryoMaxStacks, 1, 30);
        Settings.check(queenMaxBrood, 1, 12); Settings.check(queenShieldCharges, 1, 10);
        Settings.check(queenSpawnInterval, .1, 600);
        Settings.check(aceStackDamagePercent, 0, 100); Settings.check(aceOverloadRate, 1, 20);
        Settings.check(cryoFreezeDamagePercent, 0, 100);
    }
    public static ClassSettings defaults() {
        return new ClassSettings(1, 12, 20, 10, 4, 3, 1, 12, 40, 3, 3, .5, 2, 3, 1, 12, 25, 10, 1);
    }
    double damage(Classes.Kind kind) {
        return switch (kind) { case ACE -> aceDamageMultiplier; case QUEEN -> queenDamageMultiplier; case CRYO -> cryoDamageMultiplier; };
    }
    int qTicks(Classes.Kind kind) {
        return KirillSettings.ticks(switch (kind) { case ACE -> aceQCooldown; case QUEEN -> queenQCooldown; case CRYO -> cryoQCooldown; });
    }
    int eTicks(Classes.Kind kind) {
        return KirillSettings.ticks(switch (kind) { case ACE -> aceECooldown; case QUEEN -> queenECooldown; case CRYO -> cryoECooldown; });
    }
    int broodTicks() { return KirillSettings.ticks(queenSpawnInterval); }
}
