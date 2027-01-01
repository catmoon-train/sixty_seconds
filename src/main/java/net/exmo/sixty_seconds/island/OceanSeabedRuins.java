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
 * 56 格仅作索引。组内模块、路灯、管线统一旋转和裁剪。
 */
public final class OceanSeabedRuins {

    private OceanSeabedRuins() {}

    public static final int TEMPLATE_COUNT = 21;
    public static final int SPACING = 56;

    enum Kind { LEGACY, WRECK, DISTRICT, CORE }

    /** 建筑落位信息（由 {@link #plan} 确定性生成）。 */
    public static final class Placement {
        public final int type;
        public final int centerX, centerZ;
        public final long seed;
        final Kind kind;
        final int annex;
        final OceanSeabedTerrain.Type habitat;
        public Placement(int type, int centerX, int centerZ, long seed) {
            this(type, centerX, centerZ, seed, Kind.LEGACY, -1, null);
        }
        Placement(int type, int centerX, int centerZ, long seed, Kind kind, int annex, OceanSeabedTerrain.Type habitat) {
            this.habitat = habitat;
            this.kind = kind;
            this.annex = annex;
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
        return plan(gx, gz, new OceanGeneration(worldSeed, 80, 0, 7));
    }

    public static Placement plan(int gx, int gz, OceanGeneration world) {
        long worldSeed = world.seed();
        long key = OceanGeneration.mix(worldSeed ^ gx * 0x9E3779B97F4A7C15L ^ gz * 0xBF58476D1CE4E5B9L);
        int roll = (int) Long.remainderUnsigned(key, 100);
        if (roll < 50) return null;
        Kind kind = roll < 80 ? Kind.WRECK : roll < 95 ? Kind.DISTRICT : Kind.CORE;
        RandomSource layout = RandomSource.create(OceanGeneration.mix(key ^ 0x1A70L));
        int jitter = kind == Kind.WRECK ? 20 : 9;
        int x = gx * SPACING + 28 + layout.nextIntBetweenInclusive(-jitter, jitter);
        int z = gz * SPACING + 28 + layout.nextIntBetweenInclusive(-jitter, jitter);
        boolean small = kind == Kind.WRECK;
        var habitat = OceanSeabedTerrain.pick(world, x, z);
        int[] pool = switch (habitat) {
            case TRENCH, SINKHOLE -> new int[]{17, 18};
            case CORAL_FIELD, SPONGE_BED -> small ? new int[]{2, 13, 15} : new int[]{0, 15};
            case WRECK_FIELD -> small ? new int[]{2, 6} : new int[]{6, 10};
            case ICEFLOOR -> new int[]{14, 3};
            case HYDRO_VENT, LAVA_SEEP -> new int[]{13, 18};
            default -> small ? new int[]{2, 3, 4, 7, 9, 12, 13, 17, 18}
                    : new int[]{0, 1, 5, 6, 8, 10, 11, 14, 15, 16, 19};
        };
        int local = pool[layout.nextInt(pool.length)];
        int annex = switch (kind) {
            case DISTRICT -> switch (local) {
                case 17 -> 18;
                case 18 -> 17;
                case 6, 10 -> 2;
                case 0, 15 -> 13;
                default -> layout.nextBoolean() ? 4 : 12;
            };
            case CORE -> local;
            default -> -1;
        };
        return new Placement(kind == Kind.CORE ? 20 : local, x, z, key, kind, annex, habitat);
    }

