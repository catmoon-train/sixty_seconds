package net.exmo.sixty_seconds.util;

import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.concurrent.*;

/** One disk writer. At most one queued snapshot per path, with later operations replacing it. */
public final class SaveIoQueue {
    @FunctionalInterface public interface Operation { void run() throws Exception; }
    private static final class Pending {
        Operation operation;
        final CompletableFuture<Void> done = new CompletableFuture<>();
        Pending(Operation operation) { this.operation = operation; }
    }
    private static final LinkedHashMap<Path, Pending> PENDING = new LinkedHashMap<>();
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "sixty-seconds-save-io");
        thread.setDaemon(true);
        return thread;
    });
    private static boolean running;
    private static long completed, failures, lastMillis, maxMillis;
    public record Status(boolean running, int pendingFiles, long completed, long failures, long lastMillis, long maxMillis) {}
    public static synchronized Status status() { return new Status(running, PENDING.size(), completed, failures, lastMillis, maxMillis); }
    private SaveIoQueue() {}

    public static synchronized CompletableFuture<Void> submit(Path path, Operation operation) {
        Path key = path.toAbsolutePath().normalize();
        Pending pending = PENDING.get(key);
        if (pending == null) { pending = new Pending(operation); PENDING.put(key, pending); }
        else pending.operation = operation;
        if (!running) { running = true; IO.execute(SaveIoQueue::drain); }
        return pending.done;
    }
    private static void drain() {
        for (;;) {
            Pending pending;
            synchronized (SaveIoQueue.class) {
                var next = PENDING.entrySet().iterator();
                if (!next.hasNext()) { running = false; SaveIoQueue.class.notifyAll(); return; }
                pending = next.next().getValue();
                next.remove();
            }
            long started = System.nanoTime();
            try { pending.operation.run(); pending.done.complete(null); }
            catch (Throwable e) {
                synchronized (SaveIoQueue.class) { failures++; }
                pending.done.completeExceptionally(e);
            } finally {
                synchronized (SaveIoQueue.class) {
                    completed++;
                    lastMillis = (System.nanoTime() - started) / 1_000_000;
                    maxMillis = Math.max(maxMillis, lastMillis);
                }
            }
        }
    }
    public static void await(CompletableFuture<Void> operation, Duration timeout) throws Exception {
        try { operation.get(timeout.toMillis(), TimeUnit.MILLISECONDS); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw e; }
    }
    /** Blocking lifecycle barrier without spinning or racing a synchronous fallback writer. */
    public static synchronized boolean flush(Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (running) {
            long left = deadline - System.nanoTime();
            if (left <= 0) return false;
            try { TimeUnit.NANOSECONDS.timedWait(SaveIoQueue.class, left); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
        }
        return true;
    }
}
