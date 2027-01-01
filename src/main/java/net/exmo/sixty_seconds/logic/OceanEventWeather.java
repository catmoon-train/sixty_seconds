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
    public static boolean globalHazard(ServerLevel l) {
        var global=SixtySecondsEventSystem.activeEventType(EncounterState.source(l));return global!=null;
    }
    public static boolean allowed(String weather,int event) {
        return weather.isEmpty() || event>=81 && event<=100 && OceanEventDefinition.get(event).weather().equals(weather)
                && (!EXCLUSIVE.contains(weather) || event>=91);
    }
    public static void begin(ServerLevel l,UUID id,CompoundTag r,OceanEventDefinition d,long now) {
        if(!d.hasWeather() || !allowed(d.weather(),d.id()) || !OceanEventDirector.valid(l,id)) return;
        if(d.harmfulWeather() && (d.minDay()>r.getInt("day") || r.getInt("day")<=3 || globalHazard(l))) return;
        // 没有可见、可抵达的免费避难筏，就不启动这一场天气。
        if(d.harmfulWeather() && OceanEventDirector.shelter(l,id,r)==null) return;
        r.putString("weather",d.weather());r.putInt("weatherRadius",64);
        r.putLong("weatherFrom",now+(d.danger()>=2?800:400));
        r.putLong("weatherEnd",r.getLong("weatherFrom")+(d.danger()>=2?1800:1200));
        for(var p:l.players()) if(p.distanceToSqr(Vec3.atCenterOf(BlockPos.of(r.getLong("center"))))<128*128)
            p.displayClientMessage(Component.translatable("sea.weather.warning",Component.translatable("sea.weather."+d.weather()),advice(d.weather())),false);
    }
    public static Component advice(String profile) {return Component.translatable("sea.weather."+profile+".advice");}
    public static boolean active(CompoundTag r,long now) {
        return !r.getString("weather").isEmpty() && !r.getBoolean("weatherStopped") && now>=r.getLong("weatherFrom") && now<r.getLong("weatherEnd");
    }
    public static boolean sheltered(ServerLevel l,ServerPlayer p,CompoundTag r) {
        if(!l.canSeeSky(p.blockPosition().above())) return true;
        if(!r.hasUUID("shelter")) return false;
        var entity=l.getEntity(r.getUUID("shelter"));
        return entity instanceof OceanEventVesselEntity raft && !raft.isRemoved()
                && Math.abs(p.getY()-raft.getY())<3 && p.distanceToSqr(raft)<3.5*3.5;
    }
    public static void takeShelter(ServerLevel l,ServerPlayer p,CompoundTag r,long now) {
        if(!r.hasUUID("shelter")) {p.displayClientMessage(Component.translatable("sea.ui.no_shelter"),true);return;}
        var at=BlockPos.of(r.getLong("shelterAt"));
        p.displayClientMessage(sheltered(l,p,r)?Component.translatable("sea.ui.sheltered"):
                Component.translatable("sea.ui.return_shelter",at.getX(),at.getZ()),true);
    }
    private static boolean mask(ServerPlayer p) {return p.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.SIXTY_SECONDS_GAS_MASK);}
    private static boolean hazmat(ServerPlayer p) {return p.getItemBySlot(EquipmentSlot.CHEST).is(ModItems.SIXTY_SECONDS_HAZMAT_SUIT);}
    private static boolean carries(ServerPlayer p,net.minecraft.world.item.Item item) {return p.getMainHandItem().is(item)||p.getOffhandItem().is(item);}
    public static void tick(ServerLevel l,UUID id,CompoundTag r,List<ServerPlayer> participants,long now) {
        if(!OceanEventDirector.valid(l,id) || !allowed(r.getString("weather"),r.getInt("type")) || !active(r,now)) return;
        if(globalHazard(l)) {r.putBoolean("weatherStopped",true);return;}
        if(now%200!=0) return;
        String profile=r.getString("weather");if(profile.equals("phosphor_fog")) return;
        Vec3 center=Vec3.atCenterOf(BlockPos.of(r.getLong("center")));int radius=r.getInt("weatherRadius");
        // 后来进入的路人获得独立宽限，区域不会无提示伤人。
        for(var p:l.players()) {
            if(!SixtySecondsMonsterEntity.isValidPrey(p) || p.distanceToSqr(center)>radius*radius) continue;
            String key="exposure/"+p.getUUID();var exposure=r.getCompound(key);
            if(exposure.isEmpty()) {exposure.putLong("entered",now);r.put(key,exposure);p.displayClientMessage(Component.translatable("sea.weather.enter",advice(profile)),false);continue;}
            if(now-exposure.getLong("entered")<400 || sheltered(l,p,r)) continue;
            boolean rain=profile.endsWith("rain"),toxic=profile.contains("oil")||profile.contains("spore")||profile.contains("acid")||profile.contains("ash");
            if(carries(p,ModItems.SEA_CANOPY.get()) && (rain || profile.contains("salt") || profile.contains("heat") || profile.contains("steam"))) continue;
            if(rain && carries(p,ModItems.SIXTY_SECONDS_UMBRELLA) && !profile.equals("thunderstorm")) continue;
            if(toxic && mask(p)) continue;
            int max=OceanEventDefinition.get(r.getInt("type")).danger()>=2?20:10;
            var stats=SixtySecondsStatsComponent.KEY.get(p);
            if(profile.contains("cold")||profile.contains("rime")) {
                if(carries(p,ModItems.SEA_WARM_WRAP.get())) continue;
                drain(stats,exposure,"hunger",max/2);
            } else if(profile.contains("heat")||profile.contains("steam")) drain(stats,exposure,"thirst",max/2);
            else if(toxic||profile.contains("salt")||profile.contains("pollution")) {
                int amount=hazmat(p)?0:Math.min(2,max-exposure.getInt("pollution"));
                if(amount>0) {stats.pollution=Math.min(100,stats.pollution+amount);exposure.putInt("pollution",exposure.getInt("pollution")+amount);}
            } else if(profile.contains("tidal")||profile.contains("countercurrent")) {
                if(!carries(p,ModItems.SEA_ANCHOR.get()) && p.getVehicle()==null) {
                    double angle=r.getInt("seed")*.01;p.push(Math.sin(angle)*.06,0,Math.cos(angle)*.06);
                }
            } else if(profile.contains("storm")||profile.contains("static")||profile.contains("spark")) {
                if(!carries(p,ModItems.SEA_GROUNDING_KIT.get())) {
                    if(!exposure.contains("strike")) {exposure.putLong("strike",now+200);p.displayClientMessage(Component.translatable("sea.weather.strike"),true);}
                    else if(now>=exposure.getLong("strike")) {
                        if(p.distanceToSqr(center)<32*32) drain(stats,exposure,"sanity",Math.min(15,max));
                        exposure.remove("strike");
                    }
                }
            } else drain(stats,exposure,"sanity",Math.min(15,max));
            stats.sync();
        }
    }
    private static void drain(SixtySecondsStatsComponent stats,CompoundTag e,String key,int max) {
        if(e.getInt(key)>=max) return;e.putInt(key,e.getInt(key)+1);
        switch(key) {case "hunger"->stats.hunger=Math.max(15,stats.hunger-1);case "thirst"->stats.thirst=Math.max(15,stats.thirst-1);default->stats.sanity=Math.max(0,stats.sanity-1);}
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
                    selected==null?0:selected.getInt("weatherRadius"),selected==null?0:(int)Math.max(0,selected.getLong("weatherEnd")-now),shelter,l.dimension().location().toString()));
        }
        if(LAST.size()>512) LAST.keySet().removeIf(id->l.getServer().getPlayerList().getPlayer(id)==null);
    }
}
