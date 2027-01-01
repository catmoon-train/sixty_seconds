package net.exmo.sixty_seconds.weather;

import net.exmo.sixty_seconds.network.OceanWeatherS2CPacket;
import net.exmo.sixty_seconds.logic.SixtySecondsEventSystem;

/** 局部事件槽只描述边界和表现，不修改原版世界时间/天气。 */
public final class OceanWeatherClient {
    private static OceanWeatherS2CPacket current;
    private static int age;
    private static int fade;
    private static float strength;
    private OceanWeatherClient() {}
    public static void set(OceanWeatherS2CPacket packet) {
        if(packet.profile().isEmpty() || packet.radius()<=0 || packet.radius()>256 || packet.remaining()<=0
                || !Double.isFinite(packet.x()+packet.y()+packet.z())) {reset();return;}
        if(current==null || !current.profile().equals(packet.profile()) || current.x()!=packet.x() || current.z()!=packet.z()) fade=0;
        current=packet;age=0;
    }
    public static void tick(double x,double y,double z) {
        if(current==null) return;
        if(!RoundTimeStopClient.paused() && ++age>=current.remaining()) {reset();return;}
        fade=Math.min(30,fade+1);
        strength=regionStrength(x,y,z)*fade/30F;
    }
    public static void tick(double x,double y,double z,String dimension) {
        if(current!=null && !current.dimension().equals(dimension)) {reset();return;}
        tick(x,y,z);
    }
    public static void reset() {current=null;age=0;fade=0;strength=0;}
    public static OceanWeatherS2CPacket current() {return current;}
    public static boolean inside(double x,double z) {
        if(current==null) return false;
        double dx=x-current.x(),dz=z-current.z();return dx*dx+dz*dz<current.radius()*current.radius();
    }
    public static float regionStrength(double x,double y,double z) {
        return current==null?0:OceanWeatherProfiles.strength(x,y,z,current.x(),current.y(),current.z(),current.radius());
    }
    public static float strength() {return strength;}
    public static int remaining() {return current==null?0:Math.max(0,current.remaining()-age);}
    public static long signalClock() {return current==null?0:current.signalClock()+age;}
    public static SixtySecondsEventSystem.EventType theme() {
        if(current==null || strength<=0 || current.theme()<0 || current.theme()>=SixtySecondsEventSystem.EventType.values().length) return null;
        return SixtySecondsEventSystem.EventType.values()[current.theme()];
    }
}
