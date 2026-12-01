package game;

/** Shared room balance for each personal class. Cooldowns and growth use motion time. */
public record ClassSettings(
        double aceDamageMultiplier, double aceQCooldown, double aceECooldown, int aceMaxStacks,
        double aceStackDamagePercent, double aceOverloadRate,
        double queenDamageMultiplier, double queenQCooldown, double queenECooldown, int queenMaxBrood,
        double queenSpawnInterval, double queenCompanionDamageMultiplier, double queenFocusDamageMultiplier,
        int queenShieldCharges,
        double cryoDamageMultiplier, double cryoQCooldown, double cryoECooldown, int cryoMaxStacks,
        double cryoFreezeDamagePercent,
        double voltDamageMultiplier, int voltMaxCharges, int voltDashCharges, int voltDischargeCost,
        double voltDischargeRadius, double voltDischargeStunDuration, double voltDischargeDamage,
        double voltChargedDamageMultiplier, double voltChargedFireRate,
        double voltQCooldown, double voltECooldown, double voltEDuration, double voltOvervoltageQCooldown) {
    public ClassSettings {
        for (double value : new double[] {aceDamageMultiplier, queenDamageMultiplier, cryoDamageMultiplier,
                queenCompanionDamageMultiplier, queenFocusDamageMultiplier, voltDamageMultiplier, voltChargedDamageMultiplier}) Settings.check(value, 0, 100);
        for (double value : new double[] {aceQCooldown, aceECooldown, queenQCooldown, queenECooldown,
                cryoQCooldown, cryoECooldown, voltQCooldown, voltECooldown, voltEDuration, voltOvervoltageQCooldown}) Settings.check(value, .1, 600);
        Settings.check(aceMaxStacks, 1, 30); Settings.check(cryoMaxStacks, 1, 30);
        Settings.check(queenMaxBrood, 1, 12); Settings.check(queenShieldCharges, 1, 10);
        Settings.check(queenSpawnInterval, .1, 600);
        Settings.check(aceStackDamagePercent, 0, 100); Settings.check(aceOverloadRate, 1, 20);
        Settings.check(cryoFreezeDamagePercent, 0, 100);
        Settings.check(voltMaxCharges, 1, 30); Settings.check(voltDashCharges, 1, 30);
        Settings.check(voltDischargeCost, 1, voltMaxCharges);
        Settings.check(voltDischargeRadius, 0, 1000); Settings.check(voltDischargeStunDuration, 0, 30);
        Settings.check(voltDischargeDamage, 0, 10000); Settings.check(voltChargedFireRate, 1, 20);
    }
    public static ClassSettings defaults() {
        return new ClassSettings(1, 12, 20, 10, 4, 3, 1, 12, 40, 3, 3, .5, 2, 3, 1, 12, 25, 10, 1, 1, 10, 1, 2, 200, 1, 0, 2, 2, 6, 60, 10, 2);
    }
    double damage(Classes.Kind kind) {
        return switch (kind) { case ACE -> aceDamageMultiplier; case QUEEN -> queenDamageMultiplier; case CRYO -> cryoDamageMultiplier; case VOLT -> voltDamageMultiplier; };
    }
    int qTicks(Classes.Kind kind) {
        return KirillSettings.ticks(switch (kind) { case ACE -> aceQCooldown; case QUEEN -> queenQCooldown; case CRYO -> cryoQCooldown; case VOLT -> voltQCooldown; });
    }
    int eTicks(Classes.Kind kind) {
        return KirillSettings.ticks(switch (kind) { case ACE -> aceECooldown; case QUEEN -> queenECooldown; case CRYO -> cryoECooldown; case VOLT -> voltECooldown; });
    }
    int broodTicks() { return KirillSettings.ticks(queenSpawnInterval); }
}
