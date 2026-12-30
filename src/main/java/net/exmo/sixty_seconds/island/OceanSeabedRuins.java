package net.exmo.sixty_seconds.island;

import net.exmo.sixty_seconds.island.SixtySecondsIslandGenerator.Placer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.IntBinaryOperator;

/**
 * 海床废墟：21 种建筑模板。按格规划，外壳与物资共用同一条通水走廊。
 *
 * <p>建筑以确定性网格散布于海床（每约 56 格一座，约 3% 留空形成间隔，高密度海底城市），每座由世界种子确定性决定类型与朝向抖动，
 * 保证同一世界稳定重现。
 */
public final class OceanSeabedRuins {

    private OceanSeabedRuins() {
    }

    public static final int TEMPLATE_COUNT = 21;
    /** 城市建筑网格间距（方块）。调小以在海床更密集地出现废墟城市（110 → 56，密度约 4 倍）。 */
    public static final int SPACING = 56;

    /** 建筑落位信息（由 {@link #plan} 确定性生成）。 */
    public static final class Placement {
        public final int type;
        public final int centerX, centerZ;
        public final long seed;
        public Placement(int type, int centerX, int centerZ, long seed) {
            this.type = type;
            this.centerX = centerX;
            this.centerZ = centerZ;
            this.seed = seed;
        }
    }

    private static final String[] CATS = {"food", "water", "medicine", "tool", "material", "weapon"};
    private static final BlockState WATER = Blocks.WATER.defaultBlockState();
    private static final BlockState STONE_BRICK = Blocks.STONE_BRICKS.defaultBlockState();
    private static final BlockState MOSS = Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
    private static final BlockState PRISM = Blocks.PRISMARINE.defaultBlockState();
    private static final BlockState DPRISM = Blocks.DARK_PRISMARINE.defaultBlockState();

    /** 按网格确定性规划一座建筑；返回 null 表示该格留空。 */
    public static Placement plan(int gx, int gz, long worldSeed) {
        long h = worldSeed ^ (gx * 0x9E3779B97F4A7C15L) ^ (gz * 0xBF58476D1CE4E5B9L);
        h ^= (h >>> 33);
        h *= 0xFF51AFD7ED558CCDL;
        h ^= (h >>> 33);
        if ((h & 63) < 2) return null; // 约 3% 留空（高密度）
        int type = (int) Long.remainderUnsigned(h >>> 3, TEMPLATE_COUNT);
        int jxoff = (int) Long.remainderUnsigned(h >>> 8, 41) - 20;
        int jzoff = (int) Long.remainderUnsigned(h >>> 16, 41) - 20;
        int cx = gx * SPACING + 28 + jxoff;
        int cz = gz * SPACING + 28 + jzoff;
        long seed = h ^ 0xC17AB1EL;
        return new Placement(type, cx, cz, seed);
    }

    static RuinPlan fit(Placement b, Rotation rotation, int seaY, IntBinaryOperator height) {
        RuinPlan.Layout layout = new RuinPlan.Layout();
        build(layout, b.type, BlockPos.ZERO, RandomSource.create(b.seed));
        openAndStock(layout, b.type, RandomSource.create(b.seed ^ 0xB0A5L));
        return layout.fit(RuinPlan.SiteKey.seabed(b.centerX, b.centerZ), b.type, b.seed, rotation,
                b.centerX, b.centerZ, height, seaY);
    }

    private static void build(Placer p, int type, BlockPos o, RandomSource rng) {
        switch (type) {
            case 0 -> domedHabitat(p, o, rng);
            case 1 -> pillarHall(p, o, rng);
            case 2 -> brokenDome(p, o, rng);
            case 3 -> sunkenTower(p, o, rng);
            case 4 -> archGate(p, o, rng);
            case 5 -> amphitheater(p, o, rng);
            case 6 -> warehouseBlock(p, o, rng);
            case 7 -> statuePlaza(p, o, rng);
            case 8 -> streetBlock(p, o, rng);
            case 9 -> fountainSquare(p, o, rng);
            case 10 -> barracks(p, o, rng);
            case 11 -> templeRuin(p, o, rng);
            case 12 -> lighthouseBase(p, o, rng);
            case 13 -> pipelineJunction(p, o, rng);
            case 14 -> cryoVault(p, o, rng);
            case 15 -> observatory(p, o, rng);
            case 16 -> marketStalls(p, o, rng);
            case 17 -> bridgeSpan(p, o, rng);
            case 18 -> cistern(p, o, rng);
            case 19 -> cathedral(p, o, rng);
            case 20 -> cityCore(p, o, rng);
            default -> warehouseBlock(p, o, rng);
        }
    }

