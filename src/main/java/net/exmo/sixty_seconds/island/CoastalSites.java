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

    private static final Block COLD = Blocks.SEA_LANTERN;

    static boolean defenseIsland(SixtySecondsIsland island) {
        return island.type == SixtySecondsIsland.Type.MILITARY
                || island.type == SixtySecondsIsland.Type.RUINS
                || island.level >= 4 && island.type != SixtySecondsIsland.Type.SCULK
                && island.type != SixtySecondsIsland.Type.DIAMOND && (OceanGeneration.mix(island.seed) & 3) == 0;
    }

    static int damage(long seed) { return Math.floorMod(OceanGeneration.mix(seed ^ 0xDA6EL), 3); }

    static RuinPlan.Layout post(long seed, int level) {
        return IslandBlueprints.load("coastal/post",false);
    }

    static RuinPlan station(OceanSeabedRuins.Placement site, Rotation rotation, OceanGeneration world) {
        return station(site, rotation, world,
                (x, z) -> OceanSeabedTerrain.topAt(world, x, z));
    }

    static RuinPlan station(OceanSeabedRuins.Placement site, Rotation rotation, OceanGeneration world,
                            java.util.function.IntBinaryOperator height) {
        var architecture=IslandBlueprints.load("coastal/station",true);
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
