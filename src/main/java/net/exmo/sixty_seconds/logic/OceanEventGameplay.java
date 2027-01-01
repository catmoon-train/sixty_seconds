package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.component.SixtySecondsStatsComponent;
import net.exmo.sixty_seconds.content.entity.*;
import net.exmo.sixty_seconds.entity.*;
import net.exmo.sixty_seconds.island.SixtySecondsIslands;
import net.exmo.sixty_seconds.registry.ModEntities;
import net.exmo.sixty_seconds.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;
import java.util.*;

/** Persisted physical objectives and services. No block replacement or chunk loading. */
public final class OceanEventGameplay {
    private OceanEventGameplay() {}
    public enum Result { CONTINUE, HANDLED, REJECT }
    public static final Set<Integer> MOVING = Set.of(13,15,17,19,39,40,45,50,51,62,68,76,77,80,83);
    public static final Set<Integer> INFORMATION = Set.of(20,24,30,31,35,38,39,62,67,71,72,73,74,75,78,79);
    public static final Set<Integer> SEQUENCED = Set.of(4,5,9,12,18,32,34,35,37,52,55,59,78,85,86,87,94,95,97,98,99,100);
    public static final Set<Integer> REPAIR_SERVICE = Set.of(12,15,22,29,33);
    public static final Set<Integer> MEDICAL_SERVICE = Set.of(11,14,16,18,25);

    public static Item item(String id) {
        var key = ResourceLocation.tryParse(id);
        return key == null ? Items.AIR : BuiltInRegistries.ITEM.get(key);
    }
    public static void give(ServerPlayer p, ItemStack stack) {
        if (!stack.isEmpty() && !p.getInventory().add(stack)) p.drop(stack, false);
    }
    public static boolean consume(ServerPlayer p, Item item, int count) {
        if (count <= 0) return true;
        int found = 0;
        for (int i=0;i<p.getInventory().getContainerSize();i++) if (p.getInventory().getItem(i).is(item)) found += p.getInventory().getItem(i).getCount();
        if (item == Items.AIR || found < count) return false;
        for (int i=0;i<p.getInventory().getContainerSize() && count>0;i++) {
            var stack=p.getInventory().getItem(i);
            if(stack.is(item)) { int n=Math.min(count,stack.getCount()); stack.shrink(n); count-=n; }
        }
        return true;
    }
    public static Entity primary(ServerLevel l, CompoundTag r) { return r.hasUUID("primary") ? l.getEntity(r.getUUID("primary")) : null; }
    public static BlockPos center(CompoundTag r) { return BlockPos.of(r.getLong("center")); }
    public static BlockPos node(CompoundTag r,int n) {
        if(r.getInt("type")==48) return center(r).offset(n==1?-10:10,0,24);
        return center(r).offset(n==1?14:-18,0,n==1?12:20);
    }
    public static Vec3 destination(CompoundTag r) { return Vec3.atCenterOf(node(r,2)); }

    public static void initialize(ServerLevel l, CompoundTag r, OceanEventDefinition d) {
        r.putInt("gameplayVersion",1);
        if(!r.contains("sceneCursor")) r.putInt("sceneCursor",1);
        r.putInt("energy",1); r.putInt("pressure",3);
        for(int i=0;i<3;i++) r.putInt("stock"+i,1+Math.floorMod(r.getInt("seed")+i*7,3));
        r.putInt("identity",Math.floorMod(r.getInt("seed"),3));
        // Information is a reference to an actual planned site, never a fabricated coordinate.
        if (INFORMATION.contains(d.id())) {
            var target=Set.of(20,31,39,62,71,75,78,79).contains(d.id())?null:SixtySecondsIslands.informationTarget(l,center(r),d.id());
            if(target!=null) {r.putLong("informationTarget",target.asLong());r.putBoolean("hasInformation",true);}
        }
        var primary=primary(l,r);
        if(primary!=null && Set.of(2,8,18,34,70,100).contains(d.id())) primary.getPersistentData().putBoolean("60sSubmerged",true);
        // All routes are validated while loaded before they become objectives.
        boolean route=true;
        Vec3 start=Vec3.atCenterOf(center(r));
        for(int i=0;i<=12;i++) if(!waterPassable(l,start.lerp(destination(r),i/12.0),2)) {route=false;break;}
        r.putBoolean("routeAvailable",route);
        r.putInt("actorCursor",0);
        r.putInt("integrity",3);r.putInt("temperature",3);
        if(d.id()==23) r.putInt("marketBoats",3);
    }

    public static boolean waterPassable(ServerLevel l,Vec3 at,double width) {
        var pos=BlockPos.containing(at);
        if(!l.hasChunksAt(pos.offset(-2,-2,-2),pos.offset(2,4,2)) || !l.getWorldBorder().isWithinBounds(pos)
                || SixtySecondsAreaLevels.isSafeZone(l,pos) || net.exmo.sixty_seconds.island.IslandEncounters.protectedWater(l,pos)) return false;
        return l.getFluidState(pos).is(FluidTags.WATER)
                && l.noCollision(new AABB(at.x-width/2,at.y+.55,at.z-width/2,at.x+width/2,at.y+2,at.z+width/2));
    }

    public static String actorKind(int id,int index) {
        if(id==17) return index==0?"animal":"";
        if(id==49) return index==0?"hostage":"";
        if(id==56) return index<2?"hostage":"";
        if(id==51) return index<3?"infected":"";
        if(id==57) return index==0?"predator":"";
        if(id==61) return index<3?"fish":"";
        if(id==62) return index<2?"ray":"";
        if(id==63) return index<3?"jelly":"";
        if(id==64) return index<3?"bird":"";
        if(id==65) return index<3?"crab":"";
        if(id==66) return index<2?"clam":"";
        if(id==68) return index<2?"predator":index==2?"fish":"";
        if(id==70) return index<2?"crab":index==2?"fish":"";
        return "";
    }

