package net.exmo.sixty_seconds.island;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.*;
import java.util.function.IntBinaryOperator;

import static net.minecraft.world.level.block.Blocks.*;

/** Seeded natural groups, separate from loot-bearing buildings. All writes belong to the current chunk. */
final class OceanLandscapes {
    private OceanLandscapes() {}
    private record LandKey(SixtySecondsIsland island, OceanGeneration world) {}
    private record SeaKey(int x, int z, OceanGeneration world) {}
    private static final Cache<LandKey, List<RuinPlan>> LAND = CacheBuilder.newBuilder().maximumWeight(600_000)
            .weigher((LandKey key, List<RuinPlan> plans) -> Math.max(1, plans.stream().mapToInt(p -> p.blocks().size()).sum())).build();
    private static final Cache<SeaKey, Optional<RuinPlan>> SEA = CacheBuilder.newBuilder().maximumWeight(150_000)
            .weigher((SeaKey key, Optional<RuinPlan> plan) -> plan.map(p -> Math.max(1, p.blocks().size())).orElse(1)).build();
    private static final int SEA_SPACING = 44;

    static long cacheSize() { return LAND.size() + SEA.size(); }

    static void ground(net.minecraft.world.level.chunk.BulkSectionAccess access, int cx, int cz,
                       SixtySecondsIslandGenerator.TerrainColumn[] columns, BitSet reserved) {
        for (int n = 0; n < columns.length; n++) {
            var col = columns[n];
            if (reserved.get(n) || col == null || !col.isLand() || col.island().isEvacuation) continue;
            var island = col.island();
            int x = cx + n % 16, z = cz + n / 16;
            long seed = OceanGeneration.mix(island.seed ^ x * 7187L ^ z * 9199L);
            if(island.terrainVersion>=10) surfaceDetails(access,col,x,z,seed);
            if (Math.floorMod(seed,island.terrainVersion>=10?9:32) != 0 || col.surface() <= island.seaY || island.type == null) continue;
            if (SixtySecondsIslandGenerator.fbm(island.seed ^ 0x6A55L, x / 21.0, z / 21.0, 2) < .48) continue;
            Block plant = switch (island.type) {
                case TROPICAL, JUNGLE, RECLAIMED_FARM, EVACUATION -> SHORT_GRASS;
                case MARSH, RUINS, MILITARY, FORSAKEN -> FERN;
                case SWAMP -> BROWN_MUSHROOM;
                default -> null;
            };
            if (plant == null) continue;
            var at = new BlockPos(x, col.surface(), z);
            var section = access.getSection(at);
            if (section == null) continue;
            var soil = section.getBlockState(x & 15, at.getY() & 15, z & 15);
            if (!soil.is(GRASS_BLOCK) && !soil.is(DIRT) && !soil.is(PODZOL) && !soil.is(MYCELIUM) && !soil.is(MOSS_BLOCK)) continue;
            SixtySecondsIslandGenerator.setPrimer(access, x, col.surface() + 1, z, plant.defaultBlockState());
        }
    }
    private static void surfaceDetails(net.minecraft.world.level.chunk.BulkSectionAccess access,
                                       SixtySecondsIslandGenerator.TerrainColumn col,int x,int z,long seed) {
        var island=col.island();if(col.surface()<=island.seaY || island.type==null) return;
        int roll=Math.floorMod(seed,100),y=col.surface();
        Block detail=switch(island.type) {
            case FROST -> roll<12?SNOW:roll<15?PACKED_ICE:null;
            case VOLCANIC,INFERNO -> roll<5?BASALT:roll<9?BLACKSTONE_WALL:roll<12?POLISHED_BASALT:null;
            case ASHEN,FORSAKEN -> roll<5?BASALT:roll<12?STRIPPED_DARK_OAK_LOG:null;
            case NUCLEAR,SUNKEN_CITY,RUINS,MILITARY,QUARANTINE -> roll<7?MOSSY_COBBLESTONE_SLAB:roll<10?IRON_BARS:roll<18?MOSS_CARPET:null;
            case CRYSTAL,DIAMOND -> roll<6?CALCITE:roll<9?AMETHYST_CLUSTER:null;
            case MESA,PLATEAU,BARREN -> roll<9?DEAD_BUSH:roll<12?RED_SANDSTONE_WALL:null;
            case JUNGLE,TROPICAL,RECLAIMED_FARM -> roll<14?SHORT_GRASS:roll<18?FERN:null;
            case SWAMP,MARSH -> roll<10?BROWN_MUSHROOM:roll<16?MOSS_CARPET:null;
            case CORAL -> roll<5?DEAD_BRAIN_CORAL_BLOCK:null;
            case ABYSS,SCULK,FLESH_MOUNTAIN -> roll<5?BONE_BLOCK:roll<10?SCULK_CATALYST:null;
            default -> roll<5?COBBLESTONE_SLAB:null;
        };
        if(detail==null) return;
        SixtySecondsIslandGenerator.setPrimer(access,x,y+1,z,detail.defaultBlockState());
        if((detail==BASALT || detail==PACKED_ICE || detail==CALCITE) && (seed&7)==0)
            SixtySecondsIslandGenerator.setPrimer(access,x,y+2,z,detail.defaultBlockState());
    }

