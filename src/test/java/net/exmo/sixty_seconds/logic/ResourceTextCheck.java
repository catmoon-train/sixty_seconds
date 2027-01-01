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
