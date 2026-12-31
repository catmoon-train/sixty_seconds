package net.exmo.sixty_seconds.logic;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Owner-specific region tickets. Add the new area before releasing the old area. */
public final class ChunkLeaseTracker {
    @FunctionalInterface public interface Sink { void change(String owner, long chunk, boolean add); }
    private final Map<String, Set<Long>> owners = new HashMap<>();

    public boolean contains(String owner) { return !owners.getOrDefault(owner, Set.of()).isEmpty(); }

    public void replace(String owner, Set<Long> desired, Sink sink) {
        Set<Long> held = owners.computeIfAbsent(owner, ignored -> new HashSet<>());
        for (long chunk : desired) if (!held.contains(chunk)) {
            sink.change(owner, chunk, true);
            held.add(chunk);
        }
        for (long chunk : Set.copyOf(held)) if (!desired.contains(chunk)) {
            sink.change(owner, chunk, false);
            held.remove(chunk);
        }
        if (held.isEmpty()) owners.remove(owner);
    }

    public void add(String owner, Set<Long> desired, Sink sink) {
        Set<Long> union = new HashSet<>(owners.getOrDefault(owner, Set.of()));
        union.addAll(desired);
        replace(owner, union, sink);
    }

    public void releasePrefix(String prefix, Sink sink) {
        for (String owner : Set.copyOf(owners.keySet()))
            if (owner.startsWith(prefix)) replace(owner, Set.of(), sink);
    }
}
