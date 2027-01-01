package net.exmo.sixty_seconds.client.weather;

import net.exmo.sixty_seconds.weather.RegionalWeatherRegion;
import net.exmo.sixty_seconds.weather.RegionalWeatherType;
import java.util.*;

/** Cached low-poly cloud banks, local to a moving region. No terrain reads or noise shader. */
public final class RegionalCloudMesh {
    private RegionalCloudMesh() {}
    public record Vertex(float x,float y,float z,float u,float v,float shade,float alpha) {
        public Vertex(float x,float y,float z,float u,float v,float shade) {this(x,y,z,u,v,shade,1);}
    }
    public record Mesh(List<Vertex> vertices,int patches) {}
    private record Key(RegionalWeatherType type,int seed,float radius,int quality) {}
    private static final Map<Key,Mesh> CACHE=new LinkedHashMap<>(8,.75F,true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Key,Mesh> entry) {return size()>8;}
    };
    public static int quality(int configured,double distance) {
        int maximum=Math.clamp(configured,0,3);
        return distance>384?0:distance>192?Math.min(1,maximum):maximum;
    }
    public static int patchBudget(int quality) {return switch(Math.clamp(quality,0,3)) {case 0->12;case 1->28;case 2->48;default->64;};}
    public static int vertexBudget(int quality) {return patchBudget(quality)*(quality<2?6:8)*16+RegionalStormMesh.cloudVertexBudget(quality);}
    public static Mesh get(RegionalWeatherRegion region,int quality) {
        int q=Math.clamp(quality,0,3);var key=new Key(region.type(),region.seed(),region.radius(),q);
        return CACHE.computeIfAbsent(key,RegionalCloudMesh::build);
    }
    public static int cacheSize() {return CACHE.size();}
    public static void clear() {CACHE.clear();RegionalStormMesh.clear();}
    public static float appearance(RegionalWeatherRegion region) {
        if(region.suppressed()) return 0;
        float warning=.18F*RegionalWeatherRegion.smooth(region.age()/40.0)
                *RegionalWeatherRegion.smooth(region.remaining()/120.0);
        return Math.max(region.strength(),warning);
    }
    private static Mesh build(Key key) {
        int count=patchBudget(key.quality),sides=key.quality<2?6:8;
        var vertices=new ArrayList<Vertex>(vertexBudget(key.quality));
        var random=new Random(key.seed^0x434C4F554453L);double radius=key.radius;
        double direction=(key.seed&0xffff)*Math.PI*2/65536.0;
        for(int n=0;n<count;n++) {
            double x,z,rx,rz,angle=0;
            if(key.type==RegionalWeatherType.CYCLONE) {
                double a,d;
                if(n<count/2) {a=n/(double)(count/2)*Math.PI*2;d=radius*.31;rx=radius*.065;rz=radius*.10;}
                else {
                    int index=n-count/2;double t=(index/3+.5)/Math.ceil((count-count/2)/3.0);
                    a=net.exmo.sixty_seconds.weather.CycloneWeatherField.bandAngle(t,index%3);
                    d=net.exmo.sixty_seconds.weather.CycloneWeatherField.bandRadius(t,radius);
                    rx=radius*.045;rz=radius*.07;
                }
                x=Math.cos(a)*d;z=Math.sin(a)*d;angle=a;
            } else if(key.type==RegionalWeatherType.SQUALL_LINE) {
                double along=(n+.5)/count*(radius*2-16)-radius+8;
                x=along*Math.cos(direction);z=along*Math.sin(direction);angle=direction;
                rx=Math.max(8,radius*1.4/count);rz=7;
            } else if(key.type.anchored()) {
                double a=key.type==RegionalWeatherType.REEF_BREAKERS
                        ?direction+.40+(n+.5)/count*(Math.PI*2-.80):(n+.5)/count*Math.PI*2;
                double distance=Math.max(4,radius-12);
                x=Math.cos(a)*distance;z=Math.sin(a)*distance;rx=rz=6;
            } else {
                double a=n*2.399963229728653+direction;
                double distance=n<count/2?Math.max(0,radius-9):radius*.73*Math.sqrt(random.nextDouble());
                x=Math.cos(a)*distance;z=Math.sin(a)*distance;
                rx=rz=Math.clamp(radius*.23,8,26)*(n<count/2?.65:1);
            }
            double base=82+random.nextDouble()*5,height=12+random.nextDouble()*17;
            if(key.type==RegionalWeatherType.DEAD_CALM || key.type==RegionalWeatherType.BIOLUMINESCENCE) height*=.35;
            if(key.type==RegionalWeatherType.SEA_FOG) {base=1+random.nextDouble()*2;height=6+random.nextDouble()*7;}
            if(key.type==RegionalWeatherType.GEOTHERMAL_STEAM) {base=1;height=20+random.nextDouble()*24;}
            if(key.type==RegionalWeatherType.ASHFALL) {base=60+random.nextDouble()*8;height=24+random.nextDouble()*20;}
            puff(vertices,x,base,z,rx,rz,height,angle,sides);
        }
        if(key.type==RegionalWeatherType.CYCLONE) RegionalStormMesh.appendCycloneClouds(vertices,radius,key.quality);
        return new Mesh(List.copyOf(vertices),count);
    }
    private static void puff(List<Vertex> out,double x,double y,double z,double rx,double rz,double height,double rotation,int sides) {
        double c=Math.cos(rotation),s=Math.sin(rotation);
        for(int band=0;band<2;band++) {
            double low=band==0?0:.45,high=band==0?.45:.85;
            double lower=band==0?.62:1,upper=band==0?1:.65;
            for(int n=0;n<sides;n++) {
                double a=n*Math.PI*2/sides,b=(n+1)*Math.PI*2/sides;
                point(out,x,y+low*height,z,rx,rz,lower,a,c,s,0,0,band==0?.55F:.86F);
                point(out,x,y+low*height,z,rx,rz,lower,b,c,s,1,0,band==0?.55F:.86F);
                point(out,x,y+high*height,z,rx,rz,upper,b,c,s,1,1,band==0?.76F:1F);
                point(out,x,y+high*height,z,rx,rz,upper,a,c,s,0,1,band==0?.76F:1F);
            }
        }
        for(int n=0;n<sides;n++) {
            double a=n*Math.PI*2/sides,b=(n+1)*Math.PI*2/sides;
            point(out,x,y,z,rx,rz,.62,b,c,s,0,0,.53F);
            point(out,x,y,z,rx,rz,.62,a,c,s,1,0,.53F);
            out.add(new Vertex((float)x,(float)y,(float)z,1,1,.53F));
            out.add(new Vertex((float)x,(float)y,(float)z,0,1,.53F));
            point(out,x,y+.85*height,z,rx,rz,.65,a,c,s,0,0,1F);
            point(out,x,y+.85*height,z,rx,rz,.65,b,c,s,1,0,1F);
            out.add(new Vertex((float)x,(float)(y+height),(float)z,1,1,1F));
            out.add(new Vertex((float)x,(float)(y+height),(float)z,0,1,1F));
        }
    }
    private static void point(List<Vertex> out,double x,double y,double z,double rx,double rz,double scale,double angle,
                              double c,double s,float u,float v,float shade) {
        double dx=Math.cos(angle)*rx*scale,dz=Math.sin(angle)*rz*scale;
        out.add(new Vertex((float)(x+dx*c-dz*s),(float)y,(float)(z+dx*s+dz*c),u,v,shade));
    }
}
