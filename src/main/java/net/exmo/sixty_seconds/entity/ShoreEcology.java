package net.exmo.sixty_seconds.entity;

/** Bounded sensing preferences. Each animal samples at most six loaded columns per decision. */
public final class ShoreEcology {
    public enum Habitat { SHORE, CANOPY, SHADE, ROCK, SOIL, STRUCTURE, QUIET, OPEN_WATER }
    public record Profile(Habitat habitat, int alarmRange, int wanderRange, int height,
                          boolean soundSensitive, boolean lightSensitive, boolean guardsNest) {
        public boolean alarm(double distanceSquared, boolean crouching, boolean moving, boolean sprinting, int light) {
            boolean nearby = distanceSquared < alarmRange * alarmRange && !crouching
                    && (!soundSensitive || moving || sprinting);
            return nearby || lightSensitive && light > 10;
        }
    }
    private ShoreEcology() {}
    public static Profile profile(ShoreSpecies species) {
        return switch (species) {
            case COCONUT_CRAB -> p(Habitat.SHORE, 5, 4, 0);
            case MUD_BIRD -> p(Habitat.SHORE, 7, 6, 0);
            case CINDER_LIZARD -> p(Habitat.SHADE, 4, 3, 0);
            case REEF_SCALLOP -> p(Habitat.SHORE, 3, 0, 0);
            case FROST_SEAL -> p(Habitat.SHORE, 6, 5, 0);
            case CRAG_RAM -> p(Habitat.ROCK, 6, 7, 0);
            case GLIDER -> p(Habitat.CANOPY, 5, 6, 4);
            case RUBBLE_BEETLE -> p(Habitat.SOIL, 3, 3, 0);
            case STORE_RAT -> p(Habitat.STRUCTURE, 4, 4, 0);
            case PIPE_RAT -> p(Habitat.STRUCTURE, 5, 5, 0);
            case OIL_BIRD -> p(Habitat.SHORE, 7, 7, 3);
            case WATCH_DOG -> new Profile(Habitat.STRUCTURE, 7, 5, 0, true, false, true);
            case BLIND_RAY -> new Profile(Habitat.OPEN_WATER, 6, 5, 0, true, false, false);
            case RED_LIZARD -> new Profile(Habitat.ROCK, 5, 3, 0, false, false, true);
            case SAIL_GULL -> p(Habitat.STRUCTURE, 6, 7, 4);
            case CRYSTAL_BAT -> new Profile(Habitat.SHADE, 4, 5, 3, false, true, false);
            case MUD_MUSSEL -> new Profile(Habitat.SHADE, 3, 0, 0, false, true, false);
            case DUNE_HARE -> p(Habitat.SHADE, 8, 6, 0);
            case ASH_CROW -> p(Habitat.STRUCTURE, 7, 6, 3);
            case ECHO_MOTH -> new Profile(Habitat.QUIET, 5, 4, 2, true, false, false);
            case STONE_CRAB -> p(Habitat.ROCK, 4, 3, 0);
            case RIVET_CRAB -> p(Habitat.STRUCTURE, 5, 4, 0);
            case MARSH_BIRD -> p(Habitat.SOIL, 7, 5, 0);
            case CABLE_GULL -> p(Habitat.STRUCTURE, 6, 6, 5);
            case FILTER_CLAM -> p(Habitat.SHORE, 4, 0, 0);
        };
    }
    private static Profile p(Habitat habitat, int alarm, int wander, int height) {
        return new Profile(habitat, alarm, wander, height, false, false, false);
    }
}
