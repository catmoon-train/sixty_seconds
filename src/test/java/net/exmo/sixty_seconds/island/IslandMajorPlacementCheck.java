package net.exmo.sixty_seconds.island;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Rotation;
import java.util.*;

/** Full-size rooms, real rugged terrain and dense flesh landscapes must preserve major buildings. */
public final class IslandMajorPlacementCheck {
    private static void require(boolean v,String m) {if(!v)throw new AssertionError(m);}
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        var world=new OceanGeneration(73,80 , .02F,13);
        var wanted=EnumSet.allOf(SixtySecondsIsland.Type.class);wanted.remove(SixtySecondsIsland.Type.MEGASTRUCTURE);wanted.remove(SixtySecondsIsland.Type.EVACUATION);
        int count=0,fallbacks=0;
        for(int rx=-24;rx<=24 && !wanted.isEmpty();rx++)for(int rz=-24;rz<=24 && !wanted.isEmpty();rz++)
            for(var island:SixtySecondsOceanWorldGen.planRegion(rx,rz,world))if(island.radius>=280 && wanted.remove(island.type)) {
                var plans=OceanRuinPlanner.sites(island,world);
                var majors=plans.stream().filter(p->p.template()>=62000 && p.template()<63000).toList();
                require(!majors.isEmpty(),"large island has no mega "+island.type+" radius="+island.radius+" seed="+island.seed);
                if(majors.stream().anyMatch(p->p.template()>=62100))fallbacks++;
                for(var major:majors) {
                    require(!major.boxes().isEmpty(),"mega lost its supplies");
                    require(major.blocks().keySet().stream().mapToInt(p->p.getY()).max().orElse(0)>major.origin().getY()+30,"missing major vertical massing");
                    for(var other:plans)if(major!=other)require(!major.bounds().intersects(other.bounds()),"small building occupies mega footprint");
                }
                if(island.type==SixtySecondsIsland.Type.FLESH_MOUNTAIN)for(var landscape:OceanLandscapes.land(island,world))
                    for(var major:majors)require(!landscape.bounds().intersects(major.bounds()),"flesh scenery occupies major building");
                count++;System.out.println("MAJOR "+island.type+" radius="+island.radius+" mega="+majors.size()+" template="+majors.getFirst().template());
            }
        require(wanted.isEmpty(),"missing large ecology samples "+wanted);
        for(var def:IslandDistricts.definitions())if(def.kind().equals("mega_fallback")) {
            var json=OceanBlueprintResources.object("island_blueprints/"+def.key()+".json");
            for(boolean narrow:new boolean[]{false,true}) {
                var layout=IslandBlueprints.decode(narrow?json.getAsJsonObject("narrow"):json,false,def.key(),Map.of(),false);
                require(layout.inaccessibleSupplies().isEmpty(),"fallback supplies inaccessible "+def.key());
                for(var rotation:Rotation.values())require(layout.fit(new RuinPlan.SiteKey(false,0,0,73,0),def.template(),73,rotation,1000,1000,(x,z)->83,80,64)!=null,"fallback cannot fit "+def.key()+" "+rotation);
            }
        }
        System.out.println("IslandMajorPlacementCheck passed: "+count+" real large ecologies; fallback used="+fallbacks+"; 28 campuses x 2 footprints x 4 rotations");
    }
}
