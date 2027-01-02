package net.exmo.sixty_seconds.client.weather;

import net.exmo.sixty_seconds.registry.ModParticles;
import net.exmo.sixty_seconds.weather.*;
import java.util.*;

/** Original regional palettes. Reuses the existing fog/sky pipeline, without enlarging its budgets. */
public final class RegionalWeatherVisuals {
    private static final Map<RegionalWeatherType,OceanWeatherVisuals.Profile> PROFILES=new EnumMap<>(RegionalWeatherType.class);
    static {
        put(RegionalWeatherType.WATERSPOUT,.52F,.68F,.73F,.48F,1.0F,16,.11F,.19F,.24F,.42F,16,96);
        put(RegionalWeatherType.CYCLONE,.54F,.66F,.74F,.76F,.20F,24,.10F,.16F,.22F,.55F,12,88);
        put(RegionalWeatherType.GALE,.70F,.83F,.87F,.58F,.20F,20,.24F,.32F,.38F,.34F,24,112);
        put(RegionalWeatherType.RAINSTORM,.60F,.73F,.83F,.65F,.15F,24,.21F,.28F,.36F,.45F,24,96);
        put(RegionalWeatherType.HAIL,.80F,.92F,1F,.80F,.23F,18,.32F,.42F,.52F,.35F,24,96);
        put(RegionalWeatherType.THUNDERZONE,.62F,.71F,.89F,.65F,.16F,18,.10F,.15F,.24F,.48F,24,104);
        put(RegionalWeatherType.SEA_FOG,.74F,.83F,.85F,.25F,2.6F,10,.62F,.71F,.73F,.23F,16,64);
        put(RegionalWeatherType.WHIRLPOOL,.34F,.72F,.79F,.60F,.38F,16,.13F,.26F,.33F,.27F,24,112);
        put(RegionalWeatherType.SQUALL_LINE,.66F,.80F,.84F,.68F,.18F,24,.19F,.27F,.30F,.40F,16,80);
        put(RegionalWeatherType.DEAD_CALM,.78F,.87F,.87F,.16F,1.8F,3,.51F,.65F,.67F,.10F,32,160);
        put(RegionalWeatherType.DRIFT_ICE,.78F,.91F,1F,.70F,.22F,12,.51F,.65F,.74F,.24F,24,96);
        put(RegionalWeatherType.REEF_BREAKERS,.75F,.96F,.94F,.60F,.65F,18,.24F,.45F,.48F,.22F,24,112);
        put(RegionalWeatherType.GEOTHERMAL_STEAM,.91F,.84F,.65F,.30F,2.7F,12,.62F,.57F,.44F,.25F,32,80);
        put(RegionalWeatherType.ASHFALL,.65F,.64F,.61F,.62F,.18F,16,.42F,.39F,.32F,.35F,24,96);
        put(RegionalWeatherType.BIOLUMINESCENCE,.22F,1F,.82F,.68F,.24F,10,.06F,.23F,.28F,.08F,48,192);
    }
    private RegionalWeatherVisuals() {}
    private static void put(RegionalWeatherType type,float r,float g,float b,float alpha,float size,int density,float sr,float sg,float sb,float sa,float start,float end) {
        var t=new WeatherTheme(r,g,b,alpha,size,0,ModParticles.REGIONAL_WEATHER.get(type.key),density,0,0,0,.02F,28,64,sr,sg,sb,sa);
        PROFILES.put(type,new OceanWeatherVisuals.Profile(type.key,t,OceanWeatherVisuals.Motion.FOAM,0,8,start,end,.40F,type==RegionalWeatherType.BIOLUMINESCENCE));
    }
    public static OceanWeatherVisuals.Profile get(RegionalWeatherType type) {return PROFILES.get(type);}
    public static OceanWeatherVisuals.Profile current() {var r=RegionalWeatherClient.current();return ClientWeatherState.usingRegional() && r!=null?get(r.type()):null;}
    public static OceanWeatherVisuals.Profile currentAtmosphere() {var event=OceanWeatherVisuals.current();return event!=null?event:current();}
}
