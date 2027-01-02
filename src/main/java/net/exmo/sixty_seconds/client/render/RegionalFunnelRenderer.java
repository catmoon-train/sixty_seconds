package net.exmo.sixty_seconds.client.render;

import com.mojang.blaze3d.vertex.*;
import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.weather.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Server-authoritative impact markers. Sea surfaces and atmosphere share the regional volume pass. */
public final class RegionalFunnelRenderer {
    private static final RenderType LAYER=RenderType.entityTranslucent(SixtySeconds.id("textures/environment/regional_weather.png"));
    private RegionalFunnelRenderer() {}
    public static void render(RenderLevelStageEvent event) {
        var mc=Minecraft.getInstance();
        if(mc.level==null || !WeatherVisualConfig.REGIONAL_ENABLED.get() || ClientWeatherState.hasPriorityWeather()) return;
        var camera=event.getCamera().getPosition();var poses=event.getPoseStack();var buffers=mc.renderBuffers().bufferSource();VertexConsumer out=null;
        double maxDistance=WeatherVisualConfig.REGIONAL_DISTANCE.get();
        for(var marker:net.exmo.sixty_seconds.client.weather.RegionalWeatherEffects.markers()) {
            var p=marker.packet();if(Math.hypot(p.x()-camera.x,p.z()-camera.z)>maxDistance) continue;
            if(RegionalWeatherClient.regions().stream().noneMatch(r->r.id()==p.region() && !r.suppressed())) continue;
            poses.pushPose();poses.translate(p.x()-camera.x,p.y()-camera.y,p.z()-camera.z);
            if(out==null) out=buffers.getBuffer(LAYER);var matrix=poses.last().pose();
            float a=p.delay()==0?.8F:.35F+.30F*(float)Math.sin(marker.remaining()*.5);double radius=p.kind()==RegionalWeatherType.HAIL?2.5:5;
            for(int i=0;i<10;i++) arc(out,matrix,radius-.45,radius,i*Math.PI*.2,(i+.95)*Math.PI*.2,.05F,.5F,.75F,1,.65F,.32F,a);
            poses.popPose();
        }
        if(out!=null) RegionalWeatherRenderDistance.flush(buffers,LAYER,maxDistance*2);
    }
    private static void arc(VertexConsumer out,Matrix4f m,double inner,double outer,double a,double b,float y,float v0,float v1,float r,float g,float blue,float alpha) {
        quad(out,m,(float)(Math.cos(a)*inner),y,(float)(Math.sin(a)*inner),(float)(Math.cos(b)*inner),y,(float)(Math.sin(b)*inner),
                (float)(Math.cos(b)*outer),y,(float)(Math.sin(b)*outer),(float)(Math.cos(a)*outer),y,(float)(Math.sin(a)*outer),0,v0,1,v1,r,g,blue,alpha);
    }
    private static void quad(VertexConsumer out,Matrix4f m,float x0,float y0,float z0,float x1,float y1,float z1,float x2,float y2,float z2,float x3,float y3,float z3,
                             float u0,float v0,float u1,float v1,float r,float g,float b,float a) {
        vertex(out,m,x0,y0,z0,u0,v0,r,g,b,a);vertex(out,m,x1,y1,z1,u1,v0,r,g,b,a);vertex(out,m,x2,y2,z2,u1,v1,r,g,b,a);vertex(out,m,x3,y3,z3,u0,v1,r,g,b,a);
    }
    private static void vertex(VertexConsumer out,Matrix4f m,float x,float y,float z,float u,float v,float r,float g,float b,float a) {
        out.addVertex(m,x,y,z).setColor(r,g,b,a).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xe000e0).setNormal(0,1,0);
    }
}