    enum Form { PALM, TREE, ROOTS, DEAD_TREE, CRATER, ARCH, SPIRES, MESA, BONES, RUBBLE,
        PIPE, TANK, BUNKER, FISSURE, MUSHROOM, CRYSTALS, SALT, TERRACE, TURBINE,
        BOULDER, VENT, REEF, STUMPS, TUBES, SPONGES, RIBS, PILLARS, SCULK }
    record Recipe(Form form, Block base, Block detail, int radius, int height) {}

    static Recipe landRecipe(SixtySecondsIsland.Type type) {
        return switch (type) {
            case TROPICAL -> new Recipe(Form.PALM, JUNGLE_LOG, JUNGLE_LEAVES, 5, 9);
            case MARSH -> new Recipe(Form.ROOTS, MANGROVE_LOG, MANGROVE_ROOTS, 5, 6);
            case VOLCANIC -> new Recipe(Form.CRATER, BASALT, MAGMA_BLOCK, 6, 6);
            case CORAL -> new Recipe(Form.ARCH, DEAD_BRAIN_CORAL_BLOCK, CALCITE, 5, 6);
            case FROST -> new Recipe(Form.SPIRES, PACKED_ICE, BLUE_ICE, 5, 10);
            case PLATEAU -> new Recipe(Form.MESA, ANDESITE, TERRACOTTA, 5, 6);
            case JUNGLE -> new Recipe(Form.TREE, JUNGLE_LOG, JUNGLE_LEAVES, 6, 12);
            case BARREN -> new Recipe(Form.BONES, BONE_BLOCK, COARSE_DIRT, 5, 4);
            case RUINS -> new Recipe(Form.RUBBLE, CRACKED_STONE_BRICKS, MOSSY_COBBLESTONE, 5, 4);
            case QUARANTINE -> new Recipe(Form.PIPE, WHITE_TERRACOTTA, OXIDIZED_COPPER, 5, 4);
            case OIL -> new Recipe(Form.TANK, BLACK_TERRACOTTA, WEATHERED_COPPER, 5, 6);
            case MILITARY -> new Recipe(Form.BUNKER, GRAY_CONCRETE, MOSSY_COBBLESTONE, 5, 4);
            case ABYSS -> new Recipe(Form.FISSURE, DEEPSLATE, SCULK, 5, 5);
            case INFERNO -> new Recipe(Form.CRATER, BLACKSTONE, MAGMA_BLOCK, 5, 5);
            case FORSAKEN -> new Recipe(Form.DEAD_TREE, STRIPPED_DARK_OAK_LOG, COAL_BLOCK, 5, 7);
            case CRYSTAL -> new Recipe(Form.CRYSTALS, CALCITE, AMETHYST_BLOCK, 5, 10);
            case SWAMP -> new Recipe(Form.MUSHROOM, MUSHROOM_STEM, BROWN_MUSHROOM_BLOCK, 5, 7);
            case MESA -> new Recipe(Form.MESA, RED_SANDSTONE, ORANGE_TERRACOTTA, 5, 7);
            case ASHEN -> new Recipe(Form.STUMPS, BASALT, COAL_BLOCK, 5, 5);
            case SCULK -> new Recipe(Form.SCULK, DEEPSLATE, SCULK, 5, 7);
            case DIAMOND -> new Recipe(Form.CRYSTALS, DEEPSLATE, DIAMOND_ORE, 5, 8);
            case SALT_DOCK -> new Recipe(Form.SALT, CALCITE, WHITE_TERRACOTTA, 5, 3);
            case RECLAIMED_FARM -> new Recipe(Form.TERRACE, PACKED_MUD, MOSSY_COBBLESTONE, 5, 3);
            case WIND_FARM -> new Recipe(Form.TURBINE, WHITE_CONCRETE, OXIDIZED_COPPER, 6, 8);
            case QUARANTINE_SHIP -> new Recipe(Form.RIBS, OXIDIZED_COPPER, WHITE_TERRACOTTA, 5, 5);
            case EVACUATION -> new Recipe(Form.BOULDER, STONE, MOSS_BLOCK, 3, 3);
            case NUCLEAR -> new Recipe(Form.PIPE, GRAY_CONCRETE, WEATHERED_COPPER, 5, 5);
            case SUNKEN_CITY -> new Recipe(Form.RUBBLE, CRACKED_STONE_BRICKS, GRAVEL, 5, 4);
            case FLESH_MOUNTAIN -> new Recipe(Form.RIBS, BONE_BLOCK, NETHER_WART_BLOCK, 6, 8);
        };
    }

