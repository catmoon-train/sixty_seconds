package net.exmo.sixty_seconds.client.weather;

import net.exmo.sixty_seconds.network.RegionalWeatherImpactS2CPacket;
import net.exmo.sixty_seconds.weather.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EntityType;
import java.util.*;

/** At most two warning markers and client-only vanilla lightning: no server block callbacks. */
public final class RegionalWeatherEffects {
    public record Marker(RegionalWeatherImpactS2CPacket packet,int remaining) {}
    private static final Map<Integer,Marker> MARKERS=new LinkedHashMap<>();
    private static String dimension="";
    private static int lightningId=-1_500_000_000;
    private RegionalWeatherEffects() {}
    public static Collection<Marker> markers() {return MARKERS.values();}
    public static void receive(RegionalWeatherImpactS2CPacket packet) {
        var mc=Minecraft.getInstance();if(mc.level==null || !mc.level.dimension().location().toString().equals(packet.dimension())) return;
        if(!dimension.equals(packet.dimension())) reset();dimension=packet.dimension();
        MARKERS.remove(packet.region());if(MARKERS.size()<2) MARKERS.put(packet.region(),new Marker(packet,packet.delay()>0?packet.delay():12));
        if(packet.delay()==0 && packet.kind()==RegionalWeatherType.THUNDERZONE && !ClientWeatherState.hasPriorityWeather()
                && RegionalWeatherClient.regions().stream().anyMatch(r->r.id()==packet.region() && !r.suppressed())) {
            var bolt=EntityType.LIGHTNING_BOLT.create(mc.level);
            if(bolt!=null) {bolt.setId(lightningId--);bolt.moveTo(packet.x(),packet.y(),packet.z());bolt.setVisualOnly(true);mc.level.addEntity(bolt);}
        }
    }
    public static void tick(Minecraft mc) {
        if(mc.level==null || !dimension.equals(mc.level.dimension().location().toString())) {reset();return;}
        if(mc.isPaused()) return;
        MARKERS.replaceAll((id,m)->new Marker(m.packet,m.remaining-1));MARKERS.values().removeIf(m->m.remaining<=0);
    }
    public static void reset() {MARKERS.clear();dimension="";}
}
