package net.exmo.sixty_seconds.util;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.file.*;

/** Crash-resistant replacement with one previous generation. Callers serialize access per file. */
public final class AtomicFileStore {
    private AtomicFileStore() {}
    @FunctionalInterface public interface Encoder { void write(OutputStream out) throws IOException; }
    @FunctionalInterface public interface Decoder<T> { T read(Path file) throws IOException; }
    public static final class UnsupportedFormatException extends IOException {
        public UnsupportedFormatException(String message) { super(message); }
    }
    public static Path backup(Path file) { return file.resolveSibling(file.getFileName() + ".bak"); }
    public static Path dimensionFile(Path root, String directory, String namespace, String dimensionPath) {
        Path parent = root.toAbsolutePath().normalize().resolve(directory).normalize();
        Path result = parent.resolve(namespace).resolve(dimensionPath.replace("/", "%2F") + ".json").normalize();
        if (!result.startsWith(parent)) throw new IllegalArgumentException("Dimension path escapes save directory");
        return result;
    }
    public static boolean exists(Path file) { return Files.isRegularFile(file) || Files.isRegularFile(backup(file)); }

    public static void write(Path file, Encoder encoder) throws IOException {
        file = file.toAbsolutePath().normalize();
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), file.getFileName() + ".", ".tmp");
        try {
            try (OutputStream out = Files.newOutputStream(temp)) { encoder.write(out); }
            force(temp);
            if (Files.isRegularFile(file)) {
                Path previous = Files.createTempFile(file.getParent(), file.getFileName() + ".", ".bak.tmp");
                try {
                    Files.copy(file, previous, StandardCopyOption.REPLACE_EXISTING);
                    force(previous);
                    replace(previous, backup(file));
                } finally { Files.deleteIfExists(previous); }
            }
            replace(temp, file);
        } finally { Files.deleteIfExists(temp); }
    }

    private static void force(Path file) throws IOException {
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.WRITE)) { channel.force(true); }
    }
    private static void replace(Path source, Path dest) throws IOException {
        try { Files.move(source, dest, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
        catch (AtomicMoveNotSupportedException e) { Files.move(source, dest, StandardCopyOption.REPLACE_EXISTING); }
    }

    /** On recovery retain the bad primary for diagnosis, keeping the valid backup intact. */
    public static <T> T read(Path file, Decoder<T> decoder) throws IOException {
        IOException failure;
        try { return decoder.read(file); }
        catch (UnsupportedFormatException e) { throw e; }
        catch (IOException e) { failure = e; }
        try {
            T recovered = decoder.read(backup(file));
            if (Files.exists(file)) {
                Path corrupt = Files.createTempFile(file.toAbsolutePath().getParent(), file.getFileName() + ".corrupt-", ".dat");
                Files.move(file, corrupt, StandardCopyOption.REPLACE_EXISTING);
            }
            System.getLogger(AtomicFileStore.class.getName()).log(System.Logger.Level.WARNING,
                    "Recovered save from backup for " + file, failure);
            return recovered;
        } catch (IOException e) { failure.addSuppressed(e); throw failure; }
    }
    public static void delete(Path file) throws IOException {
        Files.deleteIfExists(file);
        Files.deleteIfExists(backup(file));
    }
}
