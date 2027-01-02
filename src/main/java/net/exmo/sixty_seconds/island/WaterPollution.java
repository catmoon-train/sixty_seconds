package net.exmo.sixty_seconds.island;

import java.util.Locale;
import net.exmo.sixty_seconds.SixtySeconds;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.biome.Biome;

/** Stable biome ids. Depth is rounded inward to vanilla's four-block biome cells. */
public enum WaterPollution {
    NUCLEAR_WASTEWATER(0x718E29, 28, 5, Hazard.RADIATION),
    WASTEWATER(0x596B43, 20, 3, Hazard.DISEASE),
    BLOOD(0xA62135, 24, 4, Hazard.BLEEDING),
    CRUDE_OIL(0x282F30, 12, 3, Hazard.SUFFOCATION),
    DIESEL(0x5B5340, 8, 2, Hazard.WEAKNESS),
    CHEMICAL_SOLVENT(0x8C69A3, 16, 4, Hazard.NAUSEA),
    ACID_DRAINAGE(0xB1B62A, 20, 4, Hazard.ACID),
    ALKALINE_EFFLUENT(0xA5C6AE, 16, 3, Hazard.ACID),
    HEAVY_METALS(0x667C87, 24, 4, Hazard.FATIGUE),
    MERCURY(0xA0AAA7, 20, 5, Hazard.TREMOR),
    COPPER(0x39A295, 20, 3, Hazard.WEAKNESS),
    IRON_RUST(0xAD663D, 16, 2, Hazard.FATIGUE),
    COAL_SLURRY(0x343B43, 16, 3, Hazard.DARKNESS),
    VOLCANIC_ASH(0x737976, 16, 2, Hazard.DARKNESS),
    SULFUR(0xCAC13B, 20, 4, Hazard.SUFFOCATION),
    THERMAL_DISCHARGE(0x4B9D99, 12, 2, Hazard.HEAT),
    CRYOGENIC_BRINE(0x8CC8E1, 20, 1, Hazard.COLD),
    HYPERSALINE(0x8EBDD0, 16, 1, Hazard.DEHYDRATION),
    MUD_SEDIMENT(0x8D7950, 12, 1, Hazard.SLOWNESS),
    SEWAGE(0x6B6240, 16, 3, Hazard.DISEASE),
    ALGAL_BLOOM(0x619A35, 12, 2, Hazard.SUFFOCATION),
    RED_TIDE(0xBA5944, 16, 4, Hazard.POISON),
    CYANOBACTERIA(0x299E82, 12, 4, Hazard.POISON),
    FUNGAL_SPORES(0x96789F, 16, 3, Hazard.NAUSEA),
    ROTTING_LEACHATE(0x706241, 20, 3, Hazard.HUNGER),
    PESTICIDE(0x96AC56, 16, 4, Hazard.POISON),
    FERTILIZER(0x85B56F, 12, 2, Hazard.HUNGER),
    MICROPLASTICS(0x8CABA6, 8, 1, Hazard.FATIGUE),
    SCULK_SEEPAGE(0x185563, 24, 4, Hazard.DARKNESS),
    ABYSSAL_ICHOR(0x473854, 28, 5, Hazard.DREAD);

    public enum Hazard { RADIATION, DISEASE, BLEEDING, SUFFOCATION, WEAKNESS, NAUSEA, ACID, FATIGUE, TREMOR,
        DARKNESS, HEAT, COLD, DEHYDRATION, SLOWNESS, POISON, HUNGER, DREAD }
    public final int color, depth, dose;
    public final Hazard hazard;
    WaterPollution(int color, int depth, int dose, Hazard hazard) {
        this.color=shaderCompatibleColor(color); this.depth=depth; this.dose=dose; this.hazard=hazard;
    }

    /** Compensate for Spooklementary v2.0.4's default 0.50/0.75/0.60 water multipliers. */
    public static int shaderCompatibleColor(int intendedColor) {
        double red=((intendedColor>>16)&0xff)/255.0;
        double green=((intendedColor>>8)&0xff)/255.0;
        double blue=(intendedColor&0xff)/255.0;
        double compensatedRed=red/(0.50*0.50);
        double compensatedGreen=green/(0.75*0.75);
        double compensatedBlue=blue/(0.60*0.60);
        double peak=Math.max(compensatedRed,Math.max(compensatedGreen,compensatedBlue));
        double scale=peak>1.0?1.0/peak:1.0;
        int r=(int)Math.round(Math.min(1.0,compensatedRed*scale)*255.0);
        int g=(int)Math.round(Math.min(1.0,compensatedGreen*scale)*255.0);
        int b=(int)Math.round(Math.min(1.0,compensatedBlue*scale)*255.0);
        return (r<<16)|(g<<8)|b;
    }
    public String id() { return name().toLowerCase(Locale.ROOT); }
    public String translation() { return "pollution.sixty_seconds."+id(); }
    public ResourceKey<Biome> biome() {
        return ResourceKey.create(Registries.BIOME,ResourceLocation.fromNamespaceAndPath(SixtySeconds.MOD_ID,"pollution/"+id()));
    }
    public static WaterPollution fromBiome(net.minecraft.core.Holder<Biome> biome) {
        var key=biome.unwrapKey().orElse(null);
        if(key==null || !key.location().getNamespace().equals(SixtySeconds.MOD_ID)) return null;
        String path=key.location().getPath();
        if(!path.startsWith("pollution/")) return null;
        try { return valueOf(path.substring(10).toUpperCase(Locale.ROOT)); }
        catch(IllegalArgumentException ignored) { return null; }
    }
}
