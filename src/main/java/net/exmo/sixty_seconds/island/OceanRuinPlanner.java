package net.exmo.sixty_seconds.island;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.BulkSectionAccess;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 只缓存有限数量的纯数据规划；淘汰后可由种子和位置重建，不持有世界、区块或方块实体。 */
final class OceanRuinPlanner {
    private OceanRuinPlanner() {}

    // 只记录已通过邻格裁决的核心。测向器查询此索引不触发规划、区块访问或加载。
    private static final Cache<CellKey, BlockPos> CHARTED = CacheBuilder.newBuilder().maximumSize(1024).build();

    static long cacheSize() { return LAND.size() + SEABED.size() + CHARTED.size() + ExpeditionRoutes.cacheSize() + OceanLandscapes.cacheSize(); }

    static BlockPos nearest(OceanGeneration world, BlockPos origin) {
        long best = 768L * 768L;
        BlockPos target = null;
        for (var e : CHARTED.asMap().entrySet()) {
            if (!e.getKey().world.equals(world)) continue;
            BlockPos pos = e.getValue();
            long dx = pos.getX() - origin.getX(), dz = pos.getZ() - origin.getZ();
            long d = dx * dx + dz * dz;
            if (d < best || d == best && (target == null || pos.asLong() < target.asLong())) {
                best = d;
                target = pos;
            }
        }
        return target;
    }

    private record CellKey(int gx, int gz, OceanGeneration world) {}
    private static final Cache<CellKey, Optional<RuinPlan>> SEABED = CacheBuilder.newBuilder().maximumSize(256).build();
    // planRegion 按世界种子、海平面和撤离概率隔离了岛实例，不使用可能冲突的 island.id。
    private record LandKey(SixtySecondsIsland island,OceanGeneration world) {}
    private static final Cache<LandKey, List<RuinPlan>> LAND = CacheBuilder.newBuilder().maximumWeight(700_000)
            .weigher((LandKey key,List<RuinPlan> plans) -> Math.max(1,
                    plans.stream().mapToInt(plan -> plan.blocks().size()+plan.boxes().size()).sum())).build();

    static BlockPos information(OceanGeneration world,BlockPos from,int event) {
        BlockPos best=null;double distance=2048.0*2048;
        for(var entry:LAND.asMap().entrySet()) {
            if(!entry.getKey().world.equals(world)) continue;
            for(var plan:entry.getValue()) {
                int t=plan.template();
                boolean match=informationTemplate(event,t,false);
                double d=plan.origin().distSqr(from);if(match && d<distance) {best=plan.entrance();distance=d;}
            }
        }
        for(var entry:SEABED.asMap().entrySet()) if(entry.getKey().world.equals(world) && entry.getValue().isPresent()) {
            var plan=entry.getValue().get();
            boolean match=informationTemplate(event,plan.template(),true);
            double d=plan.origin().distSqr(from);if(match && d<distance) {best=plan.entrance();distance=d;}
        }
        return best;
    }
    static boolean informationTemplate(int event,int template,boolean seabed) {
        return switch(event) {
            case 73 -> !seabed && (template>=330 && template<=332 || template==5);
            case 74 -> !seabed && ApocalypseSites.friendly(template);
            case 38 -> seabed?template==CoastalSites.STATION:template==304 || template==315;
            case 67 -> seabed;
            case 24,30,35,72 -> true;
            default -> false;
        };
    }

    static List<RuinPlan> sites(SixtySecondsIsland island, OceanGeneration world) {
        return LAND.asMap().computeIfAbsent(new LandKey(island,world), key -> planIsland(key.island, key.world));
    }

    static List<RuinPlan> land(int x, int z, List<SixtySecondsIsland> islands, OceanGeneration world) {
        List<RuinPlan> plans = new ArrayList<>();
        for (SixtySecondsIsland island : islands) {
            for (RuinPlan plan : sites(island, world)) {
                if (plan.bounds().intersects(x, z, x + 15, z + 15)) plans.add(plan);
            }
        }
        return plans;
    }

