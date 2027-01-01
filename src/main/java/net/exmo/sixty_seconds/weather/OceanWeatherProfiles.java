package net.exmo.sixty_seconds.weather;

import java.util.*;

/** 稳定的专属天气资源名；不占用旧天气枚举的网络编号。 */
public final class OceanWeatherProfiles {
    public static final List<String> KEYS=List.of("salt_squall","phosphor_fog","oil_vapor","ferro_magnetic_squall",
            "static_sea_fog","rime_sea_fog","countercurrent_gust","blackout_dome","echo_rain","brine_steam_veil");
    private OceanWeatherProfiles() {}
    public static boolean contains(String key) {return KEYS.contains(key);}
    public static String particle(String key) {return "sea_weather_"+key;}
    public static float strength(double x,double y,double z,double cx,double cy,double cz,int radius) {
        if(radius<=0 || !Double.isFinite(x+y+z+cx+cy+cz)) return 0;
        double dx=x-cx,dz=z-cz;
        double edge=Math.min((radius-Math.sqrt(dx*dx+dz*dz))/8,(48-Math.abs(y-cy))/8);
        float t=(float)Math.max(0,Math.min(1,edge));return t*t*(3-2*t);
    }
}
