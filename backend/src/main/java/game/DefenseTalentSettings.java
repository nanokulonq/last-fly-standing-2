package game;

/** Validated once per settings snapshot. Percentages are whole points. */
record DefenseTalentSettings(
        int branchWave, int pathWave, int ultimateWave, int killGold, int refund, int economyOrb, int rate,
        int intervalReduction, int capitalStep, int capitalPower, int capitalCap, int paymentStep,
        int paymentFactor, int buildDiscount, int upgradeDiscount, int couponStep,
        int couponDiscount, int freeLevels, int engineeringSpeed, int engineeringRange,
        int recovery, int favoriteLimit, int favoriteDamage, int disableReduction, int legendLimit,
        int electricPower, int electricTargets, int firePower, int burnPower, int deathBlast,
        int deathRadius, int frostPower, int frostSlow, int frostBounces, int waterPower,
        int floodCount, int floodDamage, int floodDelay, int gunPower, int gunTargets,
        int markPower, int markTargets, int lowLevel, int lowDiscount, int massStep, int massSpeed,
        int massCap, int copyStep, int lowPower, int burnDuration, int magicSlow, int advantage,
        int magicOrb, int openPower, int dualDiscount, int chaosTypes, int chaosWindow,
        int chaosCooldown, int chaosFireRadius, int chaosFire, int chaosRadius, int chaosPush,
        int chaosFreeze, int chaosLightning, int chaosDamage, int chaosDuration, int chaosGold,
        int closedPower, int basicSpeed, int primaryPower, int physicalCrit, int neutralFactor,
        int doorHp, int doorRadius, int doorDamage, int repair, int guardianHp, int shieldHp,
        int shieldSeconds, int doorSpeed, int saves, int saveCooldownWaves, int saveHp, int saveSeconds, int teamDamage,
        int teamSeconds, int saveRepair, int chronoSlow, int corridorSlow, int pushPower,
        int rewindSeconds, int rewindCooldown, int fishBonus, int extraChoices, int specialDamage,
        int extraCharges, int extraSolo, int zoneBonus, int goldChance, int repairChance,
        int hasteChance, int baitChance, int orderChance, int exchangeChance, int fishFactor,
        int fishRepair, int hasteSpeed, int hasteSeconds, int baitRadius, int baitHp,
        int baitSeconds, int hunterDamage, int killPower, int cooldownReduction, int huntSeconds,
        int huntDamage, int huntCooldown, int huntRefund) {
    static final DefenseTalentSettings DEFAULT = new DefenseTalentSettings(
        10, 20, 35, 15, 90, 10, 3, 20, 5000, 1, 200, 5, 2, 15, 15, 3, 25, 1, 10, 10, 10, 3, 40, 50, 1, 10,
        16, 10, 10, 5, 180, 10, 50, 10, 10, 3, 50, 500, 10, 5, 2, 3, 2, 25, 5, 5, 40, 4, 50, 50,
        20, 250, 50, 10, 25, 3, 5, 5, 100, 10, 200, 100, 3, 10, 50, 5, 100, 20, 50, 100, 100, 200,
        25, 500, 30, 2, 50, 15, 10, 25, 1, 5, 1, 10, 100, 10, 30, 30, 15, 30, 6, 45, 25, 1, 10, 1, 2,
        30, 50, 20, 15, 10, 4, 1, 2, 3, 30, 10, 500, 10, 10, 40, 10, 20, 15, 50, 40, 50);

    DefenseTalentSettings {
        check(branchWave, 1, 9999);
        check(pathWave, 1, 9999);
        check(ultimateWave, 1, 9999);
        check(killGold, 0, 1000);
        check(refund, 0, 100);
        check(economyOrb, 0, 100);
        check(rate, 0, 100);
        check(intervalReduction, 0, 99);
        check(capitalStep, 1, 10000000);
        check(capitalPower, 0, 1000);
        check(capitalCap, 0, 5000);
        check(paymentStep, 1, 100);
        check(paymentFactor, 1, 100);
        check(buildDiscount, 0, 100);
        check(upgradeDiscount, 0, 100);
        check(couponStep, 1, 100);
        check(couponDiscount, 0, 100);
        check(freeLevels, 0, 3);
        check(engineeringSpeed, 0, 500);
        check(engineeringRange, 0, 500);
        check(recovery, 0, 500);
        check(favoriteLimit, 1, 20);
        check(favoriteDamage, 0, 1000);
        check(disableReduction, 0, 100);
        check(legendLimit, 1, 20);
        check(electricPower, 1, 1000);
        check(electricTargets, 1, 64);
        check(firePower, 1, 1000);
        check(burnPower, 1, 1000);
        check(deathBlast, 0, 100);
        check(deathRadius, 1, 5000);
        check(frostPower, 1, 1000);
        check(frostSlow, 0, 100);
        check(frostBounces, 0, 64);
        check(waterPower, 1, 1000);
        check(floodCount, 1, 12);
        check(floodDamage, 0, 1000);
        check(floodDelay, 20, 5000);
        check(gunPower, 1, 1000);
        check(gunTargets, 1, 64);
        check(markPower, 1, 100);
        check(markTargets, 1, 64);
        check(lowLevel, 1, 4);
        check(lowDiscount, 0, 100);
        check(massStep, 1, 288);
        check(massSpeed, 0, 500);
        check(massCap, 0, 500);
        check(copyStep, 1, 100);
        check(lowPower, 0, 1000);
        check(burnDuration, 0, 500);
        check(magicSlow, 0, 500);
        check(advantage, 100, 1000);
        check(magicOrb, 0, 100);
        check(openPower, 0, 500);
        check(dualDiscount, 0, 100);
        check(chaosTypes, 2, 6);
        check(chaosWindow, 1, 60);
        check(chaosCooldown, 1, 300);
        check(chaosFireRadius, 1, 5000);
        check(chaosFire, 0, 100);
        check(chaosRadius, 1, 5000);
        check(chaosPush, 0, 5000);
        check(chaosFreeze, 1, 60);
        check(chaosLightning, 1, 1000);
        check(chaosDamage, 0, 1000);
        check(chaosDuration, 1, 60);
        check(chaosGold, 0, 1000);
        check(closedPower, 0, 500);
        check(basicSpeed, 0, 500);
        check(primaryPower, 0, 1000);
        check(physicalCrit, 0, 100);
        check(neutralFactor, 0, 1000);
        check(doorHp, 0, 10000);
        check(doorRadius, 1, 5000);
        check(doorDamage, 0, 1000);
        check(repair, 0, 1000);
        check(guardianHp, 0, 10000);
        check(shieldHp, 0, 10000);
        check(shieldSeconds, 1, 600);
        check(doorSpeed, 0, 500);
        check(saves, 1, 100);
        check(saveCooldownWaves, 1, 9999);
        check(saveHp, 1, 100);
        check(saveSeconds, 1, 600);
        check(teamDamage, 0, 1000);
        check(teamSeconds, 1, 600);
        check(saveRepair, 0, 10000);
        check(chronoSlow, 0, 500);
        check(corridorSlow, 0, 100);
        check(pushPower, 0, 500);
        check(rewindSeconds, 1, 15);
        check(rewindCooldown, 1, 600);
        check(fishBonus, 0, 1000);
        check(extraChoices, 0, 12);
        check(specialDamage, 0, 1000);
        check(extraCharges, 0, 6);
        check(extraSolo, 0, 12);
        check(zoneBonus, 0, 300);
        check(goldChance, 0, 100);
        check(repairChance, 0, 100);
        check(hasteChance, 0, 100);
        check(baitChance, 0, 100);
        check(orderChance, 0, 100);
        check(exchangeChance, 0, 100);
        check(fishFactor, 1, 100);
        check(fishRepair, 0, 1000);
        check(hasteSpeed, 0, 500);
        check(hasteSeconds, 1, 600);
        check(baitRadius, 1, 5000);
        check(baitHp, 1, 10000);
        check(baitSeconds, 1, 600);
        check(hunterDamage, 0, 1000);
        check(killPower, 0, 1000);
        check(cooldownReduction, 0, 99);
        check(huntSeconds, 1, 600);
        check(huntDamage, 0, 1000);
        check(huntCooldown, 1, 600);
        check(huntRefund, 0, 100);
        if (branchWave >= pathWave || pathWave >= ultimateWave ||
                goldChance + repairChance + hasteChance + baitChance + orderChance + exchangeChance != 100)
            throw new IllegalArgumentException("Invalid defense settings.");
    }

    private static void check(int value, int min, int max) {
        if (value < min || value > max) throw new IllegalArgumentException("Invalid defense settings.");
    }
}
