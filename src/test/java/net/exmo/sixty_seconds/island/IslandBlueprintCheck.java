package net.exmo.sixty_seconds.island;

import com.google.gson.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Rotation;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Load every authored resource, validate every stock aisle and replay each rotated footprint. */
public final class IslandBlueprintCheck {
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();int count=0,failed=0;
        try(var stream=IslandBlueprintCheck.class.getResourceAsStream("/data/sixty_seconds/island_blueprints/catalogue.json")) {
            var catalogue=JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8)).getAsJsonArray();
            for(var value:catalogue) {
                String key=value.getAsJsonObject().get("key").getAsString();
                try {
                    var layout=IslandBlueprints.load(key,false);
                    if(!layout.inaccessibleSupplies().isEmpty()) throw new AssertionError("inaccessible "+layout.inaccessibleSupplies());
                    for(var rotation:Rotation.values()) {
                        var p=layout.fit(new RuinPlan.SiteKey(false,0,0,73,count),count,73,rotation,1000,1000,(x,z)->86,80);
                        if(p==null) throw new AssertionError("cannot fit "+rotation);
                        OceanRuinCheck.check(p,false);
                    }
                    if(key.startsWith("expedition/") || key.startsWith("remnant/") || key.startsWith("common/") || key.startsWith("seabed/") || key.equals("coastal/station")) {
                        var wet=IslandBlueprints.load(key,true);
                        var p=wet.fit(new RuinPlan.SiteKey(true,0,0,73,count),count,73,Rotation.NONE,1000,1000,(x,z)->20,80);
                        if(p==null) throw new AssertionError("underwater access");
                        OceanRuinCheck.check(p,true);
                    }
                    count++;
                } catch(Throwable e) {failed++;System.out.println("FAIL "+key+" / "+e);}
            }
            if(count+failed!=213) throw new AssertionError("incomplete architecture catalogue "+(count+failed));
        }
        System.out.println("Blueprints passed="+count+" failed="+failed);
        if(failed>0) throw new AssertionError("Blueprint failures "+failed);
    }
}
