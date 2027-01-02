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
            "tool", Variant.STALKER, OceanFloorMonsterEntity.Variant.LURKER),
    HOTEL(56, "hotel", 39, 47, 35, 47, Blocks.SMOOTH_SANDSTONE, Blocks.ORANGE_CONCRETE,
            "medicine", Variant.HOWLER, OceanFloorMonsterEntity.Variant.GUARDIAN),
    SLUICE(57, "sluice", 41, 49, 35, 47, Blocks.MANGROVE_PLANKS, Blocks.GREEN_CONCRETE,
            "water", Variant.SPITTER, OceanFloorMonsterEntity.Variant.HERMIT_CRAB),
    DESAL(58, "desal", 43, 51, 35, 47, Blocks.PRISMARINE, Blocks.WHITE_CONCRETE,
            "water", Variant.RUNNER, OceanFloorMonsterEntity.Variant.URCHIN),
    RADAR(59, "radar", 39, 53, 35, 47, Blocks.STONE_BRICKS, Blocks.RED_CONCRETE,
            "tool", Variant.SPITTER, OceanFloorMonsterEntity.Variant.EEL),
    NURSERY(60, "nursery", 41, 47, 35, 47, Blocks.JUNGLE_PLANKS, Blocks.LIME_STAINED_GLASS,
            "food", Variant.STALKER, OceanFloorMonsterEntity.Variant.LURKER),
    TANK(61, "reservoir", 43, 49, 35, 47, Blocks.CUT_SANDSTONE, Blocks.BLUE_TERRACOTTA,
            "water", Variant.BRUTE, OceanFloorMonsterEntity.Variant.HERMIT_CRAB),
    TRANSIT(62, "transit", 39, 51, 35, 47, Blocks.LIGHT_GRAY_CONCRETE, Blocks.YELLOW_CONCRETE,
            "material", Variant.HOWLER, OceanFloorMonsterEntity.Variant.WRAITH),
    WARD(63, "ward", 41, 53, 35, 47, Blocks.QUARTZ_BRICKS, Blocks.PURPLE_STAINED_GLASS,
            "medicine", Variant.HOWLER, OceanFloorMonsterEntity.Variant.URCHIN),
    REFINERY(64, "refinery", 43, 47, 35, 47, Blocks.POLISHED_BLACKSTONE, Blocks.WAXED_COPPER_BLOCK,
            "material", Variant.BRUTE, OceanFloorMonsterEntity.Variant.EEL),
    GEOTHERMAL(65, "geothermal", 39, 49, 35, 47, Blocks.POLISHED_BASALT, Blocks.ORANGE_TERRACOTTA,
            "material", Variant.CINDERLING, OceanFloorMonsterEntity.Variant.URCHIN),
    RADIO(66, "radio_camp", 41, 51, 35, 47, Blocks.SPRUCE_PLANKS, Blocks.WHITE_WOOL,
            "food", Variant.STALKER, OceanFloorMonsterEntity.Variant.LURKER),
    MINE(67, "crystal_mine", 43, 53, 35, 47, Blocks.CALCITE, Blocks.AMETHYST_BLOCK,
            "tool", Variant.JUGGERNAUT, OceanFloorMonsterEntity.Variant.GUARDIAN),
    FILTER(68, "filter_works", 39, 47, 35, 47, Blocks.MUD_BRICKS, Blocks.YELLOW_TERRACOTTA,
            "water", Variant.SPITTER, OceanFloorMonsterEntity.Variant.LURKER),
    FREIGHT(69, "freight", 41, 49, 35, 47, Blocks.RED_SANDSTONE, Blocks.GRAY_CONCRETE,
            "material", Variant.BRUTE, OceanFloorMonsterEntity.Variant.HERMIT_CRAB),
    DRILL(70, "drill", 43, 51, 35, 47, Blocks.DEEPSLATE_BRICKS, Blocks.LIGHT_BLUE_STAINED_GLASS,
            "tool", Variant.JUGGERNAUT, OceanFloorMonsterEntity.Variant.WRAITH),
    FIRE(71, "fire_station", 39, 53, 35, 47, Blocks.GRAY_CONCRETE, Blocks.RED_TERRACOTTA,
            "tool", Variant.CINDERLING, OceanFloorMonsterEntity.Variant.EEL),
    MONITOR(72, "rift_monitor", 41, 47, 35, 47, Blocks.DARK_PRISMARINE, Blocks.SEA_LANTERN,
            "tool", Variant.STALKER, OceanFloorMonsterEntity.Variant.GUARDIAN);

    final int land, sea, landX, landZ, seaX, seaZ;
    final String key, cargo;
    final Block shell, stripe;
    final Variant guard;
    final OceanFloorMonsterEntity.Variant diver;

    ExpeditionTheme(int id, String key, int width, int length, int wetWidth, int wetLength, Block shell,
                    Block stripe, String cargo, Variant guard, OceanFloorMonsterEntity.Variant diver) {
        land = id;
        sea = id + (id < 56 ? 7 : 20);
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

    static ExpeditionTheme land(SixtySecondsIsland island, OceanGeneration world) {
        if (world.version() < 5) return null;
        if (world.version() < 6 || island.type == null) return of(island);
        if ((island.type == SixtySecondsIsland.Type.ASHEN || island.type == SixtySecondsIsland.Type.ABYSS)
                && (OceanGeneration.mix(island.seed ^ 0xA55EL) & 1) != 0) return of(island);
        return localTheme(island.type);
    }

    static ExpeditionTheme localTheme(SixtySecondsIsland.Type type) {
        return switch (type) {
            case TROPICAL -> HOTEL;
            case MARSH -> SLUICE;
            case CORAL -> DESAL;
            case PLATEAU -> RADAR;
            case JUNGLE -> NURSERY;
            case BARREN -> TANK;
            case RUINS -> TRANSIT;
            case QUARANTINE -> WARD;
            case OIL -> REFINERY;
            case INFERNO -> GEOTHERMAL;
            case FORSAKEN -> RADIO;
            case CRYSTAL -> MINE;
            case SWAMP -> FILTER;
            case MESA -> FREIGHT;
            case DIAMOND -> DRILL;
            case ASHEN -> FIRE;
            case ABYSS -> MONITOR;
            case VOLCANIC -> FOUNDRY;
            case FROST -> FROST;
            case SCULK -> SHELTER;
            case SALT_DOCK -> DOCK;
            case RECLAIMED_FARM -> FARM;
            case WIND_FARM -> WIND;
            case QUARANTINE_SHIP -> SHIP;
            case MILITARY, EVACUATION, NUCLEAR, SUNKEN_CITY, FLESH_MOUNTAIN, MEGASTRUCTURE -> null;
        };
    }

    static ExpeditionTheme seabed(OceanSeabedTerrain.Type type) {
        return switch (type) {
            case ABYSSAL_PLAIN -> HOTEL;
            case MUD_FLAT -> SLUICE;
            case CORAL_FIELD -> DESAL;
            case RIDGE -> RADAR;
            case KELP_FOREST -> NURSERY;
            case SPONGE_BED -> TANK;
            case ANCIENT_PAVEMENT -> TRANSIT;
            case TUBE_WORM_FIELD -> WARD;
            case HYDRO_VENT -> REFINERY;
            case LAVA_SEEP -> GEOTHERMAL;
            case SUNKEN_FOREST -> RADIO;
            case CRYSTAL_BED -> MINE;
            case SCULK_ABYSS -> FILTER;
            case GRAVEL_BASIN -> FREIGHT;
            case ROCKY_OUTCROP -> DRILL;
            case SINKHOLE -> FIRE;
            case PRISMARINE_FIELD -> MONITOR;
            case WRECK_FIELD -> DOCK;
            case TRENCH -> SHELTER;
            case ICEFLOOR -> FROST;
        };
    }

    static boolean alternate(SixtySecondsIsland home, OceanGeneration world) {
        // 只读取比本岛优先的同主题原始候选，绝不在规划过程中请求邻岛的规划结果。
        boolean layout = (OceanGeneration.mix(home.seed ^ 0x1A70L) & 1) != 0;
        int x = home.centerX, z = home.centerZ, range = 2200;
        var near = SixtySecondsOceanWorldGen.islandsForChunk(x - range, z - range, x + range, z + range, world);
        for (var other : near) {
            if (other.seed >= home.seed || land(other, world) != land(home, world) || !world.largeSite(other)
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