    static Recipe seaRecipe(OceanSeabedTerrain.Type type) {
        return switch (type) {
            case ABYSSAL_PLAIN -> new Recipe(Form.BOULDER, DEEPSLATE, TUFF, 5, 5);
            case KELP_FOREST -> new Recipe(Form.ROOTS, MOSSY_COBBLESTONE, DARK_PRISMARINE, 5, 6);
            case CORAL_FIELD -> new Recipe(Form.REEF, DEAD_BRAIN_CORAL_BLOCK, BRAIN_CORAL_BLOCK, 5, 7);
            case TRENCH -> new Recipe(Form.FISSURE, DEEPSLATE, TUFF, 6, 8);
            case RIDGE -> new Recipe(Form.ARCH, STONE, ANDESITE, 6, 9);
            case SINKHOLE -> new Recipe(Form.CRATER, DEEPSLATE, CLAY, 6, 5);
            case HYDRO_VENT -> new Recipe(Form.VENT, BASALT, MAGMA_BLOCK, 5, 9);
            case MUD_FLAT -> new Recipe(Form.BOULDER, CLAY, MUD, 5, 4);
            case ROCKY_OUTCROP -> new Recipe(Form.SPIRES, ANDESITE, MOSSY_COBBLESTONE, 5, 8);
            case ICEFLOOR -> new Recipe(Form.ARCH, BLUE_ICE, PACKED_ICE, 6, 8);
            case PRISMARINE_FIELD -> new Recipe(Form.PILLARS, PRISMARINE_BRICKS, DARK_PRISMARINE, 5, 8);
            case GRAVEL_BASIN -> new Recipe(Form.MESA, STONE, GRAVEL, 5, 4);
            case SUNKEN_FOREST -> new Recipe(Form.STUMPS, DARK_OAK_LOG, STRIPPED_SPRUCE_LOG, 5, 9);
            case CRYSTAL_BED -> new Recipe(Form.CRYSTALS, CALCITE, AMETHYST_BLOCK, 5, 9);
            case TUBE_WORM_FIELD -> new Recipe(Form.TUBES, CALCITE, RED_TERRACOTTA, 5, 5);
            case SPONGE_BED -> new Recipe(Form.SPONGES, PRISMARINE, WET_SPONGE, 5, 5);
            case WRECK_FIELD -> new Recipe(Form.RIBS, STRIPPED_SPRUCE_LOG, OXIDIZED_COPPER, 6, 6);
            case ANCIENT_PAVEMENT -> new Recipe(Form.PILLARS, CRACKED_STONE_BRICKS, MOSSY_STONE_BRICKS, 5, 6);
            case SCULK_ABYSS -> new Recipe(Form.SCULK, DEEPSLATE, SCULK, 5, 8);
            case LAVA_SEEP -> new Recipe(Form.FISSURE, BLACKSTONE, MAGMA_BLOCK, 5, 6);
        };
    }

