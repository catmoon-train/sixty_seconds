package net.exmo.sixty_seconds.island;

import net.minecraft.world.level.block.Rotation;
import java.util.*;
import java.util.function.IntBinaryOperator;

/** Smaller mountain campuses retain full-size rooms, circulation and vertical massing. */
final class IslandMajorSites {
    private IslandMajorSites() {}
    static boolean place(SixtySecondsIsland island,IntBinaryOperator terrain,List<RuinPlan> plans,int slot,long seed) {
        var def=IslandDistricts.definitions().stream().filter(d->d.kind().equals("mega_fallback") && d.types().contains(island.type)).findFirst().orElse(null);
        if(def==null) return false;
        var data=OceanBlueprintResources.object("island_blueprints/"+def.key()+".json");
        for(boolean narrow:new boolean[]{false,true}) {
            var layout=IslandBlueprints.decode(narrow?data.getAsJsonObject("narrow"):data,false,def.key(),Map.of(),false);
            var random=new Random(seed);
            for(int n=0;n<160;n++) {
                double angle=n*2.399963229728653+random.nextDouble()*.15;
                double distance=island.radius*Math.sqrt(n/160.0)*.78;
                int x=island.centerX+(int)(Math.cos(angle)*distance),z=island.centerZ+(int)(Math.sin(angle)*distance);
                var rotation=Rotation.values()[n%4];var b=layout.bounds(x,z,rotation);
                if(b.intersects(island.dockX-14,island.dockZ-14,island.dockX+14,island.dockZ+14)
                        || island.hasShelterDoor() && b.intersects(island.shelterDoorX-8,island.shelterDoorZ-8,island.shelterDoorX+8,island.shelterDoorZ+8)
                        || plans.stream().anyMatch(p->p.bounds().intersects(b.x0()-10,b.z0()-10,b.x1()+10,b.z1()+10))) continue;
                boolean land=true;int low=1000,high=-1000;
                for(int u=b.x0();u<=b.x1() && land;u+=8) for(int v=b.z0();v<=b.z1();v+=8) {
                    int y=terrain.applyAsInt(u,v);if(y<island.seaY) {land=false;break;}
                    low=Math.min(low,y);high=Math.max(high,y);
                }
                if(!land || high-low>64) continue;
                var plan=layout.fit(RuinPlan.SiteKey.land(island,slot),def.template(),seed,rotation,x,z,terrain,island.seaY,64);
                if(plan!=null) {plans.add(plan);return true;}
            }
        }
        net.exmo.sixty_seconds.SixtySeconds.LOGGER.warn("[60s] No safe major-building site: ecology={}, seed={}, radius={}",island.type,island.seed,island.radius);
        return false;
    }
}
