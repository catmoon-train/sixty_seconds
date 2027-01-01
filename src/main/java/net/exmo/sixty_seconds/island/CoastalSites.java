package net.exmo.sixty_seconds.island;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;

/** 末日海防线。局部南方为入口，破损和货位不得改变楼梯、主廊及撤退井。 */
final class CoastalSites {
    static final int POST = 40, STATION = 41;
    /** 只改造约一半核心，保留有生态附楼的旧式城区。 */
    static boolean researchSite(OceanSeabedRuins.Placement site) {
        return site.kind == OceanSeabedRuins.Kind.CORE && (OceanGeneration.mix(site.seed ^ 0x5EAL) & 1) == 0;
    }

    private static final Block RUST = Blocks.WEATHERED_COPPER;
    private static final Block FRAME = Blocks.POLISHED_DEEPSLATE;
    private static final Block COLD = Blocks.SEA_LANTERN;
    private static final Block WARM = Blocks.SHROOMLIGHT;
    private final RuinPlan.Layout layout = new RuinPlan.Layout();

    static boolean defenseIsland(SixtySecondsIsland island) {
        return island.type == SixtySecondsIsland.Type.MILITARY
                || island.type == SixtySecondsIsland.Type.RUINS
                || island.level >= 4 && island.type != SixtySecondsIsland.Type.SCULK
                && island.type != SixtySecondsIsland.Type.DIAMOND && (OceanGeneration.mix(island.seed) & 3) == 0;
    }

    private void fill(int x, int y, int z, int endX, int endY, int endZ, Block block) {
        for (int i = x; i <= endX; i++) for (int j = y; j <= endY; j++) for (int k = z; k <= endZ; k++) {
            layout.set(new BlockPos(i, j, k), block.defaultBlockState());
        }
    }

    private void at(int x, int y, int z, Block block) {
        layout.set(new BlockPos(x, y, z), block.defaultBlockState());
    }

    private void stock(int x, int y, int z, String category, boolean vault) {
        if (!layout.stock(x, y, z, new RuinPlan.Supply(vault, false, vault, category))) {
            throw new IllegalStateException("Invalid coastal supply slot " + x + "," + y + "," + z);
        }
    }

    static int damage(long seed) { return Math.floorMod(OceanGeneration.mix(seed ^ 0xDA6EL), 3); }

    static RuinPlan.Layout post(long seed, int level) {
        var site = new CoastalSites();
        site.buildPost(seed, level);
        return site.layout;
    }

