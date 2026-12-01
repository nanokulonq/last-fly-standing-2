package game;

/** Explicit encounter access for mechanic fixtures, kept out of the generic engine. */
final class EncounterTestSupport {
    private EncounterTestSupport() { }
    static TimurEncounter timur(Engine e) { return (TimurEncounter)e.encounter; }
    static Kirill kirill(Engine e) { return ((KirillEncounter)e.encounter).kirill; }
}
