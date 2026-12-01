package game;

/** Fixed world geometry, independent of each client's visible viewport. */
public final class ArenaBounds {
    public static final int WIDTH = 3840, HEIGHT = 2160;
    public static final int CENTER_X = WIDTH / 2, CENTER_Y = HEIGHT / 2;

    private ArenaBounds() {}
}
