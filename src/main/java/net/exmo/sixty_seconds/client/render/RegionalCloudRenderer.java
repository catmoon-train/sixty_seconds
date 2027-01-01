package net.exmo.sixty_seconds.client.render;

import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.client.weather.RegionalCloudMesh;
import net.exmo.sixty_seconds.client.weather.RegionalStormMesh;
import net.exmo.sixty_seconds.client.weather.RegionalWeatherVisuals;
import net.exmo.sixty_seconds.weather.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.material.FogType;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Batched cloud and rain layers. No framebuffer, ray marching, block lookup or chunk loading. */
public final class RegionalCloudRenderer {
    private RegionalCloudRenderer() {}
    private static final RenderType LAYER=RenderType.entityTranslucent(SixtySeconds.id("textures/environment/regional_clouds.png"),false);
    private static final RenderType RAIN=RenderType.entityTranslucent(SixtySeconds.id("textures/environment/regional_rain_curtain.png"),false);
    public static void render(RenderLevelStageEvent event) {
        var mc=Minecraft.getInstance();
        if(mc.level==null || !WeatherVisualConfig.REGIONAL_ENABLED.get() || !WeatherVisualConfig.REGIONAL_CLOUDS.get()
                || ClientWeatherState.hasPriorityWeather() || event.getCamera().getFluidInCamera()!=FogType.NONE) return;
        var camera=event.getCamera().getPosition();var poses=event.getPoseStack();
        var buffers=mc.renderBuffers().bufferSource();VertexConsumer out=null;
        int maximum=mc.options.particles().get()==ParticleStatus.MINIMAL?0:WeatherVisualConfig.CLOUD_QUALITY.get();
        double reach=WeatherVisualConfig.CLOUD_DISTANCE.get();
        float partial=mc.isPaused()?0:RegionalWeatherClient.animationPartial(event.getPartialTick().getGameTimeDeltaPartialTick(true));
        for(var region:RegionalWeatherClient.regions()) {
            if(region.suppressed()) continue;
            float intensity=RegionalCloudMesh.appearance(region);if(intensity<=.001F) continue;
            double distance=Math.sqrt(region.distanceSquared(camera.x,camera.z));
            double edgeDistance=Math.max(0,distance-region.radius());
            if(edgeDistance>reach || Math.abs(camera.y-region.y())>256) continue;
            float fade=(float)Math.clamp((reach-edgeDistance)/128,0,1);
            if(fade<=0) continue;
            var mesh=RegionalCloudMesh.get(region,RegionalCloudMesh.quality(maximum,distance));
            var palette=RegionalWeatherVisuals.get(region.type()).theme();
            float red=.26F+palette.skyR*.48F,green=.26F+palette.skyG*.48F,blue=.28F+palette.skyB*.48F;
            float alpha=intensity*fade*(switch(region.type()) {
                case DEAD_CALM,BIOLUMINESCENCE->.28F;case SEA_FOG,GEOTHERMAL_STEAM->.52F;default->.82F;
            });
            double motion=region.age()>=region.warning()?partial:0;
            poses.pushPose();poses.translate(region.x()+region.vx()*motion-camera.x,region.y()-camera.y,region.z()+region.vz()*motion-camera.z);
            if(region.type()==RegionalWeatherType.CYCLONE) poses.mulPose(Axis.YP.rotation((float)-CycloneWeatherField.rotation(region,partial)));
            var matrix=poses.last().pose();if(out==null) out=buffers.getBuffer(LAYER);
            for(var vertex:mesh.vertices()) out.addVertex(matrix,vertex.x(),vertex.y(),vertex.z())
                    .setColor(red*vertex.shade(),green*vertex.shade(),blue*vertex.shade(),alpha*vertex.alpha())
                    .setUv(vertex.u(),vertex.v()).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xe000e0).setNormal(0,1,0);
            poses.popPose();
        }
        if(out!=null) RegionalWeatherRenderDistance.flush(buffers,LAYER,reach);
        renderRain(event,maximum,reach,partial);
    }
    private static void renderRain(RenderLevelStageEvent event,int maximum,double reach,float partial) {
        var mc=Minecraft.getInstance();if(!WeatherVisualConfig.REGIONAL_RAIN_CURTAINS.get()) return;
        var camera=event.getCamera().getPosition();var poses=event.getPoseStack();
        var buffers=mc.renderBuffers().bufferSource();VertexConsumer out=null;
        for(var region:RegionalWeatherClient.regions()) {
            if(!RegionalStormMesh.hasRain(region.type()) || region.strength()<=.001F) continue;
            double distance=Math.sqrt(region.distanceSquared(camera.x,camera.z));
            double edge=Math.max(0,distance-region.radius());
            if(edge>=reach || Math.abs(camera.y-region.y())>256) continue;
            float alpha=region.strength()*(float)Math.clamp((reach-edge)/128,0,1);
            var rain=RegionalStormMesh.rain(region,RegionalCloudMesh.quality(maximum,distance));
            double motion=region.age()>=region.warning()?partial:0;
            poses.pushPose();poses.translate(region.x()+region.vx()*motion-camera.x,region.y()-camera.y,region.z()+region.vz()*motion-camera.z);
            if(region.type()==RegionalWeatherType.CYCLONE) poses.mulPose(Axis.YP.rotation((float)-CycloneWeatherField.rotation(region,partial)));
            var matrix=poses.last().pose();if(out==null) out=buffers.getBuffer(RAIN);
            float scroll=-((region.age()+partial)%80)/80F;
            for(var v:rain) out.addVertex(matrix,v.x(),v.y(),v.z())
                    .setColor(.43F,.55F,.63F,alpha*v.alpha()).setUv(v.u(),v.v()+scroll)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xe000e0).setNormal(0,1,0);
            poses.popPose();
        }
        if(out!=null) RegionalWeatherRenderDistance.flush(buffers,RAIN,reach);
    }
}
