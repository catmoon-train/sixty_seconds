package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.entity.BossMove;
import net.exmo.sixty_seconds.util.AtomicFileStore;
import net.exmo.sixty_seconds.util.InlineSingleFlight;
import net.exmo.sixty_seconds.util.SaveIoQueue;
import net.exmo.sixty_seconds.util.JsonFileStore;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Standalone regression of production file IO, pool execution, budgets and hit geometry. */
public final class PerformanceSafetyCheck {
    private static int assertions;
    public static void main(String[] args) throws Exception {
        checkBudgets();
        checkGeometry();
        checkMoves();
        checkChunkLeases();
        checkWorkTimings();
        Path directory = Files.createTempDirectory(Path.of("."), "performance-save-check-");
        checkAtomicFiles(directory);
        checkJson(directory);
        checkQueue(directory);
        checkSingleFlight();
        require(SaveIoQueue.flush(Duration.ofSeconds(3)), "final writer flush");
        System.out.println("PerformanceSafetyCheck passed " + assertions + " assertions, files in " + directory.toAbsolutePath());
    }
    private static void require(boolean result, String description) {
        assertions++;
        if (!result) throw new AssertionError(description);
    }
    private static void checkWorkTimings() {
        var samples = new WorkTimings.Samples();
        require(samples.snapshot().count() == 0 && samples.snapshot().recentP95Nanos() == 0, "empty timing statistics");
        for (int i = 1; i <= 100; i++) samples.record(i);
        require(samples.snapshot().count() == 100 && samples.snapshot().maxNanos() == 100
                && samples.snapshot().recentP95Nanos() == 95, "timing percentile");
        samples.record(10000);
        for (int i = 0; i < 300; i++) samples.record(10);
        require(samples.snapshot().count() == 401 && samples.snapshot().maxNanos() == 10000
                && samples.snapshot().recentP95Nanos() == 10, "bounded recent window and lifetime maximum");
        samples.record(-1);
        require(samples.snapshot().count() == 402 && samples.snapshot().recentP95Nanos() == 10, "negative duration protection");
    }

    private static void checkChunkLeases() {
        var leases = new ChunkLeaseTracker();
        var actual = new java.util.HashMap<String, java.util.Set<Long>>();
        var changes = new java.util.ArrayList<Boolean>();
        ChunkLeaseTracker.Sink sink = (owner, chunk, add) -> {
            changes.add(add);
            var held = actual.computeIfAbsent(owner, ignored -> new java.util.HashSet<>());
            if (add) require(held.add(chunk), "duplicate ticket acquisition");
            else require(held.remove(chunk), "release of unowned ticket");
        };
        leases.replace("rv/1", java.util.Set.of(1L, 2L), sink);
        leases.add("assault", java.util.Set.of(2L, 3L), sink);
        leases.replace("rv/2", java.util.Set.of(2L), sink);
        leases.replace("assault", java.util.Set.of(), sink);
        require(actual.get("rv/1").contains(2L) && actual.get("rv/2").contains(2L), "assault release isolates RVs");
        changes.clear();
        leases.replace("rv/1", java.util.Set.of(2L, 4L), sink);
        require(changes.equals(java.util.List.of(true, false)), "new region acquired before old region release");
        changes.clear();
        leases.replace("rv/1", java.util.Set.of(2L, 4L), sink);
        require(changes.isEmpty(), "unchanged region does no ticket work");
        leases.add("assault", java.util.Set.of(4L), sink);
        leases.releasePrefix("rv/", sink);
        require(actual.get("rv/1").isEmpty() && actual.get("rv/2").isEmpty()
                && actual.get("assault").contains(4L), "reset releases only matching owners");
        var otherDimension = new ChunkLeaseTracker();
        require(!otherDimension.contains("assault"), "dimension isolation");
        var restarted = new ChunkLeaseTracker();
        require(!restarted.contains("rv/1"), "runtime tickets absent after restart");
        restarted.replace("rv/1", java.util.Set.of(7L), (owner, chunk, add) -> {});
        require(restarted.contains("rv/1"), "restore reacquires tickets");
    }

