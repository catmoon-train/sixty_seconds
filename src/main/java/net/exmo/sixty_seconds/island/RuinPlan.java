package net.exmo.sixty_seconds.island;

import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.content.block_entity.SupplyBoxBlockEntity;
import net.exmo.sixty_seconds.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.IntBinaryOperator;

/** 海洋维度单座废墟的最终写入清单。只在输出时裁剪，不读取已加载区块。 */
record RuinPlan(SiteKey siteKey, int template, long seed, Rotation rotation, BlockPos origin, BlockPos entrance,
                Bounds bounds, Map<BlockPos, BlockState> blocks, Map<BlockPos, Supply> boxes,
                List<BlockPos> encounterPoints) {
    static final int UNSUITABLE = Integer.MIN_VALUE;
    static final String SITE_TAG = "sixty_seconds:ruin_site";

    /** 在存档内按维度、区格和本地槽位区分。岛种子随岛保存，模板在岛内唯一，不能用旧算术 ID。 */
    record SiteKey(boolean seabed, int gridX, int gridZ, long islandSeed, int slot) {
        static SiteKey land(SixtySecondsIsland island, int template) {
            int size = SixtySecondsOceanWorldGen.REGION_BLOCKS;
            return new SiteKey(false, Math.floorDiv(island.centerX, size), Math.floorDiv(island.centerZ, size),
                    island.seed, template);
        }

        static SiteKey seabed(int x, int z) {
            int size = OceanSeabedRuins.SPACING;
            return new SiteKey(true, Math.floorDiv(x, size), Math.floorDiv(z, size), 0L, 0);
        }

        String storageKey() {
            return SixtySeconds.OCEAN_DIMENSION.location() + (seabed ? "/seabed/" : "/land/")
                    + gridX + "/" + gridZ + "/" + Long.toUnsignedString(islandSeed, 16) + "/" + slot;
        }
    }

    record Bounds(int x0, int z0, int x1, int z1) {
        boolean intersects(int left, int north, int right, int south) {
            return x0 <= right && z0 <= south && x1 >= left && z1 >= north;
        }

        boolean intersects(Bounds other) {
            return intersects(other.x0, other.z0, other.x1, other.z1);
        }

        void reserve(BitSet mask, int x, int z) {
            if (!intersects(x, z, x + 15, z + 15)) return;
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

    void writeTo(ChunkAccess chunk, OceanGeneration generation, net.minecraft.core.HolderLookup.Provider registries) {
        writeChunk(chunk.getPos().getMinBlockX(), chunk.getPos().getMinBlockZ(),
                (pos, state) -> place(chunk, pos, state, null, generation, registries),
                (pos, supply) -> place(chunk, pos, supply.block().defaultBlockState(), supply.category(), generation, registries));
    }

    /** ProtoChunk 会保存实体的完整 NBT 并交给 LevelChunk；由方块工厂区分普通箱和随机箱。 */
    private void place(ChunkAccess chunk, BlockPos pos, BlockState state, String category,
                       OceanGeneration generation, net.minecraft.core.HolderLookup.Provider registries) {
        if (chunk.isOutsideBuildHeight(pos) || chunk.getBlockState(pos).hasBlockEntity()) return;
        chunk.setBlockState(pos, state, false);
        if (!(state.getBlock() instanceof EntityBlock factory) || chunk.getBlockState(pos) != state
                || chunk.getBlockEntity(pos) != null || chunk.getBlockEntityNbt(pos) != null) return;
        BlockEntity entity = factory.newBlockEntity(pos, state);
        if (entity == null) return;
        if (entity instanceof SupplyBoxBlockEntity box && category != null) {
            box.category = category;
            box.getPersistentData().putString(SITE_TAG, siteKey.storageKey());
        }
        if (entity instanceof net.minecraft.world.level.block.entity.SignBlockEntity sign
                && template >= 20_000 && template < 20_000 + MegastructureKind.values().length) {
            MegastructureBlueprints.sign(sign,template,registries);
        }
        if (entity instanceof net.minecraft.world.level.block.entity.SignBlockEntity sign
                && (template == CoastalSites.POST || template == CoastalSites.STATION || ExpeditionTheme.template(template) != null)) {
            CoastalSites.chart(sign, CoastalSites.destination(this, generation), registries);
        }
        chunk.setBlockEntity(entity);
    }

    void writeChunk(int x0, int z0, BiConsumer<BlockPos, BlockState> blockWriter,
                    BiConsumer<BlockPos, Supply> boxWriter) {
        if (!bounds.intersects(x0, z0, x0 + 15, z0 + 15)) return;
        var localBlocks = blocks instanceof ChunkIndexedMap<BlockState> indexed ? indexed.chunk(x0,z0) : blocks;
        localBlocks.forEach((pos, state) -> {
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
        private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        private final Map<BlockPos, Supply> boxes = new LinkedHashMap<>();
        private boolean pier;
        private final Set<BlockPos> steps = new HashSet<>();
        private final List<BlockPos> guardPosts = new ArrayList<>();

        void step(BlockPos block, Direction facing) {
            set(block, Blocks.STONE_BRICK_STAIRS.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.StairBlock.FACING, facing));
            steps.add(block);
        }

        void guard(int x, int z) { guardPosts.add(new BlockPos(x, 0, z)); }
        private int minX, minZ, maxX, maxZ, minY, maxY;

        Layout() { super(new LinkedHashMap<>()); }

        @Override public void set(BlockPos pos, BlockState state) {
            blocks.put(pos.immutable(), state);
            minX = Math.min(minX, pos.getX());
            minZ = Math.min(minZ, pos.getZ());
            maxX = Math.max(maxX, pos.getX());
            maxZ = Math.max(maxZ, pos.getZ());
            minY = Math.min(minY, pos.getY());
            maxY = Math.max(maxY, pos.getY());
        }

        @Override public BlockState getBlockState(BlockPos pos) {
            return blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public ServerLevel level() { return null; }
        @Override public boolean contains(int x, int z) { return true; }

        void append(Layout module, int offsetZ) {
            module.blocks.forEach((pos, state) -> set(pos.offset(0, 0, offsetZ), state));
            module.boxes.forEach((pos, supply) -> boxes.put(pos.offset(0, 0, offsetZ), supply));
        }

        int front() { return maxZ; }

        void waterlog() {
            var property = net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;
            blocks.replaceAll((pos, state) -> state.hasProperty(property) ? state.setValue(property, true) : state);
        }

        /** 仅局部 +X 方向从第三格起可伸入浅水，岸端、箱位和门外不允许悬空。 */
        void allowPier() { pier = true; }

        private boolean footprintFoundation, harbour;
        void useFootprintFoundation() { footprintFoundation = true; }
        void allowHarbour() { pier = true; harbour = true; footprintFoundation = true; }

        private boolean clear(BlockPos pos) {
            BlockState state = getBlockState(pos);
            return !boxes.containsKey(pos) && (state.isAir() || state.is(Blocks.WATER));
        }

        /** 货架靠通道一侧保留两格交互净空，箱子必须落在实心基座上。 */
        boolean stock(int x, int z, Supply supply) {
            return stock(x, 0, z, supply);
        }

        boolean stock(int x, int y, int z, Supply supply) {
            BlockPos slot = new BlockPos(x, y, z);
            BlockPos aisle = slot.offset(-Integer.signum(x), 0, 0);
            if (!clear(slot) || !clear(slot.above()) || !clear(aisle) || !clear(aisle.above())
                    || !getBlockState(slot.below()).isSolidRender(null, slot.below())) return false;
            boxes.put(slot, supply);
            return true;
        }

        /** 仅在完整局部模板中寻路。没有显式地板的陆地列由 fit 找平；不把陷坑和水上栈桥当平地。 */
        private Set<BlockPos> reachable(BlockPos door, boolean submerged) {
            Set<BlockPos> seen = new HashSet<>();
            var queue = new ArrayDeque<BlockPos>();
            queue.add(door);
            while (!queue.isEmpty()) {
                BlockPos pos = queue.removeFirst();
                if (pos.getX() < minX - 1 || pos.getX() > maxX + 1 || pos.getZ() < minZ - 1
                        || pos.getZ() > maxZ + 1 || pos.getY()<minY-1 || pos.getY()>maxY+1
                        || (pier && pos.getX() >= 3) || seen.contains(pos)) continue;
                if (!passable(pos, submerged) || !passable(pos.above(), submerged)) continue;
                BlockPos below = pos.below();
                if (!submerged && !steps.contains(below) && (pos.getY() != 0 || blocks.containsKey(below))
                        && !getBlockState(below).isSolidRender(null, below)) continue;
                seen.add(pos);
                if(submerged) {queue.addLast(pos.above());queue.addLast(pos.below());}
                for (Direction dir : Direction.Plane.HORIZONTAL) {
                    BlockPos next = pos.relative(dir);
                    queue.addLast(next);
                    if (ascends(next, dir) && clear(pos.above(2))) queue.addLast(next.above());
                    if (ascends(below, dir.getOpposite()) && clear(next.above())) queue.addLast(next.below());
                }
            }
            return seen;
        }

        private boolean ascends(BlockPos pos, Direction direction) {
            return steps.contains(pos) && getBlockState(pos).is(Blocks.STONE_BRICK_STAIRS)
                    && getBlockState(pos).getValue(net.minecraft.world.level.block.StairBlock.FACING) == direction;
        }

        List<BlockPos> inaccessibleSupplies() {
            var access = reachable(new BlockPos(0,0,maxZ+1),false);
            return boxes.keySet().stream().filter(box -> !adjacent(access,box)).toList();
        }

        private boolean passable(BlockPos pos, boolean submerged) {
            BlockState state = blocks.get(pos);
            return !boxes.containsKey(pos) && (state == null || (submerged ? state.is(Blocks.WATER) : state.isAir()));
        }

        private static boolean adjacent(Set<BlockPos> positions, BlockPos pos) {
            for (Direction dir : Direction.Plane.HORIZONTAL) if (positions.contains(pos.relative(dir))) return true;
            return false;
        }

        /** 每侧至多一个可达候选，避开中轴、门口和箱子交互面。窄小废墟允许为空，不在这里刷怪。 */
        private List<BlockPos> encounters(Set<BlockPos> reachable, BlockPos origin, Rotation rotation, long encounterSeed) {
            List<BlockPos> points = new ArrayList<>(2);
            for (var post : guardPosts) {
                if (reachable.contains(post) && !adjacent(boxes.keySet(), post)) points.add(origin.offset(post.rotate(rotation)));
            }
            if (!guardPosts.isEmpty()) return List.copyOf(points);
            int first = (OceanGeneration.mix(encounterSeed ^ 0xEAC01L) & 1) == 0 ? -1 : 1;
            for (int side : new int[]{first, -first}) {
                int limit = side < 0 ? -minX : maxX;
                search: for (int x = limit - 1; x >= 2; x--) {
                    int span = maxZ - minZ - 2;
                    for (int i = 0; i < span; i++) {
                        int z = minZ + 1 + Math.floorMod(encounterSeed + i, span);
                        BlockPos pos = new BlockPos(side * x, 0, z);
                        if (!reachable.contains(pos) || adjacent(boxes.keySet(), pos)) continue;
                        points.add(origin.offset(pos.rotate(rotation)));
                        break search;
                    }
                }
            }
            return List.copyOf(points);
        }

        Bounds bounds(int x, int z, Rotation rotation) {
            // 一格净空包含入口外沿，随非对称模板一起旋转。
            BlockPos a = new BlockPos(minX - 1, 0, minZ - 1).rotate(rotation);
            BlockPos b = new BlockPos(maxX + 1, 0, maxZ + 1).rotate(rotation);
            return new Bounds(x + Math.min(a.getX(), b.getX()), z + Math.min(a.getZ(), b.getZ()),
                    x + Math.max(a.getX(), b.getX()), z + Math.max(a.getZ(), b.getZ()));
        }

        /** 只测候选建筑占地。陆地以入口标高削高垫低；海底取最高点，台基逐列接到海床。 */
        RuinPlan fit(SiteKey siteKey, int template, long seed, Rotation rotation, int x, int z,
                     IntBinaryOperator height, int seaY) {
            return fit(siteKey, template, seed, rotation, x, z, height, seaY, 3);
        }

        RuinPlan fit(SiteKey siteKey, int template, long seed, Rotation rotation, int x, int z,
                     IntBinaryOperator height, int seaY, int relief) {
            boolean submerged = siteKey.seabed();
            Bounds b = bounds(x, z, rotation);
            BlockPos localDoor = new BlockPos(0, 0, maxZ + 1);
            BlockPos door = localDoor.rotate(rotation);
            BlockPos extension = new BlockPos(1, 0, 0).rotate(rotation);
            int entryY = height.applyAsInt(x + door.getX(), z + door.getZ());
            if (entryY == UNSUITABLE || (!submerged && entryY < seaY)) return null;
            if (!submerged) {
                BlockPos outside = localDoor.south().rotate(rotation);
                int approach = height.applyAsInt(x + outside.getX(), z + outside.getZ());
                if (approach == UNSUITABLE || Math.abs(approach - entryY) > 1) return null;
            }
            Set<Long> footprint = new HashSet<>();
            if(footprintFoundation) blocks.forEach((pos,state) -> {
                if(!state.isAir() && !state.is(Blocks.WATER)) {
                    var at=pos.rotate(rotation);
                    footprint.add(net.minecraft.world.level.ChunkPos.asLong(x+at.getX(),z+at.getZ()));
                }
            });
            if(harbour) for(var box:boxes.keySet()) {
                var at=box.rotate(rotation);int top=height.applyAsInt(x+at.getX(),z+at.getZ());
                if(top<seaY) return null;
            }
            int low = entryY, high = entryY;
            int[] tops = new int[(b.x1 - b.x0 + 1) * (b.z1 - b.z0 + 1)];
            int i = 0;
            for (int wx = b.x0; wx <= b.x1; wx++) {
                for (int wz = b.z0; wz <= b.z1; wz++) {
                    int y = height.applyAsInt(wx, wz);
                    if (y == UNSUITABLE) return null;
                    if(harbour && !footprint.contains(net.minecraft.world.level.ChunkPos.asLong(wx,wz))) {tops[i++]=y;continue;}
                    if (!submerged && y < seaY) {
                        int along = (wx - x) * extension.getX() + (wz - z) * extension.getZ();
                        if (!pier || !harbour && along < 3 || entryY > seaY + (harbour ? 18 : 1) || y < seaY - (harbour ? 128 : 4)) return null;
                        tops[i++] = y;
                        continue;
                    }
                    low = Math.min(low, y);
                    high = Math.max(high, y);
                    if (high - low > (submerged ? 6 : relief)) return null;
                    if (!submerged && relief > 3 && Math.abs(y - entryY) > (footprintFoundation ? relief : 5)) return null;
                    tops[i++] = y;
                }
            }
            int floor = submerged ? high : entryY;
            if (submerged && floor + 1 + maxY >= seaY - SixtySecondsIslandGenerator.DEPTH_BELOW_SEA) return null;
            BlockPos origin = new BlockPos(x, floor + 1, z);
            Set<BlockPos> access = reachable(localDoor, submerged);
            if (!access.contains(localDoor)) return null;
            for (BlockPos box : boxes.keySet()) if (!adjacent(access, box)) return null;
            Map<BlockPos, BlockState> world = new LinkedHashMap<>();
            i = 0;
            for (int wx = b.x0; wx <= b.x1; wx++) {
                for (int wz = b.z0; wz <= b.z1; wz++) {
                    int top = tops[i++];
                    if(footprintFoundation && !footprint.contains(net.minecraft.world.level.ChunkPos.asLong(wx,wz))) continue;
                    if (!submerged && top < seaY) {
                        // 只延长已有桩柱，不把整片海面铺成实心平台。
                        int dx = wx - x, dz = wz - z;
                        BlockPos base = new BlockPos(dx * extension.getX() + dz * extension.getZ(), -1,
                                dz * extension.getX() - dx * extension.getZ());
                        BlockState pile = blocks.get(base);
                        if (pile != null && (pile.is(Blocks.OAK_LOG) || pile.is(Blocks.OAK_FENCE) || pile.is(Blocks.IRON_BLOCK))) {
                            for (int y = top + 1; y <= floor; y++) world.put(new BlockPos(wx, y, wz), pile);
                        } else if(harbour && pile!=null && pile.isSolidRender(null,base)
                                && Math.floorMod(base.getX(),4)==0 && Math.floorMod(base.getZ(),4)==0) {
                            for(int y=top+1;y<floor;y++) world.put(new BlockPos(wx,y,wz),Blocks.OAK_LOG.defaultBlockState());
                        }
                        continue;
                    }
                    for (int y = top + 1; y <= floor; y++) {
                        world.put(new BlockPos(wx, y, wz), Blocks.COBBLESTONE.defaultBlockState());
                    }
                    for (int y = floor + 1; y <= (footprintFoundation ? Math.max(top, floor+3) : top); y++) {
                        world.put(new BlockPos(wx, y, wz), (submerged?Blocks.WATER:Blocks.AIR).defaultBlockState());
                    }
                }
            }
            blocks.forEach((pos, state) -> world.put(origin.offset(pos.rotate(rotation)), state.rotate(rotation)));
            Map<BlockPos, Supply> supplies = new LinkedHashMap<>();
            boxes.forEach((pos, supply) -> {
                BlockPos at = origin.offset(pos.rotate(rotation));
                world.remove(at);
                supplies.put(at, supply);
            });
            return new RuinPlan(siteKey, template, seed, rotation, origin, origin.offset(door), b,
                    new ChunkIndexedMap<>(world), Collections.unmodifiableMap(supplies),
                    encounters(access, origin, rotation, OceanGeneration.mix(seed ^ 0xEAC01L)));
        }
    }
}
