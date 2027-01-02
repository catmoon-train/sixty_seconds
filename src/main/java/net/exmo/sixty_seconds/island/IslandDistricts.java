package net.exmo.sixty_seconds.island;

import com.google.gson.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.IntBinaryOperator;

/** Area-scaled, ecology-specific districts. Each occurrence has an independent persistent slot. */
final class IslandDistricts {
    record Definition(String key,int template,String kind,Set<SixtySecondsIsland.Type> types,int width,int depth,int height) {}
    private static final List<Definition> DEFINITIONS=read();
    static List<Definition> definitions() {return DEFINITIONS;}
    static Definition definition(int template) {
        return DEFINITIONS.stream().filter(d->d.template==template).findFirst().orElse(null);
    }
    static boolean harbour(RuinPlan plan) {return plan.template()>=60000 && plan.template()<60100;}
    private static List<Definition> read() {
        {
            var out=new ArrayList<Definition>();
            for(var element:OceanBlueprintResources.json("island_blueprints/expansion.json").getAsJsonArray()) {
                var o=element.getAsJsonObject();var types=EnumSet.noneOf(SixtySecondsIsland.Type.class);
                for(var t:o.getAsJsonArray("types")) types.add(SixtySecondsIsland.Type.valueOf(t.getAsString()));
                out.add(new Definition(o.get("key").getAsString(),o.get("template").getAsInt(),o.get("kind").getAsString(),
                        Set.copyOf(types),o.get("width").getAsInt(),o.get("depth").getAsInt(),o.get("height").getAsInt()));
            }
            return List.copyOf(out);
        }
    }
    static int target(int radius,boolean mega) {
        if(radius<(mega?280:100)) return 0;
        return Math.max(1,(int)Math.floor(Math.PI*radius*(double)radius/(mega?1_100_000:115_000)));
    }
    static int cityTarget(int radius) {
        if(radius<100) return 0;
        return Math.max(1,(int)Math.floor(Math.PI*radius*(double)radius/55_000));
    }
    /** Flooded major campuses retain their rooms and waterlogged circulation. */
    static RuinPlan seabed(OceanSeabedRuins.Placement site,Rotation rotation,OceanGeneration world) {
        var type=switch(site.habitat) {
            case CORAL_FIELD,SPONGE_BED,PRISMARINE_FIELD -> SixtySecondsIsland.Type.CORAL;
            case HYDRO_VENT,LAVA_SEEP,TUBE_WORM_FIELD -> SixtySecondsIsland.Type.VOLCANIC;
            case CRYSTAL_BED -> SixtySecondsIsland.Type.CRYSTAL;
            case SCULK_ABYSS,TRENCH -> SixtySecondsIsland.Type.ABYSS;
            case ICEFLOOR -> SixtySecondsIsland.Type.FROST;
            case MUD_FLAT,KELP_FOREST,SUNKEN_FOREST -> SixtySecondsIsland.Type.MARSH;
            default -> SixtySecondsIsland.Type.SUNKEN_CITY;
        };
        var pool=DEFINITIONS.stream().filter(d->d.kind.equals("large") && d.types.contains(type)).toList();
        if(pool.isEmpty()) return null;
        var d=pool.get(Math.floorMod(site.seed,pool.size()));
        var layout=IslandBlueprints.load(d.key,true);
        if(!OceanRuinPlanner.clearSite(layout.bounds(site.centerX,site.centerZ,rotation),world)) return null;
        return layout.fit(RuinPlan.SiteKey.seabed(site.centerX,site.centerZ),d.template,site.seed,rotation,
                site.centerX,site.centerZ,(x,z)->OceanSeabedTerrain.topAt(world,x,z),world.seaY());
    }
    static void populate(SixtySecondsIsland island,OceanGeneration world,IntBinaryOperator terrain,List<RuinPlan> plans) {
        if(world.version()<11) return;
        reserveHarbours(island,world,terrain,plans);
        if(island.isEvacuation || island.type==SixtySecondsIsland.Type.EVACUATION) return;
        for(boolean mega:new boolean[]{true,false}) {
            var pool=DEFINITIONS.stream().filter(d->d.kind.equals(mega?"mega":"large")
                    && d.types.contains(island.type==null?SixtySecondsIsland.Type.TROPICAL:island.type)).toList();
            if(pool.isEmpty()) continue;
            int wanted=mega?(world.version()<13 && island.radius<440?0:target(island.radius,true)):island.type==SixtySecondsIsland.Type.SUNKEN_CITY
                    ?cityTarget(island.radius):target(island.radius,false);
            for(int slot=0;slot<wanted;slot++) {
                int persistentSlot=(mega?200_000:100_000)+slot;
                if(plans.stream().anyMatch(p->p.siteKey().slot()==persistentSlot)) continue;
                long seed=OceanGeneration.mix(island.seed^persistentSlot);
                // Walk the entire compatible pool before repeating a building type on a large island.
                int first=Math.floorMod(OceanGeneration.mix(island.seed^(mega?0x4d454741L:0x4c41524745L)),pool.size());
                for(int choice=0;choice<pool.size();choice++) {
                    var d=pool.get((first+slot+choice)%pool.size());
                    if(place(island,terrain,plans,d,persistentSlot,seed,world.version())) break;
                }
                if(world.version()>=13 && mega && slot==0 && plans.stream().noneMatch(p->p.siteKey().slot()==persistentSlot))
                    IslandMajorSites.place(island,terrain,plans,persistentSlot,seed);
            }
        }
    }
    /** Reserve the major footprint before optional buildings and small salvage sites. Idempotent. */
    static void reserveMega(SixtySecondsIsland island,OceanGeneration world,IntBinaryOperator terrain,List<RuinPlan> plans) {
        if(world.version()<13 || island.radius<280 || island.isEvacuation || island.type==SixtySecondsIsland.Type.EVACUATION
                || plans.stream().anyMatch(p->p.template()>=62000 && p.template()<63000)) return;
        var pool=DEFINITIONS.stream().filter(d->d.kind.equals("mega") && d.types.contains(island.type)).toList();
        long seed=OceanGeneration.mix(island.seed^200_000);
        for(var d:pool) if(place(island,terrain,plans,d,200_000,seed,world.version())) return;
        IslandMajorSites.place(island,terrain,plans,200_000,seed);
    }
    static void reserveHarbours(SixtySecondsIsland island,OceanGeneration world,IntBinaryOperator terrain,List<RuinPlan> plans) {
        if(world.version()>=11 && plans.stream().noneMatch(IslandDistricts::harbour)) ports(island,world,terrain,plans);
    }
    private static boolean overlaps(RuinPlan.Bounds b,SixtySecondsIsland island,List<RuinPlan> plans,int gap) {
        if(b.intersects(island.dockX-12,island.dockZ-12,island.dockX+12,island.dockZ+12)) return true;
        if(island.hasShelterDoor() && b.intersects(island.shelterDoorX-6,island.shelterDoorZ-6,island.shelterDoorX+6,island.shelterDoorZ+6)) return true;
        return plans.stream().anyMatch(p->p.bounds().intersects(b.x0()-gap,b.z0()-gap,b.x1()+gap,b.z1()+gap));
    }
    private static boolean place(SixtySecondsIsland island,IntBinaryOperator terrain,List<RuinPlan> plans,
                                 Definition d,int slot,long seed,int version) {
        var random=new Random(seed);RuinPlan.Layout layout=version>=13?null:IslandBlueprints.load(d.key,false);
        for(int attempt=0;attempt<72;attempt++) {
            boolean sunkenCity=island.type==SixtySecondsIsland.Type.SUNKEN_CITY;
            double a=random.nextDouble()*Math.PI*2,r=island.radius*Math.sqrt(random.nextDouble()*(sunkenCity?.48:.72));
            int x=island.centerX+(int)Math.round(Math.cos(a)*r),z=island.centerZ+(int)Math.round(Math.sin(a)*r);
            Rotation rotation=Rotation.values()[random.nextInt(4)];
            boolean turn=rotation==Rotation.CLOCKWISE_90 || rotation==Rotation.COUNTERCLOCKWISE_90;
            int halfX=(turn?d.depth:d.width)/2,halfZ=(turn?d.width:d.depth)/2;
            var b=layout==null?new RuinPlan.Bounds(x-halfX,z-halfZ,x+halfX,z+halfZ):layout.bounds(x,z,rotation);
            // Denser, core-focused placement makes sunken-city buildings read as one urban district.
            if(overlaps(b,island,plans,sunkenCity && !d.kind.equals("mega")?5:14)) continue;
            int min=Integer.MAX_VALUE,max=Integer.MIN_VALUE;
            boolean valid=true;
            for(int u=b.x0();u<=b.x1() && valid;u+=Math.max(1,(b.x1()-b.x0())/6))
                for(int v=b.z0();v<=b.z1();v+=Math.max(1,(b.z1()-b.z0())/6)) {
                    int y=terrain.applyAsInt(u,v);
                    if(y<island.seaY) {valid=false;break;}
                    min=Math.min(min,y);max=Math.max(max,y);
                }
            int relief=d.kind.equals("mega")?24:16;
            if(!valid || max-min>relief) continue;
            // Most rugged/coastal sites fail this cheap metadata check; expand JSON only for a usable candidate.
            if(layout==null)layout=IslandBlueprints.load(d.key,false);
            if(overlaps(layout.bounds(x,z,rotation),island,plans,sunkenCity && !d.kind.equals("mega")?5:14))continue;
            var p=layout.fit(RuinPlan.SiteKey.land(island,slot),d.template,seed,rotation,x,z,terrain,island.seaY,relief);
            if(p!=null) {plans.add(p);return true;}
        }
        return false;
    }
    /** Search real shore transitions; quay is inland and local +X points towards open water. */
    private static void ports(SixtySecondsIsland island,OceanGeneration world,IntBinaryOperator terrain,List<RuinPlan> plans) {
        var type=island.type==null?SixtySecondsIsland.Type.TROPICAL:island.type;
        var d=DEFINITIONS.stream().filter(v->v.kind.equals("harbour") && v.types.contains(type)).findFirst().orElseThrow();
        int wanted=island.radius>=180 && (OceanGeneration.mix(island.seed^0x504f5254L)&1)==0?2:1;
        for(int port=0;port<wanted;port++) {
            RuinPlan p=null;
            for(var design:IslandHarbours.choices(island,port)) {
                var layout=IslandHarbours.layout(design,type,island.isEvacuation);
                p=findPort(island,world,terrain,plans,d,port,layout,design.berths(),48);
                if(p!=null) break;
            }
            // Retain a small, already-tested rescue landing for particularly narrow or steep shores.
            if(p==null) p=findPort(island,world,terrain,plans,d,port,IslandBlueprints.load(d.key+"#compact",false),List.of(new BlockPos(15,0,0)),120);
            if(p==null) break;
            plans.add(p);
        }
    }
    private static RuinPlan findPort(SixtySecondsIsland island,OceanGeneration world,IntBinaryOperator terrain,
                                     List<RuinPlan> plans,Definition d,int port,RuinPlan.Layout layout,List<BlockPos> berths,int angles) {
            var local=List.of(island);
            double start=(OceanGeneration.mix(island.seed^0x53484f5245L)&65535)*Math.PI*2/65536+port*Math.PI;
            for(int angle=0;angle<angles;angle++) {
                double a=start+angle*Math.PI*2/angles;
                for(double distance=island.radius*1.45;distance>island.radius*.12;distance-=4) {
                    int shoreX=island.centerX+(int)Math.round(Math.cos(a)*distance),shoreZ=island.centerZ+(int)Math.round(Math.sin(a)*distance);
                    var col=SixtySecondsIslandGenerator.columnAt(local,shoreX,shoreZ);
                    if(col==null || !col.isLand()) continue;
                    int dx=Math.abs(Math.cos(a))>=Math.abs(Math.sin(a))?(Math.cos(a)>0?1:-1):0;
                    int dz=dx==0?(Math.sin(a)>0?1:-1):0;
                    var sea=SixtySecondsIslandGenerator.columnAt(local,shoreX+dx*8,shoreZ+dz*8);
                    if(sea!=null && sea.isLand()) continue;
                    // Keep the access quay on shore and project the selected piers seaward.
                    int x=shoreX-dx*7,z=shoreZ-dz*7;
                    Rotation rot=dx==1?Rotation.NONE:dx==-1?Rotation.CLOCKWISE_180:dz==1?Rotation.CLOCKWISE_90:Rotation.COUNTERCLOCKWISE_90;
                    var b=layout.bounds(x,z,rot);
                    if(overlaps(b,island,plans,8)) continue;
                    // Radial shore samples alone are insufficient in coves: verify the actual pier tips.
                    BlockPos boarding=null;
                    for(var berth:berths) {
                        var tip=berth.rotate(rot).offset(x,0,z);
                        var tipCol=SixtySecondsIslandGenerator.columnAt(local,tip.getX(),tip.getZ());
                        if(tipCol==null || !tipCol.isLand()) boarding=berth;
                    }
                    if(boarding==null) continue;
                    IntBinaryOperator shore=(u,v)-> {
                        int original=terrain.applyAsInt(u,v);
                        if(original!=RuinPlan.UNSUITABLE) return original;
                        // The outer water skirt may end below a pier. Never overwrite another island.
                        var nearby=SixtySecondsOceanWorldGen.islandsForChunk(u,v,u,v,world);
                        if(nearby.stream().anyMatch(other->other!=island && SixtySecondsIslandGenerator.columnAt(List.of(other),u,v)!=null)) return RuinPlan.UNSUITABLE;
                        return OceanSeabedTerrain.topAt(world,u,v);
                    };
                    var p=layout.fit(RuinPlan.SiteKey.land(island,300_000+port),d.template,island.seed^port,rot,x,z,shore,island.seaY,16);
                    if(p!=null) return landing(p,island.seaY,boarding);
                }
            }
            return null;
    }
    /** High coasts use a supported boarding pontoon and ladder down from the quay. */
    static RuinPlan landing(RuinPlan plan,int seaY,BlockPos berth) {
        if(plan.origin().getY()<=seaY+2) return plan;
        var blocks=new LinkedHashMap<>(plan.blocks());int tip=berth.getX(),z=berth.getZ();
        var facing=net.minecraft.core.Direction.WEST;
        for(int n=0;n<plan.rotation().ordinal();n++) facing=facing.getClockWise();
        for(int y=seaY+1;y<=plan.origin().getY()+1;y++) {
            var pile=plan.origin().offset(new BlockPos(tip,y-plan.origin().getY(),z-1).rotate(plan.rotation()));
            blocks.put(pile,net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState());
            var rung=plan.origin().offset(new BlockPos(tip-1,y-plan.origin().getY(),z-1).rotate(plan.rotation()));
            blocks.put(rung,net.minecraft.world.level.block.Blocks.LADDER.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.LadderBlock.FACING,facing));
            blocks.put(rung.relative(facing),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        }
        for(int x=tip-3;x<=tip;x++) for(int dz=z-2;dz<=z+2;dz++) {
            var at=plan.origin().offset(new BlockPos(x,seaY-plan.origin().getY(),dz).rotate(plan.rotation()));
            blocks.put(at,net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState());
            // Foundation piles must not occupy the headroom on the water-level boarding platform.
            if(dz!=z-1 || x!=tip && x!=tip-1) {
                blocks.put(at.above(),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                blocks.put(at.above(2),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            }
        }
        return new RuinPlan(plan.siteKey(),plan.template(),plan.seed(),plan.rotation(),plan.origin(),plan.entrance(),plan.bounds(),
                new ChunkIndexedMap<>(blocks),plan.boxes(),plan.encounterPoints());
    }
}
