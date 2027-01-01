package net.exmo.sixty_seconds.island;

import net.exmo.sixty_seconds.logic.OceanHabitatSpawns;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import javax.imageio.ImageIO;

/** v8 terrain continuity, legacy reproducibility, sparse buildings, navigable ruins and chunk replay. */
public final class OceanLandscapeCheck {
    private static int checks;
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        Path output = args.length > 0 ? Path.of(args[0]) : Path.of(".");
        Files.createDirectories(output);
        layouts(); naturalCatalog(); terrain(output); islands();
        System.out.println("v8 landscape assertions=" + checks);
    }

    private static void layouts() {
        int count = 0;
        for (long seed : new long[]{1, 37, 912, -187}) for (var rotation : Rotation.values()) {
            for (var type : SixtySecondsIsland.Type.values()) {
                if (type == SixtySecondsIsland.Type.EVACUATION) continue;
                var layout = WastelandSmallSites.land(type, seed);
                var plan = layout.fit(new RuinPlan.SiteKey(false, 0, 0, seed, 100 + type.ordinal()),
                        100 + type.ordinal(), seed, rotation, -19, -17, (x, z) -> 83, 80);
                require(plan != null && plan.boxes().size() == 1, "local land " + type);
                OceanRuinCheck.check(plan, false); count++;
            }
            for (var type : OceanSeabedTerrain.Type.values()) {
                var plan = WastelandSmallSites.sea(type, seed).fit(RuinPlan.SiteKey.seabed(-19, -17),
                        140 + type.ordinal(), seed, rotation, -19, -17, (x, z) -> 29, 80);
                require(plan != null && plan.boxes().size() == 1, "local sea " + type);
                require(plan.blocks().values().stream().noneMatch(BlockState::isAir), "underwater air");
                OceanRuinCheck.check(plan, true); count++;
            }
            for (boolean wet : new boolean[]{false, true}) for (int type = 0; type < 3; type++) {
                var plan = WastelandSmallSites.common(type, seed, wet).fit(new RuinPlan.SiteKey(wet, 0, 0, seed, 200 + type),
                        200 + type, seed, rotation, -19, -17, (x, z) -> wet ? 29 : 83, 80);
                require(plan != null && plan.boxes().size() == 1, "common " + wet + "/" + type);
                OceanRuinCheck.check(plan, wet); count++;
            }
        }
        for (int t = 0; t < SixtySecondsRuins.TEMPLATE_COUNT; t++) for (var r : Rotation.values()) {
            var plan = SixtySecondsRuins.layout(t, 37, 3, true, 8).fit(new RuinPlan.SiteKey(false, 0, 0, 37, t),
                    t, 37, r, -19, -17, (x, z) -> 83, 80);
            require(plan != null, "refined legacy layout " + t); OceanRuinCheck.check(plan, false); count++;
        }
        System.out.println("Navigable rotated small layouts=" + count);
    }

    private static void naturalCatalog() {
        var world = new OceanGeneration(1, 80, .02f, 8);
        for (var type : SixtySecondsIsland.Type.values()) for (int slope : new int[]{0, 1}) {
            var p = OceanLandscapes.natural(OceanLandscapes.landRecipe(type), false, -17, -19, 37,
                    (x, z) -> 85 + (slope == 0 ? 0 : Math.floorDiv(x + 17, 3)), world,
                    new RuinPlan.SiteKey(false, -1, -1, 37, 300 + type.ordinal()));
            require(p != null && !p.blocks().isEmpty(), "landform absent " + type);
            replay(p);
        }
        for (var type : OceanSeabedTerrain.Type.values()) for (int slope : new int[]{0, 1}) {
            var p = OceanLandscapes.natural(OceanLandscapes.seaRecipe(type), true, -17, -19, 37,
                    (x, z) -> 29 + (slope == 0 ? 0 : Math.floorDiv(x + 17, 3)), world,
                    RuinPlan.SiteKey.seabed(-17, -19));
            require(p != null && p.blocks().values().stream().noneMatch(BlockState::isAir), "sea landform absent " + type);
            replay(p);
        }
    }

    private static void terrain(Path output) throws Exception {
        int[] low = new int[20], high = new int[20], counts = new int[20];
        Arrays.fill(low, Integer.MAX_VALUE);
        var world = new OceanGeneration(91237, 80, .02f, 8);
        int maxStep = 0, boundary = 0;
        var image = new BufferedImage(512, 256, BufferedImage.TYPE_INT_RGB);
        for (int x = -2048; x < 2048; x += 8) for (int z = -2048; z < 2048; z += 8) {
            int y = OceanSeabedTerrain.topAt(world, x, z), id = OceanSeabedTerrain.pick(world, x, z).ordinal();
            low[id] = Math.min(low[id], y); high[id] = Math.max(high[id], y); counts[id]++;
            int step = Math.max(Math.abs(y - OceanSeabedTerrain.topAt(world, x + 1, z)),
                    Math.abs(y - OceanSeabedTerrain.topAt(world, x, z + 1)));
            maxStep = Math.max(maxStep, step);
            if (OceanSeabedTerrain.pick(world, x + 1, z).ordinal() != id) boundary++;
            require(step <= 3 && y > OceanSeabedTerrain.BEDROCK_Y && y < world.seaY() - 10,
                    "ocean discontinuity at " + x + "," + z + ": Y=" + y + ", step=" + step);
            if (x >= -1024 && x < 1024 && z >= -1024 && z < 1024) {
                int px = (x + 1024) / 8, pz = (z + 1024) / 8;
                image.setRGB(px, pz, Color.HSBtoRGB(.64f - y / 160f, .65f, Math.min(1, .35f + y / 90f)));
                image.setRGB(px + 256, pz, Color.HSBtoRGB(id / 20f, .65f, .8f));
            }
        }
        for (var type : OceanSeabedTerrain.Type.values()) {
            int id = type.ordinal();
            require(counts[id] > 50 && high[id] - low[id] >= 12, "flat or absent habitat " + type);
            require(OceanHabitatSpawns.floor(type, false) != null && OceanHabitatSpawns.floor(type, true) != null
                    && OceanHabitatSpawns.fauna(type, false) != null && OceanHabitatSpawns.fauna(type, true) != null, "missing species " + type);
            System.out.println(type + " Y=" + low[id] + ".." + high[id] + " samples=" + counts[id]);
        }
        for (int version : new int[]{0, 1, 3, 7}) {
            var old = new OceanGeneration(world.seed(), 80, .02f, version);
            for (int x = -100; x < 100; x += 3) require(OceanSeabedTerrain.topAt(old, x, -x)
                    == OceanSeabedTerrain.topAt(old.seed(), x, -x, old.seaY(), old.modern()), "legacy seam " + version);
        }
        ImageIO.write(image, "png", output.resolve("seabed-v8.png").toFile());
        require(boundary > 100, "no province boundaries sampled");
        System.out.println("Max adjacent-column step=" + maxStep + ", sampled habitat boundaries=" + boundary);
    }

    private static void islands() {
        int islands = 0, natural = 0, seaNatural = 0, ruins = 0, local = 0, common = 0;
        Set<SixtySecondsIsland.Type> types = new HashSet<>();
        for (long seed : new long[]{1, 91237}) {
            var world = new OceanGeneration(seed, 80, .02f, 8);
            for (int rx = -1; rx <= 1; rx++) for (int rz = -1; rz <= 1; rz++)
                for (var island : SixtySecondsOceanWorldGen.planRegion(rx, rz, world)) {
                    var plans = OceanRuinPlanner.sites(island, world);
                    var forms = OceanLandscapes.land(island, world);
                    if (island.isEvacuation || island.type == SixtySecondsIsland.Type.EVACUATION) {
                        require(plans.isEmpty() && forms.isEmpty(), "evacuation occupied"); continue;
                    }
                    islands++; types.add(island.type); natural += forms.size(); ruins += plans.size();
                    int limit = switch (island.size) { case SMALL -> 2; case MEDIUM -> 3; case LARGE -> 5; };
                    require(plans.size() <= limit, "crowded island");
                    for (int a = 0; a < plans.size(); a++) for (int b = a + 1; b < plans.size(); b++) {
                        var box = plans.get(a).bounds();
                        require(!plans.get(b).bounds().intersects(box.x0() - 10, box.z0() - 10,
                                box.x1() + 10, box.z1() + 10), "insufficient building spacing");
                    }
                    if (plans.stream().anyMatch(p -> p.template() >= 100 && p.template() < 126)) local++;
                    if (plans.stream().anyMatch(p -> p.template() >= 200 && p.template() <= 202)) common++;
                    require(forms.equals(OceanLandscapes.land(island, world)), "landform replay");
                    for (var plan : plans) OceanRuinCheck.check(plan, false);
                    for (var form : forms) {
                        replay(form);
                        require(form.boxes().isEmpty() && form.encounterPoints().isEmpty(), "decorative loot");
                        for (var plan : plans) require(!form.bounds().intersects(plan.bounds()), "nature in building");
                    }
                }
            for (int x = -256; x <= 256; x += 16) for (int z = -256; z <= 256; z += 16)
                for (var plan : OceanLandscapes.seabed(x, z, world)) {
                    replay(plan); seaNatural++;
                    for (var ruin : OceanRuinPlanner.seabed(x, z, world))
                        require(!plan.bounds().intersects(ruin.bounds()), "sea nature in building");
                }
        }
        require(natural > islands && seaNatural > 10, "missing natural groups");
        require(local > islands * .65 && common > islands * .55, "missing local/common ruins");
        System.out.println("Islands=" + islands + ", types=" + types.size() + ", buildings=" + ruins
                + ", local=" + local + ", common=" + common + ", landforms=" + natural + ", sea chunk intersections=" + seaNatural);
    }

    private static void replay(RuinPlan plan) {
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        var b = plan.bounds();
        for (int x = b.x0() & ~15; x <= b.x1(); x += 16) for (int z = b.z0() & ~15; z <= b.z1(); z += 16)
            plan.writeChunk(x, z, (pos, state) -> require(blocks.put(pos, state) == null, "duplicate chunk write"), (pos, supply) -> {});
        require(blocks.equals(plan.blocks()), "chunk clipping mismatch");
    }
    private static void require(boolean ok, String message) { checks++; if (!ok) throw new AssertionError(message); }
}
