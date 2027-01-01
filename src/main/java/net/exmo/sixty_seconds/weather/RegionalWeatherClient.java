package net.exmo.sixty_seconds.weather;

import net.exmo.sixty_seconds.network.RegionalWeatherS2CPacket;
import java.util.*;

/** Client state contains no client-only classes, and expires safely even after a lost removal packet. */
public final class RegionalWeatherClient {
    private static List<RegionalWeatherRegion> snapshots=List.of(),regions=List.of();
    private static String dimension="";
    private static int ticks,stale,fade,selectedId=-1;
    private static boolean paused;
    private static RegionalWeatherRegion selected;
    private static float strength;
    private static double sampleX,sampleY,sampleZ;
    private RegionalWeatherClient() {}
    public static void set(RegionalWeatherS2CPacket packet) {
        if(!dimension.equals(packet.dimension())) reset();
        if(packet.regions().isEmpty()) RegionalWeatherVehicleMotion.clear();
        dimension=packet.dimension();paused=packet.paused();snapshots=packet.regions();regions=snapshots;ticks=0;stale=0;
    }
    public static void tick(double x,double y,double z,String currentDimension) {
        sampleX=x;sampleY=y;sampleZ=z;
        if(!dimension.isEmpty() && !dimension.equals(currentDimension) || !RoundTimeStopClient.paused() && ++stale>400) {reset();return;}
        if(!paused && !RoundTimeStopClient.paused()) ticks++;
        regions=snapshots.stream().map(r->r.predict(ticks)).filter(r->r.remaining()>0).toList();
        RegionalWeatherRegion best=null;float maximum=0;
        for(var r:regions) {float at=r.visualAt(x,y,z);if(at>maximum) {best=r;maximum=at;}}
        if(best==null || best.id()!=selectedId) {fade=0;selectedId=best==null?-1:best.id();}
        fade=Math.min(30,fade+1);selected=best;strength=maximum*fade/30F;
    }
    public static List<RegionalWeatherRegion> regions() {return regions;}
    public static float animationPartial(float partial) {
        return paused || RoundTimeStopClient.paused() || !Float.isFinite(partial)?0:Math.clamp(partial,0,1);
    }
    public static RegionalWeatherRegion current() {return selected;}
    public static float strength() {return strength;}
    public static boolean jammed() {
        if(ClientWeatherState.hasPriorityWeather()) return false;
        for(var r:regions) if(r.type()==RegionalWeatherType.THUNDERZONE && r.at(sampleX,sampleY,sampleZ)>0) return true;return false;
    }
    public static int radarRange(int normal) {
        if(ClientWeatherState.hasPriorityWeather()) return normal;
        int result=normal;
        for(var r:regions) if(r.at(sampleX,sampleY,sampleZ)>0) result=Math.min(result,switch(r.type()) {case SEA_FOG->512;case ASHFALL,GEOTHERMAL_STEAM->768;default->normal;});
        return result;
    }
    public static void reset() {snapshots=List.of();regions=List.of();dimension="";ticks=0;stale=0;fade=0;selectedId=-1;selected=null;strength=0;paused=false;RegionalWeatherVehicleMotion.clear();}
}
