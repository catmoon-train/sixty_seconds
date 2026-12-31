package net.exmo.sixty_seconds.island;

import net.exmo.sixty_seconds.config.SixtySecondsConfig;
import net.exmo.sixty_seconds.island.SixtySecondsIsland.Type;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;

import java.util.Arrays;
import java.util.List;

/** 对照同种子 v3 和 v4，统计实际通过地形校验的聚落及哨站。 */
public final class IslandTypeCheck {
    private static final List<Type> EXPANDED = List.of(Type.MARSH, Type.CORAL, Type.SWAMP);

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var config = new SixtySecondsConfig();
        int[] levels = new int[6], eligible = new int[6], placed = new int[6];
        int[][] counts = new int[EXPANDED.size()][6];
        int[][] rolls = new int[EXPANDED.size()][6], posts = new int[EXPANDED.size()][6];
        int complete = 0, movedDocks = 0, linked = 0;
        for (long seed : new long[]{1, 73, 1337, 2026}) {
            var world = SixtySecondsOceanWorldGen.newWorld(seed, config);
            var v3 = new OceanGeneration(seed, world.seaY(), world.evacuationChance(), 3);
            require(world.version() == 4, "new world version");
            for (int rx = -8; rx < 8; rx++) for (int rz = -8; rz < 8; rz++) {
                var old = SixtySecondsOceanWorldGen.planRegion(rx, rz, v3);
                var region = SixtySecondsOceanWorldGen.planRegion(rx, rz, config, seed);
                require(region.equals(SixtySecondsOceanWorldGen.planRegion(rx, rz, world)), "preview version");
                require(region.size() == old.size() && region.getFirst().type == Type.TROPICAL, "region draw");
                for (int i = 0; i < region.size(); i++) {
                    var a = region.get(i);
                    var b = old.get(i);
                    int star = a.isEvacuation ? 0 : a.level;
                    int type = EXPANDED.indexOf(a.type);
                    require(a.seed == b.seed && a.id == b.id && a.level == b.level && a.size == b.size
                            && a.centerX == b.centerX && a.centerZ == b.centerZ && a.radius == b.radius
                            && a.isEvacuation == b.isEvacuation && a.evacNameIndex == b.evacNameIndex
                            && a.namePrefix == b.namePrefix && a.nameSuffix == b.nameSuffix, "region RNG drift");
                    require(star < 3 || !EXPANDED.contains(b.type), "v3 type changed");
                    require(a.type == b.type || (star == 3 || star == 4) && type >= 0, "unexpected type change");
                    require(world.largeSite(a) == v3.largeSite(b), "large roll changed");
                    if (!a.dockPos().equals(b.dockPos())) {
                        require(a.type != b.type, "unrelated dock moved");
                        movedDocks++;
                    }
                    checkDock(a, world);
                    levels[star]++;
                    var plans = OceanRuinPlanner.sites(a, world);
                    boolean post = !plans.isEmpty() && plans.getFirst().template() == CoastalSites.POST;
                    require(!post || world.largeSite(a), "post without roll");
                    if (world.largeSite(a)) eligible[star]++;
                    if (post) placed[star]++;
                    if (a.isEvacuation) require(plans.isEmpty() && a.type == Type.EVACUATION, "evacuation");
                    boolean fits = a.isEvacuation || switch (a.size) {
                        case SMALL -> plans.size() <= 1;
                        case MEDIUM -> plans.size() >= 2 && plans.size() <= 3;
                        case LARGE -> plans.size() >= 4 && plans.size() <= 6;
                    };
                    if (fits) complete++;
                    if (type < 0) continue;
                    counts[type][star]++;
                    if (world.largeSite(a)) rolls[type][star]++;
                    if (post) {
                        posts[type][star]++;
                        if (checkPost(a, plans, world)) linked++;
                    }
                    if (star < 3) continue;
                    require(fits, "missing settlement " + a.dockPos());
                    for (var plan : plans) {
                        require(!plan.bounds().intersects(a.dockX - 12, a.dockZ - 12, a.dockX + 12, a.dockZ + 12), "dock blocked");
                        OceanRuinCheck.check(plan, false);
                    }
                    if (counts[type][star] == 1) {
                        System.out.println(a.type + " star=" + star + " seed=" + seed + " dock=" + a.dockPos()
                                + " entrance=" + plans.getFirst().entrance());
                        checkReplay(world, rx, rz, i, a, plans);
                        region = SixtySecondsOceanWorldGen.planRegion(rx, rz, world);
                    }
                }
            }
        }
        System.out.println("Expanded posts pointing to a station=" + linked);
        int[][] expected = {{0, 601, 372, 35, 27, 0}, {0, 622, 392, 32, 26, 0}, {0, 572, 365, 35, 31, 0}};
        for (int i = 0; i < counts.length; i++) {
            System.out.println(EXPANDED.get(i) + " counts=" + Arrays.toString(counts[i])
                    + " rolls=" + Arrays.toString(rolls[i]) + " posts=" + Arrays.toString(posts[i]));
            require(Arrays.equals(counts[i], expected[i]), "v4 draw changed " + EXPANDED.get(i));
            require(Arrays.equals(posts[i], rolls[i]), "expanded post fit " + EXPANDED.get(i));
        }
        System.out.println("Levels=" + Arrays.toString(levels) + " complete=" + complete + " moved docks=" + movedDocks);
        System.out.println("Large rolls=" + Arrays.toString(eligible) + " posts=" + Arrays.toString(placed));
        require(Arrays.equals(levels, new int[]{56, 4038, 2997, 400, 359, 365}), "star counts");
        require(Arrays.equals(eligible, new int[]{0, 0, 0, 20, 122, 217}), "large rolls");
        require(complete >= Arrays.stream(levels).sum() * 0.9, "settlement coverage");
        for (int star = 3; star <= 5; star++) require(placed[star] >= eligible[star] * 0.9, "post fit");
    }

    private static void checkDock(SixtySecondsIsland island, OceanGeneration world) {
        int x = island.dockX, z = island.dockZ;
        var near = SixtySecondsOceanWorldGen.islandsForChunk(x, z, x, z, world);
        var col = SixtySecondsIslandGenerator.columnAt(near, x, z);
        require(col != null && col.island() == island && col.isLand() && col.surface() + 1 == island.dockY
                && island.isOnIsland(island.dockPos()) && island.inCell(island.dockPos()), "dock " + island.dockPos());
    }

    private static boolean checkPost(SixtySecondsIsland island, List<RuinPlan> plans, OceanGeneration world) {
        var post = plans.getFirst();
        var exit = post.origin().offset(new BlockPos(14, 0, -9).rotate(post.rotation()));
        int x = exit.getX(), z = exit.getZ();
        var near = SixtySecondsOceanWorldGen.islandsForChunk(x, z, x, z, world);
        var col = SixtySecondsIslandGenerator.columnAt(near, x, z);
        require(col != null && col.isLand() && col.island() == island
                && Math.abs(col.surface() + 1 - exit.getY()) <= 1, "retreat " + exit);
        var hint = CoastalSites.destination(post, world);
        if (!hint.label().equals("tidal")) {
            require(hint.pos().equals(island.dockPos()) || hint.pos().equals(plans.getLast().entrance()), "false fallback");
            return false;
        }
        int gx = Math.floorDiv(hint.pos().getX(), OceanSeabedRuins.SPACING);
        int gz = Math.floorDiv(hint.pos().getZ(), OceanSeabedRuins.SPACING);
        var station = OceanRuinPlanner.candidate(gx, gz, world);
        require(station != null && station.template() == CoastalSites.STATION
                && OceanRuinPlanner.wins(gx, gz, station.bounds(), world), "missing station " + hint.pos());
        return true;
    }

    private static void checkReplay(OceanGeneration world, int rx, int rz, int i, SixtySecondsIsland original,
                                    List<RuinPlan> plans) {
        SixtySecondsOceanWorldGen.resetRegion(rx, rz);
        var replay = SixtySecondsOceanWorldGen.planRegion(rx, rz, world).get(i);
        require(replay.type == original.type && replay.dockPos().equals(original.dockPos())
                && plans.equals(OceanRuinPlanner.sites(replay, world)), "region replay");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
