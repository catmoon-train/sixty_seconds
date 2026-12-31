package net.exmo.sixty_seconds.island;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;

/** Version 7 equipment, secondary work areas and route markings. Existing versions keep their layouts. */
final class ExpeditionDetails {
    private final RuinPlan.Layout plan;
    private final ExpeditionTheme theme;
    private final boolean wet, alternate;
    private final int w, d;

    private ExpeditionDetails(RuinPlan.Layout plan, ExpeditionTheme theme, boolean wet, boolean alternate) {
        this.plan = plan; this.theme = theme; this.wet = wet; this.alternate = alternate;
        w = wet ? theme.seaX : theme.landX;
        d = wet ? theme.seaZ : theme.landZ;
    }

    static void apply(RuinPlan.Layout plan, ExpeditionTheme theme, boolean wet, boolean alternate) {
        new ExpeditionDetails(plan, theme, wet, alternate).build();
    }

    private void at(int x, int y, int z, Block block) {
        if (Math.abs(x) > w - 1 || Math.abs(z) > d - 7 || z <= -d + 8) return;
        if (Math.abs(x) <= 2 || z >= -12 && z <= -8) return;
        if (x >= -11 && x <= -7 && z >= -9 && z <= 11) return;
        if (y <= 3 && (z >= 8 && z <= 12 || z >= -5 && z <= -3)) return;
        plan.set(new BlockPos(x, y, z), block.defaultBlockState());
    }

