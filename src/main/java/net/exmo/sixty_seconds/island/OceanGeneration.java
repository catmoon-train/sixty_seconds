package net.exmo.sixty_seconds.island;

import net.exmo.sixty_seconds.config.SixtySecondsConfig;
import net.exmo.sixty_seconds.config.SixtySecondsConfigStore;
import net.minecraft.server.level.ServerLevel;

/** 区域、岛基和遗迹共用的不可变参数，也是各级缓存键的一部分。 */
public record OceanGeneration(long seed, int seaY, float evacuationChance, boolean modern) {
    static OceanGeneration of(long seed, SixtySecondsConfig config, boolean modern) {
        return new OceanGeneration(seed, config.oceanSeaY > 0 ? config.oceanSeaY : 80,
                config.evacuationIslandChance, modern);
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
