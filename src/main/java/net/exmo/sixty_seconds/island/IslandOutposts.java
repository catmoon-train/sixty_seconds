package net.exmo.sixty_seconds.island;

/** Small, independently authored salvage sites and exposed caches. */
final class IslandOutposts {
    private IslandOutposts() {}
    static RuinPlan.Layout layout(int variant,long seed,int stars) {
        return IslandBlueprints.template("outpost",Math.floorMod(variant,48),false);
    }
}
