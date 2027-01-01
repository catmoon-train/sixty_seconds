package net.exmo.sixty_seconds.logic;

import net.minecraft.nbt.CompoundTag;

/** Round-clock snapshots survive restarts with a different world tick origin. */
public final class GlobalWeatherState {
    private GlobalWeatherState() {}
    public static void capture(CompoundTag out,String type,long remaining,long roundClock,Integer decision) {
        if(decision!=null) out.putInt("decisionDay",decision);
        if(type==null || type.isEmpty() || remaining<=0) {out.remove("type");out.remove("endClock");return;}
        out.putString("type",type);out.putLong("endClock",roundClock+Math.min(12000,remaining));
    }
    public static long remaining(CompoundTag saved,long roundClock) {
        long end=saved.getLong("endClock");
        if(roundClock<0 || end<roundClock || end-roundClock>12000 || saved.getString("type").isEmpty()) return 0;
        return end-roundClock;
    }
}