    private static boolean spawnActor(ServerLevel l,UUID event,CompoundTag r,int index,String kind) {
        var at=Vec3.atCenterOf(center(r)).add(5+index*3,kind.equals("bird")?4:kind.equals("hostage")?1:-1.5,-3);
        if(r.getInt("type")==70) at=Vec3.atCenterOf(OceanEventObjectives.cargoPosition(r)).add(index==0?-7:7,1,index*3);
        Entity e=switch(kind) {
            case "fish" -> EntityType.COD.create(l);
            case "bird" -> EntityType.PARROT.create(l);
            case "animal" -> EntityType.TURTLE.create(l);
            case "crab","clam","ray","jelly","predator" -> ModEntities.OCEAN_FAUNA.create(l);
            case "reef_shark" -> ModEntities.OCEAN_SHARK.create(l);
            case "infected" -> ModEntities.SIXTY_SECONDS_MONSTER.create(l);
            case "hostage" -> ModEntities.SIXTY_SECONDS_NPC.create(l);
            default -> null;
        };
        if(e==null) return false;
        if(e instanceof OceanCreatureEntity && (!EncounterState.rules(l).ocean() || OceanPopulation.count(l,OceanCreatureEntity.class,false)>=48)) return false;
        if((kind.equals("infected") || kind.equals("reef_shark") || kind.equals("predator")) && !EncounterState.rules(l).pve()) return false;
        e.moveTo(at.x,at.y,at.z,0,0);
        if(e instanceof OceanSharkEntity shark) shark.applyVariant(OceanSharkEntity.Variant.REEF_SHARK);
        if(e instanceof SixtySecondsNpcEntity npc) {npc.applyVariant(r.getInt("type")==56?SixtySecondsNpcEntity.Variant.SOLDIER:SixtySecondsNpcEntity.Variant.TRAVELER);npc.setBattleMob(true);}
        if(e instanceof OceanFaunaEntity fauna) fauna.applyVariant(switch(kind) {
            case "crab" -> OceanFaunaEntity.Variant.IRON_CRAB;
            case "clam" -> OceanFaunaEntity.Variant.NAUTILUS;
            case "jelly" -> OceanFaunaEntity.Variant.JELLYFISH;
            case "predator" -> OceanFaunaEntity.Variant.BARRACUDA;
            default -> OceanFaunaEntity.Variant.MANTA_RAY;
        });
        if(e instanceof SixtySecondsMonsterEntity mob) {mob.applyVariant(SixtySecondsMonsterEntity.Variant.SHAMBLER,1,1);mob.setBattleMob(true);}
        if(e instanceof Mob mob) {mob.setNoAi(!(mob instanceof OceanFaunaEntity));mob.setPersistenceRequired();}
        e.setNoGravity(true);EncounterState.mark(l,e);
        e.getPersistentData().putUUID(OceanEventDirector.EVENT,event);
        e.getPersistentData().putString("60sActorKind",kind);
        if(l.hasChunkAt(e.blockPosition()) && !SixtySecondsAreaLevels.isSafeZone(l,e.blockPosition()) && l.noCollision(e) && l.addFreshEntity(e)) {
            r.getCompound("entities").putUUID("actor/"+index,e.getUUID());return true;
        }
        return false;
    }

    public static void tick(ServerLevel l,UUID id,CompoundTag r,List<ServerPlayer> people,long now) {
        if(!net.exmo.sixty_seconds.SixtySeconds.isOcean(l)) return;
        var d=OceanEventDefinition.get(r.getInt("type"));
        if(!r.contains("gameplayVersion")) initialize(l,r,d);
        OceanEventObjectives.tick(l,id,r,people,now);
        OceanEventDirector.ensureNodes(l,id,r);
        int cursor=r.getInt("actorCursor");
        if(cursor<3) {
            String kind=actorKind(d.id(),cursor);
            if(d.id()==61 && cursor==2 && r.getInt("day")>=4 && EncounterState.rules(l).pve() && EncounterState.rules(l).ocean()
                    && Math.floorMod(r.getInt("seed"),2)==0) kind="reef_shark";
            if(kind.isEmpty()) r.putInt("actorCursor",3);
            else if(AiWorkBudget.take(l,TickWorkBudget.Work.SUMMON)) {
                if(spawnActor(l,id,r,cursor,kind)) {r.putInt("actorCursor",cursor+1);r.putInt("actorTries",0);}
                else {int tries=r.getInt("actorTries")+1;r.putInt("actorTries",tries);if(tries>=5) {r.putBoolean("partial",true);r.putInt("actorCursor",cursor+1);r.putInt("actorTries",0);}}
            }
        }
        // Civilian poses follow their vessel instead of remaining suspended at their spawn position.
        Entity boat=primary(l,r);
        tickScenario(l,r,people,now);
        OceanEventServices.tick(l,r,people,now);
        for(String key:r.getCompound("entities").getAllKeys()) {
            Entity e=l.getEntity(r.getCompound("entities").getUUID(key));
            if(e==null) continue;
            if(key.startsWith("npc/") && boat!=null && !e.isPassenger()) e.startRiding(boat,true);
            if(key.startsWith("actor/") && !(e instanceof OceanFaunaEntity)) moveActor(l,r,e,d.id(),now);
        }
        if(r.getBoolean("escortActive") && boat instanceof OceanEventVesselEntity vessel) {
            boolean nearby=people.stream().anyMatch(p->p.distanceToSqr(vessel)<24*24);
            if(r.getInt("type")==76) {
                var owner=r.hasUUID("towPlayer")?l.getPlayerByUUID(r.getUUID("towPlayer")):null;
                if(owner!=null && owner.getRootVehicle()!=owner && owner.distanceToSqr(vessel)<32*32) vessel.attachTow(owner.getRootVehicle());
            } else if(nearby && r.getBoolean("routeAvailable")) vessel.moveToward(destination(r),.065);
            if(vessel.position().distanceToSqr(destination(r))<9) {r.putBoolean("escortDone",true);r.putBoolean("escortActive",false);vessel.detachTow();}
        }
        if(d.id()==45 && r.getBoolean("combat") && boat instanceof OceanEventVesselEntity vessel) {
            if(vessel.engineHealth()>0) vessel.moveToward(destination(r),.045);
            if(vessel.position().distanceToSqr(destination(r))<9) {r.putBoolean("escaped",true);r.putBoolean("partial",true);r.putInt("waves",r.getInt("wave"));}
        }
        if((d.id()==39 || d.id()==40) && boat instanceof OceanEventVesselEntity vessel && !r.getBoolean("deviceStopped")) {
            double theta=(now-r.getLong("start"))*.0015;
            vessel.moveToward(Vec3.atCenterOf(center(r)).add(Math.cos(theta)*8,0,Math.sin(theta)*8),.035);
        }
        if(boat instanceof OceanEventVesselEntity vessel) vessel.setObjectiveState(r.getInt("step"),r.getInt("pressure"),r.getBoolean("deviceStopped"));
    }

