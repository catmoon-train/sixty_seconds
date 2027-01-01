package net.exmo.sixty_seconds.client.weather;

import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.weather.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.*;

/** 局部空气雾与简洁天气提示；不修改水下雾、失明或客户端亮度。 */
@EventBusSubscriber(modid=SixtySeconds.MOD_ID,value=Dist.CLIENT)
public final class OceanWeatherRenderEffects {
    private OceanWeatherRenderEffects() {}
    private static long lastEcho=-1;
    @SubscribeEvent public static void echoSound(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        var mc=Minecraft.getInstance();var weather=OceanWeatherClient.current();
        if(mc.level==null || mc.player==null || weather==null || !weather.profile().equals("echo_rain") || OceanWeatherClient.strength()<=0) {lastEcho=-1;return;}
        long now=OceanWeatherClient.signalClock();if(now==lastEcho) return;lastEcho=now;
        float volume=WeatherVisualConfig.ECHO_VOLUME.get().floatValue();
        if(volume<=0 || weather.realSource()<0 || weather.realSource()>2) return;
        for(int n=0;n<3;n++) if(net.exmo.sixty_seconds.logic.OceanSignalPattern.starts(now,n==weather.realSource())) {
            double x=weather.x()+(n==0?0:n==1?14:-18),z=weather.z()+(n==0?0:n==1?12:20);
            mc.level.playLocalSound(x,weather.y()+2,z,net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BELL.value(),net.minecraft.sounds.SoundSource.AMBIENT,volume,n==weather.realSource()?1F:.8F,false);
        }
    }
    private static float strength(Camera camera) {
        var client=Minecraft.getInstance();
        if(!WeatherVisualConfig.SKY_TINT_ENABLED.get() || client.player==null || camera.getFluidInCamera()!=FogType.NONE
                || client.player.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)
                || client.player.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS)) return 0;
        var pos=camera.getPosition();
        if(ClientWeatherState.usingRegional()) {
            var r=RegionalWeatherClient.current();
            return !WeatherVisualConfig.REGIONAL_ENABLED.get() || r==null?0:Math.min(r.visualAt(pos.x,pos.y,pos.z),RegionalWeatherClient.strength())
                    *WeatherVisualConfig.SKY_TINT_STRENGTH.get().floatValue()*(r.sheltered()?.15F:1);
        }
        float at=OceanWeatherClient.regionStrength(pos.x,pos.y,pos.z);
        var packet=OceanWeatherClient.current();
        return Math.min(at,OceanWeatherClient.strength())*(float)WeatherVisualConfig.SKY_TINT_STRENGTH.get().doubleValue()
                *(packet!=null && packet.sheltered()?.15F:1);
    }
    @SubscribeEvent public static void fogColor(ViewportEvent.ComputeFogColor event) {
        var profile=RegionalWeatherVisuals.currentAtmosphere();if(profile==null) return;
        float t=strength(event.getCamera())*profile.fogMix();if(t<=0) return;
        var theme=profile.theme();
        event.setRed(Mth.lerp(t,event.getRed(),theme.skyR));
        event.setGreen(Mth.lerp(t,event.getGreen(),theme.skyG));
        event.setBlue(Mth.lerp(t,event.getBlue(),theme.skyB));
    }
    @SubscribeEvent public static void fogDistance(ViewportEvent.RenderFog event) {
        var profile=RegionalWeatherVisuals.currentAtmosphere();
        if(profile==null || event.getMode()!=FogRenderer.FogMode.FOG_TERRAIN || event.getType()!=FogType.NONE) return;
        float t=strength(event.getCamera());if(t<=0) return;
        event.setFarPlaneDistance(Mth.lerp(t,event.getFarPlaneDistance(),Math.min(event.getFarPlaneDistance(),profile.fogEnd())));
        event.setNearPlaneDistance(Mth.lerp(t,event.getNearPlaneDistance(),Math.min(event.getNearPlaneDistance(),profile.fogStart())));
        event.setCanceled(true);
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post event) {
        var client=Minecraft.getInstance();var packet=OceanWeatherClient.current();
        if(ClientWeatherState.usingRegional()) {regionalHud(event);return;}
        if(packet==null || client.player==null || client.screen!=null || client.options.hideGui || !ClientWeatherState.usingLocal()) return;
        var g=event.getGuiGraphics();int width=Math.min(260,g.guiWidth()-24),x=g.guiWidth()-width-8,y=9;
        var title=Component.translatable("sea.weather.hud",Component.translatable("sea.weather."+packet.profile()),(OceanWeatherClient.remaining()+19)/20);
        var advice=packet.sheltered()?Component.translatable("sea.weather.hud.sheltered"):
                Component.translatable("sea.weather."+packet.profile()+".advice");
        var lines=client.font.split(advice,width-16);int count=Math.min(3,lines.size());
        g.fill(x,y,x+width,y+23+count*11,0xb0182931);
        g.drawString(client.font,title,x+8,y+6,0xffd4e7d4);
        for(int i=0;i<count;i++) g.drawString(client.font,lines.get(i),x+8,y+20+i*11,0xffbdcdd0);
    }
    private static void regionalHud(RenderGuiEvent.Post event) {
        var client=Minecraft.getInstance();var r=RegionalWeatherClient.current();
        if(r==null || client.player==null || client.screen!=null || client.options.hideGui) return;
        var g=event.getGuiGraphics();int width=Math.min(270,g.guiWidth()-24),x=g.guiWidth()-width-8,y=9;
        var advice=Component.translatable(r.sheltered()?"sea.weather.hud.sheltered":"sea.weather."+r.type().key+".advice");
        var lines=client.font.split(advice,width-16);int count=Math.min(3,lines.size());
        g.fill(x,y,x+width,y+37+count*11,0xc010202b);
        g.drawString(client.font,Component.translatable("sea.regional.hud",Component.translatable("sea.weather."+r.type().key),(r.remaining()+19)/20),x+8,y+6,0xffd4e7e8);
        var wind=r.windAt(client.player.getX(),client.player.getZ());
        g.drawString(client.font,Component.translatable("sea.regional.wind",Math.floorMod((int)Math.toDegrees(Math.atan2(wind.z,wind.x))+90,360)),x+8,y+19,0xff91bcc5);
        for(int i=0;i<count;i++) g.drawString(client.font,lines.get(i),x+8,y+33+i*11,0xffbdcdd0);
    }
}
