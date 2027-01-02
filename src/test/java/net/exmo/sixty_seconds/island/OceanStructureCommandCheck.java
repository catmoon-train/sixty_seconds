package net.exmo.sixty_seconds.island;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.*;
import com.mojang.serialization.Lifecycle;
import java.util.*;

/** Searches use saved generation metadata, obey budgets, and teleport only into a safe local column. */
public final class OceanStructureCommandCheck {
    static void require(boolean v,String m){if(!v)throw new AssertionError(m);}
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();long start=System.nanoTime();
        for(var category:OceanStructureCommand.Category.values()) {
            var ids=OceanStructureCommand.ids(category);require(ids.contains("any") && ids.size()>1,"empty catalogue "+category);
            for(var id:ids)require(id!=null && net.minecraft.resources.ResourceLocation.tryParse(id)!=null,"invalid command ID "+id);
        }
        require(OceanStructureCommand.id(400).equals(OceanStructureCommand.id(448)),"outpost variant IDs unstable");
        require(OceanStructureCommand.category(62128,false)==OceanStructureCommand.Category.mega,"mountain-campus category");
        require(OceanStructureCommand.category(20000,false)==OceanStructureCommand.Category.megaisland,"megaisland category");
        require(OceanStructureCommand.category(61000,true)==OceanStructureCommand.Category.seabed,"flooded campus category");
        for(int version:new int[]{12,13}) {
            var world=new OceanGeneration(4066007307539763161L,80,.05F,version);
            var query=new OceanStructureCommand.Query(world,BlockPos.ZERO,OceanStructureCommand.Category.megaisland,"any",8192);
            var found=OceanStructureCommand.search(query,List.of(),()->false);
            require(found.target()!=null && found.regions()<=81 && found.plans()==0 && found.cells()==0,"island search generated block plans");
            var at=found.target().at();var islands=SixtySecondsOceanWorldGen.islandsForChunk(at.getX(),at.getZ(),at.getX(),at.getZ(),world);
            require(islands.stream().anyMatch(i->IslandMegastructures.is(i) && i.dockPos().equals(at) && IslandMegastructures.kind(i).key().equals(found.target().id())),"wrong saved-world destination");
            var specific=OceanStructureCommand.search(new OceanStructureCommand.Query(world,at,OceanStructureCommand.Category.megaisland,found.target().id(),256),List.of(),()->false);
            require(specific.target()!=null && specific.target().at().equals(at),"specific variant lookup");
            var stopped=OceanStructureCommand.search(query,List.of(),()->true);require(stopped.regions()==0 && stopped.plans()==0,"cancel did not stop search");
            System.out.println("SEARCH v"+version+" regions="+found.regions()+" plans="+found.plans()+" target="+found.target());
        }
        var biomes=new MappedRegistry<Biome>(Registries.BIOME,Lifecycle.stable());
        var biome=new Biome.BiomeBuilder().hasPrecipitation(false).temperature(.8F).downfall(.4F)
                .specialEffects(new BiomeSpecialEffects.Builder().fogColor(0).waterColor(0).waterFogColor(0).skyColor(0).build())
                .mobSpawnSettings(MobSpawnSettings.EMPTY).generationSettings(BiomeGenerationSettings.EMPTY).build();
        Registry.register(biomes,Biomes.PLAINS,biome);biomes.freeze();
        var chunk=new ProtoChunk(new ChunkPos(0,0),UpgradeData.EMPTY,LevelHeightAccessor.create(-64,384),biomes,null);
        var at=new BlockPos(8,80,8);
        require(OceanStructureCommand.safe(chunk,at,false)==null,"unsupported arrival accepted");
        chunk.setBlockState(at.below(),Blocks.STONE.defaultBlockState(),false);
        require(at.equals(OceanStructureCommand.safe(chunk,at,false)),"dry arrival rejected");
        chunk.setBlockState(at,Blocks.LAVA.defaultBlockState(),false);
        require(OceanStructureCommand.safe(chunk,at,false)==null,"lava arrival accepted");
        chunk.setBlockState(at.below(),Blocks.WATER.defaultBlockState(),false);
        chunk.setBlockState(at,Blocks.WATER.defaultBlockState(),false);chunk.setBlockState(at.above(),Blocks.WATER.defaultBlockState(),false);
        require(at.equals(OceanStructureCommand.safe(chunk,at,true)),"swimming entry rejected");
        require(OceanStructureCommand.safe(chunk,at,false)==null,"dry entry accepted water");
        chunk.setBlockState(at.below(),Blocks.MAGMA_BLOCK.defaultBlockState(),false);
        require(OceanStructureCommand.safe(chunk,at,true)==null,"magma-floor entry accepted");
        System.out.println("OceanStructureCommandCheck passed; elapsed ms="+(System.nanoTime()-start)/1_000_000);
    }
}
