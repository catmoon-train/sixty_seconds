package net.exmo.sixty_seconds.client.weather;

import net.exmo.sixty_seconds.weather.*;
import java.util.*;
import static net.exmo.sixty_seconds.client.weather.RegionalCloudMesh.Vertex;

/** Cached rain curtains and cyclone cloud ribbons. Animation only changes the draw transform. */
public final class RegionalStormMesh {
    private RegionalStormMesh() {}
    private record Key(RegionalWeatherType type,int seed,float radius,int quality) {}
    private static final Map<Key,List<Vertex>> CACHE=new LinkedHashMap<>(8,.75F,true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Key,List<Vertex>> entry) {return size()>8;}
    };
    public static boolean hasRain(RegionalWeatherType type) {
        return switch(type) {case CYCLONE,WATERSPOUT,RAINSTORM,HAIL,THUNDERZONE,SQUALL_LINE->true;default->false;};
    }
    public static int segments(int quality) {return switch(Math.clamp(quality,0,3)) {case 0->12;case 1->20;case 2->32;default->44;};}
    public static int cloudVertexBudget(int quality) {return segments(quality)*36;}
    public static int rainVertexBudget(int quality) {return segments(quality)*64;}
    public static List<Vertex> rain(RegionalWeatherRegion region,int quality) {
        var key=new Key(region.type(),region.seed(),region.radius(),Math.clamp(quality,0,3));
        return CACHE.computeIfAbsent(key,RegionalStormMesh::build);
    }
    public static void clear() {CACHE.clear();}
    public static int cacheSize() {return CACHE.size();}
    public static void appendCycloneClouds(List<Vertex> out,double radius,int quality) {
        int n=segments(quality);
        // Open sloping eye wall; the top opening widens like the reference storm.
        for(int i=0;i<n;i++) {
            double a=i*Math.PI*2/n,b=(i+1)*Math.PI*2/n;
            panel(out,a,b,radius*.22,radius*.32,82,118,.68F,1);
            ribbon(out,a,b,radius*.32,radius*.43,114,.92F,1);
        }
        for(int arm=0;arm<3;arm++) for(int i=0;i<n;i++) {
            double t=i/(double)n,next=(i+1.0)/n;
            double a=CycloneWeatherField.bandAngle(t,arm),b=CycloneWeatherField.bandAngle(next,arm);
            double r=CycloneWeatherField.bandRadius(t,radius),r2=CycloneWeatherField.bandRadius(next,radius);
            // Underside plus raised roof make continuous spiral arms visible from below and above.
            strip(out,a,b,r,r2,radius*.045,85,85,.60F,.90F);
            strip(out,a,b,r,r2,radius*.040,99-8*t,99-8*next,.88F,.86F);
        }
    }
    private static List<Vertex> build(Key key) {
        if(!hasRain(key.type)) return List.of();
        var out=new ArrayList<Vertex>();int n=segments(key.quality);double r=key.radius;
        if(key.type==RegionalWeatherType.CYCLONE) {
            for(int i=0;i<n;i++) {
                double a=i*Math.PI*2/n,b=(i+1.0)*Math.PI*2/n;
                curtain(out,a,b,r*.245,r*.245,.3,84,.85F);
            }
            for(int arm=0;arm<3;arm++) for(int i=0;i<n;i++) {
                double t=i/(double)n,next=(i+1.0)/n;
                curtain(out,CycloneWeatherField.bandAngle(t,arm),CycloneWeatherField.bandAngle(next,arm),
                        CycloneWeatherField.bandRadius(t,r),CycloneWeatherField.bandRadius(next,r),.3,85,.52F);
            }
        } else if(key.type==RegionalWeatherType.SQUALL_LINE) {
            double a=(key.seed&0xffff)*Math.PI*2/65536.0,c=Math.cos(a),s=Math.sin(a);
            for(int row=0;row<2;row++) for(int i=0;i<n;i++) {
                double x=-r+8+(r*2-16)*i/n,x2=-r+8+(r*2-16)*(i+1)/n,z=row==0?-5:5;
                vertical(out,x*c-z*s,x*s+z*c,x2*c-z*s,x2*s+z*c,.3,83,.65F);
            }
        } else {
            double scale=key.type==RegionalWeatherType.WATERSPOUT?.55:.82;
            for(int ring=0;ring<2;ring++) for(int i=0;i<n;i++) {
                double a=i*Math.PI*2/n,b=(i+.94)*Math.PI*2/n,d=r*(scale-ring*.26);
                curtain(out,a,b,d,d,.3,84,ring==0?.38F:.27F);
            }
        }
        return List.copyOf(out);
    }
    private static void curtain(List<Vertex> out,double a,double b,double r,double r2,double low,double high,float alpha) {
        // Vertical opacity fade avoids hard seams at the sea and cloud base.
        for(int band=0;band<4;band++) {
            double y0=low+(high-low)*band/4,y1=low+(high-low)*(band+1)/4;
            float f0=band==0?0:band==3?.65F:1,f1=band==3?0:band==0?.65F:1;
            wall(out,Math.cos(a)*r,Math.sin(a)*r,Math.cos(b)*r2,Math.sin(b)*r2,y0,y1,alpha*f0,alpha*f1);
        }
    }
    private static void vertical(List<Vertex> out,double x,double z,double x2,double z2,double low,double high,float alpha) {
        for(int band=0;band<4;band++) wall(out,x,z,x2,z2,low+(high-low)*band/4,low+(high-low)*(band+1)/4,
                band==0?0:alpha,band==3?0:alpha);
    }
    private static void wall(List<Vertex> out,double x,double z,double x2,double z2,double y,double y2,float a,float b) {
        vertex(out,x,y,z,0,1,1,a);vertex(out,x2,y,z2,1,1,1,a);
        vertex(out,x2,y2,z2,1,0,1,b);vertex(out,x,y2,z,0,0,1,b);
    }
    private static void panel(List<Vertex> out,double a,double b,double r,double r2,double y,double y2,float shade,float alpha) {
        vertex(out,Math.cos(a)*r,y,Math.sin(a)*r,0,0,shade,alpha);
        vertex(out,Math.cos(b)*r,y,Math.sin(b)*r,1,0,shade,alpha);
        vertex(out,Math.cos(b)*r2,y2,Math.sin(b)*r2,1,1,1,alpha);
        vertex(out,Math.cos(a)*r2,y2,Math.sin(a)*r2,0,1,1,alpha);
    }
    private static void ribbon(List<Vertex> out,double a,double b,double r,double r2,double y,float shade,float alpha) {
        strip(out,a,b,(r+r2)*.5,(r+r2)*.5,(r2-r)*.5,y,y,shade,alpha);
    }
    private static void strip(List<Vertex> out,double a,double b,double r,double r2,double width,double y,double y2,float shade,float alpha) {
        vertex(out,Math.cos(a)*(r-width),y,Math.sin(a)*(r-width),0,0,shade,alpha);
        vertex(out,Math.cos(b)*(r2-width),y2,Math.sin(b)*(r2-width),1,0,shade,alpha);
        vertex(out,Math.cos(b)*(r2+width),y2,Math.sin(b)*(r2+width),1,1,shade,alpha);
        vertex(out,Math.cos(a)*(r+width),y,Math.sin(a)*(r+width),0,1,shade,alpha);
    }
    private static void vertex(List<Vertex> out,double x,double y,double z,float u,float v,float shade,float alpha) {
        out.add(new Vertex((float)x,(float)y,(float)z,u,v,shade,alpha));
    }
}
