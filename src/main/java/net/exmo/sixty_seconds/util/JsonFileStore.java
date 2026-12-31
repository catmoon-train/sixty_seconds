package net.exmo.sixty_seconds.util;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.function.Predicate;

/** Bounded JSON loading with previous-generation recovery for world configuration files. */
public final class JsonFileStore {
    private JsonFileStore() {}
    public static <T> T read(Gson gson, Path path, Class<T> type, Predicate<T> valid) throws IOException {
        return AtomicFileStore.read(path, file -> {
            if (Files.size(file) > 16L * 1024 * 1024) throw new IOException("JSON file exceeds 16 MiB " + file);
            try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                T value = gson.fromJson(reader, type);
                if (value == null || !valid.test(value)) throw new IOException("Invalid JSON data " + file);
                return value;
            } catch (RuntimeException e) { throw new IOException("Invalid JSON " + file, e); }
        });
    }
    public static void write(Gson gson, Path path, Object value) throws IOException {
        byte[] bytes = gson.toJson(value).getBytes(StandardCharsets.UTF_8);
        AtomicFileStore.write(path, out -> out.write(bytes));
    }
}
