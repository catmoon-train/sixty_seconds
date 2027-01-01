package net.exmo.sixty_seconds.client.weather;

import net.exmo.sixty_seconds.weather.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.*;

/** One fading weather loop, using existing non-musical game sounds. */
public final class RegionalWeatherAmbience extends AbstractTickableSoundInstance {
    private static RegionalWeatherAmbience playing;
    private final int region;
    private RegionalWeatherAmbience(RegionalWeatherRegion r,SoundEvent sound) {
        super(sound,SoundSource.WEATHER,SoundInstance.createUnseededRandom());
        region=r.id();looping=true;delay=0;relative=true;attenuation=Attenuation.NONE;volume=0;pitch=.7F;
    }
    public static void update(Minecraft mc) {
        var r=RegionalWeatherClient.current();
        if(r==null || !ClientWeatherState.usingRegional() || !WeatherVisualConfig.REGIONAL_ENABLED.get()) return;
        SoundEvent sound=switch(r.type()) {
            case WATERSPOUT,GALE,SQUALL_LINE,WHIRLPOOL,CYCLONE->SoundEvents.ELYTRA_FLYING;
            case RAINSTORM,HAIL,THUNDERZONE,REEF_BREAKERS->SoundEvents.WEATHER_RAIN;
            default->null;
        };
        if(sound!=null && (playing==null || playing.isStopped() || playing.region!=r.id())) {
            if(playing!=null) playing.stop();playing=new RegionalWeatherAmbience(r,sound);mc.getSoundManager().play(playing);
        }
    }
    @Override public void tick() {
        var r=RegionalWeatherClient.current();
        boolean active=Minecraft.getInstance().level!=null && r!=null && r.id()==region && ClientWeatherState.usingRegional() && WeatherVisualConfig.REGIONAL_ENABLED.get();
        float target=active?Math.min(1,RegionalWeatherClient.strength())*(r.sheltered()?.15F:.6F):0;
        volume+=(target-volume)*.10F;if(!active && volume<.005) stop();
    }
}
