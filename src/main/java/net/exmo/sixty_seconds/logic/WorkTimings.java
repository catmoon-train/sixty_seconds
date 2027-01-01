package net.exmo.sixty_seconds.logic;

import net.minecraft.server.MinecraftServer;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.WeakHashMap;

/** Fixed-size recent samples. Reading statistics does not inspect chunks or entities. */
public final class WorkTimings {
    public enum Work { CONSTRUCTION, RV_SITE, OCEAN_GENERATION, TASK_QUEUE, OCEAN_EVENTS }
    public record Snapshot(long count, long maxNanos, long recentP95Nanos) {}
    public static final class Samples {
        private final long[] recent = new long[256];
        private long count, maximum;
        private int cursor, size;
        public synchronized void record(long nanos) {
            nanos = Math.max(0, nanos);
            recent[cursor] = nanos; cursor = (cursor + 1) % recent.length;
            size = Math.min(recent.length, size + 1);
            count++; maximum = Math.max(maximum, nanos);
        }
        public synchronized Snapshot snapshot() {
            long[] copy = Arrays.copyOf(recent, size);
            Arrays.sort(copy);
            return new Snapshot(count, maximum, size == 0 ? 0 : copy[(int) Math.ceil(size * .95) - 1]);
        }
    }
    private static final Map<MinecraftServer, EnumMap<Work, Samples>> SERVERS = new WeakHashMap<>();
    private WorkTimings() {}
    private static synchronized Samples samples(MinecraftServer server, Work work) {
        return SERVERS.computeIfAbsent(server, ignored -> new EnumMap<>(Work.class))
                .computeIfAbsent(work, ignored -> new Samples());
    }
    public static void elapsed(MinecraftServer server, Work work, long startedNanos) {
        samples(server, work).record(System.nanoTime() - startedNanos);
    }
    public static Snapshot snapshot(MinecraftServer server, Work work) { return samples(server, work).snapshot(); }
}
