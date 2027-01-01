package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.entity.OceanFaunaEntity;
import net.exmo.sixty_seconds.entity.OceanFloorMonsterEntity;
import net.exmo.sixty_seconds.island.OceanSeabedTerrain.Type;

/** Shared habitat tables for arrival encounters and ordinary natural rolls. */
public final class OceanHabitatSpawns {
    private OceanHabitatSpawns() {}

    public static OceanFloorMonsterEntity.Variant floor(Type type, boolean alternate) {
        return switch (type) {
            case ABYSSAL_PLAIN, MUD_FLAT, GRAVEL_BASIN -> alternate ? OceanFloorMonsterEntity.Variant.HERMIT_CRAB : OceanFloorMonsterEntity.Variant.EEL;
            case KELP_FOREST, HYDRO_VENT, TUBE_WORM_FIELD, LAVA_SEEP -> alternate ? OceanFloorMonsterEntity.Variant.EEL : OceanFloorMonsterEntity.Variant.URCHIN;
            case CORAL_FIELD, SPONGE_BED -> alternate ? OceanFloorMonsterEntity.Variant.URCHIN : OceanFloorMonsterEntity.Variant.HERMIT_CRAB;
            case TRENCH, SINKHOLE, SCULK_ABYSS -> alternate ? OceanFloorMonsterEntity.Variant.LURKER : OceanFloorMonsterEntity.Variant.EEL;
            case RIDGE, ROCKY_OUTCROP, ICEFLOOR, CRYSTAL_BED -> alternate ? OceanFloorMonsterEntity.Variant.GUARDIAN : OceanFloorMonsterEntity.Variant.HERMIT_CRAB;
            case PRISMARINE_FIELD, ANCIENT_PAVEMENT -> alternate ? OceanFloorMonsterEntity.Variant.GUARDIAN : OceanFloorMonsterEntity.Variant.WRAITH;
            case SUNKEN_FOREST, WRECK_FIELD -> alternate ? OceanFloorMonsterEntity.Variant.WRAITH : OceanFloorMonsterEntity.Variant.HERMIT_CRAB;
        };
    }

    public static OceanFaunaEntity.Variant fauna(Type type, boolean alternate) {
        return switch (type) {
            case ABYSSAL_PLAIN -> alternate ? OceanFaunaEntity.Variant.MANTA_RAY : OceanFaunaEntity.Variant.NAUTILUS;
            case KELP_FOREST -> alternate ? OceanFaunaEntity.Variant.SEAHORSE : OceanFaunaEntity.Variant.BARRACUDA;
            case CORAL_FIELD -> alternate ? OceanFaunaEntity.Variant.LIONFISH : OceanFaunaEntity.Variant.PUFFERFISH;
            case TRENCH, SINKHOLE, SCULK_ABYSS -> alternate ? OceanFaunaEntity.Variant.JELLYFISH : OceanFaunaEntity.Variant.NAUTILUS;
            case RIDGE, ROCKY_OUTCROP -> alternate ? OceanFaunaEntity.Variant.IRON_CRAB : OceanFaunaEntity.Variant.MANTA_RAY;
            case HYDRO_VENT, LAVA_SEEP -> alternate ? OceanFaunaEntity.Variant.IRON_CRAB : OceanFaunaEntity.Variant.NAUTILUS;
            case MUD_FLAT, GRAVEL_BASIN -> alternate ? OceanFaunaEntity.Variant.STARFISH : OceanFaunaEntity.Variant.IRON_CRAB;
            case ICEFLOOR -> alternate ? OceanFaunaEntity.Variant.NAUTILUS : OceanFaunaEntity.Variant.JELLYFISH;
            case PRISMARINE_FIELD, ANCIENT_PAVEMENT -> alternate ? OceanFaunaEntity.Variant.NAUTILUS : OceanFaunaEntity.Variant.LIONFISH;
            case SUNKEN_FOREST -> alternate ? OceanFaunaEntity.Variant.SEAHORSE : OceanFaunaEntity.Variant.JELLYFISH;
            case CRYSTAL_BED -> alternate ? OceanFaunaEntity.Variant.NAUTILUS : OceanFaunaEntity.Variant.STARFISH;
            case TUBE_WORM_FIELD -> alternate ? OceanFaunaEntity.Variant.STARFISH : OceanFaunaEntity.Variant.JELLYFISH;
            case SPONGE_BED -> alternate ? OceanFaunaEntity.Variant.PUFFERFISH : OceanFaunaEntity.Variant.SEAHORSE;
            case WRECK_FIELD -> alternate ? OceanFaunaEntity.Variant.IRON_CRAB : OceanFaunaEntity.Variant.BARRACUDA;
        };
    }
}
