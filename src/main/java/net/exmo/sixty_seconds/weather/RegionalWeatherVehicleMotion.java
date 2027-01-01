package net.exmo.sixty_seconds.weather;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.Map;
import java.util.WeakHashMap;

/** External drift survives a custom vehicle's fuel gate and surface-travel code. Never saved. */
public final class RegionalWeatherVehicleMotion {
    private record Drift(Vec3 velocity,float speed,long until,long tick,double ceiling) {}
    private static final Map<Entity,Drift> DRIFT=new WeakHashMap<>();
    private RegionalWeatherVehicleMotion() {}
    public static synchronized void push(Entity entity,Vec3 force,float speed) {
        push(entity,force,speed,32767);
    }
    public static synchronized void push(Entity entity,Vec3 force,float speed,double ceiling) {
        var previous=DRIFT.get(entity);long now=entity.level().getGameTime();
        Vec3 old=previous!=null && previous.until>=now?previous.velocity.scale(Math.pow(.90,Math.max(0,now-previous.tick))):Vec3.ZERO;
        DRIFT.put(entity,new Drift(RegionalWeatherRegion.accelerate(old,force),speed,now+12,now,ceiling));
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
        return input.multiply(d.speed,1,d.speed).add(velocity);
    }
    public static synchronized void clear() {DRIFT.clear();}
}
