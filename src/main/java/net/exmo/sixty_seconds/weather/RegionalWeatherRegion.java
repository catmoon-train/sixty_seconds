package net.exmo.sixty_seconds.weather;

import net.exmo.sixty_seconds.SixtySecondsDayCycle;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

/** Small authoritative snapshot. Position prediction and all shape tests are shared by both peers. */
public record RegionalWeatherRegion(int id,RegionalWeatherType type,double x,double y,double z,float radius,
                                    int age,int life,int warning,int seed,float vx,float vz,float peak,boolean sheltered,boolean suppressed) {
    public RegionalWeatherRegion(int id,RegionalWeatherType type,double x,double y,double z,float radius,int age,int life,int warning,int seed,float vx,float vz,float peak,boolean sheltered) {
        this(id,type,x,y,z,radius,age,life,warning,seed,vx,vz,peak,sheltered,false);
    }
    public RegionalWeatherRegion {
        if(type==null || !Double.isFinite(x+y+z) || Math.abs(x)>30_000_000 || Math.abs(z)>30_000_000
                || !Float.isFinite(radius+vx+vz+peak) || radius<16 || radius>256 || y< -64 || y>1024
                || Math.abs(vx)>.30 || Math.abs(vz)>.30 || peak<0 || peak>1.5
                || life<1 || life>2*SixtySecondsDayCycle.DAY_TOTAL_TICKS || age<0 || age>life
                || warning<0 || warning>800 || warning>=life || type.anchored() && radius<32) throw new IllegalArgumentException("Invalid regional weather");
    }
    public RegionalWeatherRegion predict(int ticks) {
        int n=Math.clamp(ticks,0,life-age);
        // No drift before the warning has finished. Never extrapolate beyond expiry.
        int motion=Math.max(0,age+n-warning)-Math.max(0,age-warning);
        return new RegionalWeatherRegion(id,type,x+(double)vx*motion,y,z+(double)vz*motion,radius,age+n,life,warning,seed,vx,vz,peak,sheltered,suppressed);
    }
    public RegionalWeatherRegion protection(boolean value) {
        return visibility(value,suppressed);
    }
    public RegionalWeatherRegion visibility(boolean protectedFromWeather,boolean eventPriority) {
        return new RegionalWeatherRegion(id,type,x,y,z,radius,age,life,warning,seed,vx,vz,peak,protectedFromWeather,eventPriority);
    }
    public static float smooth(double x) {float t=(float)Math.clamp(x,0,1);return t*t*(3-2*t);}
    public float strength() {return suppressed?0:Math.min(1,peak*smooth((age-warning)/80.0)*smooth((life-age)/120.0));}
    public int remaining() {return life-age;}
    public int phase() {return age<warning+80?0:remaining()<120?2:1;}
    public double angle() {return (seed & 0xffff)*Math.PI*2/65536.0;}
    public Vec3 wind() {return new Vec3(Math.cos(angle()),0,Math.sin(angle()));}
    public double distanceSquared(double px,double pz) {double dx=px-x,dz=pz-z;return dx*dx+dz*dz;}
    /** Signed distance to the weather boundary, positive inside. Reef/steam use a shore ring. */
    public double insideDistance(double px,double pz) {
        double dx=px-x,dz=pz-z,dist=Math.hypot(dx,dz);
        if(type==RegionalWeatherType.SQUALL_LINE) {
            double c=Math.cos(angle()),s=Math.sin(angle()),along=dx*c+dz*s,across=-dx*s+dz*c;
            return 8-Math.hypot(Math.max(0,Math.abs(along)-(radius-8)),across);
        }
        if(type.anchored()) {
            if(type==RegionalWeatherType.REEF_BREAKERS && gap(px,pz)) return -1;
            return Math.min(radius-dist,dist-(radius-24));
        }
        if(type==RegionalWeatherType.CYCLONE) return Math.min(radius-dist,dist-CycloneWeatherField.eyeRadius(radius));
        return radius-dist;
    }
    public boolean gap(double px,double pz) {
        double delta=Math.atan2(pz-z,px-x)-angle();
        return Math.abs(Math.atan2(Math.sin(delta),Math.cos(delta)))<.36;
    }
    /** Radar outline follows the same capsule/ring used by hazard membership. */
    public Vec3 boundary(double t,boolean inner) {
        double a=t*Math.PI*2;
        if(type==RegionalWeatherType.SQUALL_LINE) {
            double along=(Math.cos(a)>=0?radius-8:8-radius)+Math.cos(a)*8,across=Math.sin(a)*8;
            double c=Math.cos(angle()),s=Math.sin(angle());return new Vec3(x+along*c-across*s,y,z+along*s+across*c);
        }
        if(type==RegionalWeatherType.REEF_BREAKERS) a=angle()+.36+t*(Math.PI*2-.72);
        double d=inner && type.hollow()?(type==RegionalWeatherType.CYCLONE?CycloneWeatherField.eyeRadius(radius):radius-24):radius;
        return new Vec3(x+Math.cos(a)*d,y,z+Math.sin(a)*d);
    }
    public float at(double px,double py,double pz) {
        if(!Double.isFinite(px+py+pz)) return 0;
        return strength()*localIntensity(px,pz)*smooth(insideDistance(px,pz)/8)*smooth((48-Math.abs(py-y))/8);
    }
    /** Rain and atmosphere remain visible above island hills; hazard membership stays unchanged. */
    public float visualAt(double px,double py,double pz) {
        if(!Double.isFinite(px+py+pz)) return 0;
        return strength()*localIntensity(px,pz)*smooth(insideDistance(px,pz)/8)*smooth((128-Math.abs(py-y))/16);
    }
    public float localIntensity(double px,double pz) {return type==RegionalWeatherType.CYCLONE?CycloneWeatherField.intensity(this,px,pz):1;}
    public Vec3 windAt(double px,double pz) {return type==RegionalWeatherType.CYCLONE?CycloneWeatherField.wind(this,px,pz):wind();}
    public Vec3 force(double px,double py,double pz,boolean boat) {
        float s=Math.min(1,at(px,py,pz));if(s<=0) return Vec3.ZERO;
        if(type==RegionalWeatherType.CYCLONE) return windAt(px,pz).scale((boat?.18:.14)*s);
        if(type.vortex()) {
            double dx=px-x,dz=pz-z,d=Math.max(.01,Math.hypot(dx,dz)),core=radius/4.5;
            double rankine=d<core?d/core:Math.pow(core/d,.75);
            double tangential=(type==RegionalWeatherType.WATERSPOUT?.16:.09)*rankine*s;
            double inward=(type==RegionalWeatherType.WATERSPOUT?.075:.05)*s;
            double lift=type==RegionalWeatherType.WATERSPOUT?.12*s*Math.clamp(1-(py-y)/(boat?4:24),0,1):py<y+1?-.025*s:0;
            return new Vec3((-dz*tangential-dx*inward)/d,lift,(dx*tangential-dz*inward)/d);
        }
        if(type==RegionalWeatherType.GALE || type==RegionalWeatherType.SQUALL_LINE) return wind().scale((boat?.15:.12)*s);
        if(type==RegionalWeatherType.REEF_BREAKERS && !boat) return new Vec3(px-x,0,pz-z).normalize().scale(.07*s);
        return Vec3.ZERO;
    }
    /** Never accelerate a fast vehicle further; only cap velocity introduced by the weather. */
    public static Vec3 accelerate(Vec3 old,Vec3 force) {
        Vec3 next=old.add(force);double limit=Math.max(1.6,old.horizontalDistance());
        if(next.horizontalDistance()>limit) {double k=limit/next.horizontalDistance();next=new Vec3(next.x*k,next.y,next.z*k);}
        return new Vec3(next.x,Math.clamp(next.y,Math.min(-.6,old.y),Math.max(.6,old.y)),next.z);
    }
    public CompoundTag save() {
        var n=new CompoundTag();n.putInt("id",id);n.putString("type",type.key);n.putDouble("x",x);n.putDouble("y",y);n.putDouble("z",z);
        n.putFloat("radius",radius);n.putInt("age",age);n.putInt("life",life);n.putInt("warning",warning);n.putInt("seed",seed);
        n.putFloat("vx",vx);n.putFloat("vz",vz);n.putFloat("peak",peak);return n;
    }
    public static RegionalWeatherRegion load(CompoundTag n) {
        return new RegionalWeatherRegion(n.getInt("id"),RegionalWeatherType.find(n.getString("type")),n.getDouble("x"),n.getDouble("y"),n.getDouble("z"),n.getFloat("radius"),
                n.getInt("age"),n.getInt("life"),n.getInt("warning"),n.getInt("seed"),n.getFloat("vx"),n.getFloat("vz"),n.getFloat("peak"),false);
    }
}