    private static void tickScenario(ServerLevel l,CompoundTag r,List<ServerPlayer> people,long now) {
        int event=r.getInt("type");Entity main=primary(l,r);if(main==null) return;
        if(event==7 && !r.getBoolean("powered") && now%400==0) r.putInt("temperature",Math.min(8,r.getInt("temperature")+1));
        if(event==9 && !r.getBoolean("fixed") && main instanceof OceanEventVesselEntity vessel)
            vessel.setMechanismOffset((float)(Math.sin((now-r.getLong("start"))*.02)*.25));
        if(event==77 && r.getBoolean("containerMoving") && main instanceof OceanEventVesselEntity vessel) {
            Vec3 side=Vec3.atCenterOf(center(r)).add(10,0,0);vessel.moveToward(side,.08);
            if(vessel.position().distanceToSqr(side)<2) {r.putBoolean("laneOpen",true);r.putBoolean("containerMoving",false);}
        }
        if(event==15 && r.getBoolean("fixed") && main instanceof OceanEventVesselEntity vessel && !r.getBoolean("escortDone") && r.getBoolean("routeAvailable")) {
            vessel.moveToward(destination(r),.065);if(vessel.position().distanceToSqr(destination(r))<9) r.putBoolean("escortDone",true);
        }
        if(event==14 && !r.getBoolean("fixed") && now%40==0 && AiWorkBudget.take(l,TickWorkBudget.Work.PARTICLE_PACKET))
            l.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE,main.getX(),main.getY()+1,main.getZ(),4,.5,.2,.5,.02);
        if(event==39 && main instanceof OceanEventVesselEntity vessel)
            vessel.setMechanismOffset((float)Math.max(0,5-(now-r.getLong("start"))*.005));
        if((event==54 || event==48) && !r.getBoolean("deviceStopped") && !r.getBoolean("peace") && !r.getBoolean("mineSpent"))
            mineHazards(l,r,people,now,main);
        if(event==55 && !r.getBoolean("deviceStopped")) for(var p:people) if(p.distanceToSqr(main)<16*16) {
            String key="droneWarn/"+p.getUUID();
            if(!r.contains(key)) {r.putLong(key,now+160);p.displayClientMessage(Component.translatable("sea.play.drone_warning"),true);}
            else if(now>=r.getLong(key) && r.getInt("droneShots")<3 && now%100==0) {
                r.putInt("droneShots",r.getInt("droneShots")+1);SixtySecondsHealthSystem.applyNpcInjury(p,3);
            }
        }
        if(event==51 && now%100==0) for(String key:r.getCompound("entities").getAllKeys()) if(key.startsWith("actor/")) {
            var actor=l.getEntity(r.getCompound("entities").getUUID(key));
                if(actor!=null) for(var p:people) if(p.distanceToSqr(actor)<4) SixtySecondsHealthSystem.applyInjury(p,null,3);
        }
        if(event==57 && r.getBoolean("cageReleased") && !r.getBoolean("fixed")) r.putBoolean("partial",true);
        if((event==49 || event==56) && r.getBoolean("rescueReleased")) {
            int present=0,safe=0;
            for(String key:r.getCompound("entities").getAllKeys()) if(key.startsWith("actor/")) {
                Entity actor=l.getEntity(r.getCompound("entities").getUUID(key));
                if(actor!=null && actor.getPersistentData().getString("60sActorKind").equals("hostage")) {present++;if(actor.position().distanceToSqr(destination(r))<9) safe++;}
            }
            r.putBoolean("hostageSafe",present>0 && safe==present);
        }
        if(event==7 && r.getInt("temperature")>=7) r.putBoolean("partial",true);
        if(event==4 && !r.getBoolean("fixed") && now-r.getLong("start")>1200) r.putBoolean("partial",true);
    }
    private static void mineHazards(ServerLevel l,CompoundTag r,List<ServerPlayer> people,long now,Entity main) {
        var mines=new ArrayList<Entity>();
        if(r.getInt("type")==54) mines.add(main);
        else for(String key:r.getCompound("entities").getAllKeys()) {
            var e=l.getEntity(r.getCompound("entities").getUUID(key));
            if(e instanceof OceanEventVesselEntity vessel && vessel.sceneKind()==OceanSceneKind.MINE) mines.add(vessel);
        }
        for(var mine:mines) {
            String spent="mineSpent/"+mine.getUUID();if(r.getBoolean(spent)) continue;
            for(var player:people) if(player.distanceToSqr(mine)<25) {
                String warning="mineWarning/"+mine.getUUID()+"/"+player.getUUID();
                if(!r.contains(warning)) {r.putLong(warning,now+100);player.displayClientMessage(Component.translatable("sea.play.mine_warning"),true);}
                else if(now>=r.getLong(warning) && player.distanceToSqr(mine)<9) {
                    r.putBoolean(spent,true);
                    for(var nearby:people) if(nearby.distanceToSqr(mine)<9) {
                        String damage="mineDamage/"+nearby.getUUID();int left=Math.max(0,8-r.getInt(damage));
                        if(left>0) r.putInt(damage,r.getInt(damage)+SixtySecondsHealthSystem.applyEnvironmentalInjury(nearby,8,left));
                    }
                    if(AiWorkBudget.take(l,TickWorkBudget.Work.PARTICLE_PACKET)) l.sendParticles(net.minecraft.core.particles.ParticleTypes.SPLASH,mine.getX(),mine.getY()+1,mine.getZ(),8,.5,.4,.5,.1);
                    mine.getPersistentData().putBoolean("60sDeviceStopped",true);break;
                }
            }
        }
    }

    private static void moveActor(ServerLevel l,CompoundTag r,Entity e,int event,long now) {
        String kind=e.getPersistentData().getString("60sActorKind");
        double phase=now*.009+e.getId()*1.7;
        Vec3 base=Vec3.atCenterOf(event==70?OceanEventObjectives.cargoPosition(r):center(r));
        Vec3 target=base.add(Math.cos(phase)*8,kind.equals("bird")?4:kind.equals("crab")||kind.equals("clam")?-.6:-1.5,Math.sin(phase)*8);
        if(kind.equals("hostage")) target=r.getBoolean("rescueReleased")?destination(r).add(0,.8,0):base.add(0,.8,0);
        if(kind.equals("animal") && r.getBoolean("baitPlaced")) target=destination(r);
        if(kind.equals("bird") && r.getBoolean("baitPlaced")) target=destination(r).add(0,.8,0);
        if(kind.equals("crab") && r.getBoolean("baitPlaced")) target=base.add(10,0,10);
        if(event==57 && !r.getBoolean("cageReleased")) target=base.add(0,-.5,0);
        if(event==57 && r.getBoolean("cageReleased")) target=destination(r).add(0,-1,0);
        if(event==62) target=base.add(((now-r.getLong("start"))%1000)*.025-10,-1,Math.sin(phase)*2);
        if(kind.equals("clam")) target=base.add(5,-.5,-3);
        if(event==68) {
            boolean window=OceanEventObjectives.recoveryWindow(now-r.getLong("start"));
            target=base.add(window?14+Math.cos(phase)*3:Math.cos(phase)*4,-2,Math.sin(phase)*4);
        }
        if((kind.equals("predator") || kind.equals("reef_shark")) && now%100==0) {
            if(event==68 && !OceanEventObjectives.recoveryWindow(now-r.getLong("start"))) {
                for(String key:r.getCompound("entities").getAllKeys()) if(key.startsWith("actor/")) {
                    var other=l.getEntity(r.getCompound("entities").getUUID(key));
                    if(other instanceof LivingEntity living && living!=e && e.distanceToSqr(other)<25) {living.hurt(e.damageSources().generic(),2);break;}
                }
            } else if(event!=68) for(var p:l.players()) if(p.isInWater() && p.distanceToSqr(e)<4 && SixtySecondsMonsterEntity.isValidPrey(p)) SixtySecondsHealthSystem.applyInjury(p,null,4);
        }
        Vec3 delta=target.subtract(e.position());
        double speed=kind.equals("bird")?.20:kind.equals("clam")?.01:.07;
        if(delta.lengthSqr()>.1 && l.hasChunkAt(BlockPos.containing(target))) {
            Vec3 step=delta.normalize().scale(Math.min(speed*20,delta.length()));
            if(l.noCollision(e,e.getBoundingBox().move(step))) {e.move(MoverType.SELF,step);e.setYRot((float)(Math.toDegrees(Math.atan2(step.z,step.x))-90));}
        }
        if(kind.equals("animal") && e.position().distanceToSqr(destination(r))<9) r.putBoolean("animalSafe",true);
        if(kind.equals("crab") && r.getBoolean("baitPlaced") && e.position().distanceToSqr(target)<4) r.putBoolean("crabsCleared",true);
    }

    public static Component detail(ServerLevel l,ServerPlayer p,CompoundTag r,OceanEventDefinition d) {
        var op=d.steps().get(Math.min(r.getInt("step"),d.steps().size()-1)).operation();
        int code=Math.floorMod(r.getInt("seed")+r.getInt("step")*7,3)+1;
        var message=Component.translatable("sea.play.state",r.getInt("pressure"),r.getInt("energy"),code);
        if(MOVING.contains(d.id())) message.append("\n").append(Component.translatable("sea.play.destination",node(r,2).getX(),node(r,2).getZ()));
        if(op==OceanEventDefinition.Operation.TRADE && d.id()!=25 && d.id()!=28) for(int i=0;i<3;i++) message.append("\n").append(Component.translatable("sea.play.offer",i+1,offer(r,i).getDescription().copy().append(" ×"+tradeQuantity(r,i)),price(p,r,i),tradeCurrency(d).getDescription(),r.getInt("stock"+i)));
        if(op==OceanEventDefinition.Operation.SORT) message.append("\n").append(Component.translatable("sea.play.safe_sample",Math.floorMod(r.getInt("seed"),3)+1));
        if(REPAIR_SERVICE.contains(d.id())) {var vehicle=vehicle(l,p);message.append("\n").append(Component.translatable("sea.play.repair_quote",vehicle==null?0:Math.max(0,vehicle.maxVehicleHealth()-vehicle.vehicleHealth())));}
        if(d.id()==28) message.append("\n").append(Component.translatable("sea.play.auction",2+Math.floorMod(r.getInt("seed"),4),7));
        if(d.id()==99) message.append("\n").append(Component.translatable("sea.branch.distress_hint"));
        if(d.id()==49 && !r.getBoolean("guardsCleared")) message.append("\n").append(Component.translatable("sea.play.hostage_guards"));
        if(d.id()==45) message.append("\n").append(Component.translatable("sea.play.transport"));
        if(d.id()==50) message.append("\n").append(Component.translatable("sea.play.deceptive_route",node(r,1).getX(),node(r,1).getZ()));
        if(Set.of(18,34).contains(d.id())) message.append("\n").append(Component.translatable("sea.play.pressure",r.getInt("pressure")));
        if(Set.of(64,65).contains(d.id())) message.append("\n").append(Component.translatable("sea.play.bait"));
        if(d.id()==17) message.append("\n").append(Component.translatable("sea.play.animal_food"));
        if(!r.getBoolean("routeAvailable") && MOVING.contains(d.id())) message.append("\n").append(Component.translatable("sea.play.route_blocked"));
        message.append("\n").append(OceanEventServices.detail(l,p,r,d));
        message.append("\n").append(OceanEventObjectives.detail(r));
        return message;
    }

    public static int price(ServerPlayer p,CompoundTag r,int offer) {
        int reputation=OceanEventDirector.ledger(p.serverLevel(),p).getInt("reputation");
        return Math.max(1,2+offer+(r.getInt("type")==28?Math.floorMod(r.getInt("seed"),4):0)-Math.min(2,reputation/3));
    }
    public static Item offer(int event,int choice) {
        if(event==28) return choice==0?ModItems.SIXTY_SECONDS_SCRAP:choice==1?Items.COPPER_INGOT:Items.IRON_NUGGET;
        if(event==21 || event==23) return choice==0?ModItems.SIXTY_SECONDS_FUEL_CAN:choice==1?ModItems.SIXTY_SECONDS_CHARCOAL_FILTER:ModItems.SIXTY_SECONDS_SMALL_REPAIR_KIT;
        if(event==25) return choice==0?ModItems.SIXTY_SECONDS_BANDAGE:choice==1?ModItems.SIXTY_SECONDS_WATER_SMALL:ModItems.SIXTY_SECONDS_CANNED_FOOD;
        if(event==26) return ModItems.SIXTY_SECONDS_WATER_SMALL;
        return choice==0?ModItems.SIXTY_SECONDS_CANNED_FOOD:choice==1?ModItems.SIXTY_SECONDS_BANDAGE:ModItems.SIXTY_SECONDS_WATER_SMALL;
    }
    public static Item offer(CompoundTag r,int choice) {return offer(r.getInt("type"),Math.floorMod(choice+r.getInt("seed"),3));}
    public static int tradeQuantity(CompoundTag r,int choice) {return r.getInt("type")==28?2+Math.floorMod(r.getInt("seed")+choice*31,6):r.getInt("type")==26?2:1;}
    public static Item tradeCurrency(OceanEventDefinition d) {
        return d.steps().stream().filter(s->s.operation()==OceanEventDefinition.Operation.TRADE).findFirst().map(s->s.item().isEmpty()?ModItems.SIXTY_SECONDS_SCRAP:item(s.item())).orElse(ModItems.SIXTY_SECONDS_SCRAP);
    }

    public static Result begin(ServerLevel l,ServerPlayer p,CompoundTag r,OceanEventDefinition d,OceanEventDefinition.Step step,int choice,long now) {
        var op=step.operation();
        if(choice<0 || choice>2) return Result.REJECT;
        var service=OceanEventServices.begin(l,p,r,d,step,choice,now);
        if(service!=Result.CONTINUE) return service;
        var objective=OceanEventObjectives.begin(l,p,r,d,step,choice,now);
        if(objective!=Result.CONTINUE) return objective;
        if(op==OceanEventDefinition.Operation.COMBAT && !EncounterState.rules(l).pve()) return Result.REJECT;
        if(op==OceanEventDefinition.Operation.NEGOTIATE && (d.id()==56 || d.id()==60) && choice==1) {
            r.putBoolean("peace",true);r.putBoolean("rescueReleased",true);r.putInt("step",d.steps().size());return Result.HANDLED;
        }
        if(d.id()==77 && op==OceanEventDefinition.Operation.NAVIGATE && !r.getBoolean("laneOpen")) return Result.REJECT;
        if(d.id()==13 && op==OceanEventDefinition.Operation.RESCUE && !r.getBoolean("escortDone")) {
            if(choice==1 || !r.getBoolean("routeAvailable")) {r.putBoolean("partial",true);return Result.CONTINUE;}
            r.putBoolean("escortActive",true);p.displayClientMessage(Component.translatable("sea.play.escort_started"),false);return Result.REJECT;
        }
        if(d.id()==65 && op==OceanEventDefinition.Operation.RESCUE && !r.getBoolean("crabsCleared")) {
            if(choice==1 || r.getBoolean("partial")) {r.putBoolean("partial",true);return Result.CONTINUE;}
            if(!r.getBoolean("baitPlaced") && (consume(p,Items.WHEAT_SEEDS,1) || consume(p,ModItems.SIXTY_SECONDS_WATER_SMALL,1))) {r.putBoolean("baitPlaced",true);r.putBoolean("baitPaid",true);}
            p.displayClientMessage(Component.translatable("sea.play.bait"),false);return Result.REJECT;
        }
        if(d.id()==57 && op==OceanEventDefinition.Operation.RESCUE) r.putBoolean("cageReleased",true);
        if(d.id()==49 && op==OceanEventDefinition.Operation.NEGOTIATE) {
            if(choice==1 && !r.getBoolean("ransomPaid")) {
                if(!consume(p,ModItems.SIXTY_SECONDS_CANNED_FOOD,2)) {p.displayClientMessage(Component.translatable("sea.ui.need_food"),true);return Result.REJECT;}
                r.putBoolean("ransomPaid",true);r.putBoolean("guardsCleared",true);r.putBoolean("peace",true);return Result.CONTINUE;
            }
            if(!r.getBoolean("guardsCleared")) {
                r.putBoolean("guardCombat",true);r.putBoolean("combat",true);r.putInt("waves",1);r.putLong("nextWave",now+100);return Result.HANDLED;
            }
        }
        if(d.id()==49 && op==OceanEventDefinition.Operation.RESCUE && !r.getBoolean("hostageSafe")) {
            if(!r.getBoolean("guardsCleared")) return Result.REJECT;
            if(!r.getBoolean("routeAvailable") || r.getBoolean("partial") && r.getInt("actorCursor")>=3 && !r.getCompound("entities").hasUUID("actor/0")) {r.putBoolean("partial",true);return Result.CONTINUE;}
            r.putBoolean("rescueReleased",true);p.displayClientMessage(Component.translatable("sea.play.escort_started"),false);return Result.REJECT;
        }
        if(op==OceanEventDefinition.Operation.COMBAT && d.id()==45 && primary(l,r) instanceof OceanEventVesselEntity transport) transport.setRaider(true);
        if(op==OceanEventDefinition.Operation.NEGOTIATE && d.id()==47) r.putBoolean("rivalryAccepted",choice==0);
        if(op==OceanEventDefinition.Operation.TRADE) {
            if(r.getInt("stock"+choice)<=0) return Result.REJECT;
            if(!consume(p,tradeCurrency(d),price(p,r,choice))) {p.displayClientMessage(Component.translatable("sea.ui.missing"),true);return Result.REJECT;}
            r.putInt("stock"+choice,r.getInt("stock"+choice)-1);
            give(p,new ItemStack(offer(r,choice),tradeQuantity(r,choice)));
            r.putInt("tradeChoice",choice);r.putInt("tradeCount",r.getInt("tradeCount")+1);
            if(d.id()!=23 || r.getInt("tradeCount")>=3) r.putInt("step",r.getInt("step")+1);
            return Result.HANDLED;
        }
        if(op==OceanEventDefinition.Operation.REPAIR && d.id()==22) {
            var vehicle=vehicle(l,p);int missing=vehicle==null?0:Math.max(0,vehicle.maxVehicleHealth()-vehicle.vehicleHealth());
            if(missing==0) {r.putBoolean("partial",true);r.putInt("step",r.getInt("step")+1);return Result.HANDLED;}
            int repaired=Math.min(24,missing),cost=Math.max(1,(repaired+7)/8);
            if(!consume(p,ModItems.SIXTY_SECONDS_SCRAP,cost)) return Result.REJECT;
            vehicle.setVehicleHealth(vehicle.vehicleHealth()+repaired);r.putBoolean("servicePaid",true);r.putInt("step",r.getInt("step")+1);return Result.HANDLED;
        }
        if(op==OceanEventDefinition.Operation.ESCORT) {
            if(choice==1 || !r.getBoolean("routeAvailable")) {r.putBoolean("partial",true);return Result.CONTINUE;}
            if(!r.getBoolean("escortDone") && !r.getBoolean("animalSafe")) {
                r.putBoolean("escortActive",true);r.putBoolean("baitPlaced",true);r.putBoolean("rescueReleased",true);
                if(d.id()==76 && p.getRootVehicle()==p) {p.displayClientMessage(Component.translatable("sea.play.tow_boat"),true);return Result.REJECT;}
                if(d.id()==76) r.putUUID("towPlayer",p.getUUID());
                p.displayClientMessage(Component.translatable("sea.play.escort_started"),false);return Result.REJECT;
            }
        }
        if(op==OceanEventDefinition.Operation.VALVE && SEQUENCED.contains(d.id()) && d.id()!=99) {
            if(choice!=Math.floorMod(r.getInt("seed")+r.getInt("step")*7,3)) {p.displayClientMessage(Component.translatable("sea.ui.wrong_code"),true);return Result.REJECT;}
        }
        if(op==OceanEventDefinition.Operation.POWER && r.getInt("energy")<=0) {r.putBoolean("partial",true);return Result.REJECT;}
        if(op==OceanEventDefinition.Operation.NAVIGATE && d.id()==80 && !r.getBoolean("courseDone") && !r.getBoolean("courseUnavailable")) {
            if(!r.contains("trialAt")) {r.putLong("trialAt",now);p.displayClientMessage(Component.translatable("sea.play.trial"),false);return Result.REJECT;}
            if(now-r.getLong("trialAt")<100 || p.getRootVehicle()==p || p.getRootVehicle().getDeltaMovement().horizontalDistanceSqr()>.12) return Result.REJECT;
        }
        if(op==OceanEventDefinition.Operation.RESCUE && d.id()==17 && !r.getBoolean("animalSafe")) {
            if(choice==1) {r.putBoolean("partial",true);return Result.CONTINUE;}
            if(!r.getBoolean("baitPlaced") && !consume(p,Items.SEAGRASS,1) && !consume(p,ModItems.SIXTY_SECONDS_CANNED_FOOD,1)) {p.displayClientMessage(Component.translatable("sea.play.animal_food"),true);return Result.REJECT;}
            r.putBoolean("baitPlaced",true);p.displayClientMessage(Component.translatable("sea.play.escort_started"),false);return Result.REJECT;
        }
        if(op==OceanEventDefinition.Operation.SORT) {
            r.putInt("sample",choice);
            if(choice!=Math.floorMod(r.getInt("seed"),3)) r.putBoolean("partial",true);
        }
        if(op==OceanEventDefinition.Operation.OBSERVE && (d.id()==64 || d.id()==65) && choice==1) {
            if(consume(p,Items.WHEAT_SEEDS,1)) {r.putBoolean("baitPlaced",true);if(d.id()==65) r.putBoolean("baitPaid",true);}else r.putBoolean("partial",true);
        }
        if(op==OceanEventDefinition.Operation.CHOOSE && d.id()==40 && choice==1 && r.getInt("day")>=4 && EncounterState.rules(l).pve()) {
            r.putBoolean("combat",true);r.putLong("nextWave",now+200);return Result.HANDLED;
        }
        if(op==OceanEventDefinition.Operation.CHOOSE && d.id()==67 && choice==1) {
            r.putBoolean("bossRequested",true);r.putBoolean("combat",true);return Result.HANDLED;
        }
        if((op==OceanEventDefinition.Operation.NAVIGATE && d.id()==48 || op==OceanEventDefinition.Operation.CHOOSE && d.id()==58) && choice==1) {
            r.putBoolean("partial",true);r.putInt("step",d.steps().size());return Result.HANDLED;
        }
        if(op==OceanEventDefinition.Operation.SALVAGE && d.id()==65 && !r.getBoolean("baitPlaced") && !r.getBoolean("partial")) {
            if(consume(p,Items.WHEAT_SEEDS,1)) r.putBoolean("baitPlaced",true); else r.putBoolean("partial",true);
        }
        if(op==OceanEventDefinition.Operation.COMBAT && d.id()==49) return Result.REJECT;
        return Result.CONTINUE;
    }

    public static void complete(ServerLevel l,ServerPlayer p,CompoundTag r,OceanEventDefinition d,OceanEventDefinition.Step step,long now) {
        OceanEventObjectives.complete(l,p,r,d,step,now);
        OceanEventServices.complete(l,p,r,d,step,now);
        switch(step.operation()) {
            case INSPECT,OBSERVE -> r.putBoolean("inspected",true);
            case POWER -> {r.putInt("energy",Math.max(0,r.getInt("energy")-1));r.putInt("temperature",Math.max(0,r.getInt("temperature")-3));r.putBoolean("powered",true);}
            case VALVE -> {r.putInt("pressure",Math.max(0,r.getInt("pressure")-1));r.putBoolean("fixed",true);}
            case REPAIR -> {r.putBoolean("fixed",true);r.putBoolean("deviceStopped",true);}
            case SORT -> r.putBoolean("sorted",true);
            case SALVAGE -> {r.putInt("salvaged",r.getInt("salvaged")+1);if(!r.getBoolean("fixed") && Set.of(4,9).contains(d.id())) r.putBoolean("partial",true);}
            case SHUTDOWN -> {r.putBoolean("deviceStopped",true);r.putBoolean("weatherStopped",true);}
            case RESCUE -> {r.putBoolean("rescueReleased",true);r.putBoolean("fixed",true);}
            case TRACE -> {if(d.id()==50) r.putBoolean("deceptionFound",true);}
            default -> {}
        }
        if((d.id()==95 || d.id()==97) && step.operation()==OceanEventDefinition.Operation.VALVE) r.putInt("controls",r.getInt("controls")+1);
        if(step.operation()==OceanEventDefinition.Operation.DECODE && Set.of(5,35,52,54,55,78,95,98,99).contains(d.id())) {
            r.putBoolean("unlocked",true);if(d.id()==54) r.putBoolean("deviceStopped",true);
        }
        Entity main=primary(l,r);
        // Different mechanisms have visible, saved consequences in the world.
        if(main instanceof OceanEventVesselEntity vessel) {
            if(Set.of(3,4,9,37,77).contains(d.id()) && (step.operation()==OceanEventDefinition.Operation.VALVE || step.operation()==OceanEventDefinition.Operation.REPAIR)) {
                vessel.setMechanismOffset(d.id()==4||d.id()==37?1.8F:d.id()==9?.8F:2.5F);
                if(d.id()==77) r.putBoolean("containerMoving",true);
            }
            if(d.id()==76 && r.getBoolean("escortDone")) vessel.detachTow();
        }
        if(step.operation()==OceanEventDefinition.Operation.RESCUE && !r.getBoolean("rescueRecorded")) {
            r.putBoolean("rescueRecorded",true);
            for(String key:r.getCompound("teams").getAllKeys()) {
                var ledger=OceanEventDirector.ledger(l,key);
                ledger.putInt("rescues",ledger.getInt("rescues")+1);ledger.putInt("reputation",ledger.getInt("reputation")+1);
                ledger.putInt("rescuedIdentity",r.getInt("identity"));
            }
        }
    }

    public static SixtySecondsVehicleEntity vehicle(ServerLevel l,ServerPlayer p) {
        return l.getEntitiesOfClass(SixtySecondsVehicleEntity.class,p.getBoundingBox().inflate(24),v->!(v instanceof SixtySecondsRvEntity rv)||rv.canUse(p))
                .stream().min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
    }
    static int restoreStat(int current,int maximum,int amount) {
        return Math.max(current,(int)Math.min(maximum,(long)current+Math.max(0,amount)));
    }
    private static void heal(ServerPlayer p,int amount) {
        var stats=SixtySecondsStatsComponent.KEY.get(p);
        if(!stats.downed && !stats.monster) {stats.health=restoreStat(stats.health,stats.healthMax,amount);stats.pollution=Math.max(0,stats.pollution-3);stats.sync();}
    }

    public static void reward(ServerLevel l,ServerPlayer p,CompoundTag r,OceanEventDefinition d) {
        int quality=r.getBoolean("partial")?1:Math.max(1,r.getInt("salvaged")+1);
        if(REPAIR_SERVICE.contains(d.id()) && d.id()!=33 && !r.getBoolean("partial") && !r.getBoolean("servicePaid") && !(d.id()==12 && r.getInt("choice")==1)) {
            var vehicle=vehicle(l,p);
            if(vehicle!=null) vehicle.setVehicleHealth(Math.min(vehicle.maxVehicleHealth(),vehicle.vehicleHealth()+Math.min(20,quality*8)));
        }
        if(MEDICAL_SERVICE.contains(d.id()) && d.id()!=25 && !r.getBoolean("partial")) heal(p,quality*5);
        if(d.id()==29) {var ledger=OceanEventDirector.ledger(l,OceanEventDirector.teamKey(p));ledger.putInt("repaid",Math.min(ledger.getInt("rescues"),ledger.getInt("repaid")+1));}
        if(!r.getBoolean("partial") && Set.of(5,8,46,90).contains(d.id()) && Math.floorMod(r.getInt("seed"),4)==0)
            give(p,new ItemStack(ModItems.SIXTY_SECONDS_BLUEPRINT));
        boolean forecast=d.id()==31 || d.id()==39 && r.getInt("choice")==0 || d.id()==24 && r.getInt("tradeChoice")==1;
        if(forecast) {
            var source=EncounterState.source(l);int tomorrow=EncounterState.data(l).dayNumber+1;
            if(!SixtySecondsEventSystem.hasDecision(source,tomorrow)) {
                var pool=SixtySecondsEventSystem.FORECASTABLE_TYPES;
                SixtySecondsEventSystem.scheduleForDay(source,tomorrow,source.getRandom().nextDouble()>=SixtySecondsDifficulty.clearWeatherChance(SixtySecondsDifficulty.get(source))?pool[source.getRandom().nextInt(pool.length)]:null);
            }
            String key=SixtySecondsEventSystem.getScheduledEventKey(source,tomorrow);
            p.displayClientMessage(Component.translatable("sea.play.forecast",Component.translatable(key==null?"sea.play.clear_forecast":key)),false);
        } else if(INFORMATION.contains(d.id()) && r.getBoolean("hasInformation")) {
            BlockPos target=BlockPos.of(r.getLong("informationTarget"));
            var paper=new ItemStack(Items.PAPER);
            paper.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,Component.translatable("sea.play.chart",target.getX(),target.getZ()));
            give(p,paper);p.displayClientMessage(Component.translatable("sea.play.chart",target.getX(),target.getZ()),false);
        }
        if(!r.getBoolean("partial")) {
            var island=net.exmo.sixty_seconds.island.SixtySecondsIslands.islandList(l).stream()
                    .filter(i->i.type!=null && i.distSqr(p.getX(),p.getZ())<768*768)
                    .min(java.util.Comparator.comparingDouble(i->i.distSqr(p.getX(),p.getZ()))).orElse(null);
            if(island!=null) {
                Item regional=switch(island.type) {
                    case CORAL,QUARANTINE,QUARANTINE_SHIP,NUCLEAR->ModItems.FILTER_MEMBRANE.get();
                    case SALT_DOCK->ModItems.MARINE_HULL_PATCH.get();
                    case WIND_FARM,OIL->ModItems.SIXTY_SECONDS_ELECTRONICS;
                    default->Items.AIR;
                };
                if(regional!=Items.AIR) give(p,new ItemStack(regional,1));
            }
        }
        Item reward;
        if(d.category()==6) reward=d.id()==66?item("sixty_seconds:filter_membrane"):d.id()==65?item("sixty_seconds:shell_flake"):Items.COD;
        else if(d.id()==26 || d.id()==36) reward=ModItems.SIXTY_SECONDS_WATER_SMALL;
        else if(d.id()==10) reward=r.getInt("choice")==0?Items.WHEAT_SEEDS:Items.CARROT;
        else if(d.id()==6 || d.id()==7) reward=r.getInt("choice")==0?ModItems.SIXTY_SECONDS_CANNED_FOOD:ModItems.SIXTY_SECONDS_BANDAGE;
        else if(d.id()==11) reward=switch(Math.floorMod(r.getInt("identity"),3)) {case 0 -> Items.COD;case 1 -> ModItems.SIXTY_SECONDS_MEDICINE;default -> ModItems.SIXTY_SECONDS_ELECTRONICS;};
        else if(d.id()==16 || d.category()==1) reward=ModItems.SIXTY_SECONDS_BANDAGE;
        else reward=switch(d.reward()) {
            case "electronics"->ModItems.SIXTY_SECONDS_ELECTRONICS;
            case "medical"->ModItems.SIXTY_SECONDS_BANDAGE;
            case "food"->Items.COD;
            case "supplies"->Math.floorMod(r.getInt("seed"),2)==0?ModItems.SIXTY_SECONDS_CANNED_FOOD:ModItems.SIXTY_SECONDS_WATER_SMALL;
            default->ModItems.SIXTY_SECONDS_SCRAP;
        };
        if(reward==Items.AIR) reward=ModItems.SIXTY_SECONDS_SCRAP;
        give(p,new ItemStack(reward,Math.min(10,quality+d.danger()+OceanEventObjectives.extraReward(r,OceanEventDirector.teamKey(p)))));
    }

    public static void tickBoss(ServerLevel l,UUID id,CompoundTag r) {
        if(r.getBoolean("bossDefeated")) {r.putBoolean("combat",false);r.putInt("step",r.getInt("step")+1);return;}
        if(r.hasUUID("objectiveBoss")) {
            var e=l.getEntity(r.getUUID("objectiveBoss"));
            if(e!=null && !e.isAlive()) {r.putBoolean("combat",false);r.putInt("step",r.getInt("step")+1);}
            return; // An unloaded UUID is not a defeated boss and never creates another one.
        }
        if(r.getInt("bossTries")>=8) {r.putBoolean("partial",true);r.putBoolean("combat",false);r.putInt("step",r.getInt("step")+1);return;}
        if(!AiWorkBudget.take(l,TickWorkBudget.Work.SUMMON)) return;
        r.putInt("bossTries",r.getInt("bossTries")+1);
        if(!EncounterState.rules(l).pve() || !EncounterState.rules(l).ocean() || !OceanPopulation.loadedBosses(l).isEmpty()) {r.putInt("bossTries",8);return;}
        var book=EncounterState.book(l);String key="water/"+l.dimension().location();int day=EncounterState.data(l).dayNumber;
        int used=OceanCreatureSpawner.usedToday(book,key,day,l.getGameTime());if(used<0) {r.putInt("bossTries",8);return;}
        var boss=ModEntities.OCEAN_SEA_MONSTER.create(l);if(boss==null) return;
        boss.applyVariant(OceanSeaMonsterEntity.Variant.KRAKEN,1);
        double a=r.getInt("bossTries")*Math.PI/4;
        var at=Vec3.atCenterOf(center(r)).add(Math.cos(a)*40,-boss.getBbHeight()-2,Math.sin(a)*40);boss.setPos(at);
        var box=boss.getBoundingBox();
        if(!l.hasChunksAt(BlockPos.containing(box.minX,box.minY,box.minZ),BlockPos.containing(box.maxX,box.maxY,box.maxZ))
                || !l.noCollision(boss) || !l.getFluidState(BlockPos.containing(at)).is(FluidTags.WATER)
                || net.exmo.sixty_seconds.island.IslandEncounters.protectedWater(l,boss.blockPosition())
                || l.players().stream().anyMatch(p->box.distanceToSqr(p.position())<64)) return;
        for(double x:new double[]{box.minX,box.maxX}) for(double z:new double[]{box.minZ,box.maxZ})
            if(!l.getFluidState(BlockPos.containing(x,box.minY,z)).is(FluidTags.WATER)
                    || !l.getFluidState(BlockPos.containing(x,box.maxY,z)).is(FluidTags.WATER)) return;
        int exits=0;
        for(var direction:net.minecraft.core.Direction.Plane.HORIZONTAL) if(l.noCollision(boss,box.move(direction.getStepX()*3,0,direction.getStepZ()*3))) exits++;
        if(exits<2) return;
        boss.getPersistentData().putUUID(OceanEventDirector.EVENT,id);EncounterState.mark(l,boss);
        if(l.addFreshEntity(boss)) {
            r.putUUID("objectiveBoss",boss.getUUID());r.getCompound("entities").putUUID("boss/"+boss.getUUID(),boss.getUUID());
            book.putInt(key,used+1);book.putInt(key+"/day",day);book.putLong(key+"/last",l.getGameTime());
        }
    }
}
