package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.*;
import net.exmo.sixty_seconds.bridge.fabric.ServerPlayNetworking;
import net.exmo.sixty_seconds.island.*;
import net.exmo.sixty_seconds.network.RegionalWeatherS2CPacket;
import net.exmo.sixty_seconds.weather.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import java.util.*;

/** Event-layer regional weather; no vanilla weather state, block writes, or chunk tickets. */
public final class RegionalWeatherDirector {
    public static final int MAX_ACTIVE=2;
    private static final Map<UUID,String> LAST=new HashMap<>();
    private static final Map<ServerLevel,List<RegionalWeatherRegion>> CURRENT=new WeakHashMap<>();
    private static final Map<ServerLevel,UUID> ROUNDS=new WeakHashMap<>();
    private RegionalWeatherDirector() {}
    private static CompoundTag state(ServerLevel l) {return OceanEventDirector.table(l,"regional");}
    private static CompoundTag records(ServerLevel l) {
        var s=state(l);if(!s.contains("regions")) s.put("regions",new CompoundTag());return s.getCompound("regions");
    }
    public static List<RegionalWeatherRegion> active(ServerLevel l) {return CURRENT.getOrDefault(l,List.of());}
    public static boolean paused(ServerLevel l) {
        return RoundTimeStop.paused(l) || !simulating(l) || l.players().isEmpty() || OceanEventWeather.globalHazard(l)
                || SixtySecondsDayCycle.isSleepWindow(EncounterState.data(l),EncounterState.source(l).getGameTime());
    }
    private static boolean simulating(ServerLevel l) {
        if(EncounterState.playing(l)) return true;
        for(String k:records(l).getAllKeys()) if(records(l).getCompound(k).getBoolean("test")) return true;
        return false;
    }
    public static boolean safe(ServerLevel l,BlockPos at) {
        return IslandEncounters.protectedWater(l,at) || SixtySecondsAreaLevels.isSafeZone(l,at);
    }
    public static boolean eventAt(ServerLevel l,double x,double z) {
        for(var r:OceanEventDirector.active(l)) {
            if(!OceanEventWeather.active(r,OceanEventDirector.clock(l))) continue;
            var at=BlockPos.of(r.getLong("center"));double dx=x-at.getX(),dz=z-at.getZ();
            int radius=r.getInt("weatherRadius");
            if(dx*dx+dz*dz<(double)radius*radius) return true;
        }
        return false;
    }
    public static boolean jammed(ServerPlayer p) {
        if(!RegionalWeatherConfig.ENABLED.get() || paused(p.serverLevel()) || eventAt(p.serverLevel(),p.getX(),p.getZ())) return false;
        for(var r:active(p.serverLevel())) if(r.type()==RegionalWeatherType.THUNDERZONE && r.at(p.getX(),p.getY(),p.getZ())>0) return true;
        return false;
    }
    public static boolean checkRadar(ServerPlayer p) {
        if(!jammed(p)) return true;
        p.displayClientMessage(Component.translatable("radar.sixty_seconds.jammed"),true);return false;
    }
    /** Public event API. Test commands use the same lifecycle and safety bounds. */
    public static RegionalWeatherRegion start(ServerLevel l,String profile,double x,double z,float radius,int life) {
        return start(l,profile,x,z,radius,life,false);
    }
    public static RegionalWeatherRegion startTest(ServerLevel l,String profile,double x,double z,float radius,int life) {
        return start(l,profile,x,z,radius,life,true);
    }
    private static RegionalWeatherRegion start(ServerLevel l,String profile,double x,double z,float radius,int life,boolean test) {
        var type=RegionalWeatherType.find(profile);
        if(type==null || l.dimension()!=SixtySeconds.OCEAN_DIMENSION || !test && !EncounterState.playing(l)
                || !RegionalWeatherConfig.ENABLED.get() || records(l).size()>=MAX_ACTIVE
                || !test && type.danger>0 && !EncounterState.rules(l).pve() || !Double.isFinite(x+z)
                || Math.abs(x)>29_999_000 || Math.abs(z)>29_999_000 || !Float.isFinite(radius)) return null;
        int maxLife=RegionalWeatherType.lifeTicks(2,RegionalWeatherConfig.MAX_DAYS.get());
        life=Math.clamp(life,type.warning+200,maxLife);radius=Math.clamp(radius,16,type.maxRadius);
        if(type.anchored()) radius=Math.max(32,radius);
        if(type==RegionalWeatherType.WATERSPOUT || type==RegionalWeatherType.WHIRLPOOL) radius=Math.min(radius,64);
        var s=state(l);int id=Math.max(1,s.getInt("nextId"));s.putInt("nextId",id==Integer.MAX_VALUE?1:id+1);
        int seed=l.random.nextInt();
        if(test && type==RegionalWeatherType.REEF_BREAKERS) seed=(seed&~0xffff)|0x8000;
        double angle=(seed&0xffff)*Math.PI*2/65536.0;
        double speed=type.anchored() || type==RegionalWeatherType.DEAD_CALM || type==RegionalWeatherType.BIOLUMINESCENCE?0
                :type==RegionalWeatherType.SQUALL_LINE?.25:.05+l.random.nextDouble()*.10;
        double direction=angle+(type==RegionalWeatherType.SQUALL_LINE?Math.PI/2:0);
        var near=nearIsland(l,x,z,256);double y=near==null?OceanGeneration.of(l).seaY()+1:near.seaY+1;
        float peak=(float)Math.min(1.5,1+SixtySecondsDifficulty.get(l)*.025+(near!=null && (near.hardcore || near.level>=4)?.2:0));
        // Operator previews start fully visible, including before a round starts. Natural warnings remain intact.
        int warning=test?0:type.warning;
        int age=test?80:0;
        if(test) life=Math.min(maxLife,life+age);
        var r=new RegionalWeatherRegion(id,type,x,y,z,radius,age,life,warning,seed,(float)(Math.cos(direction)*speed),(float)(Math.sin(direction)*speed),peak,false);
        var n=r.save();n.putString("dimension",l.dimension().location().toString());n.putLong("endClock",s.getLong("clock")+r.remaining());
        n.putBoolean("test",test);
        if(type==RegionalWeatherType.BIOLUMINESCENCE && !test && !SixtySecondsDayCycle.isNight(EncounterState.data(l),EncounterState.source(l).getGameTime())) n.putBoolean("pendingNight",true);
        records(l).put(Integer.toString(id),n);refresh(l);
        if(!test && !n.getBoolean("pendingNight")) warn(l,r);
        sync(l,true);return r;
    }
    private static void warn(ServerLevel l,RegionalWeatherRegion r) {
        for(var p:l.players()) if(r.distanceSquared(p.getX(),p.getZ())<Math.pow(r.radius()+128,2))
            p.displayClientMessage(Component.translatable("sea.regional.warning",Component.translatable("sea.weather."+r.type().key),r.warning()/20),false);
    }
    public static int clear(ServerLevel l) {
        int count=0;
        for(var k:List.copyOf(records(l).getAllKeys())) if(records(l).getCompound(k).getString("dimension").equals(l.dimension().location().toString())) {finish(l,k);count++;}
        refresh(l);RegionalWeatherMechanics.clear(l);sync(l,true);return count;
    }
    private static void refresh(ServerLevel l) {
        var list=new ArrayList<RegionalWeatherRegion>(MAX_ACTIVE);
        for(String key:records(l).getAllKeys()) {
            var n=records(l).getCompound(key);if(!n.getString("dimension").equals(l.dimension().location().toString()) || n.getBoolean("pendingNight") || !EncounterState.playing(l) && !n.getBoolean("test")) continue;
            try {var r=RegionalWeatherRegion.load(n);if(r.remaining()>0 && list.size()<MAX_ACTIVE) list.add(r);}catch(IllegalArgumentException ignored) {}
        }
        list.sort(Comparator.comparingInt(RegionalWeatherRegion::id));CURRENT.put(l,List.copyOf(list));
    }
    public static void tick(ServerLevel l) {
        if(l.getGameTime()%5!=0) return;
        if(l.dimension()!=SixtySeconds.OCEAN_DIMENSION) {RegionalWeatherMechanics.clear(l);return;}
        var book=EncounterState.book(l);UUID round=book.hasUUID(EncounterState.ROUND)?book.getUUID(EncounterState.ROUND):new UUID(0,0);
        if(!round.equals(ROUNDS.put(l,round))) {CURRENT.remove(l);RegionalWeatherMechanics.clear(l);for(var p:l.players()) LAST.remove(p.getUUID());}
        if(!RegionalWeatherConfig.ENABLED.get() || !simulating(l)) {
            if(CURRENT.containsKey(l)) {CURRENT.remove(l);RegionalWeatherMechanics.clear(l);sync(l,true);}
            return;
        }
        if(!CURRENT.containsKey(l)) refresh(l);
        if(l.getGameTime()%20==0) {
            boolean paused=paused(l);var s=state(l);
            if(!paused) {
                s.putLong("clock",s.getLong("clock")+20);
                long clock=s.getLong("clock");
                for(String key:List.copyOf(records(l).getAllKeys())) {
                    var n=records(l).getCompound(key);if(!n.getString("dimension").equals(l.dimension().location().toString())) continue;
                    if(!EncounterState.playing(l) && !n.getBoolean("test")) continue;
                    boolean releasing=n.getBoolean("pendingNight");
                    if(n.getBoolean("pendingNight")) {
                        if(!SixtySecondsDayCycle.isNight(EncounterState.data(l),EncounterState.source(l).getGameTime())) {n.putLong("endClock",clock+n.getInt("life"));continue;}
                        n.remove("pendingNight");n.putLong("endClock",clock+n.getInt("life"));
                    }
                    try {
                        var r=RegionalWeatherRegion.load(n);
                        if(releasing) warn(l,r);
                        if(r.type()==RegionalWeatherType.BIOLUMINESCENCE && !n.getBoolean("test")
                                && !SixtySecondsDayCycle.isNight(EncounterState.data(l),EncounterState.source(l).getGameTime())) {finish(l,key);continue;}
                        int remaining=(int)Math.clamp(n.getLong("endClock")-clock,0,r.life()-r.age());
                        var next=r.predict(r.life()-r.age()-remaining);n.merge(next.save());
                        boolean nearby=l.players().stream().anyMatch(p->next.distanceSquared(p.getX(),p.getZ())<Math.pow(next.radius()+2048,2));
                        if(nearby) n.remove("absent");else if(!n.contains("absent")) n.putLong("absent",clock);
                        if(next.remaining()==0 || n.contains("absent") && clock-n.getLong("absent")>=400) finish(l,key);
                    } catch(IllegalArgumentException invalid) {finish(l,key);}
                }
                if(EncounterState.playing(l)) natural(l);
            }
            refresh(l);sync(l,false);
        }
        var current=active(l);
        if(!current.isEmpty() && !paused(l)) RegionalWeatherMechanics.tick(l,current);else RegionalWeatherMechanics.clear(l);
    }
    private static void finish(ServerLevel l,String key) {
        if(!records(l).getCompound(key).getBoolean("test")) state(l).putLong("lastEnd",OceanEventDirector.clock(l));
        records(l).remove(key);
    }
    private static SixtySecondsIsland nearIsland(ServerLevel l,double x,double z,int range) {
        var islands=SixtySecondsOceanWorldGen.islandsForChunk((int)x-range,(int)z-range,(int)x+range,(int)z+range,OceanGeneration.of(l));
        SixtySecondsIsland best=null;double distance=Double.MAX_VALUE;
        for(var i:islands) {double d=i.distSqr(x,z);if(d<distance) {best=i;distance=d;}}return best;
    }
    private static void natural(ServerLevel l) {
        var data=EncounterState.data(l);long gameTime=EncounterState.source(l).getGameTime();
        if(SixtySecondsDayCycle.subPhase(data,gameTime)!=SixtySecondsDayCycle.SubPhase.MORNING) return;
        var s=state(l);int day=data.dayNumber;var teams=new HashSet<String>();
        for(var p:l.players()) {
            if(!net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity.isValidPrey(p) || !teams.add(OceanEventDirector.teamKey(p))) continue;
            var ledger=OceanEventDirector.ledger(l,p);if(ledger.getInt("regionalRollDay")==day) continue;
            ledger.putInt("regionalRollDay",day);
            if(ledger.getInt("weatherDay")==day || EncounterState.book(l).getInt("globalHarmfulDay")==day || records(l).size()>=MAX_ACTIVE
                    || s.contains("lastEnd") && OceanEventDirector.clock(l)-s.getLong("lastEnd")<SixtySecondsDayCycle.DAY_TOTAL_TICKS) continue;
            var random=OceanEventRules.dailyRandom(EncounterState.book(l).getUUID(EncounterState.ROUND),OceanEventDirector.teamKey(p),day,true);
            if(random.nextDouble()>=RegionalWeatherType.dailyChance(day,SixtySecondsDifficulty.get(l),RegionalWeatherConfig.DAILY_CAP.get())) continue;
            for(int attempt=0;attempt<12;attempt++) {
                double a=random.nextDouble()*Math.PI*2,d=128+random.nextDouble()*256;
                double x=p.getX()+Math.cos(a)*d,z=p.getZ()+Math.sin(a)*d;var island=nearIsland(l,x,z,256);
                var type=choose(random,day,EncounterState.rules(l).pve(),island);
                if(type==null) continue;float radius=type.minRadius+random.nextInt(type.maxRadius-type.minRadius+1);
                if(type.anchored()) {if(island==null || !linked(type,island)) continue;x=island.centerX;z=island.centerZ;radius=Math.clamp(SixtySecondsIslandGenerator.terrainRadius(island)+32,32,128);}
                else if(island!=null) {
                    double shore=SixtySecondsIslandGenerator.terrainRadius(island)+radius*.65;
                    if(island.distSqr(x,z)<shore*shore) {double dir=Math.atan2(z-island.centerZ,x-island.centerX);x=island.centerX+Math.cos(dir)*shore;z=island.centerZ+Math.sin(dir)*shore;}
                }
                final double fx=x,fz=z;final float fr=radius;
                if(Math.abs(x)>29_998_000 || Math.abs(z)>29_998_000 || eventAt(l,x,z)
                        || l.players().stream().anyMatch(q->Math.hypot(q.getX()-fx,q.getZ()-fz)<Math.max(96,fr+16))
                        || active(l).stream().anyMatch(r->Math.sqrt(r.distanceSquared(fx,fz))<r.radius()+fr+64)) continue;
                if(type.danger>=2 && SixtySecondsOceanWorldGen.islandsForChunk((int)x-512,(int)z-512,(int)x+512,(int)z+512,OceanGeneration.of(l))
                        .stream().anyMatch(i->i.isEvacuation && Math.sqrt(i.distSqr(fx,fz))<fr+256+SixtySecondsIslandGenerator.terrainRadius(i))) continue;
                var region=start(l,type.key,x,z,radius,RegionalWeatherType.lifeTicks(type.minDays+random.nextDouble()*(type.maxDays-type.minDays),RegionalWeatherConfig.MAX_DAYS.get()));
                if(region==null) continue;
                ledger.putInt("weatherDay",day);
                break;
            }
        }
    }
    static boolean linked(RegionalWeatherType type,SixtySecondsIsland i) {
        if(i==null || i.type==null) return false;
        return switch(type) {
            case WATERSPOUT,REEF_BREAKERS->Set.of(SixtySecondsIsland.Type.CORAL,SixtySecondsIsland.Type.MARSH,SixtySecondsIsland.Type.SWAMP).contains(i.type);
            case THUNDERZONE->i.type==SixtySecondsIsland.Type.MILITARY || i.type==SixtySecondsIsland.Type.WIND_FARM;
            case SEA_FOG->Set.of(SixtySecondsIsland.Type.MARSH,SixtySecondsIsland.Type.QUARANTINE,SixtySecondsIsland.Type.FORSAKEN).contains(i.type);
            case WHIRLPOOL->i.type==SixtySecondsIsland.Type.ABYSS || i.type==SixtySecondsIsland.Type.CORAL;
            case DRIFT_ICE->i.type==SixtySecondsIsland.Type.FROST;
            case GEOTHERMAL_STEAM->i.type==SixtySecondsIsland.Type.VOLCANIC || i.type==SixtySecondsIsland.Type.INFERNO;
            case ASHFALL->Set.of(SixtySecondsIsland.Type.VOLCANIC,SixtySecondsIsland.Type.INFERNO,SixtySecondsIsland.Type.OIL,SixtySecondsIsland.Type.ASHEN).contains(i.type);
            case BIOLUMINESCENCE->Set.of(SixtySecondsIsland.Type.TROPICAL,SixtySecondsIsland.Type.CORAL,SixtySecondsIsland.Type.JUNGLE).contains(i.type);
            default->false;
        };
    }
    private static RegionalWeatherType choose(Random random,int day,boolean pve,SixtySecondsIsland island) {
        var list=new ArrayList<RegionalWeatherType>();
        for(var type:RegionalWeatherType.values()) {
            if(day<=3 && type.danger>=2 || !pve && type.danger>0 || type.anchored() && !linked(type,island)) continue;
            list.add(type);list.add(type);if(linked(type,island)) {list.add(type);if(type==RegionalWeatherType.DRIFT_ICE || type==RegionalWeatherType.ASHFALL || type==RegionalWeatherType.BIOLUMINESCENCE || type==RegionalWeatherType.GEOTHERMAL_STEAM) list.add(type);}
        }
        return list.isEmpty()?null:list.get(random.nextInt(list.size()));
    }
    public static void sync(ServerLevel l,boolean force) {
        var list=RegionalWeatherConfig.ENABLED.get() && simulating(l)?active(l):List.<RegionalWeatherRegion>of();
        boolean pause=paused(l);
        for(var p:l.players()) {
            boolean localEvent=eventAt(l,p.getX(),p.getZ());
            var personalized=list.stream().map(r->r.visibility(r.distanceSquared(p.getX(),p.getZ())<Math.pow(r.radius()+16,2)
                    && RegionalWeatherMechanics.visuallySheltered(l,p),localEvent)).toList();
            StringBuilder signature=new StringBuilder(l.dimension().location().toString()).append('/').append(pause);
            for(var r:personalized) signature.append('/').append(r.id()).append(':').append(r.phase()).append(':').append(r.sheltered()).append(':').append(r.suppressed());
            String key=signature.toString();
            if(!force && key.equals(LAST.get(p.getUUID())) && l.getGameTime()%200!=0) continue;
            LAST.put(p.getUUID(),key);ServerPlayNetworking.send(p,new RegionalWeatherS2CPacket(l.dimension().location().toString(),pause,personalized));
        }
        LAST.keySet().removeIf(id->l.getServer().getPlayerList().getPlayer(id)==null);
    }
    public static void clearRuntime() {CURRENT.clear();ROUNDS.clear();LAST.clear();RegionalWeatherMechanics.clearRuntime();RegionalWeatherVehicleMotion.clear();}
}
