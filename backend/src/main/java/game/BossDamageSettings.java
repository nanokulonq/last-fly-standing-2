package game;

/** Base damage for attacks without a legacy top-level settings field. */
public record BossDamageSettings(double kick, double laser, double book, double contact,
                                 double question, double keyboard, double coconut) {
    public BossDamageSettings {
        for (double value : new double[] {kick, laser, book, contact, question, keyboard, coconut})
            Settings.check(value, 0, 100_000);
        kick = Engine.round(kick); laser = Engine.round(laser); book = Engine.round(book);
        contact = Engine.round(contact); question = Engine.round(question);
        keyboard = Engine.round(keyboard); coconut = Engine.round(coconut);
    }
    public static BossDamageSettings defaults() { return new BossDamageSettings(1, 1, 2, 1, 1, 2, 4); }
}