    private void buildPost(long seed, int level) {
        int damage = damage(seed);
        fill(-12, -1, -15, 12, -1, 15, Blocks.CRACKED_STONE_BRICKS);
        for (int side : new int[]{-1, 1}) {
            fill(-12, 0, side * 15, 12, 2, side * 15, Blocks.GRAY_CONCRETE);
            fill(side * 12, 0, -15, side * 12, 2, 15, Blocks.STONE_BRICKS);
            for (int z = -14; z <= 14; z += 4) fill(12 * side, 0, z, 12 * side, 3, z, RUST);
            fill(side * 3, 0, 15, side * 3, 4, 15, FRAME);
            for (int y = 1; y < 4; y++) at(3 * side, y, 15, y == 2 ? Blocks.BLACK_CONCRETE : Blocks.YELLOW_CONCRETE);
            for (int z = 5; z < 14; z += 4) {
                at(2 * side, -1, z, Blocks.YELLOW_CONCRETE);
                fill(3 * side, 0, z, side * 3 + 1, 0, z, Blocks.SMOOTH_SANDSTONE);
            }
        }
        fill(-2, 0, 15, 2, 3, 15, Blocks.AIR);
        fill(-12, 0, 7, -12, 3, 10, Blocks.AIR);
        // 旧模块共用同一局部坐标和旋转。先搭骨架，再清出穿堂、维修道和货架。
        SixtySecondsRuins.build(layout, 10, new BlockPos(7, 0, 9), RandomSource.create(seed), level);
        SixtySecondsRuins.build(layout, 7, new BlockPos(-6, 0, 1), RandomSource.create(seed ^ 71), level);
        SixtySecondsRuins.build(layout, 1, new BlockPos(9, 0, -2), RandomSource.create(seed ^ 17), level);
        fill(3, 0, 9, 8, 2, 11, Blocks.AIR);
        fill(4, 0, 7, 6, 1, 8, Blocks.AIR);
        fill(5, 0, 7, 5, 0, 8, Blocks.GREEN_WOOL);
        at(5, 0, 6, Blocks.WHITE_WOOL);
        at(7, 0, 7, Blocks.SMITHING_TABLE);
        fill(8, 0, 6, 8, 2, 8, RUST);
        for (int z = 6; z <= 8; z++) at(8, z == 7 ? 2 : 1, z, Blocks.CYAN_CONCRETE);
        fill(-10, 0, -3, -9, 2, 9, Blocks.AIR);
        fill(-8, 0, -2, -7, 2, 4, Blocks.AIR);
        fill(-6, 0, 0, -6, 2, 3, Blocks.BARREL);
        fill(-5, 0, 1, -3, 1, 2, Blocks.AIR);
        // 翻车和沉陷的集装箱。封闭水槽上沿与院地齐平。
        fill(-8, 0, 8, -6, 1, 12, Blocks.ORANGE_TERRACOTTA);
        for (int z : new int[]{8, 12}) fill(-8, 2, z, -7, 2, z, Blocks.BLACK_CONCRETE);
        fill(-5, -3, 10, -2, -2, 14, FRAME);
        fill(-5, -1, 10, -2, -1, 14, FRAME);
        fill(-4, -1, 11, -3, -1, 13, Blocks.WATER);
        at(-4, -1, 12, RUST);
        at(-4, 0, 12, Blocks.BARREL);
        // 维修栈道通向仓库西墙，不受货场坍塌影响。
        fill(-10, -1, -2, -9, -1, 8, Blocks.SPRUCE_PLANKS);
        for (int z = -2; z <= 8; z += 5) at(-10, -1, z, Blocks.OXIDIZED_COPPER);
        // 三个事故现场分别切断货车旁的捷径、封住东侧或开放医疗棚。
        if (damage == 0) {
            fill(-8, 0, 5, -4, 1, 6, Blocks.SPRUCE_PLANKS);
            fill(-8, 2, 5, -6, 2, 5, RUST);
        } else if (damage == 1) {
            fill(2, 0, 2, 6, 1, 3, Blocks.COAL_BLOCK);
            fill(5, 2, 2, 7, 2, 2, Blocks.BASALT);
            at(3, 2, 3, Blocks.MAGMA_BLOCK);
        } else {
            fill(-5, 0, 6, -3, 0, 7, Blocks.WHITE_WOOL);
            fill(-5, 1, 6, -5, 3, 6, Blocks.RED_WOOL);
            fill(-6, 2, 6, -4, 2, 6, Blocks.RED_WOOL);
        }
        // 指挥室。南侧双梯、仓后西梯与独立东向撤退梯都接到同一层。
        fill(-9, 3, -12, 8, 3, -7, FRAME);
        for (int x : new int[]{-8, 8}) {
            for (int z : new int[]{-12, -7}) fill(x, 0, z, x, 7, z, RUST);
            fill(x, 4, -12, x, 6, -7, Blocks.GRAY_STAINED_GLASS);
        }
        fill(-8, 4, -12, 8, 6, -12, Blocks.GRAY_CONCRETE);
        fill(-7, 4, -7, 7, 6, -7, Blocks.LIGHT_GRAY_STAINED_GLASS);
        fill(-8, 7, -12, 8, 7, -7, RUST);
        fill(-7, 7, -11, -5, 7, -9, Blocks.AIR);
        fill(-1, 4, -7, 1, 6, -7, Blocks.AIR);
        fill(-8, 4, -10, -8, 6, -8, Blocks.AIR);
        fill(8, 4, -10, 8, 6, -9, Blocks.AIR);
        for (int i = 0; i < 4; i++) {
            for (int x : new int[]{-9, -1, 0, 1}) layout.step(new BlockPos(x, i, -3 - i), Direction.NORTH);
            for (int z : new int[]{-10, -9}) {
                fill(9 + i, 0, z, 9 + i, 6, z, Blocks.AIR);
                layout.step(new BlockPos(9 + i, 3 - i, z), Direction.WEST);
            }
        }
        fill(-3, 4, -11, 3, 4, -11, Blocks.CARTOGRAPHY_TABLE);
        at(0, 5, -11, Blocks.OAK_SIGN);
        at(0, 6, -12, COLD);
        // 断裂天线，断开的横梁压在屋面上。
        for (int x : new int[]{4, 6}) fill(x, 8, -11, x, x == 4 ? 16 : 13, -11, RUST);
        for (int y = 9; y <= 13; y += 2) fill(4, y, -11, 6, y, -11, Blocks.RED_CONCRETE);
        fill(0, 8, -9, 5, 8, -9, Blocks.IRON_BARS);
        at(4, 17, -11, COLD);
        stock(5, 0, 10, "tool", false);
        stock(-4, 0, 1, new String[]{"material", "water", "medicine"}[damage], false);
        stock(6, 4, -10, "weapon", true);
        layout.guard(4, -2);
        layout.guard(-4, -5);
        layout.guard(8, 3);
    }

    static RuinPlan station(OceanSeabedRuins.Placement site, Rotation rotation, OceanGeneration world) {
        return station(site, rotation, world,
                (x, z) -> OceanSeabedTerrain.topAt(world, x, z));
    }