    /** 稀有的海底城市核心：可进入的中央广场、四座塔楼和高密度物资区。 */
    private static void cityCore(Placer p, BlockPos o, RandomSource rng) {
        int radius = 12;
        pad(p, o, radius, radius);

        // 外墙和四个入口。
        walls(p, o, radius, radius, 0, 2, PRISM);
        for (int y = 0; y <= 2; y++) {
            set(p, o, 0, y, -radius, WATER);
            set(p, o, 0, y, radius, WATER);
            set(p, o, -radius, y, 0, WATER);
            set(p, o, radius, y, 0, WATER);
        }

        // 中央广场、十字街道和城市中心灯塔。
        for (int dx = -8; dx <= 8; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                set(p, o, dx, -1, dz, STONE_BRICK);
                set(p, o, dz, -1, dx, STONE_BRICK);
            }
        }
        col(p, o, 0, 0, 0, 4, PRISM);
        set(p, o, 0, 5, 0, Blocks.SEA_LANTERN.defaultBlockState());

        // 四角残存塔楼，作为远距离可见的探索地标。
        int[] corners = {-9, 9};
        for (int dx : corners) {
            for (int dz : corners) {
                col(p, o, dx, dz, 0, 5, DPRISM);
                set(p, o, dx, 6, dz, Blocks.SEA_LANTERN.defaultBlockState());
            }
        }
    }

    private static void domedHabitat(Placer p, BlockPos o, RandomSource rng) {
        pad(p, o, 5, 5);
        walls(p, o, 5, 5, 0, 4, PRISM);
        // 圆顶：用阶梯状缩进模拟
        for (int i = 1; i <= 4; i++) {
            int r = 5 - i;
            walls(p, o, r, r, 4 + i, 4 + i, DPRISM);
        }
        set(p, o, 0, 6, 0, Blocks.SEA_LANTERN.defaultBlockState());
    }

    private static void pillarHall(Placer p, BlockPos o, RandomSource rng) {
        pad(p, o, 7, 4);
        walls(p, o, 7, 4, 0, 5, STONE_BRICK);
        for (int dx = -6; dx <= 6; dx += 3) {
            col(p, o, dx, -4, 0, 6, Blocks.QUARTZ_PILLAR.defaultBlockState());
            col(p, o, dx, 4, 0, 6, Blocks.QUARTZ_PILLAR.defaultBlockState());
        }
        set(p, o, 0, 6, 0, Blocks.SEA_LANTERN.defaultBlockState());
    }

    private static void brokenDome(Placer p, BlockPos o, RandomSource rng) {
        pad(p, o, 6, 6);
        walls(p, o, 6, 6, 0, 3, Blocks.CRACKED_STONE_BRICKS.defaultBlockState());
        // 破损顶：只部分封顶
        walls(p, o, 6, 6, 4, 4, Blocks.CRACKED_STONE_BRICKS.defaultBlockState());
        set(p, o, -3, 5, -3, Blocks.CRACKED_STONE_BRICKS.defaultBlockState());
        set(p, o, 4, 5, 2, Blocks.CRACKED_STONE_BRICKS.defaultBlockState());
    }

    private static void sunkenTower(Placer p, BlockPos o, RandomSource rng) {
        pad(p, o, 3, 3);
        walls(p, o, 3, 3, 0, 14, STONE_BRICK);
        // 顶部倒塌缺口
        set(p, o, 0, 14, 0, WATER);
        set(p, o, 2, 13, 2, WATER);
        set(p, o, 0, 15, 0, Blocks.SEA_LANTERN.defaultBlockState());
    }

    private static void archGate(Placer p, BlockPos o, RandomSource rng) {
        pad(p, o, 7, 3);
        col(p, o, -6, 0, 0, 8, STONE_BRICK);
        col(p, o, 6, 0, 0, 8, STONE_BRICK);
        for (int y = 6; y <= 8; y++) for (int dx = -6; dx <= 6; dx++) set(p, o, dx, y, 0, STONE_BRICK);
        set(p, o, 0, 9, 0, Blocks.SEA_LANTERN.defaultBlockState());
    }

    private static void amphitheater(Placer p, BlockPos o, RandomSource rng) {
        pad(p, o, 8, 8);
        for (int tier = 0; tier < 4; tier++) {
            int r = 8 - tier;
            walls(p, o, r, r, tier, tier, MOSS);
        }
        set(p, o, 0, 0, 0, Blocks.SEA_LANTERN.defaultBlockState());
    }

    private static void warehouseBlock(Placer p, BlockPos o, RandomSource rng) {
        pad(p, o, 6, 5);
        BlockState shell = Blocks.POLISHED_ANDESITE.defaultBlockState();
        walls(p, o, 6, 5, 0, 4, shell);
        box(p, o, -6, -5, 6, 5, 5, 5, shell);
        // 两排货架靠外，中央留通道，侧壁破口通向货架后方。
        for (int x : new int[]{-3, 3}) {
            for (int z : new int[]{-3, 0, 3}) col(p, o, x, z, 0, 3, DPRISM);
            for (int y : new int[]{1, 3}) box(p, o, x, -3, x, 3, y, y, Blocks.OAK_PLANKS.defaultBlockState());
            set(p, o, x, 4, 0, Blocks.SEA_LANTERN.defaultBlockState());
        }
        box(p, o, -6, 1, -6, 3, 0, 2, WATER);
        set(p, o, 0, 3, 5, Blocks.SEA_LANTERN.defaultBlockState());
        set(p, o, 0, 5, -2, WATER);
    }

    private static void statuePlaza(Placer p, BlockPos o, RandomSource rng) {
        pad(p, o, 7, 7);
        col(p, o, 0, 0, 0, 7, Blocks.QUARTZ_BLOCK.defaultBlockState());
        set(p, o, 0, 8, 0, Blocks.SMOOTH_QUARTZ.defaultBlockState());
    }

    private static void streetBlock(Placer p, BlockPos o, RandomSource rng) {
        pad(p, o, 8, 8);
        for (int x : new int[]{-5, 5}) for (int z : new int[]{-5, 5}) {
            walls(p, o.offset(x, 0, z), 2, 2, 0, 3, MOSS);
            col(p, o, x, z - 2, 0, 2, WATER);
        }
    }

    private static void fountainSquare(Placer p, BlockPos o, RandomSource rng) {
        pad(p, o, 6, 6);
        walls(p, o, 6, 6, 0, 1, STONE_BRICK);
        col(p, o, 0, 0, 0, 1, Blocks.SMOOTH_STONE.defaultBlockState());
        set(p, o, 0, 2, 0, Blocks.WATER.defaultBlockState());
        set(p, o, 0, 3, 0, Blocks.SEA_LANTERN.defaultBlockState());
    }

    private static void barracks(Placer p, BlockPos o, RandomSource rng) {
        pad(p, o, 7, 4);
        BlockState brick = Blocks.BRICKS.defaultBlockState();
        walls(p, o, 7, 4, 0, 2, brick);
        box(p, o, -7, -4, 7, 4, 3, 3, brick);
        for (int x : new int[]{-4, 4}) for (int z : new int[]{-2, 0, 2}) col(p, o, x, z, 0, 2, brick);
    }

    private static void templeRuin(Placer p, BlockPos o, RandomSource rng) {
        pad(p, o, 6, 6);
        walls(p, o, 6, 6, 0, 4, Blocks.CHISELED_STONE_BRICKS.defaultBlockState());
        for (int dx = -5; dx <= 5; dx += 5) col(p, o, dx, -6, 0, 7, Blocks.CHISELED_STONE_BRICKS.defaultBlockState());
        for (int dx = -5; dx <= 5; dx += 5) col(p, o, dx, 6, 0, 7, Blocks.CHISELED_STONE_BRICKS.defaultBlockState());
        for (int y = 5; y <= 7; y++) { set(p, o, -5, y, -6, Blocks.CHISELED_STONE_BRICKS.defaultBlockState()); set(p, o, 5, y, 6, Blocks.CHISELED_STONE_BRICKS.defaultBlockState()); }
        set(p, o, 0, 8, 0, Blocks.SEA_LANTERN.defaultBlockState());
    }

    private static void lighthouseBase(Placer p, BlockPos o, RandomSource rng) {
        pad(p, o, 3, 3);
        walls(p, o, 3, 3, 0, 12, Blocks.WHITE_CONCRETE.defaultBlockState());
        for (int y = 0; y <= 12; y += 3) walls(p, o, 3, 3, y, y, Blocks.RED_CONCRETE.defaultBlockState());
        set(p, o, 0, 13, 0, Blocks.SEA_LANTERN.defaultBlockState());
    }

    private static void pipelineJunction(Placer p, BlockPos o, RandomSource rng) {
        pad(p, o, 6, 6);
        for (int dx = -6; dx <= 6; dx++) col(p, o, dx, 0, 0, 2, Blocks.COPPER_BLOCK.defaultBlockState());
        for (int dz = -6; dz <= 6; dz++) col(p, o, 0, dz, 0, 2, Blocks.COPPER_BLOCK.defaultBlockState());
        set(p, o, 0, 3, 0, Blocks.COPPER_BLOCK.defaultBlockState());
    }

    private static void cryoVault(Placer p, BlockPos o, RandomSource rng) {
        pad(p, o, 4, 4);
        BlockState ice = Blocks.PACKED_ICE.defaultBlockState();
        walls(p, o, 4, 4, 0, 4, ice);
        box(p, o, -4, -4, 4, 4, 5, 5, ice);
        for (int x : new int[]{-3, 3}) box(p, o, x, -2, x, 2, 0, 1, Blocks.BLUE_ICE.defaultBlockState());
        set(p, o, 0, 3, 4, Blocks.SEA_LANTERN.defaultBlockState());
        set(p, o, 0, 5, 0, Blocks.BLUE_ICE.defaultBlockState());
    }

    private static void observatory(Placer p, BlockPos o, RandomSource rng) {
        pad(p, o, 5, 5);
        walls(p, o, 5, 5, 0, 4, Blocks.POLISHED_DEEPSLATE.defaultBlockState());
        for (int i = 1; i <= 3; i++) walls(p, o, 5 - i, 5 - i, 4 + i, 4 + i, Blocks.DEEPSLATE_TILES.defaultBlockState());
        set(p, o, 0, 8, 0, Blocks.AMETHYST_BLOCK.defaultBlockState());
    }

    private static void marketStalls(Placer p, BlockPos o, RandomSource rng) {
        pad(p, o, 7, 5);
        for (int dx = -6; dx <= 6; dx += 3) {
            col(p, o, dx, -5, 0, 2, Blocks.OAK_FENCE.defaultBlockState());
            col(p, o, dx, 5, 0, 2, Blocks.OAK_FENCE.defaultBlockState());
            for (int dz = -5; dz <= 5; dz++) set(p, o, dx, 3, dz, Blocks.OAK_SLAB.defaultBlockState());
        }
    }

    private static void bridgeSpan(Placer p, BlockPos o, RandomSource rng) {
        pad(p, o, 9, 2);
        for (int dx = -9; dx <= 9; dx++) {
            set(p, o, dx, 0, -2, Blocks.STONE_BRICKS.defaultBlockState());
            set(p, o, dx, 0, 2, Blocks.STONE_BRICKS.defaultBlockState());
            set(p, o, dx, 1, -2, Blocks.STONE_BRICKS.defaultBlockState());
            set(p, o, dx, 1, 2, Blocks.STONE_BRICKS.defaultBlockState());
        }
    }

    private static void cistern(Placer p, BlockPos o, RandomSource rng) {
        pad(p, o, 5, 5);
        walls(p, o, 5, 5, 0, 4, Blocks.MOSSY_COBBLESTONE.defaultBlockState());
        // 内部水窖
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) set(p, o, dx, 1, dz, Blocks.WATER.defaultBlockState());
    }

    private static void cathedral(Placer p, BlockPos o, RandomSource rng) {
        pad(p, o, 7, 7);
        walls(p, o, 7, 7, 0, 9, Blocks.COBBLESTONE.defaultBlockState());
        walls(p, o, 3, 3, 9, 14, Blocks.COBBLESTONE.defaultBlockState());
        for (int y = 10; y <= 14; y += 2) set(p, o, 0, y, 3, Blocks.GLASS.defaultBlockState());
        set(p, o, 0, 15, 0, Blocks.SEA_LANTERN.defaultBlockState());
    }

    // ----------------------------------------------------------------- 通用工具

    private static void pad(Placer p, BlockPos o, int hw, int hd) {
        for (int dx = -hw; dx <= hw; dx++)
            for (int dz = -hd; dz <= hd; dz++)
                set(p, o, dx, -1, dz, STONE_BRICK);
    }

    private static void col(Placer p, BlockPos o, int dx, int dz, int y0, int y1, BlockState s) {
        for (int y = y0; y <= y1; y++) set(p, o, dx, y, dz, s);
    }

    private static void walls(Placer p, BlockPos o, int hw, int hd, int y0, int y1, BlockState s) {
        for (int y = y0; y <= y1; y++) {
            for (int dx = -hw; dx <= hw; dx++) {
                set(p, o, dx, y, -hd, s);
                set(p, o, dx, y, hd, s);
            }
            for (int dz = -hd; dz <= hd; dz++) {
                set(p, o, -hw, y, dz, s);
                set(p, o, hw, y, dz, s);
            }
        }
    }

    private static void box(Placer p, BlockPos o, int x0, int z0, int x1, int z1, int y0, int y1, BlockState s) {
        for (int dx = x0; dx <= x1; dx++)
            for (int dz = z0; dz <= z1; dz++)
                for (int y = y0; y <= y1; y++)
                    set(p, o, dx, y, dz, s);
    }

    private static void set(Placer p, BlockPos o, int dx, int dy, int dz, BlockState s) {
        p.set(o.offset(dx, dy, dz), s);
    }

    /** 南北贯通，保留中心雕像/灯塔；货位只在走廊两侧，永不覆盖墙、柱或其他箱子。 */
    private static void openAndStock(RuinPlan.Layout layout, int type, RandomSource rng) {
        int depth = layout.front();
        for (int z = -depth; z <= depth; z++) {
            for (int x = -1; x <= 1; x++) {
                if (x == 0 && z == 0) continue;
                col(layout, BlockPos.ZERO, x, z, 0, 2, WATER);
            }
        }
        int count = switch (type) {
            case 20 -> 6;
            case 6, 16 -> 4;
            case 1, 5, 8, 11, 14, 19 -> 3;
            case 3, 12 -> 1;
            default -> 2;
        };
        // 两侧交错，先选间隔较大的位置。中央一列永不摆箱。
        int side = rng.nextBoolean() ? 2 : -2;
        for (int z = 1 - depth; z < depth && count > 0; z += 2) {
            for (int x : new int[]{side, -side}) {
                boolean advanced = rng.nextFloat() < 0.55F;
                boolean random = rng.nextFloat() < 0.2F;
                boolean locked = !random && rng.nextFloat() < 0.3F;
                var supply = new RuinPlan.Supply(advanced, !advanced && random, locked, CATS[rng.nextInt(CATS.length)]);
                if (layout.stock(x, z, supply) && --count == 0) break;
            }
        }
    }
}
