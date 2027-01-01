package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.component.SixtySecondsStatsComponent;
import net.exmo.sixty_seconds.registry.ModItems;
import net.exmo.sixty_seconds.content.entity.SixtySecondsRvEntity;
import net.exmo.sixty_seconds.content.entity.SixtySecondsSeaVehicleEntity;
import net.exmo.sixty_seconds.bridge.fabric.ServerPlayNetworking;
import net.exmo.sixty_seconds.network.RegionalWeatherPushS2CPacket;
import net.exmo.sixty_seconds.weather.RegionalWeatherVehicleMotion;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Weather mechanics have independent pulses and final-unit budgets, including late entrants. */
public final class OceanWeatherMechanics {
    private OceanWeatherMechanics() {}
    public static int cap(int danger,String stat) {
        boolean high=danger>=2;
        return switch(stat) {case "health"->high?25:15;case "pollution"->high?20:10;case "sanity"->high?15:8;default->high?10:5;};
    }
    public static int reserve(CompoundTag e,String stat,int request,int maximum) {
        int n=Math.max(0,Math.min(request,maximum-e.getInt(stat)));
        e.putInt(stat,e.getInt(stat)+n);return n;
    }
    public static boolean pulse(long elapsed,int period,int warning,int active) {
        return Math.floorMod(elapsed,period)>=warning && Math.floorMod(elapsed,period)<warning+active;
    }
    public static void tick(ServerLevel l,UUID id,CompoundTag r,long now) {
        if(!OceanEventDirector.valid(l,id) || !OceanEventWeather.allowed(r.getString("weather"),r.getInt("type")) || !OceanEventWeather.active(r,now)) return;
        if(OceanEventWeather.globalHazard(l)) {r.putBoolean("weatherStopped",true);return;}
        String profile=r.getString("weather");
        if(profile.equals("phosphor_fog")) return;
        Vec3 center=Vec3.atCenterOf(BlockPos.of(r.getLong("center")));
        int danger=OceanEventDefinition.get(r.getInt("type")).danger();
        long elapsed=now-r.getLong("weatherFrom");
        var moved=new HashSet<UUID>();
        for(var p:l.players()) {
            if(!net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity.isValidPrey(p) || p.distanceToSqr(center)>r.getInt("weatherRadius")*r.getInt("weatherRadius")) continue;
            String key="exposure/"+p.getUUID();var e=r.getCompound(key);
            if(e.isEmpty()) {e.putLong("entered",now);r.put(key,e);p.displayClientMessage(Component.translatable("sea.weather.enter",OceanEventWeather.advice(profile)),false);}
            if(now-e.getLong("entered")<400) continue;
            var protection=OceanWeatherProtection.sample(l,p,r);
            boolean exposedBoat=(profile.equals("countercurrent_gust") || profile.equals("tidal_surge"))
                    && p.getRootVehicle() instanceof SixtySecondsRvEntity rv && rv.isUnpoweredAfloat();
            if(OceanWeatherProtection.protects(profile,protection) && !exposedBoat) continue;
            if(now%200==0) {OceanVoyageProgress.note(p,"weather");OceanVoyageProgress.note(p,"weather/"+profile);}
            boolean protectedUmbrella=Set.of("acid_rain","pollution_rain","poison_rain","slime_rain").contains(profile) && OceanWeatherProtection.carries(p,ModItems.SIXTY_SECONDS_UMBRELLA);
            if(protectedUmbrella) continue;
            var stats=SixtySecondsStatsComponent.KEY.get(p);
            switch(profile) {
                case "countercurrent_gust","tidal_surge" -> {
                    // A fixed gap on the upwind side is always navigable. One push per boat, not per passenger.
                    double angle=r.getInt("seed")*.01;
                    Vec3 wind=new Vec3(Math.sin(angle),0,Math.cos(angle));
                    if(p.position().subtract(center).dot(wind)<-12) continue;
                    Entity vehicle=p.getRootVehicle();
                    if(!moved.add(vehicle.getUUID()) || !pulse(elapsed,240,100,100)) continue;
                    Vec3 velocity=vehicle.getDeltaMovement(),side=wind.scale(.035);
                    if(vehicle instanceof SixtySecondsRvEntity || vehicle instanceof SixtySecondsSeaVehicleEntity) {
                        var next=BlockPos.containing(vehicle.position().add(side.scale(10)));
                        if(!l.hasChunkAt(next) || RegionalWeatherDirector.safe(l,next)
                                || !AiWorkBudget.take(l,TickWorkBudget.Work.WEATHER_PULL)) continue;
                        int lease=(int)Math.min(22,200-Math.floorMod(elapsed,240));
                        if(vehicle.getControllingPassenger() instanceof ServerPlayer driver)
                            ServerPlayNetworking.send(driver,new RegionalWeatherPushS2CPacket(vehicle.getId(),(float)side.x,0,(float)side.z,0,1,32767,true,lease));
                        else RegionalWeatherVehicleMotion.push(vehicle,side,1,32767,true,lease);
                    } else if(velocity.horizontalDistanceSqr()<.20) {vehicle.setDeltaMovement(velocity.add(side));vehicle.hurtMarked=true;}
                }
                case "ferro_magnetic_squall","electromagnetic_storm" -> {
                    p.getPersistentData().putLong("60sScannerNoise",l.getGameTime()+40);
                    if(now%200==0) drain(l,p,stats,e,"sanity",1,cap(danger,"sanity"));
                }
                case "static_sea_fog","thunderstorm","spark_rain" -> {
                    // Charge circles are fixed to the apparatus; leaving the marked circle evades the release.
                    Vec3 charge=center.add(Math.floorMod(r.getInt("seed"),2)==0?12:-12,0,8);
                    if(elapsed%240<60 && now%60==0) p.displayClientMessage(Component.translatable("sea.play.discharge",(int)charge.x,(int)charge.z),true);
                    if(pulse(elapsed,240,100,20) && p.position().distanceToSqr(charge)<5*5) damage(l,p,e,3,cap(danger,"health"));
                }
                case "brine_steam_veil" -> {
                    if(now%240==0) p.displayClientMessage(Component.translatable("sea.play.steam_warning"),true);
                    if(pulse(elapsed,240,100,60) && p.distanceToSqr(center)<18*18) {
                        damage(l,p,e,2,cap(danger,"health"));drain(l,p,stats,e,"thirst",1,cap(danger,"thirst"));
                    }
                }
                case "rime_sea_fog","cold_snap","frost_rain" -> {
                    if(now%200==0) {
                        drain(l,p,stats,e,"hunger",1,cap(danger,"hunger"));
                        p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN,40,0,false,false,false));
                    }
                }
                case "echo_rain" -> {
                    if(now%160==0) {
                        int signal=Math.floorMod(r.getInt("seed"),3)+1;
                        p.displayClientMessage(Component.translatable("sea.play.signal",signal),false);
                        drain(l,p,stats,e,"sanity",1,cap(danger,"sanity"));
                    }
                }
                case "oil_vapor","smog","acid_fog","spore_fog","toxic_spore","ash_fall","ember_storm","salt_squall","pollution_rain","acid_rain" -> {
                    if(profile.equals("oil_vapor") && !r.getBoolean("fireSuppressed") && now%100==0
                            && p.blockPosition().closerThan(OceanEventGameplay.node(r,1),7)) damage(l,p,e,3,cap(danger,"health"));
                    if(now%200==0) {
                        int add=OceanEquipment.hazmat(p)?1:2;
                        int n=reserve(l,p,e,"pollution",add,cap(danger,"pollution"));stats.pollution=Math.min(100,stats.pollution+n);
                    }
                }
                case "hail","crystal_storm" -> {
                    if(now%240==0) {e.putLong("impactAt",now+100);e.putLong("impactPos",p.blockPosition().asLong());p.displayClientMessage(Component.translatable("sea.play.impact_warning"),true);}
                    if(e.contains("impactAt") && now>=e.getLong("impactAt")) {
                        if(p.blockPosition().distSqr(BlockPos.of(e.getLong("impactPos")))<9) damage(l,p,e,3,cap(danger,"health"));e.remove("impactAt");
                    }
                }
                case "heat_wave","fire_rain" -> {if(now%200==0) drain(l,p,stats,e,"thirst",1,cap(danger,"thirst"));}
                default -> {if(now%200==0) drain(l,p,stats,e,"sanity",1,cap(danger,"sanity"));}
            }
            stats.sync();
        }
    }
    public static CompoundTag sharedBudget(ServerLevel l,ServerPlayer p) {
        var table=OceanEventDirector.table(l,"weatherLoss");
        int day=EncounterState.data(l).dayNumber;
        if(table.getInt("day")!=day) {for(String key:List.copyOf(table.getAllKeys())) table.remove(key);table.putInt("day",day);}
        String key=p.getUUID().toString();if(!table.contains(key)) table.put(key,new CompoundTag());
        return table.getCompound(key);
    }
    public static int reserve(ServerLevel l,ServerPlayer p,CompoundTag local,String stat,int request,int cap) {
        return reserve(local,sharedBudget(l,p),stat,request,cap);
    }
    public static int reserve(CompoundTag local,CompoundTag shared,String stat,int request,int cap) {
        int n=Math.max(0,Math.min(request,Math.min(cap-local.getInt(stat),cap-shared.getInt(stat))));
        reserve(local,stat,n,cap);reserve(shared,stat,n,cap);return n;
    }
    public static void damage(ServerLevel l,ServerPlayer p,CompoundTag local,int request,int cap) {
        var shared=sharedBudget(l,p);int remaining=Math.max(0,Math.min(cap-local.getInt("health"),cap-shared.getInt("health")));
        if(remaining==0) return;int actual=SixtySecondsHealthSystem.applyEnvironmentalInjury(p,request,remaining);
        reserve(local,"health",actual,cap);reserve(shared,"health",actual,cap);
    }
    public static void drain(ServerLevel l,ServerPlayer p,SixtySecondsStatsComponent s,CompoundTag local,String stat,int request,int cap) {
        drain(s,local,sharedBudget(l,p),stat,request,cap);
    }
    static void drain(SixtySecondsStatsComponent s,CompoundTag local,CompoundTag shared,String stat,int request,int cap) {
        int amount=reserve(local,shared,stat,drainRequest(s,stat,request),cap);
        applyDrain(s,stat,amount);
    }
    public static void damage(ServerPlayer p,CompoundTag e,int request,int cap) {
        int remaining=Math.max(0,cap-e.getInt("health"));
        if(remaining==0) return;
        int actual=SixtySecondsHealthSystem.applyEnvironmentalInjury(p,request,remaining);
        e.putInt("health",e.getInt("health")+actual);
    }
    public static void drain(SixtySecondsStatsComponent s,CompoundTag e,String stat,int n,int cap) {
        int amount=reserve(e,stat,drainRequest(s,stat,n),cap);
        applyDrain(s,stat,amount);
    }
    private static int drainRequest(SixtySecondsStatsComponent s,String stat,int request) {
        int current=switch(stat) {case "hunger"->s.hunger;case "thirst"->s.thirst;default->s.sanity;};
        int floor=stat.equals("hunger") || stat.equals("thirst")?15:0;
        return Math.min(Math.max(0,request),Math.max(0,current-floor));
    }
    private static void applyDrain(SixtySecondsStatsComponent s,String stat,int amount) {
        switch(stat) {case "hunger"->s.hunger-=amount;case "thirst"->s.thirst-=amount;default->s.sanity-=amount;}
    }
}
