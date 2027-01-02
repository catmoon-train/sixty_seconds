package net.exmo.sixty_seconds.island;

import net.exmo.sixty_seconds.SixtySecondsBalance;
import net.exmo.sixty_seconds.bridge.GameUtils;
import net.exmo.sixty_seconds.bridge.ServerTaskInfoClasses;
import net.exmo.sixty_seconds.entity.SixtySecondsBossEntity;
import net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity;
import net.exmo.sixty_seconds.logic.SixtySecondsPveSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.BulkSectionAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.exmo.sixty_seconds.SixtySeconds;
import org.jetbrains.annotations.Nullable;

import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 海岛程序化生成器：值噪声（fBm）岛屿地形 + 按等级色板 + 树木岩石 + 废墟/物资箱/怪物，
 * 全部经 {@link Placer} 记录快照、走 {@code GameUtils.serverTaskQueue} 跨 tick 异步建造
 * （仿 {@code SixtySecondsArena.BuildTask}，防看门狗卡死）。
 * <p>
 * 形状函数 {@link #landValue} 只依赖岛屿 seed 与世界坐标——客户端海图用同一函数低分辨率重采样
 * 即可画出与实际一致的岛屿轮廓（无需同步方块）。
 */
public final class SixtySecondsIslandGenerator {

    /** 环岛水裙边宽度（陆地半径之外再铺这么宽的海面）。 */
    public static final int WATER_SKIRT = 18;
    /**
     * 岛屿间距倍数：与 {@link #ISLAND_MIN_GAP} 取较大值作为「额外海域」。
     * 岛心最小允许间距 = (r1+r2) + 水裙边×2 + 16 + max((r1+r2)×此值, ISLAND_MIN_GAP)。
     * 0.25 表示在「半径之和的四分之一」与「250 格下限」之间取大，确保任意两岛边缘至少相隔约 250 格，
     * 既不会像原版(值=0)那样仅相切，也不会因倍数过大而单区域放不下、被迫回退堆叠。
     */
    public static final float ISLAND_SPACING_MULT = 0.25F;
    /**
     * 岛屿间最小边缘间隔（格）：无论岛屿大小，两岛陆地边缘之间至少保留这么宽的海域。
     * 与 {@link #ISLAND_SPACING_MULT} 取较大值，保证「至少相隔 250 格」。
     */
    public static final int ISLAND_MIN_GAP = 250;
    /** 单元格纵向生成范围：海平面以下挖/铺的深度、以上净空+山体高度。 */
    public static final int DEPTH_BELOW_SEA = 8;
    public static final int HEIGHT_ABOVE_SEA = 72;
    /** 岸线阈值：landValue 大于它即为陆地。 */
    public static final float LAND_THRESHOLD = 0.12F;
    static final double SHAPE_LIMIT = 1.35;
    /** 两座岛的接缝高差达到 3 格时，最多向周围延伸一个区块的缓坡。 */
    static final int JOIN_RADIUS = 16;
    /**
     * 每 tick 建造的<b>时间预算</b>（纳秒）：onTick 一直跑工作项直到超过此预算就让出，交还本 tick 给正常逻辑。
     * 按耗时自适应比固定项数更稳——重 patch 一 tick 少跑几项、轻项多跑几项，既不卡也不触发看门狗（60s/tick）。
     * 一个 tick 50ms，这里留约一半给建造、一半给其余服务器逻辑。
     */
    private static final long TICK_BUDGET_NANOS = 25_000_000L;
    /** 单 tick 工作项数硬上限（时间预算之外再兜一层，防止极轻工作项时空转过久）。 */
    private static final int MAX_ITEMS_PER_TICK = 4096;
    /** 列 patch 边长。 */
    private static final int PATCH = 16;

    private SixtySecondsIslandGenerator() {
    }

    // ── 值噪声（确定性、无依赖；客户端海图共用）────────────────────────────

    private static float hash(long seed, int x, int z) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 27;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return (h & 0xFFFFFF) / (float) 0x1000000;
    }

    private static float valueNoise(long seed, double x, double z) {
        int x0 = Mth.floor(x);
        int z0 = Mth.floor(z);
        float fx = (float) (x - x0);
        float fz = (float) (z - z0);
        float sx = fx * fx * (3 - 2 * fx);
        float sz = fz * fz * (3 - 2 * fz);
        float a = hash(seed, x0, z0);
        float b = hash(seed, x0 + 1, z0);
        float c = hash(seed, x0, z0 + 1);
        float d = hash(seed, x0 + 1, z0 + 1);
        return Mth.lerp(sz, Mth.lerp(sx, a, b), Mth.lerp(sx, c, d));
    }

    /** 分形值噪声，返回约 [0,1]。 */
    public static float fbm(long seed, double x, double z, int octaves) {
        float sum = 0;
        float amp = 0.5F;
        float norm = 0;
        double freq = 1;
        for (int i = 0; i < octaves; i++) {
            sum += amp * valueNoise(seed + i * 1013L, x * freq, z * freq);
            norm += amp;
            freq *= 2;
            amp *= 0.5F;
        }
        return sum / norm;
    }

    private static final double[] COS = new double[8], SIN = new double[8];
    static {
        for (int i = 0; i < 8; i++) {
            COS[i] = Math.cos(i * Math.PI / 4);
            SIN[i] = Math.sin(i * Math.PI / 4);
        }
    }

    /**
     * 岛屿形状函数：>{@link #LAND_THRESHOLD} 为陆地，值越大越接近岛心/山顶。
     * 径向衰减 × 噪声扰动，岸线自然破碎。客户端海图用同一函数画轮廓。
     * 珊瑚环礁类型：中心为潟湖（低值），环形礁盘（高值）。
     */
    public static float landValue(SixtySecondsIsland island, double worldX, double worldZ) {
        if (IslandMegastructures.is(island)) return IslandMegastructures.footprint(island, worldX, worldZ) ? .72F : -1F;
        double dx = worldX - island.centerX;
        double dz = worldZ - island.centerZ;
        double d = Math.sqrt(dx * dx + dz * dz) / island.radius;
        if (island.terrainVersion >= 9 && (island.type == SixtySecondsIsland.Type.NUCLEAR
                || island.type == SixtySecondsIsland.Type.SUNKEN_CITY || island.type == SixtySecondsIsland.Type.FLESH_MOUNTAIN
                || island.type == SixtySecondsIsland.Type.EVACUATION))
            return (float) (1 - d + (fbm(island.seed, worldX / 80, worldZ / 80, 2) - .5) * .15);
        if (island.shaped) {
            if (d > SHAPE_LIMIT + WATER_SKIRT / (double) island.radius) return -1;
            long shape = OceanGeneration.mix(island.seed ^ 0x53484150454CL);
            // 八个朝向。岬角沿长轴渐窄，月牙湾从外海切入，保留岛心与两翼。
            int angle = (int) (shape >>> 1) & 7;
            double u = (dx * COS[angle] + dz * SIN[angle]) / island.radius;
            double v = (dz * COS[angle] - dx * SIN[angle]) / island.radius;
            double edge;
            // 海图和地形共用岸线，双堤、梯田积水、断崖和潮沟分别改变轮廓。
            if (island.type == SixtySecondsIsland.Type.SALT_DOCK) {
                double basin = Math.min(0.82 - Math.abs(v), 0.84 - Math.abs(u + 0.24));
                double arms = Math.min(1.12 - Math.abs(u), 0.20 - Math.abs(Math.abs(v) - 0.47));
                edge = Math.max(arms, Math.min(basin, Math.max(0.04 - u, Math.abs(v) - 0.33)));
            } else if (island.type == SixtySecondsIsland.Type.RECLAIMED_FARM) {
                double levee = 1 - Math.max(Math.abs(u), Math.abs(v) * 1.16);
                edge = Math.min(levee, Math.hypot(u - 0.37, v + 0.19) - 0.20);
            } else if (island.type == SixtySecondsIsland.Type.WIND_FARM) {
                edge = Math.min(1.25 - Math.abs(u), 0.48 + 0.11 * Math.sin(9 * u) - Math.abs(v));
            } else if (island.type == SixtySecondsIsland.Type.QUARANTINE_SHIP) {
                double spit = 1 - Math.hypot(u * 0.86, v * 1.55);
                edge = Math.min(spit, Math.max(Math.abs(u + 0.25 * v) - 0.05, 0.29 - Math.abs(v)));
            } else if ((shape & 1) == 0) {
                double width = 0.70 - 0.14 * u;
                edge = 1 - Math.sqrt(u * u / 1.69 + v * v / (width * width));
            } else {
                double bay = Math.sqrt((u - 0.95) * (u - 0.95) + v * v) - 0.64;
                edge = Math.min(1 - Math.sqrt(u * u + v * v / 1.32), bay);
            }
            float n = fbm(island.seed, worldX * 0.02, worldZ * 0.02, 4);
            edge -= 0.06 + (0.5 - n) * 0.13;
            if (island.type == SixtySecondsIsland.Type.CORAL) edge = Math.min(edge, d - 0.24);
            if (edge <= 0) return LAND_THRESHOLD + (float) Math.min(edge, SHAPE_LIMIT - d);
            double height = edge * (2 - edge) * (0.55 + n * 0.9);
            return LAND_THRESHOLD + (float) Math.min(1, height);
        }
        if (d > SHAPE_LIMIT) {
            return 0;
        }
        float n = fbm(island.seed, worldX * 0.02, worldZ * 0.02, 4);

        if (island.type == SixtySecondsIsland.Type.CORAL) {
            // 环礁：环形高值，中心低（潟湖），外缘快速衰减
            // d=0 → center of lagoon (low), d≈0.55 → reef ring (peak), d>0.9 → outer slope
            float ring = d < 0.2F ? 0.08F + 0.12F * n
                    : d < 0.7F ? 0.35F + 0.9F * n * (float) Math.sin(d * Math.PI / 0.7F)
                            : (float) ((1.0 - d / SHAPE_LIMIT) * (0.3F + 0.7F * n));
            return Math.max(0, ring);
        }
        float radial = (float) (1.0 - Math.pow(d, 1.9));
        return radial * (0.45F + 1.1F * n);
    }

    // ── 群岛规划 ─────────────────────────────────────────────────────────

    /** 等级分布模式（首岛恒为 1 级港湾，其余按此循环；偏重低等级以配合小型/中型岛）。 */
    static final int[] LEVEL_PATTERN = {1, 2, 1, 2, 3, 1, 2, 3, 1, 2, 4, 1, 3, 5, 1, 2, 3, 4, 2};

    /** 默认岛屿基准半径（{@code plan} 的 baseRadius 传 ≤0 时使用）。 */
    public static final int DEFAULT_BASE_RADIUS = 340;



    /**
     * 按等级分配生态类型。首岛强制热带（新手友好）。
     * 等级越高越偏危险/荒凉类型。
     */
    static SixtySecondsIsland.Type assignType(RandomSource rng, int level, boolean firstIsland) {
        if (firstIsland) return SixtySecondsIsland.Type.TROPICAL;
        float r = rng.nextFloat();
        return switch (level) {
            // 每级内各类型均匀分布；SCULK(幽匿岛)仅存在于 5 级
            case 1 -> r < 0.20F ? SixtySecondsIsland.Type.TROPICAL
                    : r < 0.40F ? SixtySecondsIsland.Type.MARSH
                            : r < 0.60F ? SixtySecondsIsland.Type.CORAL
                                    : r < 0.80F ? SixtySecondsIsland.Type.RUINS
                                            : SixtySecondsIsland.Type.SWAMP;
            case 2 -> r < 0.125F ? SixtySecondsIsland.Type.FROST
                    : r < 0.25F ? SixtySecondsIsland.Type.PLATEAU
                            : r < 0.375F ? SixtySecondsIsland.Type.JUNGLE
                                    : r < 0.50F ? SixtySecondsIsland.Type.TROPICAL
                                            : r < 0.625F ? SixtySecondsIsland.Type.MARSH
                                                    : r < 0.75F ? SixtySecondsIsland.Type.CORAL
                                                            : r < 0.875F ? SixtySecondsIsland.Type.RUINS
                                                                    : SixtySecondsIsland.Type.SWAMP;
            case 3 -> r < 0.111F ? SixtySecondsIsland.Type.JUNGLE
                    : r < 0.222F ? SixtySecondsIsland.Type.PLATEAU
                            : r < 0.333F ? SixtySecondsIsland.Type.FROST
                                    : r < 0.444F ? SixtySecondsIsland.Type.BARREN
                                            : r < 0.556F ? SixtySecondsIsland.Type.TROPICAL
                                                    : r < 0.667F ? SixtySecondsIsland.Type.RUINS
                                                            : r < 0.778F ? SixtySecondsIsland.Type.QUARANTINE
                                                                    : r < 0.889F ? SixtySecondsIsland.Type.MESA
                                                                            : SixtySecondsIsland.Type.FORSAKEN;
            case 4 -> r < 0.111F ? SixtySecondsIsland.Type.VOLCANIC
                    : r < 0.222F ? SixtySecondsIsland.Type.BARREN
                            : r < 0.333F ? SixtySecondsIsland.Type.JUNGLE
                                    : r < 0.444F ? SixtySecondsIsland.Type.RUINS
                                            : r < 0.556F ? SixtySecondsIsland.Type.OIL
                                                    : r < 0.667F ? SixtySecondsIsland.Type.MILITARY
                                                            : r < 0.778F ? SixtySecondsIsland.Type.INFERNO
                                                                    : r < 0.889F ? SixtySecondsIsland.Type.CRYSTAL
                                                                            : SixtySecondsIsland.Type.FORSAKEN;
            default -> r < 0.10F ? SixtySecondsIsland.Type.VOLCANIC // level 5
                    : r < 0.20F ? SixtySecondsIsland.Type.BARREN
                            : r < 0.30F ? SixtySecondsIsland.Type.RUINS
                                    : r < 0.40F ? SixtySecondsIsland.Type.OIL
                                            : r < 0.50F ? SixtySecondsIsland.Type.MILITARY
                                                    : r < 0.60F ? SixtySecondsIsland.Type.INFERNO
                                                    : r < 0.70F ? SixtySecondsIsland.Type.FORSAKEN
                                                    : r < 0.79F ? SixtySecondsIsland.Type.ASHEN
                                                    : r < 0.89F ? SixtySecondsIsland.Type.SCULK
                                                    : r < 0.99F ? SixtySecondsIsland.Type.ABYSS
                                                    : SixtySecondsIsland.Type.DIAMOND;
        };
    }

    /** 快照（还原用）：仅记录我们覆盖前<b>非空气</b>的方块；还原=单元格清空后回写这些。 */
    record Snapshot(BlockState state, CompoundTag blockEntityTag) {
    }

    /**
     * 所有生成写入都必须经它。抽象基类：路径 A（异步建造）用 {@link LevelPlacer}，
     * 路径 B（海洋世界）用 {@link PrimerPlacer} 在 worldgen 阶段把方块写进 chunk primer，
     * 与 LostCities 一致地随 chunk 加载逐块出现。
     */
    public abstract static class Placer {
        /** 还原快照；PrimerPlacer 为空实现（primer 阶段不记录，地形无需还原）。 */
        final LinkedHashMap<BlockPos, Snapshot> snapshots;

        Placer(LinkedHashMap<BlockPos, Snapshot> snapshots) {
            this.snapshots = snapshots;
        }

        public abstract void set(BlockPos pos, BlockState state);

        public void air(BlockPos pos) {
            set(pos, Blocks.AIR.defaultBlockState());
        }

        /** 读取方块状态：LevelPlacer 查世界，PrimerPlacer 查 BulkSectionAccess（越界返回空气）。 */
        public abstract BlockState getBlockState(BlockPos pos);

        /** 读取方块实体：LevelPlacer 查世界，PrimerPlacer 返回 null（primer 阶段无 BE）。 */
        public abstract @Nullable BlockEntity getBlockEntity(BlockPos pos);

        /** 关联的 ServerLevel；PrimerPlacer 返回 null（不依赖运行时世界状态）。 */
        public abstract @Nullable ServerLevel level();

        /** 该水平坐标是否落在当前写入范围内；PrimerPlacer 用于快速跳过越界列（性能关键）。 */
        public abstract boolean contains(int x, int z);
    }

    /** 路径 A（/60s island start 玩法）：写 ServerLevel 并录制还原快照。 */
    public static final class LevelPlacer extends Placer {
        final ServerLevel level;

        LevelPlacer(ServerLevel level, LinkedHashMap<BlockPos, Snapshot> snapshots) {
            super(snapshots);
            this.level = level;
        }

        @Override
        public void set(BlockPos pos, BlockState state) {
            BlockState old = level.getBlockState(pos);
            if (old == state) {
                return;
            }
            if (!old.isAir() && !snapshots.containsKey(pos)) {
                BlockEntity be = level.getBlockEntity(pos);
                CompoundTag tag = be == null ? null : be.saveWithFullMetadata(level.registryAccess());
                snapshots.put(pos.immutable(), new Snapshot(old, tag));
                net.minecraft.world.Clearable.tryClear(be);
            }
            // 不手动 checkBlock：LevelChunk.setBlockState 在不透明度/发光变化时已会自动排灯光更新，
            // 逐块再调一次是纯冗余，也是本生成器最大的 CPU 热点（灯光引擎抖动）。灯光在后续 tick 由
            // 灯光引擎批量结算。UPDATE_KNOWN_SHAPE 跳过邻居形状更新，进一步降开销。
            level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            return level.getBlockState(pos);
        }

        @Override
        public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
            return level.getBlockEntity(pos);
        }

        @Override
        public ServerLevel level() {
            return level;
        }

        @Override
        public boolean contains(int x, int z) {
            return true; // 异步建造无范围限制
        }
    }

    /**
     * 路径 B（海洋世界）：在 worldgen 阶段把方块写进 chunk primer（BulkSectionAccess），
     * 不触发方块/灯光更新，随 chunk 加载逐块出现。越出本 chunk 范围的写入会被静默跳过，
     * 因此「整岛装饰」只需对本 chunk 调用一次，自然只落成本 chunk 内的那一块。
     */
    public static final class PrimerPlacer extends Placer {
        final BulkSectionAccess bsa;
        final int minX, minZ, maxX, maxZ; // 本 chunk 世界坐标范围（含）
        private final BitSet landColumns;
        private final BitSet reserved;

        PrimerPlacer(BulkSectionAccess bsa, int minX, int minZ, BitSet landColumns, BitSet reserved) {
            super(new LinkedHashMap<>());
            this.bsa = bsa;
            this.landColumns = landColumns;
            this.reserved = reserved;
            this.minX = minX;
            this.minZ = minZ;
            this.maxX = minX + 15;
            this.maxZ = minZ + 15;
        }

        private boolean inChunk(BlockPos pos) {
            return inChunk(pos.getX(), pos.getZ());
        }

        private boolean inChunk(int x, int z) {
            return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
        }

        @Override
        public void set(BlockPos pos, BlockState state) {
            if (!inChunk(pos) || reserved.get((pos.getZ() - minZ) * PATCH + pos.getX() - minX)) return;
            setPrimer(bsa, pos.getX(), pos.getY(), pos.getZ(), state);
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            if (!inChunk(pos)) return Blocks.AIR.defaultBlockState(); // 越界视为空气，避免 NPE 且让垫层/木桩逻辑正确跳过
            LevelChunkSection sec = bsa.getSection(pos);
            if (sec == null) return Blocks.AIR.defaultBlockState();
            int lx = pos.getX() & 15;
            int ly = pos.getY() & 15; // section 内局部 Y，必须用世界 Y 取模 16
            int lz = pos.getZ() & 15;
            return sec.getBlockState(lx, ly, lz);
        }

        @Override
        public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
            return null; // primer 阶段无方块实体
        }

        @Override
        public @Nullable ServerLevel level() {
            return null;
        }

        @Override
        public boolean contains(int x, int z) {
            if (!inChunk(x, z)) return false;
            int index = (z - minZ) * PATCH + x - minX;
            return landColumns.get(index) && !reserved.get(index);
        }
    }

    // ── 地形 ────────────────────────────────────────────────────────────

    /** 岛屿等级+类型联合色板。type==null 回退纯 level 色板（旧存档兼容）。 */
    private record Palette(BlockState top, BlockState topAlt, BlockState under, BlockState core,
            BlockState beach, BlockState seabed) {
    }

    private static Palette palette(SixtySecondsIsland island) {
        if (island.type == null) {
            return legacyPalette(island.level);
        }
        return switch (island.type) {
            case NUCLEAR -> new Palette(Blocks.COARSE_DIRT.defaultBlockState(), Blocks.GRAY_CONCRETE.defaultBlockState(),
                    Blocks.GRAVEL.defaultBlockState(), Blocks.STONE.defaultBlockState(), Blocks.GRAVEL.defaultBlockState(), Blocks.CLAY.defaultBlockState());
            case SUNKEN_CITY -> new Palette(Blocks.CRACKED_STONE_BRICKS.defaultBlockState(), Blocks.GRAVEL.defaultBlockState(),
                    Blocks.STONE.defaultBlockState(), Blocks.DEEPSLATE.defaultBlockState(), Blocks.MUD.defaultBlockState(), Blocks.CLAY.defaultBlockState());
            case FLESH_MOUNTAIN -> new Palette(Blocks.NETHER_WART_BLOCK.defaultBlockState(), Blocks.RED_TERRACOTTA.defaultBlockState(),
                    Blocks.NETHERRACK.defaultBlockState(), Blocks.RED_NETHER_BRICKS.defaultBlockState(), Blocks.CRIMSON_NYLIUM.defaultBlockState(), Blocks.RED_SANDSTONE.defaultBlockState());
            case TROPICAL -> new Palette(Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.GRASS_BLOCK.defaultBlockState(),
                    Blocks.DIRT.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                    Blocks.SAND.defaultBlockState(), Blocks.SANDSTONE.defaultBlockState());
            case MARSH -> new Palette(Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.PODZOL.defaultBlockState(),
                    Blocks.MUD.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                    Blocks.MUD.defaultBlockState(), Blocks.MUD.defaultBlockState());
            case VOLCANIC -> new Palette(Blocks.BLACKSTONE.defaultBlockState(), Blocks.BASALT.defaultBlockState(),
                    Blocks.BASALT.defaultBlockState(), Blocks.BLACKSTONE.defaultBlockState(),
                    Blocks.BLACKSTONE.defaultBlockState(), Blocks.MAGMA_BLOCK.defaultBlockState());
            case CORAL -> new Palette(Blocks.SAND.defaultBlockState(), Blocks.SANDSTONE.defaultBlockState(),
                    Blocks.SANDSTONE.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                    Blocks.SAND.defaultBlockState(), Blocks.PRISMARINE.defaultBlockState());
            case FROST -> new Palette(Blocks.SNOW_BLOCK.defaultBlockState(), Blocks.POWDER_SNOW.defaultBlockState(),
                    Blocks.PACKED_ICE.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                    Blocks.SNOW_BLOCK.defaultBlockState(), Blocks.BLUE_ICE.defaultBlockState());
            case PLATEAU -> new Palette(Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.TERRACOTTA.defaultBlockState(),
                    Blocks.STONE.defaultBlockState(), Blocks.ANDESITE.defaultBlockState(),
                    Blocks.GRAVEL.defaultBlockState(), Blocks.STONE.defaultBlockState());
            case JUNGLE -> new Palette(Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.PODZOL.defaultBlockState(),
                    Blocks.DIRT.defaultBlockState(), Blocks.MOSSY_COBBLESTONE.defaultBlockState(),
                    Blocks.SAND.defaultBlockState(), Blocks.CLAY.defaultBlockState());
            case BARREN -> new Palette(Blocks.COARSE_DIRT.defaultBlockState(), Blocks.GRAVEL.defaultBlockState(),
                    Blocks.COARSE_DIRT.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                    Blocks.GRAVEL.defaultBlockState(), Blocks.TUFF.defaultBlockState());
            // —— 以下为差异化末日主题地形 ——
            case RUINS -> new Palette(Blocks.STONE_BRICKS.defaultBlockState(),
                    Blocks.CRACKED_STONE_BRICKS.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                    Blocks.STONE.defaultBlockState(), Blocks.SAND.defaultBlockState(),
                    Blocks.STONE.defaultBlockState());
            case QUARANTINE -> new Palette(Blocks.ORANGE_TERRACOTTA.defaultBlockState(),
                    Blocks.TERRACOTTA.defaultBlockState(), Blocks.GRAVEL.defaultBlockState(),
                    Blocks.STONE.defaultBlockState(), Blocks.SAND.defaultBlockState(),
                    Blocks.SANDSTONE.defaultBlockState());
            case OIL -> new Palette(Blocks.BLACK_CONCRETE.defaultBlockState(), Blocks.OBSIDIAN.defaultBlockState(),
                    Blocks.BLACKSTONE.defaultBlockState(), Blocks.BLACKSTONE.defaultBlockState(),
                    Blocks.BLACKSTONE.defaultBlockState(), Blocks.BLACK_CONCRETE.defaultBlockState());
            case MILITARY -> new Palette(Blocks.SANDSTONE.defaultBlockState(), Blocks.WHITE_CONCRETE.defaultBlockState(),
                    Blocks.STONE.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                    Blocks.SAND.defaultBlockState(), Blocks.STONE.defaultBlockState());
            case ABYSS -> new Palette(Blocks.DEEPSLATE.defaultBlockState(), Blocks.BLACKSTONE.defaultBlockState(),
                    Blocks.DEEPSLATE.defaultBlockState(), Blocks.BLACKSTONE.defaultBlockState(),
                    Blocks.BLACKSTONE.defaultBlockState(), Blocks.DEEPSLATE.defaultBlockState());
            case INFERNO -> new Palette(Blocks.BASALT.defaultBlockState(), Blocks.BLACKSTONE.defaultBlockState(),
                    Blocks.BLACKSTONE.defaultBlockState(), Blocks.BASALT.defaultBlockState(),
                    Blocks.MAGMA_BLOCK.defaultBlockState(), Blocks.MAGMA_BLOCK.defaultBlockState());
            case FORSAKEN -> new Palette(Blocks.CYAN_TERRACOTTA.defaultBlockState(),
                    Blocks.CRACKED_STONE_BRICKS.defaultBlockState(), Blocks.GRAVEL.defaultBlockState(),
                    Blocks.STONE.defaultBlockState(), Blocks.SAND.defaultBlockState(),
                    Blocks.SANDSTONE.defaultBlockState());
            case CRYSTAL -> new Palette(Blocks.QUARTZ_BLOCK.defaultBlockState(),
                    Blocks.AMETHYST_BLOCK.defaultBlockState(), Blocks.BUDDING_AMETHYST.defaultBlockState(),
                    Blocks.STONE.defaultBlockState(), Blocks.SAND.defaultBlockState(),
                    Blocks.BUDDING_AMETHYST.defaultBlockState());
            case SWAMP -> new Palette(Blocks.MYCELIUM.defaultBlockState(), Blocks.MUD.defaultBlockState(),
                    Blocks.MYCELIUM.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                    Blocks.MUD.defaultBlockState(), Blocks.MUD.defaultBlockState());
            case MESA -> new Palette(Blocks.RED_SANDSTONE.defaultBlockState(), Blocks.TERRACOTTA.defaultBlockState(),
                    Blocks.RED_SANDSTONE.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                    Blocks.RED_SAND.defaultBlockState(), Blocks.RED_SANDSTONE.defaultBlockState());
            case ASHEN -> new Palette(Blocks.GRAY_CONCRETE.defaultBlockState(), Blocks.COAL_BLOCK.defaultBlockState(),
                    Blocks.GRAY_CONCRETE.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                    Blocks.SAND.defaultBlockState(), Blocks.STONE.defaultBlockState());
            case SCULK -> new Palette(Blocks.SCULK.defaultBlockState(),
                    Blocks.SCULK_VEIN.defaultBlockState(), Blocks.DEEPSLATE.defaultBlockState(),
                    Blocks.DEEPSLATE.defaultBlockState(), Blocks.SCULK.defaultBlockState(),
                    Blocks.SCULK.defaultBlockState());
            case EVACUATION -> new Palette(Blocks.GRASS_BLOCK.defaultBlockState(),
                    Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.DIRT.defaultBlockState(),
                    Blocks.STONE.defaultBlockState(), Blocks.SAND.defaultBlockState(),
                    Blocks.SANDSTONE.defaultBlockState());
            case SALT_DOCK -> new Palette(Blocks.GRAVEL.defaultBlockState(), Blocks.ORANGE_TERRACOTTA.defaultBlockState(),
                    Blocks.TUFF.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                    Blocks.ANDESITE.defaultBlockState(), Blocks.STONE.defaultBlockState());
            case RECLAIMED_FARM -> new Palette(Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.PACKED_MUD.defaultBlockState(),
                    Blocks.DIRT.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                    Blocks.MUD.defaultBlockState(), Blocks.STONE.defaultBlockState());
            case WIND_FARM -> new Palette(Blocks.STONE.defaultBlockState(), Blocks.COARSE_DIRT.defaultBlockState(),
                    Blocks.ANDESITE.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                    Blocks.GRAVEL.defaultBlockState(), Blocks.STONE.defaultBlockState());
            case QUARANTINE_SHIP -> new Palette(Blocks.SANDSTONE.defaultBlockState(), Blocks.WHITE_TERRACOTTA.defaultBlockState(),
                    Blocks.SANDSTONE.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                    Blocks.SAND.defaultBlockState(), Blocks.STONE.defaultBlockState());
            case MEGASTRUCTURE -> legacyPalette(3); // Constructed decks bypass terrain palettes.
            case DIAMOND -> new Palette(Blocks.DIAMOND_BLOCK.defaultBlockState(),
                    Blocks.DIAMOND_BLOCK.defaultBlockState(), Blocks.DIAMOND_BLOCK.defaultBlockState(),
                    Blocks.DIAMOND_BLOCK.defaultBlockState(), Blocks.DIAMOND_BLOCK.defaultBlockState(),
                    Blocks.DIAMOND_BLOCK.defaultBlockState());
        };
    }

    /** 旧版纯等级色板（type==null 时使用，保持旧存档地形不变）。 */
    private static Palette legacyPalette(int level) {
        return switch (level) {
            case 1 -> new Palette(Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.GRASS_BLOCK.defaultBlockState(),
                    Blocks.DIRT.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                    Blocks.SANDSTONE.defaultBlockState(), Blocks.SANDSTONE.defaultBlockState());
            case 2 -> new Palette(Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.PODZOL.defaultBlockState(),
                    Blocks.DIRT.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                    Blocks.SANDSTONE.defaultBlockState(), Blocks.TUFF.defaultBlockState());
            case 3 -> new Palette(Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.MUD.defaultBlockState(),
                    Blocks.DIRT.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                    Blocks.TUFF.defaultBlockState(), Blocks.TUFF.defaultBlockState());
            case 4 -> new Palette(Blocks.COARSE_DIRT.defaultBlockState(), Blocks.SOUL_SOIL.defaultBlockState(),
                    Blocks.COARSE_DIRT.defaultBlockState(), Blocks.ANDESITE.defaultBlockState(),
                    Blocks.TUFF.defaultBlockState(), Blocks.SOUL_SAND.defaultBlockState());
            default -> new Palette(Blocks.BLACKSTONE.defaultBlockState(), Blocks.BASALT.defaultBlockState(),
                    Blocks.BASALT.defaultBlockState(), Blocks.BLACKSTONE.defaultBlockState(),
                    Blocks.BASALT.defaultBlockState(), Blocks.MAGMA_BLOCK.defaultBlockState());
        };
    }

    /** 地形高度（陆地列）：等级越高山越高。类型影响地形风格：高原=平顶，沼泽=低平，火山=锥形。 */
    private static int surfaceY(SixtySecondsIsland island, int x, int z, float landVal) {
        if (IslandMegastructures.is(island)) return IslandMegastructures.surface(island, x, z);
        float mountain = fbm(island.seed ^ 0x5DEECE66DL, x * 0.045, z * 0.045, 3);
        double normLand = Math.max(0, landVal - LAND_THRESHOLD);

        SixtySecondsIsland.Type type = island.type;
        if (type == null) {
            float h = (float) Math.pow(normLand, 1.15)
                    * (8 + island.level * 5 + mountain * (12 + island.level * 5));
            return island.seaY + (int) h;
        }

        float h = switch (type) {
            case NUCLEAR, SUNKEN_CITY -> (float) Math.min(6, Math.max(0, normLand * 36));
            case FLESH_MOUNTAIN -> (float) (Math.pow(normLand, 1.25) * (55 + mountain * 12));
            case SALT_DOCK -> (float) (normLand * 5 + mountain);
            case RECLAIMED_FARM -> (float) Math.floor(normLand * 7);
            // 小岛留出缓坡滩头，避免 3×3 码头被碎崖截断。
            case WIND_FARM -> (float) (Math.min(1, normLand * 2.4) * Math.min(island.radius / 12.0, 10 + mountain * 6));
            case QUARANTINE_SHIP -> (float) (normLand * 4 + mountain);
            case PLATEAU -> {
                // 高原：平顶+陡崖——中心部分压缩高差，边缘急剧上升
                double centerDist = Math.sqrt(island.distSqr(x + 0.5, z + 0.5)) / island.radius;
                if (centerDist < 0.4) {
                    yield (float) (10 + island.level * 4 + mountain * 4); // 平顶，稳定的高原面
                }
                yield (float) (Math.pow(normLand, 0.7) * (6 + island.level * 3 + mountain * 8)); // 边缘陡升
            }
            case MARSH -> {
                // 沼泽：极低平，几乎不隆起
                yield (float) (normLand * (3 + island.level * 2 + mountain * 4));
            }
            case VOLCANIC -> {
                // 火山：锥形山体，中心急速拔高
                yield (float) (Math.pow(normLand, 2.0) * (10 + island.level * 7 + mountain * 16));
            }
            case CORAL -> {
                // 环礁：极低平（只是一圈沙/珊瑚礁盘露出水面）
                yield (float) (normLand * (2 + island.level + mountain * 3));
            }
            case BARREN -> {
                // 荒芜：低矮丘陵
                yield (float) (Math.pow(normLand, 1.0) * (5 + island.level * 3 + mountain * 8));
            }
            case MESA -> {
                // 红台地：平顶+陡崖（类似高原，略低）
                double centerDist = Math.sqrt(island.distSqr(x + 0.5, z + 0.5)) / island.radius;
                if (centerDist < 0.4) {
                    yield (float) (8 + island.level * 3 + mountain * 3);
                }
                yield (float) (Math.pow(normLand, 0.7) * (5 + island.level * 2 + mountain * 7));
            }
            case SWAMP -> {
                // 毒沼：极低平，类似沼泽
                yield (float) (normLand * (3 + island.level * 2 + mountain * 4));
            }
            case CRYSTAL -> {
                // 晶簇：尖峰耸立
                yield (float) (Math.pow(normLand, 1.3) * (10 + island.level * 6 + mountain * (14 + island.level * 6)));
            }
            case ABYSS -> {
                // 深渊：整体压低，凹陷感
                yield (float) (Math.pow(normLand, 0.9) * (4 + island.level * 2 + mountain * 6));
            }
            case INFERNO -> {
                // 炼狱：锥形山体（类似火山，略平缓）
                yield (float) (Math.pow(normLand, 1.8) * (9 + island.level * 6 + mountain * 14));
            }
            default -> {
                // 热带/冰霜/密林/废墟/隔离/油井/军事/遗弃/灰烬/撤离点：标准地形
                yield (float) (Math.pow(normLand, 1.15)
                        * (8 + island.level * 5 + mountain * (12 + island.level * 5)));
            }
        };
        // 内陆高台与原坡面取低值，保持海滩连续。两种生态采用不同台面标高。
        if (island.terraced) h = Math.min(h, (type == SixtySecondsIsland.Type.ASHEN ? 23 : 17) + mountain * 3);
        if (island.terrainVersion >= 8 && type != SixtySecondsIsland.Type.EVACUATION) {
            double folds = fbm(island.seed ^ 0x8E11EFL, x / 54.0, z / 54.0, 3) * 2 - 1;
            double channels = fbm(island.seed ^ 0xC4A11EL, x / 33.0, z / 33.0, 2);
            double relief = switch (type) {
                case MEGASTRUCTURE -> 0;
                case TROPICAL -> folds * 3;
                case MARSH -> -Math.pow(1 - Math.abs(channels * 2 - 1), 5) * 4;
                case VOLCANIC -> folds * 7 - Math.max(0, normLand - .65) * 24;
                case CORAL -> folds * 1.5;
                case FROST -> Math.abs(folds) * 7;
                case PLATEAU -> Math.floor(folds * 3) * 2;
                case JUNGLE -> folds * 6;
                case BARREN -> Math.abs(folds) * 4;
                case RUINS -> Math.floor(channels * 4) - 2;
                case QUARANTINE -> -Math.abs(folds) * 3;
                case OIL -> -channels * channels * 4;
                case MILITARY -> Math.floor(folds * 2) * 2;
                case ABYSS -> -Math.pow(1 - Math.abs(folds), 6) * 6;
                case INFERNO -> folds * 6 - channels * channels * 3;
                case FORSAKEN -> folds * 4;
                case CRYSTAL -> Math.abs(folds) * 9;
                case SWAMP -> -Math.pow(channels, 3) * 4;
                case MESA -> Math.floor(folds * 4) * 2;
                case ASHEN -> folds * 3 - channels * 2;
                case SCULK -> -Math.pow(1 - Math.abs(folds), 4) * 4;
                case DIAMOND -> Math.abs(folds) * 5;
                case SALT_DOCK -> channels * 1.5;
                case RECLAIMED_FARM -> Math.floor(channels * 3);
                case WIND_FARM -> folds * 5;
                case QUARANTINE_SHIP -> -channels * 1.5;
                case EVACUATION -> 0;
                case NUCLEAR, SUNKEN_CITY -> 0;
                case FLESH_MOUNTAIN -> Math.abs(folds) * 9;
            };
            h = (float) Math.max(0, h + relief * Math.min(1, normLand * 4));
        }
        if (island.terrainVersion >= 9 && type == SixtySecondsIsland.Type.EVACUATION)
            h = (float) Math.min(4, Math.max(0, normLand * 28));
        if (island.terrainVersion >= 9 && type == SixtySecondsIsland.Type.FLESH_MOUNTAIN)
            h = Math.min(h, 55); // A level ossuary crown sits above the ribbed mountain slopes.
        if(island.terrainVersion>=10 && type!=SixtySecondsIsland.Type.EVACUATION) {
            double inland=RegionalRelief.fade(normLand);
            double ridge=fbm(island.seed^0x5A11E7L,x/92.0,z/92.0,3)*2-1;
            double detail=fbm(island.seed^0xB14FFL,x/28.0,z/28.0,2)*2-1;
            boolean industrial=type==SixtySecondsIsland.Type.NUCLEAR || type==SixtySecondsIsland.Type.SUNKEN_CITY;
            if(industrial) {
                // Keep the existing plant and city districts on buildable terraces; shape the wider island.
                double dx=x-island.centerX,dz=z-island.centerZ;
                double pad=type==SixtySecondsIsland.Type.NUCLEAR?Math.max(Math.abs(dx)/140,Math.abs(dz)/90)
                        : Math.max(Math.abs(dx)/220,Math.abs(dz+30)/260);
                h+=(float)((Math.max(0,ridge)*13+detail*2)*inland*RegionalRelief.fade((pad-1)*2));
            } else if(type!=SixtySecondsIsland.Type.FLESH_MOUNTAIN) {
                double amplitude=switch(type) {case MARSH,SWAMP,CORAL,SALT_DOCK,QUARANTINE_SHIP->2;case INFERNO,VOLCANIC,CRYSTAL,PLATEAU,MESA->11;default->7;};
                h=(float)Math.max(0,h+(ridge*amplitude+detail*2)*inland);
            }
        }
        return island.seaY + (island.terrainVersion >= 9 ? Math.min(HEIGHT_ABOVE_SEA - 4, (int) h) : (int) h);
    }

    private static final class RegionalRelief {
        static double fade(double t) {t=Math.clamp(t,0,1);return t*t*(3-2*t);}
    }

    /** 环礁的外坡可超出基准半径和水裙边；区块筛选和逐列采样必须使用同一范围。 */
    public static int terrainRadius(SixtySecondsIsland island) {
        if (IslandMegastructures.is(island)) return island.radius + 4;
        if (island.shaped) return (int) Math.ceil(island.radius * SHAPE_LIMIT) + WATER_SKIRT;
        int outer = island.radius + WATER_SKIRT;
        return island.type == SixtySecondsIsland.Type.CORAL
                ? Math.max(outer, (int) Math.ceil(island.radius * SHAPE_LIMIT)) : outer;
    }

    record TerrainColumn(SixtySecondsIsland island, int surface, float value) {
        boolean isLand() {
            return value > LAND_THRESHOLD;
        }

        boolean dropsTo(@Nullable TerrainColumn neighbor) {
            return neighbor != null && neighbor.island != island && neighbor.isLand()
                    && surface - neighbor.surface >= 3;
        }

        boolean above(TerrainColumn other) {
            if (isLand() != other.isLand()) return isLand();
            if (surface != other.surface) return surface > other.surface;
            if (value != other.value) return value > other.value;
            if (island.id != other.island.id) return island.id < other.island.id;
            return island.seed < other.island.seed;
        }
    }

    /** 取各岛实际地形的并集。不同生态的高度曲线不同，不能仅按 landValue 选岛。 */
    static @Nullable TerrainColumn columnAt(List<SixtySecondsIsland> islands, int x, int z) {
        TerrainColumn best = null;
        for (SixtySecondsIsland island : islands) {
            int reach = terrainRadius(island);
            double distSqr = island.distSqr(x + 0.5, z + 0.5);
            if (distSqr > (double) reach * reach) continue;

            float value = landValue(island, x, z);
            if (island.shaped && (LAND_THRESHOLD - value) * island.radius >= WATER_SKIRT) continue;
            int surface = value > LAND_THRESHOLD ? surfaceY(island, x, z, value)
                    : island.seaY - 2 - (int) (2 * fbm(island.seed ^ 77L, x * 0.08, z * 0.08, 2));
            TerrainColumn column = new TerrainColumn(island, surface, value);
            if (best == null || column.above(best)) best = column;
        }
        return best;
    }

    /** 从陡峭接缝的高侧向外铺坡，只抬高已有陆地。采样包含区块外一圈，不依赖邻块生成顺序。 */
    static int[] joinFloors(List<SixtySecondsIsland> islands, int x0, int z0) {
        int[] floors = new int[PATCH * PATCH];
        if (islands.size() < 2) return floors;

        int span = PATCH + JOIN_RADIUS * 2;
        TerrainColumn[][] raw = new TerrainColumn[span][span];
        for (int x = 0; x < span; x++) {
            for (int z = 0; z < span; z++) {
                raw[x][z] = columnAt(islands, x0 + x - JOIN_RADIUS, z0 + z - JOIN_RADIUS);
            }
        }
        for (int x = 1; x < span - 1; x++) {
            for (int z = 1; z < span - 1; z++) {
                TerrainColumn high = raw[x][z];
                if (high == null || !high.isLand()) continue;
                if (!high.dropsTo(raw[x - 1][z]) && !high.dropsTo(raw[x + 1][z])
                        && !high.dropsTo(raw[x][z - 1]) && !high.dropsTo(raw[x][z + 1])) continue;

                // 通常每格降低一格；山体很高时加大坡度，让坡脚在采样范围内回到海平面。
                double slope = Math.max(1.0, (high.surface() - high.island().seaY) / (double) JOIN_RADIUS);
                for (int i = 0; i < floors.length; i++) {
                    int dx = i % PATCH + JOIN_RADIUS - x, dz = i / PATCH + JOIN_RADIUS - z;
                    double distance = Math.sqrt(dx * dx + dz * dz);
                    int y = high.surface() - (int) Math.round(distance * slope);
                    floors[i] = Math.max(floors[i], y);
                }
            }
        }
        return floors;
    }

    /** 选址与实际铺地共用同一条最终高度/归属查询，负坐标也按 16 格对齐。 */
    static @Nullable TerrainColumn finalColumn(List<SixtySecondsIsland> islands, int[] floors, int x, int z) {
        TerrainColumn raw = columnAt(islands, x, z);
        if (raw == null || !raw.isLand()) return raw;
        int floor = floors[(z & 15) * PATCH + (x & 15)];
        return floor > raw.surface() ? new TerrainColumn(raw.island(), floor, raw.value()) : raw;
    }

    /** 海床、岛基和地表使用同一批最终列。 */
    static TerrainColumn[] patch(List<SixtySecondsIsland> islands, int x0, int z0) {
        TerrainColumn[] columns = new TerrainColumn[PATCH * PATCH];
        if (islands.isEmpty()) return columns;
        int[] floors = joinFloors(islands, x0, z0);
        for (int i = 0; i < columns.length; i++) {
            columns[i] = finalColumn(islands, floors, x0 + i % PATCH, z0 + i / PATCH);
        }
        return columns;
    }

    /** 前四格浅水托住栈桥，外沿平滑降至当地海床。部分岛在岩坡内留一条横贯两侧的水洞。 */
    static int foundationTop(TerrainColumn column, int bed) {
        var island = column.island();
        if (column.isLand()) return island.seaY - DEPTH_BELOW_SEA - 1;
        double distance = (LAND_THRESHOLD - column.value()) * island.radius;
        double t = Math.clamp((WATER_SKIRT - distance) / (WATER_SKIRT - 4.0), 0, 1);
        return (int) Math.round(bed + (column.surface() - bed) * t * t * (3 - 2 * t));
    }

    static void buildFoundation(BulkSectionAccess bsa, TerrainColumn column, int x, int z, int bed) {
        var island = column.island();
        if (IslandMegastructures.is(island)) return;
        int top = foundationTop(column, bed);
        long cave = OceanGeneration.mix(island.seed ^ 0xCA7EL);
        int lateral = (cave & 4) == 0 ? x - island.centerX : z - island.centerZ;
        int offset = (int) (island.radius * ((cave & 8) == 0 ? 0.42 : -0.42));
        int delta = lateral - offset;
        boolean tunnel = (cave & 3) == 0 && Math.abs(delta) <= 4;
        BlockState rock = (island.type == SixtySecondsIsland.Type.CORAL ? Blocks.PRISMARINE : Blocks.STONE).defaultBlockState();
        for (int y = bed + 1; y <= top; y++) {
            int dy = y - (island.seaY - 19);
            if (tunnel && delta * delta + dy * dy <= 16) continue;
            setPrimer(bsa, x, y, z, rock);
        }
    }

    /** 每列仅写一次，返回各岛露出的陆地列，供后续装饰和废墟选点。 */
    static Map<SixtySecondsIsland, BitSet> buildPatchPrimer(BulkSectionAccess bsa,
            TerrainColumn[] columns, int x0, int z0) {
        Map<SixtySecondsIsland, BitSet> land = new LinkedHashMap<>();
        Map<SixtySecondsIsland, Palette> palettes = new IdentityHashMap<>();
        BlockState water = Blocks.WATER.defaultBlockState();
        for (int x = x0; x < x0 + PATCH; x++) {
            for (int z = z0; z < z0 + PATCH; z++) {
                TerrainColumn column = columns[(z - z0) * PATCH + x - x0];
                if (column == null) continue;
                SixtySecondsIsland island = column.island();
                if (IslandMegastructures.is(island)) continue;
                Palette pal = palettes.computeIfAbsent(island, SixtySecondsIslandGenerator::palette);
                int yMin = island.seaY - DEPTH_BELOW_SEA;
                if (island.shaped) yMin = Math.max(OceanSeabedTerrain.BEDROCK_Y + 1, yMin);
                int surface = column.surface();
                if (column.isLand()) {
                    int index = (z - z0) * PATCH + x - x0;
                    land.computeIfAbsent(island, key -> new BitSet(PATCH * PATCH)).set(index);
                    boolean beach = surface <= island.seaY;
                    float topNoise = fbm(island.seed ^ 31L, x * 0.11, z * 0.11, 2);
                    for (int y = yMin; y <= surface; y++) {
                        BlockState state;
                        if (y == surface) {
                            state = island.shaped && Math.abs(x - island.dockX) <= 2 && Math.abs(z - island.dockZ) <= 2
                                    ? Blocks.STONE.defaultBlockState() : beach ? pal.beach() : (topNoise > 0.62F ? pal.topAlt() : pal.top());
                        } else if (y >= surface - 2) {
                            state = beach ? pal.beach() : pal.under();
                        } else {
                            state = pal.core();
                        }
                        setPrimer(bsa, x, y, z, state);
                    }
                } else if (!island.shaped) {
                    for (int y = yMin; y <= island.seaY; y++) {
                        setPrimer(bsa, x, y, z, y <= surface ? pal.seabed() : water);
                    }
                }
            }
        }
        return land;
    }

    /** 直接写 primer（不触发更新），参照 LostCities 的 SectionCache.setBlock 写法。 */
    static void setPrimer(BulkSectionAccess bsa, int x, int y, int z, BlockState state) {
        LevelChunkSection section = bsa.getSection(new BlockPos(x, y, z));
        if (section != null) {
            section.setBlockState(x & 15, y & 15, z & 15, state, false);
        }
    }

    // ── 装饰：树木 / 岩石 / 植被 ───────────────────────────────────────────

    static void decorate(Placer p, SixtySecondsIsland island) {
        if (island.terrainVersion >= 8) return; // v8 uses complete, spaced landscape groups and patch vegetation.
        RandomSource rng = RandomSource.create(island.seed ^ 0xDEC0L);
        float dm = island.size.decoMult;
        SixtySecondsIsland.Type type = island.type;

        // ── 树木：数量与品种因类型而异 ──
        int treeMult = treeCountMultiplier(type, island.level);
        int trees = Math.max(type == SixtySecondsIsland.Type.CORAL || type == SixtySecondsIsland.Type.BARREN ? 0 : 1,
                (int) (dm * treeMult));
        boolean industrial = type == SixtySecondsIsland.Type.SALT_DOCK || type == SixtySecondsIsland.Type.WIND_FARM
                || type == SixtySecondsIsland.Type.QUARANTINE_SHIP;
        for (int i = 0; !industrial && i < trees + rng.nextInt(Math.max(1, (int) (dm * 4))); i++) {
            BlockPos ground = randomGround(p,island, rng, 0.15, 0.85);
            if (ground == null) continue;
            placeTree(p, island, ground, rng);
        }

        // ── 岩石堆 ──
        int rocks = Math.max(1, (int) (dm * (4 + island.level)));
        BlockState rock = rockBlock(type);
        for (int i = 0; i < rocks; i++) {
            BlockPos ground = randomGround(p,island, rng, 0.1, 0.9);
            if (ground == null) continue;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (rng.nextFloat() < 0.6F) {
                        p.set(ground.offset(dx, 0, dz), rock);
                        if (rng.nextFloat() < 0.3F) {
                            p.set(ground.offset(dx, 1, dz), rock);
                        }
                    }
                }
            }
        }

        // ── 低植被 ──
        int flora = Math.max(type == SixtySecondsIsland.Type.BARREN ? 5 : 1,
                (int) (dm * floraCount(type, island.level)));
        for (int i = 0; i < flora; i++) {
            BlockPos ground = randomGround(p,island, rng, 0.1, 0.95);
            if (ground == null) continue;
            BlockState below = p.getBlockState(ground.below());
            BlockState plant = plantBlock(type, island.level, below, rng);
            if (plant != null) p.set(ground, plant);
        }

        // ── 类型特殊装饰 ──
        typeSpecial(p, island, rng);
    }

    /** 树木数量基数（类型×等级）。 */
    private static int treeCountMultiplier(SixtySecondsIsland.Type type, int level) {
        if (type == null) {
            return switch (level) { case 1 -> 6; case 2 -> 10; case 3 -> 9; case 4 -> 5; default -> 3; };
        }
        return switch (type) {
            case TROPICAL -> 8 + level;
            case MARSH -> 5;
            case VOLCANIC -> Math.max(1, 4 - level);
            case CORAL, BARREN, OIL, ABYSS, INFERNO, CRYSTAL, ASHEN -> 0;
            case FROST -> 4 + level;
            case PLATEAU -> 3;
            case JUNGLE -> 12 + level * 2;
            case RUINS -> 4;
            case QUARANTINE -> 2;
            case MILITARY -> 2;
            case FORSAKEN -> 3;
            case SWAMP -> 6;
            case MESA -> 1;
            case SCULK -> 0;
            case DIAMOND -> 0;
            case SALT_DOCK, WIND_FARM, QUARANTINE_SHIP -> 0;
            case RECLAIMED_FARM -> 4;
            case EVACUATION -> 3;
            case NUCLEAR, SUNKEN_CITY, FLESH_MOUNTAIN, MEGASTRUCTURE -> 0;
        };
    }

    /** 岩石材质。 */
    private static BlockState rockBlock(SixtySecondsIsland.Type type) {
        if (type == null) return Blocks.MOSSY_COBBLESTONE.defaultBlockState();
        return switch (type) {
            case VOLCANIC -> Blocks.BLACKSTONE.defaultBlockState();
            case CORAL -> Blocks.PRISMARINE.defaultBlockState();
            case FROST -> Blocks.PACKED_ICE.defaultBlockState();
            case PLATEAU -> Blocks.ANDESITE.defaultBlockState();
            case BARREN -> Blocks.COBBLESTONE.defaultBlockState();
            case RUINS -> Blocks.STONE_BRICKS.defaultBlockState();
            case OIL -> Blocks.BLACKSTONE.defaultBlockState();
            case QUARANTINE -> Blocks.TERRACOTTA.defaultBlockState();
            case MILITARY -> Blocks.ANDESITE.defaultBlockState();
            case ABYSS -> Blocks.DEEPSLATE.defaultBlockState();
            case INFERNO -> Blocks.BASALT.defaultBlockState();
            case FORSAKEN -> Blocks.CYAN_TERRACOTTA.defaultBlockState();
            case CRYSTAL -> Blocks.AMETHYST_BLOCK.defaultBlockState();
            case SWAMP -> Blocks.MOSSY_COBBLESTONE.defaultBlockState();
            case MESA -> Blocks.RED_SANDSTONE.defaultBlockState();
            case ASHEN -> Blocks.COAL_BLOCK.defaultBlockState();
            case SCULK -> Blocks.DEEPSLATE.defaultBlockState();
            case DIAMOND -> Blocks.DIAMOND_BLOCK.defaultBlockState();
            default -> Blocks.MOSSY_COBBLESTONE.defaultBlockState();
        };
    }

    /** 植被数量。 */
    private static int floraCount(SixtySecondsIsland.Type type, int level) {
        if (type == null) return level <= 3 ? 40 : 14;
        return switch (type) {
            case TROPICAL -> 50 + level * 5;
            case MARSH -> 30;
            case VOLCANIC -> 8 + level;
            case CORAL -> 0;
            case FROST -> 10;
            case PLATEAU -> 20;
            case JUNGLE -> 55 + level * 8;
            case BARREN -> 5;
            case RUINS -> 18;
            case QUARANTINE -> 12;
            case OIL -> 2;
            case MILITARY -> 14;
            case ABYSS -> 4;
            case INFERNO -> 6;
            case FORSAKEN -> 16;
            case CRYSTAL -> 8;
            case SWAMP -> 38;
            case MESA -> 10;
            case ASHEN -> 4;
            case SCULK -> 0;
            case DIAMOND -> 0;
            case RECLAIMED_FARM -> 42;
            case SALT_DOCK, WIND_FARM, QUARANTINE_SHIP -> 0;
            case EVACUATION -> 12;
            case NUCLEAR, SUNKEN_CITY -> 5;
            case FLESH_MOUNTAIN, MEGASTRUCTURE -> 0;
        };
    }

    /** 低植被品种。 */
    private static BlockState plantBlock(SixtySecondsIsland.Type type, int level, BlockState below,
            RandomSource rng) {
        if (type == null) {
            // 旧版纯等级逻辑
            if (level <= 3 && (below.is(Blocks.GRASS_BLOCK) || below.is(Blocks.DIRT))) {
                return rng.nextFloat() < 0.7F ? Blocks.SHORT_GRASS.defaultBlockState()
                        : Blocks.FERN.defaultBlockState();
            }
            if (below.is(Blocks.SANDSTONE) || below.is(Blocks.COARSE_DIRT) || below.is(Blocks.TUFF)) {
                return Blocks.DEAD_BUSH.defaultBlockState();
            }
            return null;
        }
        return switch (type) {
            case TROPICAL -> (below.is(Blocks.GRASS_BLOCK) || below.is(Blocks.DIRT))
                    ? (rng.nextFloat() < 0.6F ? Blocks.FERN.defaultBlockState()
                            : Blocks.SHORT_GRASS.defaultBlockState())
                    : below.is(Blocks.SAND) ? Blocks.DEAD_BUSH.defaultBlockState() : null;
            case MARSH -> (below.is(Blocks.GRASS_BLOCK) || below.is(Blocks.MUD) || below.is(Blocks.PODZOL))
                    ? (rng.nextFloat() < 0.5F ? Blocks.BROWN_MUSHROOM.defaultBlockState()
                            : Blocks.RED_MUSHROOM.defaultBlockState())
                    : null;
            case VOLCANIC -> (below.is(Blocks.BLACKSTONE) || below.is(Blocks.BASALT))
                    ? Blocks.DEAD_BUSH.defaultBlockState() : null;
            case FROST -> (below.is(Blocks.SNOW_BLOCK) || below.is(Blocks.PACKED_ICE))
                    ? (rng.nextFloat() < 0.6F ? Blocks.SHORT_GRASS.defaultBlockState() : null) : null;
            case PLATEAU -> (below.is(Blocks.GRASS_BLOCK) || below.is(Blocks.TERRACOTTA))
                    ? (rng.nextFloat() < 0.5F ? Blocks.SHORT_GRASS.defaultBlockState()
                            : Blocks.DEAD_BUSH.defaultBlockState())
                    : null;
            case JUNGLE -> (below.is(Blocks.GRASS_BLOCK) || below.is(Blocks.PODZOL) || below.is(Blocks.DIRT))
                    ? Blocks.FERN.defaultBlockState() : null;
            case BARREN -> below.is(Blocks.COARSE_DIRT) || below.is(Blocks.GRAVEL)
                    ? Blocks.DEAD_BUSH.defaultBlockState() : null;
            case RUINS -> below.is(Blocks.STONE_BRICKS) || below.is(Blocks.CRACKED_STONE_BRICKS)
                    || below.is(Blocks.SAND) ? Blocks.DEAD_BUSH.defaultBlockState() : null;
            case QUARANTINE -> below.is(Blocks.ORANGE_TERRACOTTA) || below.is(Blocks.TERRACOTTA)
                    || below.is(Blocks.SAND) ? (rng.nextFloat() < 0.5F ? Blocks.BROWN_MUSHROOM
                            : Blocks.RED_MUSHROOM).defaultBlockState() : null;
            case OIL -> below.is(Blocks.BLACK_CONCRETE) || below.is(Blocks.OBSIDIAN)
                    || below.is(Blocks.BLACKSTONE) ? Blocks.DEAD_BUSH.defaultBlockState() : null;
            case MILITARY -> below.is(Blocks.SANDSTONE) || below.is(Blocks.WHITE_CONCRETE)
                    || below.is(Blocks.SAND) ? Blocks.DEAD_BUSH.defaultBlockState() : null;
            case ABYSS -> below.is(Blocks.DEEPSLATE) || below.is(Blocks.BLACKSTONE)
                    ? Blocks.DEAD_BUSH.defaultBlockState() : null;
            case INFERNO -> below.is(Blocks.BASALT) || below.is(Blocks.BLACKSTONE)
                    || below.is(Blocks.MAGMA_BLOCK) ? Blocks.DEAD_BUSH.defaultBlockState() : null;
            case FORSAKEN -> below.is(Blocks.CYAN_TERRACOTTA) || below.is(Blocks.CRACKED_STONE_BRICKS)
                    || below.is(Blocks.SAND) ? (rng.nextFloat() < 0.5F ? Blocks.BROWN_MUSHROOM
                            : Blocks.RED_MUSHROOM).defaultBlockState() : null;
            case CRYSTAL -> below.is(Blocks.QUARTZ_BLOCK) || below.is(Blocks.AMETHYST_BLOCK)
                    ? Blocks.SHORT_GRASS.defaultBlockState() : null;
            case SWAMP -> below.is(Blocks.MYCELIUM) || below.is(Blocks.MUD)
                    ? (rng.nextFloat() < 0.5F ? Blocks.BROWN_MUSHROOM
                            : Blocks.RED_MUSHROOM).defaultBlockState() : null;
            case MESA -> below.is(Blocks.RED_SANDSTONE) || below.is(Blocks.TERRACOTTA)
                    || below.is(Blocks.RED_SAND) ? Blocks.DEAD_BUSH.defaultBlockState() : null;
            case ASHEN -> below.is(Blocks.GRAY_CONCRETE) || below.is(Blocks.COAL_BLOCK)
                    || below.is(Blocks.SAND) ? Blocks.DEAD_BUSH.defaultBlockState() : null;
            case RECLAIMED_FARM, EVACUATION -> (below.is(Blocks.GRASS_BLOCK) || below.is(Blocks.DIRT))
                    ? (rng.nextFloat() < 0.6F ? Blocks.FERN.defaultBlockState()
                            : Blocks.SHORT_GRASS.defaultBlockState()) : null;
            default -> null;
        };
    }

    /** 类型专属特殊装饰。 */
    private static void typeSpecial(Placer p, SixtySecondsIsland island, RandomSource rng) {
        SixtySecondsIsland.Type type = island.type;
        if (type == null) {
            // 旧版：level 5 火山岛岩浆块
            if (island.level >= 5) {
                float dm = island.size.decoMult;
                int lava = Math.max(1, (int) (dm * 8));
                for (int i = 0; i < lava; i++) {
                    BlockPos ground = randomGround(p,island, rng, 0.0, 0.4);
                    if (ground != null) p.set(ground.below(), Blocks.MAGMA_BLOCK.defaultBlockState());
                }
            }
            return;
        }
        float dm = island.size.decoMult;
        switch (type) {
            case VOLCANIC -> {
                // 山顶岩浆块 + 随机火焰
                int lava = Math.max(1, (int) (dm * 10));
                for (int i = 0; i < lava; i++) {
                    BlockPos ground = randomGround(p,island, rng, 0.0, 0.35);
                    if (ground != null) {
                        p.set(ground.below(), Blocks.MAGMA_BLOCK.defaultBlockState());
                        if (rng.nextFloat() < 0.15F) p.set(ground.above(), Blocks.FIRE.defaultBlockState());
                    }
                }
            }
            case MARSH -> {
                // 沼泽水面随机莲叶
                int pads = Math.max(1, (int) (dm * 6));
                for (int i = 0; i < pads; i++) {
                    BlockPos ground = randomGround(p,island, rng, 0.3, 0.9);
                    if (ground != null && ground.getY() <= island.seaY) {
                        p.set(ground, Blocks.LILY_PAD.defaultBlockState());
                    }
                }
            }
            case CORAL -> {
                // 环礁潟湖/礁盘上散布珊瑚
                int coral = Math.max(1, (int) (dm * 12));
                for (int i = 0; i < coral; i++) {
                    BlockPos ground = randomGround(p,island, rng, 0.1, 1.0);
                    if (ground != null && ground.getY() <= island.seaY + 2) {
                        BlockState c = rng.nextFloat() < 0.5F
                                ? Blocks.BRAIN_CORAL_BLOCK.defaultBlockState()
                                : rng.nextFloat() < 0.5F
                                        ? Blocks.TUBE_CORAL_BLOCK.defaultBlockState()
                                        : Blocks.HORN_CORAL_BLOCK.defaultBlockState();
                        p.set(ground, c);
                    }
                }
                // 海泡菜
                int pickles = Math.max(1, (int) (dm * 8));
                for (int i = 0; i < pickles; i++) {
                    BlockPos ground = randomGround(p,island, rng, 0.5, 1.0);
                    if (ground != null && ground.getY() <= island.seaY) {
                        p.set(ground, Blocks.SEA_PICKLE.defaultBlockState());
                    }
                }
            }
            case FROST -> {
                // 冰霜岛：额外积雪层
                int snow = Math.max(1, (int) (dm * 20));
                for (int i = 0; i < snow; i++) {
                    BlockPos ground = randomGround(p,island, rng, 0.0, 0.8);
                    if (ground != null && p.getBlockState(ground).isAir()
                            && p.getBlockState(ground.below()).isSolidRender(null, ground.below())) {
                        p.set(ground, Blocks.SNOW.defaultBlockState());
                    }
                }
            }
            case JUNGLE -> {
                // 密林岛：藤蔓挂满树干/悬崖
                int vines = Math.max(1, (int) (dm * 20));
                for (int i = 0; i < vines; i++) {
                    BlockPos ground = randomGround(p,island, rng, 0.0, 0.8);
                    if (ground != null) {
                        for (int dy = 1; dy <= 3; dy++) {
                            BlockPos vp = ground.above(dy);
                            if (p.getBlockState(vp).isAir() && rng.nextFloat() < 0.4F) {
                                p.set(vp, Blocks.VINE.defaultBlockState());
                            }
                        }
                    }
                }
                // 随机可可豆
                int cocoa = Math.max(1, (int) (dm * 4));
                for (int i = 0; i < cocoa; i++) {
                    BlockPos ground = randomGround(p,island, rng, 0.1, 0.7);
                    if (ground != null && p.getBlockState(ground).isAir()) {
                        p.set(ground, Blocks.COCOA.defaultBlockState());
                    }
                }
            }
            case PLATEAU -> {
                // 高原岛：山顶/崖边额外岩石堆
                int extraRocks = Math.max(1, (int) (dm * 5));
                for (int i = 0; i < extraRocks; i++) {
                    BlockPos ground = randomGround(p,island, rng, 0.0, 0.3);
                    if (ground != null) {
                        p.set(ground.below(), Blocks.COBBLESTONE.defaultBlockState());
                        if (rng.nextBoolean()) p.set(ground, Blocks.COBBLESTONE.defaultBlockState());
                    }
                }
            }
            case INFERNO -> {
                // 炼狱岛：地表裂隙岩浆块 + 火焰
                int lava = Math.max(1, (int) (dm * 10));
                for (int i = 0; i < lava; i++) {
                    BlockPos ground = randomGround(p, island, rng, 0.0, 0.4);
                    if (ground != null) {
                        p.set(ground.below(), Blocks.MAGMA_BLOCK.defaultBlockState());
                        if (rng.nextFloat() < 0.2F) p.set(ground.above(), Blocks.FIRE.defaultBlockState());
                    }
                }
            }
            case ABYSS -> {
                // 深渊岛：地表裂隙下界岩，阴森
                int cracks = Math.max(1, (int) (dm * 8));
                for (int i = 0; i < cracks; i++) {
                    BlockPos ground = randomGround(p, island, rng, 0.0, 0.5);
                    if (ground != null) p.set(ground.below(), Blocks.NETHERRACK.defaultBlockState());
                }
            }
            case CRYSTAL -> {
                // 晶簇岛：地表生长紫水晶簇
                int buds = Math.max(1, (int) (dm * 14));
                for (int i = 0; i < buds; i++) {
                    BlockPos ground = randomGround(p, island, rng, 0.1, 0.9);
                    if (ground != null && p.getBlockState(ground).isAir()) {
                        BlockState bud = rng.nextFloat() < 0.5F
                                ? Blocks.SMALL_AMETHYST_BUD.defaultBlockState()
                                : Blocks.AMETHYST_CLUSTER.defaultBlockState();
                        p.set(ground, bud);
                    }
                }
            }
            case SWAMP -> {
                // 毒沼岛：地表散布巨型蘑菇
                int mush = Math.max(1, (int) (dm * 6));
                for (int i = 0; i < mush; i++) {
                    BlockPos ground = randomGround(p, island, rng, 0.2, 0.9);
                    if (ground != null && p.getBlockState(ground).isAir()) {
                        p.set(ground, Blocks.MUSHROOM_STEM.defaultBlockState());
                        p.set(ground.above(), (rng.nextBoolean()
                                ? Blocks.RED_MUSHROOM_BLOCK : Blocks.BROWN_MUSHROOM_BLOCK).defaultBlockState());
                    }
                }
            }
            case MESA -> {
                // 红台地岛：红砂岩柱
                int pillars = Math.max(1, (int) (dm * 4));
                for (int i = 0; i < pillars; i++) {
                    BlockPos ground = randomGround(p, island, rng, 0.0, 0.4);
                    if (ground != null) {
                        int h = 2 + rng.nextInt(3);
                        for (int dy = 0; dy < h; dy++) p.set(ground.above(dy), Blocks.RED_SANDSTONE.defaultBlockState());
                    }
                }
            }
            case ASHEN -> {
                // 灰烬岛：地表木炭堆，死寂
                int coal = Math.max(1, (int) (dm * 6));
                for (int i = 0; i < coal; i++) {
                    BlockPos ground = randomGround(p, island, rng, 0.0, 0.6);
                    if (ground != null) p.set(ground, Blocks.COAL_BLOCK.defaultBlockState());
                }
            }
            case RUINS -> {
                // 废墟岛：散落石砖碎块
                int bricks = Math.max(1, (int) (dm * 6));
                for (int i = 0; i < bricks; i++) {
                    BlockPos ground = randomGround(p, island, rng, 0.0, 0.7);
                    if (ground != null) p.set(ground, Blocks.STONE_BRICKS.defaultBlockState());
                }
            }
            case QUARANTINE -> {
                // 隔离岛：锈红陶瓦堆
                int tiles = Math.max(1, (int) (dm * 6));
                for (int i = 0; i < tiles; i++) {
                    BlockPos ground = randomGround(p, island, rng, 0.0, 0.7);
                    if (ground != null) p.set(ground, Blocks.ORANGE_TERRACOTTA.defaultBlockState());
                }
            }
            case OIL -> {
                // 油井岛：地表黑色油渍斑块
                int oil = Math.max(1, (int) (dm * 6));
                for (int i = 0; i < oil; i++) {
                    BlockPos ground = randomGround(p, island, rng, 0.0, 0.8);
                    if (ground != null) p.set(ground, Blocks.BLACK_CONCRETE.defaultBlockState());
                }
            }
            case MILITARY -> {
                // 军事岛：铁栏杆残骸 + 砂岩堆
                int bars = Math.max(1, (int) (dm * 5));
                for (int i = 0; i < bars; i++) {
                    BlockPos ground = randomGround(p, island, rng, 0.0, 0.7);
                    if (ground != null && p.getBlockState(ground).isAir()) {
                        p.set(ground, Blocks.IRON_BARS.defaultBlockState());
                    }
                }
            }
            case FORSAKEN -> {
                // 遗弃岛：彩色陶瓦废墟
                int tiles = Math.max(1, (int) (dm * 6));
                for (int i = 0; i < tiles; i++) {
                    BlockPos ground = randomGround(p, island, rng, 0.0, 0.7);
                    if (ground != null) p.set(ground, Blocks.CYAN_TERRACOTTA.defaultBlockState());
                }
            }
            case DIAMOND -> {
                // 钻石岛：无特殊装饰，保持纯钻石块
            }
        }
    }

    private static void placeTree(Placer p, SixtySecondsIsland island, BlockPos ground, RandomSource rng) {
        SixtySecondsIsland.Type type = island.type;
        int level = island.level;
        boolean dead = type == SixtySecondsIsland.Type.VOLCANIC || type == SixtySecondsIsland.Type.BARREN
                || (type == null && level >= 4);

        BlockState log;
        BlockState leaves;
        int height = 4 + rng.nextInt(3);

        if (type == null) {
            // 旧版纯等级逻辑
            log = switch (level) {
                case 1 -> Blocks.OAK_LOG.defaultBlockState();
                case 2 -> Blocks.SPRUCE_LOG.defaultBlockState();
                case 3 -> Blocks.DARK_OAK_LOG.defaultBlockState();
                default -> Blocks.STRIPPED_OAK_LOG.defaultBlockState();
            };
            leaves = switch (level) {
                case 1 -> Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
                case 2 -> Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
                default -> Blocks.DARK_OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
            };
        } else {
            switch (type) {
                case TROPICAL -> {
                    log = Blocks.JUNGLE_LOG.defaultBlockState();
                    leaves = Blocks.JUNGLE_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
                    height = 5 + rng.nextInt(5); // 热带树更高
                }
                case MARSH -> {
                    log = Blocks.OAK_LOG.defaultBlockState();
                    leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
                    height = 3 + rng.nextInt(3);
                }
                case VOLCANIC -> {
                    log = Blocks.BASALT.defaultBlockState();
                    leaves = Blocks.AIR.defaultBlockState();
                    dead = true;
                    height = 2 + rng.nextInt(2);
                }
                case FROST -> {
                    log = Blocks.SPRUCE_LOG.defaultBlockState();
                    leaves = Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
                    height = 5 + rng.nextInt(4);
                }
                case PLATEAU -> {
                    log = Blocks.OAK_LOG.defaultBlockState();
                    leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
                    height = 3 + rng.nextInt(2);
                }
                case JUNGLE -> {
                    log = Blocks.JUNGLE_LOG.defaultBlockState();
                    leaves = Blocks.JUNGLE_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
                    height = 6 + rng.nextInt(6); // 密林树最高
                }
                default -> {
                    log = Blocks.OAK_LOG.defaultBlockState();
                    leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
                }
            }
        }

        for (int y = 0; y < height; y++) {
            p.set(ground.above(y), log);
        }
        if (dead) {
            if (rng.nextBoolean()) {
                p.set(ground.above(height - 1).relative(
                        net.minecraft.core.Direction.Plane.HORIZONTAL.getRandomDirection(rng)), log);
            }
            return;
        }
        BlockPos top = ground.above(height - 1);
        int leafRadius = type == SixtySecondsIsland.Type.JUNGLE ? 3 : 2;
        for (int dx = -leafRadius; dx <= leafRadius; dx++) {
            for (int dz = -leafRadius; dz <= leafRadius; dz++) {
                for (int dy = 0; dy <= 2; dy++) {
                    int man = Math.abs(dx) + Math.abs(dz) + dy;
                    if (man == 0 || man > 3 || rng.nextFloat() < 0.15F) continue;
                    BlockPos leafPos = top.offset(dx, dy, dz);
                    if (p.getBlockState(leafPos).isAir()) {
                        p.set(leafPos, leaves);
                    }
                }
            }
        }
        // 密林岛树顶额外藤蔓
        if (type == SixtySecondsIsland.Type.JUNGLE && rng.nextFloat() < 0.4F) {
            p.set(top.above(2), Blocks.VINE.defaultBlockState());
        }
    }

    // ── 物资箱 / 怪物 / 登岛点 ─────────────────────────────────────────────

    /** 物资箱抽类别池。 */
    private static final String[] BOX_CATEGORIES = {"food", "water", "medicine", "tool", "material", "weapon"};



    /** 登岛怪/驻岛怪变体（等级越高精英占比越大）。 */
    public static SixtySecondsMonsterEntity.Variant rollVariant(RandomSource rng, int level) {
        float danger = level / 5.0F;
        float r = rng.nextFloat();
        if (r < 0.08F + danger * 0.2F) {
            return SixtySecondsMonsterEntity.Variant.BRUTE;
        }
        if (r < 0.3F + danger * 0.3F) {
            return rng.nextBoolean() ? SixtySecondsMonsterEntity.Variant.RUNNER
                    : SixtySecondsMonsterEntity.Variant.SPITTER;
        }
        return SixtySecondsMonsterEntity.Variant.SHAMBLER;
    }

    /**
     * 岛上随机找一个可放置的地表空气格（其下为实心陆地、非水）；distMin/Max 为相对半径比例。
     * 供装饰/废墟/物资箱/怪物选点共用。
     */
    public static BlockPos randomGround(Placer p, SixtySecondsIsland island, RandomSource rng,
            double distMin, double distMax) {
        for (int attempt = 0; attempt < 24; attempt++) {
            double angle = rng.nextDouble() * Math.PI * 2;
            double dist = island.radius * (distMin + rng.nextDouble() * (distMax - distMin));
            int x = island.centerX + (int) Math.round(Math.cos(angle) * dist);
            int z = island.centerZ + (int) Math.round(Math.sin(angle) * dist);
            if (!p.contains(x, z)) {
                continue; // 越界列直接跳过：primer 路径下避免整岛扫描，性能关键
            }
            if (island.shaped && p.level() != null && (Math.abs(x - island.dockX) <= 12 && Math.abs(z - island.dockZ) <= 12
                    || !SixtySecondsIslands.belongsTo(p.level(), island, new BlockPos(x, island.seaY, z)))) continue;
            BlockPos ground = scanGround(p, island, x, z);
            if (ground != null) {
                return ground;
            }
        }
        return null;
    }

    /** 自上而下扫该列的地表：返回「地面上的第一格空气」；水面/无地面返回 null。 */
    public static BlockPos scanGround(Placer p, SixtySecondsIsland island, int x, int z) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = island.seaY + HEIGHT_ABOVE_SEA - 2; y > island.seaY - 2; y--) {
            pos.set(x, y, z);
            BlockState state = p.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            if (!state.getFluidState().isEmpty()) {
                return null; // 水面
            }
            return state.isSolidRender(null, pos) && p.getBlockState(pos.above()).isAir()
                    ? pos.above().immutable() : null;
        }
        return null;
    }


}
