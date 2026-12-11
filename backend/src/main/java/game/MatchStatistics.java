package game;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Simulation-thread-owned counters for the bounded starting match participants. */
final class MatchStatistics {
    record Result(int id, String name, double damage, double survivalSeconds) { }
    record AccountResult(long userId, int maxWave, long totalWaves, double damage, long deaths, long kills, long slowTicks, long cryoShots,
                         long symbioteHeartHealing, long symbioteHealing, long symbioteHearts, long voltFullTicks, long voltDashCharges,
                         long aceHits, long aceFullTicks, long aceFullHits, long aceDashes, long aceDashHits, long aceEchoHits,
                         long queenCompanionHits, long queenEmptyHits, long queenFullTicks, long queenSurvivedHits,
                         long aceOrbitHits, long aceLaunchHits, long aceFullSalvos) {
        AccountResult(long userId, int maxWave, long totalWaves, double damage, long deaths, long kills, long slowTicks, long cryoShots,
                      long heartHealing, long healing, long hearts, long voltTicks, long voltCharges, long aceHits, long aceTicks, long aceFullHits,
                      long aceDashes, long aceDashHits, long aceEchoHits, long queenCompanionHits, long queenEmptyHits, long queenFullTicks, long queenSurvivedHits) {
            this(userId, maxWave, totalWaves, damage, deaths, kills, slowTicks, cryoShots, heartHealing, healing, hearts, voltTicks, voltCharges,
                    aceHits, aceTicks, aceFullHits, aceDashes, aceDashHits, aceEchoHits, queenCompanionHits, queenEmptyHits,
                    queenFullTicks, queenSurvivedHits, 0, 0, 0);
        }
        AccountResult(long userId, int maxWave, long totalWaves, double damage, long deaths, long kills, long slowTicks, long cryoShots,
                      long heartHealing, long healing, long hearts, long voltTicks, long voltCharges, long aceHits, long aceTicks, long aceFullHits,
                      long aceDashes, long aceDashHits, long aceEchoHits) {
            this(userId, maxWave, totalWaves, damage, deaths, kills, slowTicks, cryoShots, heartHealing, healing, hearts, voltTicks, voltCharges,
                    aceHits, aceTicks, aceFullHits, aceDashes, aceDashHits, aceEchoHits, 0, 0, 0, 0);
        }
        AccountResult(long userId, int maxWave, long totalWaves, double damage, long deaths, long kills, long slowTicks, long cryoShots,
                      long heartHealing, long healing, long hearts, long voltTicks, long voltCharges, long aceHits, long aceTicks, long aceFullHits) {
            this(userId, maxWave, totalWaves, damage, deaths, kills, slowTicks, cryoShots, heartHealing, healing, hearts, voltTicks, voltCharges,
                    aceHits, aceTicks, aceFullHits, 0, 0, 0);
        }
        AccountResult(long userId, int maxWave, long totalWaves, double damage, long deaths, long kills, long slowTicks, long cryoShots,
                      long heartHealing, long healing, long hearts, long voltTicks, long voltCharges) {
            this(userId, maxWave, totalWaves, damage, deaths, kills, slowTicks, cryoShots, heartHealing, healing, hearts, voltTicks, voltCharges, 0, 0, 0);
        }
        AccountResult(long userId, int maxWave, long totalWaves, double damage, long deaths, long kills, long slowTicks, long cryoShots, long heartHealing, long healing, long hearts) {
            this(userId, maxWave, totalWaves, damage, deaths, kills, slowTicks, cryoShots, heartHealing, healing, hearts, 0, 0);
        }
        AccountResult(long userId, int maxWave, long totalWaves, double damage, long deaths, long kills, long slowTicks, long cryoShots) {
            this(userId, maxWave, totalWaves, damage, deaths, kills, slowTicks, cryoShots, 0, 0, 0);
        }
        AccountResult(long userId, int maxWave, long totalWaves, double damage, long deaths, long kills) {
            this(userId, maxWave, totalWaves, damage, deaths, kills, 0, 0);
        }
    }
    private static final class Entry {
        final int id;
        final String name;
        final long userId;
        double damage;
        long aliveTicks;
        int maxWave;
        long totalWaves, deaths, kills;
        long slowTicks, cryoShots;
        long heartHealing, healing, healingHearts, voltFullTicks, voltDashCharges;
        long aceHits, aceFullTicks, aceFullHits;
        long aceDashes, aceDashHits, aceEchoHits;
        long aceOrbitHits, aceLaunchHits, aceFullSalvos;
        final long aceOrbitLimit, aceLaunchLimit, aceFullSalvoLimit;
        long queenCompanionHits, queenEmptyHits, queenFullTicks, queenSurvivedHits;
        final long queenCompanionLimit, queenEmptyLimit, queenFullLimit, queenSurvivedLimit;
        final long aceDashesLimit, aceDashHitsLimit, aceEchoHitsLimit;
        final long aceHitsLimit, aceTicksLimit, aceFullHitsLimit;
        final long voltFullLimit, voltChargesLimit;
        final long slowLimit, shotLimit;
        final long heartHealingLimit, healingLimit, heartsLimit;
        Entry(Engine.Player player) {
            id = player.id; name = player.name; userId = player.userId;
            boolean queen = player.kit.kind == Queen.DEFINITION;
            queenCompanionLimit = queen ? MetaProgress.MAX_QUEEN_COMPANION_HITS - player.progress.queenCompanionHits() : 0;
            queenEmptyLimit = queen ? MetaProgress.MAX_QUEEN_EMPTY_HITS - player.progress.queenEmptyHits() : 0;
            queenFullLimit = queen ? MetaProgress.MAX_QUEEN_FULL_TICKS - player.progress.queenFullTicks() : 0;
            queenSurvivedLimit = queen ? MetaProgress.MAX_QUEEN_SURVIVED_HITS - player.progress.queenSurvivedHits() : 0;
            boolean ace = player.kit.kind == Ace.DEFINITION;
            aceOrbitLimit = ace ? MetaProgress.MAX_ACE_ORBIT_HITS - player.progress.aceOrbitHits() : 0;
            aceLaunchLimit = ace ? MetaProgress.MAX_ACE_LAUNCH_HITS - player.progress.aceLaunchHits() : 0;
            aceFullSalvoLimit = ace ? MetaProgress.MAX_ACE_FULL_SALVOS - player.progress.aceFullSalvos() : 0;
            aceDashesLimit = ace ? MetaProgress.MAX_ACE_DASHES - player.progress.aceDashes() : 0;
            aceDashHitsLimit = ace ? MetaProgress.MAX_ACE_DASH_HITS - player.progress.aceDashHits() : 0;
            aceEchoHitsLimit = ace ? MetaProgress.MAX_ACE_ECHO_HITS - player.progress.aceEchoHits() : 0;
            aceHitsLimit = ace ? MetaProgress.ACE_HIT_GOAL - player.progress.aceHits() : 0;
            aceTicksLimit = ace ? MetaProgress.MAX_ACE_TICKS - player.progress.aceFullTicks() : 0;
            aceFullHitsLimit = ace ? MetaProgress.MAX_ACE_FULL_HITS - player.progress.aceFullHits() : 0;
            boolean volt = player.kit.kind == Volt.DEFINITION;
            voltFullLimit = volt ? MetaProgress.MAX_VOLT_TICKS - player.progress.voltFullTicks() : 0;
            voltChargesLimit = volt ? MetaProgress.MAX_VOLT_CHARGES - player.progress.voltDashCharges() : 0;
            boolean cryo = player.kit.kind == Cryo.DEFINITION;
            slowLimit = cryo ? MetaProgress.MAX_SLOW_TICKS - player.progress.slowTicks() : 0;
            shotLimit = cryo ? MetaProgress.MAX_SHOTS - player.progress.shots() : 0;
            boolean symbiote = player.kit.kind == Symbiote.DEFINITION;
            heartHealingLimit = symbiote ? MetaProgress.MAX_HEART_HEALING - player.progress.symbioteHeartHealing() : 0;
            healingLimit = symbiote ? MetaProgress.MAX_SYMBIOTE_HEALING - player.progress.symbioteHealing() : 0;
            heartsLimit = symbiote ? MetaProgress.MAX_HEALING_HEARTS - player.progress.symbioteHearts() : 0;
        }
    }
    private final Map<Integer, Entry> entries = new LinkedHashMap<>();
    private List<Result> results = List.of();

