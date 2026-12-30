package net.exmo.sixty_seconds.island;

import net.exmo.sixty_seconds.config.SixtySecondsConfig;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

/** 固定样本覆盖地貌、岸线、岛屿抽签兼容性及邻格取舍后的实际密度。只使用内存数据。 */
public final class OceanGenerationCheck {
    private static final long[] SEEDS = {1, 73, 1337, 2026};

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var config = new SixtySecondsConfig();
        checkSeeds(config);
        var v2 = new OceanGeneration(1, 80, config.evacuationIslandChance, 2);
        var oldPost = SixtySecondsOceanWorldGen.planRegion(-8, 0, v2).stream()
                .flatMap(i -> OceanRuinPlanner.sites(i, v2).stream())
                .filter(plan -> plan.template() == CoastalSites.POST && plan.entrance().equals(
                        new net.minecraft.core.BlockPos(-29629, 82, 968))).findFirst().orElseThrow();
        var oldHint = CoastalSites.destination(oldPost, v2);
        require(oldHint.label().equals("tidal") && oldHint.pos().getX() == -30320 && oldHint.pos().getZ() == 860, "v2 route");
        int[] targets = {0, 0, 0, 5, 30, 60};
        for (int stars = 0; stars <= 5; stars++) {
            int hit = 0;
            for (long seed = 0; seed < 100000; seed++) if (OceanGeneration.rollsLarge(seed, stars)) hit++;
            require(targets[stars] == 0 ? hit == 0 : Math.abs(hit - targets[stars] * 1000) < 600, "large rate " + stars);
            System.out.println("Star " + stars + " large roll = " + hit + "/100000");
        }
        int[] types = new int[OceanSeabedTerrain.Type.values().length];
        int[] levels = new int[6];
        int[] candidates = new int[4], retained = new int[4];
        int pairs = 0, same = 0, docks = 0, cells = 0, low = 80, high = 0;
        int complete = 0;
        for (long seed : SEEDS) {
            var world = OceanGeneration.of(seed, config, true);
            var legacy = OceanGeneration.of(seed, config, false);
            int[] previous = new int[512];
            for (int x = -2048; x < 2048; x += 8) {
                int last = -1;
                for (int z = -2048; z < 2048; z += 8) {
                    int index = (z + 2048) / 8;
                    int t = OceanSeabedTerrain.pick(seed, x, z).ordinal();
                    types[t]++;
                    if (x > -2048) { pairs++; if (previous[index] == t) same++; }
                    if (z > -2048) { pairs++; if (last == t) same++; }
                    previous[index] = last = t;
                    int y = OceanSeabedTerrain.topAt(seed, x, z, world.seaY());
                    low = Math.min(low, y);
                    high = Math.max(high, y);
                }
            }
            for (int rx = -8; rx < 8; rx++) for (int rz = -8; rz < 8; rz++) {
                var islands = SixtySecondsOceanWorldGen.planRegion(rx, rz, world);
                var old = SixtySecondsOceanWorldGen.planRegion(rx, rz, legacy);
                require(islands.size() == old.size(), "evacuation draw");
                var first = islands.getFirst();
                require(first.level == 1 && first.type == SixtySecondsIsland.Type.TROPICAL
                        && first.size == SixtySecondsIsland.Size.MEDIUM, "first island");
                for (int i = 0; i < islands.size(); i++) {
                    var a = islands.get(i);
                    var b = old.get(i);
                    require(a.seed == b.seed && a.centerX == b.centerX && a.centerZ == b.centerZ && a.id == b.id
                            && a.type == b.type && a.level == b.level && a.size == b.size && a.radius == b.radius
                            && a.isEvacuation == b.isEvacuation && a.shaped && !b.shaped, "draw changed");
                    levels[a.isEvacuation ? 0 : a.level]++;
                    if (a.dockY > a.seaY) {
                        var near = SixtySecondsOceanWorldGen.islandsForChunk(a.dockX, a.dockZ, a.dockX, a.dockZ, world);
                        var dock = SixtySecondsIslandGenerator.columnAt(near, a.dockX, a.dockZ);
                        require(dock != null && dock.island() == a && dock.surface() + 1 == a.dockY
                                && a.isOnIsland(a.dockPos()) && a.inCell(a.dockPos()), "dock ownership");
                        docks++;
                    }
                    if (checkSettlement(a, world) && a.dockY > a.seaY) complete++;
                }
            }
            for (int gx = -37; gx <= 36; gx++) for (int gz = -37; gz <= 36; gz++) {
                cells++;
                var site = OceanSeabedRuins.plan(gx, gz, seed);
                if (site == null) continue;
                int kind = site.kind.ordinal();
                candidates[kind]++;
                var plan = OceanRuinPlanner.candidate(gx, gz, world);
                if (plan == null || !OceanRuinPlanner.wins(gx, gz, plan.bounds(), world)) continue;
                retained[kind]++;
                require(plan.siteKey().gridX() == gx && plan.siteKey().gridZ() == gz, "cell key");
                require(plan.boxes().size() == switch (site.kind) {
                    case WRECK -> 2;
                    case DISTRICT -> 3;
                    case CORE -> 6;
                    default -> -1;
                }, "supply count " + site.type + "/" + site.annex);
                var b = plan.bounds();
                var nearby = SixtySecondsOceanWorldGen.islandsForChunk(b.x0(), b.z0(), b.x1(), b.z1(), world);
                if (!nearby.isEmpty()) for (int x = b.x0(); x <= b.x1(); x++) for (int z = b.z0(); z <= b.z1(); z++) {
                    require(SixtySecondsIslandGenerator.columnAt(nearby, x, z) == null, "buried building");
                }
            }
        }
        System.out.println("Habitats=" + Arrays.toString(types) + ", Y=" + low + ".." + high);
        Arrays.sort(types);
        int top = types[17] + types[18] + types[19];
        System.out.printf("Top three %.2f%%, adjacent agreement %.2f%%%n", top * 100.0 / 1048576, same * 100.0 / pairs);
        System.out.println("Evacuation and stars=" + Arrays.toString(levels) + ", shore docks=" + docks);
        candidates[0] = cells - Arrays.stream(candidates).sum();
        retained[0] = cells - Arrays.stream(retained).sum();
        System.out.println("Cells=" + cells + ", candidates=" + Arrays.toString(candidates) + ", retained=" + Arrays.toString(retained));
        require(types[0] > 0 && top < 0.55 * 1048576 && same > 0.8 * pairs, "patch distribution");
        require(low > OceanSeabedTerrain.BEDROCK_Y && low < 18 && high > 25, "depth");
        require(Arrays.equals(levels, new int[]{56, 4038, 2997, 400, 359, 365}), "island counts");
        int total = Arrays.stream(levels).sum();
        System.out.println("Shore dock and settlement size passed=" + complete + "/" + total);
        System.out.println("Posts=" + posts + ", two-way among first 20=" + links);
        System.out.println("Large eligible=" + Arrays.toString(eligible) + ", placed=" + Arrays.toString(built));
        for (int stars = 3; stars <= 5; stars++) require(built[stars] > 0 && built[stars] >= 0.90 * eligible[stars], "large fit " + stars);
        require(posts > 0 && links > 0, "no linked coastal sites");
        require(complete >= total * 0.90, "island coverage below 90%");
        require(retained[3] > 0 && retained[2] > retained[3] && retained[1] > retained[2], "density");
    }

    private static void checkSeeds(SixtySecondsConfig config) {
        var shapes = new HashSet<String>();
        var themes = new HashSet<Integer>();
        var paths = new HashSet<String>();
        for (long seed : SEEDS) {
            var world = OceanGeneration.of(seed, config, true);
            var first = SixtySecondsOceanWorldGen.planRegion(0, 0, world).getFirst();
            var plans = OceanRuinPlanner.planIsland(first, world);
            var hub = plans.getFirst();
            themes.add(hub.template());
            paths.add((first.dockX - hub.entrance().getX()) + "/" + (first.dockZ - hub.entrance().getZ()));
            StringBuilder mask = new StringBuilder();
            for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++) {
                float value = SixtySecondsIslandGenerator.landValue(first, first.centerX + first.radius * x / 10.0,
                        first.centerZ + first.radius * z / 10.0);
                mask.append(value > SixtySecondsIslandGenerator.LAND_THRESHOLD ? '1' : '0');
            }
            shapes.add(mask.toString());
            SixtySecondsOceanWorldGen.resetRegion(0, 0);
            var replay = SixtySecondsOceanWorldGen.planRegion(0, 0, world).getFirst();
            require(first.dockPos().equals(replay.dockPos()) && plans.equals(OceanRuinPlanner.planIsland(replay, world)),
                    "region replay");
        }
        require(shapes.size() > 1 && themes.size() > 1 && paths.size() > 1, "cosmetic changes only");
        System.out.println("First islands: outlines=" + shapes.size() + ", landmarks=" + themes + ", routes=" + paths.size());
    }

    private static final int[] eligible = new int[6], built = new int[6];
    private static int posts, links;

    private static boolean checkSettlement(SixtySecondsIsland island, OceanGeneration world) {
        List<RuinPlan> plans = OceanRuinPlanner.planIsland(island, world);
        int n = plans.size();
        for (var plan : plans) if (plan.template() == CoastalSites.POST) {
            require(world.largeSite(island) && island.level >= 3 && plan == plans.getFirst(), "large gate");
            var exit = plan.origin().offset(new net.minecraft.core.BlockPos(14, 0, -9).rotate(plan.rotation()));
            var near = SixtySecondsOceanWorldGen.islandsForChunk(exit.getX(), exit.getZ(), exit.getX(), exit.getZ(), world);
            var col = SixtySecondsIslandGenerator.columnAt(near, exit.getX(), exit.getZ());
            require(col != null && col.isLand() && col.island() == island
                    && Math.abs(col.surface() + 1 - exit.getY()) <= 1, "retreat landing");
            built[island.level]++;
            posts++;
            if (posts <= 20) {
                var hint = CoastalSites.destination(plan, world);
                if (hint.label().equals("tidal")) {
                    int gx = Math.floorDiv(hint.pos().getX(), OceanSeabedRuins.SPACING);
                    int gz = Math.floorDiv(hint.pos().getZ(), OceanSeabedRuins.SPACING);
                    var station = OceanRuinPlanner.candidate(gx, gz, world);
                    require(station != null && station.template() == CoastalSites.STATION
                            && OceanRuinPlanner.wins(gx, gz, station.bounds(), world), "false buoy");
                    var back = CoastalSites.destination(station, world);
                    if (back.pos().equals(plan.entrance())) {
                        if (links == 0) System.out.println("Two-way sample seed=" + world.seed() + " entrance=" + plan.entrance()
                                + " buoy=" + hint.pos().atY(world.seaY() + 2));
                        links++;
                    }
                }
            }
        }
        if (world.largeSite(island)) eligible[island.level]++;
        if (island.isEvacuation) {
            require(n == 0, "evacuation island has ruins");
            return true;
        }
        boolean sizeMatches = switch (island.size) {
            case SMALL -> n <= 1;
            case MEDIUM -> n >= 2 && n <= 3;
            case LARGE -> n >= 4 && n <= 6;
        };
        var used = new HashSet<Integer>();
        for (var plan : plans) require(used.add(plan.template()), "duplicate template");
        require(used.contains(39) == (island.type == SixtySecondsIsland.Type.SCULK), "exclusive temple");
        return sizeMatches;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
