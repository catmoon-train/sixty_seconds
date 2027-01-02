package net.exmo.sixty_seconds.island;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import java.util.*;

/** Terrain-routed remnants of local roads; both the route and its damage are independent of chunk order. */
final class IslandRoads {
    enum Style { WINDING, ORTHOGONAL, COASTAL, RIDGE, BOARDWALK }
    enum Paving { ASPHALT, CONCRETE, COBBLE, SANDSTONE, TIMBER, BASALT, DIRT, PRISMARINE }
    record Road(int from,int to,List<BlockPos> points,Style style,Paving paving,int halfWidth,long seed) {}
    record Surface(int routeY,BlockState ground,boolean sunken,BlockState debris) {}
    record Network(List<Road> roads,Set<Long> columns,Map<Long,Byte> clearance,Map<Long,Surface> surfaces) {
        Surface surface(int x,int z) {return surfaces.get(ChunkPos.asLong(x,z));}
        boolean contains(int x,int z,int margin) {
            if(margin<=4) {
                var distance=clearance.get(ChunkPos.asLong(x,z));
                return distance!=null && distance<=margin;
            }
            for(int dx=-margin;dx<=margin;dx++) for(int dz=-margin;dz<=margin;dz++)
                if(columns.contains(ChunkPos.asLong(x+dx,z+dz))) return true;
            return false;
        }
    }
    private record Key(SixtySecondsIsland island,OceanGeneration world) {}
    private static final Cache<Key,Network> CACHE=CacheBuilder.newBuilder().maximumWeight(1_200_000)
            .weigher((Key k,Network n)->Math.max(1,n.clearance.size()+n.surfaces.size())).build();
    private static Map<Long,Byte> buffer(Set<Long> columns) {
        var out=new Long2ByteOpenHashMap();out.defaultReturnValue((byte)-1);
        for(long column:columns) {
            int x=ChunkPos.getX(column),z=ChunkPos.getZ(column);
            for(int dx=-4;dx<=4;dx++) for(int dz=-4;dz<=4;dz++) {
                long key=ChunkPos.asLong(x+dx,z+dz);byte distance=(byte)Math.max(Math.abs(dx),Math.abs(dz));
                byte old=out.get(key);
                if(old<0 || old>distance) out.put(key,distance);
            }
        }
        // Primitive maps mix both coordinate halves; boxed Long hashes cluster badly along diagonal road corridors.
        return Collections.unmodifiableMap(out);
    }
    static Network network(SixtySecondsIsland island,OceanGeneration world,List<RuinPlan> plans) {
        return CACHE.asMap().computeIfAbsent(new Key(island,world),key->build(island,plans));
    }
    static Style style(SixtySecondsIsland island) {
        if(island.type==null) return Style.WINDING;
        return switch(island.type) {
            case MILITARY,NUCLEAR,SUNKEN_CITY,OIL -> Style.ORTHOGONAL;
            case CORAL,SALT_DOCK,QUARANTINE_SHIP -> Style.COASTAL;
            case MARSH,SWAMP -> Style.BOARDWALK;
            case VOLCANIC,INFERNO,MESA,PLATEAU,CRYSTAL -> Style.RIDGE;
            default -> Style.values()[Math.floorMod(OceanGeneration.mix(island.seed^0x524f4144L),3)];
        };
    }
    private record Edge(int a,int b,double score) {}
    static Network build(SixtySecondsIsland island,List<RuinPlan> plans) {
        if(plans.isEmpty()) return surfaceNetwork(island,List.of());
        var style=style(island);var entries=new ArrayList<BlockPos>();
        for(var p:plans) entries.add(p.entrance());
        entries.add(island.dockPos());
        var candidates=new ArrayList<Edge>();
        for(int a=0;a<entries.size();a++) for(int b=a+1;b<entries.size();b++) {
            var x=entries.get(a);var z=entries.get(b);double distance=Math.sqrt(x.distSqr(z));
            boolean major=a<plans.size() && (plans.get(a).template()<400 || plans.get(a).template()>=60000)
                    && (b==plans.size() || plans.get(b).template()<400 || plans.get(b).template()>=60000);
            double range=major?Math.max(180,Math.min(640,island.radius*.8)):112;
            if(distance<5 || distance>range) continue;
            double score=distance;
            if(style==Style.ORTHOGONAL) score+=Math.min(Math.abs(x.getX()-z.getX()),Math.abs(x.getZ()-z.getZ()))*.45;
            candidates.add(new Edge(a,b,score));
        }
        candidates.sort(Comparator.comparingDouble(Edge::score).thenComparingInt(Edge::a).thenComparingInt(Edge::b));
        int[] degree=new int[entries.size()];var roads=new ArrayList<Road>();var columns=new HashSet<Long>();
        int attempts=0;
        for(var edge:candidates) {
            // Nearby satellites may form a pair or a short chain. Isolated sites remain independent.
            if(degree[edge.a]>=3 || degree[edge.b]>=3 || degree[edge.a]>0 && degree[edge.b]>0
                    && Math.floorMod(OceanGeneration.mix(island.seed^((long)edge.a<<32)^edge.b),5)!=0) continue;
            if(degree[edge.a]>=2 && edge.a<plans.size() && plans.get(edge.a).template()>=400 && plans.get(edge.a).template()<60000) continue;
            if(degree[edge.b]>=2 && edge.b<plans.size() && plans.get(edge.b).template()>=400 && plans.get(edge.b).template()<60000) continue;
            if(attempts++>=Math.max(16,entries.size()*3)) break;
            long seed=OceanGeneration.mix(island.seed^((long)edge.a<<32)^edge.b^0x5255494e45445244L);
            var paving=paving(island,style,seed);
            var roadStyle=paving==Paving.DIRT?Style.WINDING:style;
            var path=route(island,plans,entries.get(edge.a),entries.get(edge.b),roadStyle,columns);
            if(path.isEmpty()) continue;
            boolean major=edge.a<plans.size() && (plans.get(edge.a).template()<400 || plans.get(edge.a).template()>=60000);
            int halfWidth=paving==Paving.DIRT?0:paving==Paving.TIMBER?1:major?2:1;
            roads.add(new Road(edge.a,edge.b,path,roadStyle,paving,halfWidth,seed));degree[edge.a]++;degree[edge.b]++;
            for(var p:path) columns.add(ChunkPos.asLong(p.getX(),p.getZ()));
        }
        return surfaceNetwork(island,roads);
    }

