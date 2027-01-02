package net.exmo.sixty_seconds.island;

import com.google.gson.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Explicit, editable island masterplans and hand-authored voxel interiors. Resources contain no executable code. */
final class MegastructureBlueprints {
    private MegastructureBlueprints() {}
    record Feature(String form,int[] args) {}
    record Building(int x,int z,int rx,int rz,int floors,String room,String form) {}
    record Detail(String module,int x,int z) {}
    record Wear(int x,int y,int z,String block) {}
    record Blueprint(List<int[]> decks,List<Feature> features,List<Building> buildings,List<Detail> details,List<Wear> wear,
                     String room,String facade,String wall,String accent,String glass,String pavement) {}
    record Voxel(int x,int y,int z,BlockState state,boolean stock) {}
    private static final Map<MegastructureKind,Blueprint> PLANS=new EnumMap<>(MegastructureKind.class);
    private static final Map<MegastructureKind,Blueprint> LEGACY_PLANS=new EnumMap<>(MegastructureKind.class);
    private static final Map<String,List<Voxel>> ROOMS=new HashMap<>();
    static synchronized Blueprint load(MegastructureKind kind) {
        return load(kind,13);
    }
    static synchronized Blueprint load(MegastructureKind kind,int version) {
        return (version>=13?PLANS:LEGACY_PLANS).computeIfAbsent(kind,k->{
            var json=read((version>=13?"":"legacy_v12/")+k.key()+".json");
            var decks=new ArrayList<int[]>();for(var e:json.getAsJsonArray("decks")) {
                int[] r=ints(e.getAsJsonArray());if(r.length!=4||r[0]>r[2]||r[1]>r[3])throw new IllegalArgumentException("Invalid megastructure deck "+k);
                decks.add(r);
            }
            var features=new ArrayList<Feature>();for(var e:json.getAsJsonArray("landmarks")) {
                var a=e.getAsJsonObject();features.add(new Feature(a.get("form").getAsString(),ints(a.getAsJsonArray("args"))));
            }
            var buildings=new ArrayList<Building>();for(var e:json.getAsJsonArray("buildings")) {
                var a=e.getAsJsonObject();var at=ints(a.getAsJsonArray("at"));var size=ints(a.getAsJsonArray("half_size"));
                int floors=a.get("floors").getAsInt();if(at.length!=2||size.length!=2||floors<1||floors>9)throw new IllegalArgumentException("Invalid authored building "+k);
                buildings.add(new Building(at[0],at[1],size[0],size[1],floors,a.get("interior").getAsString(),a.has("form")?a.get("form").getAsString():"hall"));
            }
            var details=new ArrayList<Detail>();for(var e:json.getAsJsonArray("details")) {
                var a=e.getAsJsonObject();var at=ints(a.getAsJsonArray("at"));details.add(new Detail(a.get("module").getAsString(),at[0],at[1]));
            }
            var wear=new ArrayList<Wear>();for(var e:json.getAsJsonArray("wear")) {
                var a=e.getAsJsonObject();var at=ints(a.getAsJsonArray("at"));wear.add(new Wear(at[0],at[1],at[2],a.get("block").getAsString()));
            }
            var materials=json.getAsJsonObject("materials");
            return new Blueprint(List.copyOf(decks),List.copyOf(features),List.copyOf(buildings),List.copyOf(details),List.copyOf(wear),
                    json.get("interior").getAsString(),json.get("facade").getAsString(),materials.get("wall").getAsString(),materials.get("accent").getAsString(),materials.get("glass").getAsString(),
                    materials.has("pavement")?materials.get("pavement").getAsString():"minecraft:light_gray_concrete");
        });
    }
    static synchronized List<Voxel> room(String key) {
        return ROOMS.computeIfAbsent(key,k->{
            var json=read("rooms/"+k+".json");var palette=json.getAsJsonObject("palette");
            var states=new HashMap<Character,BlockState>();palette.entrySet().forEach(e->states.put(e.getKey().charAt(0),state(e.getValue().getAsString())));
            var output=new ArrayList<Voxel>();var layers=json.getAsJsonArray("layers");
            if(layers.size()>5)throw new IllegalArgumentException("Interior exceeds floor height "+k);
            for(int y=0;y<layers.size();y++) {var rows=layers.get(y).getAsJsonArray();
                if(rows.size()!=7)throw new IllegalArgumentException("Interior depth "+k);
                for(int z=0;z<7;z++) {String row=rows.get(z).getAsString();if(row.length()!=7)throw new IllegalArgumentException("Interior width "+k);
                    for(int x=0;x<7;x++) {char c=row.charAt(x);if(c==' ')continue;
                        if(c=='$')output.add(new Voxel(x-3,y+1,z-3,null,true));
                        else {var s=states.get(c);if(s==null)throw new IllegalArgumentException("Unknown interior symbol "+k+"/"+c);
                            output.add(new Voxel(x-3,y+1,z-3,s,false));}
                    }
                }
            }
            return List.copyOf(output);
        });
    }
    private static JsonObject read(String file) {
        return OceanBlueprintResources.object("megastructures/"+file);
    }
    private static int[] ints(JsonArray array) {int[] out=new int[array.size()];for(int i=0;i<out.length;i++)out[i]=array.get(i).getAsInt();return out;}
    static BlockState state(String encoded) {
        int split=encoded.indexOf('[');String id=split<0?encoded:encoded.substring(0,split);
        var location=ResourceLocation.parse(id);
        if(!BuiltInRegistries.BLOCK.containsKey(location))throw new IllegalArgumentException("Unknown blueprint block "+encoded);
        var state=BuiltInRegistries.BLOCK.get(location).defaultBlockState();
        if(split>=0)for(String pair:encoded.substring(split+1,encoded.length()-1).split(",")) {
            String[] kv=pair.split("=");var property=state.getBlock().getStateDefinition().getProperty(kv[0]);
            if(property==null)throw new IllegalArgumentException("Unknown blueprint property "+encoded);
            state=property(state,property,kv[1]);
        }
        return state;
    }
    private static <T extends Comparable<T>> BlockState property(BlockState state,Property<T> p,String value) {
        return state.setValue(p,p.getValue(value).orElseThrow(()->new IllegalArgumentException("Invalid blueprint property "+p.getName()+"="+value)));
    }
    static void sign(SignBlockEntity sign,int template,net.minecraft.core.HolderLookup.Provider registries) {
        var kind=Objects.requireNonNull(MegastructureKind.fromTemplate(template),"Unknown megastructure template");
        SignText text=new SignText().setColor(DyeColor.CYAN).setHasGlowingText(true)
                .setMessage(0,kind.displayName()).setMessage(1,Component.translatable("megastructure.sixty_seconds.sign.explore"))
                .setMessage(2,Component.literal("★".repeat(kind.stars))).setMessage(3,Component.translatable("megastructure.sixty_seconds.sign.exit"));
        var tag=new net.minecraft.nbt.CompoundTag();var ops=registries.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        var encoded=SignText.DIRECT_CODEC.encodeStart(ops,text).getOrThrow();tag.put("front_text",encoded);tag.put("back_text",encoded.copy());tag.putBoolean("is_waxed",true);
        sign.loadCustomOnly(tag,registries);
    }
}
