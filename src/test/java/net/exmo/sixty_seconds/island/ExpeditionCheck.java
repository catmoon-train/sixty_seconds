package net.exmo.sixty_seconds.island;

import net.exmo.sixty_seconds.config.SixtySecondsConfig;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** 仅使用规划数据，按主题验证实际地形和旋转后各入口，不启动游戏。 */
public final class ExpeditionCheck {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        checkHabitats();
        checkCatalog();
        for (var theme : ExpeditionTheme.values()) {
            long start = System.nanoTime();
            int trials = 0;
            for (boolean wet : new boolean[]{false, true}) for (boolean alt : new boolean[]{false, true}) {
                Set<Integer> variants = new HashSet<>();
                for (long seed = 0; variants.size() < 6 && seed < 100; seed++) {
                    int room = (int) (OceanGeneration.mix(seed ^ 0x524F4F4DL) & 1);
                    if (!variants.add(CoastalSites.damage(seed) * 2 + room)) continue;
                    var legacy = ExpeditionLayout.build(theme, wet, seed, alt, 6);
                    for (int version : new int[]{6, 7}) for (var rotation : Rotation.values()) {
                        var layout = version == 6 ? legacy : ExpeditionLayout.build(theme, wet, seed, alt, version);
                        int id = wet ? theme.sea : theme.land;
                        var plan = layout.fit(new RuinPlan.SiteKey(wet, -1, 0, seed, id), id, seed, rotation,
                                -4096, 16, (x, z) -> wet ? 21 : 81, 80);
                        require(plan != null, "fit " + theme + "/" + wet + "/" + alt + "/" + seed);
                        if (version == 7) {
                            var old = legacy.fit(new RuinPlan.SiteKey(wet, -1, 0, seed, id), id, seed, rotation,
                                    -4096, 16, (x, z) -> wet ? 21 : 81, 80);
                            require(!plan.blocks().equals(old.blocks()), "missing v7 equipment " + theme);
                            require(plan.boxes().equals(old.boxes()), "v7 changed loot slots " + theme);
                        }
                        verify(plan, theme, wet);
                        trials++;
                    }
                }
                require(variants.size() == 6, "damage or room missing");
            }
            System.out.println(theme + " variants=" + trials + " check ms=" + (System.nanoTime() - start) / 1000000);
        }
        worlds(5);
        worlds(6);
        worlds(7);
    }

    private static void verify(RuinPlan p, ExpeditionTheme theme, boolean wet) {
        var path = OceanRuinCheck.check(p, wet);
        int w = wet ? theme.seaX : theme.landX, d = wet ? theme.seaZ : theme.landZ;
        var bounds = p.bounds();
        require((bounds.x1() - bounds.x0() + 1) * (bounds.z1() - bounds.z0() + 1) == (w * 2 + 3) * (d * 2 + 3), "bounds " + theme);
        require(p.boxes().size() == (wet ? 5 : 3) && p.boxes().values().stream().filter(RuinPlan.Supply::locked).count() == 1, "cargo");
        require(p.encounterPoints().size() == 3, "anchors " + theme);
        for (int z = -11; z <= d - 7; z++) for (int x = -1; x <= 1; x++) {
            var at = ExpeditionTheme.local(p, x, 0, z);
            require(path.contains(at), "main aisle " + theme + " " + at);
            if (wet) require(p.blocks().get(at.above(2)).is(Blocks.WATER), "dive clearance");
        }
        require(path.contains(ExpeditionTheme.local(p, w, 0, -10)), "side exit");
        if (wet) {
            require(p.blocks().values().stream().noneMatch(BlockState::isAir), "air pocket");
            for (int x : theme == ExpeditionTheme.WIND ? new int[]{-9, 9} : new int[]{9}) {
                require(path.contains(ExpeditionTheme.local(p, x, 0, -10)), "shaft access");
                for (int y = 0; y <= 15; y++) require(p.blocks().get(ExpeditionTheme.local(p, x, y, -10)).is(Blocks.WATER), "shaft");
            }
        } else {
            require(path.contains(ExpeditionTheme.local(p, -9, 4, 1)), "catwalk");
            if (theme == ExpeditionTheme.SHELTER) for (int x : new int[]{-4, 4}) {
                for (int i = 0; i <= 5; i++) require(path.contains(ExpeditionTheme.local(p, x, -i, -12 - i)), "bunker stairs");
            }
        }
    }

    private static void checkHabitats() {
        var traces = new HashSet<net.minecraft.world.level.block.Block>();
        for (var species : net.exmo.sixty_seconds.entity.ShoreSpecies.values()) {
            var profile = net.exmo.sixty_seconds.entity.ShoreEcology.profile(species);
            require(profile.alarmRange() >= 3 && profile.alarmRange() <= 8
                    && profile.wanderRange() <= 7 && profile.height() <= 5, "bounded species behavior");
            require(!profile.alarm(10000, false, true, true, 0), "distant footsteps");
            require(!profile.alarm(1, true, true, true, 0), "quiet approach");
            if (profile.soundSensitive()) require(!profile.alarm(1, false, false, false, 0), "standing quietly");
            if (profile.lightSensitive()) require(profile.alarm(10000, true, false, false, 15), "bright light");
            require(traces.add(species.trace(7)) && species.trace(6) == species.trace(), "trace uniqueness and legacy preservation");
        }
        require(traces.size() == 25, "v7 species traces");
        var found = new HashSet<net.exmo.sixty_seconds.entity.ShoreSpecies>();
        for (var type : SixtySecondsIsland.Type.values()) {
            var species = net.exmo.sixty_seconds.entity.ShoreSpecies.of(type);
            if (type == SixtySecondsIsland.Type.EVACUATION || type.ordinal()>=SixtySecondsIsland.Type.NUCLEAR.ordinal())
                require(species == null, "polluted or evacuation island wildlife");
            else require(species != null && found.add(species) && species.trace() != null, "wildlife " + type);
        }
        var book = new net.minecraft.nbt.CompoundTag();
        for (int day : new int[]{1, 4, 6}) {
            for (String key : new String[]{"wild/1/nest", "wild/1/0", "wild/2/0", "wild/egg/1"}) {
                require(ShoreHabitats.take(book, key, day), "new day");
                require(!ShoreHabitats.take(book, key, day), "second player");
                book = book.copy();
                require(!ShoreHabitats.take(book, key, day), "rejoin");
            }
        }
        System.out.println("Species=" + found.size() + ", shared daily claims passed");
    }

    private static void checkCatalog() {
        for (Rotation r : Rotation.values()) {
            for (int id = 0; id < SixtySecondsRuins.TEMPLATE_COUNT; id++) {
                var layout = SixtySecondsRuins.layout(id, 73, 3, true, 6);
                var plan = layout.fit(new RuinPlan.SiteKey(false,0,0,73,id),id,73,r,16,-4096,(x,z)->81,80);
                require(plan != null, "v6 land " + id);
                var path = OceanRuinCheck.check(plan, false);
                if (id == 6 || id == 19 || id == 27 || id == 28) {
                    int depth = id == 19 ? 5 : id == 27 ? 3 : id == 6 ? 1 : 0;
                    require(path.contains(ExpeditionTheme.local(plan, 0, -depth, id == 6 ? 3 : -depth)), "surface access " + id);
                }
            }
            for (var type : OceanSeabedTerrain.Type.values()) {
                var theme = ExpeditionTheme.seabed(type);
                var small = ExpeditionLayout.remnant(theme, 1, true).fit(RuinPlan.SiteKey.seabed(16,-16),
                        140 + type.ordinal(),1,r,16,-16,(x,z)->22,80);
                require(small != null, "remnant " + type);
                OceanRuinCheck.check(small, true);
            }
        }
        var world = new OceanGeneration(73,80,0,6);
        var sites = new java.util.HashMap<RuinPlan.SiteKey,RuinPlan>();
        int cores = 0;
        for (int gx = -14; gx < 14; gx++) for (int gz = -14; gz < 14; gz++) {
            var plan = OceanRuinPlanner.candidate(gx,gz,world);
            if (plan == null || !OceanRuinPlanner.wins(gx,gz,plan.bounds(),world)) continue;
            for (var other : sites.values()) require(!plan.bounds().intersects(other.bounds()), "sea collision");
            sites.put(plan.siteKey(),plan);
            if (ExpeditionTheme.template(plan.template()) != null) {
                var dest = CoastalSites.destination(plan,world);
                require(!dest.label().equals("guard"), "unpaired route");
                var p = plan.origin();
                var knowledge=new OceanSiteKnowledge();
                var plans=OceanRuinPlanner.seabed(p.getX() & ~15,p.getZ() & ~15,world);
                knowledge.recordChunk(net.minecraft.world.level.ChunkPos.asLong(p.getX()>>4,p.getZ()>>4),
                        plans.stream().map(found->OceanSiteKnowledge.describe(found,world)).toList());
                require(knowledge.nearest(plan.entrance()).equals(plan.entrance()), "locator");
                require(new OceanSiteKnowledge().nearest(p)==null, "world isolation");
                cores++;
            }
        }
        require(cores > 0, "core samples");
        for (int gx = 13; gx >= -14; gx--) for (int gz = 13; gz >= -14; gz--) {
            var plan = OceanRuinPlanner.candidate(gx,gz,world);
            if (plan != null && OceanRuinPlanner.wins(gx,gz,plan.bounds(),world))
                require(plan.equals(sites.remove(plan.siteKey())), "cache eviction changed plan");
        }
        require(sites.isEmpty(), "replay missing site");
        System.out.println("v6 underground, 20 habitats, 784 cells forward/reverse, locator cores=" + cores);
    }

    private static void worlds(int version) {
        var config = new SixtySecondsConfig();
        int[] rolls = new int[7], built = new int[7], paired = new int[7];
        int total = 0, complete = 0, big = 0, won = 0;
        var types = new HashSet<SixtySecondsIsland.Type>();
        for (long seed : new long[]{1, 73, 1337, 2026}) {
            long start = System.nanoTime();
            var world = new OceanGeneration(seed, 80, config.evacuationIslandChance, version);
            var old = new OceanGeneration(seed, world.seaY(), world.evacuationChance(), 4);
            for (int rx = -8; rx < 8; rx++) for (int rz = -8; rz < 8; rz++) {
                var v4 = SixtySecondsOceanWorldGen.planRegion(rx, rz, old);
                var islands = SixtySecondsOceanWorldGen.planRegion(rx, rz, world);
                require(islands.size() == v4.size() && islands.getFirst().type == SixtySecondsIsland.Type.TROPICAL, "region");
                for (int i = 0; i < islands.size(); i++) {
                    var a = islands.get(i);
                    var b = v4.get(i);
                    total++;
                    types.add(a.type);
                    require(a.seed == b.seed && a.centerX == b.centerX && a.centerZ == b.centerZ && a.radius == b.radius
                            && a.size == b.size && a.level == b.level && a.isEvacuation == b.isEvacuation
                            && world.largeSite(a) == old.largeSite(b), "regional sequence");
                    require(a.type == b.type || a.type.ordinal() >= 22 && a.level >= 2 && a.level <= 4, "unexpected draw");
                    var sites = OceanRuinPlanner.sites(a, world);
                    if (a.isEvacuation) require(sites.isEmpty(), "evacuation island");
                    if (a.type == SixtySecondsIsland.Type.SCULK)
                        require(sites.stream().filter(s -> s.template() == 39).count() == 1, "temple");
                    boolean size = a.isEvacuation || switch (a.size) {
                        case SMALL -> sites.size() <= 1;
                        case MEDIUM -> sites.size() >= 2 && sites.size() <= 3;
                        case LARGE -> sites.size() >= 4 && sites.size() <= 6;
                    };
                    var nearby = SixtySecondsOceanWorldGen.islandsForChunk(a.dockX, a.dockZ, a.dockX, a.dockZ, world);
                    var dock = SixtySecondsIslandGenerator.columnAt(nearby, a.dockX, a.dockZ);
                    require(dock != null && dock.island() == a && dock.isLand() && dock.surface() + 1 == a.dockY
                            && a.isOnIsland(a.dockPos()) && a.inCell(a.dockPos()), "dock " + a.dockPos());
                    if (size) complete++;
                    var theme = ExpeditionTheme.land(a, world);
                    for (var site : sites) {
                        require(!site.bounds().intersects(a.dockX - 12, a.dockZ - 12, a.dockX + 12, a.dockZ + 12), "dock overlap");
                        for (var other : sites) if (other != site) require(!site.bounds().intersects(other.bounds()), "land overlap");
                    }
                    long large = sites.stream().filter(s -> s.template() == CoastalSites.POST || ExpeditionTheme.template(s.template()) != null).count();
                    require(large <= 1 && (large == 0 || world.largeSite(a)), "extra draw");
                    if (!world.largeSite(a)) continue;
                    won++;
                    big += (int) large;
                    if (theme == null) continue;
                    if (large > 0 && sites.getFirst().template() == CoastalSites.POST) continue;
                    if (theme.land >= 56) {
                        if (large > 0) verify(sites.getFirst(), theme, false);
                        continue;
                    }
                    int index = theme.ordinal();
                    rolls[index]++;
                    if (large == 0) continue;
                    var land = sites.getFirst();
                    require(land.template() == theme.land, "wrong theme");
                    built[index]++;
                    require(IslandEncounters.guard(a, land.template(), 0) == theme.guard, "land guard");
                    var outside = ExpeditionTheme.local(land, theme.landX + 2, 0, -10);
                    int ex = outside.getX(), ez = outside.getZ();
                    var vicinity = SixtySecondsOceanWorldGen.islandsForChunk(ex & ~15, ez & ~15, ex | 15, ez | 15, world);
                    var floors = SixtySecondsIslandGenerator.joinFloors(vicinity, ex & ~15, ez & ~15);
                    var exit = SixtySecondsIslandGenerator.finalColumn(vicinity, floors, ex, ez);
                    require(exit != null && exit.isLand() && exit.island() == a
                            && Math.abs(exit.surface() + 1 - outside.getY()) <= 1, "retreat landing");
                    verify(land, theme, false);
                    var target = CoastalSites.destination(land, world);
                    if (target.label().equals("dock")) {
                        require(target.pos().equals(a.dockPos()), "dock fallback");
                        continue;
                    }
                    var sea = ExpeditionRoutes.pair(a, world);
                    require(sea != null && sea.template() == theme.sea && target.pos().equals(theme.buoy(sea)), "false route");
                    var dive = new IslandEncounters.Dive(sea.origin(), OceanSeabedTerrain.Type.TRENCH, "test", sea.template());
                    require(dive.threat(false) == theme.diver && dive.threat(true) == theme.diver, "sea guard");
                    require(sea.blocks().get(theme.buoy(sea).atY(world.seaY() + 2)).is(Blocks.SEA_LANTERN), "unlit buoy");
                    verify(sea, theme, true);
                    require(CoastalSites.destination(sea, world).pos().equals(land.entrance()), "return");
                    int gx = sea.siteKey().gridX(), gz = sea.siteKey().gridZ();
                    require(sea.equals(OceanRuinPlanner.candidate(gx, gz, world))
                            && OceanRuinPlanner.wins(gx, gz, sea.bounds(), world), "lost site");
                    for (int x = gx - 1; x <= gx + 1; x++) for (int z = gz - 1; z <= gz + 1; z++) {
                        if (x == gx && z == gz) continue;
                        var other = OceanRuinPlanner.candidate(x, z, world);
                        if (other != null && other.bounds().intersects(sea.bounds()))
                            require(!OceanRuinPlanner.wins(x, z, other.bounds(), world), "overlap");
                    }
                    if (paired[index]++ == 0) {
                        System.out.println(theme + " seed=" + seed + " entrance=" + land.entrance() + " buoy=" + target.pos().atY(82));
                        for (var p : new RuinPlan[]{land, sea}) {
                            var box = p.bounds();
                            for (int x = box.x1() & ~15; x >= (box.x0() & ~15); x -= 16) for (int z = box.z1() & ~15; z >= (box.z0() & ~15); z -= 16) {
                                var near = SixtySecondsOceanWorldGen.islandsForChunk(x, z, x + 15, z + 15, world);
                                var fragments = p == land ? OceanRuinPlanner.land(x, z, near, world) : OceanRuinPlanner.seabed(x, z, world);
                                require(fragments.contains(p), "fragment missing");
                            }
                        }
                    }
                }
            }
            System.out.println("seed=" + seed + " world check ms=" + (System.nanoTime() - start) / 1000000);
        }
        System.out.println("total=" + total + " complete=" + complete + " large=" + big + "/" + won);
        System.out.println("rolls=" + Arrays.toString(rolls) + " land=" + Arrays.toString(built) + " pairs=" + Arrays.toString(paired));
        require(types.size() == 26 && total == 8215 && won == 359 && complete >= total * .9 && big >= won * .9, "coverage");
        for (int n : paired) require(n > 0, "missing pair");
    }

    private static void require(boolean ok, String description) {
        if (!ok) throw new AssertionError(description);
    }
}