    private static Paving paving(SixtySecondsIsland island,Style style,long seed) {
        int variant=(int)Long.remainderUnsigned(seed,5);
        // Service tracks share the island's setting while individual routes retain different construction histories.
        if(variant==0) return Paving.DIRT;
        return switch(style) {
            case ORTHOGONAL -> variant<=2?Paving.ASPHALT:variant==3?Paving.CONCRETE:Paving.COBBLE;
            case COASTAL -> variant==1?Paving.TIMBER:island.type==SixtySecondsIsland.Type.CORAL?Paving.PRISMARINE:Paving.SANDSTONE;
            case BOARDWALK -> variant<=3?Paving.TIMBER:Paving.COBBLE;
            case RIDGE -> island.type==SixtySecondsIsland.Type.MESA?Paving.SANDSTONE:variant<=3?Paving.BASALT:Paving.COBBLE;
            case WINDING -> variant<=2?Paving.DIRT:variant==3?Paving.COBBLE:Paving.CONCRETE;
        };
    }

    private record Sample(int index,int distanceSquared) {}

    /** Keep the former road corridor clear of structures/loot, even where its paving has disappeared. */
    static Network surfaceNetwork(SixtySecondsIsland island,List<Road> roads) {
        var envelope=new LongOpenHashSet();var surfaces=new Long2ObjectOpenHashMap<Surface>();
        for(var road:roads) {
            var samples=new Long2ObjectOpenHashMap<Sample>();
            for(int n=0;n<road.points.size();n++) {
                var p=road.points.get(n);int radius=halfWidth(road,n);
                for(int dx=-radius;dx<=radius;dx++) for(int dz=-radius;dz<=radius;dz++) {
                    int d=dx*dx+dz*dz;
                    if(d>(radius+.35)*(radius+.35)) continue;
                    long key=ChunkPos.asLong(p.getX()+dx,p.getZ()+dz);
                    var old=samples.get(key);
                    if(old==null || d<old.distanceSquared) samples.put(key,new Sample(n,d));
                }
            }
            envelope.addAll(samples.keySet());
            for(var entry:samples.entrySet()) {
                var sample=entry.getValue();int n=sample.index;
                int x=ChunkPos.getX(entry.getKey()),z=ChunkPos.getZ(entry.getKey());
                boolean approach=Math.min(n,road.points.size()-1-n)<6;
                if(!approach && missing(road,n)) continue;
                long wear=OceanGeneration.mix(road.seed^ChunkPos.asLong(x,z));
                int radius=halfWidth(road,n);
                boolean edge=sample.distanceSquared>Math.max(0,(radius-1)*(radius-1));
                // Chunky edge erosion and narrow cracks supplement entire missing stretches.
                long patch=OceanGeneration.mix(road.seed^ChunkPos.asLong(Math.floorDiv(x,3),Math.floorDiv(z,3)));
                if(!approach && (edge && (patch&7)<2 && (wear&3)!=0 || (wear&63)==0)) continue;
                boolean pit=!approach && road.paving!=Paving.TIMBER && (patch&15)==3 && (wear&3)!=0;
                BlockState ground=material(road,island,x,z,n,sample.distanceSquared==0,pit).defaultBlockState();
                BlockState debris=!approach && !pit && edge && (wear&63)==9?debris(road.paving).defaultBlockState():null;
                var surface=new Surface(road.points.get(n).getY(),ground,pit,debris);
                // An intact intersecting route can bridge damage in an older one.
                surfaces.merge(entry.getKey(),surface,(old,next)->old.sunken && !next.sunken?next:old);
            }
        }
        return new Network(List.copyOf(roads),Collections.unmodifiableSet(envelope),buffer(envelope),Collections.unmodifiableMap(surfaces));
    }

