package net.exmo.sixty_seconds.island;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Optional;

/** 每处陆地地标至多改造一个原有海底核心。原始候选不依赖邻格的胜负或路牌。 */
final class ExpeditionRoutes {
    private static final int RANGE = 448;
    private static final int GRID = OceanSeabedRuins.SPACING;
    private record Key(SixtySecondsIsland home, OceanGeneration world) {}
    private static final Cache<Key, Optional<RuinPlan>> PAIRS = CacheBuilder.newBuilder().maximumSize(32).build();

    static long cacheSize() { return PAIRS.size(); }

    private ExpeditionRoutes() {}

    private static long distance(SixtySecondsIsland island, int x, int z) {
        long dx = x - island.dockX, dz = z - island.dockZ;
        return dx * dx + dz * dz;
    }

    private static SixtySecondsIsland owner(int x, int z, OceanGeneration world) {
        var near = SixtySecondsOceanWorldGen.islandsForChunk(x - RANGE, z - RANGE, x + RANGE, z + RANGE, world);
        return near.stream().filter(i -> ExpeditionTheme.of(i) != null && ExpeditionTheme.of(i) == ExpeditionTheme.land(i, world) && world.largeSite(i)
                        && distance(i, x, z) <= RANGE * RANGE)
                .min(Comparator.comparingLong((SixtySecondsIsland i) -> distance(i, x, z)).thenComparingLong(i -> i.seed))
                .orElse(null);
    }

    static RuinPlan candidate(OceanSeabedRuins.Placement site, OceanGeneration world) {
        if (world.version() < 5 || site.kind != OceanSeabedRuins.Kind.CORE) return null;
        var home = owner(site.centerX, site.centerZ, world);
        if (home == null) return null;
        var plan = pair(home, world);
        return plan != null && plan.origin().getX() == site.centerX && plan.origin().getZ() == site.centerZ ? plan : null;
    }

    static RuinPlan pair(SixtySecondsIsland home, OceanGeneration world) {
        return PAIRS.asMap().computeIfAbsent(new Key(home, world), k -> Optional.ofNullable(find(home, world))).orElse(null);
    }

    private static RuinPlan find(SixtySecondsIsland home, OceanGeneration world) {
        var theme = ExpeditionTheme.of(home);
        if (theme == null || theme != ExpeditionTheme.land(home, world) || !world.largeSite(home)) return null;
        var land = OceanRuinPlanner.sites(home, world);
        if (land.isEmpty() || land.getFirst().template() != theme.land) return null;
        var cores = new ArrayList<OceanSeabedRuins.Placement>();
        for (int gx = Math.floorDiv(home.dockX - RANGE, GRID); gx <= Math.floorDiv(home.dockX + RANGE, GRID); gx++) {
            for (int gz = Math.floorDiv(home.dockZ - RANGE, GRID); gz <= Math.floorDiv(home.dockZ + RANGE, GRID); gz++) {
                var site = OceanSeabedRuins.plan(gx, gz, world.seed());
                if (site != null && site.kind == OceanSeabedRuins.Kind.CORE
                        && distance(home, site.centerX, site.centerZ) <= RANGE * RANGE) cores.add(site);
            }
        }
        cores.sort(Comparator.comparingLong(s -> distance(home, s.centerX, s.centerZ)));
        boolean alternate = ExpeditionTheme.alternate(home, world);
        for (var site : cores) {
            int x = site.centerX, z = site.centerZ;
            if (owner(x, z, world) != home) continue;
            Rotation rotation = Rotation.values()[(int) (OceanGeneration.mix(site.seed ^ 0xD1AEL) & 3)];
            var layout = ExpeditionLayout.build(theme, true, site.seed, alternate, world.version());
            if (!OceanRuinPlanner.clearSite(layout.bounds(x, z, rotation), world)) continue;
            var plan = layout.fit(RuinPlan.SiteKey.seabed(x, z), theme.sea, site.seed, rotation, x, z,
                    (u, v) -> OceanSeabedTerrain.topAt(world.seed(), u, v, world.seaY()), world.seaY());
            if (plan != null) return CoastalSites.buoy(plan, world, theme.buoy(plan));
        }
        return null;
    }

    static CoastalSites.Destination destination(RuinPlan from, ExpeditionTheme theme, OceanGeneration world) {
        int x = from.origin().getX(), z = from.origin().getZ();
        if (from.siteKey().seabed()) {
            var home = owner(x, z, world);
            if (home != null && (world.version() < 6 || from.equals(pair(home, world)))) {
                var sites = OceanRuinPlanner.sites(home, world);
                if (!sites.isEmpty() && sites.getFirst().template() == theme.land)
                    return new CoastalSites.Destination(theme.key, sites.getFirst().entrance());
            }
            return new CoastalSites.Destination("exit", theme.shaft(from));
        }
        var home = SixtySecondsOceanWorldGen.islandsForChunk(x, z, x, z, world).stream()
                .filter(i -> i.seed == from.siteKey().islandSeed()).findFirst().orElseThrow();
        var plan = pair(home, world);
        if (plan != null && OceanRuinPlanner.wins(plan.siteKey().gridX(), plan.siteKey().gridZ(), plan.bounds(), world))
            return new CoastalSites.Destination(theme.key + "_sea", theme.buoy(plan));
        return new CoastalSites.Destination("dock", home.dockPos());
    }
}
