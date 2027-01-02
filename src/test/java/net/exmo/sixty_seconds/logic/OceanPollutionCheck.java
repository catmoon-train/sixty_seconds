package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.island.WaterPollution;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.regex.Pattern;

/** Pollution biome tint consistency and actual-water-contact exposure regression checks. */
public final class OceanPollutionCheck {
    private static final Pattern WATER_COLOR = Pattern.compile("\\\"water_color\\\"\\s*:\\s*(\\d+)");

    public static void main(String[] args) throws IOException {
        require(WaterPollution.shaderCompatibleColor(0x718E29) == 0xFF8E40,
                "Spooklementary default water multiplier compensation");

        var colors = new HashSet<Integer>();
        for (WaterPollution type : WaterPollution.values()) {
            require(colors.add(type.color), "pollution colors must stay distinct: " + type.id());
            String path = "/data/sixty_seconds/worldgen/biome/pollution/" + type.id() + ".json";
            try (var input = OceanPollutionCheck.class.getResourceAsStream(path)) {
                require(input != null, "missing pollution biome " + path);
                String json = new String(input.readAllBytes(), StandardCharsets.UTF_8);
                var matcher = WATER_COLOR.matcher(json);
                require(matcher.find(), "missing water_color in " + path);
                require(Integer.parseInt(matcher.group(1)) == type.color, "biome/code water_color mismatch: " + type.id());
                require(!matcher.find(), "duplicate water_color in " + path);
            }
        }

        WaterPollution eye = WaterPollution.BLOOD;
        WaterPollution body = WaterPollution.NUCLEAR_WASTEWATER;
        require(OceanPollutionSystem.selectContactPollution(false, eye, false, body) == null,
                "biome alone must not expose a player without water contact");
        require(OceanPollutionSystem.selectContactPollution(true, body, false, null) == body,
                "body water contact should expose its biome");
        require(OceanPollutionSystem.selectContactPollution(false, null, true, eye) == eye,
                "eye water contact should expose its biome");
        require(OceanPollutionSystem.selectContactPollution(true, body, true, eye) == eye,
                "eye contact should select the water surrounding a fully submerged player");
        require(OceanPollutionSystem.selectContactPollution(true, null, true, null) == null,
                "clean water must not count as polluted-water exposure");

        System.out.println("OceanPollutionCheck passed: shader tints, biome colors and water-contact gating");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}