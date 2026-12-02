package game;

/** Explicit encounter access for mechanic fixtures, kept out of the generic engine. */
final class EncounterTestSupport {
    private EncounterTestSupport() { }
    static void chooseUpgrades(Engine e) {
        for (Engine.Player p : e.players.values()) if (p.inRound) {
            var u = p.upgrades;
            if (!u.common.isEmpty() && u.commonPick == null) e.upgrades.choose(e, p.id, e.epoch, e.wave, u.common.getFirst().name());
            if (!u.rare.isEmpty() && u.rarePick == null) e.upgrades.choose(e, p.id, e.epoch, e.wave, u.rare.getFirst().name());
        }
    }
    static TimurEncounter timur(Engine e) { return (TimurEncounter)e.encounter; }
    static Kirill kirill(Engine e) { return ((KirillEncounter)e.encounter).kirill; }
}