    static RuinPlan station(OceanSeabedRuins.Placement site, Rotation rotation, OceanGeneration world,
                            java.util.function.IntBinaryOperator height) {
        var build = new CoastalSites();
        if(world.version()<10) build.buildStation(site.seed);
        var architecture=world.version()>=10?IslandBlueprints.load("coastal/station",true):build.layout;
        var plan = architecture.fit(RuinPlan.SiteKey.seabed(site.centerX, site.centerZ), STATION, site.seed,
                rotation, site.centerX, site.centerZ, height, world.seaY());
        if (plan == null) return null;
        return buoy(plan, world, plan.origin().offset(new BlockPos(-4, 0, 17).rotate(rotation)));
    }

    static RuinPlan buoy(RuinPlan plan, OceanGeneration world, BlockPos anchor) {
        // 浮标只沿已预留的列上伸，绝不在邻块直接放置。
        var blocks = new LinkedHashMap<>(plan.blocks());
        for (int y = anchor.getY(); y <= world.seaY() + 2; y++) {
            var state = y == world.seaY() + 2 ? COLD.defaultBlockState()
                    : y >= world.seaY() - 1 ? Blocks.CYAN_CONCRETE.defaultBlockState()
                    : Blocks.CHAIN.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true);
            blocks.put(anchor.atY(y), state);
        }
        return new RuinPlan(plan.siteKey(), plan.template(), plan.seed(), plan.rotation(), plan.origin(), plan.entrance(),
                plan.bounds(), Collections.unmodifiableMap(blocks), plan.boxes(), plan.encounterPoints());
    }

    private void buildStation(long seed) {
        RandomSource wear = RandomSource.create(OceanGeneration.mix(seed ^ 0xC12AL));
        fill(-16, -1, -20, 16, -1, 20, Blocks.DARK_PRISMARINE);
        OceanSeabedRuins.build(layout, 20, BlockPos.ZERO, wear);
        OceanSeabedRuins.build(layout, 0, new BlockPos(0, 0, 2), wear);
        OceanSeabedRuins.build(layout, 14, new BlockPos(0, 0, -15), wear);
        OceanSeabedRuins.build(layout, 13, new BlockPos(-10, 0, 0), wear);
        // 穹顶横肋和非承重玻璃。仅玻璃破损，冲刷口每站不同。
        fill(-7, 0, -7, 7, 8, 8, Blocks.WATER);
        for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) {
            double r = Math.hypot(x, z);
            if (r > 8.5) continue;
            int roof = 3 + (int) Math.round(Math.sqrt(Math.max(0, 64 - r * r)));
            boolean rib = x == 0 || z == 0 || Math.abs(x) == Math.abs(z);
            if (r > 7.4) fill(x, 0, z, x, roof, z, rib ? RUST : Blocks.CYAN_STAINED_GLASS);
            at(x, roof, z, rib ? FRAME : wear.nextInt(7) == 0 ? Blocks.WATER : Blocks.LIGHT_BLUE_STAINED_GLASS);
        }
        // 接驳环南侧保留完整回转水域，右塔垂直、左塔倾斜。
        for (int side : new int[]{-1, 1}) {
            fill(side * 5, 0, 13, side * 5, 5, 13, RUST);
            for (int y = 0; y < 15; y++) {
                int x = side * (11 + (side < 0 ? y / 4 : 0));
                fill(x, y, 9, x + 1, y, 10, y == 14 ? COLD : y % 5 == 4 ? Blocks.WHITE_CONCRETE : FRAME);
            }
            // 实验台、破裂的培养管与两个侧舱。
            fill(5 * side, 0, -3, 5 * side, 0, 3, Blocks.PRISMARINE_BRICKS);
            for (int z : new int[]{-3, 3}) {
                fill(5 * side, 1, z, 5 * side, wear.nextInt(3) + 1, z, Blocks.LIME_STAINED_GLASS);
            }
            at(5 * side, 1, 0, COLD);
        }
        fill(-5, 5, 13, 5, 5, 13, Blocks.CYAN_CONCRETE);
        fill(-2, 0, -15, 2, 3, 20, Blocks.WATER);
        for (int z = -12; z <= 20; z += 4) at(0, -1, z, COLD);
        // 西侧断管开口沿夹层接入冷库背面，东侧前室通向开放的暖光竖井。
        int bend = -11 - damage(seed);
        fill(bend - 2, 3, -15, bend + 2, 3, 7, RUST);
        fill(bend - 2, 0, -15, bend - 2, 2, 7, FRAME);
        fill(bend + 2, 0, -15, bend + 2, 2, 7, Blocks.CYAN_STAINED_GLASS);
        fill(bend - 1, 0, -16, bend + 1, 2, 10, Blocks.WATER);
        fill(bend, 0, 6, 0, 2, 8, Blocks.WATER);
        fill(bend, 0, -16, 0, 2, -14, Blocks.WATER);
        for (int z = -14; z < 8; z += 5) at(bend, -1, z, Blocks.OXIDIZED_COPPER);
        fill(0, 0, -10, 14, 3, -8, Blocks.WATER);
        fill(11, 0, -11, 15, 15, -7, Blocks.WATER);
        for (int x : new int[]{11, 15}) for (int z : new int[]{-11, -7}) {
            fill(x, 0, z, x, 7, z, RUST);
            for (int y = 1; y <= 7; y += 3) at(x, y, z, WARM);
        }
        for (int x = 4; x <= 13; x += 3) at(x, -1, -9, WARM);
        fill(2, 0, -17, 3, 2, -16, Blocks.WATER);
        fill(-4, 0, 12, -3, 2, 14, Blocks.WATER);
        fill(3, 0, 12, 4, 2, 14, Blocks.WATER);
        at(3, 0, 13, FRAME);
        layout.set(new BlockPos(3, 1, 13), Blocks.OAK_SIGN.defaultBlockState()
                .setValue(BlockStateProperties.WATERLOGGED, true));
        stock(-3, 0, 14, "tool", false);
        stock(3, 0, 2, "medicine", false);
        stock(-3, 0, -2, "water", false);
        stock(bend - 1, 0, -5, "material", false);
        stock(6, 0, -10, "food", false);
        stock(2, 0, -17, "weapon", true);
        layout.guard(3, -5);
        layout.guard(-3, 4);
    }

    record Destination(String label, BlockPos pos) {}

    // 只在生成航线牌所在区块时查询纯数据。不要在缓存构建过程中递归请求另一类地点。
    static Destination destination(RuinPlan from, OceanGeneration world) {
        var theme = ExpeditionTheme.template(from.template());
        if (theme != null) return ExpeditionRoutes.destination(from, theme, world);
        int x = from.origin().getX(), z = from.origin().getZ();
        var nearby = SixtySecondsOceanWorldGen.islandsForChunk(x - 800, z - 800, x + 800, z + 800, world);
        if (from.template() == POST) {
            var home = nearby.stream().filter(i -> i.seed == from.siteKey().islandSeed()).findFirst().orElseThrow();
            int spacing = OceanSeabedRuins.SPACING;
            int cx = Math.floorDiv(home.dockX, spacing), cz = Math.floorDiv(home.dockZ, spacing);
            for (int r = 0; r <= 7; r++) for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                int gx = cx + dx, gz = cz + dz;
                var site = OceanSeabedRuins.plan(gx, gz, world);
                if (site == null || !researchSite(site)) continue;
                var target = OceanRuinPlanner.candidate(gx, gz, world);
                if (target != null && target.template() == STATION && OceanRuinPlanner.wins(gx, gz, target.bounds(), world)) {
                    return new Destination("tidal", target.origin().offset(new BlockPos(-4, 0, 17).rotate(target.rotation())));
                }
            }
            var plans = OceanRuinPlanner.sites(home, world);
            return plans.size() > 1 ? new Destination("cache", plans.getLast().entrance()) : new Destination("dock", home.dockPos());
        }
        return nearby.stream().filter(world::largeSite)
                .sorted(Comparator.comparingDouble(i -> i.distSqr(x, z))).limit(2)
                .flatMap(i -> OceanRuinPlanner.sites(i, world).stream()).filter(p -> p.template() == POST)
                .map(p -> new Destination("coast", p.entrance())).findFirst()
                .orElseGet(() -> new Destination("exit", from.origin().offset(new BlockPos(13, 0, -9).rotate(from.rotation()))));
    }

    static void chart(SignBlockEntity sign, Destination to, net.minecraft.core.HolderLookup.Provider registries) {
        SignText text = new SignText().setColor(net.minecraft.world.item.DyeColor.CYAN).setHasGlowingText(true)
                .setMessage(0, Component.translatable("sign.sixty_seconds." + to.label()))
                .setMessage(1, Component.literal("X " + to.pos().getX()))
                .setMessage(2, Component.literal("Z " + to.pos().getZ()));
        // 生成期方块实体尚未绑定 Level，setText 会尝试通知邻块。按原版 NBT 在本块初始化。
        var nbt = new net.minecraft.nbt.CompoundTag();
        var ops = registries.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        var encoded = SignText.DIRECT_CODEC.encodeStart(ops, text).getOrThrow();
        nbt.put("front_text", encoded);
        nbt.put("back_text", encoded.copy());
        nbt.putBoolean("is_waxed", true);
        sign.loadCustomOnly(nbt, registries);
    }
}
