package net.exmo.sixty_seconds.island;

import net.exmo.sixty_seconds.config.SixtySecondsConfig;
import net.exmo.sixty_seconds.config.SixtySecondsConfigStore;
import net.minecraft.server.level.ServerLevel;

/** 区域、岛基和遗迹共用的不可变参数，也是各级缓存键的一部分。 */
public record OceanGeneration(long seed, int seaY, float evacuationChance, int version) {
    public static final int CURRENT = 3;

    public OceanGeneration(long seed, int seaY, float evacuationChance, boolean modern) {
        this(seed, seaY, evacuationChance, modern ? CURRENT : 0);
    }
    public boolean modern() { return version >= 1; }
    boolean landmarks() { return version >= 2; }

    /** 每座岛只抽一个大型建筑名额，和小结构、破损及选址随机流独立。 */
    static boolean rollsLarge(long islandSeed, int stars) {
        int percent = switch (stars) {
            case 3 -> 5;
            case 4 -> 30;
            case 5 -> 60;
            default -> 0;
        };
        return Long.remainderUnsigned(mix(islandSeed ^ 0x4C41524745L), 100) < percent;
    }

    boolean largeSite(SixtySecondsIsland island) {
        if (island.isEvacuation || island.type == SixtySecondsIsland.Type.EVACUATION) return false;
        if (version >= 3) return rollsLarge(island.seed, island.level);
        return landmarks() && island.level >= 4 && CoastalSites.defenseIsland(island);
    }

    static OceanGeneration of(long seed, SixtySecondsConfig config, boolean modern) {
        return new OceanGeneration(seed, config.oceanSeaY > 0 ? config.oceanSeaY : 80,
                config.evacuationIslandChance, modern ? CURRENT : 0);
    }

    public static OceanGeneration of(ServerLevel level) {
        var world = SixtySecondsIslands.get(level).world;
        return world != null ? world : configured(level, false);
    }

    static OceanGeneration configured(ServerLevel level, boolean modern) {
        var config = SixtySecondsConfigStore.current(level).orElseGet(SixtySecondsConfig::new);
        return of(level.getSeed(), config, modern);
    }

    static long mix(long h) {
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }
}
