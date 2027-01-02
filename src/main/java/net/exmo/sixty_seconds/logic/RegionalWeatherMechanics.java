package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.bridge.fabric.ServerPlayNetworking;
import net.exmo.sixty_seconds.component.SixtySecondsStatsComponent;
import net.exmo.sixty_seconds.content.entity.*;
import net.exmo.sixty_seconds.network.RegionalWeatherPushS2CPacket;
import net.exmo.sixty_seconds.network.RegionalWeatherImpactS2CPacket;
import net.exmo.sixty_seconds.registry.ModItems;
import net.exmo.sixty_seconds.weather.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.util.AbortableIterationConsumer.Continuation;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.*;
import java.util.*;

/** Bounded impulses and warned impacts. All costs share the existing weather loss ceilings. */
public final class RegionalWeatherMechanics {
    public static final ResourceLocation SPEED=SixtySeconds.id("regional_wind");
    private record Sample(ServerLevel level,BlockPos pos,int vehicle,long at,OceanWeatherProtection.Exposure exposure,boolean safe) {}
    private static final Map<UUID,Sample> SAMPLES=new HashMap<>();
    private static final Map<UUID,Vec3> POSITIONS=new HashMap<>();
    private static final Set<UUID> NIGHT_VISION=new HashSet<>();
    private static final Set<ServerLevel> AFFECTED=Collections.newSetFromMap(new WeakHashMap<>());
    private static final CompoundTag EMPTY=new CompoundTag();
    private static CompoundTag exposure(CompoundTag record,ServerPlayer p) {
        String key="exposure/"+p.getUUID();if(!record.contains(key)) record.put(key,new CompoundTag());return record.getCompound(key);
    }
    private RegionalWeatherMechanics() {}
    private static Sample sample(ServerLevel l,ServerPlayer p) {
        var previous=SAMPLES.get(p.getUUID());long now=l.getGameTime();
        if(previous==null || previous.level!=l || !previous.pos.equals(p.blockPosition()) || previous.vehicle!=p.getRootVehicle().getId() || now-previous.at>=10 || now<previous.at) {
            previous=new Sample(l,p.blockPosition(),p.getRootVehicle().getId(),now,OceanWeatherProtection.sample(l,p,EMPTY),RegionalWeatherDirector.safe(l,p.blockPosition()));
            SAMPLES.put(p.getUUID(),previous);
        }
        return previous;
    }
    public static boolean protectedFrom(ServerLevel l,ServerPlayer p,RegionalWeatherRegion r) {
        if(!net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity.isValidPrey(p) || !l.hasChunkAt(p.blockPosition())) return true;
        var s=sample(l,p);var e=s.exposure;
        if(s.safe || e.refuge() || e.sealed()) return true;
        return OceanWeatherProtection.protects(r.type().key,e)
                || r.type()==RegionalWeatherType.RAINSTORM && OceanWeatherProtection.carries(p,ModItems.SIXTY_SECONDS_UMBRELLA)
                || r.type()==RegionalWeatherType.ASHFALL && OceanEquipment.hazmat(p);
    }
    /** Only physical cover hides precipitation. Immunity and equipment must not hide the weather. */
    public static boolean visuallySheltered(ServerLevel l,ServerPlayer p) {
        var e=sample(l,p).exposure;
        return e.sealed() || e.refuge() || !l.canSeeSky(p.blockPosition().above());
    }
    public static void clear(ServerLevel l) {if(!AFFECTED.remove(l)) return;for(var p:l.players()) {speed(p,0);swim(p,0);nightVision(p,false);POSITIONS.remove(p.getUUID());}}
    public static void clearRuntime() {SAMPLES.clear();POSITIONS.clear();NIGHT_VISION.clear();AFFECTED.clear();}
    public static void remove(ServerPlayer p) {speed(p,0);swim(p,0);nightVision(p,false);SAMPLES.remove(p.getUUID());POSITIONS.remove(p.getUUID());}
    private static void speed(ServerPlayer p,double value) {
        attribute(p,Attributes.MOVEMENT_SPEED,value);
    }
    private static void swim(ServerPlayer p,double value) {attribute(p,net.neoforged.neoforge.common.NeoForgeMod.SWIM_SPEED,value);}
    private static void attribute(ServerPlayer p,net.minecraft.core.Holder<Attribute> type,double value) {
        var a=p.getAttribute(type);if(a==null) return;
        var old=a.getModifier(SPEED);
        if(old!=null && Math.abs(old.amount()-value)<.005) return;
        a.removeModifier(SPEED);if(Math.abs(value)>.001) a.addTransientModifier(new AttributeModifier(SPEED,value,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }
    private static void nightVision(ServerPlayer p,boolean active) {
        var existing=p.getEffect(MobEffects.NIGHT_VISION);
        boolean owned=NIGHT_VISION.contains(p.getUUID()) && existing!=null && existing.getDuration()<=60 && existing.getAmplifier()==0 && !existing.isVisible() && !existing.showIcon();
        if(!active) {if(owned) p.removeEffect(MobEffects.NIGHT_VISION);NIGHT_VISION.remove(p.getUUID());return;}
        if(existing==null || owned) {p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION,60,0,false,false,false));NIGHT_VISION.add(p.getUUID());}
    }
    public static void tick(ServerLevel l,List<RegionalWeatherRegion> regions) {
        AFFECTED.add(l);
        var moved=new HashSet<UUID>();
        var players=new ArrayList<>(l.players());
        if(!players.isEmpty()) Collections.rotate(players,-Math.floorMod((int)(l.getGameTime()/5),players.size()));
        for(var p:players) {
            var old=POSITIONS.put(p.getUUID(),p.position());var walking=old==null?p.getDeltaMovement():p.position().subtract(old);
            double slow=0,bonus=0,swimSlow=0;boolean glow=false;
            for(var r:regions) {
                float s=Math.min(1,r.at(p.getX(),p.getY(),p.getZ()));
                if(s>0 && l.getGameTime()%200==0) {OceanVoyageProgress.note(p,"weather");OceanVoyageProgress.note(p,"weather/"+r.type().key); }
                if(s<=0 || RegionalWeatherDirector.eventAt(l,p.getX(),p.getZ())) continue;
                // A closed cabin protects people; it cannot supply an empty boat with propulsion.
                if(unpoweredWind(p.getRootVehicle(),r)) push(l,p.getRootVehicle(),r,moved);
                if(protectedFrom(l,p,r)) continue;
                if((r.type()==RegionalWeatherType.GALE || r.type()==RegionalWeatherType.SQUALL_LINE || r.type()==RegionalWeatherType.CYCLONE) && !p.isPassenger()
                        && walking.dot(r.windAt(p.getX(),p.getZ()))<-.001) slow=Math.max(slow,.45*s);
                if(p.isInWater() && !p.isPassenger()) swimSlow=Math.max(swimSlow,switch(r.type()) {case WHIRLPOOL->.25*s;case DRIFT_ICE->.35*s;default->0;});
                if(r.type()==RegionalWeatherType.BIOLUMINESCENCE && l.isNight()) glow=true;
                if(r.type()==RegionalWeatherType.DEAD_CALM) bonus=.05*s;
                if(!r.type().vortex()) push(l,p.getRootVehicle(),r,moved);
                if(l.getGameTime()%20==0) pulse(l,p,r);
            }
            speed(p,slow>0?-slow:bonus);
            swim(p,-swimSlow);nightVision(p,glow);
        }
        int turn=(int)(l.getGameTime()/5);
        for(int index=0;index<regions.size();index++) {
            var r=regions.get(Math.floorMod(index+turn,regions.size()));
            if(r.type().vortex() && r.strength()>0) {
                // Players have priority over the bounded sample of nearby entities. No global entity iteration.
                var roots=new LinkedHashMap<UUID,Entity>();
                for(var p:l.players()) if(r.at(p.getX(),p.getY(),p.getZ())>0 && !protectedFrom(l,p,r)) roots.put(p.getRootVehicle().getUUID(),p.getRootVehicle());
                // A wide cyclone must not turn a bounded candidate count into a scan of its whole area.
                // Rotate one small observation window; every exposed player root was already added above.
                var observer=players.stream().filter(p->r.at(p.getX(),p.getY(),p.getZ())>0).findFirst().orElse(null);
                boolean cyclone=r.type()==RegionalWeatherType.CYCLONE;
                double queryX=cyclone && observer!=null?observer.getX():r.x(),queryZ=cyclone && observer!=null?observer.getZ():r.z();
                double queryRadius=cyclone?32:r.radius();
                var box=new AABB(queryX-queryRadius,r.y()-24,queryZ-queryRadius,queryX+queryRadius,r.y()+32,queryZ+queryRadius);
                var candidates=new ArrayList<Entity>(48);int[] inspected={0};
                if(!cyclone || observer!=null) l.getEntities().get(EntityTypeTest.forClass(Entity.class),box,e->{
                    if(e.isAlive() && (e.isPickable() || e instanceof LivingEntity) && !(e instanceof LightningBolt) && r.at(e.getX(),e.getY(),e.getZ())>0) candidates.add(e.getRootVehicle());
                    return ++inspected[0]>=96 || candidates.size()>=48?Continuation.ABORT:Continuation.CONTINUE;
                });
                candidates.sort(Comparator.comparingDouble(e->r.distanceSquared(e.getX(),e.getZ())));
                for(var e:candidates) if(roots.size()<48) roots.putIfAbsent(e.getUUID(),e);
                int used=0;var ordered=new ArrayList<>(roots.values());
                if(!ordered.isEmpty()) Collections.rotate(ordered,-Math.floorMod(turn,ordered.size()));
                for(var root:ordered) if(used<12 && push(l,root,r,moved)) used++;
            }
            if(l.getGameTime()%20==0) impacts(l,r);
        }
        if(l.getGameTime()%200==0) SAMPLES.keySet().removeIf(id->l.getServer().getPlayerList().getPlayer(id)==null);
    }
    private static boolean unpoweredWind(Entity root,RegionalWeatherRegion r) {
        return (r.type()==RegionalWeatherType.GALE || r.type()==RegionalWeatherType.SQUALL_LINE || r.type()==RegionalWeatherType.CYCLONE)
                && root instanceof SixtySecondsRvEntity rv && rv.isUnpoweredAfloat();
    }
    private static boolean push(ServerLevel l,Entity root,RegionalWeatherRegion r,Set<UUID> moved) {
        if(root.isRemoved() || moved.contains(root.getUUID()) || RegionalWeatherDirector.eventAt(l,root.getX(),root.getZ())
                || RegionalWeatherDirector.safe(l,root.blockPosition())) return false;
        if(root instanceof ServerPlayer p && protectedFrom(l,p,r)) return false;
        if(!unpoweredWind(root,r)) for(var passenger:root.getIndirectPassengers()) if(passenger instanceof ServerPlayer p && protectedFrom(l,p,r)) return false;
        if(!(root instanceof ServerPlayer) && !l.canSeeSky(root.blockPosition().above())) return false;
        boolean boat=root instanceof Boat || root instanceof SixtySecondsRvEntity;
        Vec3 force=r.force(root.getX(),root.getY(),root.getZ(),boat);
        float strength=Math.min(1,r.at(root.getX(),root.getY(),root.getZ()));
        if(strength<=0) return false;
        float factor=boat?switch(r.type()) {
            case SEA_FOG->1-.1F*strength;case DEAD_CALM->1-.25F*strength;case DRIFT_ICE->1-.2F*strength;
            case REEF_BREAKERS->1-.35F*strength;case ASHFALL->1-.15F*strength;case SQUALL_LINE->1-.4F*strength;
            case GALE->root.getLookAngle().dot(r.wind())<0?1-.35F*strength:1;default->1;
        }:1;
        if(force.lengthSqr()<1e-8 && factor>=1) return false;
        if(!AiWorkBudget.take(l,TickWorkBudget.Work.WEATHER_PULL)) return false;
        moved.add(root.getUUID());
        var next=BlockPos.containing(root.getX()+force.x*10,root.getY()+force.y*10,root.getZ()+force.z*10);
        if(!l.hasChunkAt(next) || RegionalWeatherDirector.safe(l,next)) force=Vec3.ZERO;
        float yaw=boat?(float)Math.sin(r.age()*.04+r.seed())*strength*(r.type()==RegionalWeatherType.WATERSPOUT?12:r.type()==RegionalWeatherType.REEF_BREAKERS?2:5):0;
        float ceiling=r.type()==RegionalWeatherType.WATERSPOUT?(float)r.y()+(boat?4:24):32767;
        boolean windDriven=r.type()==RegionalWeatherType.GALE || r.type()==RegionalWeatherType.SQUALL_LINE || r.type()==RegionalWeatherType.CYCLONE;
        if(root.getControllingPassenger() instanceof ServerPlayer driver) {
            ServerPlayNetworking.send(driver,new RegionalWeatherPushS2CPacket(root.getId(),(float)force.x,(float)force.y,(float)force.z,yaw,factor,ceiling,windDriven,12));
        } else if(root instanceof SixtySecondsSeaVehicleEntity || root instanceof SixtySecondsRvEntity) {
            RegionalWeatherVehicleMotion.push(root,force,factor,ceiling,windDriven,12);root.setYRot(root.getYRot()+yaw);root.hurtMarked=true;
        } else {
            Vec3 velocity=RegionalWeatherRegion.accelerate(root.getDeltaMovement().multiply(factor,1,factor),force);
            if(velocity.y>0) velocity=new Vec3(velocity.x,Math.min(velocity.y,Math.max(0,ceiling-root.getY())),velocity.z);
            root.setDeltaMovement(velocity);root.setYRot(root.getYRot()+yaw);root.hurtMarked=true;
        }
        if(r.type()==RegionalWeatherType.WATERSPOUT) root.fallDistance=0;
        return true;
    }
    private static void pulse(ServerLevel l,ServerPlayer p,RegionalWeatherRegion r) {
        if(!AiWorkBudget.take(l,TickWorkBudget.Work.WEATHER_PULSE)) return;
        var record=OceanEventDirector.table(l,"regional").getCompound("regions").getCompound(Integer.toString(r.id()));
        String entered="entered/"+p.getUUID();
        if(!record.contains(entered)) {record.putInt(entered,r.age());p.displayClientMessage(Component.translatable("sea.weather.enter",Component.translatable("sea.weather."+r.type().key)),false);}
        var stats=SixtySecondsStatsComponent.KEY.get(p);var budget=exposure(record,p);
        int danger=r.type().danger,elapsed=r.age()-r.warning();
        if(r.type()==RegionalWeatherType.WHIRLPOOL && p.isUnderWater() && !p.hasEffect(MobEffects.WATER_BREATHING) && !p.canBreatheUnderwater()) p.setAirSupply(Math.max(0,p.getAirSupply()-10));
        if(elapsed<=0 || elapsed%200!=0 || !EncounterState.playing(l)) return;
        switch(r.type()) {
            case GALE,SQUALL_LINE,CYCLONE->{if(r.strength()>=.75) OceanWeatherMechanics.drain(l,p,stats,budget,"thirst",1,OceanWeatherMechanics.cap(danger,"thirst"));}
            case RAINSTORM->OceanWeatherMechanics.drain(l,p,stats,budget,"sanity",1,OceanWeatherMechanics.cap(danger,"sanity"));
            case DRIFT_ICE->{OceanWeatherMechanics.drain(l,p,stats,budget,"hunger",1,OceanWeatherMechanics.cap(danger,"hunger"));OceanWeatherMechanics.drain(l,p,stats,budget,"thirst",1,OceanWeatherMechanics.cap(danger,"thirst"));}
            case GEOTHERMAL_STEAM,ASHFALL->{
                int n=OceanWeatherMechanics.reserve(l,p,budget,"pollution",1,OceanWeatherMechanics.cap(danger,"pollution"));stats.pollution=Math.min(100,stats.pollution+n);
                if(r.type()==RegionalWeatherType.GEOTHERMAL_STEAM) OceanWeatherMechanics.drain(l,p,stats,budget,"thirst",1,OceanWeatherMechanics.cap(danger,"thirst"));
            }
            case DEAD_CALM,BIOLUMINESCENCE->{
                if((r.type()==RegionalWeatherType.DEAD_CALM || l.isNight()) && OceanWeatherMechanics.reserve(l,p,budget,"regionalSanityGain",1,8)>0) stats.sanity=Math.min(100,stats.sanity+1);
            }
            case REEF_BREAKERS->{
                var root=p.getRootVehicle();
                if(root instanceof SixtySecondsSeaVehicleEntity ship && ship.vehicleHealth()>1 && l.random.nextFloat()<.2F
                        && !record.getBoolean("reefHit/"+root.getUUID()+"/"+elapsed)) {
                    record.putBoolean("reefHit/"+root.getUUID()+"/"+elapsed,true);ship.setVehicleHealth(ship.vehicleHealth()-1);
                }
            }
            default->{}
        }
        stats.sync();
    }
    private static void impacts(ServerLevel l,RegionalWeatherRegion r) {
        if(r.type()!=RegionalWeatherType.HAIL && r.type()!=RegionalWeatherType.THUNDERZONE && r.type()!=RegionalWeatherType.GEOTHERMAL_STEAM) return;
        var record=OceanEventDirector.table(l,"regional").getCompound("regions").getCompound(Integer.toString(r.id()));
        if(record.contains("impactAt") && r.age()>=record.getInt("impactAt")) {
            record.remove("impactAt");double x=record.getDouble("impactX"),z=record.getDouble("impactZ");
            if(l.hasChunkAt(BlockPos.containing(x,r.y(),z))) {
                impactPacket(l,r,x,z,0);
                if(r.type()!=RegionalWeatherType.THUNDERZONE) {
                    l.playSound(null,x,r.y(),z,net.minecraft.sounds.SoundEvents.GENERIC_SPLASH,net.minecraft.sounds.SoundSource.WEATHER,.8F,.7F);
                }
                for(var p:l.players()) if(Math.hypot(p.getX()-x,p.getZ()-z)<(r.type()==RegionalWeatherType.HAIL?2.5:5)
                        && r.at(p.getX(),p.getY(),p.getZ())>0 && !protectedFrom(l,p,r) && !RegionalWeatherDirector.eventAt(l,p.getX(),p.getZ())) {
                    float chance=l.random.nextFloat();int damage=r.type()==RegionalWeatherType.THUNDERZONE?2:r.type()==RegionalWeatherType.GEOTHERMAL_STEAM?1:chance<.12?2:chance<.72?1:0;
                    if(damage>0 && EncounterState.playing(l) && AiWorkBudget.take(l,TickWorkBudget.Work.WEATHER_PULSE))
                        OceanWeatherMechanics.damage(l,p,exposure(record,p),damage,OceanWeatherMechanics.cap(r.type().danger,"health"));
                }
            }
        }
        int period=r.type()==RegionalWeatherType.GEOTHERMAL_STEAM?160:200;
        if(r.age()<=r.warning() || (r.age()-r.warning())%period!=0 || record.contains("impactAt")) return;
        if(r.type()==RegionalWeatherType.THUNDERZONE && l.random.nextFloat()>=.08+.07*Math.min(1,r.strength())) return;
        var targets=l.players().stream().filter(p->r.at(p.getX(),p.getY(),p.getZ())>0 && !protectedFrom(l,p,r) && !RegionalWeatherDirector.eventAt(l,p.getX(),p.getZ())).toList();
        if(targets.isEmpty()) return;var p=targets.get(l.random.nextInt(targets.size()));
        double angle=l.random.nextDouble()*Math.PI*2,d=r.type()==RegionalWeatherType.HAIL?8+l.random.nextDouble()*8:0;
        double x=p.getX()+Math.cos(angle)*d,z=p.getZ()+Math.sin(angle)*d;
        record.putInt("impactAt",r.age()+60);record.putDouble("impactX",x);record.putDouble("impactZ",z);
        impactPacket(l,r,x,z,60);
        for(var q:targets) q.displayClientMessage(Component.translatable("sea.regional.impact_warning",Component.translatable("sea.weather."+r.type().key),(int)x,(int)z),true);
    }
    private static void impactPacket(ServerLevel l,RegionalWeatherRegion r,double x,double z,int delay) {
        var packet=new RegionalWeatherImpactS2CPacket(l.dimension().location().toString(),r.id(),r.type(),x,r.y()+.15,z,delay);
        for(var p:l.players()) if(Math.hypot(p.getX()-x,p.getZ()-z)<r.radius()+128) ServerPlayNetworking.send(p,packet);
    }
}