    void clear() { entries.clear(); results = List.of(); }
    void start(Collection<Engine.Player> players) {
        clear();
        for (Engine.Player player : players) entries.put(player.id, new Entry(player));
    }
    void step(Collection<Engine.Player> players) {
        for (Engine.Player player : players) {
            Entry entry = entries.get(player.id);
            if (entry != null && player.alive()) entry.aliveTicks++;
        }
    }
    void damage(int owner, double damage) {
        Entry entry = entries.get(owner);
        if (entry != null && damage > 0) entry.damage = Engine.round(entry.damage + damage);
    }
    void clearWave(Collection<Engine.Player> players, int wave) {
        for (Engine.Player player : players) {
            Entry entry = entries.get(player.id);
            if (entry == null) continue;
            entry.maxWave = wave; entry.totalWaves++;
            if (player.alive()) entry.kills++;
        }
    }
    void death(int id) {
        Entry entry = entries.get(id);
        if (entry != null) entry.deaths++;
    }
    void cryoShot(int id) {
        Entry entry = entries.get(id);
        if (entry != null && entry.cryoShots < entry.shotLimit) entry.cryoShots++;
    }
    boolean tracksSlow(int id) {
        Entry entry = entries.get(id);
        return entry != null && entry.slowTicks < entry.slowLimit;
    }
    void slowed(int id) {
        Entry entry = entries.get(id);
        if (entry != null && entry.slowTicks < entry.slowLimit) entry.slowTicks++;
    }
    void symbioteHeart(int id, double ownHealing, boolean healedAnyone) {
        Entry entry = entries.get(id);
        if (entry == null) return;
        if (healedAnyone && entry.healingHearts < entry.heartsLimit) entry.healingHearts++;
        if (entry.heartHealing < entry.heartHealingLimit) entry.heartHealing = Math.min(entry.heartHealingLimit, entry.heartHealing + Math.max(0, Math.round(ownHealing * 10)));
        symbioteHealing(id, ownHealing);
    }
    void symbioteHealing(int id, double actual) {
        Entry entry = entries.get(id);
        if (entry != null && entry.healing < entry.healingLimit) entry.healing = Math.min(entry.healingLimit, entry.healing + Math.max(0, Math.round(actual * 10)));
    }
    void voltFull(int id) {
        Entry entry = entries.get(id);
        if (entry != null && entry.voltFullTicks < entry.voltFullLimit) entry.voltFullTicks++;
    }
    void aceFull(int id) {
        Entry entry = entries.get(id);
        if (entry != null && entry.aceFullTicks < entry.aceTicksLimit) entry.aceFullTicks++;
    }
    void aceHit(int id, boolean full, boolean afterDash) {
        Entry entry = entries.get(id);
        if (entry == null) return;
        if (entry.aceHits < entry.aceHitsLimit) entry.aceHits++;
        if (full && entry.aceFullHits < entry.aceFullHitsLimit) entry.aceFullHits++;
        if (afterDash && entry.aceDashHits < entry.aceDashHitsLimit) entry.aceDashHits++;
    }
    void aceDash(int id) {
        Entry entry = entries.get(id);
        if (entry != null && entry.aceDashes < entry.aceDashesLimit) entry.aceDashes++;
    }
    void aceEchoHit(int id) {
        Entry entry = entries.get(id);
        if (entry != null && entry.aceEchoHits < entry.aceEchoHitsLimit) entry.aceEchoHits++;
    }
    void aceOrbitHit(int id) {
        Entry entry = entries.get(id);
        if (entry != null && entry.aceOrbitHits < entry.aceOrbitLimit) entry.aceOrbitHits++;
    }
    void aceLaunchHit(int id) {
        Entry entry = entries.get(id);
        if (entry != null && entry.aceLaunchHits < entry.aceLaunchLimit) entry.aceLaunchHits++;
    }
    void aceFullSalvo(int id) {
        Entry entry = entries.get(id);
        if (entry != null && entry.aceFullSalvos < entry.aceFullSalvoLimit) entry.aceFullSalvos++;
    }
    void queenHit(int id, boolean companion, boolean empty) {
        Entry entry = entries.get(id);
        if (entry == null) return;
        if (companion && entry.queenCompanionHits < entry.queenCompanionLimit) entry.queenCompanionHits++;
        if (!companion && empty && entry.queenEmptyHits < entry.queenEmptyLimit) entry.queenEmptyHits++;
    }
    void queenFull(int id) {
        Entry entry = entries.get(id);
        if (entry != null && entry.queenFullTicks < entry.queenFullLimit) entry.queenFullTicks++;
    }
    void queenSurvivedHit(int id) {
        Entry entry = entries.get(id);
        if (entry != null && entry.queenSurvivedHits < entry.queenSurvivedLimit) entry.queenSurvivedHits++;
    }
    void voltCharges(int id, int actual) {
        Entry entry = entries.get(id);
        if (entry != null) entry.voltDashCharges = Math.min(entry.voltChargesLimit, entry.voltDashCharges + Math.max(0, actual));
    }
    void finish() {
        results = entries.values().stream()
                .map(e -> new Result(e.id, e.name, e.damage, e.aliveTicks * Engine.DT)).toList();
    }
    List<Result> results() { return results; }
    List<AccountResult> accountResults() {
        return entries.values().stream().filter(e -> e.userId > 0)
                .map(e -> new AccountResult(e.userId, e.maxWave, e.totalWaves, e.damage, e.deaths, e.kills, e.slowTicks, e.cryoShots,
                        e.heartHealing, e.healing, e.healingHearts, e.voltFullTicks, e.voltDashCharges, e.aceHits, e.aceFullTicks, e.aceFullHits,
                        e.aceDashes, e.aceDashHits, e.aceEchoHits, e.queenCompanionHits, e.queenEmptyHits,
                        e.queenFullTicks, e.queenSurvivedHits, e.aceOrbitHits, e.aceLaunchHits, e.aceFullSalvos)).toList();
    }
}