    static List<RuinPlan> land(SixtySecondsIsland island, OceanGeneration world) {
        if (world.version() < 8 || island.type == null || island.isEvacuation || island.type == SixtySecondsIsland.Type.EVACUATION) return List.of();
        return LAND.asMap().computeIfAbsent(new LandKey(island, world), key -> {
            var ruins = OceanRuinPlanner.sites(island, world);
            var supplies=IslandSupplies.sites(island,world);
            var out = new ArrayList<RuinPlan>();
            Recipe recipe = landRecipe(island.type);
            // Natural groups scale with exposed area, while buildings have a much smaller fixed budget.
            int limit = world.version()>=10 ? Math.max(6,(int)(Math.PI*island.radius*island.radius/600))
                    : Math.clamp((int) (Math.PI * island.radius * island.radius / 2300), 2, 56);
            int blockBudget=0;
            var rng = new Random(OceanGeneration.mix(island.seed ^ 0x1AD5CA9EL));
            for (int n = 0; n < limit * 18 && out.size() < limit; n++) {
                double angle = rng.nextDouble() * Math.PI * 2;
                double distance = island.radius * Math.sqrt(.04 + rng.nextDouble() * .87);
                int x = island.centerX + (int) (Math.cos(angle) * distance);
                int z = island.centerZ + (int) (Math.sin(angle) * distance);
                var b = bounds(x, z, recipe.radius);
                if (b.intersects(island.dockX - 13, island.dockZ - 13, island.dockX + 13, island.dockZ + 13)
                        || b.intersects(-13, -13, 13, 13) || out.stream().anyMatch(p -> near(b, p.bounds(), 9))
                        || ruins.stream().anyMatch(p -> near(b, p.bounds(), 6))
                        || supplies.stream().anyMatch(p->near(b,p.bounds(),2)) || crossesRoute(b, island, ruins)) continue;
                var trace = ShoreHabitats.trace(island);
                if (b.intersects(trace.getX() - 3, trace.getZ() - 3, trace.getX() + 3, trace.getZ() + 3)) continue;
                if (island.hasShelterDoor() && b.intersects(island.shelterDoorX - 5, island.shelterDoorZ - 5,
                        island.shelterDoorX + 5, island.shelterDoorZ + 5)) continue;
                var nearby = SixtySecondsOceanWorldGen.islandsForChunk(b.x0(), b.z0(), b.x1(), b.z1(), world);
                IntBinaryOperator height = (u, v) -> {
                    var col = SixtySecondsIslandGenerator.columnAt(nearby, u, v);
                    return col != null && col.island() == island && col.isLand() ? col.surface() : RuinPlan.UNSUITABLE;
                };
                long seed = OceanGeneration.mix(island.seed ^ x * 713L ^ z * 917L);
                var plan = natural(recipe, false, x, z, seed, height, world, RuinPlan.SiteKey.land(island, 300 + out.size()));
                if (plan != null) {
                    out.add(plan);blockBudget+=plan.blocks().size();
                    if(world.version()>=10 && blockBudget>=250_000) break;
                }
            }
            return List.copyOf(out);
        });
    }

    private static boolean crossesRoute(RuinPlan.Bounds b, SixtySecondsIsland island, List<RuinPlan> ruins) {
        if (ruins.isEmpty()) return false;
        var start = ruins.getFirst().entrance();
        for (int n = 0; n < ruins.size(); n++) {
            var end = n == 0 ? island.dockPos() : ruins.get(n).entrance();
            // Test every footprint column, including the canopy, against the protected walking corridor.
            for (int x = b.x0(); x <= b.x1(); x++) for (int z = b.z0(); z <= b.z1(); z++) {
                double dx = end.getX() - start.getX(), dz = end.getZ() - start.getZ();
                double length = dx * dx + dz * dz;
                double t = length == 0 ? 0 : Math.clamp(((x - start.getX()) * dx + (z - start.getZ()) * dz) / length, 0, 1);
                if (Math.hypot(x - start.getX() - t * dx, z - start.getZ() - t * dz) < 4) return true;
            }
        }
        return false;
    }

