package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.component.SixtySecondsStatsComponent;
import net.exmo.sixty_seconds.entity.*;
import net.exmo.sixty_seconds.registry.ModItems;
import net.exmo.sixty_seconds.network.OceanWeatherS2CPacket;
import net.exmo.sixty_seconds.bridge.fabric.ServerPlayNetworking;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** 事件源拥有天气生命周期。所有负面效果均为有总量上限的自定义属性消耗。 */
public final class OceanEventWeather {
    public static final Set<String> EXCLUSIVE=Set.copyOf(net.exmo.sixty_seconds.weather.OceanWeatherProfiles.KEYS);
    private static final Map<UUID,String> LAST=new HashMap<>();
    private OceanEventWeather() {}
    public static void clearRuntime() {LAST.clear();}
    public static boolean globalHazard(ServerLevel l) {
        var global=SixtySecondsEventSystem.activeEventType(EncounterState.source(l));return global!=null;
    }
    public static boolean allowed(String weather,int event) {
        return weather.isEmpty() || event>=81 && event<=100 && (profile(event,0).equals(weather) || profile(event,1).equals(weather))
                && (!EXCLUSIVE.contains(weather) || event>=91);
    }
    public static String profile(int event,int branch) {
        if(branch%2==1) return switch(event) {
            case 81->"acid_rain";case 82->"acid_fog";case 83->"frost_rain";case 84->"toxic_spore";
            case 88->"hail";case 89->"ember_storm";default->OceanEventDefinition.get(event).weather();
        };
        return OceanEventDefinition.get(event).weather();
    }
    public static void begin(ServerLevel l,UUID id,CompoundTag r,OceanEventDefinition d,long now) {
        if(!d.hasWeather() || !allowed(d.weather(),d.id()) || !OceanEventDirector.valid(l,id)) return;
        if(d.harmfulWeather() && (OceanEventPolicy.effectiveMinDay(d.minDay(),EncounterState.rules(l).days())>r.getInt("day") || r.getInt("day")<=3 || globalHazard(l))) return;
        // 没有可见、可抵达的免费避难筏，就不启动这一场天气。
        if(d.harmfulWeather() && OceanEventDirector.shelter(l,id,r)==null) return;
        String profile=profile(d.id(),r.getInt("seed"));
        r.putString("weather",profile);r.putInt("weatherRadius",64);
        r.putLong("weatherFrom",now+(d.danger()>=2?800:400));
        r.putLong("weatherEnd",r.getLong("weatherFrom")+(d.danger()>=2?1800:1200));
        for(var p:l.players()) if(p.distanceToSqr(Vec3.atCenterOf(BlockPos.of(r.getLong("center"))))<128*128)
            p.displayClientMessage(Component.translatable("sea.weather.warning",Component.translatable("sea.weather."+profile),advice(profile)),false);
    }
    public static Component advice(String profile) {return Component.translatable("sea.weather."+profile+".advice");}
    public static boolean active(CompoundTag r,long now) {
        return !r.getString("weather").isEmpty() && !r.getBoolean("weatherStopped") && now>=r.getLong("weatherFrom") && now<r.getLong("weatherEnd");
    }
    public static boolean sheltered(ServerLevel l,ServerPlayer p,CompoundTag r) {
        return OceanWeatherProtection.protects(r.getString("weather"),OceanWeatherProtection.sample(l,p,r));
    }
    public static void takeShelter(ServerLevel l,ServerPlayer p,CompoundTag r,long now) {
        if(!r.hasUUID("shelter")) {p.displayClientMessage(Component.translatable("sea.ui.no_shelter"),true);return;}
        var at=BlockPos.of(r.getLong("shelterAt"));
        p.displayClientMessage(sheltered(l,p,r)?Component.translatable("sea.ui.sheltered"):
                Component.translatable("sea.ui.return_shelter",at.getX(),at.getZ()),true);
    }
    private static boolean mask(ServerPlayer p) {return p.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.SIXTY_SECONDS_GAS_MASK);}
    private static boolean hazmat(ServerPlayer p) {return OceanEquipment.hazmat(p);}
    private static boolean carries(ServerPlayer p,net.minecraft.world.item.Item item) {return p.getMainHandItem().is(item)||p.getOffhandItem().is(item);}
    public static void tick(ServerLevel l,UUID id,CompoundTag r,List<ServerPlayer> participants,long now) {
        OceanWeatherMechanics.tick(l,id,r,now);
    }
    public static SixtySecondsEventSystem.EventType theme(String key) {
        try{return SixtySecondsEventSystem.EventType.valueOf(key.toUpperCase(Locale.ROOT));}catch(IllegalArgumentException ignored){}
        return switch(key) {
            case "salt_squall"->SixtySecondsEventSystem.EventType.SANDSTORM;
            case "oil_vapor"->SixtySecondsEventSystem.EventType.SMOG;
            case "ferro_magnetic_squall","static_sea_fog"->SixtySecondsEventSystem.EventType.ELECTROMAGNETIC_STORM;
            case "rime_sea_fog"->SixtySecondsEventSystem.EventType.COLD_SNAP;
            case "countercurrent_gust"->SixtySecondsEventSystem.EventType.TIDAL_SURGE;
            case "blackout_dome"->SixtySecondsEventSystem.EventType.SOUL_WIND;
            case "echo_rain"->SixtySecondsEventSystem.EventType.SPARK_RAIN;
            case "brine_steam_veil"->SixtySecondsEventSystem.EventType.HEAT_WAVE;
            default->SixtySecondsEventSystem.EventType.DENSE_FOG;
        };
    }
    public static void syncPlayers(ServerLevel l) {
        if(!net.exmo.sixty_seconds.SixtySeconds.isOcean(l)) return;
        long now=OceanEventDirector.clock(l);
        for(var p:l.players()) {
            CompoundTag selected=null;double distance=Double.MAX_VALUE;
            for(var r:OceanEventDirector.active(l)) if(active(r,now)) {
                double sq=p.distanceToSqr(Vec3.atCenterOf(BlockPos.of(r.getLong("center"))));
                if(sq<r.getInt("weatherRadius")*r.getInt("weatherRadius") && sq<distance) {selected=r;distance=sq;}
            }
            String profile=selected==null?"":selected.getString("weather");
            boolean shelter=selected!=null && sheltered(l,p,selected);
            String signature=l.dimension().location()+"/"+profile+"/"+shelter+"/"+(selected==null?0:selected.getLong("center"));
            if(signature.equals(LAST.get(p.getUUID())) && l.getGameTime()%200!=0) continue;
            LAST.put(p.getUUID(),signature);
            var pos=selected==null?BlockPos.ZERO:BlockPos.of(selected.getLong("center"));
            ServerPlayNetworking.send(p,new OceanWeatherS2CPacket(profile,profile.isEmpty()?-1:theme(profile).ordinal(),pos.getX()+.5,pos.getY()+1.05,pos.getZ()+.5,
                    selected==null?0:selected.getInt("weatherRadius"),selected==null?0:(int)Math.max(0,selected.getLong("weatherEnd")-now),shelter,l.dimension().location().toString(),now,selected!=null && selected.getInt("type")==99?selected.getInt("realDistress"):-1));
        }
        if(LAST.size()>512) LAST.keySet().removeIf(id->l.getServer().getPlayerList().getPlayer(id)==null);
    }
}
