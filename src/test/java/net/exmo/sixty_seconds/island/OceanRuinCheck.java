package net.exmo.sixty_seconds.island;

import com.google.gson.Gson;
import net.exmo.sixty_seconds.util.AtomicFileStore;
import net.minecraft.nbt.CompoundTag;
import net.exmo.sixty_seconds.entity.OceanFloorMonsterEntity;
import net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity.Variant;
import net.exmo.sixty_seconds.config.SixtySecondsConfig;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 独立 Java 21 回归入口，仅使用内存和临时文件，不访问服务器或玩家存档。 */
public final class OceanRuinCheck {
    public static void main(String[] args) throws IOException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        for(int template=0;template<340;template++) {
            require(!OceanRuinPlanner.informationTemplate(67,template,false),"seabed information selected land");
            require(!OceanRuinPlanner.informationTemplate(73,template,true),"lighthouse information selected seabed");
            require(!OceanRuinPlanner.informationTemplate(74,template,true),"survivor information selected seabed");
            if(OceanRuinPlanner.informationTemplate(74,template,false))
                require(ApocalypseSites.friendly(template),"survivor information selected hostile site");
        }
        require(OceanRuinPlanner.informationTemplate(73,330,false),"lighthouse target missing");
        require(OceanRuinPlanner.informationTemplate(38,304,false) && OceanRuinPlanner.informationTemplate(38,41,true),"utility targets missing");
        checkIslandMetadata();
        checkConstraints();
        checkCoastalSites();
        int checked = 0, boxes = 0;
        for (Rotation rotation : Rotation.values()) {
            for (int type = 0; type < SixtySecondsRuins.TEMPLATE_COUNT; type++) {
                RuinPlan plan = SixtySecondsRuins.layout(type, 26, 3)
                        .fit(new RuinPlan.SiteKey(false, 0, 0, 26, type), type, 26, rotation, 0, 0, (x, z) -> 80, 80);
                require(plan != null, "flat land rejected " + type);
                if (type == 10) require(plan.boxes().size() == 1 && !plan.encounterPoints().isEmpty(), "outpost");
                check(plan, false);
                checked++;
                boxes += plan.boxes().size();
            }
            for (int type = 0; type < OceanSeabedRuins.TEMPLATE_COUNT; type++) {
                var site = new OceanSeabedRuins.Placement(type, -4096, -4096, 73);
                RuinPlan plan = OceanSeabedRuins.fit(site, rotation, 80, (x, z) -> 12);
                require(plan != null && !plan.boxes().isEmpty(), "empty seabed template " + type);
                require(plan.blocks().values().stream().noneMatch(BlockState::isAir), "air pocket");
                if (type == 6) require(plan.boxes().size() == 4 && !plan.encounterPoints().isEmpty(), "warehouse");
                check(plan, true);
                checked++;
                boxes += plan.boxes().size();
            }
        }
        System.out.println("Rotated layouts=" + checked + ", reachable boxes=" + boxes);
        checkGuardRules();
        checkWorldPlans();
        checkDistricts();
    }

    private static void checkGuardRules() {
        var world = OceanGeneration.of(1, new SixtySecondsConfig(), true);
        var first = SixtySecondsOceanWorldGen.planRegion(0, 0, world).getFirst();
        var plans = OceanRuinPlanner.sites(first, world);
        require(plans.size() >= 2, "guard fixture");
        var main = plans.getFirst();
        var book = new CompoundTag();
        int pack = 8, used = 0;
        require(IslandEncounters.choose(plans, book, pack, used, false, s -> false) == null, "beach");
        var side = IslandEncounters.choose(plans, book, pack, used, false, s -> true);
        require(side != null && side != main, "side encounter");
        require(IslandEncounters.choose(plans, book, pack, used, false, s -> true) == side, "failed attempt");
        while (side != null) {
            require(side != main && !book.contains(side.siteKey().storageKey()), "duplicate guard");
            book.putInt(side.siteKey().storageKey(), 1);
            side = IslandEncounters.choose(plans, book, pack, ++used, false, s -> true);
        }
        require(pack - used >= pack / 2, "reserve");
        book = book.copy();
        for (int n = 0; used < pack; n++, used++) {
            require(IslandEncounters.choose(plans, book, pack, used, true, s -> true) == main, "main guard");
            book.putInt(main.siteKey().storageKey(), n + 1);
        }
        require(IslandEncounters.choose(plans, book, pack, used, true, s -> true) == null, "revisit");
        var island = new SixtySecondsIsland();
        for (var type : SixtySecondsIsland.Type.values()) {
            island.type = type;
            for (int level = 1; level <= 5; level++) {
                island.level = level;
                for (int t = 0; t <= CoastalSites.POST; t++) {
                    var guard = IslandEncounters.guard(island, t, 0);
                    require(guard == IslandEncounters.guard(island, t, 0), "unstable guard");
                    if (level < 3) require(guard == Variant.RUNNER || guard == Variant.SHAMBLER, "early guard");
                }
            }
        }
        island.level = 3;
        island.type = SixtySecondsIsland.Type.JUNGLE;
        require(IslandEncounters.guard(island, 10, 0) == Variant.STALKER, "jungle");
        island.type = SixtySecondsIsland.Type.QUARANTINE;
        require(IslandEncounters.guard(island, 10, 0) == Variant.HOWLER, "quarantine");
        for (var habitat : OceanSeabedTerrain.Type.values()) {
            var dive = new IslandEncounters.Dive(BlockPos.ZERO, habitat, "test", CoastalSites.STATION);
            require(dive.threat(true) == OceanFloorMonsterEntity.Variant.EEL, "station threat");
            var core = new IslandEncounters.Dive(BlockPos.ZERO, habitat, "test", 20);
            require(core.threat(false) == OceanFloorMonsterEntity.Variant.GUARDIAN, "core threat");
        }
        System.out.println("Guard reservation, partial retry, revisit, land and dive profiles passed");
    }

    private static void checkCoastalSites() {
        var previous = new OceanGeneration(1L, 80, 0.05F, 1);
        require(previous.modern() && !previous.landmarks() && !new OceanGeneration(1L, 80, 0.05F, 0).modern(), "version");
        var sign = new net.minecraft.world.level.block.entity.SignBlockEntity(BlockPos.ZERO, Blocks.OAK_SIGN.defaultBlockState());
        var registry = net.minecraft.core.RegistryAccess.fromRegistryOfRegistries(net.minecraft.core.registries.BuiltInRegistries.REGISTRY);
        CoastalSites.chart(sign, new CoastalSites.Destination("tidal", new BlockPos(-30320, 82, 860)), registry);
        var copy = new net.minecraft.world.level.block.entity.SignBlockEntity(BlockPos.ZERO, Blocks.OAK_SIGN.defaultBlockState());
        copy.loadCustomOnly(sign.saveCustomOnly(registry), registry);
        require(copy.isWaxed() && copy.getFrontText().getMessage(1, false).getString().equals("X -30320")
                && copy.getBackText().getMessage(2, false).getString().equals("Z 860"), "worldgen sign NBT");
        var variants = new HashSet<Integer>();
        int trials = 0;
        for (long seed = 0; seed < 12; seed++) {
            variants.add(CoastalSites.damage(seed));
            var world = OceanGeneration.of(seed, new SixtySecondsConfig(), true);
            for (Rotation rotation : Rotation.values()) {
                var post = CoastalSites.post(seed, 5).fit(new RuinPlan.SiteKey(false, -1, 0, seed, 40),
                        40, seed, rotation, -16, 0, (x, z) -> 81, 80);
                require(post != null && post.boxes().size() == 3, "unreachable command room " + seed);
                check(post, false);
                for (int x : new int[]{-9, 0}) for (int i = 0; i < 4; i++) {
                    var step = local(post, x, i, -3 - i);
                    require(post.blocks().get(step).is(Blocks.STONE_BRICK_STAIRS)
                            && clear(post, step.above(), false) && clear(post, step.above(2), false), "stairs");
                }
                var station = CoastalSites.station(new OceanSeabedRuins.Placement(20, 0, -16, seed), rotation, world, (x, z) -> 22);
                require(station != null && station.boxes().size() == 6, "station " + seed);
                check(station, true);
                require(station.blocks().values().stream().noneMatch(BlockState::isAir), "dry station");
                for (int x = -1; x <= 1; x++) for (int z = -14; z <= 20; z++) for (int y = 0; y < 3; y++) {
                    require(clear(station, local(station, x, y, z), true), "main passage");
                }
                int bend = -11 - CoastalSites.damage(seed);
                for (int y = 0; y < 3; y++) {
                    for (int z = -15; z <= 7; z++) require(clear(station, local(station, bend, y, z), true), "pipe");
                    for (int x = bend; x <= 0; x++) {
                        require(clear(station, local(station, x, y, 7), true), "pipe mouth");
                        require(clear(station, local(station, x, y, -15), true), "rear vault");
                    }
                    for (int x = 0; x <= 13; x++) require(clear(station, local(station, x, y, -9), true), "exit route");
                }
                for (int y = 0; y <= 80; y++) require(clear(station, local(station, 13, y, -9), true), "ascent");
                for (var site : List.of(post, station)) {
                    require(site.encounterPoints().size() >= 2, "guard anchors");
                    require(site.boxes().values().stream().filter(b -> b.locked() && b.advanced()).count() == 1, "vault");
                }
                trials++;
            }
        }
        require(variants.size() == 3, "damage variants");
        System.out.println("Coastal pairs=" + trials + ", damage=" + variants);
    }

    private static BlockPos local(RuinPlan plan, int x, int y, int z) {
        return plan.origin().offset(new BlockPos(x, y, z).rotate(plan.rotation()));
    }

    private static void checkConstraints() {
        var island = new SixtySecondsIsland();
        island.seed = 26;
        island.centerX = -1;
        var key = RuinPlan.SiteKey.land(island, 10);
        island.centerX = 4096;
        require(!key.storageKey().equals(RuinPlan.SiteKey.land(island, 10).storageKey()), "same legacy id");
        require(RuinPlan.SiteKey.seabed(-56, -1).equals(RuinPlan.SiteKey.seabed(-1, -56)), "negative cell");
        require(!RuinPlan.SiteKey.seabed(-57, -1).equals(RuinPlan.SiteKey.seabed(-56, -1)), "cell boundary");

        // 箱前有两格净空，但整间房与入口隔断：不能仅凭箱前的局部检查放行。
        var sealed = new RuinPlan.Layout();
        sealed.set(new BlockPos(2, -1, 0), Blocks.STONE.defaultBlockState());
        for (int x = 0; x <= 4; x++) for (int z = -2; z <= 2; z++) {
            if (x == 0 || x == 4 || Math.abs(z) == 2) sealed.set(new BlockPos(x, 0, z), Blocks.STONE.defaultBlockState());
        }
        require(sealed.stock(2, 0, new RuinPlan.Supply(false, false, false, "tool")), "fixture slot");
        require(sealed.fit(key, 10, 26, Rotation.NONE, 0, 0, (x, z) -> 80, 80) == null, "sealed room");

        var outpost = SixtySecondsRuins.layout(10, 26, 3);
        require(outpost.fit(key, 10, 26, Rotation.NONE, 0, 0, (x, z) -> z == 6 ? 83 : 80, 80) == null, "cliff at door");
        require(outpost.fit(key, 10, 26, Rotation.NONE, 0, 0, (x, z) -> x >= 3 ? 77 : 80, 80) == null, "wet outpost");
        // 栈桥原点在左块，右块只有浅水。桥板与桩柱要写入，桥下水体不应被台基填平。
        RuinPlan pier = SixtySecondsRuins.layout(4, 26, 1).fit(RuinPlan.SiteKey.land(island, 4), 4, 26,
                Rotation.NONE, 13, 8, (x, z) -> x < 16 ? 80 : 77, 80);
        require(pier != null, "pier rejected");
        Map<BlockPos, BlockState> waterChunk = new HashMap<>();
        pier.writeChunk(16, 0, waterChunk::put, (pos, supply) -> { throw new AssertionError("box over water"); });
        require(waterChunk.get(new BlockPos(25, 81, 8)) == Blocks.OAK_PLANKS.defaultBlockState(), "missing deck");
        require(waterChunk.get(new BlockPos(19, 78, 7)) == Blocks.OAK_LOG.defaultBlockState(), "missing pile");
        require(!waterChunk.containsKey(new BlockPos(19, 79, 8)), "water filled");
    }

    static Set<BlockPos> check(RuinPlan plan, boolean sea) {
        var b = plan.bounds();
        int width = (b.x1() >> 4) - (b.x0() >> 4) + 1;
        int chunks = width * ((b.z1() >> 4) - (b.z0() >> 4) + 1);
        for (boolean reverse : new boolean[]{false, true}) {
            Map<BlockPos, BlockState> blocks = new HashMap<>();
            Map<BlockPos, RuinPlan.Supply> boxes = new HashMap<>();
            for (int n = 0; n < chunks; n++) {
                int q = reverse ? chunks - 1 - n : n;
                int cx = (b.x0() & ~15) + (q % width) * 16, cz = (b.z0() & ~15) + (q / width) * 16;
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
            if (!sea && (pos.getY() != plan.origin().getY() || plan.blocks().containsKey(pos.below())
                    && plan.blocks().get(pos.below()).isAir()) && !supports(plan, pos.below())) {
                seen.remove(pos);
                continue;
            }
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos next = pos.relative(d);
                queue.add(next);
                if (!sea) {
                    if (stairs(plan, next) && plan.blocks().get(next).getValue(net.minecraft.world.level.block.StairBlock.FACING) == d && clear(plan, pos.above(2), false)) queue.add(next.above());
                    if (stairs(plan, pos.below()) && plan.blocks().get(pos.below()).getValue(net.minecraft.world.level.block.StairBlock.FACING) == d.getOpposite() && clear(plan, next.above(), false)) queue.add(next.below());
                }
            }
        }
        require(!seen.isEmpty(), "blocked entrance");
        for (var point : plan.encounterPoints()) {
            require(seen.contains(point) && !point.equals(plan.entrance()), "invalid encounter point");
            for (Direction d : Direction.Plane.HORIZONTAL) {
                require(!plan.boxes().containsKey(point.relative(d)), "encounter blocks supply");
            }
        }
        for (BlockPos pos : plan.boxes().keySet()) {
            require(plan.blocks().get(pos.below()).isSolidRender(null, pos.below()), "floating box");
            boolean reachable = false;
            for (Direction d : Direction.Plane.HORIZONTAL) reachable |= seen.contains(pos.relative(d));
            require(reachable, "blocked box: " + plan.template() + " at " + pos);
        }
        return seen;
    }

    private static boolean stairs(RuinPlan plan, BlockPos pos) {
        return plan.blocks().getOrDefault(pos, Blocks.AIR.defaultBlockState()).is(Blocks.STONE_BRICK_STAIRS);
    }

    private static boolean supports(RuinPlan plan, BlockPos pos) {
        return stairs(plan, pos) || plan.blocks().getOrDefault(pos, Blocks.AIR.defaultBlockState()).isSolidRender(null, pos);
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

    private static void checkDistricts() {
        int groups = 0, maxChunks = 0;
        for (int gx = -48; gx < 48; gx++) for (int gz = -4; gz < 4; gz++) {
            var site = OceanSeabedRuins.plan(gx, gz, 73);
            if (site == null || site.annex < 0) continue;
            for (var rotation : Rotation.values()) {
                var plan = OceanSeabedRuins.fit(site, rotation, 80, (x, z) -> 22);
                require(plan != null && plan.blocks().values().stream().noneMatch(BlockState::isAir), "district shell");
                check(plan, true);
                var b = plan.bounds();
                maxChunks = Math.max(maxChunks, ((b.x1() >> 4) - (b.x0() >> 4) + 1)
                        * ((b.z1() >> 4) - (b.z0() >> 4) + 1));
                groups++;
            }
        }
        require(maxChunks > 4, "no large district");
        System.out.println("Rotated districts and cores=" + groups + ", maximum chunks=" + maxChunks);
    }

    private static void checkWorldPlans() {
        var config = new SixtySecondsConfig();
        int land = 0, sea = 0;
        for (long seed : new long[]{1, 73, 1337, 2026}) {
            OceanGeneration world = SixtySecondsOceanWorldGen.newWorld(seed, config);
            Set<String> keys = new HashSet<>();
            for (var island : SixtySecondsOceanWorldGen.planRegion(-1, 0, world)) {
                List<RuinPlan> plans = OceanRuinPlanner.planIsland(island, world);
                require(plans.equals(OceanRuinPlanner.planIsland(island, world)), "unstable island");
                checkOverlap(plans);
                Set<Integer> used = new HashSet<>();
                for (var plan : plans) {
                    require(!island.isEvacuation && used.add(plan.template()), "evacuation or duplicate");
                    require(keys.add(plan.siteKey().storageKey()), "duplicate land key");
                    var b = plan.bounds();
                    require(!b.intersects(island.dockX - 12, island.dockZ - 12, island.dockX + 12, island.dockZ + 12), "dock");
                    for (int x = b.x0() & ~15; x <= b.x1(); x += 16) {
                        for (int z = b.z0() & ~15; z <= b.z1(); z += 16) {
                            var nearby = SixtySecondsOceanWorldGen.islandsForChunk(x, z, x + 15, z + 15, world);
                            require(OceanRuinPlanner.land(x, z, nearby, world).contains(plan), "missing island fragment");
                        }
                    }
                    land++;
                }
            }
            for (int x = -4256; x < -3936; x += 16) {
                for (int z = -160; z < 160; z += 16) {
                    List<RuinPlan> plans = OceanRuinPlanner.seabed(x, z, world);
                    checkOverlap(plans);
                    for (var plan : plans) {
                        var b = plan.bounds();
                        if ((b.x0() & ~15) != x || (b.z0() & ~15) != z) continue;
                        require(keys.add(plan.siteKey().storageKey()), "duplicate seabed key");
                        for (int cx = x; cx <= b.x1(); cx += 16) for (int cz = z; cz <= b.z1(); cz += 16) {
                            require(OceanRuinPlanner.seabed(cx, cz, world).contains(plan), "missing sea fragment");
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

    private static void checkIslandMetadata() throws IOException {
        Gson gson = new Gson();
        String legacy = "{\"enabled\":true,\"islands\":[]}";
        var v0 = SixtySecondsIslands.SaveData.parse(gson, new StringReader(legacy));
        require(v0.enabled && v0.islands.isEmpty() && v0.terrainVersion == 0
                && v0.dimension == null && v0.seed == null, "legacy v0 metadata defaults");
        String modern = "{\"enabled\":false,\"islands\":[],\"terrainVersion\":6,"
                + "\"oceanSeaY\":63,\"evacuationChance\":0.25,"
                + "\"dimension\":\"sixty_seconds:ocean\",\"seed\":2026}";
        var v6 = SixtySecondsIslands.SaveData.parse(gson, new StringReader(modern));
        require(!v6.enabled && v6.terrainVersion == 6 && v6.oceanSeaY == 63
                && v6.evacuationChance == 0.25F && v6.seed == 2026L
                && "sixty_seconds:ocean".equals(v6.dimension), "v6 metadata headers");
        var roundTrip = SixtySecondsIslands.SaveData.parse(gson, new StringReader(gson.toJson(v6)));
        require(gson.toJson(v6).equals(gson.toJson(roundTrip)), "metadata Gson round trip");

        String[] invalid = {
                "{}", "null", "[]", "true", "", "{",
                "{\"enabled\":true}", "{\"islands\":[]}",
                "{\"enabled\":null,\"islands\":[]}",
                "{\"enabled\":\"true\",\"islands\":[]}",
                "{\"enabled\":1,\"islands\":[]}",
                "{\"enabled\":true,\"islands\":null}",
                "{\"enabled\":true,\"islands\":{}}",
                "{\"enabled\":true,\"islands\":[null]}",
                "{\"enabled\":true,\"islands\":[1]}",
                "{\"enabled\":true,\"islands\":[],\"evacuationChance\":\"NaN\"}",
                "{\"enabled\":true,\"islands\":[],\"evacuationChance\":1e1000}",
                "{\"enabled\":true,\"islands\":[],\"evacuationChance\":-1e1000}"
        };
        Path directory = Files.createTempDirectory(Path.of("."), "island-metadata-check-");
        AtomicFileStore.Decoder<SixtySecondsIslands.SaveData> decoder = file -> {
            try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                return SixtySecondsIslands.SaveData.parse(gson, reader);
            }
        };
        for (int i = 0; i < invalid.length; i++) {
            try {
                SixtySecondsIslands.SaveData.parse(gson, new StringReader(invalid[i]));
                throw new AssertionError("accepted invalid metadata fixture " + i);
            } catch (IOException expected) {
                // Semantic and syntax errors must take the same backup recovery path.
            }
            Path primary = directory.resolve("invalid-" + i + ".json");
            Files.writeString(primary, invalid[i], StandardCharsets.UTF_8);
            Files.writeString(AtomicFileStore.backup(primary), legacy, StandardCharsets.UTF_8);
            var recovered = AtomicFileStore.read(primary, decoder);
            require(recovered.enabled && recovered.terrainVersion == 0, "backup recovery " + i);
            require(!Files.exists(primary) && Files.readString(AtomicFileStore.backup(primary)).equals(legacy),
                    "recovery preserves valid backup " + i);
            try (var files = Files.list(directory)) {
                String prefix = primary.getFileName() + ".corrupt-";
                var quarantined = files.filter(path -> path.getFileName().toString().startsWith(prefix)).toList();
                require(quarantined.size() == 1 && Files.readString(quarantined.getFirst()).equals(invalid[i]),
                        "recovery retains corrupt primary " + i);
            }
        }
        Path unreadable = directory.resolve("both-invalid.json");
        Files.writeString(unreadable, "{}", StandardCharsets.UTF_8);
        Files.writeString(AtomicFileStore.backup(unreadable), "{}", StandardCharsets.UTF_8);
        try {
            AtomicFileStore.read(unreadable, decoder);
            throw new AssertionError("accepted corrupt primary and backup");
        } catch (IOException expected) {
            require(Files.readString(unreadable).equals("{}")
                    && Files.readString(AtomicFileStore.backup(unreadable)).equals("{}"),
                    "failed recovery preserves both files");
        }
        System.out.println("Island metadata checked, 3 valid fixtures, " + invalid.length
                + " invalid fixtures and backup recoveries, unrecoverable files preserved");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
