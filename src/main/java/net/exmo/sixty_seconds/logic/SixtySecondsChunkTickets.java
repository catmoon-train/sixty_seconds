package net.exmo.sixty_seconds.logic;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Runtime tickets are rebuilt from the active game and never alter vanilla /forceload flags. */
public final class SixtySecondsChunkTickets {
    private static final TicketType<String> TYPE = TicketType.create("sixty_seconds_runtime", Comparator.<String>naturalOrder());
    private static final Map<ServerLevel, ChunkLeaseTracker> LEVELS = new WeakHashMap<>();
    private SixtySecondsChunkTickets() {}

    private static ChunkLeaseTracker tracker(ServerLevel level) {
        return LEVELS.computeIfAbsent(level, ignored -> new ChunkLeaseTracker());
    }
    private static ChunkLeaseTracker.Sink sink(ServerLevel level) {
        return (owner, packed, add) -> {
            ChunkPos pos = new ChunkPos(packed);
            if (add) level.getChunkSource().addRegionTicket(TYPE, pos, 2, owner, true);
            else level.getChunkSource().removeRegionTicket(TYPE, pos, 2, owner, true);
        };
    }
    private static Set<Long> ring(int x, int z, int radius) {
        if (radius < 0 || radius > 8) throw new IllegalArgumentException("Invalid ticket radius");
        Set<Long> chunks = new HashSet<>();
        for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++)
            chunks.add(ChunkPos.asLong(x + dx, z + dz));
        return chunks;
    }
    public static boolean held(ServerLevel level, String owner) { return tracker(level).contains(owner); }
    public static void replace(ServerLevel level, String owner, int x, int z, int radius) {
        tracker(level).replace(owner, ring(x, z, radius), sink(level));
    }
    public static void add(ServerLevel level, String owner, int x, int z, int radius) {
        tracker(level).add(owner, ring(x, z, radius), sink(level));
    }
    public static void release(ServerLevel level, String owner) {
        tracker(level).replace(owner, Set.of(), sink(level));
    }
    public static void releasePrefix(ServerLevel level, String prefix) {
        tracker(level).releasePrefix(prefix, sink(level));
    }
}
