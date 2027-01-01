package net.exmo.sixty_seconds.client.render;

import com.mojang.blaze3d.vertex.*;
import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.weather.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** One batched translucent mesh, using an original atlas. No clouds, post-processing, or new buffers. */
public final class RegionalFunnelRenderer {
    private static final RenderType LAYER=RenderType.entityTranslucent(SixtySeconds.id("textures/environment/regional_weather.png"));
    private RegionalFunnelRenderer() {}
    public static int funnelVertices(int quality) {return quality<=0?4:quality==1?8*3*4+40:quality==2?10*4*4+40:12*5*4+40;}
    public static void render(RenderLevelStageEvent event) {
        var mc=Minecraft.getInstance();
        if(mc.level==null || !WeatherVisualConfig.REGIONAL_ENABLED.get() || ClientWeatherState.hasPriorityWeather()) return;
        var camera=event.getCamera().getPosition();var poses=event.getPoseStack();var buffers=mc.renderBuffers().bufferSource();VertexConsumer out=null;
        int quality=WeatherVisualConfig.FUNNEL_QUALITY.get();
        if(mc.options.particles().get()==ParticleStatus.MINIMAL) quality=0;
        double maxDistance=WeatherVisualConfig.REGIONAL_DISTANCE.get();
        float partial=mc.isPaused()?0:RegionalWeatherClient.animationPartial(event.getPartialTick().getGameTimeDeltaPartialTick(true));
        for(var r:RegionalWeatherClient.regions()) {
            float strength=Math.min(1,r.strength());if(strength<=.001) continue;
            double distance=Math.sqrt(r.distanceSquared(camera.x,camera.z));
            if(distance>maxDistance*2 || Math.abs(camera.y-r.y())>160) continue;
            float fade=(float)Math.clamp((maxDistance*2-distance)/maxDistance,0,1);
            double motion=r.age()>=r.warning()?partial:0;
            poses.pushPose();poses.translate(r.x()+r.vx()*motion-camera.x,r.y()-camera.y,r.z()+r.vz()*motion-camera.z);
            var matrix=poses.last().pose();
            if(out==null) out=buffers.getBuffer(LAYER);
            double time=(r.age()+partial)*.045+r.seed()*.001;
            if(r.type()==RegionalWeatherType.WATERSPOUT) {
                int q=distance>maxDistance || distance>192?Math.min(quality,1):quality;
                if(q==0) {
                    double yaw=Math.atan2(camera.z-r.z(),camera.x-r.x())+Math.PI/2;float dx=(float)Math.cos(yaw)*18,dz=(float)Math.sin(yaw)*18;
                    quad(out,matrix,-dx,0,-dz,dx,0,dz,dx,84,dz,-dx,84,-dz,0,0,1,.5F,.62F,.74F,.78F,.60F*strength*fade);
                } else funnel(out,matrix,r,time,q,strength*fade);
            } else if(r.type()==RegionalWeatherType.WHIRLPOOL || r.type()==RegionalWeatherType.REEF_BREAKERS) {
                int n=24;double outer=r.type()==RegionalWeatherType.WHIRLPOOL?r.radius()*.7:r.radius();
                for(int i=0;i<n;i++) {
                    double a=i*Math.PI*2/n+(r.type()==RegionalWeatherType.WHIRLPOOL?time*.15:0);
                    if(r.type()==RegionalWeatherType.REEF_BREAKERS && r.gap(r.x()+Math.cos(a)*outer,r.z()+Math.sin(a)*outer)) continue;
                    arc(out,matrix,outer-(r.type()==RegionalWeatherType.WHIRLPOOL?14:24),outer,a,a+Math.PI*1.7/n,.10F,.5F,.75F,
                            r.type()==RegionalWeatherType.WHIRLPOOL?.30F:.65F,.82F,.86F,strength*fade*.50F);
                }
            } else if(r.type()==RegionalWeatherType.DRIFT_ICE || r.type()==RegionalWeatherType.BIOLUMINESCENCE) {
                boolean glow=r.type()==RegionalWeatherType.BIOLUMINESCENCE;int n=glow?16:24;
                for(int i=0;i<n;i++) {
                    double a=i*2.399963+r.angle(),d=r.radius()*Math.sqrt((i+.5)/n);
                    float x=(float)(Math.cos(a)*d),z=(float)(Math.sin(a)*d),size=glow?2.8F:3.5F;
                    quad(out,matrix,x-size,.08F,z-size,x-size,.08F,z+size,x+size,.08F,z+size,x+size,.08F,z-size,
                            glow?.5F:0,.75F,glow?1:.5F,1,glow?.15F:.78F,glow?.95F:.89F,1,strength*fade*(glow?.55F:.7F));
                }
            }
            poses.popPose();
        }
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
    private static void funnel(VertexConsumer out,Matrix4f m,RegionalWeatherRegion r,double time,int quality,float alpha) {
        int sides=quality==1?8:quality==2?10:12,bands=quality==1?3:quality==2?4:5;
        for(int band=0;band<bands;band++) {
            float t0=band/(float)bands,t1=(band+1F)/bands;
            float y0=t0*84,y1=t1*84;
            float width0=2.5F+17*t0*t0,width1=2.5F+17*t1*t1;
            double sway0=Math.sin(time*.33+t0*5)*t0*5,sway1=Math.sin(time*.33+t1*5)*t1*5;
            for(int side=0;side<sides;side++) {
                double a=side*Math.PI*2/sides+time*.22,b=(side+1)*Math.PI*2/sides+time*.22;
                float shade=.60F+.22F*(float)Math.sin(a+time*.35+band*.8);
                quad(out,m,
                        (float)(Math.cos(a)*width0+sway0),y0,(float)(Math.sin(a)*width0),
                        (float)(Math.cos(b)*width0+sway0),y0,(float)(Math.sin(b)*width0),
                        (float)(Math.cos(b+.24)*width1+sway1),y1,(float)(Math.sin(b+.24)*width1),
                        (float)(Math.cos(a+.24)*width1+sway1),y1,(float)(Math.sin(a+.24)*width1),
                        side/(float)sides,t0*.5F,(side+1F)/sides,t1*.5F,shade*.65F,shade*.81F,shade*.87F,alpha*.72F);
            }
        }
        for(int i=0;i<10;i++) arc(out,m,5+(i%2)*7,12+(i%2)*10,i*Math.PI*.2+time*.2,(i+.9)*Math.PI*.2+time*.2,.15F,.5F,.75F,.67F,.85F,.89F,alpha*.55F);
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
