package net.exmo.sixty_seconds.weather;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class RegionalWeatherConfig {
    private RegionalWeatherConfig() {}
    private static final ModConfigSpec.Builder B=new ModConfigSpec.Builder();
    public static final ModConfigSpec.BooleanValue ENABLED=B.define("regionalWeatherEnabled",true);
    public static final ModConfigSpec.DoubleValue DAILY_CAP=B.defineInRange("regionalWeatherDailyCap",.30,0,.30);
    public static final ModConfigSpec.DoubleValue MAX_DAYS=B.defineInRange("regionalWeatherMaxDays",2,.1,2);
    public static final ModConfigSpec SPEC=B.build();
}
