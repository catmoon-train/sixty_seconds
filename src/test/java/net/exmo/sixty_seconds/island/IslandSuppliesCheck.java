package net.exmo.sixty_seconds.island;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.BlockPos;
import java.util.*;

/** Real terrain placement, scaling, separate outdoor finds and deterministic chunk replay. */
public final class IslandSuppliesCheck {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        require(IslandSupplies.baseline(1,125)==25,"normal one-star baseline");
        for(int stars=1;stars<=5;stars++) {
            int previous=0;
            for(int radius:new int[]{25,48,125,240,385,623,1000,4000}) {
                int target=IslandSupplies.baseline(stars,radius);
                require(target>=previous,"size scaling");previous=target;
                if(stars>1) require(target>IslandSupplies.baseline(stars-1,radius),"difficulty scaling");
            }
        }
        require(IslandSupplies.baseline(5,4000)>400,"fixed supply ceiling");
        var world=new OceanGeneration(73,80,.02F,SixtySecondsOceanWorldGen.CURRENT_VERSION);
        var samples=new LinkedHashMap<String,SixtySecondsIsland>();
        var wanted=EnumSet.allOf(SixtySecondsIsland.Type.class);wanted.remove(SixtySecondsIsland.Type.EVACUATION);
        wanted.remove(SixtySecondsIsland.Type.MEGASTRUCTURE); // Integrated decks/interiors use their own budget check.
        for(int rx=-10;rx<=10 && !wanted.isEmpty();rx++) for(int rz=-10;rz<=10 && !wanted.isEmpty();rz++)
            for(var island:SixtySecondsOceanWorldGen.planRegion(rx,rz,world)) if(!island.isEvacuation && !IslandMegastructures.is(island)) {
                if(wanted.remove(island.type)) samples.put(island.type.name(),island);
                samples.putIfAbsent("stars_"+island.level,island);
                if(island.radius<55) samples.putIfAbsent("small",island);
                if(island.radius>=350) samples.putIfAbsent("large",island);
            }
        require(wanted.isEmpty(),"missing ecological samples "+wanted);
        for(int stars=1;stars<=5;stars++) require(samples.containsKey("stars_"+stars),"missing star sample");
        for(var entry:samples.entrySet()) {
            var island=entry.getValue();var buildings=OceanRuinPlanner.sites(island,world);
            var roads=IslandRoads.network(island,world,buildings);
            require(IslandRoads.network(island,world,buildings)==roads,
                    "road cache immediately evicted "+entry.getKey()+" cells="+(roads.clearance().size()+roads.surfaces().size()));
            int indoor=buildings.stream().mapToInt(p->p.boxes().size()).sum();
            var outdoor=IslandSupplies.sites(island,world);
            int target=IslandSupplies.outdoorTarget(island,indoor);
            require(outdoor.size()==target,"cannot place outdoor budget "+entry.getKey()+" "+outdoor.size()+"/"+target);
            require(indoor+outdoor.size()>=IslandSupplies.baseline(island.level,island.radius),"total baseline");
            var positions=new HashSet<BlockPos>();var keys=new HashSet<RuinPlan.SiteKey>();
            var replay=new HashMap<BlockPos,RuinPlan.Supply>();
            for(var find:outdoor) {
                require(find.blocks().isEmpty() && find.boxes().size()==1 && find.encounterPoints().isEmpty(),"outdoor find became a building");
                var at=find.boxes().keySet().iterator().next();
                require(positions.add(at) && keys.add(find.siteKey()),"duplicate find");
                var col=SixtySecondsIslandGenerator.columnAt(List.of(island),at.getX(),at.getZ());
                require(col!=null && col.isLand() && col.surface()>island.seaY && at.getY()==col.surface()+1,"floating or underwater cache");
                require(buildings.stream().noneMatch(p->p.bounds().intersects(find.bounds())),"cache in a building");
                boolean access=false;
                for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}) {
                    var adjacent=SixtySecondsIslandGenerator.columnAt(List.of(island),at.getX()+d[0],at.getZ()+d[1]);
                    if(adjacent!=null && adjacent.isLand() && Math.abs(adjacent.surface()-col.surface())<=1) access=true;
                }
                require(access,"inaccessible outdoor cache");
                int cx=Math.floorDiv(at.getX(),16)*16,cz=Math.floorDiv(at.getZ(),16)*16;
                for(int dx=-16;dx<=16;dx+=16) for(int dz=-16;dz<=16;dz+=16)
                    find.writeChunk(cx+dx,cz+dz,(p,state)->{throw new AssertionError("outdoor wall");},(p,supply)->{
                        require(replay.put(p,supply)==null,"duplicate chunk write");
                    });
            }
            require(replay.size()==outdoor.size(),"missing chunk supplies");
            for(var a:positions) for(var b:positions) if(!a.equals(b))
                require(Math.max(Math.abs(a.getX()-b.getX()),Math.abs(a.getZ()-b.getZ()))>=3,"touching caches");
            for(var natural:OceanLandscapes.land(island,world)) for(var find:outdoor)
                require(!natural.bounds().intersects(find.bounds()),"landscape covers cache");
            System.out.println(entry.getKey()+" stars="+island.level+" radius="+island.radius+" indoor="+indoor+
                    " outdoor="+outdoor.size()+" total="+(indoor+outdoor.size()));
        }
        System.out.println("IslandSuppliesCheck passed: "+samples.size()+" terrain samples");
    }
    private static void require(boolean value,String message) {if(!value) throw new AssertionError(message);}
}
