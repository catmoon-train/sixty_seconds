package net.exmo.sixty_seconds.client.weather;

import net.exmo.sixty_seconds.weather.RegionalWeatherType;

/** Fractional emission avoids rounding sparse weather up to a particle every tick. */
public final class RegionalParticleBudget {
    private double credit;

    public void reset() {credit=0;}

    public static int maxAlive(RegionalWeatherType type) {
        return switch(type) {case SEA_FOG->20;case GEOTHERMAL_STEAM->24;case REEF_BREAKERS->32;default->128;};
    }

    public static int maxPerTick(RegionalWeatherType type) {
        return switch(type) {case SEA_FOG,GEOTHERMAL_STEAM->1;case REEF_BREAKERS->2;default->8;};
    }

    private static double rate(RegionalWeatherType type) {
        return switch(type) {case SEA_FOG->.25;case GEOTHERMAL_STEAM->1.0/3;case REEF_BREAKERS->1;default->8;};
    }

    public static int liveLimit(RegionalWeatherType type,boolean decreased) {
        return decreased?maxAlive(type)/2:maxAlive(type);
    }

    public int count(RegionalWeatherType type,int density,float strength,double multiplier,int configuredLimit,int alive,boolean decreased) {
        int limit=Math.min(maxPerTick(type),Math.max(0,configuredLimit));
        int available=Math.max(0,liveLimit(type,decreased)-alive);
        if(limit==0 || available==0 || strength<=0 || multiplier<=0) {reset();return 0;}
        double emission=Math.min(rate(type),Math.min(rate(type),density)*Math.min(1,strength)*multiplier);
        credit+=Math.min(limit,emission)*(decreased?.5:1);
        // The tolerance prevents 1/3 from losing an emission to floating point rounding.
        int count=Math.min(available,Math.min(limit,(int)(credit+1e-9)));
        credit=Math.max(0,credit-count);
        if(count==available) reset(); // Never save a burst while the live budget is full.
        return count;
    }

    public static int lifetime(RegionalWeatherType type) {
        return switch(type) {case SEA_FOG->40;case GEOTHERMAL_STEAM->36;case REEF_BREAKERS->28;default->64;};
    }

    public static float growth(RegionalWeatherType type,int age) {
        return switch(type) {
            case GEOTHERMAL_STEAM->1+Math.min(age,24)*.012F;
            case SEA_FOG->1+Math.min(age,28)*.004F;
            default->1;
        };
    }

    public static boolean nearby(double dx,double dy,double dz) {return dx*dx+dy*dy+dz*dz<=32*32;}
}
