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
    static CompoundTag table(ServerLevel level,String key) {
        var book=root(level);if(!book.contains(key)) book.put(key,new CompoundTag());return book.getCompound(key);
    }
    public static long clock(ServerLevel level) {
        var data=EncounterState.data(level);
        long base=data.encounters.contains("oceanClockBase")?data.encounters.getLong("oceanClockBase"):Math.max(0,data.dayNumber-1L)*OceanEventRules.DAY_TICKS;
        return base+SixtySecondsDayCycle.elapsed(data,EncounterState.source(level).getGameTime());
    }
    public static String teamKey(ServerPlayer p) {
        int team=SixtySecondsStatsComponent.KEY.get(p).teamId;return team>=0?"t"+team:"p"+p.getUUID();
    }
    public static CompoundTag ledger(ServerLevel l,String key) {
        var teams=table(l,"teams");if(!teams.contains(key)) teams.put(key,new CompoundTag());return teams.getCompound(key);
    }
    public static CompoundTag ledger(ServerLevel l,ServerPlayer p) { return ledger(l,teamKey(p)); }
    public static boolean reserveGlobalWeather(ServerLevel l) {
        int day=EncounterState.data(l).dayNumber;
        if(EncounterState.book(l).getInt("globalHarmfulDay")==day) return false;
        for(var level:l.getServer().getAllLevels()) for(var r:active(level))
            if(OceanEventDefinition.get(r.getInt("type")).harmfulWeather() && !r.getBoolean("weatherStopped")) return false;
        var keys=new HashSet<String>();
        for(var p:l.getServer().getPlayerList().getPlayers()) if(EncounterState.source(p.serverLevel())==EncounterState.source(l)) keys.add(teamKey(p));
        if(keys.stream().anyMatch(k->ledger(l,k).getInt("weatherDay")==day)) return false;
        for(String key:keys) ledger(l,key).putInt("weatherDay",day);
        EncounterState.book(l).putInt("globalHarmfulDay",day);
        return true;
    }
    public static OceanEventPolicy.Context context(ServerLevel l,ServerPlayer p) {
        int count=(int)l.players().stream().filter(q->eligible(q) && teamKey(q).equals(teamKey(p)) && q.distanceToSqr(p)<128*128).count();
        int gear=p.getArmorValue();
        for(int i=0;i<p.getInventory().getContainerSize();i++) if(p.getInventory().getItem(i).getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem) gear+=2;
        int depth=0,air=0;var at=p.blockPosition();
        while(air<12 && l.hasChunkAt(at.below(air)) && !l.getFluidState(at.below(air)).is(FluidTags.WATER)) air++;
        if(air<12) while(depth<64 && l.hasChunkAt(at.below(air+depth)) && l.getFluidState(at.below(air+depth)).is(FluidTags.WATER)) depth++;
        boolean major=active(l).stream().anyMatch(r->OceanEventDefinition.get(r.getInt("type")).danger()>=2)
                || OceanPopulation.hasMajorThreat(l,p.blockPosition()) || OceanEventWeather.globalHazard(l);
        var t=ledger(l,p);
        int theme=-1;
        if(l.dimension()==SixtySeconds.OCEAN_DIMENSION) {
            var nearby=net.exmo.sixty_seconds.island.SixtySecondsIslands.islandList(l).stream()
                    .filter(island->island.type!=null && island.distSqr(p.getX(),p.getZ())<768*768)
                    .min(Comparator.comparingDouble(island->island.distSqr(p.getX(),p.getZ())));
            if(nearby.isPresent()) theme=switch(nearby.get().type) {
                case SALT_DOCK,RUINS->0;case QUARANTINE,QUARANTINE_SHIP->1;case FORSAKEN->2;
                case WIND_FARM,OIL,DIAMOND->3;case MILITARY->4;case ABYSS,SCULK->5;
                case TROPICAL,JUNGLE,CORAL,MARSH,RECLAIMED_FARM->6;case PLATEAU,MESA,BARREN->7;
                case VOLCANIC,FROST,ASHEN,INFERNO->8;default->9;
            };
        }
        return new OceanEventPolicy.Context(EncounterState.data(l).dayNumber,EncounterState.rules(l).pve(),
                t.getInt("weatherDay")!=EncounterState.data(l).dayNumber
                        && EncounterState.book(l).getInt("globalHarmfulDay")!=EncounterState.data(l).dayNumber && !OceanEventWeather.globalHazard(l),major,
                EncounterState.source(l).dimension()==SixtySeconds.OCEAN_DIMENSION,count,gear,depth,theme,EncounterState.rules(l).days());
    }
    public static CompoundTag record(ServerLevel level,UUID id) {return table(level,"active").getCompound(id.toString());}
    public static boolean valid(ServerLevel level,UUID id) {
        if(!SixtySeconds.isOcean(level) || id==null || !EncounterState.playing(level)) return false;
        var r=record(level,id);return !r.isEmpty() && r.getString("dimension").equals(level.dimension().location().toString())
                && (OceanEventDefinition.get(r.getInt("type")).danger()==0 || EncounterState.rules(level).pve())
                && (!r.getBoolean("combat") || EncounterState.rules(level).pve())
                && (!r.hasUUID("round") || r.getUUID("round").equals(EncounterState.book(level).getUUID(EncounterState.ROUND)))
                && clock(level)<=r.getLong("expires") && !r.getBoolean("ended");
    }
    public static boolean managedAlive(ServerLevel level,Entity e) {
        var tag=e.getPersistentData();return !tag.hasUUID(EVENT) || valid(level,tag.getUUID(EVENT));
    }
    public static void removed(ServerLevel l,Entity entity) {
        var tag=entity.getPersistentData();if(!tag.hasUUID(EVENT)) return;
        var r=record(l,tag.getUUID(EVENT));if(!r.isEmpty()) {OceanEventObjectives.contractKilled(l,entity,r);r.getCompound("entities").remove("enemy/"+entity.getUUID());}
    }
    public static boolean openNpc(ServerPlayer p,SixtySecondsNpcEntity npc) {
        if(RoundTimeStop.paused(p.serverLevel())) return npc.getPersistentData().hasUUID(EVENT);
        if(OceanEventObjectives.deliverLetter(p,npc)) return true;
        if(!npc.getPersistentData().hasUUID(EVENT)) return false;
        var r=record(p.serverLevel(),npc.getPersistentData().getUUID(EVENT));
        if(r.hasUUID("primary") && p.serverLevel().getEntity(r.getUUID("primary")) instanceof OceanEventVesselEntity scene) open(p,scene);
        return true;
    }
    static boolean eligible(ServerPlayer p) {
        ServerLevel l=p.serverLevel();return SixtySecondsMonsterEntity.isValidPrey(p)
                && l.dimension()==SixtySeconds.OCEAN_DIMENSION
                && !IslandEncounters.protectedWater(l,p.blockPosition()) && !SixtySecondsAreaLevels.isSafeZone(l,p.blockPosition());
    }
    static boolean participating(CompoundTag r,ServerPlayer p) {return r.getCompound("teams").contains(teamKey(p));}
    static boolean joinTeam(CompoundTag r,CompoundTag ledger,String team,int day,long now,boolean manual) {
        if(r.getCompound("teams").contains(team)) return true;
        var def=OceanEventDefinition.get(r.getInt("type"));
        if(r.contains("ready") || r.getInt("step")>=def.steps().size() || r.getBoolean("claimed")
                || r.getAllKeys().stream().anyMatch(k->k.startsWith("claimedTeam/"))
                || !manual && (!OceanEventRules.quota(ledger,day) || !OceanEventRules.cooldown(ledger,now)
                || def.harmfulWeather() && ledger.getInt("weatherDay")==day)) return false;
        r.getCompound("teams").putBoolean(team,true);
        if(!manual) OceanEventPolicy.consume(ledger,day,def,now);
        if(def.harmfulWeather()) ledger.putInt("weatherDay",day);
        return true;
    }
    private static void updateCrewCaps(ServerLevel l,CompoundTag r) {
        var center=Vec3.atCenterOf(BlockPos.of(r.getLong("center")));
        int count=(int)l.players().stream().filter(p->eligible(p) && participating(r,p) && p.distanceToSqr(center)<192*192).count();
        int day=r.getInt("day");
        int cap=OceanEventPolicy.crewCap(day,count);
        r.putInt("maxAlive",cap);
        r.putInt("maxTotal",Math.max(r.getInt("spawned"),Math.min(OceanEventRules.totalCap(day),cap*r.getInt("waves"))));
    }
    static boolean reserveTeamClaim(CompoundTag record,String team) {
        if(record.getBoolean("claimed") || !record.getCompound("teams").contains(team)
                || record.getBoolean("claimedTeam/"+team) || !earned(record,team)) return false;
        record.putBoolean("claimedTeam/"+team,true);
        return true;
    }
    static boolean earned(CompoundTag r,String team) {return r.getInt("contributionVersion")==0 || r.getCompound("contributions").getInt(team)>0;}
    static boolean contribute(CompoundTag r,String team,String task,int points) {
        if(!r.getCompound("teams").contains(team) || r.getBoolean("contributed/"+team+"/"+task)) return false;
        r.putBoolean("contributed/"+team+"/"+task,true);
        var counts=r.getCompound("contributions");counts.putInt(team,Math.min(100,counts.getInt(team)+Math.clamp(points,1,10)));r.put("contributions",counts);return true;
    }
    public static void combatContribution(ServerLevel l,Entity target,ServerPlayer p) {
        if(!target.getPersistentData().hasUUID(EVENT)) return;
        var r=record(l,target.getPersistentData().getUUID(EVENT));
        if(r.getInt("type")==47 && r.getBoolean("rivalryAccepted") && target instanceof SixtySecondsNpcEntity npc
                && npc.getPersistentData().getInt("60sFaction")==r.getInt("alliedFaction")) return;
        if(r.getBoolean("combat") && (r.getCompound("entities").hasUUID("enemy/"+target.getUUID()) || target instanceof OceanEventVesselEntity vessel && vessel.raider()))
            contribute(r,teamKey(p),"combat/"+target.getUUID(),3);
    }
    static boolean queueShare(CompoundTag pending,CompoundTag r,String id,String team) {
        if(r.getInt("type")==60 && !r.getBoolean("partial") && !r.getBoolean("peace") && !r.getBoolean("contractDelivered")) return false;
        if(!reserveTeamClaim(r,team)) return false;
        var queue=pending.getCompound(team);
        if(!queue.contains(id)) {var snapshot=r.copy();snapshot.remove("entities");queue.put(id,snapshot);pending.put(team,queue);}
        return true;
    }
    private static void deliverPending(ServerLevel l) {
        var pending=table(l,"pendingRewards");
        var delivered=new HashSet<String>();
        for(var p:l.players()) {
            String team=teamKey(p);var queue=pending.getCompound(team);
            if(p.isSpectator() || !delivered.add(team)) continue;
            for(String id:List.copyOf(queue.getAllKeys())) {
                var snapshot=queue.getCompound(id);
                if(!snapshot.getString("dimension").equals(l.dimension().location().toString())) continue;
                queue.remove(id);OceanEventGameplay.reward(l,p,snapshot,OceanEventDefinition.get(snapshot.getInt("type")));
                p.displayClientMessage(Component.translatable("sea.branch.pending_reward"),false);
                break;
            }
            if(queue.isEmpty()) pending.remove(team);
        }
    }
    public static void tick(ServerLevel level) {
        if(!SixtySeconds.isOcean(level) || level.getGameTime()%20!=0 || !EncounterState.playing(level)) return;
        deliverRefunds(level);
        deliverPending(level);
        long now=clock(level);var active=table(level,"active");
        for(String key:List.copyOf(active.getAllKeys())) {
            var r=active.getCompound(key);
            if(!r.getString("dimension").equals(level.dimension().location().toString())) continue;
            UUID id=UUID.fromString(key);
            if(!valid(level,id)) {finish(level,id,r);continue;}
            var center=Vec3.atCenterOf(BlockPos.of(r.getLong("center")));
            var people=level.players().stream().filter(p->eligible(p) && participating(r,p) && p.distanceToSqr(center)<192*192).toList();
            if(people.isEmpty()) {
                if(!r.contains("absent")) r.putLong("absent",now);
                if(now-r.getLong("absent")>400) {finish(level,id,r);continue;}
            } else r.remove("absent");
            long stageStart=System.nanoTime();
            OceanEventGameplay.tick(level,id,r,people,now);
            OceanCooperativeWork.tick(level,id,r,now);
            advanceJob(level,id,r,now);
            r.putLong("stageNanos",System.nanoTime()-stageStart);
            if(r.getBoolean("combat")) {updateCrewCaps(level,r);combat(level,id,r,now);}
            OceanEventWeather.tick(level,id,r,people,now);
            if(r.getInt("step")>=OceanEventDefinition.get(r.getInt("type")).steps().size() && !r.contains("ready")) {
                OceanVoyageProgress.outcome(level,r,true);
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
            var t=ledger(level,teamKey(p));OceanEventRules.plan(t,day,OceanEventRules.dailyRandom(EncounterState.book(level).getUUID(EncounterState.ROUND),teamKey(p),day,false));
            if(t.getInt("day")!=day) {t.putInt("day",day);t.putInt("used",0);}
            if(!OceanEventRules.scheduled(t,elapsed) || !OceanEventRules.quota(t,day) || !OceanEventRules.cooldown(t,now)
                    || now<t.getLong("retry") || occupied(level,p,128)) continue;
            var recent=new HashSet<Integer>();for(int n=1;n<=100;n++) if(OceanEventRules.recent(t,day,n)) recent.add(n);
            boolean weather=t.getInt("weatherDay")!=day && !OceanEventWeather.globalHazard(level);
            var def=OceanEventPolicy.choose(context(level,p),t,new Random(level.getRandom().nextLong()));
            t.putLong("retry",now+600);
            if(def!=null && start(level,p,def,false)!=null) break;
        }
    }
    private static boolean occupied(ServerLevel l,ServerPlayer p,double radius) {
        for(String key:table(l,"active").getAllKeys()) {
            var r=table(l,"active").getCompound(key);
            Vec3 center=Vec3.atCenterOf(BlockPos.of(r.getLong("center")));
            if(participating(r,p) || r.getString("dimension").equals(l.dimension().location().toString()) && p.distanceToSqr(center)<radius*radius) return true;
        }
        return false;
    }
    public static UUID start(ServerLevel level,ServerPlayer player,OceanEventDefinition def,boolean manual) {
        if(!SixtySeconds.isOcean(level) || !EncounterState.playing(level)) return null;
        int today=EncounterState.data(level).dayNumber;
        var policy=context(level,player);
        if(!manual && !OceanEventPolicy.rejection(def,policy,ledger(level,player)).isEmpty()) return null;
        if(manual && (policy.major() && (def.danger()>=2 || def.harmfulWeather()) || !policy.pve() && (def.danger()>0 || def.steps().stream().anyMatch(s->s.operation()==OceanEventDefinition.Operation.COMBAT)))) return null;
        if(OceanEventPolicy.effectiveMinDay(def.minDay(),policy.totalDays())>today || today<=3 && def.danger()>0 || occupied(level,player,128) || active(level).size()>=3) return null;
        var spot=findSpot(level,player.blockPosition());if(spot==null || !AiWorkBudget.take(level,TickWorkBudget.Work.SUMMON)) return null;
        var id=UUID.randomUUID();var r=new CompoundTag();long now=clock(level);int day=EncounterState.data(level).dayNumber;
        r.putInt("contributionVersion",1);r.put("contributions",new CompoundTag());
        r.putUUID("round",EncounterState.book(level).getUUID(EncounterState.ROUND));r.putInt("type",def.id());r.putInt("day",day);r.putLong("start",now);r.putLong("expires",now+4800);
        r.putLong("center",spot.asLong());r.putString("dimension",level.dimension().location().toString());r.putInt("seed",level.getRandom().nextInt(1000000));
        r.putInt("waves",Math.min(OceanEventRules.waves(day),def.id()==41?1:def.id()==46?4:2));
        r.putInt("maxAlive",OceanEventPolicy.crewCap(policy));r.putInt("maxTotal",Math.min(OceanEventRules.totalCap(day),r.getInt("maxAlive")*r.getInt("waves")));
        r.put("teams",new CompoundTag());r.put("entities",new CompoundTag());
        table(level,"active").put(id.toString(),r);
        // 先生成场景，再消耗额度；失败只退避。
        var scene=spawnScene(level,id,r,def.id()==79?OceanSceneKind.ARROW:OceanSceneKind.from(def.scene()),Set.of(18,34).contains(def.id())?spot.below(3):spot,0,false);
        if(scene==null) {table(level,"active").remove(id.toString());return null;}
        r.putUUID("primary",scene.getUUID());
        r.putInt("sceneCursor",1);
        // The triggering team owns its daily encounter; nearby teams receive a sighting only.
        if(!joinTeam(r,ledger(level,player),teamKey(player),day,now,manual)) {finish(level,id,r);return null;}
        for(var p:level.players()) if(eligible(p) && (p==player || p.distanceToSqr(player)<128*128)) {
            p.displayClientMessage(Component.translatable("sea.ui.sighted",Component.translatable("sea.event."+def.key()+".name"),spot.getX(),spot.getZ()),false);
        }
        OceanEventGameplay.initialize(level,r,def);
        OceanCooperativeWork.initialize(r);
        if(def.id()==29) r.putInt("identity",ledger(level,player).getInt("rescuedIdentity"));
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
        if(raider && r.getInt("combatVessels")>=6) return null;
        if(raider) {
            int count=0;for(String key:r.getCompound("entities").getAllKeys()) {
                var present=l.getEntity(r.getCompound("entities").getUUID(key));
                if(present instanceof OceanEventVesselEntity vessel && (vessel.node()>=10 || vessel.raider())) count++;
            }
            if(count>=3) return null;
        }
        var e=ModEntities.OCEAN_EVENT_VESSEL.get().create(l);if(e==null) return null;
        e.configure(id,node,kind,pos.getY()+.5);e.setPos(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5);e.setYRot(l.getRandom().nextFloat()*360);e.setRaider(raider);
        if(!l.hasChunksAt(BlockPos.containing(e.getBoundingBox().minX,e.getBoundingBox().minY,e.getBoundingBox().minZ),BlockPos.containing(e.getBoundingBox().maxX,e.getBoundingBox().maxY,e.getBoundingBox().maxZ))
                || !l.getWorldBorder().isWithinBounds(e.getBoundingBox()) || IslandEncounters.protectedWater(l,pos) || SixtySecondsAreaLevels.isSafeZone(l,pos)
                || !l.noCollision(e) || !l.addFreshEntity(e)) return null;
        r.getCompound("entities").putUUID("scene"+node+"/"+e.getUUID(),e.getUUID());r.putInt("vesselsSpawned",r.getInt("vesselsSpawned")+1);
        if(raider) r.putInt("combatVessels",r.getInt("combatVessels")+1);return e;
    }
    static void ensureNodes(ServerLevel l,UUID id,CompoundTag r) {
        int n=r.getInt("sceneCursor");if(n<1 || n>2 || !AiWorkBudget.take(l,TickWorkBudget.Work.SUMMON)) return;
        var pos=OceanEventGameplay.node(r,n);int type=r.getInt("type");
        var kind=type==23?OceanSceneKind.MERCHANT:type==48?OceanSceneKind.MINE:OceanSceneKind.BEACON;
        if(type==79) kind=OceanSceneKind.ARROW;
        if(type==15 && n==1) kind=OceanSceneKind.FLOTSAM;
        if(type==33 && n==1) kind=OceanSceneKind.WORKBOAT;
        if(type==2 && n==2) {pos=pos.below(5);kind=OceanSceneKind.WRECK;}
        var scene=l.hasChunkAt(pos) && l.getFluidState(pos).is(FluidTags.WATER) ? spawnScene(l,id,r,kind,pos,n,false):null;
        boolean spawned=scene!=null;
        if(spawned && type==33 && n==1 && !r.getBoolean("mooringReleased"))
            scene.getPersistentData().putLong("60sAnchorAt",pos.asLong());
        int attempts=r.getInt("nodeTries")+1;
        if(spawned || attempts>=5) {r.putInt("sceneCursor",n+1);r.putInt("nodeTries",0);if(!spawned) r.putBoolean("partial",true);}
        else r.putInt("nodeTries",attempts);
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
            npc.startRiding(vessel,true);npc.setAppearance(r.getInt("identity"));
        }
        r.getCompound("entities").putUUID("npc/"+npc.getUUID(),npc.getUUID());
    }
    public static void open(ServerPlayer p,OceanEventVesselEntity scene) {
        var l=p.serverLevel();if(!eligible(p) || p.distanceToSqr(scene)>144 || !valid(l,scene.eventId())) return;
        var r=record(l,scene.eventId());boolean preview=!participating(r,p);
        var d=OceanEventDefinition.get(r.getInt("type"));int index=r.getInt("step");
        if(index>=d.steps().size() && !participating(r,p)) return;
        var step=d.steps().get(Math.min(index,d.steps().size()-1));
        int code=Math.floorMod(r.getInt("seed")+index*7,3)+1;
        boolean cooperative=OceanCooperativeWork.active(r);
        int station=station(r,index);
        var detail=Component.translatable("sea.ui.route_note",station,BlockPos.of(r.getLong("center")).getX(),BlockPos.of(r.getLong("center")).getZ());
        if(step.operation()==OceanEventDefinition.Operation.DECODE && !OceanEventObjectives.CUSTOM_CODES.contains(d.id()) && d.id()!=20) detail.append("\n").append(Component.translatable("sea.ui.code_note",code));
        if(!cooperative && !step.item().isEmpty() && step.operation()!=OceanEventDefinition.Operation.TRADE && !(d.id()==22 && step.operation()==OceanEventDefinition.Operation.REPAIR) && d.id()!=65) detail.append("\n").append(Component.translatable("sea.ui.cost",step.count(),item(OceanEventServices.cost(r,d,step)).getDescription()));
        if(cooperative) detail=Component.empty().append(OceanCooperativeWork.detail(r));
        if(!r.getString("weather").isEmpty()) detail.append("\n").append(OceanEventWeather.advice(r.getString("weather")));
        detail.append("\n").append(OceanEventGameplay.detail(l,p,r,d));
        detail.append("\n").append(Component.translatable("sea.voyage.experience_hint"));
        if(preview) detail.append("\n").append(Component.translatable("sea.ui.join_hint"));
        int progress=r.contains("jobEnd")?(int)Math.max(0,(r.getLong("jobEnd")-clock(l)+19)/20):0;
        if(cooperative) {
            var task=OceanCooperativeWork.task(r,scene.node());
            if(task!=null && OceanCooperativeWork.job(r,task).hasUUID("worker")) progress=Math.max(1,(OceanCooperativeWork.duration(r,task)-OceanCooperativeWork.job(r,task).getInt("workTicks")+19)/20);
        }
        int operation=cooperative?OceanCooperativeWork.operation(r,scene.node(),p.getUUID()):step.operation().ordinal();
        ServerPlayNetworking.send(p,new OceanEventPackets.Open(scene.getId(),d.id(),index,cooperative?"sea.coop.objective":step.text(),detail,preview?-1:operation,index,d.steps().size(),progress,
                r.getInt("wave"),r.getInt("waves"),r.getBoolean("claimed") || r.getBoolean("claimedTeam/"+teamKey(p)),OceanEventWeather.sheltered(l,p,r)));
    }
    private static int station(CompoundTag r,int index) {
        var d=OceanEventDefinition.get(r.getInt("type"));var op=d.steps().get(Math.min(index,d.steps().size()-1)).operation();
        if(d.id()==23 && op==OceanEventDefinition.Operation.TRADE) return Math.floorMod(r.getInt("tradeCount"),3);
        if((d.id()==95 || d.id()==97) && op==OceanEventDefinition.Operation.VALVE) return Math.min(2,r.getInt("controls"));
        if(d.id()==2 && op==OceanEventDefinition.Operation.SALVAGE && index==2) return 2;
        int normal=op==OceanEventDefinition.Operation.TRACE || op==OceanEventDefinition.Operation.NAVIGATE || op==OceanEventDefinition.Operation.ESCORT ? index%2+1:0;
        return OceanEventObjectives.station(r,op,normal);
    }
    public static void action(ServerPlayer p,int entityId,int action,int choice) {
        if(RoundTimeStop.paused(p.serverLevel())) return;
        if(!(p.serverLevel().getEntity(entityId) instanceof OceanEventVesselEntity scene) || p.distanceToSqr(scene)>144
                || !eligible(p) || !valid(p.serverLevel(),scene.eventId())) return;
        var l=p.serverLevel();var r=record(l,scene.eventId());
        long now=clock(l);String throttle="click/"+p.getUUID();if(now<r.getLong(throttle)) return;r.putLong(throttle,now+6);
        if(action==6) {
            if(!participating(r,p) && active(l).stream().anyMatch(other->other!=r && participating(other,p))) return;
            if(!joinTeam(r,ledger(l,p),teamKey(p),EncounterState.data(l).dayNumber,now,false)) {
                p.displayClientMessage(Component.translatable("sea.ui.join_unavailable"),true);return;
            }
            updateCrewCaps(l,r);open(p,scene);return;
        }
        if(!participating(r,p)) return;
        if(action==5 && r.getInt("type")==33) {OceanEventServices.repairMooring(l,p,r,now);open(p,scene);return;}
        if(action==1) {OceanEventWeather.takeShelter(l,p,r,now);open(p,scene);return;}
        if(action==3) {
            OceanCooperativeWork.cancelAll(table(l,"refunds"),r,teamKey(p));
            if(r.getInt("step")>=OceanEventDefinition.get(r.getInt("type")).steps().size()) queueShare(table(l,"pendingRewards"),r,scene.eventId().toString(),teamKey(p));
            OceanVoyageProgress.outcomeForTeam(l,r,r.getInt("step")>=OceanEventDefinition.get(r.getInt("type")).steps().size(),teamKey(p));
            r.getCompound("teams").remove(teamKey(p));ledger(l,teamKey(p)).putLong("end",now);if(r.getCompound("teams").isEmpty()) finish(l,scene.eventId(),r);return;
        }
        var d=OceanEventDefinition.get(r.getInt("type"));int index=r.getInt("step");
        if(action==7 || action==8 || action==9) {
            OceanCooperativeWork.action(l,p,r,scene,action,choice,now);open(p,scene);return;
        }
        if(action==4 && !d.pirate() && !r.contains("jobEnd") && !OceanCooperativeWork.working(r) && !r.getBoolean("combat") && index<d.steps().size()) {
            OceanCooperativeWork.cancelAll(table(l,"refunds"),r,null);
            r.putBoolean("partial",true);r.putInt("step",d.steps().size());open(p,scene);return;
        }
        if(action==2) {if(index>=d.steps().size()) claim(l,p,scene.eventId(),r,d);return;}
        if(action!=0 || index>=d.steps().size() || r.contains("jobEnd") || r.getBoolean("combat") || OceanCooperativeWork.active(r)) {open(p,scene);return;}
        var step=d.steps().get(index);int required=station(r,index);
        boolean stationExists=false;for(String key:r.getCompound("entities").getAllKeys()) {
            var e=l.getEntity(r.getCompound("entities").getUUID(key));if(e instanceof OceanEventVesselEntity s && s.node()==required) stationExists=true;
        }
        if(required>=0 && scene.node()!=(stationExists?required:0)) {p.displayClientMessage(Component.translatable("sea.ui.other_station",required),true);open(p,scene);return;}
        if(step.operation()==OceanEventDefinition.Operation.DECODE && !OceanEventObjectives.CUSTOM_CODES.contains(d.id()) && d.id()!=20 && choice!=Math.floorMod(r.getInt("seed")+index*7,3)) {
            p.displayClientMessage(Component.translatable("sea.ui.wrong_code"),true);open(p,scene);return;
        }
        var operation=OceanEventGameplay.begin(l,p,r,d,step,choice,now);
        if(operation==OceanEventGameplay.Result.REJECT) {open(p,scene);return;}
        if(operation==OceanEventGameplay.Result.HANDLED) {
            if(r.getInt("step")>index || r.getInt("tradeCount")>0) contribute(r,teamKey(p),"step/"+index,1);
            open(p,scene);return;
        }
        if(step.operation()==OceanEventDefinition.Operation.CHOOSE) r.putInt("choice",Math.max(0,Math.min(1,choice)));
        if(step.operation()==OceanEventDefinition.Operation.NEGOTIATE && choice==1 && d.pirate() && d.id()!=49) {
            if(!consume(p,item("sixty_seconds:sixty_seconds_canned_food"),d.id()==43?2:1)) {p.displayClientMessage(Component.translatable("sea.ui.need_food"),true);return;}
            contribute(r,teamKey(p),"negotiation",2);r.putBoolean("peace",true);r.putInt("step",d.steps().size());open(p,scene);return;
        }
        if(step.operation()==OceanEventDefinition.Operation.COMBAT) {r.putBoolean("combat",true);r.putLong("nextWave",now+200);open(p,scene);return;}
        boolean alreadyPaid=d.id()==65 && step.operation()==OceanEventDefinition.Operation.RESCUE && r.getBoolean("baitPaid");
        String cost=OceanEventServices.cost(r,d,step);
        boolean paid=alreadyPaid || cost.isEmpty() || consume(p,item(cost),step.count());
        if(!paid) {
            if(choice!=1) {p.displayClientMessage(Component.translatable("sea.play.alternative"),true);open(p,scene);return;}
            r.putBoolean("partial",true);
        }
        r.putLong("jobEnd",now+Math.max(1,step.seconds())*20L);r.putUUID("worker",p.getUUID());r.putUUID("jobScene",scene.getUUID());
        // 费用已经托管，取消返还到主场景的待领清单，不允许断线复制。
        r.putString("escrowItem",paid && !alreadyPaid?cost:"");r.putInt("escrowCount",paid && !alreadyPaid?step.count():0);
        open(p,scene);
    }
    private static void advanceJob(ServerLevel l,UUID id,CompoundTag r,long now) {
        if(!r.contains("jobEnd")) return;
        var player=l.getPlayerByUUID(r.getUUID("worker"));var entity=r.hasUUID("jobScene")?l.getEntity(r.getUUID("jobScene")):null;
        if(!(player instanceof ServerPlayer p) || entity==null || p.distanceToSqr(entity)>144 || !eligible(p) || !participating(r,p)) {
            cancelEscrow(table(l,"refunds"),r);return;
        }
        var d=OceanEventDefinition.get(r.getInt("type"));var op=d.steps().get(r.getInt("step")).operation();
        if(!OceanEventObjectives.validJob(p,r,op)) {
            cancelEscrow(table(l,"refunds"),r);return;
        }
        if(now<r.getLong("jobEnd")) return;
        if(!OceanEventObjectives.ready(l,p,r,op,now)) return;
        contribute(r,teamKey(p),"step/"+r.getInt("step"),d.id()==27?r.getInt("jobContribution"):1);
        OceanEventGameplay.complete(l,p,r,d,d.steps().get(r.getInt("step")),now);
        if(op==OceanEventDefinition.Operation.SHUTDOWN) r.putBoolean("weatherStopped",true);
        if(op==OceanEventDefinition.Operation.RESCUE) {
            var stats=SixtySecondsStatsComponent.KEY.get(p);stats.sanity=OceanEventGameplay.restoreStat(stats.sanity,stats.sanityMax,2);stats.sync();
        }
        boolean moreControls=(d.id()==95 || d.id()==97) && op==OceanEventDefinition.Operation.VALVE && r.getInt("controls")<3;
        moreControls |= Set.of(18,34).contains(d.id()) && op==OceanEventDefinition.Operation.VALVE && r.getInt("pressure")>0;
        if(!moreControls) r.putInt("step",r.getInt("step")+1);
        r.remove("jobEnd");r.remove("escrowItem");r.remove("escrowCount");r.remove("worker");r.remove("jobScene");
        if(entity instanceof OceanEventVesselEntity scene) open(p,scene);
    }
    private static void combat(ServerLevel l,UUID id,CompoundTag r,long now) {
        if(r.getBoolean("bossRequested")) {OceanEventGameplay.tickBoss(l,id,r);return;}
        if(r.getInt("arrivals")>0) {arrivals(l,id,r);return;}
        var d=OceanEventDefinition.get(r.getInt("type"));int alive=0;var entities=r.getCompound("entities");
        for(String key:List.copyOf(entities.getAllKeys())) if(key.startsWith("enemy/")) {
            var e=l.getEntity(entities.getUUID(key));if(e instanceof net.minecraft.world.entity.LivingEntity living && living.isAlive()) alive++;
            else if(e instanceof LivingEntity) {OceanEventObjectives.contractKilled(l,e,r);entities.remove(key);}
            else if(e==null) alive++; // 未加载不当作被击败，防止跨区块反复补刷。
        }
        if(r.getBoolean("rivalryEnded") || r.getBoolean("escaped")) {
            r.putBoolean("combat",false);r.putInt("step",r.getInt("step")+1);r.putBoolean("peace",true);return;
        }
        if(alive>0 && (!r.getBoolean("captainSignal") || alive>=r.getInt("maxAlive"))) return;
        if(alive>0 && (r.getInt("wave")>=r.getInt("waves") || r.getInt("spawned")>=r.getInt("maxTotal") || now+600>r.getLong("expires"))) return;
        if(r.getInt("wave")>=r.getInt("waves") || r.getInt("spawned")>=r.getInt("maxTotal") || now+600>r.getLong("expires")) {
            if(r.getBoolean("guardCombat")) {r.putBoolean("guardsCleared",true);r.putBoolean("guardCombat",false);}
            if(r.getBoolean("blockadeSuppression")) {r.putBoolean("combat",false);r.putInt("step",d.steps().size());return;}
            r.putBoolean("combat",false);r.putInt("step",r.getInt("step")+1);return;
        }
        if(SixtySecondsDayCycle.isSleepWindow(EncounterState.data(l),EncounterState.source(l).getGameTime())) {r.putInt("waves",r.getInt("wave"));return;}
        if(now<r.getLong("nextWave")) return;
        if(!r.getBoolean("waveWarned")) {
            r.putBoolean("waveWarned",true);r.putLong("nextWave",now+160);
            for(var p:l.players()) if(participating(r,p)) p.displayClientMessage(Component.translatable(
                    d.id()==53?"sea.branch.ambush_warning":d.id()==58 || d.id()==59?"sea.ui.infected_warning":"sea.ui.wave_warning",r.getInt("wave")+1),false);
            return;
        }
        if(!AiWorkBudget.take(l,TickWorkBudget.Work.SUMMON)) return;
        int count=Math.min(2+r.getInt("wave"),Math.min(r.getInt("maxAlive")-alive,r.getInt("maxTotal")-r.getInt("spawned")));
        var center=BlockPos.of(r.getLong("center"));var position=center.offset(18+r.getInt("wave")*3,0,18);
        if(!safeWater(l,position,3)) {r.putLong("nextWave",now+200);int failures=r.getInt("failures")+1;r.putInt("failures",failures);if(failures>=3) r.putInt("waves",r.getInt("wave"));return;}
        // 清理上一批空艇；不会为了清理去加载区块。
        for(String key:List.copyOf(entities.getAllKeys())) if(key.startsWith("scene")) {
            var old=l.getEntity(entities.getUUID(key));
            if(old instanceof OceanEventVesselEntity s && s.node()>=10 && s.getPassengers().isEmpty()) {s.discard();entities.remove(key);}
        }
        boolean infected=d.id()==58 || d.id()==59 || d.id()==53;
        if(!infected) {
            var vessel=d.id()==45 && OceanEventGameplay.primary(l,r) instanceof OceanEventVesselEntity transport ? transport
                    :spawnScene(l,id,r,d.id()==46?OceanSceneKind.FLAGSHIP:OceanSceneKind.RAIDER,position,10+r.getInt("wave"),true);
            if(vessel==null) {r.putLong("nextWave",now+200);return;}
            r.putUUID("arrivalVessel",vessel.getUUID());
            if(d.id()==47) {
                var second=spawnScene(l,id,r,OceanSceneKind.RAIDER,position.offset(-12,0,0),20+r.getInt("wave"),true);
                if(second!=null) r.putUUID("rivalVessel",second.getUUID());
            }
        }
        r.putLong("arrivalAt",position.asLong());r.putInt("arrivals",Math.min(count,3));r.putInt("arrivalIndex",0);
        r.putBoolean("captainSignal",false);
        r.putInt("wave",r.getInt("wave")+1);r.putBoolean("waveWarned",false);
        r.putLong("nextWave",now+900+l.getRandom().nextInt(600));
    }
    private static void arrivals(ServerLevel l,UUID id,CompoundTag r) {
        var position=BlockPos.of(r.getLong("arrivalAt"));
        if(!l.hasChunkAt(position)) return;
        boolean infected=r.getInt("type")==58 || r.getInt("type")==59 || r.getInt("type")==53;
        if(!infected && (!r.hasUUID("arrivalVessel") || !(l.getEntity(r.getUUID("arrivalVessel")) instanceof OceanEventVesselEntity))) return;
        if(!AiWorkBudget.take(l,TickWorkBudget.Work.SUMMON)) return;
        Entity enemy;
        if(r.getInt("type")==53) {
            var mob=EntityType.DROWNED.create(l);if(mob==null) {r.putInt("arrivals",0);return;}
            mob.moveTo(position.getX()+.5,position.getY()-2,position.getZ()+.5,0,0);mob.setPersistenceRequired();
            if(!l.hasChunkAt(mob.blockPosition()) || !l.getFluidState(mob.blockPosition()).is(FluidTags.WATER) || !l.noCollision(mob) || !l.addFreshEntity(mob)) {r.putInt("arrivals",0);r.putBoolean("partial",true);return;}
            EncounterState.mark(l,mob);enemy=mob;
        } else if(infected) {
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
            if(r.getInt("type")==47 && r.getInt("arrivalIndex")%2==1 && r.hasUUID("rivalVessel")
                    && l.getEntity(r.getUUID("rivalVessel")) instanceof OceanEventVesselEntity rival) vessel=rival;
            var npc=SixtySecondsNpcSpawner.spawnAt(l,vessel.blockPosition().above(),SixtySecondsNpcEntity.Variant.PIRATE,0,"default",8,-1);
            if(npc==null) {r.putInt("arrivals",0);return;}
            npc.setPirateRole(PirateRole.choose(r.getInt("day"),r.getInt("wave")-1,r.getInt("arrivalIndex"),l.getRandom()),r.getInt("day"));
            if(r.getInt("arrivalIndex")==0 && r.getInt("type")==46) npc.setPirateRole(PirateRole.CAPTAIN,r.getInt("day"));
            if(r.getInt("arrivalIndex")==0 && (r.getInt("type")==42 || r.getInt("type")==45)) npc.setPirateRole(PirateRole.HELMSMAN,r.getInt("day"));
            if(r.getInt("type")==47) {npc.setPirateRole(PirateRole.HELMSMAN,r.getInt("day"));npc.getPersistentData().putInt("60sFaction",r.getInt("arrivalIndex")%2);}
            if(r.getInt("type")==60) {
                npc.setCustomName(Component.translatable("sea.branch.contract_target",r.getInt("targetIdentity")));npc.setCustomNameVisible(true);r.putUUID("contractTarget",npc.getUUID());
            }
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
        String team=teamKey(p);
        if(earned(r,team) && !OceanEventObjectives.deliverContract(p,r)) return;
        if(!reserveTeamClaim(r,team)) {if(!earned(r,team)) p.displayClientMessage(Component.translatable("sea.branch.no_contribution"),true);return;}
        r.putBoolean("weatherStopped",true);
        // One fixed share per participating team. The claimant receives the team's shared supplies.
        OceanEventGameplay.reward(l,p,r,def);
        p.displayClientMessage(Component.translatable("sea.ui.claimed"),false);
        boolean all=true;
        for(String participant:r.getCompound("teams").getAllKeys()) if(earned(r,participant) && !r.getBoolean("claimedTeam/"+participant)) all=false;
        if(all) r.putLong("expires",Math.min(r.getLong("expires"),Math.max(clock(l)+400,r.getLong("freeRepairUntil"))));
    }
    private static void finish(ServerLevel l,UUID id,CompoundTag r) {
        OceanVoyageProgress.outcome(l,r,r.getInt("step")>=OceanEventDefinition.get(r.getInt("type")).steps().size());
        cancelEscrow(table(l,"refunds"),r);
        OceanCooperativeWork.cancelAll(table(l,"refunds"),r,null);
        if(r.getInt("step")>=OceanEventDefinition.get(r.getInt("type")).steps().size())
            for(String team:r.getCompound("teams").getAllKeys()) queueShare(table(l,"pendingRewards"),r,id.toString(),team);
        r.putBoolean("ended",true);r.putBoolean("weatherStopped",true);
        for(String key:r.getCompound("teams").getAllKeys()) ledger(l,key).putLong("end",clock(l));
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
    public static List<Component> diagnostics(ServerLevel l) {
        var lines=new ArrayList<Component>();long now=clock(l);int day=EncounterState.data(l).dayNumber;
        var visited=new HashSet<String>();
        for(var p:l.players()) if(visited.add(teamKey(p))) {
            var t=ledger(l,p);var context=context(l,p);var rejected=new TreeMap<String,Integer>();
            for(var d:OceanEventDefinition.all()) {
                String reason=OceanEventPolicy.rejection(d,context,t);
                if(!reason.isEmpty()) rejected.merge(reason,1,Integer::sum);
            }
            lines.add(Component.literal(teamKey(p)+": remaining="+(t.getInt("day")==day?Math.max(0,OceanEventRules.dailyCap(day)-t.getInt("used")):OceanEventRules.dailyCap(day))
                    +" cooldown="+(t.contains("end")?Math.max(0,t.getLong("end")+OceanEventRules.GAP-now):0)
                    +" majorDay="+t.getInt("majorDay")+" weatherDay="+t.getInt("weatherDay")+" filtered="+rejected));
        }
        for(var r:active(l)) {
            int loaded=0;
            for(String key:r.getCompound("entities").getAllKeys()) {
                var e=l.getEntity(r.getCompound("entities").getUUID(key));if(e==null) continue;loaded++;
                if(e instanceof SixtySecondsNpcEntity npc && key.startsWith("enemy/")) lines.add(Component.literal("  crew="+npc.getUUID()+" role="+npc.pirateRole().key()
                        +" ammo="+npc.getPersistentData().getInt("60sPirateAmmo")+" clip="+npc.getPersistentData().getInt("60sPirateClip")
                        +" state="+npc.weaponState()+" reloadTicks="+Math.max(0,npc.getPersistentData().getLong("60sReloadAt")-l.getGameTime())));
            }
            lines.add(Component.literal("  E"+r.getInt("type")+" phase="+(r.getBoolean("combat")?"combat":r.contains("jobEnd") || OceanCooperativeWork.working(r)?"working":r.getInt("step")>=OceanEventDefinition.get(r.getInt("type")).steps().size()?"reward":"objective")
                    +" loaded="+loaded+" tracked="+r.getCompound("entities").size()+" ships="+r.getInt("combatVessels")
                    +" waveWait="+Math.max(0,r.getLong("nextWave")-now)+" crewCap="+r.getInt("maxAlive")+" route="+r.getBoolean("routeAvailable")
                    +" stepMs="+String.format(Locale.ROOT,"%.3f",r.getLong("stageNanos")/1e6)+" signalBroken="+r.getBoolean("signalBroken")));
        }
        return lines;
    }
}
