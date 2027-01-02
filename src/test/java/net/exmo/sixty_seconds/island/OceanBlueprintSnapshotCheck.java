package net.exmo.sixty_seconds.island;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import java.util.*;

/** Exercises the real failures from the 2027-01-02 log, plus every dynamically formed resource key. */
public final class OceanBlueprintSnapshotCheck {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();OceanBlueprintResources.validate();
        for(String path:OceanBlueprintResources.paths())OceanBlueprintResources.json(path);
        for(String key:List.of("common/bivouac","seabed/ancient_pavement","seabed/gravel_basin","seabed/rocky_outcrop","seabed/sculk_abyss","seabed/sunken_forest"))
            for(boolean wet:new boolean[]{false,true})IslandBlueprints.load(key,wet);
        var world=new OceanGeneration(4066007307539763161L,80,.05F,12);int sites=0;
        for(int[] chunk:new int[][]{{-707,842},{-699,842},{-708,841},{-700,843}}) {
            var surveyed=OceanSiteSurveyor.survey(world,ChunkPos.asLong(chunk[0],chunk[1]));sites+=surveyed.size();
            for(var site:surveyed)if(!site.valid())throw new AssertionError("invalid chunk site "+site);
        }
        System.out.println("OceanBlueprintSnapshotCheck passed: "+OceanBlueprintResources.paths().size()+" snapshot resources, all dynamic keys, four affected/adjacent chunks, sites="+sites);
    }
}
