package net.exmo.sixty_seconds.entity;

import net.exmo.sixty_seconds.island.SixtySecondsIsland.Type;
import net.exmo.sixty_seconds.registry.ModItems;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.Locale;

/** 物种标识按名称持久化，海图类型顺序独立。 */
public enum ShoreSpecies {
    COCONUT_CRAB(Type.TROPICAL, Body.CRAB),
    MUD_BIRD(Type.MARSH, Body.BIRD),
    CINDER_LIZARD(Type.VOLCANIC, Body.LIZARD),
    REEF_SCALLOP(Type.CORAL, Body.CLAM),
    FROST_SEAL(Type.FROST, Body.SEAL),
    CRAG_RAM(Type.PLATEAU, Body.RAM),
    GLIDER(Type.JUNGLE, Body.GLIDER),
    RUBBLE_BEETLE(Type.BARREN, Body.BEETLE),
    STORE_RAT(Type.RUINS, Body.RAT),
    PIPE_RAT(Type.QUARANTINE, Body.RAT),
    OIL_BIRD(Type.OIL, Body.GULL),
    WATCH_DOG(Type.MILITARY, Body.DOG),
    BLIND_RAY(Type.ABYSS, Body.RAY),
    RED_LIZARD(Type.INFERNO, Body.LIZARD),
    SAIL_GULL(Type.FORSAKEN, Body.GULL),
    CRYSTAL_BAT(Type.CRYSTAL, Body.BAT),
    MUD_MUSSEL(Type.SWAMP, Body.CLAM),
    DUNE_HARE(Type.MESA, Body.HARE),
    ASH_CROW(Type.ASHEN, Body.GULL),
    ECHO_MOTH(Type.SCULK, Body.MOTH),
    STONE_CRAB(Type.DIAMOND, Body.CRAB),
    RIVET_CRAB(Type.SALT_DOCK, Body.CRAB),
    MARSH_BIRD(Type.RECLAIMED_FARM, Body.BIRD),
    CABLE_GULL(Type.WIND_FARM, Body.GULL),
    FILTER_CLAM(Type.QUARANTINE_SHIP, Body.CLAM);

    public enum Body { CRAB, BIRD, LIZARD, CLAM, SEAL, RAM, GLIDER, BEETLE, RAT, GULL, DOG, RAY, BAT, HARE, MOTH }
    public final Type island;
    public final Body body;
    public final String key;
    private static final ShoreSpecies[] ALL = values();

    ShoreSpecies(Type island, Body body) {
        this.island = island;
        this.body = body;
        key = name().toLowerCase(Locale.ROOT);
    }

    public static ShoreSpecies byId(int id) { return ALL[Math.floorMod(id, ALL.length)]; }
    public static ShoreSpecies of(Type type) {
        for (var s : ALL) if (s.island == type) return s;
        return null;
    }

    public boolean aquatic() { return body == Body.CLAM || body == Body.RAY; }
    public boolean flying() {
        return switch (body) {
            case GLIDER, GULL, BAT, MOTH -> true;
            default -> false;
        };
    }

    public Block trace() {
        return switch (body) {
            case CRAB, CLAM, SEAL, RAY -> Blocks.DEAD_BRAIN_CORAL_BLOCK;
            case BIRD, GULL, GLIDER, MOTH, BAT -> Blocks.HAY_BLOCK;
            case LIZARD, BEETLE -> Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS;
            default -> Blocks.PACKED_MUD;
        };
    }

    public Block trace(int terrainVersion) {
        if (terrainVersion < 7) return trace();
        return switch (this) {
            case COCONUT_CRAB -> Blocks.SANDSTONE;
            case MUD_BIRD -> Blocks.PACKED_MUD;
            case CINDER_LIZARD -> Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS;
            case REEF_SCALLOP -> Blocks.DEAD_TUBE_CORAL_BLOCK;
            case FROST_SEAL -> Blocks.BLUE_ICE;
            case CRAG_RAM -> Blocks.ANDESITE;
            case GLIDER -> Blocks.HAY_BLOCK;
            case RUBBLE_BEETLE -> Blocks.COARSE_DIRT;
            case STORE_RAT -> Blocks.MUD_BRICKS;
            case PIPE_RAT -> Blocks.POLISHED_DEEPSLATE;
            case OIL_BIRD -> Blocks.GRAY_TERRACOTTA;
            case WATCH_DOG -> Blocks.GRAY_WOOL;
            case BLIND_RAY -> Blocks.DEAD_BRAIN_CORAL_BLOCK;
            case RED_LIZARD -> Blocks.CHISELED_POLISHED_BLACKSTONE;
            case SAIL_GULL -> Blocks.WHITE_WOOL;
            case CRYSTAL_BAT -> Blocks.CALCITE;
            case MUD_MUSSEL -> Blocks.MUD;
            case DUNE_HARE -> Blocks.CUT_SANDSTONE;
            case ASH_CROW -> Blocks.COAL_BLOCK;
            case ECHO_MOTH -> Blocks.MOSS_BLOCK;
            case STONE_CRAB -> Blocks.TUFF;
            case RIVET_CRAB -> Blocks.OXIDIZED_CUT_COPPER;
            case MARSH_BIRD -> Blocks.MUDDY_MANGROVE_ROOTS;
            case CABLE_GULL -> Blocks.LIGHT_GRAY_WOOL;
            case FILTER_CLAM -> Blocks.DEAD_BUBBLE_CORAL_BLOCK;
        };
    }

    public Item reward(boolean killed, boolean rare) {
        return switch (this) {
            case COCONUT_CRAB, RIVET_CRAB -> killed ? ModItems.RAW_CRAB_MEAT.get() : ModItems.SHELL_FLAKE.get();
            case MUD_BIRD, MARSH_BIRD -> killed ? ModItems.NEST_DOWN.get() : ModItems.MARSH_EGG.get();
            case REEF_SCALLOP, MUD_MUSSEL, FILTER_CLAM -> ModItems.FILTER_MEMBRANE.get();
            case CINDER_LIZARD, RED_LIZARD -> ModItems.HEAT_HIDE.get();
            case FROST_SEAL, OIL_BIRD -> ModItems.MARINE_FAT.get();
            case CRAG_RAM -> killed ? Items.MUTTON : Items.WHITE_WOOL;
            case DUNE_HARE -> killed ? Items.RABBIT : Items.RABBIT_HIDE;
            case GLIDER -> ModItems.SIXTY_SECONDS_DRIED_FRUIT;
            case RUBBLE_BEETLE, STONE_CRAB -> ModItems.SHELL_FLAKE.get();
            case STORE_RAT -> Items.WHEAT_SEEDS;
            case WATCH_DOG, PIPE_RAT -> ModItems.SIXTY_SECONDS_RAG;
            case BLIND_RAY, CRYSTAL_BAT -> rare ? ModItems.VIBRATION_FILM.get() : ModItems.SIXTY_SECONDS_SCRAP;
            case SAIL_GULL -> Items.STRING;
            case ASH_CROW -> ModItems.SIXTY_SECONDS_SCRAP;
            case ECHO_MOTH -> ModItems.NEST_DOWN.get();
            case CABLE_GULL -> ModItems.SIXTY_SECONDS_WIRE;
        };
    }
}
