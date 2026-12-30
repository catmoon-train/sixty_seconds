package net.exmo.sixty_seconds.island;

import net.exmo.sixty_seconds.content.block_entity.SupplyBoxBlockEntity;
import net.exmo.sixty_seconds.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.IntBinaryOperator;

/** 海洋维度单座废墟的最终写入清单。只在输出时裁剪，不读取已加载区块。 */
record RuinPlan(int template, long seed, Rotation rotation, BlockPos origin, BlockPos entrance,
                Bounds bounds, Map<BlockPos, BlockState> blocks, Map<BlockPos, Supply> boxes) {
    static final int UNSUITABLE = Integer.MIN_VALUE;

    record Bounds(int x0, int z0, int x1, int z1) {
        boolean intersects(int left, int north, int right, int south) {
            return x0 <= right && z0 <= south && x1 >= left && z1 >= north;
        }

        boolean intersects(Bounds other) {
            return intersects(other.x0, other.z0, other.x1, other.z1);
        }

        void reserve(BitSet mask, int x, int z) {
            for (int row = Math.max(z0, z); row <= Math.min(z1, z + 15); row++) {
                int start = (row - z) * 16;
                mask.set(start + Math.max(x0 - x, 0), start + Math.min(x1 - x, 15) + 1);
            }
        }
    }

    record Supply(boolean advanced, boolean random, boolean locked, String category) {
        Block block() {
            if (advanced) return locked ? ModBlocks.SIXTY_SECONDS_SUPPLY_BOX_ADVANCED_LOCKED
                    : ModBlocks.SIXTY_SECONDS_SUPPLY_BOX_ADVANCED;
            if (random) return ModBlocks.SIXTY_SECONDS_LOW_TIER_RANDOM_SUPPLY_BOX;
            return locked ? ModBlocks.SIXTY_SECONDS_SUPPLY_BOX_LOCKED : ModBlocks.SIXTY_SECONDS_SUPPLY_BOX;
        }
    }

    void writeTo(ChunkAccess chunk) {
        writeChunk(chunk.getPos().getMinBlockX(), chunk.getPos().getMinBlockZ(),
                (pos, state) -> place(chunk, pos, state, null),
                (pos, supply) -> place(chunk, pos, supply.block().defaultBlockState(), supply.category()));
    }

    /** ProtoChunk 会保存实体的完整 NBT 并交给 LevelChunk；由方块工厂区分普通箱和随机箱。 */
    private static void place(ChunkAccess chunk, BlockPos pos, BlockState state, String category) {
        if (chunk.isOutsideBuildHeight(pos) || chunk.getBlockState(pos).hasBlockEntity()) return;
        chunk.setBlockState(pos, state, false);
        if (!(state.getBlock() instanceof EntityBlock factory) || chunk.getBlockState(pos) != state
                || chunk.getBlockEntity(pos) != null || chunk.getBlockEntityNbt(pos) != null) return;
        BlockEntity entity = factory.newBlockEntity(pos, state);
        if (entity == null) return;
        if (entity instanceof SupplyBoxBlockEntity box && category != null) box.category = category;
        chunk.setBlockEntity(entity);
    }

    void writeChunk(int x0, int z0, BiConsumer<BlockPos, BlockState> blockWriter,
                    BiConsumer<BlockPos, Supply> boxWriter) {
        if (!bounds.intersects(x0, z0, x0 + 15, z0 + 15)) return;
        blocks.forEach((pos, state) -> {
            if (inside(pos, x0, z0)) blockWriter.accept(pos, state);
        });
        boxes.forEach((pos, supply) -> {
            if (inside(pos, x0, z0)) boxWriter.accept(pos, supply);
        });
    }

    private static boolean inside(BlockPos pos, int x, int z) {
        return pos.getX() >= x && pos.getX() < x + 16 && pos.getZ() >= z && pos.getZ() < z + 16;
    }

    /** 复用旧模板，先在局部坐标中完整搭建。未写过的位置为空，地基在选址后统一补齐。 */
    static final class Layout extends SixtySecondsIslandGenerator.Placer {
        private final Map<BlockPos, BlockState> blocks = new HashMap<>();
        private final Map<BlockPos, Supply> boxes = new HashMap<>();
        private int minX, minZ, maxX, maxZ, maxY;

        Layout() { super(new LinkedHashMap<>()); }

        @Override public void set(BlockPos pos, BlockState state) {
            blocks.put(pos.immutable(), state);
            minX = Math.min(minX, pos.getX());
            minZ = Math.min(minZ, pos.getZ());
            maxX = Math.max(maxX, pos.getX());
            maxZ = Math.max(maxZ, pos.getZ());
            maxY = Math.max(maxY, pos.getY());
        }

        @Override public BlockState getBlockState(BlockPos pos) {
            return blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public ServerLevel level() { return null; }
        @Override public boolean contains(int x, int z) { return true; }

        int front() { return maxZ; }

        private boolean clear(BlockPos pos) {
            BlockState state = getBlockState(pos);
            return !boxes.containsKey(pos) && (state.isAir() || state.is(Blocks.WATER));
        }

        /** 货架靠通道一侧保留两格交互净空，箱子必须落在实心基座上。 */
        boolean stock(int x, int z, Supply supply) {
            BlockPos slot = new BlockPos(x, 0, z);
            BlockPos aisle = slot.offset(-Integer.signum(x), 0, 0);
            if (!clear(slot) || !clear(slot.above()) || !clear(aisle) || !clear(aisle.above())
                    || !getBlockState(slot.below()).isSolidRender(null, slot.below())) return false;
            boxes.put(slot, supply);
            return true;
        }

        Bounds bounds(int x, int z, Rotation rotation) {
            // 一格净空包含入口外沿，随非对称模板一起旋转。
            BlockPos a = new BlockPos(minX - 1, 0, minZ - 1).rotate(rotation);
            BlockPos b = new BlockPos(maxX + 1, 0, maxZ + 1).rotate(rotation);
            return new Bounds(x + Math.min(a.getX(), b.getX()), z + Math.min(a.getZ(), b.getZ()),
                    x + Math.max(a.getX(), b.getX()), z + Math.max(a.getZ(), b.getZ()));
        }

        /** 只测候选建筑占地。陆地以入口标高削高垫低；海底取最高点，台基逐列接到海床。 */
        RuinPlan fit(int template, long seed, Rotation rotation, int x, int z, IntBinaryOperator height,
                     boolean submerged, int seaY) {
            Bounds b = bounds(x, z, rotation);
            BlockPos door = new BlockPos(0, 0, maxZ + 1).rotate(rotation);
            int entryY = height.applyAsInt(x + door.getX(), z + door.getZ());
            if (entryY == UNSUITABLE) return null;
            int low = entryY, high = entryY;
            int[] tops = new int[(b.x1 - b.x0 + 1) * (b.z1 - b.z0 + 1)];
            int i = 0;
            for (int wx = b.x0; wx <= b.x1; wx++) {
                for (int wz = b.z0; wz <= b.z1; wz++) {
                    int y = height.applyAsInt(wx, wz);
                    if (y == UNSUITABLE) return null;
                    low = Math.min(low, y);
                    high = Math.max(high, y);
                    if (high - low > (submerged ? 6 : 3)) return null;
                    tops[i++] = y;
                }
            }
            int floor = submerged ? high : entryY;
            if (submerged && floor + 1 + maxY >= seaY - SixtySecondsIslandGenerator.DEPTH_BELOW_SEA) return null;
            BlockPos origin = new BlockPos(x, floor + 1, z);
            Map<BlockPos, BlockState> world = new HashMap<>();
            i = 0;
            for (int wx = b.x0; wx <= b.x1; wx++) {
                for (int wz = b.z0; wz <= b.z1; wz++) {
                    int top = tops[i++];
                    for (int y = top + 1; y <= floor; y++) {
                        world.put(new BlockPos(wx, y, wz), Blocks.COBBLESTONE.defaultBlockState());
                    }
                    for (int y = floor + 1; y <= top; y++) {
                        world.put(new BlockPos(wx, y, wz), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            blocks.forEach((pos, state) -> world.put(origin.offset(pos.rotate(rotation)), state.rotate(rotation)));
            Map<BlockPos, Supply> supplies = new HashMap<>();
            boxes.forEach((pos, supply) -> {
                BlockPos at = origin.offset(pos.rotate(rotation));
                world.remove(at);
                supplies.put(at, supply);
            });
            return new RuinPlan(template, seed, rotation, origin, origin.offset(door), b,
                    Map.copyOf(world), Map.copyOf(supplies));
        }
    }
}
