package net.exmo.sixty_seconds.logic;

import net.minecraft.core.BlockPos;
import java.util.function.BiPredicate;

/** 有界的近岛水面选址；同一套列检查同时覆盖岸距、船体净空和吃水深度。 */
public final class OceanVehicleSpawn {
    public static final int SHORE_CLEARANCE = 24;
    private OceanVehicleSpawn() {}

    public static BlockPos find(int centerX, int centerZ, int seaY, int terrainRadius, double heading,
            BiPredicate<Integer, Integer> openColumn) {
        for (int ring = 0; ring < 7; ring++) {
            int distance = terrainRadius + SHORE_CLEARANCE + 8 + ring * 16;
            for (int step = 0; step < 24; step++) {
                double angle = heading + step * Math.PI / 12.0;
                int x = centerX + (int) Math.round(Math.cos(angle) * distance);
                int z = centerZ + (int) Math.round(Math.sin(angle) * distance);
                if (clear(x, z, openColumn)) return new BlockPos(x, seaY, z);
            }
        }
        return null;
    }

    public static boolean clear(int x, int z, BiPredicate<Integer, Integer> openColumn) {
        if (!openColumn.test(x, z)) return false;
        for (int dx = -SHORE_CLEARANCE; dx <= SHORE_CLEARANCE; dx++) {
            for (int dz = -SHORE_CLEARANCE; dz <= SHORE_CLEARANCE; dz++) {
                if (dx * dx + dz * dz <= SHORE_CLEARANCE * SHORE_CLEARANCE
                        && !openColumn.test(x + dx, z + dz)) return false;
            }
        }
        return true;
    }
}
