package net.exmo.sixty_seconds.island;

import net.exmo.sixty_seconds.config.SixtySecondsConfig;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import java.util.*;

/** Current terrain, dock ownership, varied relief and deterministic region replay. */
public final class CurrentOceanGenerationCheck {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        int count=0,buildings=0;var shapes=new HashSet<String>();var types=new HashSet<SixtySecondsIsland.Type>();
        for(long seed:new long[]{1,73,1337,2026}) {
            var world=SixtySecondsOceanWorldGen.newWorld(seed,new SixtySecondsConfig());
            require(world.version()==SixtySecondsOceanWorldGen.CURRENT_VERSION,"outdated generation rules");
            for(int[] region:new int[][]{{0,0},{-1,-1},{2,-3},{4,5},{-3,2},{3,3}}) {
                var islands=SixtySecondsOceanWorldGen.planRegion(region[0],region[1],world);
                for(var island:islands) {
                    count++;types.add(island.type);
                    var nearby=SixtySecondsOceanWorldGen.islandsForChunk(island.dockX,island.dockZ,island.dockX,island.dockZ,world);
                    var dock=SixtySecondsIslandGenerator.columnAt(nearby,island.dockX,island.dockZ);
                    require(dock!=null && dock.island()==island && dock.isLand() && dock.surface()+1==island.dockY,"unsafe dock "+island.type);
                    var sites=OceanRuinPlanner.sites(island,world);buildings+=sites.size();
                    if(IslandMegastructures.is(island)) {
                        require(sites.size()==1 && sites.getFirst().boxes().size()==IslandMegastructures.lootTarget(island),"constructed island budget");
                        continue; // Its quay, connected decks and interiors form one constructed island.
                    }
                    long harbours=sites.stream().filter(IslandDistricts::harbour).count();
                    require(harbours>=1 && harbours<=2,"missing coastal harbour "+island.type+" radius="+island.radius+" seed="+island.seed);
                    var keys=new HashSet<RuinPlan.SiteKey>();
                    for(var site:sites) {
                        require(keys.add(site.siteKey()),"duplicate site identity");
                        require(!site.bounds().intersects(island.dockX-10,island.dockZ-10,island.dockX+10,island.dockZ+10),"building blocks dock");
                        for(var other:sites) if(site!=other) require(!site.bounds().intersects(other.bounds()),"overlapping districts");
                    }
                    if(!island.isEvacuation) {
                        require(sites.size()>=2,"barren settlement "+island.type+" / "+island.radius);
                        int stock=sites.stream().mapToInt(p->p.boxes().size()).sum()+IslandSupplies.sites(island,world).size();
                        require(stock>=IslandSupplies.baseline(island.level,island.radius),"missing total loot budget");
                    }
                    int low=Integer.MAX_VALUE,high=Integer.MIN_VALUE;StringBuilder shape=new StringBuilder();
                    for(int dx=-8;dx<=8;dx++) for(int dz=-8;dz<=8;dz++) {
                        int x=island.centerX+island.radius*dx/10,z=island.centerZ+island.radius*dz/10;
                        var col=SixtySecondsIslandGenerator.columnAt(List.of(island),x,z);
                        shape.append(col!=null && col.isLand()?'#':'.');
                        if(col!=null && col.isLand()) {low=Math.min(low,col.surface());high=Math.max(high,col.surface());}
                    }
                    shapes.add(shape.toString());
                    if(!island.isEvacuation && island.radius>=95) require(high-low>=3,"flat island "+island.type);
                }
                var first=islands.getFirst();var before=OceanRuinPlanner.sites(first,world);
                SixtySecondsOceanWorldGen.resetRegion(region[0],region[1]);
                var replay=SixtySecondsOceanWorldGen.planRegion(region[0],region[1],world).getFirst();
                require(first.dockPos().equals(replay.dockPos()) && before.equals(OceanRuinPlanner.sites(replay,world)),"generation changed on replay");
            }
        }
        System.out.println("CurrentOceanGenerationCheck passed: islands="+count+", buildings="+buildings+", ecology="+types.size()+", outlines="+shapes.size());
        require(types.size()>=16 && shapes.size()>=16,"missing terrain variety");
    }
    private static void require(boolean value,String message) {if(!value) throw new AssertionError(message);}
}
