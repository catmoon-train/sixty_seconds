package net.exmo.sixty_seconds.weather;

import net.minecraft.world.phys.Vec3;

/** Shared eye, eyewall and rotating spiral field; no world queries or procedural noise. */
public final class CycloneWeatherField {
    private CycloneWeatherField() {}
    public static double eyeRadius(double radius) {return radius*.14;}
    public static double rotation(RegionalWeatherRegion region) {
        return region.angle()+Math.max(0,region.age()-region.warning())*.003;
    }
    public static double rotation(RegionalWeatherRegion region,float partial) {
        return rotation(region)+(region.age()>=region.warning()?partial*.003:0);
    }
    public static double bandAngle(double progress,int arm) {return arm*Math.PI*2/3+progress*3.8;}
    public static double bandRadius(double progress,double radius) {return radius*(.31+.64*progress);}
    public static float intensity(RegionalWeatherRegion region,double x,double z) {
        double dx=x-region.x(),dz=z-region.z(),d=Math.hypot(dx,dz),r=d/region.radius();
        double eye=RegionalWeatherRegion.smooth((d-eyeRadius(region.radius()))/(region.radius()*.08));
        double wall=Math.exp(-Math.pow((r-.27)/.13,2));
        double progress=(r-.31)/.64;
        double angle=Math.atan2(dz,dx)-rotation(region)-bandAngle(progress,0);
        double bands=Math.pow(.5+.5*Math.cos(angle*3),4);
        return (float)(eye*Math.clamp(.22+wall*.78+bands*.46,0,1));
    }
    public static Vec3 wind(RegionalWeatherRegion region,double x,double z) {
        double dx=x-region.x(),dz=z-region.z(),d=Math.hypot(dx,dz);
        return d<1e-6?Vec3.ZERO:new Vec3((-dz-dx*.24)/d,0,(dx-dz*.24)/d).normalize();
    }
}
