package net.exmo.sixty_seconds.mixin;

import mcjty.lostcities.api.LostChunkCharacteristics;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.varia.TimedCache;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import net.exmo.sixty_seconds.util.InlineSingleFlight;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;


/**
 * 把 BuildingInfo 的三个 memoization 入口从“全局维度锁串行”改造为
 * 按坐标合并冷计算，由当前区块生成线程直接执行，避免向同一线程池提交后阻塞等待。
 */
@Mixin(value = BuildingInfo.class, remap = false, priority = 800)
public abstract class LostCityBuildingInfoParallelMixin {

    @Shadow @Final private static TimedCache<ChunkCoord, BuildingInfo> BUILDING_INFO_MAP;
    @Shadow @Final private static TimedCache<ChunkCoord, LostChunkCharacteristics> CITY_INFO_MAP;
    @Shadow @Final private static TimedCache<ChunkCoord, Integer> CITY_LEVEL_CACHE;

    @Shadow
    private static LostChunkCharacteristics getChunkCharacteristicsLocked(ChunkCoord coord, IDimensionInfo provider) {
        throw new AssertionError();
    }

    @Shadow
    private static int getCityLevelLocked(ChunkCoord key, IDimensionInfo provider) {
        throw new AssertionError();
    }

    @Unique
    private static final InlineSingleFlight<ChunkCoord, LostChunkCharacteristics> SS_CHARS_FLIGHT =
            new InlineSingleFlight<>();

    @Unique
    private static final InlineSingleFlight<ChunkCoord, Integer> SS_LEVEL_FLIGHT =
            new InlineSingleFlight<>();

    @Unique
    private static final InlineSingleFlight<ChunkCoord, BuildingInfo> SS_INFO_FLIGHT =
            new InlineSingleFlight<>();

    @Overwrite
    public static LostChunkCharacteristics getChunkCharacteristics(ChunkCoord coord, IDimensionInfo provider) {
        if (provider == null || provider.getWorld() == null) {
            return getChunkCharacteristicsLocked(coord, provider);
        }
        LostChunkCharacteristics cached = CITY_INFO_MAP.get(coord);
        if (cached != null) {
            return cached;
        }
        return SS_CHARS_FLIGHT.compute(coord, () -> getChunkCharacteristicsLocked(coord, provider));
    }

    @Overwrite
    public static int getCityLevel(ChunkCoord key, IDimensionInfo provider) {
        if (provider == null || provider.getWorld() == null) {
            return getCityLevelLocked(key, provider);
        }
        Integer cached = CITY_LEVEL_CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        return SS_LEVEL_FLIGHT.compute(key, () -> getCityLevelLocked(key, provider));
    }

    @Overwrite
    public static BuildingInfo getBuildingInfo(ChunkCoord key, IDimensionInfo provider) {
        if (provider == null || provider.getWorld() == null) {
            return ss$createAndCache(key, provider);
        }
        BuildingInfo cached = BUILDING_INFO_MAP.get(key);
        if (cached != null) {
            return cached;
        }
        return SS_INFO_FLIGHT.compute(key, () -> ss$createAndCache(key, provider));
    }

    /** 与 Lost Cities 的 cleanCache 同步：清空在途单飞表，防止跨维度残留。 */
    @Inject(method = "cleanCache", at = @At("RETURN"), remap = false)
    private static void ss$clearFlights(CallbackInfo ci) {
        SS_CHARS_FLIGHT.clear();
        SS_LEVEL_FLIGHT.clear();
        SS_INFO_FLIGHT.clear();
    }

    /** 复刻原版语义：仅当结构规避结果已知（区块数据已就绪）时才把实例放入缓存。 */
    @Unique
    private static BuildingInfo ss$createAndCache(ChunkCoord key, IDimensionInfo provider) {
        BuildingInfo info = BuildingInfoInvoker.ss$createBuildingInfo(key, provider);
        if (((BuildingInfoInvoker) (Object) info).ss$getStructureAvoidance().isKnown()) {
            BUILDING_INFO_MAP.put(key, info);
        }
        return info;
    }

}
