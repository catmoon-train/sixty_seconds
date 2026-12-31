package net.exmo.sixty_seconds.util;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/** Cache miss coalescing that executes on the caller, without submitting work to its own pool. */
public final class InlineSingleFlight<K, V> {
    private static final ThreadLocal<Boolean> COMPUTING = new ThreadLocal<>();
    private final ConcurrentHashMap<K, CompletableFuture<V>> flights = new ConcurrentHashMap<>();
    public V compute(K key, Supplier<V> computer) {
        // Nested Lost Cities queries may ask for a coordinate another worker is computing.
        // Compute those synchronously so they cannot form a cycle between futures.
        if (Boolean.TRUE.equals(COMPUTING.get())) return computer.get();
        var created = new CompletableFuture<V>();
        var existing = flights.putIfAbsent(key, created);
        if (existing == null) {
            COMPUTING.set(true);
            try { created.complete(computer.get()); }
            catch (Throwable e) { created.completeExceptionally(e); }
            finally { COMPUTING.remove(); flights.remove(key, created); }
            existing = created;
        }
        try { return existing.join(); }
        catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException runtime) throw runtime;
            if (e.getCause() instanceof Error error) throw error;
            throw e;
        }
    }
    public void clear() { flights.clear(); }
}
