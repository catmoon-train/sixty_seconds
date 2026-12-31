package net.exmo.sixty_seconds.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.exmo.sixty_seconds.bridge.AreasWorldComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;
import net.exmo.sixty_seconds.SixtySeconds;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import net.exmo.sixty_seconds.util.AtomicFileStore;
import net.exmo.sixty_seconds.util.JsonFileStore;
import net.minecraft.server.MinecraftServer;

/**
 * 末日60秒模式配置的本地文件读写，<b>按当前列车地图分文件</b>：
 * {@code 世界存档/sixty_seconds_maps/<地图名>.json}（地图名取 {@code AreasWorldComponent.mapName}，
 * {@code GameUtils.startGame} 每次开局都会重载当前地图，故开局读到的一定是该地图自己的 60s 配置）。
 * 每张 60s 地图各存各的区域配置，切图/换图不会互相覆盖。
 * <p>
 * 兼容旧档：未加载地图（mapName 为空）或按图文件不存在时，回退读写旧的全局
 * {@code sixty_seconds_config.json}；在按图路径下保存过一次后即完成迁移。
 * 仿 {@code io.wifi.sixty_seconds.game.data.ServerMapConfig} 的 Gson 单例 + 落盘做法。
 * <p>
 * ⚠️ CCA/组件 {@code sync()} 只同步不落盘；GUI/命令改动必须走此处显式写文件才能重启不丢
 * （见 memory {@code configsync-gui-edit-not-persisted-server}）。
 */
public final class SixtySecondsConfigStore {
    /** 旧版全局配置文件名（兼容回退用）。 */
    public static final String LEGACY_FILE_NAME = "sixty_seconds_config.json";
    /** 按地图分文件的存放目录（世界存档目录下）。 */
    public static final String MAPS_DIR = "sixty_seconds_maps";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private record Cached(Path source, long modified, long size, long checkedAt, Optional<SixtySecondsConfig> value) {}
    private static final java.util.Map<MinecraftServer, java.util.Map<Path, Cached>> CACHE = new java.util.WeakHashMap<>();

    private SixtySecondsConfigStore() {
    }

    private static Path legacyPath(ServerLevel level) {
        return level.getServer().getWorldPath(LevelResource.ROOT).resolve(LEGACY_FILE_NAME);
    }

    /** 当前地图对应的配置文件；未加载地图时返回 empty（回退旧全局文件）。 */
    private static Optional<Path> mapPath(ServerLevel level) {
        String mapName = AreasWorldComponent.KEY.get(level).mapName;
        if (mapName == null || mapName.isBlank()) {
            return Optional.empty();
        }
        // 地图名可能带子目录分隔符等，统一压成安全文件名
        String safe = mapName.trim().replaceAll("[^a-zA-Z0-9\\u4e00-\\u9fff._-]", "_");
        return Optional.of(level.getServer().getWorldPath(LevelResource.ROOT)
                .resolve(MAPS_DIR).resolve(safe + ".json"));
    }

    /** 供命令/日志显示：当前实际读写的配置文件（世界存档目录内的相对路径）。 */
    public static String describe(ServerLevel level) {
        return mapPath(level)
                .map(path -> MAPS_DIR + "/" + path.getFileName())
                .orElse(LEGACY_FILE_NAME);
    }

    /** 读取配置：优先当前地图的按图文件，缺失时回退旧全局文件；都没有或损坏返回 empty。 */
    public static Optional<SixtySecondsConfig> load(ServerLevel level) {
        return cached(level, true);
    }

    private static synchronized Optional<SixtySecondsConfig> cached(ServerLevel level, boolean force) {
        Path requested = mapPath(level).orElseGet(() -> legacyPath(level));
        var cache = CACHE.computeIfAbsent(level.getServer(), k -> new java.util.LinkedHashMap<>() {
            @Override protected boolean removeEldestEntry(java.util.Map.Entry<Path, Cached> e) { return size() > 128; }
        });
        Cached previous = cache.get(requested);
        long now = System.nanoTime();
        if (!force && previous != null && now - previous.checkedAt < 1_000_000_000L) return previous.value;
        Optional<Path> perMap = mapPath(level);
        Path source = perMap.filter(AtomicFileStore::exists).orElseGet(() -> legacyPath(level));
        Path physical = Files.isRegularFile(source) ? source : AtomicFileStore.backup(source);
        long modified = -1, size = -1;
        try {
            if (Files.isRegularFile(physical)) {
                var attributes = Files.readAttributes(physical, java.nio.file.attribute.BasicFileAttributes.class);
                modified = attributes.lastModifiedTime().toMillis();
                size = attributes.size();
            }
        } catch (IOException e) {
            SixtySeconds.LOGGER.warn("[60s] Failed to stat map configuration {}", physical, e);
        }
        Optional<SixtySecondsConfig> value = !force && previous != null && source.equals(previous.source)
                && modified == previous.modified && size == previous.size ? previous.value
                : AtomicFileStore.exists(source) ? read(source) : Optional.empty();
        cache.put(requested, new Cached(source, modified, size, now, value));
        return value;
    }

    private static Optional<SixtySecondsConfig> read(Path configPath) {
        try {
            SixtySecondsConfig config = JsonFileStore.read(GSON, configPath, SixtySecondsConfig.class, value -> true);
            return Optional.ofNullable(config);
        } catch (IOException | RuntimeException e) {
            SixtySeconds.LOGGER.warn("[60s] Failed to read {}: {}", configPath.getFileName(), e.toString());
            return Optional.empty();
        }
    }

    /** 便捷别名：开局取当前配置。 */
    public static Optional<SixtySecondsConfig> current(ServerLevel level) {
        return cached(level, false);
    }

    /** 保存到当前地图的按图文件（未加载地图时写旧全局文件）。 */
    public static synchronized void save(ServerLevel level, SixtySecondsConfig config) {
        Path configPath = mapPath(level).orElseGet(() -> legacyPath(level));
        try {
            JsonFileStore.write(GSON, configPath, config);
            CACHE.remove(level.getServer());
            for (ServerLevel candidate : level.getServer().getAllLevels()) net.exmo.sixty_seconds.logic.EncounterState.invalidate(candidate);
            SixtySeconds.LOGGER.info("[60s] Config saved: {}", describe(level));
        } catch (IOException e) {
            SixtySeconds.LOGGER.warn("[60s] Failed to write {}: {}", configPath.getFileName(), e.toString());
        }
    }
}
