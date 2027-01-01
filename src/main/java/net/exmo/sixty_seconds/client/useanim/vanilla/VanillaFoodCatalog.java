package net.exmo.sixty_seconds.client.useanim.vanilla;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.exmo.sixty_seconds.SixtySeconds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 原版食物使用动画规格表，读取 {@code assets/sixty_seconds/itemanim/vanilla/items.json}。
 */
public final class VanillaFoodCatalog {

    private static final String DATA_PATH = "/assets/sixty_seconds/itemanim/vanilla/items.json";
    private static Map<Item, VanillaFoodSpec> byItem = Map.of();
    private static List<VanillaFoodSpec> all = List.of();

    static {
        load();
    }

    private VanillaFoodCatalog() {
    }

    private static void load() {
        try (InputStream stream = VanillaFoodCatalog.class.getResourceAsStream(DATA_PATH)) {
            if (stream == null) {
                SixtySeconds.LOGGER.error("[60s] Missing vanilla food animation data: {}", DATA_PATH);
                return;
            }
            JsonArray array = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonArray();
            Map<Item, VanillaFoodSpec> map = new HashMap<>();
            List<VanillaFoodSpec> list = new ArrayList<>();
            for (JsonElement element : array) {
                VanillaFoodSpec spec = parse(element.getAsJsonObject());
                if (spec == null) {
                    continue;
                }
                Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(spec.itemId()));
                if (item == null || item == Items.AIR) {
                    continue;
                }
                map.put(item, spec);
                list.add(spec);
            }
            byItem = Collections.unmodifiableMap(map);
            all = List.copyOf(list);
        } catch (Exception e) {
            SixtySeconds.LOGGER.error("[60s] Failed to load vanilla food animation data", e);
        }
    }

    private static VanillaFoodSpec parse(JsonObject object) {
        double[] bites = readDoubles(object, "bites");
        int[] colors = readInts(object, "colors");
        String itemId = getString(object, "item", "");
        String soundFallback = "itemanim." + (itemId.contains(":") ? itemId.substring(itemId.indexOf(':') + 1) : itemId);
        return new VanillaFoodSpec(
                getInt(object, "index", 0),
                itemId,
                getInt(object, "group", 0),
                getInt(object, "frames", 64),
                getInt(object, "ticks", 32),
                getDouble(object, "seconds", 2.0),
                bites,
                getInt(object, "maxBites", Math.max(1, bites.length)),
                getDouble(object, "width", 0.9),
                getDouble(object, "height", 0.8),
                getDouble(object, "depth", 0.45),
                colors,
                getString(object, "action", ""),
                getString(object, "model", null),
                getString(object, "sound", soundFallback)
        );
    }

    private static double[] readDoubles(JsonObject object, String key) {
        if (!object.has(key) || !object.get(key).isJsonArray()) {
            return new double[0];
        }
        JsonArray array = object.getAsJsonArray(key);
        double[] values = new double[array.size()];
        for (int i = 0; i < values.length; i++) {
            values[i] = array.get(i).getAsDouble();
        }
        return values;
    }

    private static int[] readInts(JsonObject object, String key) {
        if (!object.has(key) || !object.get(key).isJsonArray()) {
            return new int[0];
        }
        JsonArray array = object.getAsJsonArray(key);
        int[] values = new int[array.size()];
        for (int i = 0; i < values.length; i++) {
            values[i] = array.get(i).getAsInt();
        }
        return values;
    }

    private static int getInt(JsonObject object, String key, int fallback) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsInt() : fallback;
    }

    private static double getDouble(JsonObject object, String key, double fallback) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsDouble() : fallback;
    }

    private static String getString(JsonObject object, String key, String fallback) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : fallback;
    }

    public static VanillaFoodSpec find(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        return byItem.get(stack.getItem());
    }

    public static List<VanillaFoodSpec> all() {
        return all;
    }
}
