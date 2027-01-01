package net.exmo.sixty_seconds.island;

import net.exmo.sixty_seconds.SixtySeconds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.BulkSectionAccess;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.BitSet;
import java.util.List;

/**
 * 海洋世界地形生成（worldgen feature 路径）。
 *
 * 自定义 OceanChunkGenerator 在 FEATURES 阶段直接调用 generateChunk。
 */
public final class SixtySecondsOceanFeature extends Feature<NoneFeatureConfiguration> {

    public static final DeferredRegister<Feature<?>> FEATURES =
            DeferredRegister.create(Registries.FEATURE, SixtySeconds.MOD_ID);

    public static final SixtySecondsOceanFeature INSTANCE = new SixtySecondsOceanFeature();
    public static final net.neoforged.neoforge.registries.DeferredHolder<Feature<?>, SixtySecondsOceanFeature>
            HOLDER = FEATURES.register("ocean_feature", () -> INSTANCE);

    private SixtySecondsOceanFeature() {
        super(NoneFeatureConfiguration.CODEC);
    }

    public static void register(IEventBus bus) {
        FEATURES.register(bus);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        WorldGenLevel level = ctx.level();
        if (level.isClientSide() || !(level instanceof ServerLevel serverLevel)) {
            return false;
        }
        if (!serverLevel.dimension().equals(SixtySeconds.OCEAN_DIMENSION)) {
            return false;
        }
        BlockPos origin = ctx.origin();
        // raw_generation step + placed_feature(count) 下 origin 落在 chunk 内随机位置，
        // 需换算回 chunk 原点（0/16 对齐），保证每区块精确覆盖自身 16×16
        int cx = Math.floorDiv(origin.getX(), 16) * 16;
        int cz = Math.floorDiv(origin.getZ(), 16) * 16;
        generateChunk(serverLevel, cx, cz);
        return true;
    }

    /**
     * 为某个 chunk（以 chunk 原点 cx/cz 给出）生成海床与岛屿。供 biome_modifier 注入的 feature
     * 以及自定义 ChunkGenerator 的 applyBiomeDecoration 直接手动调用，确保岛屿一定生成。
     */
    public static void generateChunk(WorldGenLevel level, int cx, int cz) {
        ServerLevel serverLevel = level.getLevel();
        if (!serverLevel.dimension().equals(SixtySeconds.OCEAN_DIMENSION)) {
            return;
        }
        ChunkAccess chunk = level.getChunk(cx >> 4, cz >> 4);
        // 不通过 feature 重铺已完成的区块，也不回填旧存档。
        if (chunk.getPersistedStatus().isOrAfter(ChunkStatus.FEATURES)) return;
        long start = System.nanoTime();
        OceanGeneration world = OceanGeneration.of(serverLevel);
        var islands = SixtySecondsOceanWorldGen.islandsForChunk(cx, cz, cx + 15, cz + 15, world);
        var columns = SixtySecondsIslandGenerator.patch(islands, cx, cz);
        List<RuinPlan> seabed = OceanRuinPlanner.seabed(cx, cz, world);
        List<RuinPlan> land = OceanRuinPlanner.land(cx, cz, islands, world);
        List<RuinPlan> scattered=new java.util.ArrayList<>();
        for(var island:islands) for(var find:IslandSupplies.sites(island,world))
            if(find.bounds().intersects(cx,cz,cx+15,cz+15)) scattered.add(find);
        List<RuinPlan> nature = new java.util.ArrayList<>(OceanLandscapes.seabed(cx, cz, world));
        for (var island : islands) for (var plan : OceanLandscapes.land(island, world))
            if (plan.bounds().intersects(cx, cz, cx + 15, cz + 15)) nature.add(plan);
        BitSet seaMask = new BitSet(256), landMask = new BitSet(256);
        seabed.forEach(plan -> plan.bounds().reserve(seaMask, cx, cz));
        land.forEach(plan -> plan.bounds().reserve(landMask, cx, cz));
        scattered.forEach(plan -> plan.bounds().reserve(landMask,cx,cz));
        nature.forEach(plan -> plan.bounds().reserve(plan.siteKey().seabed() ? seaMask : landMask, cx, cz));

        try (BulkSectionAccess bsa = new BulkSectionAccess(level)) {
            OceanSeabedTerrain.applyChunk(bsa, cx, cz, world, seaMask, columns);
            if (!islands.isEmpty()) {
                for (var island : islands) if (island.shaped) {
                    new RuinPlan.Bounds(island.dockX - 4, island.dockZ - 4, island.dockX + 4, island.dockZ + 4)
                            .reserve(landMask, cx, cz);
                }
                var landColumns = SixtySecondsIslandGenerator.buildPatchPrimer(bsa, columns, cx, cz);
                if (world.version() >= 6) for (var island : islands)
                    ShoreHabitats.decorate(bsa, island, cx, cz, columns, landMask, world.version());
                OceanRuinPlanner.trails(bsa, cx, cz, islands, world, columns, landMask);
                if (world.version() >= 8) OceanLandscapes.ground(bsa, cx, cz, columns, landMask);
                landColumns.forEach((island, owned) -> SixtySecondsIslandGenerator.decorate(
                        new SixtySecondsIslandGenerator.PrimerPlacer(bsa, cx, cz, owned, landMask), island));
            }
        }
        // 释放 BulkSectionAccess 的 section 锁后才走 ChunkAccess，不能按本块是否有陆地决定是否重放。
        seabed.forEach(plan -> plan.writeTo(chunk, world, serverLevel.registryAccess()));
        land.forEach(plan -> plan.writeTo(chunk, world, serverLevel.registryAccess()));
        nature.forEach(plan -> plan.writeTo(chunk, world, serverLevel.registryAccess()));
        scattered.forEach(plan -> plan.writeTo(chunk,world,serverLevel.registryAccess()));
        SixtySecondsIslands.recordSites(serverLevel,chunk.getPos().toLong(),seabed,land,world);
        OceanWaterQuality.generate(serverLevel, chunk, world);
        var stats = SixtySecondsIslands.get(serverLevel);
        stats.generationNanos.add(System.nanoTime() - start);
        net.exmo.sixty_seconds.logic.WorkTimings.elapsed(serverLevel.getServer(),
                net.exmo.sixty_seconds.logic.WorkTimings.Work.OCEAN_GENERATION, start);
        stats.generated.increment();
    }
}