    static List<RuinPlan> seabed(int cx, int cz, OceanGeneration world) {
        if (world.version() < 8) return List.of();
        var out = new ArrayList<RuinPlan>();
        for (int gx = Math.floorDiv(cx - 8, SEA_SPACING); gx <= Math.floorDiv(cx + 23, SEA_SPACING); gx++)
            for (int gz = Math.floorDiv(cz - 8, SEA_SPACING); gz <= Math.floorDiv(cz + 23, SEA_SPACING); gz++) {
                var plan = SEA.asMap().computeIfAbsent(new SeaKey(gx, gz, world), OceanLandscapes::seaCandidate).orElse(null);
                if (plan != null && plan.bounds().intersects(cx, cz, cx + 15, cz + 15)) out.add(plan);
            }
        return out;
    }

    private static Optional<RuinPlan> seaCandidate(SeaKey key) {
        var world = key.world;
        long seed = OceanGeneration.mix(world.seed() ^ key.x * 0x713FA9BL ^ key.z * 0x41BB13L ^ 0x5EA1ADL);
        if (Long.remainderUnsigned(seed, 100) < 45) return Optional.empty();
        int x = key.x * SEA_SPACING + 12 + (int) ((seed >>> 8) % 20);
        int z = key.z * SEA_SPACING + 12 + (int) ((seed >>> 16) % 20);
        Recipe recipe = (seed & 7) == 0 ? new Recipe(Form.BONES, BONE_BLOCK, TUFF, 5, 4)
                : (seed & 7) == 1 ? new Recipe(Form.BOULDER, ANDESITE, MOSSY_COBBLESTONE, 5, 5)
                : seaRecipe(OceanSeabedTerrain.pick(world, x, z));
        var b = bounds(x, z, recipe.radius);
        if (!OceanRuinPlanner.clearSite(b, world)) return Optional.empty();
        int spacing = OceanSeabedRuins.SPACING;
        for (int gx = Math.floorDiv(b.x0(), spacing) - 1; gx <= Math.floorDiv(b.x1(), spacing) + 1; gx++)
            for (int gz = Math.floorDiv(b.z0(), spacing) - 1; gz <= Math.floorDiv(b.z1(), spacing) + 1; gz++) {
                var ruin = OceanRuinPlanner.candidate(gx, gz, world);
                if (ruin != null && near(b, ruin.bounds(), 5) && OceanRuinPlanner.wins(gx, gz, ruin.bounds(), world)) return Optional.empty();
            }
        return Optional.ofNullable(natural(recipe, true, x, z, seed, (u, v) -> OceanSeabedTerrain.topAt(world, u, v),
                world, RuinPlan.SiteKey.seabed(x, z)));
    }

    private static RuinPlan.Bounds bounds(int x, int z, int r) { return new RuinPlan.Bounds(x - r, z - r, x + r, z + r); }
    private static boolean near(RuinPlan.Bounds a, RuinPlan.Bounds b, int gap) {
        return b.intersects(a.x0() - gap, a.z0() - gap, a.x1() + gap, a.z1() + gap);
    }