    static Placement legacyPlan(int gx, int gz, long worldSeed) {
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
        if (b.kind == Kind.LEGACY) {
            build(layout, b.type, BlockPos.ZERO, RandomSource.create(b.seed));
            openAndStock(layout, b.type, RandomSource.create(b.seed ^ 0xB0A5L));
        } else {
            module(layout, b.habitat, b.type, 0, b.seed, b.kind == Kind.CORE ? 5 : 2);
            if (b.annex >= 0) {
                int gap = (b.kind == Kind.CORE ? 24 : 19) + (int) (OceanGeneration.mix(b.seed ^ 0x70ADEL) & 3);
                int front = layout.front();
                int rear = module(layout, b.habitat, b.annex, -gap, OceanGeneration.mix(b.seed ^ 0xA44EL), 1);
                // 冷光灯由疏到密指向主楼，断管沿通道一侧延伸。只有实际存在的附楼才有引导线。
                for (int z = -gap + rear + 1; z < -front; z++) {
                    set(layout, BlockPos.ZERO, 0, -1, z, PRISM);
                    if (Math.floorMod(z, 5) != 0) {
                        set(layout, BlockPos.ZERO, 3, 0, z, Blocks.WEATHERED_COPPER.defaultBlockState());
                    } else {
                        set(layout, BlockPos.ZERO, 3, 0, z, Blocks.CHAIN.defaultBlockState()
                                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS,
                                        net.minecraft.core.Direction.Axis.Z)
                                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true));
                    }
                    if (z == -front - 1 || z == -front - 3 || z == -gap + rear + 1) {
                        col(layout, BlockPos.ZERO, -2, z, -1, 1, DPRISM);
                        set(layout, BlockPos.ZERO, -2, 2, z, Blocks.SEA_LANTERN.defaultBlockState());
                    }
                }
            }
        }
        return layout.fit(RuinPlan.SiteKey.seabed(b.centerX, b.centerZ), b.type, b.seed, rotation,
                b.centerX, b.centerZ, height, seaY);
    }

    /** 每个模块使用自己的局部坐标，破损只影响边缘，走廊和货位最后确定。 */
    private static int module(RuinPlan.Layout group, OceanSeabedTerrain.Type habitat, int type,
                              int offset, long seed, int count) {
        var part = new RuinPlan.Layout();
        RandomSource damage = RandomSource.create(OceanGeneration.mix(seed ^ 0xDA6EL));
        if (habitat == OceanSeabedTerrain.Type.WRECK_FIELD && type == 2) {
            // 破货舱的肋骨和断甲板。两端敞开，中间留给后续通道与货位。
            pad(part, BlockPos.ZERO, 4, 6);
            for (int z = -6; z <= 6; z++) for (int side : new int[]{-1, 1}) {
                int h = damage.nextIntBetweenInclusive(1, 4);
                col(part, BlockPos.ZERO, side * 4, z, 0, h, z % 3 == 0
                        ? Blocks.DARK_OAK_LOG.defaultBlockState() : Blocks.SPRUCE_PLANKS.defaultBlockState());
                if (z % 3 == 0) set(part, BlockPos.ZERO, side * 3, h, z, Blocks.DARK_OAK_PLANKS.defaultBlockState());
            }
        } else {
            build(part, type, BlockPos.ZERO, damage);
        }
        if (habitat == OceanSeabedTerrain.Type.CORAL_FIELD && (type == 0 || type == 15)) {
            for (int side : new int[]{-1, 1}) {
                box(part, BlockPos.ZERO, 5 * side, -2, 5 * side, 2, 1, 3, Blocks.CYAN_STAINED_GLASS.defaultBlockState());
                col(part, BlockPos.ZERO, side * 3, 0, 0, 1, Blocks.SMOOTH_QUARTZ.defaultBlockState());
                set(part, BlockPos.ZERO, side * 3, 2, 0, Blocks.SEA_LANTERN.defaultBlockState());
            }
        }
        int depth = part.front();
        int side = damage.nextBoolean() ? -1 : 1;
        if (type == 17) {
            // 桥面一端断开，保留中央通行带和货位。
            for (int i = 5; i <= 7; i++) for (int z = -2; z <= 2; z++) col(part, BlockPos.ZERO, side * i, z, -1, 1, WATER);
        } else if (type == 18) {
            // 有护壁的通水深井，井口高出侧墙，可从上方潜入。
            for (int x : new int[]{-3, 3}) for (int z : new int[]{-3, 3}) col(part, BlockPos.ZERO, x, z, 0, 4, DPRISM);
            for (int y = 5; y <= 12; y++) walls(part, BlockPos.ZERO, 3, 3, y, y, y % 4 == 0 ? PRISM : DPRISM);
            set(part, BlockPos.ZERO, 3, 12, 0, Blocks.SEA_LANTERN.defaultBlockState());
        } else {
            for (int y = 2; y <= 4; y++) set(part, BlockPos.ZERO, side * 2, y, -depth, WATER);
        }
        openAndStock(part, RandomSource.create(OceanGeneration.mix(seed ^ 0xB0A5L)), count);
        group.append(part, offset);
        return depth;
    }

    static void build(Placer p, int type, BlockPos o, RandomSource rng) {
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
        int count = switch (type) {
            case 20 -> 6;
            case 6, 16 -> 4;
            case 1, 5, 8, 11, 14, 19 -> 3;
            case 3, 12 -> 1;
            default -> 2;
        };
        openAndStock(layout, rng, count);
    }

    private static void openAndStock(RuinPlan.Layout layout, RandomSource rng, int count) {
        int depth = layout.front();
        for (int z = -depth; z <= depth; z++) for (int x = -1; x <= 1; x++) {
            if (x != 0 || z != 0) col(layout, BlockPos.ZERO, x, z, 0, 2, WATER);
        }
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
