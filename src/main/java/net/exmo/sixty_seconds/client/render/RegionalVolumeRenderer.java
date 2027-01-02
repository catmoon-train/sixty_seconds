package net.exmo.sixty_seconds.client.render;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.blaze3d.platform.TextureUtil;
import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.client.weather.*;
import net.exmo.sixty_seconds.weather.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import java.io.IOException;
import java.util.*;

/** Bounded, depth-clipped regional volumes, rendered at half resolution and composited once. */
@EventBusSubscriber(modid=SixtySeconds.MOD_ID,bus=EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class RegionalVolumeRenderer {
    private static ShaderInstance volume,composite;
    private static TextureTarget target;
    private static int depthTexture=-1,depthWidth,depthHeight;
    private RegionalVolumeRenderer() {}
    @SubscribeEvent public static void shaders(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(),SixtySeconds.id("regional_volume"),DefaultVertexFormat.POSITION),s->volume=s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(),SixtySeconds.id("regional_volume_composite"),DefaultVertexFormat.POSITION),s->composite=s);
    }
    public static void reset() {
        if(target!=null) {target.destroyBuffers();target=null;}
        if(depthTexture!=-1) {TextureUtil.releaseTextureId(depthTexture);depthTexture=-1;depthWidth=depthHeight=0;}
    }
    public static void render(RenderLevelStageEvent event) {
        var mc=Minecraft.getInstance();
        if(mc.level==null || volume==null || composite==null || !WeatherVisualConfig.REGIONAL_ENABLED.get()
                || (!WeatherVisualConfig.REGIONAL_CLOUDS.get() && !WeatherVisualConfig.REGIONAL_SURFACES.get()) || ClientWeatherState.hasPriorityWeather()
                || event.getCamera().getFluidInCamera()!=FogType.NONE) return;
        var camera=event.getCamera().getPosition();
        double reach=WeatherVisualConfig.CLOUD_DISTANCE.get();
        var visible=new ArrayList<RegionalWeatherRegion>(4);
        for(var r:RegionalWeatherClient.regions()) {
            if(RegionalVolumeProfile.appearance(r)>.001F && Math.sqrt(r.distanceSquared(camera.x,camera.z))-r.radius()<reach
                    && Math.abs(camera.y-r.y())<512) visible.add(r);
        }
        if(visible.isEmpty()) return;
        // Far volumes first. No allocations proportional to radius, no world or chunk queries.
        visible.sort(Comparator.comparingDouble((RegionalWeatherRegion r)->r.distanceSquared(camera.x,camera.z)).reversed());
        int quality=mc.options.particles().get()==ParticleStatus.MINIMAL?0:WeatherVisualConfig.CLOUD_QUALITY.get();
        int divisor=RegionalVolumeProfile.downsample(quality);var main=mc.getMainRenderTarget();
        int width=Math.max(1,(main.width+divisor-1)/divisor),height=Math.max(1,(main.height+divisor-1)/divisor);
        int drawFramebuffer=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int readFramebuffer=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int[] viewport=new int[4];GL11.glGetIntegerv(GL11.GL_VIEWPORT,viewport);
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),blend=GL11.glIsEnabled(GL11.GL_BLEND),cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean depthMask=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int src=GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB),dst=GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcAlpha=GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA),dstAlpha=GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        var previous=RenderSystem.getShader();
        float partial=mc.isPaused()?0:RegionalWeatherClient.animationPartial(event.getPartialTick().getGameTimeDeltaPartialTick(true));
        var inverseProjection=new Matrix4f(event.getProjectionMatrix()).invert();
        var inverseView=new Matrix4f(event.getModelViewMatrix()).invert();
        try {
            // Sample an independent depth snapshot, including during composition onto the main target.
            // Reading a texture still attached to the draw framebuffer is a feedback loop on some drivers.
            main.bindWrite(true);
            if(depthTexture==-1) depthTexture=TextureUtil.generateTextureId();
            RenderSystem.bindTexture(depthTexture);
            if(depthWidth!=main.width || depthHeight!=main.height) {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_S,GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_T,GL12.GL_CLAMP_TO_EDGE);
                GL11.glCopyTexImage2D(GL11.GL_TEXTURE_2D,0,GL14.GL_DEPTH_COMPONENT24,0,0,main.width,main.height,0);
                depthWidth=main.width;depthHeight=main.height;
            } else GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D,0,0,0,0,0,main.width,main.height);
            if(target==null) {target=new TextureTarget(width,height,false,Minecraft.ON_OSX);target.setClearColor(0,0,0,0);}
            else if(target.width!=width || target.height!=height) target.resize(width,height,Minecraft.ON_OSX);
            target.clear(Minecraft.ON_OSX);target.bindWrite(true);
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableCull();RenderSystem.enableBlend();
            // The low-resolution target stores premultiplied radiance and coverage.
            RenderSystem.blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShader(()->volume);
            volume.setSampler("SceneDepth",depthTexture);
            volume.setSampler("NoiseAtlas",mc.getTextureManager().getTexture(SixtySeconds.id("textures/environment/regional_volume_noise.png")));
            volume.safeGetUniform("InverseProjection").set(inverseProjection);
            volume.safeGetUniform("InverseView").set(inverseView);
            volume.safeGetUniform("RainEnabled").set(WeatherVisualConfig.REGIONAL_RAIN_CURTAINS.get()?1:0);
            volume.safeGetUniform("CloudsEnabled").set(WeatherVisualConfig.REGIONAL_CLOUDS.get()?1:0);
            volume.safeGetUniform("SurfaceEnabled").set(WeatherVisualConfig.REGIONAL_SURFACES.get()?1:0);
            float daylight=.22F+.78F*Math.max(0,(float)Math.cos(mc.level.getTimeOfDay(partial)*Math.PI*2));
            volume.safeGetUniform("Daylight").set(daylight);
            for(var r:visible) {
                var profile=RegionalVolumeProfile.of(r);
                double distance=Math.sqrt(r.distanceSquared(camera.x,camera.z));
                int q=RegionalVolumeProfile.quality(quality,distance-r.radius());
                if(r.type()==RegionalWeatherType.WATERSPOUT) q=Math.min(q,WeatherVisualConfig.FUNNEL_QUALITY.get());
                float opacity=RegionalVolumeProfile.appearance(r)*(float)Math.clamp((reach-Math.max(0,distance-r.radius()))/128,0,1);
                double motion=r.age()>=r.warning()?partial:0;
                volume.safeGetUniform("CameraLocal").set((float)(camera.x-r.x()-r.vx()*motion),(float)(camera.y-r.y()),(float)(camera.z-r.z()-r.vz()*motion));
                volume.safeGetUniform("Bounds").set(profile.radius(),profile.bottom(),profile.top());
                volume.safeGetUniform("Radius").set(r.radius());
                volume.safeGetUniform("Shape").set(profile.shape());
                volume.safeGetUniform("Steps").set(RegionalVolumeProfile.steps(q));
                volume.safeGetUniform("Opacity").set(opacity);
                volume.safeGetUniform("RainStrength").set(r.strength());
                volume.safeGetUniform("Time").set((r.age()+partial)*.05F);
                volume.safeGetUniform("Seed").set((r.seed()&0xffff)*.0137F);
                volume.safeGetUniform("Rotation").set((float)(r.type()==RegionalWeatherType.CYCLONE?CycloneWeatherField.rotation(r,partial):r.angle()));
                var theme=RegionalWeatherVisuals.get(r.type()).theme();
                volume.safeGetUniform("Tint").set(.30F+theme.skyR*.50F,.31F+theme.skyG*.47F,.34F+theme.skyB*.43F);
                quad();
            }
            main.bindWrite(true);
            RenderSystem.setShader(()->composite);
            composite.setSampler("VolumeTexture",target.getColorTextureId());
            composite.setSampler("SceneDepth",depthTexture);
            composite.safeGetUniform("Texel").set(1F/width,1F/height);
            composite.safeGetUniform("InverseProjection").set(inverseProjection);
            quad();
        } finally {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,drawFramebuffer);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,readFramebuffer);
            RenderSystem.viewport(viewport[0],viewport[1],viewport[2],viewport[3]);
            RenderSystem.depthMask(depthMask);
            if(depth) RenderSystem.enableDepthTest();else RenderSystem.disableDepthTest();
            if(cull) RenderSystem.enableCull();else RenderSystem.disableCull();
            if(blend) RenderSystem.enableBlend();else RenderSystem.disableBlend();
            RenderSystem.blendFuncSeparate(src,dst,srcAlpha,dstAlpha);
            RenderSystem.setShader(()->previous);
        }
    }
    private static void quad() {
        var buffer=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION);
        buffer.addVertex(-1,-1,0);buffer.addVertex(1,-1,0);buffer.addVertex(1,1,0);buffer.addVertex(-1,1,0);
        BufferUploader.drawWithShader(buffer.buildOrThrow());
    }
}
