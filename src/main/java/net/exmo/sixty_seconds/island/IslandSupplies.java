package net.exmo.sixty_seconds.island;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import java.util.*;

/** Area/difficulty loot budget and independent outdoor finds. No global supply-count ceiling. */
final class IslandSupplies {
    private IslandSupplies() {}
    private record Key(SixtySecondsIsland island,OceanGeneration world) {}
    private static final Cache<Key,List<RuinPlan>> CACHE=CacheBuilder.newBuilder().maximumWeight(40_000)
            .weigher((Key k,List<RuinPlan> p)->Math.max(1,p.size())).build();
    static int baseline(int stars,int radius) {
        double difficulty=Math.max(0,stars-1);
        // 25 on a normal 125-radius one-star island; larger/harder islands continue scaling freely.
        return Math.max(1,(int)Math.ceil((25+10*difficulty+1.5*difficulty*difficulty)*Math.sqrt(Math.max(1,radius)/125.0)));
    }
    static int outdoorTarget(SixtySecondsIsland island,int indoor) {
        int target=baseline(island.level,island.radius);
        return Math.max((int)Math.ceil(target*.45),target-indoor);
    }
    static List<RuinPlan> sites(SixtySecondsIsland island,OceanGeneration world) {
        if(world.version()<10 || island.isEvacuation || island.type==SixtySecondsIsland.Type.EVACUATION) return List.of();
        return CACHE.asMap().computeIfAbsent(new Key(island,world),k->plan(island,world));
    }
    private static List<RuinPlan> plan(SixtySecondsIsland island,OceanGeneration world) {
        var buildings=OceanRuinPlanner.sites(island,world);
        int indoors=buildings.stream().mapToInt(p->p.boxes().size()).sum(),target=outdoorTarget(island,indoors);
        var out=new ArrayList<RuinPlan>();var used=new HashSet<Long>();var local=List.of(island);
        var random=new Random(OceanGeneration.mix(island.seed^0x53434154544552L));
        String[] categories={"food","water","medicine","tool","material","weapon"};
        // Attempts grow with the requested quantity. Failure to find land never forces a chest into a building or water.
        for(long attempt=0;attempt<(long)target*256 && out.size()<target;attempt++) {
            double a=random.nextDouble()*Math.PI*2,d=island.radius*Math.sqrt(.01+random.nextDouble()*.90);
            int x=island.centerX+(int)Math.round(Math.cos(a)*d),z=island.centerZ+(int)Math.round(Math.sin(a)*d);
            long column=((long)x<<32)^(z&0xffffffffL);
            if(used.contains(column) || Math.abs(x)<=14 && Math.abs(z)<=14
                    || Math.abs(x-island.dockX)<=10 && Math.abs(z-island.dockZ)<=10) continue;
            var bounds=new RuinPlan.Bounds(x-1,z-1,x+1,z+1);
            if(buildings.stream().anyMatch(p->p.bounds().intersects(x-2,z-2,x+2,z+2)) || onTrail(buildings,island,x,z)) continue;
            if(island.hasShelterDoor() && Math.abs(x-island.shelterDoorX)<=6 && Math.abs(z-island.shelterDoorZ)<=6) continue;
            var col=SixtySecondsIslandGenerator.columnAt(local,x,z);
            if(col==null || !col.isLand() || col.surface()<=island.seaY) continue;
            boolean accessible=false;
            for(int[] offset:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}) {
                var adjacent=SixtySecondsIslandGenerator.columnAt(local,x+offset[0],z+offset[1]);
                if(adjacent!=null && adjacent.isLand() && Math.abs(adjacent.surface()-col.surface())<=1) {accessible=true;break;}
            }
            if(!accessible) continue;
            // A small separation leaves readable, independently reachable finds rather than touching chests.
            boolean overlap=false;
            for(int dx=-2;dx<=2;dx++) for(int dz=-2;dz<=2;dz++)
                if(used.contains(((long)(x+dx)<<32)^((z+dz)&0xffffffffL))) overlap=true;
            if(overlap) continue;
            boolean advanced=random.nextDouble()<.06+Math.max(0,island.level-1)*.11;
            boolean locked=island.level>=3 && random.nextDouble()<.16;
            var supply=new RuinPlan.Supply(advanced,!advanced && random.nextDouble()<.18,locked,
                    categories[random.nextInt(island.level>=3?6:5)]);
            var at=new BlockPos(x,col.surface()+1,z);
            out.add(new RuinPlan(RuinPlan.SiteKey.land(island,10_000+out.size()),10_000,island.seed^attempt,Rotation.NONE,
                    at,at,bounds,Map.of(),Map.of(at,supply),List.of()));
            used.add(column);
        }
        return List.copyOf(out);
    }
    private static boolean onTrail(List<RuinPlan> buildings,SixtySecondsIsland island,int x,int z) {
        if(buildings.isEmpty()) return false;
        var start=buildings.getFirst().entrance();
        for(int n=0;n<buildings.size();n++) {
            var end=n==0?island.dockPos():buildings.get(n).entrance();
            double dx=end.getX()-start.getX(),dz=end.getZ()-start.getZ(),length=dx*dx+dz*dz;
            double t=length==0?0:Math.clamp(((x-start.getX())*dx+(z-start.getZ())*dz)/length,0,1);
            if(Math.hypot(x-start.getX()-dx*t,z-start.getZ()-dz*t)<2.5) return true;
        }
        return false;
    }
}
