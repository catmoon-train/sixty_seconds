package net.exmo.sixty_seconds.island;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import net.exmo.sixty_seconds.config.SixtySecondsConfig;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 只缓存有限数量的纯数据规划；淘汰后可由种子和位置重建，不持有世界、区块或方块实体。 */
final class OceanRuinPlanner {
    private OceanRuinPlanner() {}

    private record CellKey(int gx, int gz, long seed, int seaY, float evacuationChance) {}
    private static final Cache<CellKey, Optional<RuinPlan>> SEABED = CacheBuilder.newBuilder().maximumSize(256).build();
    // planRegion 按世界种子、海平面和撤离概率隔离了岛实例，不使用可能冲突的 island.id。
    private static final Cache<SixtySecondsIsland, List<RuinPlan>> LAND = CacheBuilder.newBuilder().maximumSize(128).build();

    static List<RuinPlan> land(int x, int z, List<SixtySecondsIsland> islands, SixtySecondsConfig config, long seed) {
        List<RuinPlan> plans = new ArrayList<>();
        for (SixtySecondsIsland island : islands) {
            for (RuinPlan plan : LAND.asMap().computeIfAbsent(island, key -> planIsland(key, config, seed))) {
                if (plan.bounds().intersects(x, z, x + 15, z + 15)) plans.add(plan);
            }
        }
        return plans;
    }

    private record Patch(List<SixtySecondsIsland> islands, int[] floors) {}

    static List<RuinPlan> planIsland(SixtySecondsIsland island, SixtySecondsConfig config, long seed) {
        Map<Long, Patch> patches = new HashMap<>();
        return SixtySecondsRuins.plan(island, (x, z) -> {
            Patch patch = patches.computeIfAbsent(ChunkPos.asLong(x >> 4, z >> 4), key -> {
                int x0 = x & ~15, z0 = z & ~15;
                var nearby = SixtySecondsOceanWorldGen.islandsForChunk(x0, z0, x0 + 15, z0 + 15, config, seed);
                return new Patch(nearby, SixtySecondsIslandGenerator.joinFloors(nearby, x0, z0));
            });
            var column = SixtySecondsIslandGenerator.finalColumn(patch.islands, patch.floors, x, z);
            // 外伸段可用本岛的浅水列，但不能占用邻岛、撤离点或其他码头的落点。
            if (column == null || column.island() != island) return RuinPlan.UNSUITABLE;
            if (Math.abs(x) <= 12 && Math.abs(z) <= 12) return RuinPlan.UNSUITABLE;
            for (var other : patch.islands) {
                if (other == island) continue;
                if (Math.abs(x - other.dockX) <= 12 && Math.abs(z - other.dockZ) <= 12) return RuinPlan.UNSUITABLE;
                if ((other.isEvacuation || other.type == SixtySecondsIsland.Type.EVACUATION)
                        && other.distSqr(x + 0.5, z + 0.5) <= (double) other.radius * other.radius) return RuinPlan.UNSUITABLE;
            }
            return column.surface();
        });
    }

    static List<RuinPlan> seabed(int x, int z, SixtySecondsConfig config, long seed) {
        List<RuinPlan> plans = new ArrayList<>();
        int spacing = OceanSeabedRuins.SPACING;
        // 所有模板的外沿小于一格网距，邻格仅作索引，最终裁剪用旋转后的真实占地。
        for (int gx = Math.floorDiv(x, spacing) - 1; gx <= Math.floorDiv(x + 15, spacing) + 1; gx++) {
            for (int gz = Math.floorDiv(z, spacing) - 1; gz <= Math.floorDiv(z + 15, spacing) + 1; gz++) {
                RuinPlan plan = candidate(gx, gz, config, seed);
                if (plan != null && plan.bounds().intersects(x, z, x + 15, z + 15)
                        && wins(gx, gz, plan.bounds(), config, seed)) plans.add(plan);
            }
        }
        return plans;
    }

    /** 只比较优先级更高的原始候选，不递归规划邻居，不依赖先生成了哪个区块。 */
    private static boolean wins(int gx, int gz, RuinPlan.Bounds bounds, SixtySecondsConfig config, long seed) {
        for (int x = gx - 1; x <= gx; x++) {
            for (int z = gz - 1; z <= gz + 1 && (x < gx || z < gz); z++) {
                RuinPlan other = candidate(x, z, config, seed);
                if (other != null && bounds.intersects(other.bounds())) return false;
            }
        }
        return true;
    }

    private static RuinPlan candidate(int gx, int gz, SixtySecondsConfig config, long seed) {
        CellKey key = new CellKey(gx, gz, seed, config.oceanSeaY, config.evacuationIslandChance);
        return SEABED.asMap().computeIfAbsent(key, cell -> {
            var site = OceanSeabedRuins.plan(gx, gz, seed);
            if (site == null) return Optional.empty();
            Rotation rotation = Rotation.getRandom(RandomSource.create(site.seed ^ 0xD1AEL));
            RuinPlan plan = OceanSeabedRuins.fit(site, rotation, cell.seaY,
                    (x, z) -> OceanSeabedTerrain.topAt(seed, x, z, cell.seaY));
            if (plan == null) return Optional.empty();
            var b = plan.bounds();
            if (b.intersects(-12, -12, 12, 12)) return Optional.empty();
            for (var island : SixtySecondsOceanWorldGen.islandsForChunk(b.x0(), b.z0(), b.x1(), b.z1(), config, seed)) {
                if (island.isEvacuation || island.type == SixtySecondsIsland.Type.EVACUATION
                        || b.intersects(island.dockX - 12, island.dockZ - 12, island.dockX + 12, island.dockZ + 12)) {
                    return Optional.empty();
                }
            }
            return Optional.of(plan);
        }).orElse(null);
    }
}
