package net.exmo.sixty_seconds.logic;

/** Shared server/client distress rhythm, expressed in ticks with a quiet inter-message gap. */
public final class OceanSignalPattern {
    private OceanSignalPattern() {}
    public static boolean flash(long clock,boolean real) {
        int t=Math.floorMod(clock,320);
        if(!real) return t%40<12;
        return t<60?t%20<8:t<180?(t-60)%40<26:t<240?(t-180)%20<8:false;
    }
    public static boolean starts(long clock,boolean real) {return flash(clock,real) && !flash(clock-1,real);}
}