    private static void checkBudgets() {
        var budget = new TickWorkBudget();
        for (long tick = 0; tick < 200; tick++) {
            for (var work : TickWorkBudget.Work.values()) {
                int accepted = 0;
                for (int mob = 0; mob < 1000; mob++) if (budget.take(tick, work)) accepted++;
                require(accepted == work.limit, "work quota " + work);
            }
        }
        for (var work : TickWorkBudget.Work.values()) {
            require(budget.deferred(work) == 200L * (1000 - work.limit), "deferred accounting " + work);
            require(budget.take(0, work), "world clock reset " + work);
        }
    }
    private static void checkGeometry() {
        require(AttackGeometry.inLine(0, 0, 8, 0, 1, 16, 2, 3), "center hit");
        require(AttackGeometry.inLine(2, 3, 16, 0, 1, 16, 2, 3), "edge hit");
        require(!AttackGeometry.inLine(0, 0, -1, 0, 1, 16, 2, 3), "behind misses");
        require(!AttackGeometry.inLine(2.01, 0, 8, 0, 1, 16, 2, 3), "side dodge");
        require(!AttackGeometry.inLine(0, 3.01, 8, 0, 1, 16, 2, 3), "vertical dodge");
        require(!AttackGeometry.inLine(0, 0, 16.01, 0, 1, 16, 2, 3), "range dodge");
        require(!AttackGeometry.inLine(1, 1, 1, 0, 0, 16, 2, 3), "zero direction rejected");
        require(!AttackGeometry.inLine(Double.NaN, 0, 8, 0, 1, 16, 2, 3), "NaN rejected");
        for (int rotation = 0; rotation < 360; rotation++) {
            double a = Math.toRadians(rotation), dx = Math.sin(a), dz = Math.cos(a);
            require(AttackGeometry.inLine(dx * 8, 0, dz * 8, dx, dz, 16, 2, 3), "rotated center");
            require(!AttackGeometry.inLine(dx * 8 + dz * 3, 0, dz * 8 - dx * 3, dx, dz, 16, 2, 3), "rotated dodge");
        }
    }
    private static void checkMoves() {
        for (var move : BossMove.values()) {
            require(BossMove.fromId(move.ordinal() + 1) == move, "windup move encoding");
            require(BossMove.fromId(-move.ordinal() - 1) == move, "recovery move encoding");
            require(move.kind.windup >= 24 && move.kind.recovery >= 16 && move.radius > 0, "safe move timings");
        }
        require(BossMove.fromId(0) == null && BossMove.fromId(Integer.MIN_VALUE) == null, "invalid move encoding");
        require(BossMove.COLOSSUS_QUAKE.radius == 16 && BossMove.COLOSSUS_QUAKE.halfWidth() == 2, "ground wave geometry");
    }
    private static void write(Path file, String value) throws IOException {
        AtomicFileStore.write(file, out -> out.write(value.getBytes(StandardCharsets.UTF_8)));
    }
    private static String decode(Path file) throws IOException {
        String value = Files.readString(file);
        if (value.startsWith("future")) throw new AtomicFileStore.UnsupportedFormatException(value);
        if (!value.startsWith("valid")) throw new IOException("malformed test payload");
        return value;
    }
    private static void checkAtomicFiles(Path directory) throws Exception {
        Path file = directory.resolve("round.dat");
        write(file, "valid-one");
        write(file, "valid-two");
        require(Files.readString(file).equals("valid-two"), "primary generation");
        require(Files.readString(AtomicFileStore.backup(file)).equals("valid-one"), "previous generation");
        try {
            AtomicFileStore.write(file, out -> { out.write(1); throw new IOException("simulated disk/encoder failure"); });
            throw new AssertionError("write failure expected");
        } catch (IOException expected) { require(Files.readString(file).equals("valid-two"), "failed write preserves primary"); }
        Files.writeString(file, "truncated");
        require(AtomicFileStore.read(file, PerformanceSafetyCheck::decode).equals("valid-one"), "backup recovery");
        require(!Files.exists(file), "bad primary quarantined");
        try (var files = Files.list(directory)) { require(files.anyMatch(p -> p.getFileName().toString().contains(".corrupt-")), "corruption retained"); }
        write(file, "valid-three");
        require(Files.readString(AtomicFileStore.backup(file)).equals("valid-one"), "recovery preserves valid backup");
        write(file, "future-schema");
        try {
            AtomicFileStore.read(file, PerformanceSafetyCheck::decode);
            throw new AssertionError("unsupported format expected");
        } catch (AtomicFileStore.UnsupportedFormatException expected) {
            require(Files.readString(file).equals("future-schema"), "future schema never downgraded");
        }
        Path ocean = AtomicFileStore.dimensionFile(directory, "islands", "sixty_seconds", "ocean");
        Path main = AtomicFileStore.dimensionFile(directory, "islands", "minecraft", "overworld");
        require(!ocean.equals(main), "island dimensions have independent files");
        require(!AtomicFileStore.dimensionFile(directory, "islands", "test", "a/b").equals(
                AtomicFileStore.dimensionFile(directory, "islands", "test", "a_b")), "dimension paths cannot collide at slashes");
    }
    private static void checkJson(Path directory) throws Exception {
        Path file = directory.resolve("settings.json");
        var gson = new Gson();
        JsonObject first = new JsonObject(); first.addProperty("setting", 1);
        JsonObject second = new JsonObject(); second.addProperty("setting", 2);
        JsonFileStore.write(gson, file, first);
        JsonFileStore.write(gson, file, second);
        Files.writeString(file, "{}");
        var restored = JsonFileStore.read(gson, file, JsonObject.class, v -> v.has("setting"));
        require(restored.get("setting").getAsInt() == 1, "valid JSON with missing fields recovers backup");
        JsonFileStore.write(gson, file, second);
        try (var channel = Files.newByteChannel(file, StandardOpenOption.WRITE)) {
            channel.position(17L * 1024 * 1024); channel.write(java.nio.ByteBuffer.wrap(new byte[]{1}));
        }
        restored = JsonFileStore.read(gson, file, JsonObject.class, v -> v.has("setting"));
        require(restored.get("setting").getAsInt() == 1, "oversized JSON rejected before parsing");
    }
    private static void checkQueue(Path directory) throws Exception {
        Path file = directory.resolve("queued.dat");
        var gate = new CountDownLatch(1);
        var started = new CountDownLatch(1);
        var writes = new AtomicInteger();
        var first = SaveIoQueue.submit(file, () -> {
            started.countDown();
            if (!gate.await(3, TimeUnit.SECONDS)) throw new AssertionError("writer gate timed out");
            write(file, "valid-zero"); writes.incrementAndGet();
        });
        require(started.await(2, TimeUnit.SECONDS), "writer started");
        CompletableFuture<Void> latest = null;
        for (int i = 1; i <= 1000; i++) {
            int version = i;
            latest = SaveIoQueue.submit(file, () -> { write(file, "valid-" + version); writes.incrementAndGet(); });
        }
        require(SaveIoQueue.status().pendingFiles() == 1, "pending snapshots coalesced");
        require(!SaveIoQueue.flush(Duration.ofMillis(20)), "flush has a bounded wait");
        gate.countDown();
        SaveIoQueue.await(first, Duration.ofSeconds(3));
        SaveIoQueue.await(latest, Duration.ofSeconds(3));
        require(writes.get() == 2 && Files.readString(file).equals("valid-1000"), "only latest pending snapshot written");
        var failed = SaveIoQueue.submit(file, () -> { throw new IOException("injected IO error"); });
        try { SaveIoQueue.await(failed, Duration.ofSeconds(3)); throw new AssertionError("IO error expected"); }
        catch (ExecutionException expected) { require(expected.getCause() instanceof IOException, "write errors surfaced"); }
        SaveIoQueue.await(SaveIoQueue.submit(file, () -> write(file, "valid-after-error")), Duration.ofSeconds(3));
        var deleteGate = new CountDownLatch(1);
        var deleteStarted = new CountDownLatch(1);
        SaveIoQueue.submit(file, () -> {
            deleteStarted.countDown();
            if (!deleteGate.await(3, TimeUnit.SECONDS)) throw new AssertionError("delete test timed out");
            write(file, "valid-before-delete");
        });
        require(deleteStarted.await(2, TimeUnit.SECONDS), "inflight save active before delete");
        var deletion = SaveIoQueue.submit(file, () -> AtomicFileStore.delete(file));
        deleteGate.countDown();
        SaveIoQueue.await(deletion, Duration.ofSeconds(3));
        require(!AtomicFileStore.exists(file), "serialized delete cannot resurrect old save");
        Path otherWorld = directory.resolve("other-world.dat");
        SaveIoQueue.await(SaveIoQueue.submit(otherWorld, () -> write(otherWorld, "valid-world-two")), Duration.ofSeconds(3));
        require(!AtomicFileStore.exists(file) && Files.exists(otherWorld), "world paths isolated");
    }
    private static void checkSingleFlight() throws Exception {
        var single = new InlineSingleFlight<String, Integer>();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            var both = new CountDownLatch(2);
            Callable<Integer> left = () -> single.compute("a", () -> {
                both.countDown(); await(both);
                return single.compute("b", () -> 7);
            });
            Callable<Integer> right = () -> single.compute("b", () -> {
                both.countDown(); await(both);
                return single.compute("a", () -> 9);
            });
            var a = pool.submit(left); var b = pool.submit(right);
            require(a.get(3, TimeUnit.SECONDS) == 7 && b.get(3, TimeUnit.SECONDS) == 9, "saturated pool and nested queries progress");
            Thread caller = Thread.currentThread();
            require(single.compute("inline", () -> Thread.currentThread() == caller ? 1 : 0) == 1, "cold work stays on caller");
            try { single.compute("error", () -> { throw new IllegalArgumentException("injected"); }); }
            catch (IllegalArgumentException expected) { require(true, "original error propagated"); }
            require(single.compute("error", () -> 3) == 3, "failed flight removed");
        } finally { pool.shutdownNow(); }
    }
    private static void await(CountDownLatch latch) {
        try { if (!latch.await(2, TimeUnit.SECONDS)) throw new AssertionError("concurrent test timed out"); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new RuntimeException(e); }
    }
}
