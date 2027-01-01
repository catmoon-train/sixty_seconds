package net.exmo.sixty_seconds.island;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;

import static net.minecraft.world.level.block.Blocks.*;

/** v8 small ruins: open shelters, service equipment and damage, with two usable exits. */
final class WastelandSmallSites {
    private WastelandSmallSites() {}

    static RuinPlan.Layout common(int variant, long seed, boolean wet) {
        return build(null, null, Math.floorMod(variant, 3), seed, wet);
    }

    static RuinPlan.Layout land(SixtySecondsIsland.Type type, long seed) {
        return build(type, null, -1, seed, false);
    }

    static RuinPlan.Layout sea(OceanSeabedTerrain.Type type, long seed) {
        return build(null, type, -1, seed, true);
    }

    private static RuinPlan.Layout build(SixtySecondsIsland.Type land, OceanSeabedTerrain.Type sea,
                                         int common, long seed, boolean wet) {
        var p = new RuinPlan.Layout();
        var theme = land != null ? ExpeditionTheme.localTheme(land) : sea != null ? ExpeditionTheme.seabed(sea) : null;
        Block shell = theme == null ? MOSSY_STONE_BRICKS : theme.shell;
        Block stripe = theme == null ? OXIDIZED_COPPER : theme.stripe;
        Block empty = wet ? WATER : AIR;
        // An intact floor and broken perimeter retain the former room's shape. The central aisle stays open.
        fill(p, -4, -1, -5, 4, -1, 5, shell);
        for (int x : new int[]{-4, 4}) {
            fill(p, x, 0, -5, x, 2, 1, shell);
            fill(p, x, 3, -5, x, 3, 3, stripe);
            fill(p, x, 0, 4, x, 3, 4, shell);
        }
        fill(p, -4, 0, -5, 4, 3, -5, shell);
        fill(p, -3, 3, -4, 0, 3, 0, shell);
        fill(p, 2, 1, -5, 3, 2, -5, wet ? CYAN_STAINED_GLASS : IRON_BARS);
        fill(p, -1, 0, -5, 1, 2, -5, empty);
        fill(p, -1, 0, -4, 1, 2, 5, empty);
        int variant = common >= 0 ? common : land != null ? land.ordinal() : sea.ordinal();
        if (common == 0) { // Abandoned water/filter stop: broken tank, pipe and collection basin.
            tank(p, -2, -2, OXIDIZED_COPPER, wet);
            fill(p, 2, 0, -3, 3, 0, -1, CAULDRON);
            fill(p, -3, 2, -3, 2, 2, -3, WEATHERED_COPPER);
        } else if (common == 1) { // Emergency bivouac, torn canopy, sleeping platforms and dead stove.
            fill(p, -3, 0, -3, -2, 0, 0, GRAY_WOOL);
            fill(p, 2, 0, -3, 3, 0, 0, BROWN_WOOL);
            at(p, -3, 1, 1, SMOKER);
            fill(p, -3, 4, 2, 0, 4, 4, BROWN_TERRACOTTA);
        } else if (common == 2) { // Salvage workshop: bench, dismantled engine and broken hoist.
            fill(p, -3, 0, -3, -2, 0, 0, CRAFTING_TABLE);
            fill(p, 2, 0, -3, 3, 1, -2, POLISHED_ANDESITE);
            fill(p, 3, 2, -3, 3, 5, -3, OXIDIZED_COPPER);
            fill(p, 0, 5, -3, 3, 5, -3, OXIDIZED_COPPER);
            at(p, 0, 4, -3, wet ? PRISMARINE_WALL : CHAIN);
        } else if (land != null) {
            switch (land) {
                case TROPICAL -> { rack(p, OAK_LOG, BROWN_WOOL); at(p, -3, 1, 1, COMPOSTER); }
                case MARSH -> { tank(p, -2, -2, MUD_BRICKS, wet); rack(p, MANGROVE_LOG, MOSS_BLOCK); }
                case VOLCANIC -> { kiln(p, BLACKSTONE, MAGMA_BLOCK); at(p, -3, 0, 0, BLAST_FURNACE); }
                case CORAL -> { rack(p, STRIPPED_OAK_LOG, DEAD_BRAIN_CORAL_BLOCK); at(p, 3, 0, 0, CAULDRON); }
                case FROST -> { rack(p, SPRUCE_LOG, WHITE_WOOL); tank(p, -2, -2, PACKED_ICE, wet); }
                case PLATEAU -> { mast(p, ANDESITE, OXIDIZED_COPPER); at(p, -3, 0, -2, LODESTONE); }
                case JUNGLE -> { rack(p, JUNGLE_LOG, GREEN_STAINED_GLASS); at(p, -3, 0, 0, COMPOSTER); }
                case BARREN -> { tank(p, -2, -2, CUT_SANDSTONE, wet); at(p, 3, 0, 0, SANDSTONE_WALL); }
                case RUINS -> { rack(p, STONE_BRICKS, CHISELED_BOOKSHELF); at(p, -3, 0, 1, LECTERN); }
                case QUARANTINE -> { rack(p, WHITE_CONCRETE, RED_WOOL); fill(p, -3, 1, 1, -2, 1, 1, IRON_BARS); }
                case OIL -> { tank(p, -2, -2, BLACK_TERRACOTTA, wet); kiln(p, POLISHED_BASALT, OXIDIZED_COPPER); }
                case MILITARY -> { rack(p, GRAY_CONCRETE, GREEN_WOOL); mast(p, ANDESITE, RED_CONCRETE); }
                case ABYSS -> { mast(p, DEEPSLATE_BRICKS, SCULK); at(p, -3, 0, -2, LODESTONE); }
                case INFERNO -> { kiln(p, POLISHED_BLACKSTONE_BRICKS, MAGMA_BLOCK); tank(p, -2, -2, BASALT, wet); }
                case FORSAKEN -> { rack(p, WEATHERED_COPPER, BROWN_WOOL); mast(p, CRACKED_STONE_BRICKS, IRON_BARS); }
                case CRYSTAL -> { rack(p, CALCITE, AMETHYST_BLOCK); at(p, -3, 1, 1, TINTED_GLASS); }
                case SWAMP -> { tank(p, -2, -2, MOSSY_COBBLESTONE, wet); rack(p, MUSHROOM_STEM, BROWN_MUSHROOM_BLOCK); }
                case MESA -> { kiln(p, RED_SANDSTONE, TERRACOTTA); rack(p, DARK_OAK_LOG, COARSE_DIRT); }
                case ASHEN -> { rack(p, BASALT, GRAY_WOOL); kiln(p, TUFF_BRICKS, COAL_BLOCK); }
                case SCULK -> { mast(p, REINFORCED_DEEPSLATE, SCULK); rack(p, DEEPSLATE_TILES, CYAN_WOOL); }
                case DIAMOND -> { rack(p, DEEPSLATE, DIAMOND_ORE); mast(p, IRON_BLOCK, LIGHT_BLUE_STAINED_GLASS); }
                case SALT_DOCK -> { rack(p, OXIDIZED_COPPER, WHITE_CONCRETE_POWDER); at(p, -3, 0, 0, GRINDSTONE); }
                case RECLAIMED_FARM -> { rack(p, OAK_LOG, HAY_BLOCK); at(p, -3, 0, 0, COMPOSTER); }
                case WIND_FARM -> { mast(p, WHITE_CONCRETE, OXIDIZED_COPPER); rack(p, STONE, COPPER_BLOCK); }
                case QUARANTINE_SHIP -> { rack(p, IRON_BLOCK, RED_WOOL); tank(p, -2, -2, WHITE_CONCRETE, wet); }
                case EVACUATION -> { }
            }
        } else {
            switch (sea) {
                case ABYSSAL_PLAIN -> { mast(p, DEEPSLATE, OXIDIZED_COPPER); rack(p, ANDESITE, TUFF); }
                case KELP_FOREST -> { rack(p, DARK_PRISMARINE, DRIED_KELP_BLOCK); tank(p, -2, -2, PRISMARINE, true); }
                case CORAL_FIELD -> { rack(p, PRISMARINE_BRICKS, DEAD_BRAIN_CORAL_BLOCK); tank(p, -2, -2, CYAN_STAINED_GLASS, true); }
                case TRENCH -> { mast(p, DEEPSLATE_BRICKS, RED_CONCRETE); at(p, -3, 0, -2, LODESTONE); }
                case RIDGE -> { kiln(p, STONE_BRICKS, RAW_IRON_BLOCK); rack(p, ANDESITE, COBBLESTONE); }
                case SINKHOLE -> { mast(p, TUFF_BRICKS, OXIDIZED_COPPER); tank(p, -2, -2, DEEPSLATE, true); }
                case HYDRO_VENT -> { kiln(p, BASALT, MAGMA_BLOCK); tank(p, -2, -2, OXIDIZED_COPPER, true); }
                case MUD_FLAT -> { tank(p, -2, -2, MUD_BRICKS, true); rack(p, MANGROVE_LOG, CLAY); }
                case ROCKY_OUTCROP -> { rack(p, STONE_BRICKS, RAW_COPPER_BLOCK); mast(p, COBBLESTONE, IRON_BARS); }
                case ICEFLOOR -> { rack(p, PACKED_ICE, BLUE_ICE); tank(p, -2, -2, WHITE_CONCRETE, true); }
                case PRISMARINE_FIELD -> { rack(p, PRISMARINE, DARK_PRISMARINE); mast(p, PRISMARINE_BRICKS, SEA_LANTERN); }
                case GRAVEL_BASIN -> { rack(p, POLISHED_ANDESITE, GRAVEL); at(p, -3, 0, 0, GRINDSTONE); }
                case SUNKEN_FOREST -> { rack(p, DARK_OAK_LOG, STRIPPED_SPRUCE_LOG); mast(p, OAK_LOG, MOSS_BLOCK); }
                case CRYSTAL_BED -> { rack(p, CALCITE, AMETHYST_BLOCK); tank(p, -2, -2, TINTED_GLASS, true); }
                case TUBE_WORM_FIELD -> { rack(p, PRISMARINE, DEAD_TUBE_CORAL_BLOCK); mast(p, BASALT, RED_CONCRETE); }
                case SPONGE_BED -> { rack(p, DARK_PRISMARINE, WET_SPONGE); tank(p, -2, -2, CYAN_STAINED_GLASS, true); }
                case WRECK_FIELD -> { rack(p, DARK_OAK_LOG, OXIDIZED_COPPER); mast(p, STRIPPED_SPRUCE_LOG, IRON_BARS); }
                case ANCIENT_PAVEMENT -> { rack(p, CHISELED_STONE_BRICKS, MOSSY_STONE_BRICKS); mast(p, STONE_BRICKS, PRISMARINE); }
                case SCULK_ABYSS -> { rack(p, DEEPSLATE_TILES, SCULK); mast(p, DEEPSLATE, CYAN_CONCRETE); }
                case LAVA_SEEP -> { kiln(p, BLACKSTONE, MAGMA_BLOCK); mast(p, POLISHED_BASALT, OXIDIZED_COPPER); }
            }
        }
        // Collapsed roof, corroded braces and a dim service light show long abandonment.
        at(p, 4, 2, (seed & 1) == 0 ? -2 : 0, empty);
        at(p, -4, 1, -3, CRACKED_STONE_BRICKS);
        at(p, 3, 2, 4, wet ? SEA_LANTERN : SHROOMLIGHT);
        fill(p, -1, 0, -5, 1, 2, 5, empty);
        p.stock(-2, 0, 3, new RuinPlan.Supply(false, false, false,
                theme == null ? new String[]{"water", "food", "tool"}[Math.floorMod(variant, 3)] : theme.cargo));
        p.guard(2, 2);
        if (wet) p.waterlog();
        return p;
    }