    private static int halfWidth(Road road,int index) {
        if(Math.min(index,road.points.size()-1-index)<6) return Math.max(1,road.halfWidth);
        long section=OceanGeneration.mix(road.seed^Math.floorDiv(index,13)^0x5749445448L);
        int change=(section&3)==0?-1:(section&3)==1?1:0;
        return Math.clamp(road.halfWidth+change,0,3);
    }

    private static boolean missing(Road road,int index) {
        int period=38+(int)(road.seed&15);
        int section=Math.floorDiv(index,period),position=Math.floorMod(index,period);
        long damage=OceanGeneration.mix(road.seed^section^0x425245414bL);
        int start=12+(int)(damage&7),length=5+(int)((damage>>>4)&7);
        return position>=start && position<start+length;
    }
    private record Node(int x,int z,int height,double cost,double total,Node previous) {}
    private static List<BlockPos> route(SixtySecondsIsland island,List<RuinPlan> plans,BlockPos from,BlockPos to,
                                        Style style,Set<Long> existing) {
        var local=List.of(island);var heights=new HashMap<Long,Integer>();
        java.util.function.IntBinaryOperator height=(x,z)->heights.computeIfAbsent(ChunkPos.asLong(x,z),key->{
            var col=SixtySecondsIslandGenerator.columnAt(local,x,z);
            return col==null || !col.isLand()?RuinPlan.UNSUITABLE:col.surface();
        });
        var open=new PriorityQueue<Node>(Comparator.comparingDouble(Node::total).thenComparingInt(Node::x).thenComparingInt(Node::z));
        var costs=new HashMap<Long,Double>();
        int startY=height.applyAsInt(from.getX(),from.getZ());
        if(startY==RuinPlan.UNSUITABLE) return List.of();
        open.add(new Node(from.getX(),from.getZ(),startY,0,0,null));
        int margin=48;int x0=Math.min(from.getX(),to.getX())-margin,x1=Math.max(from.getX(),to.getX())+margin;
        int z0=Math.min(from.getZ(),to.getZ())-margin,z1=Math.max(from.getZ(),to.getZ())+margin;
        // Weighted A* keeps first-chunk work bounded; roads need a usable route, not an optimal one.
        for(int expanded=0;!open.isEmpty() && expanded<6_000;expanded++) {
            var node=open.remove();long key=ChunkPos.asLong(node.x,node.z);
            if(node.cost>costs.getOrDefault(key,Double.MAX_VALUE)) continue;
            if(Math.abs(node.x-to.getX())+Math.abs(node.z-to.getZ())<=1) {
                var path=new ArrayList<BlockPos>();
                for(Node n=node;n!=null;n=n.previous) path.add(new BlockPos(n.x,n.height,n.z));
                Collections.reverse(path);return List.copyOf(path);
            }
            for(Direction dir:Direction.Plane.HORIZONTAL) {
                int x=node.x+dir.getStepX(),z=node.z+dir.getStepZ();
                if(x<x0 || x>x1 || z<z0 || z>z1) continue;
                int y=height.applyAsInt(x,z);
                if(y==RuinPlan.UNSUITABLE || Math.abs(y-node.height)>1) continue;
                boolean blocked=false;
                for(var p:plans) if(p.bounds().intersects(x,z,x,z)
                        && !nearEntrance(p,from,to,x,z)) {blocked=true;break;}
                if(blocked) continue;
                double penalty=Math.abs(y-node.height)*.8;
                if(style==Style.ORTHOGONAL && node.previous!=null && x-node.x!=node.x-node.previous.x) penalty+=.8;
                if(style==Style.COASTAL) penalty+=Math.max(0,y-island.seaY-3)*.07;
                if(style==Style.RIDGE) penalty+=Math.abs(y-startY)*.035;
                if(style==Style.WINDING) penalty+=(Math.sin(x*.043+island.seed%31)+Math.cos(z*.037))*.12+.24;
                double cost=node.cost+(existing.contains(ChunkPos.asLong(x,z))?.75:1)+penalty;
                long nextKey=ChunkPos.asLong(x,z);
                if(cost>=costs.getOrDefault(nextKey,Double.MAX_VALUE)) continue;
                costs.put(nextKey,cost);
                double estimate=(Math.abs(x-to.getX())+Math.abs(z-to.getZ()))*1.35;
                open.add(new Node(x,z,y,cost,cost+estimate,node));
            }
        }
        return List.of();
    }
    private static boolean nearEntrance(RuinPlan plan,BlockPos from,BlockPos to,int x,int z) {
        var e=plan.entrance();
        return (e.equals(from) || e.equals(to)) && Math.abs(e.getX()-x)<=3 && Math.abs(e.getZ()-z)<=3;
    }
    private static Block material(Road road,SixtySecondsIsland island,int x,int z,int index,boolean center,boolean pit) {
        long mixed=OceanGeneration.mix(road.seed^ChunkPos.asLong(x,z));
        long patch=OceanGeneration.mix(road.seed^ChunkPos.asLong(Math.floorDiv(x,5),Math.floorDiv(z,5)));
        int variation=(int)(mixed&7);
        if(pit) return variation<3?Blocks.COARSE_DIRT:variation<6?Blocks.GRAVEL:Blocks.MOSSY_COBBLESTONE;
        return switch(road.paving) {
            case ASPHALT -> center && index%11<4 && (mixed&3)!=0?Blocks.YELLOW_TERRACOTTA:
                    (patch&3)==0?Blocks.GRAY_CONCRETE_POWDER:variation==0?Blocks.TUFF:Blocks.GRAY_CONCRETE;
            case CONCRETE -> (patch&3)==0?Blocks.ANDESITE:variation==0?Blocks.CRACKED_STONE_BRICKS:
                    variation==1?Blocks.STONE:Blocks.LIGHT_GRAY_CONCRETE;
            case COBBLE -> (patch&3)==0?Blocks.MOSSY_COBBLESTONE:variation<2?Blocks.CRACKED_STONE_BRICKS:
                    variation==2?Blocks.GRAVEL:Blocks.COBBLESTONE;
            case SANDSTONE -> island.type==SixtySecondsIsland.Type.MESA?
                    (variation<2?Blocks.RED_SAND:variation<4?Blocks.CUT_RED_SANDSTONE:Blocks.RED_SANDSTONE):
                    (variation<2?Blocks.SAND:variation<4?Blocks.CUT_SANDSTONE:Blocks.SANDSTONE);
            case TIMBER -> (patch&3)==0?Blocks.DARK_OAK_PLANKS:variation<2?Blocks.STRIPPED_SPRUCE_WOOD:Blocks.SPRUCE_PLANKS;
            case BASALT -> variation<2?Blocks.COBBLED_DEEPSLATE:variation==2?Blocks.CRACKED_DEEPSLATE_TILES:
                    (patch&3)==0?Blocks.BASALT:Blocks.POLISHED_BASALT;
            case DIRT -> (patch&3)==0?Blocks.COARSE_DIRT:variation<2?Blocks.ROOTED_DIRT:
                    variation==2?Blocks.MOSSY_COBBLESTONE:Blocks.GRAVEL;
            case PRISMARINE -> (patch&3)==0?Blocks.PRISMARINE:variation<2?Blocks.MOSSY_STONE_BRICKS:Blocks.PRISMARINE_BRICKS;
        };
    }

    private static Block debris(Paving paving) {
        return switch(paving) {
            case TIMBER -> Blocks.SPRUCE_SLAB;
            case SANDSTONE -> Blocks.SANDSTONE_SLAB;
            case BASALT,ASPHALT -> Blocks.COBBLED_DEEPSLATE_SLAB;
            case PRISMARINE -> Blocks.PRISMARINE_SLAB;
            default -> Blocks.COBBLESTONE_SLAB;
        };
    }
}
