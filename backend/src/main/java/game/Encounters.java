package game;

import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/** Register each independent boss once. Bruno is part of Timur's encounter. */
final class Encounters {
    record Definition(String id, Supplier<? extends BossEncounter> factory) {
        Definition {
            if (id == null || id.isBlank()) throw new IllegalArgumentException("Encounter ID is required.");
            Objects.requireNonNull(factory);
        }
        BossEncounter create() {
            BossEncounter encounter = Objects.requireNonNull(factory.get());
            if (!id.equals(encounter.id())) throw new IllegalArgumentException("Encounter factory ID mismatch.");
            return encounter;
        }
    }
    static final Definition TIMUR = new Definition("TIMUR", TimurEncounter::new);
    static final Definition KIRILL = new Definition("KIRILL", KirillEncounter::new);
    static final Definition MENTOR = new Definition("MENTOR", MentorEncounter::new);
    static final Definition VLAD = new Definition("VLAD", VladEncounter::new);
    static final List<Definition> ALL = List.of(TIMUR, KIRILL, MENTOR, VLAD);
    private Encounters() { }
}
