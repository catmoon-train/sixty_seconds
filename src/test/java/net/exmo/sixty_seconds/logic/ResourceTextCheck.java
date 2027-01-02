package net.exmo.sixty_seconds.logic;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Resource syntax, duplicate-key detection and translated argument formatting. */
public final class ResourceTextCheck {
    public static void main(String[] args) throws IOException {
        Path root = Path.of(".").toAbsolutePath().normalize();
        while (!Files.isDirectory(root.resolve("src/main/resources"))) {
            root = root.getParent();
            if (root == null) throw new IOException("Project resources not found");
        }
        int count = 0;
        try (var paths = Files.walk(root.resolve("src/main/resources"))) {
            for (Path file : paths.filter(p -> p.toString().endsWith(".json")).toList()) {
                try (var reader = new JsonReader(Files.newBufferedReader(file, StandardCharsets.UTF_8))) {
                    scan(reader, 0);
                    require(reader.peek() == JsonToken.END_DOCUMENT, "Trailing data in " + file);
                } catch (RuntimeException e) { throw new IOException("Invalid JSON " + file, e); }
                count++;
            }
        }
        Set<String> reference = null;
        Set<String> navigationKeys=new HashSet<>();
        java.util.Map<String,Integer> formats=new java.util.HashMap<>();
        try(var sources=Files.walk(root.resolve("src/main/java"))) {
            var pattern=java.util.regex.Pattern.compile("(?:sea[.]branch[.]|radar[.]sixty_seconds[.])[a-z_]+(?:[.][0-9])?(?="+Character.toString(34)+")");
            for(var source:sources.filter(p->p.toString().endsWith(".java")).toList()) {
                String content=Files.readString(source,StandardCharsets.UTF_8);var keys=pattern.matcher(content);
                while(keys.find()) navigationKeys.add(keys.group());
                String prefix=source.getFileName().toString().equals("OceanEventObjectives.java")?"sea.branch.":
                        source.getFileName().toString().equals("SeaChartFullScreen.java")?"radar.sixty_seconds.":null;
                if(prefix!=null) {
                    String marker="text(\"";int start=0;
                    while((start=content.indexOf(marker,start))>=0) {start+=marker.length();int end=content.indexOf('\"',start);
                        if(end>start) navigationKeys.add(prefix+content.substring(start,end));}
                }
            }
        }
        for(String group:new String[]{"route_choice.","trial_choice.","blockade_choice.","rivalry_choice."})
            for(int n=0;n<2;n++) navigationKeys.add("sea.branch."+group+n);
        for(int n=0;n<3;n++) navigationKeys.add("sea.branch.source."+n);
        for(var pollution:net.exmo.sixty_seconds.island.WaterPollution.values()) {
            var path=root.resolve("src/main/resources/data/sixty_seconds/worldgen/biome/pollution/"+pollution.id()+".json");
            var biome=JsonParser.parseString(Files.readString(path,StandardCharsets.UTF_8)).getAsJsonObject();
            require(biome.getAsJsonObject("effects").get("water_color").getAsInt()==pollution.color,"Pollution biome tint "+pollution.id());
        }
        for (String locale : new String[]{"en_us", "zh_cn", "zh_tw"}) {
            Path path = root.resolve("src/main/resources/assets/sixty_seconds/lang/" + locale + ".json");
            JsonObject language;
            try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                language = JsonParser.parseReader(reader).getAsJsonObject();
            }
            Set<String> added = new HashSet<>();
            for(var kind:net.exmo.sixty_seconds.island.MegastructureKind.values())
                require(language.has("megastructure.sixty_seconds."+kind.key()),"Missing megastructure name "+locale+"/"+kind.key());
            for(String key:navigationKeys) require(language.has(key),"Missing radar/branch text "+locale+"/"+key);
            for(var entry:language.entrySet()) if(entry.getKey().startsWith("sea.branch.") || entry.getKey().startsWith("radar.sixty_seconds.")) {
                String key=entry.getKey(),value=entry.getValue().getAsString();
                int arguments=(int)java.util.regex.Pattern.compile("%(?:[0-9]+[$])?s").matcher(value).results().count();
                Integer previous=formats.putIfAbsent(key,arguments);require(previous==null || previous==arguments,"Radar/branch argument mismatch "+locale+"/"+key);
                Object[] values=new Object[arguments];java.util.Arrays.fill(values,"ARG");
                require(String.format(Locale.ROOT,value,values).equals(net.minecraft.network.chat.Component.translatableWithFallback("sixty_seconds.resource_check",value,values).getString()),
                        "Radar/branch Minecraft formatting "+locale+"/"+key);
            }
            for(var pollution:net.exmo.sixty_seconds.island.WaterPollution.values())
                require(language.has(pollution.translation()),"Missing pollution text "+locale+"/"+pollution.id());
            for(String key:new String[]{"treatment","auction","loads","mooring","no_condition","selftest","free_repair"})
                require(language.has("sea.service."+key),"Missing service text "+locale+"/"+key);
            for(String group:new String[]{"rescue","load","treat","bid"}) for(int choice=0;choice<3;choice++)
                require(language.has("sea.service."+group+"."+choice),"Missing service choice "+locale+"/"+group+"/"+choice);
            for(int event=81;event<=100;event++) for(int branch=0;branch<2;branch++) {
                String weather=OceanEventWeather.profile(event,branch);
                require(language.has("sea.weather."+weather) && language.has("sea.weather."+weather+".advice"),"Weather branch translation "+locale+"/"+weather);
            }
            try(var sources=Files.walk(root.resolve("src/main/java"))) {
                var keyPattern=java.util.regex.Pattern.compile("sea[.]play[.][a-z_]+");
                for(var source:sources.filter(p->p.toString().endsWith(".java")).toList()) {
                    var keys=keyPattern.matcher(Files.readString(source,StandardCharsets.UTF_8));
                    while(keys.find()) require(language.has(keys.group()),"Missing gameplay text "+locale+"/"+keys.group());
                }
            }
            for (var entry : language.entrySet()) {
                String key = entry.getKey(), value = entry.getValue().getAsString();
                boolean playerExplanation=key.startsWith("sea.") && !key.startsWith("sea.debug.")
                        || key.startsWith("tooltip.") && !key.contains("_wand") && !key.contains("_spawner")
                        || key.endsWith(".desc");
                if(playerExplanation) {
                    String lower=value.toLowerCase(Locale.ROOT);
                    for(String internal:new String[]{"已加载", "已載入", "已加載", "区块卸载", "區塊卸載", "状态机", "狀態機",
                            "生命周期", "生命週期", "持久化", "配额账本", "配額帳本", "uuid", "nbt",
                            "loaded chunk", "unloaded chunk", "state machine", "spawn slot", "persistent ledger", "pve"})
                        require(!lower.contains(internal),"Implementation detail in player explanation "+locale+"/"+key+": "+internal);
                }
                if (key.startsWith("message.sixty_seconds.nest.hint.")) added.add(key);
                if (key.startsWith("message.sixty_seconds.encounter.")) {
                    String formatted = String.format(Locale.ROOT, value, "TEST_ENTITY");
                    require(formatted.contains("TEST_ENTITY"), "Missing encounter argument " + locale + "/" + key);
                    require(formatted.equals(net.minecraft.network.chat.Component.translatableWithFallback(
                            "sixty_seconds.resource_check", value, "TEST_ENTITY").getString()),
                            "Minecraft encounter formatting " + locale + "/" + key);
                }
            }
            require(added.size() == 25, "Species hints " + locale);
            Set<String> stories=new HashSet<>();
            for(int event=1;event<=100;event++) {
                String key=String.format(Locale.ROOT,"sea.event.e%03d.story",event);
                require(language.has(key),"Missing sea story "+locale+"/"+key);
                String story=language.get(key).getAsString();
                require(stories.add(story),"Repeated sea story "+locale+"/"+key);
                require(story.split("\n\n").length>=2,"Story paragraphs "+locale+"/"+key);
                for(String note:new String[]{"不先强加疾病", "事件源", "状态机", "配额", "冷却账本", "代码里", "服务器端", "服务端"})
                    require(!story.contains(note),"Design note in player story "+locale+"/"+key);
            }
            if (reference == null) reference = added;
            else require(reference.equals(added), "Species hint translation coverage " + locale);
            for (String gate : new String[]{"aircraft_1", "sacrifice_1", "omni_tonic"}) {
                String text = language.get("tech.sixty_seconds.gate." + gate).getAsString();
                String formatted = String.format(Locale.ROOT, text, 1, 2, 3);
                require(formatted.equals(net.minecraft.network.chat.Component.translatableWithFallback(
                        "sixty_seconds.resource_check", text, 1, 2, 3).getString()), "Minecraft gate formatting " + locale);
                require(formatted.contains("1/2") && formatted.contains("3"), "Gate arguments " + locale);
                if (!gate.equals("omni_tonic")) require(formatted.contains(gate.equals("aircraft_1") ? "70%" : "45%"), "Gate percentage " + locale);
            }
        }
        Path assets=root.resolve("src/main/resources/assets/sixty_seconds");
        var item=javax.imageio.ImageIO.read(assets.resolve("textures/item/navigation_radar.png").toFile());
        require(item.getWidth()==64 && item.getHeight()==1024,"Radar animation strip dimensions");
        Set<Integer> frames=new HashSet<>();
        for(int n=0;n<16;n++) frames.add(java.util.Arrays.hashCode(item.getRGB(0,n*64,64,64,null,0,64)));
        require(frames.size()==16,"Radar animation has repeated or blank frames");
        var animation=JsonParser.parseString(Files.readString(assets.resolve("textures/item/navigation_radar.png.mcmeta"))).getAsJsonObject().getAsJsonObject("animation");
        require(animation.get("frametime").getAsInt()==4,"Radar item animation cadence");
        for(String name:new String[]{"scope","mask"}) {
            var texture=javax.imageio.ImageIO.read(assets.resolve("textures/gui/navigation_radar_"+name+".png").toFile());
            require(texture.getWidth()==256 && texture.getHeight()==256,"Radar GUI dimensions");
            if(name.equals("mask")) require(texture.getRGB(0,0)>>>24==255 && texture.getRGB(130,130)>>>24==0,"Radar circular clipping mask");
        }
        var model=JsonParser.parseString(Files.readString(assets.resolve("models/item/sea_chart.json"))).getAsJsonObject();
        require(model.getAsJsonObject("textures").get("layer0").getAsString().equals("sixty_seconds:item/navigation_radar"),"Radar item model texture");
        var overrides=JsonParser.parseString(Files.readString(assets.resolve("models/item/star_map.json"))).getAsJsonObject().getAsJsonArray("overrides");
        require(overrides.size()==1 && overrides.get(0).getAsJsonObject().getAsJsonObject("predicate").has("sixty_seconds:ocean_radar"),"Ocean star map radar model override");
        System.out.println("ResourceTextCheck passed, " + count + " JSON files, no duplicate keys, 3 languages, 25 species hints and 100 distinct paragraph stories per language");
    }

    private static void scan(JsonReader reader, int depth) throws IOException {
        require(depth <= 64, "Resource JSON nesting is excessive");
        switch (reader.peek()) {
            case BEGIN_OBJECT -> {
                reader.beginObject();
                Set<String> names = new HashSet<>();
                while (reader.hasNext()) {
                    String name = reader.nextName();
                    require(names.add(name), "Duplicate key " + name + " at " + reader.getPath());
                    scan(reader, depth + 1);
                }
                reader.endObject();
            }
            case BEGIN_ARRAY -> { reader.beginArray(); while (reader.hasNext()) scan(reader, depth + 1); reader.endArray(); }
            case STRING, NUMBER -> reader.nextString();
            case BOOLEAN -> reader.nextBoolean();
            case NULL -> reader.nextNull();
            default -> throw new IOException("Unexpected token at " + reader.getPath());
        }
    }
    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
