package net.exmo.sixty_seconds.client.useanim;

import com.google.gson.JsonParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Resolves by registry ID lazily, after mod item registration has finished. Client only. */
public final class ConsumableCatalog {
    private static final Map<String, ConsumableSpec> SPECS = load();
    private ConsumableCatalog() {}

    private static Map<String, ConsumableSpec> load() {
        var result = new LinkedHashMap<String, ConsumableSpec>();
        String path = "/assets/sixty_seconds/itemanim/consumables.json";
        try (var stream = ConsumableCatalog.class.getResourceAsStream(path)) {
            if (stream == null) throw new IllegalStateException("Missing " + path);
            var array = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonArray();
            for (var element : array) {
                var json = element.getAsJsonObject();
                var spec = new ConsumableSpec(json.get("id").getAsString(),
                        ConsumableSpec.Kind.valueOf(json.get("kind").getAsString()),
                        Integer.parseInt(json.get("body").getAsString(), 16),
                        Integer.parseInt(json.get("accent").getAsString(), 16),
                        Integer.parseInt(json.get("food").getAsString(), 16), json.get("ticks").getAsInt());
                if (result.put(spec.itemId(), spec) != null) throw new IllegalArgumentException("Duplicate " + spec.itemId());
            }
            return java.util.Collections.unmodifiableMap(result);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot load consumable models", e);
        }
    }

    public static ConsumableSpec find(ItemStack stack) {
        return stack.isEmpty() ? null : SPECS.get(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
    }

    public static List<ConsumableSpec> all() { return List.copyOf(SPECS.values()); }
}
