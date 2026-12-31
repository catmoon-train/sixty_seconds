package net.exmo.sixty_seconds.island;

import net.exmo.sixty_seconds.entity.OceanFloorMonsterEntity;
import net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity.Variant;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** v5 主题共享一份陆地主位和一个海底核心。宽度、长度均为不含外围净空的奇数。 */
enum ExpeditionTheme {
    DOCK(42, "dockyard", 45, 61, 37, 53, Blocks.WEATHERED_COPPER, Blocks.YELLOW_CONCRETE,
            "material", Variant.BRUTE, OceanFloorMonsterEntity.Variant.WRAITH),
    FARM(43, "granary", 39, 49, 31, 45, Blocks.MUD_BRICKS, Blocks.LIME_TERRACOTTA,
            "food", Variant.HOWLER, OceanFloorMonsterEntity.Variant.HERMIT_CRAB),
    WIND(44, "substation", 41, 55, 35, 47, Blocks.LIGHT_GRAY_CONCRETE, Blocks.BLUE_CONCRETE,
            "tool", Variant.SPITTER, OceanFloorMonsterEntity.Variant.EEL),
    SHIP(45, "triage", 43, 67, 33, 51, Blocks.WHITE_CONCRETE, Blocks.RED_CONCRETE,
            "medicine", Variant.HOWLER, OceanFloorMonsterEntity.Variant.WRAITH),
    FOUNDRY(46, "foundry", 47, 55, 35, 43, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.ORANGE_CONCRETE,
            "material", Variant.CINDERLING, OceanFloorMonsterEntity.Variant.URCHIN),
    FROST(47, "hospital", 45, 49, 37, 49, Blocks.SMOOTH_QUARTZ, Blocks.LIGHT_BLUE_CONCRETE,
            "medicine", Variant.FROSTLING, OceanFloorMonsterEntity.Variant.GUARDIAN),
    SHELTER(48, "shelter", 49, 57, 41, 63, Blocks.DEEPSLATE_TILES, Blocks.CYAN_WOOL,
            "tool", Variant.STALKER, OceanFloorMonsterEntity.Variant.LURKER);

    final int land, sea, landX, landZ, seaX, seaZ;
    final String key, cargo;
    final Block shell, stripe;
    final Variant guard;
    final OceanFloorMonsterEntity.Variant diver;

    ExpeditionTheme(int id, String key, int width, int length, int wetWidth, int wetLength, Block shell,
                    Block stripe, String cargo, Variant guard, OceanFloorMonsterEntity.Variant diver) {
        land = id;
        sea = id + 7;
        this.key = key;
        landX = width / 2;
        landZ = length / 2;
        seaX = wetWidth / 2;
        seaZ = wetLength / 2;
        this.shell = shell;
        this.stripe = stripe;
        this.cargo = cargo;
        this.guard = guard;
        this.diver = diver;
    }

    private static final ExpeditionTheme[] THEMES = values();

    static ExpeditionTheme template(int id) {
        for (var theme : THEMES) if (theme.land == id || theme.sea == id) return theme;
        return null;
    }

    static ExpeditionTheme of(SixtySecondsIsland island) {
        if (island.type == null || island.isEvacuation) return null;
        return switch (island.type) {
            case SALT_DOCK -> DOCK;
            case RECLAIMED_FARM -> FARM;
            case WIND_FARM -> WIND;
            case QUARANTINE_SHIP -> SHIP;
            case VOLCANIC, ASHEN -> FOUNDRY;
            case FROST -> FROST;
            case SCULK, ABYSS -> SHELTER;
            default -> null;
        };
    }

    static boolean alternate(SixtySecondsIsland home, OceanGeneration world) {
        // 只读取比本岛优先的同主题原始候选，绝不在规划过程中请求邻岛的规划结果。
        boolean layout = (OceanGeneration.mix(home.seed ^ 0x1A70L) & 1) != 0;
        int x = home.centerX, z = home.centerZ, range = 2200;
        var near = SixtySecondsOceanWorldGen.islandsForChunk(x - range, z - range, x + range, z + range, world);
        for (var other : near) {
            if (other.seed >= home.seed || of(other) != of(home) || !world.largeSite(other)
                    || other.distSqr(x + 0.5, z + 0.5) > range * range) continue;
            if (((OceanGeneration.mix(other.seed ^ 0x1A70L) & 1) != 0) == layout) return !layout;
        }
        return layout;
    }

    static BlockPos local(RuinPlan plan, int x, int y, int z) {
        return plan.origin().offset(new BlockPos(x, y, z).rotate(plan.rotation()));
    }

    BlockPos buoy(RuinPlan plan) { return local(plan, -5, 0, seaZ - 1); }
    BlockPos shaft(RuinPlan plan) { return local(plan, 9, 0, -10); }
}
