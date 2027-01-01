package net.exmo.sixty_seconds.weather;

/** Common-side holder, also safe to load on a dedicated server. */
public final class RoundTimeStopClient {
    private static boolean paused;
    private RoundTimeStopClient() {}
    public static boolean paused() {return paused;}
    public static void set(boolean value) {paused=value;}
}
