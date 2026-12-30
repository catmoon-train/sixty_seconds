package net.exmo.sixty_seconds.island;

import com.mojang.logging.LogUtils;
import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.config.SixtySecondsConfig;
import net.exmo.sixty_seconds.config.SixtySecondsConfigStore;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.BulkSectionAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

import java.util.BitSet;
import java.util.List;
import java.util.Map;

/**
 * 海洋世界地形生成（worldgen feature 路径）。
 *
 * <p>该 feature 挂在 biome_modifier 的 {@code raw_generation} step 上，仅当所在维度使用会执行
 * biome feature 的生成器（如 noise 生成器）时才会触发。海洋维度因此改用 noise 生成器而非 flat，
 * 以保证本 feature 能正常生成海床与岛屿。
 */
public final class SixtySecondsOceanFeature extends Feature<NoneFeatureConfiguration> {

    private static final Logger LOGGER = LogUtils.getLogger();

    static final int BEDROCK_Y = 10;
    static final int SAND_TOP = 12;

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
        SixtySecondsConfig config = SixtySecondsConfigStore.current(serverLevel)
                .orElseGet(SixtySecondsConfig::new);
        int seaY = config.oceanSeaY;
        long worldSeed = serverLevel.getSeed();
        try (BulkSectionAccess bsa = new BulkSectionAccess(level)) {
            int x0 = cx, z0 = cz, x1 = cx + 15, z1 = cz + 15;
            // 1) 海床骨架（含 20 种水下地形）
            writeSeafloor(bsa, x0, z0, x1, z1, seaY, worldSeed);
            // 1b) 海床废墟城市（20 种建筑，物资箱多于海岛）
            writeSeabedCities(bsa, x0, z0, x1, z1, worldSeed, seaY);
            // 2) 岛屿骨架 + 装饰 + 废墟 + 物资箱
            writeIslands(bsa, config, x0, z0, x1, z1, worldSeed);
        }
    }

    /** 先合并所有相交区域的岛体，再在最终地表放置装饰，避免后写的水裙边切开邻岛。 */
    private static void writeIslands(BulkSectionAccess bsa, SixtySecondsConfig config,
            int x0, int z0, int x1, int z1, long worldSeed) {
        List<SixtySecondsIsland> islands = SixtySecondsOceanWorldGen.islandsForChunk(
                x0, z0, x1, z1, config, worldSeed);
        if (islands.isEmpty()) return;

        Map<SixtySecondsIsland, BitSet> land = SixtySecondsIslandGenerator.buildPatchPrimer(bsa, islands, x0, z0);
        land.forEach((island, columns) -> {
            SixtySecondsIslandGenerator.PrimerPlacer placer =
                    new SixtySecondsIslandGenerator.PrimerPlacer(bsa, x0, z0, columns);
            SixtySecondsIslandGenerator.decorate(placer, island);
            if (!island.isEvacuation) {
                SixtySecondsRuins.placeAll(placer, island);
            }
        });
    }

    /** 写海床 primer（含 20 种水下地形，不触发更新）。 */
    private static void writeSeafloor(BulkSectionAccess bsa, int x0, int z0, int x1, int z1, int seaY, long worldSeed) {
        OceanSeabedTerrain.applyChunk(bsa, x0, z0, x1, z1, seaY, worldSeed);
    }

    /** 在海床上确定性散布废墟城市建筑（每座 2~4 个物资箱）。 */
    private static void writeSeabedCities(BulkSectionAccess bsa, int x0, int z0, int x1, int z1,
            long worldSeed, int seaY) {
        int gMinX = Math.floorDiv(x0, OceanSeabedRuins.SPACING) - 1;
        int gMaxX = Math.floorDiv(x1, OceanSeabedRuins.SPACING) + 1;
        int gMinZ = Math.floorDiv(z0, OceanSeabedRuins.SPACING) - 1;
        int gMaxZ = Math.floorDiv(z1, OceanSeabedRuins.SPACING) + 1;
        SixtySecondsIslandGenerator.PrimerPlacer placer = new SixtySecondsIslandGenerator.PrimerPlacer(bsa, x0, z0);
        for (int gx = gMinX; gx <= gMaxX; gx++) {
            for (int gz = gMinZ; gz <= gMaxZ; gz++) {
                OceanSeabedRuins.Placement b = OceanSeabedRuins.plan(gx, gz, worldSeed);
                if (b == null) continue;
                int half = 12;
                if (x1 < b.centerX - half || x0 > b.centerX + half) continue;
                if (z1 < b.centerZ - half || z0 > b.centerZ + half) continue;
                int floorY = OceanSeabedTerrain.topAt(worldSeed, b.centerX, b.centerZ, seaY);
                OceanSeabedRuins.placeAll(placer, b, seaY, floorY);
            }
        }
    }

    private static void setPrimer(BulkSectionAccess bsa, int x, int y, int z, BlockState state) {
        LevelChunkSection section = bsa.getSection(new BlockPos(x, y, z));
        if (section != null) {
            section.setBlockState(x & 15, y & 15, z & 15, state, false);
        }
    }
}