    /** 按真实入口铺设碎石路标。支线用氧化铜区分，遇到水道、建筑和码头留空。 */
    static void trails(BulkSectionAccess bsa, int cx, int cz, List<SixtySecondsIsland> islands,
                       OceanGeneration world, SixtySecondsIslandGenerator.TerrainColumn[] columns, BitSet reserved) {
        if (!world.modern()) return;
        for (var island : islands) {
            var plans = sites(island, world);
            if (plans.isEmpty()) continue;
            BlockPos hub = plans.getFirst().entrance();
            for (int n = 0; n < plans.size(); n++) {
                BlockPos target = n == 0 ? island.dockPos() : plans.get(n).entrance();
                boolean spur = island.size == SixtySecondsIsland.Size.LARGE && n == plans.size() - 1;
                int dx = target.getX() - hub.getX(), dz = target.getZ() - hub.getZ();
                if (cx > Math.max(hub.getX(), target.getX()) + 2 || cx + 17 < Math.min(hub.getX(), target.getX())
                        || cz > Math.max(hub.getZ(), target.getZ()) + 2 || cz + 17 < Math.min(hub.getZ(), target.getZ())) continue;
                double length = Math.hypot(dx, dz);
                if (length < 1) continue;
                for (int i = 0; i < columns.length; i++) {
                    var col = columns[i];
                    if (reserved.get(i) || col == null || !col.isLand() || col.island() != island) continue;
                    int x = cx + i % 16, z = cz + i / 16;
                    int u = x - hub.getX(), v = z - hub.getZ();
                    double along = (u * dx + v * dz) / length;
                    if (along < 0 || along > length || Math.abs(u * dz - v * dx) > length * (spur ? 0.78 : 1.1)) continue;
                    var material = (int) along % 13 == 0 ? Blocks.SEA_LANTERN
                            : spur ? Blocks.OXIDIZED_CUT_COPPER : Blocks.COBBLESTONE;
                    SixtySecondsIslandGenerator.setPrimer(bsa, x, col.surface(), z, material.defaultBlockState());
                    reserved.set(i);
                }
            }
        }
    }

    private record Patch(List<SixtySecondsIsland> islands, int[] floors) {}

