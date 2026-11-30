package game;

/** Effective wave values; base room settings are never multiplied or overwritten. */
record WaveCombat(double timurHp, double kirillHp, double brunoHp,
                  double tongue, double kick, double rain, double turnstile, double laser,
                  double book, double contact, double question, double keyboard, double coconut) {
    // Keep arbitrarily long matches finite in simulation, rounding and float frames.
    static final double LIMIT = 1_000_000_000_000d;
    static double scale(double base, double percent, int wave) {
        if (base == 0) return 0;
        return Engine.round(Math.min(LIMIT, base * Math.pow(1 + percent / 100, Math.max(0, wave - 1))));
    }
    static WaveCombat from(Settings s, int wave) {
        WaveScalingSettings g = s.scaling(); BossDamageSettings d = s.damage();
        return new WaveCombat(scale(s.bossHp(), g.timurHp(), wave), scale(s.kirillHp(), g.kirillHp(), wave),
                scale(s.brunoHp(), g.brunoHp(), wave), scale(s.tongueDamage(), g.tongue(), wave),
                scale(d.kick(), g.kick(), wave), scale(s.rainDamage(), g.rain(), wave),
                scale(s.turnstileDamage(), g.turnstile(), wave), scale(d.laser(), g.laser(), wave),
                scale(d.book(), g.book(), wave), scale(d.contact(), g.contact(), wave),
                scale(d.question(), g.question(), wave), scale(d.keyboard(), g.keyboard(), wave),
                scale(d.coconut(), g.coconut(), wave));
    }
}