    /** Builds supported columns against the actual floor, never a rectangular artificial foundation. */
    static RuinPlan natural(Recipe recipe, boolean wet, int x, int z, long seed, IntBinaryOperator height,
                                    OceanGeneration world, RuinPlan.SiteKey site) {
        int radius = recipe.radius, h = recipe.height + (int) ((seed >>> 5) & 1);
        int center = height.applyAsInt(x, z), low = center, high = center;
        if (center == RuinPlan.UNSUITABLE) return null;
        int[][] ground = new int[radius * 2 + 1][radius * 2 + 1];
        for (int u = -radius; u <= radius; u++) for (int v = -radius; v <= radius; v++) {
            int y = height.applyAsInt(x + u, z + v);
            if (y == RuinPlan.UNSUITABLE || !wet && y < world.seaY()) return null;
            ground[u + radius][v + radius] = y;
            low = Math.min(low, y); high = Math.max(high, y);
        }
        if (high - low > (wet ? 9 : world.version()>=10?12:6) || wet && high + h >= world.seaY() - 5) return null;
        Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        double phase = (seed & 255) * Math.PI / 128;
        for (int u = -radius; u <= radius; u++) for (int v = -radius; v <= radius; v++) {
            double dist = Math.hypot(u, v);
            int floor = ground[u + radius][v + radius];
            long noise = OceanGeneration.mix(seed ^ u * 7187L ^ v * 9199L);
            int n = (int) (noise & 3);
            boolean rooted = recipe.form == Form.TREE && Math.abs(u) <= 1 && Math.abs(v) <= 1
                    || (recipe.form == Form.PALM || recipe.form == Form.DEAD_TREE || recipe.form == Form.MUSHROOM) && u == 0 && v == 0;
            if (rooted) for (int y = floor + 1; y <= center; y++)
                blocks.put(new BlockPos(x + u, y, z + v), recipe.base.defaultBlockState());
            for (int y = 1; y <= h + 1; y++) {
                Block block = null;
                switch (recipe.form) {
                    case PALM, TREE, DEAD_TREE -> {
                        int lean = recipe.form == Form.PALM ? y / 4 : 0;
                        if (Math.abs(u - lean) <= (recipe.form == Form.TREE ? 1 : 0)
                                && Math.abs(v) <= (recipe.form == Form.TREE ? 1 : 0) && y <= h) block = recipe.base;
                        if (recipe.form == Form.PALM && y % 4 == 0 && u == lean - 1 && v == 0 && y <= h) block = recipe.base;
                        if (y == h - 2 && Math.abs(u) < 4 && v == (u > 0 ? 1 : -1)) block = recipe.base;
                        if (recipe.form != Form.DEAD_TREE && y >= h - 2 && y <= h
                                && Math.abs(u - lean) + Math.abs(v) < radius - (y == h ? 1 : 0) && n != 0) block = recipe.detail;
                    }
                    case ROOTS -> {
                        if (dist < 1.5 && y <= h || y == 1 && (Math.abs(u) == Math.abs(v) || v == 0) && dist < radius) block = recipe.base;
                        if (y <= 3 && dist < radius - y && n == 1) block = recipe.detail;
                    }
                    case CRATER -> {
                        double ring = Math.max(0, 1 - Math.abs(dist - radius * .60) / (radius * .42));
                        if (y <= ring * h) block = recipe.base;
                        if (dist < radius * .3 && y == 1) block = recipe.detail;
                    }
                    case ARCH -> {
                        if (Math.abs(v) <= 1 && Math.abs(u) < radius && (y <= h && Math.abs(u) >= radius - 2
                                || y >= h - 1 && y <= h && Math.abs(u) < radius - 1)) block = y == h ? recipe.detail : recipe.base;
                    }
                    case SPIRES, CRYSTALS -> {
                        double peak = Math.max(0, 1 - Math.hypot(u + 2, v + 1) / 2.6) * h;
                        peak = Math.max(peak, Math.max(0, 1 - Math.hypot(u - 2, v - 1) / 2.3) * (h - 2));
                        if (y <= peak) block = y <= 2 ? recipe.base : recipe.detail;
                    }
                    case MESA, SALT, TERRACE, BOULDER -> {
                        double shape = Math.max(0, 1 - (dist * dist) / (radius * radius - 2.0));
                        int top = recipe.form == Form.TERRACE ? Math.max(0, (radius - Math.abs(u)) / 2)
                                : (int) (shape * h);
                        if (dist < radius - .5 && y <= top) block = y == top && n != 0 ? recipe.detail : recipe.base;
                    }
                    case BONES -> {
                        if (y == 1 && v == 0 && Math.abs(u) < radius || u % 2 == 0 && Math.abs(u) < radius
                                && Math.abs(v) == Math.max(1, 3 - y) && y < h) block = recipe.base;
                    }
                    case RUBBLE, BUNKER -> {
                        if (dist < radius && y <= 1 + n % 2 && n != 0) block = n == 1 ? recipe.detail : recipe.base;
                        if (recipe.form == Form.BUNKER && Math.abs(u) < 4 && v <= -2 && v >= -4 && y <= 3) block = recipe.base;
                    }
                    case PIPE -> {
                        if (Math.abs(v) <= 1 && Math.abs(u) < radius && y <= 2 && !(v == 0 && y == 2)) block = recipe.detail;
                        if (Math.abs(u) == 2 && Math.abs(v) <= 2 && y == 1) block = recipe.base;
                    }
                    case TANK -> {
                        if (dist > 2.1 && dist < 3.6 && y <= h - (u > 1 && v > 0 ? 3 : 0)) block = y % 3 == 0 ? recipe.detail : recipe.base;
                    }
                    case FISSURE -> {
                        double slit = Math.sin(u * .7 + phase) * 1.3;
                        if (Math.abs(v - slit) < 2 && Math.abs(u) < radius - 1 && y <= 1) block = recipe.detail;
                        if (Math.abs(v - slit) >= 2 && Math.abs(v - slit) < 3.8 && Math.abs(u) < radius - 1
                                && y <= 1 + n) block = recipe.base;
                    }
                    case MUSHROOM -> {
                        if (u == 0 && v == 0 && y < h) block = recipe.base;
                        if (y == h - 1 && dist < radius - 1 || y == h && dist < radius - 2) block = recipe.detail;
                    }
                    case STUMPS, VENT, TUBES, SPONGES, PILLARS, SCULK, REEF -> {
                        int spacing = recipe.form == Form.TUBES ? 2 : 3;
                        boolean stalk = Math.floorMod(u, spacing) == 0 && Math.floorMod(v, spacing) == 0;
                        int top = Math.max(2, h - n - (int) dist / 2);
                        if (dist < radius && stalk && y <= top) block = y == top ? recipe.detail : recipe.base;
                        if ((recipe.form == Form.REEF || recipe.form == Form.SPONGES) && dist < radius - 1 && y <= 2 + n % 2) block = n == 0 ? recipe.detail : recipe.base;
                    }
                    case RIBS -> {
                        if (Math.abs(v) < radius && v % 3 == 0 && Math.abs(u) <= 3 && Math.abs(u) >= Math.max(1, y - 1)
                                && y <= h - 1) block = y == 1 ? recipe.detail : recipe.base;
                        if (u == 0 && Math.abs(v) < radius && y == 1) block = recipe.base;
                    }
                    case TURBINE -> {
                        if (u == -2 && v == 0 && y <= h) block = recipe.base;
                        if (v == 0 && y == h - 1 && u >= -5 && u <= 1 || v == 0 && u == -2 && y >= h - 3) block = recipe.detail;
                        if (y == 1 && Math.abs(u) < 4 && v == 3) block = recipe.base;
                    }
                }
                if (block == null) continue;
                // Tree crowns are level; supporting trunks and rock groups conform to the floor below them.
                boolean crown = recipe.form == Form.PALM || recipe.form == Form.TREE || recipe.form == Form.DEAD_TREE || recipe.form == Form.MUSHROOM;
                int wy = crown ? center + y : floor + y;
                if (wy <= floor) continue;
                BlockState state = block.defaultBlockState();
                if (recipe.form == Form.BONES && y == 1 && v == 0 && state.hasProperty(BlockStateProperties.AXIS))
                    state = state.setValue(BlockStateProperties.AXIS, net.minecraft.core.Direction.Axis.X);
                if (recipe.form == Form.RIBS && u == 0 && y == 1 && state.hasProperty(BlockStateProperties.AXIS))
                    state = state.setValue(BlockStateProperties.AXIS, net.minecraft.core.Direction.Axis.Z);
                if (block instanceof LeavesBlock) state = state.setValue(LeavesBlock.PERSISTENT, true);
                if (wet && state.hasProperty(BlockStateProperties.WATERLOGGED)) state = state.setValue(BlockStateProperties.WATERLOGGED, true);
                blocks.put(new BlockPos(x + u, wy, z + v), state);
            }
        }
        // Natural groups carry neither supplies nor encounters.
        if (blocks.isEmpty()) return null;
        var origin = new BlockPos(x, center + 1, z);
        return new RuinPlan(site, 300 + recipe.form.ordinal(), seed, Rotation.NONE, origin, origin,
                bounds(x, z, radius), Collections.unmodifiableMap(blocks), Map.of(), List.of());
    }
}
