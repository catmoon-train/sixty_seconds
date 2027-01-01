package net.exmo.sixty_seconds.weather;

import net.exmo.sixty_seconds.SixtySecondsDayCycle;
import java.util.Locale;

/** Stable wire order; append types only. Independent of the ten exclusive event profiles. */
public enum RegionalWeatherType {
    WATERSPOUT(2,48,64,.25,.75,200),
    GALE(1,96,128,.25,.75,120),
    RAINSTORM(1,64,96,.25,.75,200),
    HAIL(1,32,48,.10,.25,200),
    THUNDERZONE(2,64,96,.25,.75,200),
    SEA_FOG(0,96,128,.5,2,120),
    WHIRLPOOL(2,48,64,.25,.75,200),
    SQUALL_LINE(1,96,128,.10,.25,120),
    DEAD_CALM(0,64,96,.5,2,120),
    DRIFT_ICE(1,64,96,.5,2,200),
    REEF_BREAKERS(1,64,128,.25,.75,200),
    GEOTHERMAL_STEAM(1,48,96,.25,.75,200),
    ASHFALL(1,64,96,.25,.75,200),
    BIOLUMINESCENCE(0,64,96,.5,2,120),
    CYCLONE(2,128,256,.5,1,240);

    public final int danger,minRadius,maxRadius,warning;
    public final double minDays,maxDays;
    public final String key;
    RegionalWeatherType(int danger,int minRadius,int maxRadius,double minDays,double maxDays,int warning) {
        this.danger=danger;this.minRadius=minRadius;this.maxRadius=maxRadius;
        this.minDays=minDays;this.maxDays=maxDays;this.warning=warning;
        this.key="regional_"+name().toLowerCase(Locale.ROOT);
    }
    public boolean vortex() {return this==WATERSPOUT || this==WHIRLPOOL || this==CYCLONE;}
    public boolean hollow() {return anchored() || this==CYCLONE;}
    public boolean anchored() {return this==REEF_BREAKERS || this==GEOTHERMAL_STEAM;}
    public static RegionalWeatherType find(String key) {
        for(var t:values()) if(t.key.equals(key) || t.name().equalsIgnoreCase(key)) return t;
        return null;
    }
    public static double dailyChance(int day,int difficulty,double cap) {
        int d=Math.clamp(difficulty,0,10);
        double p=Math.min(Math.clamp(cap,0,.30),.05+(.015+.00025*d)*(Math.max(1,day)-1)+.010*d);
        return day<=3?p*.5:p;
    }
    public static int lifeTicks(double days,double configuredMaxDays) {
        return (int)Math.round(Math.clamp(days,.01,Math.clamp(configuredMaxDays,.01,2))*SixtySecondsDayCycle.DAY_TOTAL_TICKS);
    }
}
