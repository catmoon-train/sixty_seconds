package net.exmo.sixty_seconds.island;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import java.util.*;

/** Sparse local road graphs, routed over actual terrain before any chunks are written. */
final class IslandRoads {
    enum Style { WINDING, ORTHOGONAL, COASTAL, RIDGE, BOARDWALK }
    record Road(int from,int to,List<BlockPos> points,Style style) {}
    record Network(List<Road> roads,Set<Long> columns,Map<Long,Byte> clearance) {
        Network(List<Road> roads,Set<Long> columns) {this(roads,columns,buffer(columns));}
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
    private static final Cache<Key,Network> CACHE=CacheBuilder.newBuilder().maximumWeight(400_000)
            .weigher((Key k,Network n)->Math.max(1,n.clearance.size())).build();
    private static Map<Long,Byte> buffer(Set<Long> columns) {
        var out=new HashMap<Long,Byte>();
        for(long column:columns) {
            int x=ChunkPos.getX(column),z=ChunkPos.getZ(column);
            for(int dx=-4;dx<=4;dx++) for(int dz=-4;dz<=4;dz++) {
                long key=ChunkPos.asLong(x+dx,z+dz);byte distance=(byte)Math.max(Math.abs(dx),Math.abs(dz));
                var old=out.get(key);
                if(old==null || old>distance) out.put(key,distance);
            }
        }
        // Coordinate longs share many hash bits; HashMap handles clustered hashes efficiently.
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
        if(plans.isEmpty()) return new Network(List.of(),Set.of());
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
            var path=route(island,plans,entries.get(edge.a),entries.get(edge.b),style,columns);
            if(path.isEmpty()) continue;
            roads.add(new Road(edge.a,edge.b,path,style));degree[edge.a]++;degree[edge.b]++;
            for(var p:path) columns.add(ChunkPos.asLong(p.getX(),p.getZ()));
        }
        return new Network(List.copyOf(roads),Collections.unmodifiableSet(columns));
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
    static Block material(Style style,SixtySecondsIsland island,int x,int z) {
        long mixed=OceanGeneration.mix(island.seed^ChunkPos.asLong(x,z));
        return switch(style) {
            case ORTHOGONAL -> (mixed&7)==0?Blocks.CRACKED_STONE_BRICKS:Blocks.STONE_BRICKS;
            case COASTAL -> island.type==SixtySecondsIsland.Type.CORAL?Blocks.PRISMARINE_BRICKS:Blocks.SANDSTONE;
            case BOARDWALK -> (mixed&7)==0?Blocks.STRIPPED_MANGROVE_LOG:Blocks.SPRUCE_PLANKS;
            case RIDGE -> island.type==SixtySecondsIsland.Type.MESA?Blocks.RED_SANDSTONE:Blocks.POLISHED_BASALT;
            case WINDING -> (mixed&3)==0?Blocks.COARSE_DIRT:Blocks.GRAVEL;
        };
    }
}
