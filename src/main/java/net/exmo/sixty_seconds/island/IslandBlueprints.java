package net.exmo.sixty_seconds.island;

import com.google.gson.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Independently authored, complete architecture catalogue. Never loads Lost Cities resources or APIs. */
final class IslandBlueprints {
    private IslandBlueprints() {}
    private static final Map<String,String> TEMPLATE_KEYS=templateKeys();
    private static Map<String,String> templateKeys() {
        try(var stream=IslandBlueprints.class.getResourceAsStream(
                "/data/sixty_seconds/island_blueprints/template_keys.json")) {
            if(stream==null) throw new IllegalStateException("Missing island template mapping");
            var keys=new HashMap<String,String>();
            JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8)).getAsJsonObject()
                    .entrySet().forEach(entry->keys.put(entry.getKey(),entry.getValue().getAsString()));
            return Map.copyOf(keys);
        } catch(IOException e) {throw new IllegalStateException("Cannot load island template mapping",e);}
    }
    static RuinPlan.Layout template(String family,int id,boolean wet) {
        String key=TEMPLATE_KEYS.get(family+"/"+id);
        if(key==null) throw new IllegalArgumentException("Unknown island template "+family+"/"+id);
        return load(key,wet);
    }
    static RuinPlan.Layout load(String key,boolean wet) {
        boolean compact=key.endsWith("#compact");
        String path="/data/sixty_seconds/island_blueprints/"+(compact?key.substring(0,key.length()-8):key)+".json";
        try(var stream=IslandBlueprints.class.getResourceAsStream(path)) {
            if(stream==null) throw new IllegalStateException("Missing island blueprint "+key);
            var data=JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8)).getAsJsonObject();
            if(compact) data=data.getAsJsonObject("compact");
            return decode(data,wet,key,Map.of(),false);
        } catch(IOException e) {throw new IllegalStateException("Cannot load island blueprint "+key,e);}
    }
    static RuinPlan.Layout decode(JsonObject data,boolean wet,String key,Map<String,String> palette,boolean noSupplies) {
        var p=new RuinPlan.Layout();
        if(data.has("foundation")) {
            if(data.get("foundation").getAsString().equals("harbour")) p.allowHarbour();
            else p.useFootprintFoundation();
        }
        var materials=new HashMap<String,BlockState>();
        for(var value:data.getAsJsonArray("blocks")) {
            var row=value.getAsJsonArray();int y=row.get(1).getAsInt(),z=row.get(2).getAsInt();
            String material=row.get(4).getAsString();
            if(material.startsWith("$")) material=Objects.requireNonNull(palette.get(material),"Missing harbour palette entry "+material);
            var state=materials.computeIfAbsent(material,id->state(id,wet));
            for(int x=row.get(0).getAsInt();x<=row.get(3).getAsInt();x++) p.set(new BlockPos(x,y,z),state);
        }
        for(var value:data.getAsJsonArray("steps")) {
            var a=value.getAsJsonArray();
            var at=new BlockPos(a.get(0).getAsInt(),a.get(1).getAsInt(),a.get(2).getAsInt());
            p.step(at,Direction.byName(a.get(3).getAsString()));
            if(wet) p.set(at,p.getBlockState(at).setValue(
                    net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED,true));
        }
        for(var value:data.getAsJsonArray("stocks")) {
            if(noSupplies) break;
            var a=value.getAsJsonArray();
            if(!p.stock(a.get(0).getAsInt(),a.get(1).getAsInt(),a.get(2).getAsInt(),
                    new RuinPlan.Supply(a.get(4).getAsBoolean(),false,a.get(5).getAsBoolean(),a.get(3).getAsString())))
                throw new IllegalStateException("Invalid blueprint stock "+key+" / "+a);
        }
        for(var value:data.getAsJsonArray("guards")) {var a=value.getAsJsonArray();p.guard(a.get(0).getAsInt(),a.get(1).getAsInt());}
        return p;
    }
    private static BlockState state(String input,boolean wet) {
        int start=input.indexOf('[');String id=start<0?input:input.substring(0,start);
        var block=BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(id));
        if(block==Blocks.AIR && !id.equals("air")) throw new IllegalArgumentException("Unknown blueprint material "+input);
        BlockState state=block.defaultBlockState();
        if(start>=0) for(String field:input.substring(start+1,input.length()-1).split(",")) {
            String[] pair=field.split("=");var property=block.getStateDefinition().getProperty(pair[0]);
            if(property==null) throw new IllegalArgumentException("Unknown blueprint property "+input);
            state=property(state,property,pair[1]);
        }
        if(wet && state.isAir()) return Blocks.WATER.defaultBlockState();
        var waterlogged=net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;
        return wet && state.hasProperty(waterlogged)?state.setValue(waterlogged,true):state;
    }
    private static <T extends Comparable<T>> BlockState property(BlockState state,Property<T> property,String value) {
        return state.setValue(property,property.getValue(value).orElseThrow(()->new IllegalArgumentException("Invalid block property "+value)));
    }
}
