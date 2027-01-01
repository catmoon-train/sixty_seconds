package net.exmo.sixty_seconds.client.radar;

/** Wall-clock sweep gate: one request after each completed turn, never catch-up bursts. */
public final class RadarScan {
    public static final long PERIOD_NANOS=6_000_000_000L;
    private final long opened;
    private long turn=-1;
    public RadarScan(long opened) {this.opened=opened;}
    public boolean completed(long now) {
        long next=Math.max(0,(now-opened)/PERIOD_NANOS);
        if(next<=turn) return false;
        turn=next;return true;
    }
}