    private void box(int x0, int y0, int z0, int x1, int y1, int z1, Block block) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++)
            for (int z = z0; z <= z1; z++) at(x, y, z, block);
    }

    private void post(int x, int z, int height, Block block) { box(x, 0, z, x, height, z, block); }
    private void bench(int x, int z, Block equipment) {
        box(x - 1, 0, z, x + 1, 0, z + 2, SMOOTH_STONE_SLAB);
        at(x, 1, z + 1, equipment);
        at(x + 1, 1, z, SEA_LANTERN);
    }
    private void ring(int x, int y, int z, int radius, Block block) {
        for (int a = -radius; a <= radius; a++) for (int b = -radius; b <= radius; b++)
            if (Math.abs(a * a + b * b - radius * radius) <= radius) at(x + a, y, z + b, block);
    }

    private void build() {
        int x = w - 4, side = alternate ? -1 : 1;
        Block clear = wet ? WATER : AIR;
        // A service aisle connects the equipment's front and rear. It has no additional loot slots.
        box(x - 2, 0, -7, x + 2, 2, 7, clear);
        switch (theme) {
            case DOCK -> {
                for (int z : new int[]{-6, 6}) { post(x - 2, z, 10, IRON_BLOCK); post(x + 2, z, 10, IRON_BLOCK); }
                box(x - 2, 10, -6, x + 2, 10, 6, WEATHERED_COPPER);
                box(x, 5, side * 5, x, 9, side * 5, CHAIN);
                bench(x, 1, ANVIL);
            }
            case FARM -> {
                for (int z : new int[]{-6, 1, 5}) { ring(x, 4, z, 2, MUD_BRICKS); at(x, 4, z, wet ? WET_SPONGE : HAY_BLOCK); }
                box(x - 2, 6, -6, x - 2, 6, 6, DARK_OAK_SLAB);
                bench(x, 2, COMPOSTER);
            }
            case WIND -> {
                for (int z : new int[]{-6, 0, 6}) { post(x, z, 6, WAXED_COPPER_BLOCK); at(x, 7, z, LIGHTNING_ROD); }
                box(x - 2, 5, -6, x - 2, 5, 6, LIGHT_BLUE_STAINED_GLASS);
                bench(x, 2, IRON_BLOCK);
            }
            case SHIP -> {
                for (int z : new int[]{-6, 0, 5}) { bench(x, z, WHITE_WOOL); post(x + 2, z, 4, IRON_BARS); at(x + 1, 4, z, SEA_LANTERN); }
                box(x - 1, 5, -6, x + 1, 5, 6, RED_WOOL);
            }
            case FOUNDRY -> {
                for (int z : new int[]{-6, 2}) { ring(x, 3, z, 2, POLISHED_BLACKSTONE); at(x, 3, z, wet ? OBSIDIAN : MAGMA_BLOCK); }
                bench(x, 4, ANVIL);
                box(x - 2, 8, -6, x + 2, 8, 6, CUT_COPPER);
            }
            case FROST -> {
                for (int z : new int[]{-6, 0, 5}) { box(x - 1, 0, z, x + 1, 3, z + 1, PACKED_ICE); at(x, 2, z, LIGHT_BLUE_STAINED_GLASS); }
                bench(x, 2, WHITE_WOOL);
                box(x + 2, 4, -6, x + 2, 4, 6, WAXED_COPPER_BLOCK);
            }
            case SHELTER -> {
                for (int z : new int[]{-6, 0, 5}) { box(x, 0, z, x + 2, 4, z + 1, GRAY_WOOL); at(x + 1, 2, z, CYAN_WOOL); }
                bench(x - 1, 2, NOTE_BLOCK);
            }
            case HOTEL -> {
                for (int z : new int[]{-6, 0, 5}) for (int y : new int[]{0, 3}) {
                    box(x - 1, y, z, x + 1, y, z + 1, SPRUCE_SLAB); at(x + 1, y + 1, z, WHITE_WOOL);
                }
                bench(x, 2, CAULDRON);
            }
            case SLUICE -> {
                for (int z : new int[]{-6, 0, 6}) { post(x - 2, z, 7, MANGROVE_FENCE); post(x + 2, z, 7, MANGROVE_FENCE); }
                box(x - 2, 6, 0, x + 2, 6, 0, WAXED_CUT_COPPER);
                bench(x, 2, CHISELED_STONE_BRICKS);
            }
            case DESAL -> {
                for (int z : new int[]{-6, 0, 6}) { box(x - 1, 0, z, x + 1, 3, z, PRISMARINE_BRICKS); at(x, 2, z, WET_SPONGE); }
                box(x + 2, 4, -6, x + 2, 4, 6, WHITE_STAINED_GLASS);
                bench(x, 2, CAULDRON);
            }
            case RADAR -> {
                post(x, 0, 7, IRON_BARS);
                for (int y = 7; y <= 10; y++) ring(x, y, 0, y - 7, QUARTZ_SLAB);
                at(x, 11, 0, LIGHTNING_ROD); bench(x, 4, LODESTONE);
            }
            case NURSERY -> {
                for (int z : new int[]{-6, 0, 6}) {
                    box(x - 2, 0, z, x + 2, 0, z + 1, wet ? DRIED_KELP_BLOCK : MOSS_BLOCK);
                    box(x - 2, 4, z, x + 2, 4, z + 1, LIME_STAINED_GLASS);
                    post(x + 2, z, 3, JUNGLE_FENCE);
                }
                bench(x, 2, COMPOSTER);
            }
            case TANK -> {
                for (int z : new int[]{-6, 0, 6}) for (int y = 2; y <= 5; y++) ring(x, y, z, 2, CUT_SANDSTONE);
                bench(x, 2, CAULDRON);
            }
            case TRANSIT -> {
                for (int z : new int[]{-6, 0, 6}) { box(x - 2, 0, z, x + 2, 2, z + 1, YELLOW_TERRACOTTA); box(x - 1, 2, z, x + 1, 2, z + 1, BLACK_STAINED_GLASS); }
                box(x + side, 4, -6, x + side, 4, 6, IRON_BARS); bench(x, 2, SMOOTH_STONE);
            }
            case WARD -> {
                for (int z : new int[]{-6, 0, 6}) { bench(x, z, WHITE_WOOL); box(x + 2, 0, z, x + 2, 3, z + 1, PURPLE_STAINED_GLASS); }
            }
            case REFINERY -> {
                for (int z : new int[]{-6, 5}) { post(x, z, 12, CUT_COPPER); ring(x, 5, z, 2, IRON_BARS); ring(x, 9, z, 2, IRON_BARS); }
                box(x - 2, 5, -6, x - 2, 5, 5, OXIDIZED_COPPER); bench(x, 1, CAULDRON);
            }
            case GEOTHERMAL -> {
                for (int z : new int[]{-6, 0, 6}) { post(x, z, 7, POLISHED_BASALT); ring(x, 7, z, 2, BLACKSTONE); at(x, 8, z, wet ? OBSIDIAN : MAGMA_BLOCK); }
                bench(x, 2, LODESTONE);
            }
            case RADIO -> {
                post(x, 0, 16, IRON_BARS);
                for (int y : new int[]{7, 11, 15}) box(x - 2, y, -1, x + 2, y, 1, WHITE_WOOL);
                bench(x, 4, NOTE_BLOCK); bench(x, -7, JUKEBOX);
            }
            case MINE -> {
                for (int z : new int[]{-6, 0, 6}) { box(x - 2, 0, z, x + 2, 0, z + 1, CALCITE); post(x + side, z, 3 + Math.floorMod(z, 3), AMETHYST_BLOCK); }
                bench(x, 2, SMOOTH_STONE);
            }
            case FILTER -> {
                for (int z : new int[]{-6, 0, 6}) { box(x - 2, 0, z, x + 2, 1, z + 1, MUD_BRICKS); box(x - 1, 2, z, x + 1, 2, z, wet ? GRAY_WOOL : BROWN_MUSHROOM_BLOCK); }
                bench(x, 2, COMPOSTER);
            }
            case FREIGHT -> {
                for (int z : new int[]{-6, 0, 6}) { box(x - 2, 0, z, x + 2, 3, z + 1, GRAY_TERRACOTTA); at(x, 2, z, ORANGE_TERRACOTTA); }
                box(x - 2, 8, -6, x + 2, 8, 6, IRON_BARS); bench(x, 2, ANVIL);
            }
            case DRILL -> {
                post(x, 0, 13, DEEPSLATE_BRICKS);
                for (int y = 3; y < 12; y += 2) box(x - 2, y, -1, x + 2, y, 1, IRON_BLOCK);
                bench(x, 4, CALCITE);
            }
            case FIRE -> {
                box(x - 2, 0, 0, x + 2, 2, 6, RED_TERRACOTTA);
                box(x - 1, 2, 5, x + 1, 2, 6, CYAN_STAINED_GLASS);
                for (int z = -6; z <= 5; z++) { at(x - 1, 4, z, IRON_BARS); at(x + 1, 4, z, IRON_BARS); }
                bench(x, -7, CAULDRON);
            }
            case MONITOR -> {
                for (int z : new int[]{-6, 0, 6}) { post(x, z, 10, DARK_PRISMARINE); for (int y = 2; y <= 10; y += 2) at(x + 1, y, z, y % 4 == 0 ? SEA_LANTERN : WHITE_CONCRETE); }
                bench(x, 2, LODESTONE);
            }
        }
        // Restore a traversable inspection aisle with visible return markers after equipment placement.
        box(x - 2, 0, -7, x - 2, 2, 7, clear);
        for (int z = -6; z <= 6; z += 3) { at(x - 2, -1, z, SHROOMLIGHT); at(x - 1, -1, z, theme.stripe); }
    }
}
