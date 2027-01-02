package net.exmo.sixty_seconds.client.weather;

import net.exmo.sixty_seconds.weather.RegionalWeatherRegion;
import net.exmo.sixty_seconds.weather.RegionalWeatherType;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/** Shared, testable spawn geometry. Atmospheric particles follow the observer above island terrain. */
public final class RegionalWeatherSpawnSampler {
    private RegionalWeatherSpawnSampler() {}
    public record Spawn(double x,double y,double z,double vx,double vy,double vz,boolean spray) {}
    public static Spawn sample(RegionalWeatherRegion region,Vec3 camera,RandomSource random,boolean spray) {
        return sample(region,camera,random,spray,region.windAt(camera.x,camera.z));
    }
    /** The spawner shares one wind calculation across the bounded batch. */
    public static Spawn sample(RegionalWeatherRegion region,Vec3 camera,RandomSource random,boolean spray,Vec3 wind) {
        double x=camera.x+(random.nextDouble()-.5)*32,z=camera.z+(random.nextDouble()-.5)*32;
        double y=region.y()+.15+random.nextDouble()*4,vx=wind.x*.09,vy=.008,vz=wind.z*.09;
        if(!spray) switch(region.type()) {
            case RAINSTORM,THUNDERZONE,HAIL,GALE,SQUALL_LINE,CYCLONE -> {
                y=camera.y+5+random.nextDouble()*12;vy=region.type()==RegionalWeatherType.HAIL?-.65:-.85;
                vx=wind.x*.30;vz=wind.z*.30;
                if(region.type()==RegionalWeatherType.GALE) {vy=-.015;vx=wind.x*.52;vz=wind.z*.52;}
            }
            case WATERSPOUT -> {
                double a=random.nextDouble()*Math.PI*2,d=4+random.nextDouble()*12;
                x=region.x()+Math.cos(a)*d;z=region.z()+Math.sin(a)*d;y=region.y()+random.nextDouble()*72;
            }
            case WHIRLPOOL,REEF_BREAKERS,BIOLUMINESCENCE -> {
                y=region.y()+.1+random.nextDouble()*.6;vy=region.type()==RegionalWeatherType.REEF_BREAKERS?.06:.002;
            }
            case ASHFALL,DRIFT_ICE -> {y=camera.y+2+random.nextDouble()*10;vy=-.065;vx*=.4;vz*=.4;}
            case SEA_FOG,DEAD_CALM,GEOTHERMAL_STEAM -> {
                y=Math.max(region.y()+.3,camera.y-1.5)+random.nextDouble()*5;
                vy=region.type()==RegionalWeatherType.GEOTHERMAL_STEAM?.03:.008;
            }
        }
        return new Spawn(x,y,z,vx,vy,vz,spray);
    }
}
