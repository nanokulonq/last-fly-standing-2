package game;

/** Explicit encounter access for mechanic fixtures, kept out of the generic engine. */
final class EncounterTestSupport {
    private EncounterTestSupport() { }
    /** Mechanic fixtures begin after the real server-owned countdown. */
    static void startPlaying(Engine e, int host) {
        e.start(host);
        finishCountdown(e);
    }
    static void finishCountdown(Engine e) {
        while (e.startCountdown() >= 0) e.step();
    }
    static void chooseUpgrades(Engine e) {
        for (Engine.Player p : e.players.values()) if (p.inRound) {
            var u = p.upgrades;
            if (!u.common.isEmpty() && u.commonPick == null) e.upgrades.choose(e, p.id, e.epoch, e.wave, u.common.getFirst().name());
            if (!u.rare.isEmpty() && u.rarePick == null) e.upgrades.choose(e, p.id, e.epoch, e.wave, u.rare.getFirst().name());
        }
    }
    static TimurEncounter timur(Engine e) { return (TimurEncounter)e.encounter; }
    static Kirill kirill(Engine e) { return ((KirillEncounter)e.encounter).kirill; }
    /** Removes Kirill's random drifting course objects from fixtures that test other mechanics. */
    static void withoutCourseObjects(Engine e) {
        try {
            var json = new com.fasterxml.jackson.databind.ObjectMapper();
            e.settings = SettingsPatch.read(json, json.readTree("{\"kirill\":{\"obstacleCount\":0}}"), e.settings);
        } catch (Exception failure) { throw new IllegalStateException(failure); }
        if (e.encounter instanceof KirillEncounter fight) fight.kirill.hazards.flights.removeIf(f -> f.kind == KirillHazards.Kind.OBSTACLE);
    }
}
