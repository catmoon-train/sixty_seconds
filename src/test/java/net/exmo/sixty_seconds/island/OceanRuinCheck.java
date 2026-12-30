package net.exmo.sixty_seconds.island;

import net.exmo.sixty_seconds.config.SixtySecondsConfig;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 独立 Java 21 回归入口；只在内存中生成，不需要服务器或玩家存档。 */
public final class OceanRuinCheck {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        int checked = 0, boxes = 0;
        for (Rotation rotation : Rotation.values()) {
            for (int type = 0; type < SixtySecondsRuins.TEMPLATE_COUNT; type++) {
                RuinPlan plan = SixtySecondsRuins.layout(type, 26, 3)
                        .fit(type, 26, rotation, 0, 0, (x, z) -> 80, false, 80);
                if (type == 10) require(plan.boxes().size() == 1, "outpost supplies");
                check(plan, false);
                checked++;
                boxes += plan.boxes().size();
            }
            for (int type = 0; type < OceanSeabedRuins.TEMPLATE_COUNT; type++) {
                var site = new OceanSeabedRuins.Placement(type, -4096, -4096, 73);
                RuinPlan plan = OceanSeabedRuins.fit(site, rotation, 80, (x, z) -> 12);
                require(!plan.boxes().isEmpty(), "empty seabed template " + type);
                require(plan.blocks().values().stream().noneMatch(BlockState::isAir), "air pocket");
                if (type == 6) require(plan.boxes().size() == 4, "warehouse supplies");
                check(plan, true);
                checked++;
                boxes += plan.boxes().size();
            }
        }
        System.out.println("Rotated layouts=" + checked + ", reachable boxes=" + boxes);
        checkWorldPlans();
    }

    private static void check(RuinPlan plan, boolean sea) {
        int x = plan.origin().getX(), z = plan.origin().getZ();
        for (boolean reverse : new boolean[]{false, true}) {
            Map<BlockPos, BlockState> blocks = new HashMap<>();
            Map<BlockPos, RuinPlan.Supply> boxes = new HashMap<>();
            for (int n = 0; n < 4; n++) {
                int q = reverse ? 3 - n : n;
                int cx = x - 16 + (q % 2) * 16, cz = z - 16 + (q / 2) * 16;
                BitSet mask = new BitSet(256);
                plan.bounds().reserve(mask, cx, cz);
                plan.writeChunk(cx, cz, (pos, state) -> {
                    require(inside(pos, cx, cz, mask), "unreserved or out-of-chunk block");
                    require(blocks.put(pos, state) == null, "duplicate block");
                }, (pos, supply) -> {
                    require(inside(pos, cx, cz, mask), "unreserved or out-of-chunk supply");
                    require(boxes.put(pos, supply) == null && !blocks.containsKey(pos), "duplicate supply");
                });
            }
            require(blocks.equals(plan.blocks()) && boxes.equals(plan.boxes()), "incomplete template " + plan.template());
        }
        // 从门外出发，仅走两格净空的水平通路，禁止穿墙或穿箱。
        Set<BlockPos> seen = new HashSet<>();
        var queue = new ArrayDeque<BlockPos>();
        queue.add(plan.entrance());
        while (!queue.isEmpty()) {
            BlockPos pos = queue.remove();
            if (!plan.bounds().intersects(pos.getX(), pos.getZ(), pos.getX(), pos.getZ())
                    || !clear(plan, pos, sea) || !clear(plan, pos.above(), sea) || !seen.add(pos)) continue;
            for (Direction d : Direction.Plane.HORIZONTAL) queue.add(pos.relative(d));
        }
        for (BlockPos pos : plan.boxes().keySet()) {
            require(plan.blocks().get(pos.below()).isSolidRender(null, pos.below()), "floating box");
            boolean reachable = false;
            for (Direction d : Direction.Plane.HORIZONTAL) reachable |= seen.contains(pos.relative(d));
            require(reachable, "blocked box: " + plan.template() + " at " + pos);
        }
    }

    private static boolean inside(BlockPos pos, int x, int z, BitSet mask) {
        int dx = pos.getX() - x, dz = pos.getZ() - z;
        return dx >= 0 && dx < 16 && dz >= 0 && dz < 16 && mask.get(dz * 16 + dx);
    }

    private static boolean clear(RuinPlan plan, BlockPos pos, boolean sea) {
        if (plan.boxes().containsKey(pos)) return false;
        BlockState state = plan.blocks().get(pos);
        return state == null || (sea ? state.is(Blocks.WATER) : state.isAir());
    }

    private static void checkWorldPlans() {
        var config = new SixtySecondsConfig();
        int land = 0, sea = 0;
        for (long seed : new long[]{1, 73, 1337, 2026}) {
            for (var island : SixtySecondsOceanWorldGen.planRegion(-1, 0, config, seed)) {
                List<RuinPlan> plans = OceanRuinPlanner.planIsland(island, config, seed);
                require(plans.equals(OceanRuinPlanner.planIsland(island, config, seed)), "unstable island");
                checkOverlap(plans);
                Set<Integer> used = new HashSet<>();
                for (var plan : plans) {
                    require(!island.isEvacuation && used.add(plan.template()), "evacuation or duplicate");
                    var b = plan.bounds();
                    require(!b.intersects(island.dockX - 12, island.dockZ - 12, island.dockX + 12, island.dockZ + 12), "dock");
                    for (int x = b.x0() & ~15; x <= b.x1(); x += 16) {
                        for (int z = b.z0() & ~15; z <= b.z1(); z += 16) {
                            var nearby = SixtySecondsOceanWorldGen.islandsForChunk(x, z, x + 15, z + 15, config, seed);
                            require(OceanRuinPlanner.land(x, z, nearby, config, seed).contains(plan), "missing island fragment");
                        }
                    }
                    land++;
                }
            }
            for (int x = -4256; x < -3936; x += 16) {
                for (int z = -160; z < 160; z += 16) {
                    List<RuinPlan> plans = OceanRuinPlanner.seabed(x, z, config, seed);
                    checkOverlap(plans);
                    for (var plan : plans) {
                        var b = plan.bounds();
                        if ((b.x0() & ~15) != x || (b.z0() & ~15) != z) continue;
                        for (int cx = x; cx <= b.x1(); cx += 16) for (int cz = z; cz <= b.z1(); cz += 16) {
                            require(OceanRuinPlanner.seabed(cx, cz, config, seed).contains(plan), "missing sea fragment");
                        }
                        sea++;
                    }
                }
            }
        }
        require(land > 0 && sea > 0, "no world plans");
        System.out.println("World plans: land=" + land + ", seabed=" + sea);
    }

    private static void checkOverlap(List<RuinPlan> plans) {
        for (int i = 0; i < plans.size(); i++) for (int j = 0; j < i; j++) {
            require(!plans.get(i).bounds().intersects(plans.get(j).bounds()), "overlap");
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
