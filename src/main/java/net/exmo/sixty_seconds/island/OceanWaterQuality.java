package net.exmo.sixty_seconds.island;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.core.Direction;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.exmo.sixty_seconds.registry.ModBlocks;

/** Pure plume sampling plus native quart-biome painting; writes only the generating chunk. */
public final class OceanWaterQuality {
    private OceanWaterQuality() {}
    public static List<SixtySecondsIsland> nearby(OceanGeneration world, int x, int z) {
        List<SixtySecondsIsland> out=new ArrayList<>();
        int region=SixtySecondsOceanWorldGen.REGION_BLOCKS;
        for(int rx=Math.floorDiv(x,region)-1;rx<=Math.floorDiv(x,region)+1;rx++)
            for(int rz=Math.floorDiv(z,region)-1;rz<=Math.floorDiv(z,region)+1;rz++)
                for(var island:SixtySecondsOceanWorldGen.planRegion(rx,rz,world)) {
                    double reach=island.radius*1.35+144;
                    if(island.distSqr(x,z)<=reach*reach) out.add(island);
                }
        return out;
    }
    public static WaterPollution sample(OceanGeneration world,List<SixtySecondsIsland> islands,int x,int z) {
        if(world.version()<9) return null;
        SixtySecondsIsland nearest=null; double best=Double.MAX_VALUE;
        for(var island:islands) {
            double distance=Math.sqrt(island.distSqr(x,z));
            if((island.isEvacuation || island.type==SixtySecondsIsland.Type.EVACUATION) && distance<island.radius*1.35+112) return null;
            if(SixtySecondsIslandGenerator.landValue(island,x,z)>SixtySecondsIslandGenerator.LAND_THRESHOLD) return null;
            double shore=distance-island.radius*.87;
            if(shore<best) {best=shore;nearest=island;}
        }
        float plume=SixtySecondsIslandGenerator.fbm(world.seed()^0x5741544552L,x/75.0,z/75.0,2);
        if(nearest!=null && best<100+plume*45) {
            var type=nearest.type;
            if(type==SixtySecondsIsland.Type.NUCLEAR) return WaterPollution.NUCLEAR_WASTEWATER;
            if(type==SixtySecondsIsland.Type.SUNKEN_CITY) return WaterPollution.WASTEWATER;
            if(type==SixtySecondsIsland.Type.FLESH_MOUNTAIN) return WaterPollution.BLOOD;
            if(plume>.44 && type!=null) {
                WaterPollution[] pool=switch(type) {
                    case FROST -> new WaterPollution[]{WaterPollution.CRYOGENIC_BRINE,WaterPollution.MICROPLASTICS};
                    case VOLCANIC,INFERNO -> new WaterPollution[]{WaterPollution.SULFUR,WaterPollution.VOLCANIC_ASH,WaterPollution.THERMAL_DISCHARGE,WaterPollution.ACID_DRAINAGE};
                    case JUNGLE,TROPICAL -> new WaterPollution[]{WaterPollution.ROTTING_LEACHATE,WaterPollution.ALGAL_BLOOM,WaterPollution.MUD_SEDIMENT};
                    case MARSH,SWAMP -> new WaterPollution[]{WaterPollution.FUNGAL_SPORES,WaterPollution.CYANOBACTERIA,WaterPollution.SEWAGE};
                    case OIL -> new WaterPollution[]{WaterPollution.CRUDE_OIL,WaterPollution.DIESEL,WaterPollution.CHEMICAL_SOLVENT};
                    case MILITARY,QUARANTINE,QUARANTINE_SHIP,FORSAKEN,RUINS -> new WaterPollution[]{WaterPollution.WASTEWATER,WaterPollution.HEAVY_METALS,WaterPollution.SEWAGE,WaterPollution.MERCURY};
                    case RECLAIMED_FARM -> new WaterPollution[]{WaterPollution.FERTILIZER,WaterPollution.PESTICIDE,WaterPollution.ALGAL_BLOOM};
                    case SALT_DOCK,CORAL -> new WaterPollution[]{WaterPollution.HYPERSALINE,WaterPollution.RED_TIDE,WaterPollution.MICROPLASTICS};
                    case CRYSTAL,MESA,PLATEAU,BARREN -> new WaterPollution[]{WaterPollution.COPPER,WaterPollution.IRON_RUST,WaterPollution.ALKALINE_EFFLUENT,WaterPollution.COAL_SLURRY};
                    case SCULK -> new WaterPollution[]{WaterPollution.SCULK_SEEPAGE};
                    case ABYSS -> new WaterPollution[]{WaterPollution.ABYSSAL_ICHOR};
                    default -> new WaterPollution[]{WaterPollution.MUD_SEDIMENT,WaterPollution.MICROPLASTICS};
                };
                return pool[Math.floorMod(OceanGeneration.mix(nearest.seed),pool.length)];
            }
        }
        int gx=Math.floorDiv(x,192),gz=Math.floorDiv(z,192);
        long h=OceanGeneration.mix(world.seed()^gx*73856093L^gz*19349663L);
        if(Long.remainderUnsigned(h,100)>=19) return null;
        double dx=x-(gx*192+96),dz=z-(gz*192+96);
        if(dx*dx+dz*dz>Math.pow(45+plume*48,2)) return null;
        // Offshore spills never fabricate another island's signature pollution.
        return WaterPollution.values()[3+(int)Long.remainderUnsigned(h>>>8,27)];
    }
    public static boolean containsY(WaterPollution type,int seaY,int quartY) {
        int bottom=quartY*4;
        return type!=null && bottom>=seaY-type.depth+1 && bottom<=seaY;
    }
    static void generate(ServerLevel level,ChunkAccess chunk,OceanGeneration world) {
        if(world.version()<9) return;
        int x0=chunk.getPos().getMinBlockX(),z0=chunk.getPos().getMinBlockZ();
        var islands=nearby(world,x0+8,z0+8);
        WaterPollution[] patches=new WaterPollution[16];
        var registry=level.registryAccess().registryOrThrow(Registries.BIOME);
        for(int z=0;z<4;z++) for(int x=0;x<4;x++) patches[z*4+x]=sample(world,islands,x0+x*4+2,z0+z*4+2);
        chunk.fillBiomesFromNoise((qx,qy,qz,sampler)->{
            var type=patches[Math.floorMod(qz,4)*4+Math.floorMod(qx,4)];
            return containsY(type,world.seaY(),qy) ? registry.getHolderOrThrow(type.biome()) : chunk.getNoiseBiome(qx,qy,qz);
        },level.getChunkSource().randomState().sampler());
        for(int z=z0;z<z0+16;z++) for(int x=x0;x<x0+16;x++) surface(chunk,world,islands,x,z);
    }
    private static void surface(ChunkAccess chunk,OceanGeneration world,List<SixtySecondsIsland> islands,int x,int z) {
        BlockPos top=new BlockPos(x,world.seaY(),z);
        if(!chunk.getFluidState(top).is(FluidTags.WATER) || !chunk.getBlockState(top.above()).isAir()) return;
        for(var island:islands) {
            if(island.isEvacuation || island.type==SixtySecondsIsland.Type.EVACUATION) continue;
            // Leave the dock and a radial shipping lane clear of solid floating scenery.
            double ux=island.dockX-island.centerX,uz=island.dockZ-island.centerZ,len=Math.hypot(ux,uz);
            double dx=x-island.dockX,dz=z-island.dockZ;
            if(dx*dx+dz*dz<32*32 || len>0 && (dx*ux+dz*uz)/len>-12 && Math.abs(dx*uz-dz*ux)/len<10) continue;
            double distance=Math.sqrt(island.distSqr(x,z));
            if(distance>island.radius*1.15+80 || SixtySecondsIslandGenerator.landValue(island,x,z)>.10) continue;
            float noise=SixtySecondsIslandGenerator.fbm(island.seed^0x53555246414345L,x/15.0,z/15.0,2);
            long tile=OceanGeneration.mix(island.seed^Math.floorDiv(x,16)*73856093L^Math.floorDiv(z,16)*19349663L);
            int ax=Math.floorDiv(x,16)*16+4+(int)Long.remainderUnsigned(tile,8);
            int az=Math.floorDiv(z,16)*16+4+(int)Long.remainderUnsigned(tile>>>8,8);
            if(island.type==SixtySecondsIsland.Type.FROST && noise>.64) {
                chunk.setBlockState(top,(noise>.76?Blocks.PACKED_ICE:Blocks.ICE).defaultBlockState(),false);return;
            }
            if((island.type==SixtySecondsIsland.Type.VOLCANIC || island.type==SixtySecondsIsland.Type.INFERNO)
                    && Long.remainderUnsigned(tile,7)==0 && Math.abs(x-ax)+Math.abs(z-az)<=2) {
                for(int y=0;y<3;y++) if(chunk.getFluidState(top.below(y)).is(FluidTags.WATER))
                    chunk.setBlockState(top.below(y),(y==0?Blocks.BASALT:Blocks.BLACKSTONE).defaultBlockState(),false);
                return;
            }
            if((island.type==SixtySecondsIsland.Type.JUNGLE || island.type==SixtySecondsIsland.Type.TROPICAL
                    || island.type==SixtySecondsIsland.Type.MARSH) && Long.remainderUnsigned(tile,13)==0 && z==az && x>=ax && x<ax+3) {
                chunk.setBlockState(top,Blocks.STRIPPED_OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS,Direction.Axis.X),false);return;
            }
            if(island.type==SixtySecondsIsland.Type.NUCLEAR && Long.remainderUnsigned(tile,19)==0 && x==ax && z==az) {
                chunk.setBlockState(top,ModBlocks.NUCLEAR_WASTE_BARREL.get().defaultBlockState(),false);return;
            }
        }
    }
}
