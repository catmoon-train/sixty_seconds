package net.exmo.sixty_seconds.client.weather;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.exmo.sixty_seconds.weather.*;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/** Cyclone wind follows local rotation; ticks use arithmetic and region bounds, without terrain queries. */
public final class RegionalWeatherParticle extends TextureSheetParticle {
    private final RegionalWeatherRegion source;
    private final boolean spray;
    private final SpriteSet sprites;
    private final float opacity,phase;
    private final double spinRadius,spinStart;
    private final boolean streak;
    private final float initialSize;
    private boolean bounced;
    private RegionalWeatherParticle(ClientLevel l,double x,double y,double z,double vx,double vy,double vz,SpriteSet sprites,boolean spray) {
        super(l,x,y,z);this.source=RegionalWeatherClient.current();this.spray=spray;this.sprites=sprites;
        var profile=source==null?null:RegionalWeatherVisuals.get(source.type());var t=profile==null?WeatherThemes.FALLBACK:profile.theme();
        this.opacity=spray?.25F:t.alpha;phase=l.random.nextFloat()*6.283F;
        this.streak=!spray && source!=null && switch(source.type()) {case RAINSTORM,GALE,SQUALL_LINE,THUNDERZONE,CYCLONE->true;default->false;};
        quadSize=(spray?(source!=null && source.type()==RegionalWeatherType.REEF_BREAKERS?.65F:.85F):t.size)*WeatherVisualConfig.SIZE_MULTIPLIER.get().floatValue();
        initialSize=quadSize;
        lifetime=spray?28+l.random.nextInt(20):streak?24:28+l.random.nextInt(37);
        if(source!=null) lifetime=Math.min(lifetime,RegionalParticleBudget.lifetime(source.type()));
        hasPhysics=false;friction=1;gravity=0;xd=vx;yd=vy;zd=vz;
        rCol=spray?.66F:t.r;gCol=spray?.79F:t.g;bCol=spray?.82F:t.b;alpha=0;setSpriteFromAge(sprites);
        boolean vortex=source!=null && source.type().vortex() && !spray;
        spinRadius=vortex?Math.hypot(x-source.x(),z-source.z()):0;spinStart=vortex?Math.atan2(z-source.z(),x-source.x()):0;
    }
    @Override public void tick() {
        xo=x;yo=y;zo=z;oRoll=roll;
        var r=RegionalWeatherClient.current();
        if(source==null || !ClientWeatherState.usingRegional() || r==null || r.id()!=source.id()) {remove();return;}
        if(RegionalWeatherClient.animationPartial(1)==0) return;
        if(++age>=lifetime) {remove();return;}
        if(r.type()==RegionalWeatherType.CYCLONE) {
            var wind=r.windAt(x,z);xd=wind.x*.4;zd=wind.z*.4;move(xd,yd,zd);
        } else if(!spray && r.type().vortex()) {
            double a=spinStart+age*(r.type()==RegionalWeatherType.WATERSPOUT?.17:.095);
            double radius=spinRadius*(r.type()==RegionalWeatherType.WATERSPOUT?1+age*.005:1-age*.006);
            setPos(r.x()+Math.cos(a)*radius,y+(r.type()==RegionalWeatherType.WATERSPOUT?.13:-.015),r.z()+Math.sin(a)*radius);
        } else {
            if(!spray) switch(r.type()) {
                case HAIL -> yd-=.018;
                case ASHFALL -> {xd+=Math.sin(phase+age*.09)*.002;zd+=Math.cos(phase+age*.07)*.0015;roll+=.035F;}
                case GEOTHERMAL_STEAM -> {yd+=.0015;quadSize=initialSize*RegionalParticleBudget.growth(r.type(),age);}
                case SEA_FOG -> {quadSize=initialSize*RegionalParticleBudget.growth(r.type(),age);xd+=Math.sin(phase+age*.04)*.0008;}
                case BIOLUMINESCENCE -> {yd=.003+Math.sin(age*.1+phase)*.002;quadSize=initialSize*(.8F+.25F*(float)Math.sin(age*.16+phase));}
                case DRIFT_ICE -> {roll+=.025F;xd+=Math.sin(phase+age*.08)*.0006;}
                default -> {}
            }
            move(xd,yd,zd);if(!streak) {roll+=spray?.004F:.017F;xd+=Math.sin(phase+age*.12)*.0008;}
        }
        if(!spray && r.type()==RegionalWeatherType.HAIL && !bounced && y<r.y()+.18) {
            setPos(x,r.y()+.18,z);yd=Math.abs(yd)*.36;bounced=true;
        }
        // Bounds only: strength was already evaluated by the client once this tick.
        if(y<r.y()-.1 || Math.abs(y-r.y())>=128 || r.insideDistance(x,z)<=0) {remove();return;}
        alpha=opacity*Math.min(1,Math.min(age/5F,(lifetime-age)/8F))*Math.min(1,RegionalWeatherClient.strength()*2);
        if(r.type()==RegionalWeatherType.BIOLUMINESCENCE) alpha*=.65F+.35F*(float)Math.sin(phase+age*.22);
        setSpriteFromAge(sprites);
    }
    @Override public void render(VertexConsumer out,Camera camera,float partial) {
        partial=RegionalWeatherClient.animationPartial(partial);
        if(!streak) {super.render(out,camera,partial);return;}
        var cam=camera.getPosition();float px=(float)(Mth.lerp(partial,xo,x)-cam.x),py=(float)(Mth.lerp(partial,yo,y)-cam.y),pz=(float)(Mth.lerp(partial,zo,z)-cam.z);
        var right=new Vector3f(1,0,0).rotate(camera.rotation()).mul(quadSize*.35F);
        boolean gust=source!=null && source.type()==RegionalWeatherType.GALE;
        float halfLength=gust?.06F:.9F;float leanX=(float)xd*(gust?7:1.4F),leanZ=(float)zd*(gust?7:1.4F);int light=getLightColor(partial);
        vertex(out,px-right.x+leanX,py-right.y+halfLength,pz-right.z+leanZ,getU0(),getV0(),light);
        vertex(out,px-right.x-leanX,py-right.y-halfLength,pz-right.z-leanZ,getU0(),getV1(),light);
        vertex(out,px+right.x-leanX,py+right.y-halfLength,pz+right.z-leanZ,getU1(),getV1(),light);
        vertex(out,px+right.x+leanX,py+right.y+halfLength,pz+right.z+leanZ,getU1(),getV0(),light);
    }
    private void vertex(VertexConsumer out,float x,float y,float z,float u,float v,int light) {out.addVertex(x,y,z).setUv(u,v).setColor(rCol,gCol,bCol,alpha).setLight(light);}
    @Override public int getLightColor(float partial) {return source!=null && source.type()==RegionalWeatherType.BIOLUMINESCENCE?0xf000f0:super.getLightColor(partial);}
    @Override public ParticleRenderType getRenderType() {return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;}
    public static final class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;private final boolean spray;
        public Provider(SpriteSet sprites,boolean spray) {this.sprites=sprites;this.spray=spray;}
        public Particle createParticle(SimpleParticleType type,ClientLevel l,double x,double y,double z,double vx,double vy,double vz) {return new RegionalWeatherParticle(l,x,y,z,vx,vy,vz,sprites,spray);}
    }
}
