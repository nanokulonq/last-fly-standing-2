package game;

/** Independent, compounded growth percentages per global wave, starting at wave two. */
public record WaveScalingSettings(double timurHp, double kirillHp, double brunoHp,
                                  double tongue, double kick, double rain, double turnstile, double laser,
                                  double book, double contact, double question, double keyboard, double coconut) {
    public WaveScalingSettings {
        turnstile = 10;
        for (double value : new double[] {timurHp, kirillHp, brunoHp, tongue, kick, rain, turnstile,
                laser, book, contact, question, keyboard, coconut}) Settings.check(value, 0, 1000);
    }
    public static WaveScalingSettings defaults() {
        return new WaveScalingSettings(10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10);
    }
}
