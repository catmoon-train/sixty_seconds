package net.exmo.sixty_seconds.client.useanim;

/** Model identity; previewTicks documents the defaults, never overrides gameplay timing. */
public record ConsumableSpec(String itemId, Kind kind, int body, int accent, int food, int previewTicks) {
    public enum Kind {
        CAN, POUCH, BAR, BISCUIT, MEAT, TENTACLE, VEGETABLE, BERRY,
        BOWL, NOODLES, BAMBOO, CAKE, SUSHI, MEATBALL,
        BOTTLE, CARTON, CUP, THERMOS, PILLS, TONIC, SYRINGE,
        BANDAGE, PATCH, SPLINT, MEDKIT, HERB, BLOOD_BAG;

        public boolean vessel() {
            return this == CAN || this == BOWL || this == NOODLES || this == BAMBOO;
        }

        public boolean drink() {
            return this == BOTTLE || this == CARTON || this == CUP || this == THERMOS || this == TONIC;
        }

        public boolean treatment() {
            return this == BANDAGE || this == PATCH || this == SPLINT || this == MEDKIT
                    || this == HERB || this == SYRINGE || this == BLOOD_BAG;
        }
    }

    public String path() { return itemId.substring(itemId.indexOf(':') + 1); }
    public boolean is(String suffix) { return path().equals("sixty_seconds_" + suffix); }
}
