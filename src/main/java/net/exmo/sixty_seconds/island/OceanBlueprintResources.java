package net.exmo.sixty_seconds.island;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Immutable compressed snapshot: worldgen never reopens loose files while an IDE rebuilds resources. */
public final class OceanBlueprintResources {
    private static final String ROOT="/data/sixty_seconds/";
    private static final Map<String,byte[]> DATA=load();
    private OceanBlueprintResources() {}
    public static void validate() {
        for(var row:json("island_blueprints/catalogue.json").getAsJsonArray())
            require("island_blueprints/"+row.getAsJsonObject().get("key").getAsString()+".json");
        object("island_blueprints/template_keys.json").entrySet().forEach(e->require("island_blueprints/"+e.getValue().getAsString()+".json"));
        for(var type:OceanSeabedTerrain.Type.values()) require("island_blueprints/seabed/"+type.name().toLowerCase(Locale.ROOT)+".json");
        for(var type:SixtySecondsIsland.Type.values()) if(type!=SixtySecondsIsland.Type.MEGASTRUCTURE) {
            require("island_blueprints/small/"+type.name().toLowerCase(Locale.ROOT)+".json");
            require("island_blueprints/harbour/"+type.name().toLowerCase(Locale.ROOT)+".json");
        }
        for(var kind:MegastructureKind.values()) {require("megastructures/"+kind.key()+".json");require("megastructures/legacy_v12/"+kind.key()+".json");}
        for(var entry:json("island_blueprints/expansion.json").getAsJsonArray()) require("island_blueprints/"+entry.getAsJsonObject().get("key").getAsString()+".json");
        for(var key:object("island_blueprints/harbour/layouts/catalogue.json").getAsJsonArray("layouts")) require("island_blueprints/harbour/layouts/"+key.getAsString()+".json");
        require("island_blueprints/harbour/themes.json");
    }
    private static void require(String path) {if(!DATA.containsKey(path)) throw new IllegalStateException("Missing ocean blueprint "+path);}
    static JsonObject object(String path) {
        return json(path).getAsJsonObject();
    }
    static JsonElement json(String path) {
        var bytes=DATA.get(path);
        if(bytes==null) throw new IllegalStateException("Blueprint absent from ocean bundle: "+path+"; rebuild resources before launching");
        try(var in=new GZIPInputStream(new ByteArrayInputStream(bytes));var reader=new InputStreamReader(in,StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader);
        } catch(IOException e) {throw new IllegalStateException("Invalid bundled blueprint "+path,e);}
    }
    static Set<String> paths() {return DATA.keySet();}
    private static Map<String,byte[]> load() {
        try(var resource=OceanBlueprintResources.class.getResourceAsStream(ROOT+"ocean_blueprints.bin")) {
            if(resource==null) throw new IllegalStateException("Missing ocean blueprint bundle; run processResources before launching");
            var in=new DataInputStream(new BufferedInputStream(resource));
            if(in.readInt()!=0x36305342) throw new IOException("Invalid ocean bundle header");
            int count=in.readInt();if(count<1 || count>4096) throw new IOException("Invalid ocean bundle count");
            var data=new HashMap<String,byte[]>();long total=0;
            for(int n=0;n<count;n++) {
                String key=in.readUTF();int length=in.readInt();total+=length;
                if(length<1 || length>16_000_000 || total>64_000_000 || key.contains("..")) throw new IOException("Invalid ocean bundle entry "+key);
                byte[] bytes=in.readNBytes(length);
                if(bytes.length!=length || data.put(key,bytes)!=null) throw new IOException("Truncated or duplicate ocean blueprint "+key);
            }
            if(in.read()!=-1) throw new IOException("Trailing ocean bundle data");
            for(String essential:new String[]{"island_blueprints/catalogue.json","island_blueprints/template_keys.json","island_blueprints/expansion.json"})
                if(!data.containsKey(essential)) throw new IOException("Missing ocean catalogue "+essential);
            return Collections.unmodifiableMap(data);
        } catch(IOException e) {throw new IllegalStateException("Cannot load ocean blueprint snapshot",e);}
    }
}