    private static void rack(RuinPlan.Layout p, Block post, Block cargo) {
        for (int z : new int[]{-3, 0}) fill(p, 2, 0, z, 2, 2, z, post);
        fill(p, 2, 0, -2, 3, 0, -1, cargo);
        fill(p, 2, 2, -2, 3, 2, -1, post);
    }
    private static void mast(RuinPlan.Layout p, Block post, Block dish) {
        fill(p, 3, 0, -3, 3, 6, -3, post);
        fill(p, 1, 5, -3, 3, 5, -3, dish);
        at(p, 3, 3, -2, LIGHTNING_ROD);
    }
    private static void kiln(RuinPlan.Layout p, Block wall, Block core) {
        fill(p, 2, 0, -3, 3, 2, -1, wall);
        fill(p, 2, 0, -2, 2, 1, -2, core);
        fill(p, 3, 3, -3, 3, 5, -3, wall);
    }
    private static void tank(RuinPlan.Layout p, int x, int z, Block wall, boolean wet) {
        fill(p, x - 1, 0, z - 1, x + 1, 2, z + 1, wall);
        at(p, x, 2, z, wet ? WATER : AIR);
        at(p, x + 1, 1, z + 1, wet ? WATER : IRON_BARS);
    }

    /** Add a collapsed service lean-to to old templates without changing their doors or loot slots. */
    static void weather(RuinPlan.Layout p, long seed) {
        var b = p.bounds(0, 0, net.minecraft.world.level.block.Rotation.NONE);
        int x = b.x1() + 1, z = b.z0() + 1;
        fill(p, x, -1, z, x + 2, -1, z + 4, MOSSY_COBBLESTONE);
        fill(p, x + 2, 0, z, x + 2, 2, z, STRIPPED_SPRUCE_LOG);
        fill(p, x, 2, z, x + 2, 2, z + 1, SPRUCE_SLAB);
        at(p, x + 2, 0, z + 3, (seed & 1) == 0 ? COMPOSTER : CHISELED_STONE_BRICKS);
    }
    private static void at(RuinPlan.Layout p, int x, int y, int z, Block b) { p.set(new BlockPos(x, y, z), b.defaultBlockState()); }
    private static void fill(RuinPlan.Layout p, int x0, int y0, int z0, int x1, int y1, int z1, Block b) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) at(p, x, y, z, b);
    }
}
