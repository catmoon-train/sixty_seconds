package net.exmo.sixty_seconds.client.weather;

import net.exmo.sixty_seconds.registry.ModParticles;
import net.exmo.sixty_seconds.weather.*;
import java.util.*;

/** 十套独立视觉主题；粒子、天空、雾和预览导出共用此表。 */
public final class OceanWeatherVisuals {
    public enum Motion { SALT, GLOW, VAPOR, METAL, STATIC, RIME, FOAM, DARK, ECHO, STEAM }
    public record Profile(String key,WeatherTheme theme,Motion motion,float minY,float height,
                          float fogStart,float fogEnd,float fogMix,boolean emissive) {}
    private static final Map<String,Profile> PROFILES=new LinkedHashMap<>();
    static {
        put("salt_squall",Motion.SALT, .88F,.94F,.91F,.65F,.13F,.012F,11,.30F,-.08F,.09F,.11F,28,46,
                .57F,.69F,.68F,.28F, .3F,7, 10,68,.36F,false);
        put("phosphor_fog",Motion.GLOW, .32F,.96F,.76F,.70F,.10F,0,7,.015F,.014F,.012F,.025F,52,90,
                .12F,.32F,.33F,.20F, .2F,3.8F, 16,82,.30F,true);
        put("oil_vapor",Motion.VAPOR, .68F,.62F,.41F,.28F,.75F,-.001F,5,.024F,.01F,.014F,.035F,56,90,
                .38F,.37F,.25F,.28F, .2F,4.5F, 12,60,.38F,false);
        put("ferro_magnetic_squall",Motion.METAL, .65F,.78F,.90F,.72F,.12F,0,9,.23F,-.018F,-.10F,.10F,30,52,
                .25F,.33F,.44F,.32F, 1,8, 14,72,.35F,false);
        put("static_sea_fog",Motion.STATIC, .65F,.77F,1F,.64F,.18F,0,6,.02F,.006F,.025F,.045F,24,46,
                .34F,.40F,.53F,.30F, .8F,6, 12,60,.40F,true);
        put("rime_sea_fog",Motion.RIME, .77F,.91F,1F,.72F,.20F,.006F,9,.08F,-.025F,.035F,.06F,42,72,
                .59F,.72F,.80F,.29F, 1,8, 12,64,.38F,false);
        put("countercurrent_gust",Motion.FOAM, .78F,.96F,.94F,.58F,.28F,.001F,10,-.32F,.008F,.13F,.09F,26,44,
                .25F,.51F,.55F,.25F, .1F,1.6F, 16,88,.22F,false);
        put("blackout_dome",Motion.DARK, .48F,.53F,.65F,.34F,.35F,0,6,.02F,.012F,.03F,.06F,50,84,
                .09F,.12F,.20F,.48F, .5F,8, 16,64,.42F,false);
        put("echo_rain",Motion.ECHO, .49F,.85F,.96F,.62F,.22F,.006F,10,.025F,-.32F,.025F,.04F,30,46,
                .23F,.41F,.51F,.27F, 4,10, 16,84,.25F,true);
        put("brine_steam_veil",Motion.STEAM, .91F,.88F,.72F,.27F,.85F,-.002F,6,.025F,.045F,.02F,.035F,48,80,
                .65F,.62F,.46F,.29F, .2F,4, 12,64,.36F,false);
    }
    private OceanWeatherVisuals() {}
    private static void put(String key,Motion motion,float r,float g,float b,float alpha,float size,float gravity,int density,
                            float vx,float vy,float vz,float jitter,int minLife,int maxLife,float sr,float sg,float sb,float sa,
                            float minY,float height,float fogStart,float fogEnd,float fogMix,boolean emissive) {
        var theme=new WeatherTheme(r,g,b,alpha,size,gravity,ModParticles.OCEAN_WEATHER.get(key),density,vx,vy,vz,jitter,minLife,maxLife,sr,sg,sb,sa);
        PROFILES.put(key,new Profile(key,theme,motion,minY,height,fogStart,fogEnd,fogMix,emissive));
    }
    public static Profile get(String key) {return PROFILES.get(key);}
    public static Collection<Profile> all() {return Collections.unmodifiableCollection(PROFILES.values());}
    public static Profile current() {
        var packet=OceanWeatherClient.current();
        return ClientWeatherState.usingLocal() && packet!=null?get(packet.profile()):null;
    }
}
