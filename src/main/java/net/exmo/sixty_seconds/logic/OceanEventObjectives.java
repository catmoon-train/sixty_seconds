package net.exmo.sixty_seconds.logic;

import java.util.*;
import net.exmo.sixty_seconds.entity.*;
import net.exmo.sixty_seconds.island.*;
import net.exmo.sixty_seconds.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.*;

/** Physical rescue, contribution shares, chart triangulation and ordered sailing objectives. */
public final class OceanEventObjectives {
    private OceanEventObjectives() {}
    public static final Set<Integer> CUSTOM_CODES=Set.of(78,79,99);
    private static Component text(String key,Object...args) {return Component.translatable("sea.branch."+key,args);}
    private static BlockPos center(CompoundTag r) {return OceanEventGameplay.center(r);}
    private static OceanEventVesselEntity node(ServerLevel l,CompoundTag r,int n) {
        var entities=r.getCompound("entities");
        for(String key:entities.getAllKeys()) if(l.getEntity(entities.getUUID(key)) instanceof OceanEventVesselEntity scene && scene.node()==n) return scene;
        return null;
    }
    private static void advance(CompoundTag r) {r.putInt("step",r.getInt("step")+1);}
    public static int station(CompoundTag r,OceanEventDefinition.Operation op,int normal) {
        return switch(r.getInt("type")) {
            case 13 -> op==OceanEventDefinition.Operation.TRACE?1:normal;
            case 15 -> op==OceanEventDefinition.Operation.VALVE?1:normal;
            case 71,80 -> op==OceanEventDefinition.Operation.NAVIGATE?-1:normal;
            case 78 -> op==OceanEventDefinition.Operation.DECODE?-1:op==OceanEventDefinition.Operation.TRACE?4:normal;
            case 79 -> op==OceanEventDefinition.Operation.TRACE || op==OceanEventDefinition.Operation.DECODE?-1:op==OceanEventDefinition.Operation.SALVAGE?4:normal;
            case 48 -> op==OceanEventDefinition.Operation.NAVIGATE?4:normal;
            case 50 -> op==OceanEventDefinition.Operation.TRACE?4:normal;
            case 53 -> op==OceanEventDefinition.Operation.SALVAGE?4:normal;
            case 70 -> op==OceanEventDefinition.Operation.SALVAGE?4:normal;
            case 93 -> op==OceanEventDefinition.Operation.VALVE?1:normal;
            case 99 -> op==OceanEventDefinition.Operation.DECODE?-1:op==OceanEventDefinition.Operation.VALVE?r.getInt("realDistress"):normal;
            default -> normal;
        };
    }
    public static boolean reachableWater(ServerLevel l,Vec3 from,Vec3 to) {
        double distance=from.distanceTo(to);if(distance>192) return false;
        int steps=Math.max(1,(int)Math.ceil(distance/4));
        for(int n=0;n<=steps;n++) if(!navigationWater(l,from.lerp(to,n/(double)steps))) return false;
        return true;
    }
    private static boolean navigationWater(ServerLevel l,Vec3 at) {
        var pos=BlockPos.containing(at);
        return l.hasChunksAt(pos.offset(-2,-1,-2),pos.offset(2,3,2)) && l.getWorldBorder().isWithinBounds(pos)
                && l.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER)
                && l.noCollision(new AABB(at.x-1,at.y+.55,at.z-1,at.x+1,at.y+2,at.z+1));
    }
    public static void initialize(ServerLevel l,CompoundTag r,long now) {
        if(r.contains("objectivesVersion")) return;r.putInt("objectivesVersion",1);
        int type=r.getInt("type");r.putInt("realDistress",Math.floorMod(r.getInt("seed"),3));
        if(type==13 && r.getInt("step")>=2) r.putBoolean("paddleInstalled",true);
        if(type==20) {
            var people=l.getEntitiesOfClass(SixtySecondsNpcEntity.class,new AABB(center(r)).inflate(160),npc->
                    npc.isAlive() && !npc.getPersistentData().hasUUID(OceanEventDirector.EVENT)
                    && (npc.getVariant()==SixtySecondsNpcEntity.Variant.TRAVELER || npc.getVariant()==SixtySecondsNpcEntity.Variant.MERCHANT));
            people.sort(Comparator.comparingDouble(n->n.distanceToSqr(Vec3.atCenterOf(center(r)))));
            for(var npc:people) {
                var landing=waterApproach(l,npc.blockPosition());
                if(landing!=null && reachableWater(l,Vec3.atCenterOf(center(r)),Vec3.atCenterOf(landing))) {
                    r.putUUID("mailRecipient",npc.getUUID());r.putLong("informationTarget",npc.blockPosition().asLong());r.putBoolean("hasInformation",true);break;
                }
            }
            if(!r.hasUUID("mailRecipient")) r.putBoolean("hasInformation",false);
        }
        if(type==75) {
            r.putBoolean("hasInformation",false);
            for(var island:SixtySecondsIslands.islandList(l).stream().filter(i->i.level<=2 || i.isEvacuation)
                    .sorted(Comparator.comparingDouble(i->i.distSqr(center(r).getX(),center(r).getZ()))).limit(8).toList()) {
                var landing=waterApproach(l,island.dockPos());
                if(landing!=null && reachableWater(l,Vec3.atCenterOf(center(r)),Vec3.atCenterOf(landing))) {
                    r.putLong("informationTarget",landing.asLong());r.putBoolean("hasInformation",true);break;
                }
            }
        }
    }
    private static BlockPos waterApproach(ServerLevel l,BlockPos at) {
        for(int radius=2;radius<=48;radius+=2) for(var direction:net.minecraft.core.Direction.Plane.HORIZONTAL) {
            var test=at.relative(direction,radius).atY(centerSea(l,at));
            if(navigationWater(l,Vec3.atCenterOf(test))) return test;
        }
        return null;
    }
    private static int centerSea(ServerLevel l,BlockPos at) {return l.dimension()==net.exmo.sixty_seconds.SixtySeconds.OCEAN_DIMENSION?OceanGeneration.of(l).seaY():at.getY();}
    private static String paddleKey(CompoundTag r) {return r.getString("dimension")+"/"+r.getUUID("primary");}
    private static ItemStack paddle(CompoundTag r) {
        var stack=new ItemStack(Items.WOODEN_SHOVEL);stack.set(DataComponents.CUSTOM_NAME,text("paddle"));
        var tag=new CompoundTag();tag.putString("60sEventPaddle",paddleKey(r));stack.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));return stack;
    }
    private static ItemStack findPaddle(ServerPlayer p,CompoundTag r) {
        for(int i=0;i<p.getInventory().getContainerSize();i++) {
            var s=p.getInventory().getItem(i);var tag=s.get(DataComponents.CUSTOM_DATA);
            if(tag!=null && tag.copyTag().getString("60sEventPaddle").equals(paddleKey(r))) return s;
        }
        return ItemStack.EMPTY;
    }
    public static boolean deliverLetter(ServerPlayer p,SixtySecondsNpcEntity npc) {
        for(var r:OceanEventDirector.active(p.serverLevel())) {
            if(r.getInt("type")!=20 || !r.getCompound("teams").contains(OceanEventDirector.teamKey(p)) || !r.hasUUID("mailRecipient") || !r.getUUID("mailRecipient").equals(npc.getUUID()) || r.getInt("step")!=2 || p.distanceToSqr(npc)>36) continue;
            for(int n=0;n<p.getInventory().getContainerSize();n++) {
                var stack=p.getInventory().getItem(n);var data=stack.get(DataComponents.CUSTOM_DATA);
                if(data==null || !data.copyTag().getString("60sEventLetter").equals(paddleKey(r))) continue;
                stack.shrink(1);r.putBoolean("mailDelivered",true);advance(r);
                OceanEventDirector.contribute(r,OceanEventDirector.teamKey(p),"mailDelivery",3);
                p.displayClientMessage(text("mail_delivered"),false);return true;
            }
        }
        return false;
    }
    public static void contractKilled(ServerLevel l,Entity target,CompoundTag r) {
        if(r.getInt("type")!=60 || r.getBoolean("contractProofIssued") || !r.hasUUID("contractTarget") || !r.getUUID("contractTarget").equals(target.getUUID())
                || !(target instanceof LivingEntity living) || !living.isDeadOrDying()) return;
        var proof=new ItemStack(Items.PAPER);proof.set(DataComponents.CUSTOM_NAME,text("contract_proof",r.getInt("targetIdentity")));
        var data=new CompoundTag();data.putString("60sContractProof",paddleKey(r));proof.set(DataComponents.CUSTOM_DATA,CustomData.of(data));
        var item=new ItemEntity(l,target.getX(),target.getY(),target.getZ(),proof);item.setNoGravity(true);
        if(l.addFreshEntity(item)) {r.putBoolean("contractProofIssued",true);r.putBoolean("contractDefeated",true);r.getCompound("entities").putUUID("objective/proof",item.getUUID());}
    }
    public static boolean deliverContract(ServerPlayer p,CompoundTag r) {
        if(r.getInt("type")!=60 || r.getBoolean("partial") || r.getBoolean("peace") || r.getBoolean("contractDelivered")) return true;
        for(int n=0;n<p.getInventory().getContainerSize();n++) {
            var stack=p.getInventory().getItem(n);var data=stack.get(DataComponents.CUSTOM_DATA);
            if(data!=null && data.copyTag().getString("60sContractProof").equals(paddleKey(r))) {stack.shrink(1);r.putBoolean("contractDelivered",true);return true;}
        }
        p.displayClientMessage(text("need_contract_proof"),true);return false;
    }
    private static void spawnPaddle(ServerLevel l,UUID id,CompoundTag r) {
        if(r.hasUUID("paddleEntity") || r.getBoolean("paddleInstalled") || !AiWorkBudget.take(l,TickWorkBudget.Work.SUMMON)) return;
        var at=OceanEventGameplay.node(r,1).above();if(!l.hasChunkAt(at)) return;
        var entity=new ItemEntity(l,at.getX()+.5,at.getY()+.3,at.getZ()+.5,paddle(r));
        entity.setNoGravity(true);entity.setDeltaMovement(Vec3.ZERO);entity.setPickUpDelay(0);
        if(l.addFreshEntity(entity)) {r.putUUID("paddleEntity",entity.getUUID());r.getCompound("entities").putUUID("objective/paddle",entity.getUUID());}
    }
    public static BlockPos point(CompoundTag r,int index) {return BlockPos.of(r.getLong("course/"+index));}
    static void course(CompoundTag r,List<BlockPos> points,boolean narrow) {
        r.putInt("courseCount",points.size());r.putInt("courseIndex",0);r.putBoolean("courseNarrow",narrow);r.putBoolean("courseArmed",true);r.putBoolean("courseDone",false);
        for(int n=0;n<points.size();n++) r.putLong("course/"+n,points.get(n).asLong());
        r.putInt("courseMarkerCursor",0);r.remove("courseDriver");
    }
    static double segmentDistance(Vec3 p,Vec3 a,Vec3 b) {
        Vec3 d=b.subtract(a).multiply(1,0,1),v=p.subtract(a).multiply(1,0,1);
        double t=d.lengthSqr()<.001?0:Math.clamp(v.dot(d)/d.lengthSqr(),0,1);return v.subtract(d.scale(t)).length();
    }
    static boolean crossesGap(Vec3 gap,Vec3 from,Vec3 to) {
        return from.distanceToSqr(to)<=32*32 && from.z<gap.z && to.z>=gap.z && segmentDistance(gap,from,to)<=4;
    }
    private static boolean pilot(ServerPlayer player) {
        var boat=player.getRootVehicle();
        return boat!=player && boat.getControllingPassenger()==player && (boat instanceof net.minecraft.world.entity.vehicle.Boat
                || boat instanceof net.exmo.sixty_seconds.content.entity.SixtySecondsVehicleEntity);
    }
    static boolean courseProgress(CompoundTag r,Vec3 from,Vec3 to,boolean aboard,double speed,long now) {
        if(!r.getBoolean("courseArmed") || r.getBoolean("courseDone") || !aboard || from.distanceToSqr(to)>32*32) return false;
        int index=r.getInt("courseIndex"),count=r.getInt("courseCount");if(index>=count) return false;
        boolean narrow=r.getBoolean("courseNarrow");Vec3 target=Vec3.atCenterOf(point(r,index));
        Vec3 previous=Vec3.atCenterOf(index==0?center(r):point(r,index-1));
        if(r.getInt("type")==80 && (speed>.12 || segmentDistance(to,previous,target)>(narrow?5:11))) {r.putBoolean("courseClean",false);return false;}
        if(segmentDistance(target,from,to)>(narrow?3:6)) return false;
        r.putInt("courseIndex",index+1);r.putLong("courseLastGate",now);
        if(index+1>=count) r.putBoolean("courseDone",true);return true;
    }
    private static List<BlockPos> route(CompoundTag r,boolean narrow,boolean shortRoute) {
        var c=center(r);
        if(r.getInt("type")==80) return List.of(c.offset(0,0,-18),c.offset(narrow?8:16,0,-34),c.offset(narrow?-8:-16,0,-49),c.offset(0,0,-64));
        return shortRoute?List.of(c.offset(20,0,-12),c.offset(40,0,0),OceanEventGameplay.node(r,1)):
                List.of(c.offset(-24,0,-20),c.offset(-36,0,16),c.offset(0,0,36),OceanEventGameplay.node(r,1));
    }
    private static void startRoute(ServerLevel l,CompoundTag r,boolean narrow,boolean shortRoute) {
        var points=route(r,narrow,shortRoute);Vec3 from=Vec3.atCenterOf(center(r));
        for(var point:points) {var to=Vec3.atCenterOf(point);if(!reachableWater(l,from,to)) {r.putBoolean("courseUnavailable",true);return;}from=to;}
        course(r,points,narrow);r.putBoolean("courseClean",true);r.putBoolean("shortRoute",shortRoute);
    }
    public static BlockPos cargoPosition(CompoundTag r) {return center(r).offset(36,-5,-28);}
    private static BlockPos extraPosition(CompoundTag r,int node) {
        if(r.getBoolean("courseArmed")) return point(r,node-4);
        if(r.getInt("type")==50) return center(r).offset(-26,0,-24);
        if(r.getInt("type")==48) return switch(node) {
            case 4 -> center(r).offset(0,0,24);
            case 5 -> center(r).offset(-22,0,24);
            case 6 -> center(r).offset(22,0,24);
            case 7 -> center(r).offset(-34,0,24);
            default -> center(r).offset(34,0,24);
        };
        return cargoPosition(r);
    }
    private static void spawnObjective(ServerLevel l,UUID id,CompoundTag r) {
        int type=r.getInt("type"),cursor=r.getInt("courseMarkerCursor");
        int count=r.getBoolean("courseArmed")?r.getInt("courseCount"):type==48?5:Set.of(50,53,70,78,79).contains(type)?1:0;
        if(cursor>=count || !AiWorkBudget.take(l,TickWorkBudget.Work.SUMMON)) return;
        int n=4+cursor;var at=extraPosition(r,n);if(!l.hasChunkAt(at)) return;
        var kind=r.getBoolean("courseArmed") || type==48 && cursor==0?OceanSceneKind.BUOY:
                type==48?OceanSceneKind.MINE:type==50?OceanSceneKind.FLOTSAM:type==70?OceanSceneKind.CARCASS:OceanSceneKind.WRECK;
        var scene=OceanEventDirector.spawnScene(l,id,r,kind,at,n,false);
        if(scene!=null) {scene.setCustomName(text(type==48 && cursor==0?"blockade_marker":type==50?"stash_marker":type==70?"carcass_marker":"marker",cursor+1));scene.setCustomNameVisible(true);r.putInt("courseMarkerCursor",cursor+1);}
        else {int tries=r.getInt("objectiveSpawnTries")+1;r.putInt("objectiveSpawnTries",tries);if(tries>=5) {r.putBoolean("partial",true);r.putInt("courseMarkerCursor",cursor+1);r.putInt("objectiveSpawnTries",0);}}
    }
    public static void tick(ServerLevel l,UUID id,CompoundTag r,List<ServerPlayer> people,long now) {
        initialize(l,r,now);int type=r.getInt("type");
        if(type==13) spawnPaddle(l,id,r);
        spawnObjective(l,id,r);
        if(type==48 && r.getInt("step")==1 && !r.getBoolean("combat")) for(var player:people) {
            String key="gapPrevious/"+player.getUUID();
            var previous=r.getCompound(key);
            if(pilot(player) && previous.getBoolean("aboard") && now-previous.getLong("time")<=20
                    && crossesGap(Vec3.atCenterOf(center(r).offset(0,0,24)),new Vec3(previous.getDouble("x"),player.getY(),previous.getDouble("z")),player.position())) {
                r.putBoolean("gapPassed/"+OceanEventDirector.teamKey(player),true);
                OceanEventDirector.contribute(r,OceanEventDirector.teamKey(player),"blockadeGap",3);
            }
            previous.putDouble("x",player.getX());previous.putDouble("z",player.getZ());previous.putLong("time",now);previous.putBoolean("aboard",pilot(player));r.put(key,previous);
        }
        if(type==79) for(int n=0;n<3;n++) {
            var arrow=node(l,r,n);if(arrow==null) continue;
            var at=n==0?center(r):OceanEventGameplay.node(r,n);
            var next=n==2?cargoPosition(r):OceanEventGameplay.node(r,n+1);
            arrow.setYRot(heading(at,next)+180);
        }
        if(type==75 && r.getBoolean("hasInformation") && people.stream().anyMatch(p->p.blockPosition().closerThan(BlockPos.of(r.getLong("informationTarget")),8))) r.putBoolean("harborVerified",true);
        for(String key:r.getCompound("entities").getAllKeys()) if(key.startsWith("enemy/") && l.getEntity(r.getCompound("entities").getUUID(key)) instanceof LivingEntity enemy && enemy.getLastHurtByMob() instanceof ServerPlayer attacker)
            OceanEventDirector.combatContribution(l,enemy,attacker);
        if(r.getBoolean("courseArmed") && !r.getBoolean("courseDone")) {
            var candidatePlayer=r.hasUUID("courseDriver")?l.getPlayerByUUID(r.getUUID("courseDriver")):null;
            ServerPlayer driver=candidatePlayer instanceof ServerPlayer serverPlayer && people.contains(serverPlayer)?serverPlayer:null;
            if(driver!=null && !pilot(driver)) {if(now-r.getLong("courseDriverSeen")>100) r.remove("courseDriver");driver=null;}
            if(driver==null) {
                if(now-r.getLong("courseDriverSeen")>100) r.remove("courseDriver");
                int i=r.getInt("courseIndex");var start=i==0?center(r):point(r,i-1);
                for(var candidate:people) if(!r.hasUUID("courseDriver") && pilot(candidate) && candidate.blockPosition().closerThan(start,10)) {
                    driver=candidate;r.putUUID("courseDriver",candidate.getUUID());r.putDouble("coursePrevX",candidate.getX());r.putDouble("coursePrevZ",candidate.getZ());break;
                }
            }
            if(driver!=null && r.hasUUID("courseDriver")) {
                Vec3 previous=new Vec3(r.getDouble("coursePrevX"),driver.getY(),r.getDouble("coursePrevZ"));
                boolean passed=courseProgress(r,previous,driver.position(),pilot(driver),driver.getRootVehicle().getDeltaMovement().horizontalDistanceSqr(),now);
                r.putDouble("coursePrevX",driver.getX());r.putDouble("coursePrevZ",driver.getZ());r.putLong("courseDriverSeen",now);
                if(passed) {OceanEventDirector.contribute(r,OceanEventDirector.teamKey(driver),"gate/"+r.getInt("courseIndex"),2);driver.displayClientMessage(text("course_progress",r.getInt("courseIndex"),r.getInt("courseCount")),true);}
                if(type==71 && r.getBoolean("shortRoute") && now%100==0 && r.getInt("courseIndex")==1) {
                    String key="shortcutDamage/"+driver.getUUID();int remaining=9-r.getInt(key);
                    if(remaining>0) r.putInt(key,r.getInt(key)+SixtySecondsHealthSystem.applyEnvironmentalInjury(driver,2,remaining));
                }
            }
        }
        if(type==99) {
            for(int n=0;n<3;n++) {
                var source=node(l,r,n);if(source==null) continue;
                source.setSignal(n==r.getInt("realDistress"),now-l.getGameTime());
                boolean on=distressFlash(now,n==r.getInt("realDistress"));source.setMechanismOffset(on?1:0);
                if(on && AiWorkBudget.take(l,TickWorkBudget.Work.PARTICLE_PACKET)) l.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD,source.getX(),source.getY()+3,source.getZ(),1,0,.05,0,0);
            }
        }
        if(type==50 && OceanEventGameplay.primary(l,r) instanceof OceanEventVesselEntity guide && !r.getBoolean("deceptionFound")) {
            guide.moveToward(Vec3.atCenterOf(center(r).offset(28,0,-30)),.04);
            if(guide.position().distanceToSqr(Vec3.atCenterOf(OceanEventGameplay.node(r,1)))>36*36) r.putBoolean("guideOffCourse",true);
        }
        if(type==60 && r.hasUUID("contractTarget")) {
            var target=l.getEntity(r.getUUID("contractTarget"));
            if(target instanceof LivingEntity living && !living.isAlive()) contractKilled(l,target,r);
        }
        if(type==68 && !recoveryWindow(now-r.getLong("start")) && now%100==0) for(var player:people)
            if(player.isInWater() && player.distanceToSqr(Vec3.atCenterOf(center(r)))<6*6) {
                String key="predatorDamage/"+player.getUUID();int left=12-r.getInt(key);
                if(left>0) r.putInt(key,r.getInt(key)+SixtySecondsHealthSystem.applyEnvironmentalInjury(player,3,left));
            }
        if(type==70 && now%100==0) for(var player:people) if(player.isInWater()) {
            var ribs=node(l,r,4);if(ribs!=null && player.distanceToSqr(ribs)<6*6) {
                String key="scavengerDamage/"+player.getUUID();int left=8-r.getInt(key);
                if(left>0) r.putInt(key,r.getInt(key)+SixtySecondsHealthSystem.applyEnvironmentalInjury(player,2,left));
            }
        }
        if(type==93 && !r.getBoolean("fireSuppressed") && now%40==0 && AiWorkBudget.take(l,TickWorkBudget.Work.PARTICLE_PACKET)) {
            var p=OceanEventGameplay.node(r,1);l.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME,p.getX(),p.getY()+1,p.getZ(),3,.4,.2,.4,.01);
        }
        if(type==98 && OceanEventGameplay.primary(l,r) instanceof OceanEventVesselEntity platform)
            platform.setWorkLight(r.getBoolean("lightsOnline") && now<r.getLong("workLightsUntil") && !r.getBoolean("deviceStopped"));
    }
    static boolean distressFlash(long now,boolean real) {
        return OceanSignalPattern.flash(now,real);
    }
    static boolean recoveryWindow(long elapsed) {return Math.floorMod(elapsed,400)>=240;}
    public static OceanEventGameplay.Result begin(ServerLevel l,ServerPlayer p,CompoundTag r,OceanEventDefinition d,OceanEventDefinition.Step step,int choice,long now) {
        int type=d.id();var op=step.operation();
        if(type==47 && op==OceanEventDefinition.Operation.NEGOTIATE) {
            r.putBoolean("rivalryAccepted",choice==0);r.putInt("alliedFaction",0);advance(r);return OceanEventGameplay.Result.HANDLED;
        }
        if(type==48 && op==OceanEventDefinition.Operation.NAVIGATE) {
            if(choice==1) {
                r.putBoolean("combat",true);r.putBoolean("blockadeSuppression",true);r.putLong("nextWave",now+160);return OceanEventGameplay.Result.HANDLED;
            }
            var gap=center(r).offset(0,0,24);
            if(!r.getBoolean("gapPassed/"+OceanEventDirector.teamKey(p)) || !p.blockPosition().closerThan(gap,10)) {p.displayClientMessage(text("blockade_gap",gap.getX(),gap.getZ()),false);return OceanEventGameplay.Result.REJECT;}
            r.putBoolean("peace",true);r.putBoolean("blockadePassed",true);r.putInt("step",d.steps().size());return OceanEventGameplay.Result.HANDLED;
        }
        if(type==50 && op==OceanEventDefinition.Operation.TRACE) {
            if(!r.getBoolean("guideOffCourse")) {p.displayClientMessage(text("watch_guide"),true);return OceanEventGameplay.Result.REJECT;}
            r.putBoolean("deceptionFound",true);r.putBoolean("deviceStopped",true);
            var stash=center(r).offset(-26,0,-24);
            if(!p.blockPosition().closerThan(stash,8)) {p.displayClientMessage(text("reverse_route",stash.getX(),stash.getZ()),false);return OceanEventGameplay.Result.REJECT;}
        }
        if(type==53 && op==OceanEventDefinition.Operation.SALVAGE && !p.isInWater()) {p.displayClientMessage(text("dive_target"),true);return OceanEventGameplay.Result.REJECT;}
        if(type==60 && op==OceanEventDefinition.Operation.NEGOTIATE && choice==0) {
            if(!r.getBoolean("contractVerified")) {p.displayClientMessage(text("verify_identity"),true);return OceanEventGameplay.Result.REJECT;}
            r.putBoolean("contractAccepted",true);r.putInt("waves",1);r.putInt("maxTotal",1);r.putInt("maxAlive",1);
        }
        if(type==68 && op==OceanEventDefinition.Operation.SALVAGE && !recoveryWindow(now-r.getLong("start"))) {
            p.displayClientMessage(text("predator_window"),true);return OceanEventGameplay.Result.REJECT;
        }
        if(type==70 && op==OceanEventDefinition.Operation.SALVAGE) {
            if(!p.isInWater()) {p.displayClientMessage(text("dive_target"),true);return OceanEventGameplay.Result.REJECT;}
        }
        if(type==13 && op==OceanEventDefinition.Operation.TRACE) {
            if(findPaddle(p,r).isEmpty() && r.hasUUID("paddleEntity") && l.getEntity(r.getUUID("paddleEntity")) instanceof ItemEntity entity && p.distanceToSqr(entity)<8*8) {
                OceanEventGameplay.give(p,entity.getItem().copy());entity.discard();r.putBoolean("paddleRecovered",true);
            }
        }
        if(type==13 && op==OceanEventDefinition.Operation.REPAIR) {
            var item=findPaddle(p,r);if(item.isEmpty()) {p.displayClientMessage(text("need_paddle"),true);return OceanEventGameplay.Result.REJECT;}
        }
        if(type==20 && op==OceanEventDefinition.Operation.DECODE) {
            var recipient=r.hasUUID("mailRecipient")?l.getEntity(r.getUUID("mailRecipient")):null;
            if(recipient==null || !recipient.isAlive()) {r.putBoolean("partial",true);advance(r);return OceanEventGameplay.Result.HANDLED;}
            if(p.distanceToSqr(recipient)>6*6) {p.displayClientMessage(text("deliver_mail",recipient.blockPosition().getX(),recipient.blockPosition().getZ()),false);return OceanEventGameplay.Result.REJECT;}
            if(recipient instanceof SixtySecondsNpcEntity npc && deliverLetter(p,npc)) return OceanEventGameplay.Result.HANDLED;
            p.displayClientMessage(text("need_letter"),true);return OceanEventGameplay.Result.REJECT;
        }
        if(type==27) {
            String team=OceanEventDirector.teamKey(p);int points=1;
            if(op==OceanEventDefinition.Operation.TRACE) points=2;
            if(op==OceanEventDefinition.Operation.SALVAGE) {
                if(!p.isInWater()) {p.displayClientMessage(text("dive_contribution"),true);return OceanEventGameplay.Result.REJECT;}
                points=4;
                if(p.getMainHandItem().is(net.minecraft.tags.ItemTags.PICKAXES) || p.getOffhandItem().is(net.minecraft.tags.ItemTags.PICKAXES)) points+=2;
            }
            r.putInt("jobContribution",points);
        }
        if((type==71 && op==OceanEventDefinition.Operation.CHOOSE) || (type==80 && op==OceanEventDefinition.Operation.NEGOTIATE)) startRoute(l,r,type==80 && choice==1,type==71 && choice==0);
        if((type==71 || type==80) && op==OceanEventDefinition.Operation.NAVIGATE) {
            if(r.getBoolean("courseUnavailable")) {r.putBoolean("partial",true);return OceanEventGameplay.Result.CONTINUE;}
            if(!r.getBoolean("courseDone")) {p.displayClientMessage(text("follow_course"),true);return OceanEventGameplay.Result.REJECT;}
        }
        if(type==75 && op==OceanEventDefinition.Operation.NAVIGATE) {
            if(!r.getBoolean("hasInformation")) {r.putBoolean("partial",true);return OceanEventGameplay.Result.CONTINUE;}
            var harbor=BlockPos.of(r.getLong("informationTarget"));
            if(!r.getBoolean("harborVerified") && !p.blockPosition().closerThan(harbor,8)) {p.displayClientMessage(text("verify_harbor",harbor.getX(),harbor.getZ()),false);return OceanEventGameplay.Result.REJECT;}
            r.putBoolean("harborVerified",true);
        }
        if(type==78 && op==OceanEventDefinition.Operation.DECODE) {
            int emitter=-1;
            for(int n=0;n<3;n++) if(p.blockPosition().closerThan(n==0?center(r):OceanEventGameplay.node(r,n),8)) emitter=n;
            if(emitter<0 || r.getBoolean("sonar/"+emitter)) {p.displayClientMessage(text("sonar_move"),true);return OceanEventGameplay.Result.REJECT;}
            var source=emitter==0?center(r):OceanEventGameplay.node(r,emitter);var target=extraPosition(r,4);
            double dx=target.getX()-source.getX(),dz=target.getZ()-source.getZ();int bearing=(int)((Math.toDegrees(Math.atan2(dx,-dz))+360)%360);
            r.putBoolean("sonar/"+emitter,true);r.putInt("sonarCount",r.getInt("sonarCount")+1);
            OceanEventDirector.contribute(r,OceanEventDirector.teamKey(p),"sonar/"+emitter,2);
            p.displayClientMessage(text("sonar_echo",emitter+1,bearing,(int)Math.hypot(dx,dz)),false);
            if(r.getInt("sonarCount")>=3) {r.putLong("informationTarget",target.asLong());r.putBoolean("hasInformation",true);advance(r);}
            return OceanEventGameplay.Result.HANDLED;
        }
        if(type==78 && op==OceanEventDefinition.Operation.TRACE && !p.isInWater()) {p.displayClientMessage(text("dive_target"),true);return OceanEventGameplay.Result.REJECT;}
        if(type==79 && op==OceanEventDefinition.Operation.TRACE) {
            int arrow=r.getInt("arrows");var at=arrow==0?center(r):OceanEventGameplay.node(r,arrow);var next=arrow==2?extraPosition(r,4):OceanEventGameplay.node(r,arrow+1);
            if(!p.blockPosition().closerThan(at,8) || !aligned(p.getYRot(),at,next)) {p.displayClientMessage(text("align_arrow",at.getX(),at.getZ(),heading(at,next)),true);return OceanEventGameplay.Result.REJECT;}
            r.putInt("arrows",arrow+1);OceanEventDirector.contribute(r,OceanEventDirector.teamKey(p),"arrow/"+arrow,2);if(arrow>=2) advance(r);return OceanEventGameplay.Result.HANDLED;
        }
        if(type==79 && op==OceanEventDefinition.Operation.DECODE) {
            if(!p.blockPosition().closerThan(center(r),8) || !aligned(p.getYRot(),center(r),OceanEventGameplay.node(r,1))) {p.displayClientMessage(text("align_start"),true);return OceanEventGameplay.Result.REJECT;}
            r.putBoolean("routeAligned",true);advance(r);return OceanEventGameplay.Result.HANDLED;
        }
        if(type==99 && op==OceanEventDefinition.Operation.DECODE) {
            if(choice!=r.getInt("realDistress")) {p.displayClientMessage(text("false_distress"),true);return OceanEventGameplay.Result.REJECT;}
            r.putBoolean("realDistressConfirmed",true);advance(r);return OceanEventGameplay.Result.HANDLED;
        }
        return OceanEventGameplay.Result.CONTINUE;
    }
    static int heading(BlockPos from,BlockPos to) {return (int)((Math.toDegrees(Math.atan2(to.getX()-from.getX(),from.getZ()-to.getZ()))+360)%360);}
    static boolean aligned(float yaw,BlockPos from,BlockPos to) {
        double bearing=(yaw+180+360)%360,delta=Math.abs(bearing-heading(from,to));return Math.min(delta,360-delta)<=25;
    }
    public static boolean validJob(ServerPlayer p,CompoundTag r,OceanEventDefinition.Operation op) {
        int type=r.getInt("type");
        if(type==13 && op==OceanEventDefinition.Operation.REPAIR) return !findPaddle(p,r).isEmpty();
        return !Set.of(27,53,70).contains(type) || op!=OceanEventDefinition.Operation.SALVAGE || p.isInWater();
    }
    public static boolean ready(ServerLevel l,ServerPlayer p,CompoundTag r,OceanEventDefinition.Operation op,long now) {
        if(r.getInt("type")==15 && op==OceanEventDefinition.Operation.REPAIR && !r.getBoolean("partial") && !r.getBoolean("escortDone")) {
            if(!r.getBoolean("routeAvailable")) {r.putBoolean("partial",true);return true;}
            r.putBoolean("fixed",true);r.putLong("jobEnd",now+20);return false;
        }
        return true;
    }
    public static void complete(ServerLevel l,ServerPlayer p,CompoundTag r,OceanEventDefinition d,OceanEventDefinition.Step step,long now) {
        if(d.id()==13 && step.operation()==OceanEventDefinition.Operation.REPAIR) {findPaddle(p,r).shrink(1);r.putBoolean("paddleInstalled",true);r.putBoolean("fixed",true);}
        if(d.id()==50 && step.operation()==OceanEventDefinition.Operation.TRACE) r.putBoolean("stashFound",true);
        if(d.id()==70 && step.operation()==OceanEventDefinition.Operation.SALVAGE) r.putBoolean("innerCargo",true);
        if(d.id()==70 && step.operation()==OceanEventDefinition.Operation.NAVIGATE && !r.getBoolean("outerGathered")) {
            OceanEventGameplay.give(p,new ItemStack(Items.COD,2));r.putBoolean("outerGathered",true);
        }
        if(d.id()==60 && step.operation()==OceanEventDefinition.Operation.INSPECT) {r.putBoolean("contractVerified",true);r.putInt("targetIdentity",Math.floorMod(r.getInt("seed"),1000));}
        if(d.id()==20 && step.operation()==OceanEventDefinition.Operation.SALVAGE && !r.getBoolean("letterIssued") && r.hasUUID("mailRecipient")) {
            var stack=new ItemStack(Items.PAPER);stack.set(DataComponents.CUSTOM_NAME,text("letter"));var tag=new CompoundTag();tag.putString("60sEventLetter",paddleKey(r));stack.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));
            OceanEventGameplay.give(p,stack);r.putBoolean("letterIssued",true);
        }
        if(d.id()==15 && step.operation()==OceanEventDefinition.Operation.VALVE) {
            var debris=node(l,r,1);if(debris!=null) {debris.setPos(debris.getX()+10,debris.getY(),debris.getZ()+10);debris.setMechanismOffset(2);}
            r.putBoolean("obstructionCleared",true);
        }
        if(d.id()==93 && step.operation()==OceanEventDefinition.Operation.VALVE) {r.putBoolean("fireSuppressed",true);var fire=node(l,r,1);if(fire!=null) fire.setMechanismOffset(0);}
        if(d.id()==98 && step.operation()==OceanEventDefinition.Operation.POWER) {r.putBoolean("lightsOnline",true);r.putLong("workLightsUntil",now+1200);}
    }
    public static Component detail(CompoundTag r) {
        var text=Component.empty();int type=r.getInt("type");
        if(type==13) text.append(text("paddle_hint"));
        if(type==15) text.append(text("arrival_required"));
        if(type==20) text.append(text(r.hasUUID("mailRecipient")?"mail_hint":"mail_unavailable"));
        if(type==27) text.append(text("shares"));
        if(r.getBoolean("courseArmed") && !r.getBoolean("courseDone")) {int i=r.getInt("courseIndex");var p=point(r,i);text.append(text("course_target",i+1,r.getInt("courseCount"),p.getX(),p.getZ()));}
        if(type==78) text.append(text("sonar_hint",r.getInt("sonarCount")));
        if(type==79) text.append(text("arrow_hint",r.getInt("arrows")));
        if(type==93) text.append(text("ignition_hint"));
        if(type==98) text.append(text("worklight_hint"));
        if(type==99) text.append(text("distress_hint"));
        if(type==47) text.append(text("rivalry_hint"));
        if(type==48) text.append(text("blockade_hint"));
        if(type==50) {var stash=extraPosition(r,4);text.append(text("guide_hint"));if(r.getBoolean("guideOffCourse")) text.append(text("reverse_route",stash.getX(),stash.getZ()));}
        if(type==53) text.append(text("ambush_hint"));
        if(type==60) text.append(text("contract_hint",r.getInt("targetIdentity")));
        if(type==68) text.append(text("predator_hint"));
        if(type==70) text.append(text("carcass_hint"));
        return text;
    }
    public static int extraReward(CompoundTag r,String team) {
        int bonus=r.getInt("type")==80 && r.getBoolean("courseNarrow") && r.getBoolean("courseClean") && r.getBoolean("courseDone")?3:0;
        if(r.getInt("type")==27) bonus+=Math.min(4,r.getCompound("contributions").getInt(team)/2);
        if(r.getInt("type")==47 && r.getBoolean("rivalryAccepted") && r.getBoolean("alliedWon")) bonus+=2;
        if(r.getBoolean("stashFound") || r.getBoolean("innerCargo")) bonus+=2;
        return bonus;
    }
}

