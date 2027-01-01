package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.entity.OceanFaunaEntity.Variant;

/** Species rules are identical for generated wildlife and event encounters. */
public final class OceanEcology {
    public enum Behavior {PASSIVE, DEFENSIVE, PREDATOR}
    private OceanEcology() {}
    public static Behavior behavior(Variant species) {
        return switch(species) {
            case MANTA_RAY,STARFISH,SEAHORSE,NAUTILUS->Behavior.PASSIVE;
            case JELLYFISH,PUFFERFISH,LIONFISH,IRON_CRAB->Behavior.DEFENSIVE;
            case GIANT_SQUID,BARRACUDA->Behavior.PREDATOR;
        };
    }
    public static boolean contact(Variant species) {return species==Variant.JELLYFISH || species==Variant.PUFFERFISH || species==Variant.LIONFISH;}
    public static boolean attacks(Variant species,boolean provoked,double distanceSquared) {
        return switch(behavior(species)) {
            case PASSIVE->false;
            case DEFENSIVE->provoked && distanceSquared<=100 || contact(species) && distanceSquared<=2.25;
            case PREDATOR->distanceSquared<=48*48;
        };
    }
}
