package game;

import java.util.List;

/** Register each independent boss once. Bruno is part of Timur's encounter. */
final class Encounters {
    static final BossEncounter TIMUR = new TimurEncounter();
    static final BossEncounter KIRILL = new KirillEncounter();
    static final List<BossEncounter> ALL = List.of(TIMUR, KIRILL);
    private Encounters() { }
}
