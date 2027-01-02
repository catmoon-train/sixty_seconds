package net.exmo.sixty_seconds.island;

import com.google.gson.*;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import net.minecraft.core.BlockPos;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Authored harbour layouts, with ecology palettes and functional exhibits loaded from JSON. */
final class IslandHarbours {
    record Design(String key,String name,int minRadius,int tier,List<BlockPos> berths,JsonObject data) {}
    private record Theme(Map<String,String> palette,List<String> preferred,JsonArray details) {}
    private record Key(String design,SixtySecondsIsland.Type type,boolean evacuation) {}
    private static final String ROOT="/data/sixty_seconds/island_blueprints/harbour/";
    private static final List<Design> DESIGNS=designsFromJson();
    private static final Map<SixtySecondsIsland.Type,Theme> THEMES=themesFromJson();
    // Bound expanded block plans as well as the authored catalogue; no worlds or chunks are retained.
    private static final Cache<Key,RuinPlan.Layout> LAYOUTS=CacheBuilder.newBuilder().maximumSize(48).build();
    static List<Design> designs() {return DESIGNS;}

    static List<Design> choices(SixtySecondsIsland island,int port) {
        var type=island.type==null?SixtySecondsIsland.Type.TROPICAL:island.type;
        var theme=Objects.requireNonNull(THEMES.get(type),"Missing harbour ecology "+type);
        long seed=OceanGeneration.mix(island.seed^0x484152424f5552L);
        int desired=island.radius<85?0:island.radius<160?1:island.radius<300?2:3;
        var result=new ArrayList<Design>();
        // Try every compatible plan at this size, then smaller sizes, before the legacy rescue landing.
        for(int tier=desired;tier>=0;tier--) {
            var group=new ArrayList<Design>();
            for(var d:DESIGNS) if(d.tier==tier && island.radius>=d.minRadius) group.add(d);
            int shift=group.isEmpty()?0:Math.floorMod(seed>>>8,group.size());
            Collections.rotate(group,-shift);
            if((seed&3)!=0) group.sort(Comparator.comparingInt(d->theme.preferred.contains(d.key)?0:1));
            // Two harbours on one island start with different plans within their preferred group.
            int preferred=(int)group.stream().filter(d->theme.preferred.contains(d.key)).count();
            if((seed&3)!=0 && preferred>1) Collections.rotate(group.subList(0,preferred),-port);
            else if(group.size()>1) Collections.rotate(group,-port);
            result.addAll(group);
        }
        return List.copyOf(result);
    }

    static RuinPlan.Layout layout(Design design,SixtySecondsIsland.Type type,boolean evacuation) {
        var actual=type==null?SixtySecondsIsland.Type.TROPICAL:type;
        return LAYOUTS.asMap().computeIfAbsent(new Key(design.key,actual,evacuation),key->{
            var theme=Objects.requireNonNull(THEMES.get(actual),"Missing harbour ecology "+actual);
            var data=design.data.deepCopy();
            for(var point:data.getAsJsonArray("theme_slots")) {
                var at=point.getAsJsonArray();
                for(var detail:theme.details) {
                    var row=detail.getAsJsonArray();var placed=new JsonArray();
                    placed.add(row.get(0).getAsInt()+at.get(0).getAsInt());
                    placed.add(row.get(1).getAsInt()+at.get(1).getAsInt());
                    placed.add(row.get(2).getAsInt()+at.get(2).getAsInt());
                    placed.add(row.get(3).getAsInt()+at.get(0).getAsInt());placed.add(row.get(4));
                    data.getAsJsonArray("blocks").add(placed);
                }
            }
            return IslandBlueprints.decode(data,false,design.key,theme.palette,evacuation || actual==SixtySecondsIsland.Type.EVACUATION);
        });
    }

    private static JsonObject read(String path) {
        try(var stream=IslandHarbours.class.getResourceAsStream(ROOT+path+".json")) {
            if(stream==null) throw new IllegalStateException("Missing harbour resource "+path);
            return JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8)).getAsJsonObject();
        } catch(IOException e) {throw new IllegalStateException("Cannot load harbour "+path,e);}
    }
    private static List<Design> designsFromJson() {
        var out=new ArrayList<Design>();var keys=new HashSet<String>();
        for(var value:read("layouts/catalogue").getAsJsonArray("layouts")) {
            String key=value.getAsString();var data=read("layouts/"+key);var berths=new ArrayList<BlockPos>();
            if(!keys.add(key)) throw new IllegalStateException("Duplicate harbour "+key);
            for(var point:data.getAsJsonArray("berths")) {
                var p=point.getAsJsonArray();berths.add(new BlockPos(p.get(0).getAsInt(),0,p.get(1).getAsInt()));
            }
            int tier=data.get("tier").getAsInt(),minRadius=data.get("min_radius").getAsInt();
            if(tier<0 || tier>3 || minRadius<0 || berths.isEmpty()) throw new IllegalStateException("Invalid harbour "+key);
            out.add(new Design(key,data.get("name").getAsString(),minRadius,tier,List.copyOf(berths),data));
        }
        return List.copyOf(out);
    }
    private static Map<SixtySecondsIsland.Type,Theme> themesFromJson() {
        var out=new EnumMap<SixtySecondsIsland.Type,Theme>(SixtySecondsIsland.Type.class);
        for(var entry:read("themes").entrySet()) {
            var data=entry.getValue().getAsJsonObject();var palette=new HashMap<String,String>();var preferred=new ArrayList<String>();
            data.getAsJsonObject("palette").entrySet().forEach(e->palette.put("$"+e.getKey(),e.getValue().getAsString()));
            for(var key:data.getAsJsonArray("preferred")) {
                String name=key.getAsString();
                if(DESIGNS.stream().noneMatch(d->d.key.equals(name))) throw new IllegalStateException("Unknown harbour preference "+name);
                preferred.add(name);
            }
            out.put(SixtySecondsIsland.Type.valueOf(entry.getKey()),new Theme(Map.copyOf(palette),List.copyOf(preferred),data.getAsJsonArray("details")));
        }
        for(var type:SixtySecondsIsland.Type.values()) if(type!=SixtySecondsIsland.Type.MEGASTRUCTURE && !out.containsKey(type))
            throw new IllegalStateException("Missing harbour theme "+type);
        return Collections.unmodifiableMap(out);
    }
}
