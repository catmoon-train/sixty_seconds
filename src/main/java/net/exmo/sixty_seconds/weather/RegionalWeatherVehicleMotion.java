package net.exmo.sixty_seconds.weather;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.Map;
import java.util.WeakHashMap;

/** External drift survives a custom vehicle's fuel gate and surface-travel code. Never saved. */
public final class RegionalWeatherVehicleMotion {
    private record Drift(Vec3 velocity,float speed,long until,long tick,double ceiling,Vec3 wind) {}
    private static final Map<Entity,Drift> DRIFT=new WeakHashMap<>();
    private RegionalWeatherVehicleMotion() {}
    public static synchronized void push(Entity entity,Vec3 force,float speed) {
        push(entity,force,speed,32767);
    }
    public static synchronized void push(Entity entity,Vec3 force,float speed,double ceiling) {
        push(entity,force,speed,ceiling,false,12);
    }
    public static synchronized void push(Entity entity,Vec3 force,float speed,double ceiling,boolean windDriven,int ticks) {
        var previous=DRIFT.get(entity);long now=entity.level().getGameTime();
        Vec3 old=previous!=null && previous.until>=now?previous.velocity.scale(Math.pow(.90,Math.max(0,now-previous.tick))):Vec3.ZERO;
        Vec3 wind=windDriven?new Vec3(force.x,0,force.z).normalize():Vec3.ZERO;
        DRIFT.put(entity,new Drift(RegionalWeatherRegion.accelerate(old,force),speed,now+ticks,now,ceiling,wind));
    }
    /** Remove only upstream motion. Lateral steering and vertical motion remain available. */
    public static Vec3 withoutUpwind(Vec3 input,Vec3 wind) {
        double length=wind.horizontalDistanceSqr();if(length<1e-12) return input;
        double along=(input.x*wind.x+input.z*wind.z)/length;
        return along<0?input.subtract(wind.x*along,0,wind.z*along):input;
    }
    public static Vec3 combine(Vec3 input,Vec3 drift,Vec3 wind,boolean unpowered) {
        return unpowered?withoutUpwind(input,wind).add(withoutUpwind(drift,wind)):input.add(drift);
    }
    public static synchronized Vec3 movement(Entity entity,Vec3 input) {
        var d=DRIFT.get(entity);long now=entity.level().getGameTime();
        if(d==null) return input;
        if(d.until<now) {DRIFT.remove(entity);return input;}
        Vec3 velocity=d.velocity.scale(Math.pow(.90,Math.max(0,now-d.tick)));
        if(velocity.y>0) velocity=new Vec3(velocity.x,Math.min(velocity.y,Math.max(0,d.ceiling-entity.getY())),velocity.z);
        // No chunk acquisition: stop the external drift at an unloaded boundary.
        var next=net.minecraft.core.BlockPos.containing(entity.getX()+velocity.x*5,entity.getY()+velocity.y,entity.getZ()+velocity.z*5);
        if(!entity.level().hasChunkAt(next)) velocity=Vec3.ZERO;
        boolean unpowered=entity instanceof net.exmo.sixty_seconds.content.entity.SixtySecondsRvEntity rv && rv.isUnpoweredAfloat();
        return combine(input.multiply(d.speed,1,d.speed),velocity,d.wind,unpowered);
    }
    public static synchronized void clear() {DRIFT.clear();}
}
