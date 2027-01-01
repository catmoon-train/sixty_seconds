package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.*;
import net.exmo.sixty_seconds.entity.*;
import net.exmo.sixty_seconds.island.IslandEncounters;
import net.exmo.sixty_seconds.network.OceanEventPackets;
import net.exmo.sixty_seconds.registry.*;
import net.exmo.sixty_seconds.component.SixtySecondsStatsComponent;
import net.exmo.sixty_seconds.bridge.fabric.ServerPlayNetworking;
import net.minecraft.nbt.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;
import java.util.*;

/** 单线程有界事件调度；账本随主局 encounters 保存，区块卸载不会释放配额。 */
public final class OceanEventDirector {
    public static final String BOOK="seaEvents", EVENT="60sSeaEvent";
    private OceanEventDirector() {}
    private static CompoundTag root(ServerLevel level) {
        var book=EncounterState.book(level);if(!book.contains(BOOK)) book.put(BOOK,new CompoundTag());return book.getCompound(BOOK);
    }
    private static CompoundTag table(ServerLevel level,String key) {
        var book=root(level);if(!book.contains(key)) book.put(key,new CompoundTag());return book.getCompound(key);
    }
    public static long clock(ServerLevel level) {
        var data=EncounterState.data(level);
        return Math.max(0,data.dayNumber-1L)*OceanEventRules.DAY_TICKS+SixtySecondsDayCycle.elapsed(data,EncounterState.source(level).getGameTime());
    }
    private static String teamKey(ServerPlayer p) {
        int team=SixtySecondsStatsComponent.KEY.get(p).teamId;return team>=0?"t"+team:"p"+p.getUUID();
    }
    private static CompoundTag team(ServerLevel l,String key) {
        var teams=table(l,"teams");if(!teams.contains(key)) teams.put(key,new CompoundTag());return teams.getCompound(key);
    }
    public static CompoundTag record(ServerLevel level,UUID id) {return table(level,"active").getCompound(id.toString());}
    public static boolean valid(ServerLevel level,UUID id) {
        if(id==null || !EncounterState.playing(level)) return false;
        var r=record(level,id);return !r.isEmpty() && r.getString("dimension").equals(level.dimension().location().toString())
                && clock(level)<=r.getLong("expires") && !r.getBoolean("ended");
    }
    public static boolean managedAlive(ServerLevel level,Entity e) {
        var tag=e.getPersistentData();return !tag.hasUUID(EVENT) || valid(level,tag.getUUID(EVENT));
    }
    public static void removed(ServerLevel l,Entity entity) {
        var tag=entity.getPersistentData();if(!tag.hasUUID(EVENT)) return;
        var r=record(l,tag.getUUID(EVENT));if(!r.isEmpty()) r.getCompound("entities").remove("enemy/"+entity.getUUID());
    }
    public static boolean openNpc(ServerPlayer p,SixtySecondsNpcEntity npc) {
        if(!npc.getPersistentData().hasUUID(EVENT)) return false;
        var r=record(p.serverLevel(),npc.getPersistentData().getUUID(EVENT));
        if(r.hasUUID("primary") && p.serverLevel().getEntity(r.getUUID("primary")) instanceof OceanEventVesselEntity scene) open(p,scene);
        return true;
    }
    private static boolean eligible(ServerPlayer p) {
        ServerLevel l=p.serverLevel();return SixtySecondsMonsterEntity.isValidPrey(p)
                && (l.dimension()==SixtySeconds.OCEAN_DIMENSION || net.exmo.sixty_seconds.arena.SixtySecondsSearchZones.isInSearchZone(p))
                && !IslandEncounters.protectedWater(l,p.blockPosition()) && !SixtySecondsAreaLevels.isSafeZone(l,p.blockPosition());
    }
    private static boolean participating(CompoundTag r,ServerPlayer p) {return r.getCompound("teams").contains(teamKey(p));}
    public static void tick(ServerLevel level) {
        if(level.getGameTime()%20!=0 || !EncounterState.playing(level)) return;
        deliverRefunds(level);
        long now=clock(level);var active=table(level,"active");
        for(String key:List.copyOf(active.getAllKeys())) {
            var r=active.getCompound(key);
            if(!r.getString("dimension").equals(level.dimension().location().toString())) continue;
            UUID id=UUID.fromString(key);
            if(now>r.getLong("expires") || r.getBoolean("ended")) {finish(level,id,r);continue;}
            var center=Vec3.atCenterOf(BlockPos.of(r.getLong("center")));
            var people=level.players().stream().filter(p->eligible(p) && participating(r,p) && p.distanceToSqr(center)<192*192).toList();
            if(people.isEmpty()) {
                if(!r.contains("absent")) r.putLong("absent",now);
                if(now-r.getLong("absent")>400) {finish(level,id,r);continue;}
            } else r.remove("absent");
            advanceJob(level,id,r,now);
            if(r.getBoolean("combat")) combat(level,id,r,now);
            OceanEventWeather.tick(level,id,r,people,now);
            if(r.getInt("step")>=OceanEventDefinition.get(r.getInt("type")).steps().size() && !r.contains("ready")) {
                r.putLong("ready",now);for(var p:people) p.displayClientMessage(Component.translatable("sea.ui.reward_ready"),false);
            }
        }
        OceanEventWeather.syncPlayers(level);
        if(level.players().isEmpty() || level.getGameTime()%200!=0) return;
        var game=EncounterState.data(level);int day=game.dayNumber;
        int elapsed=(int)SixtySecondsDayCycle.elapsed(game,EncounterState.source(level).getGameTime());
        if(elapsed<1200 || SixtySecondsDayCycle.isSleepWindow(game,EncounterState.source(level).getGameTime())) return;
        int inDimension=0,major=0;
        for(String key:active.getAllKeys()) {var r=active.getCompound(key);if(r.getString("dimension").equals(level.dimension().location().toString())) {inDimension++;if(OceanEventDefinition.get(r.getInt("type")).danger()>=2) major++;}}
        if(inDimension>=3) return;
        var visited=new HashSet<String>();var players=new ArrayList<>(level.players());Collections.rotate(players,-Math.floorMod((int)(now/200),players.size()));
        for(var p:players) {
            if(!eligible(p) || !visited.add(teamKey(p))) continue;
            var t=team(level,teamKey(p));OceanEventRules.plan(t,day,new Random(EncounterState.book(level).getUUID(EncounterState.ROUND).getLeastSignificantBits()^teamKey(p).hashCode()^day*6364136223846793005L));
            if(t.getInt("day")!=day) {t.putInt("day",day);t.putInt("used",0);}
            if(!OceanEventRules.scheduled(t,elapsed) || !OceanEventRules.quota(t,day) || !OceanEventRules.cooldown(t,now)
                    || now<t.getLong("retry") || occupied(level,p,128)) continue;
            var recent=new HashSet<Integer>();for(int n=1;n<=100;n++) if(OceanEventRules.recent(t,day,n)) recent.add(n);
            boolean weather=t.getInt("weatherDay")!=day && !OceanEventWeather.globalHazard(level);
            var def=OceanEventDefinition.choose(day,EncounterState.rules(level).pve(),weather,major>0 || OceanPopulation.hasMajorThreat(level,p.blockPosition()),recent,new Random(level.getRandom().nextLong()));
            t.putLong("retry",now+600);
            if(def!=null && start(level,p,def,false)!=null) break;
        }
    }
    private static boolean occupied(ServerLevel l,ServerPlayer p,double radius) {
        for(String key:table(l,"active").getAllKeys()) {
            var r=table(l,"active").getCompound(key);
            Vec3 center=Vec3.atCenterOf(BlockPos.of(r.getLong("center")));
            if(r.getString("dimension").equals(l.dimension().location().toString())
                    && (participating(r,p) || p.distanceToSqr(center)<radius*radius)) return true;
        }
        return false;
    }
    public static UUID start(ServerLevel level,ServerPlayer player,OceanEventDefinition def,boolean manual) {
        if(!EncounterState.playing(level)) return null;
        int today=EncounterState.data(level).dayNumber;
        if(def.minDay()>today || today<=3 && def.danger()>0 || occupied(level,player,128) || active(level).size()>=3) return null;
        var spot=findSpot(level,player.blockPosition());if(spot==null) return null;
        var id=UUID.randomUUID();var r=new CompoundTag();long now=clock(level);int day=EncounterState.data(level).dayNumber;
        r.putInt("type",def.id());r.putInt("day",day);r.putLong("start",now);r.putLong("expires",now+4800);
        r.putLong("center",spot.asLong());r.putString("dimension",level.dimension().location().toString());r.putInt("seed",level.getRandom().nextInt(1000000));
        r.putInt("waves",Math.min(OceanEventRules.waves(day),def.id()==41?1:def.id()==46?4:2));
        r.putInt("maxAlive",OceanEventRules.aliveCap(day));r.putInt("maxTotal",OceanEventRules.totalCap(day));
        r.put("teams",new CompoundTag());r.put("entities",new CompoundTag());
        table(level,"active").put(id.toString(),r);
        // 先生成场景，再消耗额度；失败只退避。
        var scene=spawnScene(level,id,r,OceanSceneKind.from(def.scene()),spot,0,false);
        if(scene==null) {table(level,"active").remove(id.toString());return null;}
        r.putUUID("primary",scene.getUUID());
        for(int i=1;i<=2;i++) {
            BlockPos node=spot.offset(i==1?9:-9,0,i==1?7:-7);
            if(safeWater(level,node,1)) spawnScene(level,id,r,OceanSceneKind.BEACON,node,i,false);
        }
        for(var p:level.players()) if(eligible(p) && (p==player || p.distanceToSqr(player)<128*128)) {
            r.getCompound("teams").putBoolean(teamKey(p),true);var t=team(level,teamKey(p));
            if(!manual) OceanEventRules.consume(t,day,def.id(),now);
            if(def.harmfulWeather()) t.putInt("weatherDay",day);
            p.displayClientMessage(Component.translatable("sea.ui.sighted",Component.translatable("sea.event."+def.key()+".name"),spot.getX(),spot.getZ()),false);
        }
        if(def.category()==1 || def.category()==2) spawnCivilian(level,id,r,spot,def.category()==2?SixtySecondsNpcEntity.Variant.MERCHANT:SixtySecondsNpcEntity.Variant.TRAVELER);
        OceanEventWeather.begin(level,id,r,def,now);
        return id;
    }
    private static BlockPos findSpot(ServerLevel level,BlockPos near) {
        for(int attempt=0;attempt<12;attempt++) {
            double angle=level.getRandom().nextDouble()*Math.PI*2,dist=36+level.getRandom().nextInt(24);
            int x=near.getX()+(int)(Math.cos(angle)*dist),z=near.getZ()+(int)(Math.sin(angle)*dist);
            var column=new BlockPos(x,near.getY(),z);if(!level.hasChunkAt(column)) continue;
            for(int y=near.getY()+7;y>=near.getY()-12;y--) {var p=new BlockPos(x,y,z);
                if(level.getFluidState(p).is(FluidTags.WATER) && level.getBlockState(p.above()).isAir() && safeWater(level,p,6)) return p;}
        }
        return null;
    }
    private static boolean safeWater(ServerLevel level,BlockPos pos,int radius) {
        if(!level.hasChunksAt(pos.offset(-radius,-2,-radius),pos.offset(radius,5,radius))
                || IslandEncounters.protectedWater(level,pos) || IslandEncounters.blocksExit(level,pos,radius)
                || SixtySecondsAreaLevels.isSafeZone(level,pos) || !level.getWorldBorder().isWithinBounds(pos)) return false;
        for(int x=-radius;x<=radius;x+=Math.max(1,radius)) for(int z=-radius;z<=radius;z+=Math.max(1,radius)) {
            var p=pos.offset(x,0,z);
            if(!level.getFluidState(p).is(FluidTags.WATER) || !level.getFluidState(p.below()).is(FluidTags.WATER)) return false;
            for(int y=1;y<=4;y++) if(!level.getBlockState(p.above(y)).getCollisionShape(level,p.above(y)).isEmpty()) return false;
        }
        return level.players().stream().noneMatch(p->p.distanceToSqr(Vec3.atCenterOf(pos))<14*14);
    }
    static OceanEventVesselEntity spawnScene(ServerLevel l,UUID id,CompoundTag r,OceanSceneKind kind,BlockPos pos,int node,boolean raider) {
        var e=ModEntities.OCEAN_EVENT_VESSEL.get().create(l);if(e==null) return null;
        e.configure(id,node,kind,pos.getY()+.5);e.setPos(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5);e.setYRot(l.getRandom().nextFloat()*360);e.setRaider(raider);
        if(!l.noCollision(e) || !l.addFreshEntity(e)) return null;
        r.getCompound("entities").putUUID("scene"+node+"/"+e.getUUID(),e.getUUID());return e;
    }
    static OceanEventVesselEntity shelter(ServerLevel l,UUID id,CompoundTag r) {
        var center=BlockPos.of(r.getLong("center"));
        for(var offset:List.of(new BlockPos(0,0,12),new BlockPos(0,0,-12),new BlockPos(12,0,0),new BlockPos(-12,0,0))) {
            var at=center.offset(offset);
            if(safeWater(l,at,2)) {
                var raft=spawnScene(l,id,r,OceanSceneKind.LIFERAFT,at,3,false);
                if(raft!=null) {r.putUUID("shelter",raft.getUUID());r.putLong("shelterAt",at.asLong());return raft;}
            }
        }
        return null;
    }
    private static void spawnCivilian(ServerLevel l,UUID id,CompoundTag r,BlockPos pos,SixtySecondsNpcEntity.Variant variant) {
        var npc=SixtySecondsNpcSpawner.spawnAt(l,pos.above(),variant,0,"default",5,-1);
        if(npc==null) return;npc.setNoAi(true);npc.setBattleMob(true);npc.getPersistentData().putUUID(EVENT,id);
        if(r.hasUUID("primary") && l.getEntity(r.getUUID("primary")) instanceof OceanEventVesselEntity vessel) {
            npc.setPos(vessel.getX(),vessel.getY()+.8,vessel.getZ());npc.setNoGravity(true);
        }
        r.getCompound("entities").putUUID("npc/"+npc.getUUID(),npc.getUUID());
    }
    public static void open(ServerPlayer p,OceanEventVesselEntity scene) {
        var l=p.serverLevel();if(!eligible(p) || p.distanceToSqr(scene)>144 || !valid(l,scene.eventId())) return;
        var r=record(l,scene.eventId());if(!participating(r,p)) {
            var t=team(l,teamKey(p));if(!OceanEventRules.quota(t,EncounterState.data(l).dayNumber) || !OceanEventRules.cooldown(t,clock(l))) return;
            r.getCompound("teams").putBoolean(teamKey(p),true);OceanEventRules.consume(t,EncounterState.data(l).dayNumber,r.getInt("type"),clock(l));
        }
        var d=OceanEventDefinition.get(r.getInt("type"));int index=r.getInt("step");
        var step=d.steps().get(Math.min(index,d.steps().size()-1));
        int code=Math.floorMod(r.getInt("seed")+index*7,3)+1;
        int station=station(r,index);
        var detail=Component.translatable("sea.ui.route_note",station,BlockPos.of(r.getLong("center")).getX(),BlockPos.of(r.getLong("center")).getZ());
        if(step.operation()==OceanEventDefinition.Operation.DECODE) detail.append("\n").append(Component.translatable("sea.ui.code_note",code));
        if(!step.item().isEmpty()) detail.append("\n").append(Component.translatable("sea.ui.cost",step.count(),item(step.item()).getDescription()));
        if(!r.getString("weather").isEmpty()) detail.append("\n").append(OceanEventWeather.advice(r.getString("weather")));
        int progress=r.contains("jobEnd")?(int)Math.max(0,(r.getLong("jobEnd")-clock(l)+19)/20):0;
        ServerPlayNetworking.send(p,new OceanEventPackets.Open(scene.getId(),d.id(),index,step.text(),detail,step.operation().ordinal(),index,d.steps().size(),progress,
                r.getInt("wave"),r.getInt("waves"),r.getBoolean("claimed"),OceanEventWeather.sheltered(l,p,r)));
    }
    private static int station(CompoundTag r,int index) {
        var d=OceanEventDefinition.get(r.getInt("type"));var op=d.steps().get(Math.min(index,d.steps().size()-1)).operation();
        return op==OceanEventDefinition.Operation.TRACE || op==OceanEventDefinition.Operation.NAVIGATE || op==OceanEventDefinition.Operation.ESCORT ? index%2+1:0;
    }
    public static void action(ServerPlayer p,int entityId,int action,int choice) {
        if(!(p.serverLevel().getEntity(entityId) instanceof OceanEventVesselEntity scene) || p.distanceToSqr(scene)>144
                || !eligible(p) || !valid(p.serverLevel(),scene.eventId())) return;
        var l=p.serverLevel();var r=record(l,scene.eventId());if(!participating(r,p)) return;
        long now=clock(l);String throttle="click/"+p.getUUID();if(now<r.getLong(throttle)) return;r.putLong(throttle,now+6);
        if(action==1) {OceanEventWeather.takeShelter(l,p,r,now);open(p,scene);return;}
        if(action==3) {r.getCompound("teams").remove(teamKey(p));team(l,teamKey(p)).putLong("end",now);if(r.getCompound("teams").isEmpty()) finish(l,scene.eventId(),r);return;}
        var d=OceanEventDefinition.get(r.getInt("type"));int index=r.getInt("step");
        if(action==2) {if(index>=d.steps().size()) claim(l,p,scene.eventId(),r,d);return;}
        if(action!=0 || index>=d.steps().size() || r.contains("jobEnd") || r.getBoolean("combat")) {open(p,scene);return;}
        var step=d.steps().get(index);int required=station(r,index);
        boolean stationExists=false;for(String key:r.getCompound("entities").getAllKeys()) {
            var e=l.getEntity(r.getCompound("entities").getUUID(key));if(e instanceof OceanEventVesselEntity s && s.node()==required) stationExists=true;
        }
        if(scene.node()!=(stationExists?required:0)) {p.displayClientMessage(Component.translatable("sea.ui.other_station",required),true);open(p,scene);return;}
        if(step.operation()==OceanEventDefinition.Operation.DECODE && choice!=Math.floorMod(r.getInt("seed")+index*7,3)) {
            p.displayClientMessage(Component.translatable("sea.ui.wrong_code"),true);open(p,scene);return;
        }
        if(step.operation()==OceanEventDefinition.Operation.CHOOSE) r.putInt("choice",Math.max(0,Math.min(1,choice)));
        if(step.operation()==OceanEventDefinition.Operation.NEGOTIATE && choice==1 && d.pirate()) {
            if(!consume(p,item("sixty_seconds:sixty_seconds_canned_food"),1)) {p.displayClientMessage(Component.translatable("sea.ui.need_food"),true);return;}
            r.putBoolean("peace",true);r.putInt("step",d.steps().size());open(p,scene);return;
        }
        if(step.operation()==OceanEventDefinition.Operation.COMBAT) {r.putBoolean("combat",true);r.putLong("nextWave",now+200);open(p,scene);return;}
        if(!step.item().isEmpty() && !consume(p,item(step.item()),step.count())) {p.displayClientMessage(Component.translatable("sea.ui.missing"),true);open(p,scene);return;}
        r.putLong("jobEnd",now+Math.max(1,step.seconds())*20L);r.putUUID("worker",p.getUUID());r.putUUID("jobScene",scene.getUUID());
        // 费用已经托管，取消返还到主场景的待领清单，不允许断线复制。
        r.putString("escrowItem",step.item());r.putInt("escrowCount",step.count());
        open(p,scene);
    }
    private static void advanceJob(ServerLevel l,UUID id,CompoundTag r,long now) {
        if(!r.contains("jobEnd") || now<r.getLong("jobEnd")) return;
        var player=l.getPlayerByUUID(r.getUUID("worker"));var entity=r.hasUUID("jobScene")?l.getEntity(r.getUUID("jobScene")):null;
        if(!(player instanceof ServerPlayer p) || entity==null || p.distanceToSqr(entity)>144 || !eligible(p)) {
            cancelEscrow(table(l,"refunds"),r);return;
        }
        var d=OceanEventDefinition.get(r.getInt("type"));var op=d.steps().get(r.getInt("step")).operation();
        if(op==OceanEventDefinition.Operation.SHUTDOWN) r.putBoolean("weatherStopped",true);
        if(op==OceanEventDefinition.Operation.RESCUE) {
            var stats=SixtySecondsStatsComponent.KEY.get(p);stats.sanity=Math.min(100,stats.sanity+2);stats.sync();
        }
        r.putInt("step",r.getInt("step")+1);r.remove("jobEnd");r.remove("escrowItem");r.remove("escrowCount");r.remove("worker");r.remove("jobScene");
        if(entity instanceof OceanEventVesselEntity scene) open(p,scene);
    }
    private static void combat(ServerLevel l,UUID id,CompoundTag r,long now) {
        if(r.getInt("arrivals")>0) {arrivals(l,id,r);return;}
        var d=OceanEventDefinition.get(r.getInt("type"));int alive=0;var entities=r.getCompound("entities");
        for(String key:entities.getAllKeys()) if(key.startsWith("enemy/")) {
            var e=l.getEntity(entities.getUUID(key));if(e instanceof net.minecraft.world.entity.LivingEntity living && living.isAlive()) alive++;
            else if(e==null) alive++; // 未加载不当作被击败，防止跨区块反复补刷。
        }
        if(alive>0) return;
        if(r.getInt("wave")>=r.getInt("waves") || r.getInt("spawned")>=r.getInt("maxTotal") || now+600>r.getLong("expires")) {
            r.putBoolean("combat",false);r.putInt("step",r.getInt("step")+1);return;
        }
        if(SixtySecondsDayCycle.isSleepWindow(EncounterState.data(l),EncounterState.source(l).getGameTime())) {r.putInt("waves",r.getInt("wave"));return;}
        if(now<r.getLong("nextWave")) return;
        if(!r.getBoolean("waveWarned")) {
            r.putBoolean("waveWarned",true);r.putLong("nextWave",now+160);
            for(var p:l.players()) if(participating(r,p)) p.displayClientMessage(Component.translatable(
                    d.id()==58 || d.id()==59?"sea.ui.infected_warning":"sea.ui.wave_warning",r.getInt("wave")+1),false);
            return;
        }
        if(!AiWorkBudget.take(l,TickWorkBudget.Work.SUMMON)) return;
        int count=Math.min(2+r.getInt("wave"),Math.min(r.getInt("maxAlive"),r.getInt("maxTotal")-r.getInt("spawned")));
        var center=BlockPos.of(r.getLong("center"));var position=center.offset(18+r.getInt("wave")*3,0,18);
        if(!safeWater(l,position,3)) {r.putLong("nextWave",now+200);int failures=r.getInt("failures")+1;r.putInt("failures",failures);if(failures>=3) r.putInt("waves",r.getInt("wave"));return;}
        // 清理上一批空艇；不会为了清理去加载区块。
        for(String key:List.copyOf(entities.getAllKeys())) if(key.startsWith("scene1")) {
            var old=l.getEntity(entities.getUUID(key));
            if(old instanceof OceanEventVesselEntity s && s.node()>=10 && s.getPassengers().isEmpty()) {s.discard();entities.remove(key);}
        }
        boolean infected=d.id()==58 || d.id()==59;
        if(!infected) {
            var vessel=spawnScene(l,id,r,d.id()==46?OceanSceneKind.FLAGSHIP:OceanSceneKind.RAIDER,position,10+r.getInt("wave"),true);
            if(vessel==null) {r.putLong("nextWave",now+200);return;}
            r.putUUID("arrivalVessel",vessel.getUUID());
        }
        r.putLong("arrivalAt",position.asLong());r.putInt("arrivals",Math.min(count,3));r.putInt("arrivalIndex",0);
        r.putInt("wave",r.getInt("wave")+1);r.putBoolean("waveWarned",false);
        r.putLong("nextWave",now+900+l.getRandom().nextInt(600));
    }
    private static void arrivals(ServerLevel l,UUID id,CompoundTag r) {
        var position=BlockPos.of(r.getLong("arrivalAt"));
        if(!l.hasChunkAt(position)) return;
        boolean infected=r.getInt("type")==58 || r.getInt("type")==59;
        if(!infected && (!r.hasUUID("arrivalVessel") || !(l.getEntity(r.getUUID("arrivalVessel")) instanceof OceanEventVesselEntity))) return;
        if(!AiWorkBudget.take(l,TickWorkBudget.Work.SUMMON)) return;
        Entity enemy;
        if(infected) {
            var mob=ModEntities.SIXTY_SECONDS_MONSTER.create(l);
            if(mob==null) {r.putInt("arrivals",0);return;}
            mob.moveTo(position.getX()+.5,position.getY()+1,position.getZ()+.5,0,0);
            mob.finalizeSpawn(l,l.getCurrentDifficultyAt(position),MobSpawnType.EVENT,null);
            mob.applyVariant(SixtySecondsMonsterEntity.Variant.SHAMBLER,1,1);mob.setBattleMob(true);
            EncounterState.mark(l,mob);
            if(!l.addFreshEntity(mob)) {r.putInt("arrivals",0);return;}
            enemy=mob;
        } else {
            var vessel=(OceanEventVesselEntity)l.getEntity(r.getUUID("arrivalVessel"));
            var npc=SixtySecondsNpcSpawner.spawnAt(l,vessel.blockPosition().above(),SixtySecondsNpcEntity.Variant.PIRATE,0,"default",8,-1);
            if(npc==null) {r.putInt("arrivals",0);return;}
            npc.setPirateRole(PirateRole.choose(r.getInt("day"),r.getInt("wave")-1,r.getInt("arrivalIndex"),l.getRandom()),r.getInt("day"));
            npc.setBattleMob(true);
            if(!npc.startRiding(vessel,true)) {npc.discard();r.putInt("arrivals",0);return;}
            enemy=npc;
        }
        enemy.getPersistentData().putUUID(EVENT,id);enemy.getPersistentData().putLong("60sSeaHome",r.getLong("center"));
        r.getCompound("entities").putUUID("enemy/"+enemy.getUUID(),enemy.getUUID());
        r.putInt("spawned",r.getInt("spawned")+1);r.putInt("arrivalIndex",r.getInt("arrivalIndex")+1);r.putInt("arrivals",r.getInt("arrivals")-1);
    }
    public static boolean threatNear(ServerLevel l,BlockPos at) {
        for(var r:active(l)) {
            var def=OceanEventDefinition.get(r.getInt("type"));
            if((def.danger()>=2 || def.harmfulWeather() || r.getBoolean("combat"))
                    && BlockPos.of(r.getLong("center")).closerToCenterThan(Vec3.atCenterOf(at),160)) return true;
        }
        return false;
    }
    private static Item item(String id) {return BuiltInRegistries.ITEM.get(ResourceLocation.tryParse(id)==null?ResourceLocation.withDefaultNamespace("air"):ResourceLocation.parse(id));}
    private static boolean consume(ServerPlayer p,Item item,int count) {
        if(count<=0) return true;int available=0;
        for(int i=0;i<p.getInventory().getContainerSize();i++) if(p.getInventory().getItem(i).is(item)) available+=p.getInventory().getItem(i).getCount();
        if(available<count) return false;
        for(int i=0;i<p.getInventory().getContainerSize() && count>0;i++) {var stack=p.getInventory().getItem(i);if(stack.is(item)) {int n=Math.min(count,stack.getCount());stack.shrink(n);count-=n;}}
        return true;
    }
    private static void give(ServerPlayer p,ItemStack stack) {if(!p.getInventory().add(stack)) p.drop(stack,false);}
    /** 先转移到持久退款清单，再清除任务托管；离线、放弃、超时共用同一条路径。 */
    static void cancelEscrow(CompoundTag refunds,CompoundTag r) {
        int count=r.getInt("escrowCount");String item=r.getString("escrowItem");
        if(count>0 && !item.isEmpty() && r.hasUUID("worker")) {
            String key=r.getUUID("worker").toString();var pending=refunds.getCompound(key);
            pending.putInt(item,pending.getInt(item)+count);refunds.put(key,pending);
        }
        r.remove("jobEnd");r.remove("escrowItem");r.remove("escrowCount");r.remove("worker");r.remove("jobScene");
    }
    private static void deliverRefunds(ServerLevel l) {
        var refunds=table(l,"refunds");
        for(var p:l.players()) {
            String key=p.getUUID().toString();if(!refunds.contains(key)) continue;
            var pending=refunds.getCompound(key);refunds.remove(key);
            for(String name:pending.getAllKeys()) if(pending.getInt(name)>0 && item(name)!=Items.AIR)
                give(p,new ItemStack(item(name),pending.getInt(name)));
        }
    }
    private static void claim(ServerLevel l,ServerPlayer p,UUID id,CompoundTag r,OceanEventDefinition def) {
        if(r.getBoolean("claimed")) return;r.putBoolean("claimed",true);r.putBoolean("weatherStopped",true);
        var reward=switch(def.reward()) {
            case "medical" -> ModItems.SIXTY_SECONDS_BANDAGE;
            case "electronics" -> item("sixty_seconds:sixty_seconds_electronic_parts");
            case "food" -> ModItems.SIXTY_SECONDS_CANNED_FOOD;
            default -> ModItems.SIXTY_SECONDS_SCRAP;
        };
        if(reward==Items.AIR || reward==null) reward=ModItems.SIXTY_SECONDS_SCRAP;
        give(p,new ItemStack(reward,2+def.danger()+r.getInt("choice")));
        give(p,new ItemStack(ModItems.SIXTY_SECONDS_WATER_SMALL,1));
        p.displayClientMessage(Component.translatable("sea.ui.claimed"),false);r.putLong("expires",Math.min(r.getLong("expires"),clock(l)+400));
    }
    private static void finish(ServerLevel l,UUID id,CompoundTag r) {
        cancelEscrow(table(l,"refunds"),r);
        r.putBoolean("ended",true);r.putBoolean("weatherStopped",true);
        for(String key:r.getCompound("teams").getAllKeys()) team(l,key).putLong("end",clock(l));
        for(String key:List.copyOf(r.getCompound("entities").getAllKeys())) {
            var e=l.getEntity(r.getCompound("entities").getUUID(key));if(e!=null) e.discard();
        }
        table(l,"active").remove(id.toString());
    }
    public static void reset(ServerLevel l) {
        for(String key:List.copyOf(table(l,"active").getAllKeys())) {
            var r=table(l,"active").getCompound(key);if(r.getString("dimension").equals(l.dimension().location().toString())) finish(l,UUID.fromString(key),r);
        }
    }
    public static Collection<CompoundTag> active(ServerLevel l) {
        var list=new ArrayList<CompoundTag>();var active=table(l,"active");
        for(String key:active.getAllKeys()) {var r=active.getCompound(key);if(r.getString("dimension").equals(l.dimension().location().toString())) list.add(r);}
        return list;
    }
}