    static List<RuinPlan> planIsland(SixtySecondsIsland island, OceanGeneration world) {
        Map<Long, Patch> patches = new HashMap<>();
        return SixtySecondsRuins.plan(island, world, (x, z) -> {
            Patch patch = patches.computeIfAbsent(ChunkPos.asLong(x >> 4, z >> 4), key -> {
                int x0 = x & ~15, z0 = z & ~15;
                var nearby = SixtySecondsOceanWorldGen.islandsForChunk(x0, z0, x0 + 15, z0 + 15, world);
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
            if (island.shaped && !column.isLand()) {
                return SixtySecondsIslandGenerator.foundationTop(column, OceanSeabedTerrain.topAt(world, x, z));
            }
            return column.surface();
        });
    }

    static List<RuinPlan> seabed(int x, int z, OceanGeneration world) {
        List<RuinPlan> plans = new ArrayList<>();
        int spacing = OceanSeabedRuins.SPACING;
        // 所有模板的外沿小于一格网距，邻格仅作索引，最终裁剪用旋转后的真实占地。
        for (int gx = Math.floorDiv(x, spacing) - 1; gx <= Math.floorDiv(x + 15, spacing) + 1; gx++) {
            for (int gz = Math.floorDiv(z, spacing) - 1; gz <= Math.floorDiv(z + 15, spacing) + 1; gz++) {
                RuinPlan plan = candidate(gx, gz, world);
                if (plan != null && plan.bounds().intersects(x, z, x + 15, z + 15)
                        && wins(gx, gz, plan.bounds(), world)) {
                    plans.add(plan);
                    if (plan.template() == CoastalSites.STATION || ExpeditionTheme.template(plan.template()) != null
                            || world.modern() && plan.template() == 20)
                        CHARTED.put(new CellKey(gx, gz, world), plan.entrance());
                }
            }
        }
        return plans;
    }

    /** 只比较优先级更高的原始候选，不递归规划邻居，不依赖先生成了哪个区块。 */
    static boolean wins(int gx, int gz, RuinPlan.Bounds bounds, OceanGeneration world) {
        // v5 成对核心优先，平级仍按原来的坐标顺序。只查询原始候选，不递归比较胜负。
        var self = world.version() >= 5 ? candidate(gx, gz, world) : null;
        boolean paired = paired(self, world);
        for (int x = gx - 1; x <= gx + 1; x++) {
            for (int z = gz - 1; z <= gz + 1; z++) {
                boolean earlier = x < gx || x == gx && z < gz;
                if (!earlier) {
                    if (world.version() < 5 || paired || x == gx && z == gz) continue;
                    var raw = OceanSeabedRuins.plan(x, z, world);
                    if (raw == null || raw.kind != OceanSeabedRuins.Kind.CORE) continue;
                }
                RuinPlan other = candidate(x, z, world);
                if (other == null || !bounds.intersects(other.bounds())) continue;
                boolean otherPaired = paired(other, world);
                if (otherPaired == paired ? earlier : otherPaired) return false;
            }
        }
        return true;
    }

    private static boolean paired(RuinPlan plan, OceanGeneration world) {
        if (plan == null || plan.template() < 49 || plan.template() > 55) return false;
        if (world.version() < 6) return true;
        var key = plan.siteKey();
        return ExpeditionRoutes.candidate(OceanSeabedRuins.plan(key.gridX(), key.gridZ(), world), world) != null;
    }

    static RuinPlan candidate(int gx, int gz, OceanGeneration world) {
        CellKey key = new CellKey(gx, gz, world);
        return SEABED.asMap().computeIfAbsent(key, cell -> {
            var site = world.modern() ? OceanSeabedRuins.plan(gx, gz, world)
                    : OceanSeabedRuins.legacyPlan(gx, gz, world.seed());
            if (site == null) return Optional.empty();
            var paired = ExpeditionRoutes.candidate(site, world);
            if (paired != null) return Optional.of(paired);
            Rotation rotation = Rotation.getRandom(RandomSource.create(site.seed ^ 0xD1AEL));
            if (world.version() >= 8 && site.kind == OceanSeabedRuins.Kind.WRECK) {
                boolean common = (site.seed & 3) == 0;
                int variant = (int) Long.remainderUnsigned(site.seed >>> 8, 3);
                var layout = common ? WastelandSmallSites.common(variant, site.seed, true)
                        : WastelandSmallSites.sea(site.habitat, site.seed);
                var small = layout.fit(RuinPlan.SiteKey.seabed(site.centerX, site.centerZ),
                        common ? 220 + variant : 140 + site.habitat.ordinal(), site.seed, rotation,
                        site.centerX, site.centerZ, (u, v) -> OceanSeabedTerrain.topAt(world, u, v), world.seaY());
                return small != null && clearSite(small.bounds(), world) ? Optional.of(small) : Optional.empty();
            }
            if (world.version() >= 6 && (site.kind == OceanSeabedRuins.Kind.CORE && !CoastalSites.researchSite(site)
                    || site.kind == OceanSeabedRuins.Kind.WRECK && (site.seed & 4) != 0)) {
                var theme = ExpeditionTheme.seabed(site.habitat);
                boolean core = site.kind == OceanSeabedRuins.Kind.CORE;
                int id = core ? theme.sea : 140 + site.habitat.ordinal();
                var layout = core ? ExpeditionLayout.build(theme, true, site.seed, (site.seed & 8) != 0, world.version() >= 8 ? 8 : 6)
                        : ExpeditionLayout.remnant(theme, site.seed, true);
                var local = layout.fit(RuinPlan.SiteKey.seabed(site.centerX, site.centerZ), id, site.seed, rotation,
                        site.centerX, site.centerZ, (u, v) -> OceanSeabedTerrain.topAt(world, u, v), world.seaY());
                if (local != null && clearSite(local.bounds(), world))
                    return Optional.of(core ? CoastalSites.buoy(local, world, theme.buoy(local)) : local);
            }
            RuinPlan plan = world.landmarks() && CoastalSites.researchSite(site)
                    ? CoastalSites.station(site, rotation, world)
                    : OceanSeabedRuins.fit(site, rotation, world.seaY(),
                    (x, z) -> OceanSeabedTerrain.topAt(world, x, z));
            return plan != null && clearSite(plan.bounds(), world) ? Optional.of(plan) : Optional.empty();
        }).orElse(null);
    }

    static boolean clearSite(RuinPlan.Bounds b, OceanGeneration world) {
        if (b.intersects(-12, -12, 12, 12)) return false;
        var nearby = SixtySecondsOceanWorldGen.islandsForChunk(b.x0(), b.z0(), b.x1(), b.z1(), world);
        for (var island : nearby) {
            if (island.isEvacuation || island.type == SixtySecondsIsland.Type.EVACUATION
                    || b.intersects(island.dockX - 12, island.dockZ - 12, island.dockX + 12, island.dockZ + 12)) {
                return false;
            }
        }
        if (world.modern() && !nearby.isEmpty()) {
            for (int x = b.x0(); x <= b.x1(); x++) for (int z = b.z0(); z <= b.z1(); z++) {
                if (SixtySecondsIslandGenerator.columnAt(nearby, x, z) != null) return false;
            }
        }
        return true;
    }
}
