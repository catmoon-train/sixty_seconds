package net.exmo.sixty_seconds.logic;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.ServerLevelData;

/** Save the previous cycle and release only the rain timer that this event still owns. */
final class OceanWorldRain {
    private OceanWorldRain() {}
    static void begin(ServerLevel level, CompoundTag saved, long remaining, boolean thunder) {
        if (!(level.getLevelData() instanceof ServerLevelData data)) return;
        saved.putBoolean("rainOwned",true);
        saved.putBoolean("previousRain",data.isRaining());
        saved.putBoolean("previousThunder",data.isThundering());
        saved.putInt("previousRainTime",data.getRainTime());
        saved.putInt("previousThunderTime",data.getThunderTime());
        saved.putInt("previousClearTime",data.getClearWeatherTime());
        resume(level,saved,remaining,thunder);
    }
    static boolean matches(CompoundTag saved,long now,int rainTime,boolean rain,boolean thunder) {
        return saved.getBoolean("rainOwned") && rain && thunder==saved.getBoolean("ownedThunder")
                && Math.abs(now+rainTime-saved.getLong("rainDeadline"))<=3;
    }
    static void resume(ServerLevel level,CompoundTag saved,long remaining,boolean thunder) {
        int duration=(int)Math.max(1,Math.min(12000,remaining))+40;
        saved.putBoolean("ownedThunder",thunder);
        saved.putLong("rainDeadline",level.getGameTime()+duration);
        level.setWeatherParameters(0,duration,true,thunder);
    }
    static void observe(ServerLevel level,CompoundTag saved) {
        if(saved.getBoolean("rainOwned") && level.getLevelData() instanceof ServerLevelData data
                && !matches(saved,level.getGameTime(),data.getRainTime(),data.isRaining(),data.isThundering()))
            saved.putBoolean("rainOwned",false);
    }
    static void release(ServerLevel level,CompoundTag saved) {
        observe(level,saved);
        if(saved.getBoolean("rainOwned") && level.getLevelData() instanceof ServerLevelData data) {
            level.setWeatherParameters(saved.getInt("previousClearTime"),saved.getInt("previousRainTime"),
                    saved.getBoolean("previousRain"),saved.getBoolean("previousThunder"));
            data.setThunderTime(saved.getInt("previousThunderTime"));
        }
        saved.putBoolean("rainOwned",false);
    }
}
